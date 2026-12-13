package com.quaytaphoa.app.platform.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import androidx.room.withTransaction
import com.quaytaphoa.app.data.db.AppDatabase
import com.quaytaphoa.app.data.db.BarcodeEntity
import com.quaytaphoa.app.data.db.ProductEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.json.JSONObject
import java.util.UUID
import javax.net.ssl.SSLSocket
import kotlin.coroutines.resume
import kotlin.random.Random

data class DiscoveredShop(
    val serviceName: String,
    val host: String,
    val port: Int,
    val shopId: String,
    val hostDeviceId: String,
)

data class ClientState(
    val discovering: Boolean = false,
    val shops: List<DiscoveredShop> = emptyList(),
    val connected: Boolean = false,
    val pairingError: String? = null,
    val revoked: Boolean = false,
    val lastSyncAtUtc: Long = 0,
)

/**
 * Staff side of lan-v1: NSD discovery (S15), pairing with invite code (S16),
 * catalog snapshot/delta application, outbox replay with backoff until ACK.
 */
class LanClient(
    private val context: Context,
    private val db: AppDatabase,
    private val scope: CoroutineScope,
    private val deviceId: String,
    private val deviceName: String,
) {
    private val _state = MutableStateFlow(ClientState())
    val state: StateFlow<ClientState> = _state

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private var socket: SSLSocket? = null
    private var syncJob: kotlinx.coroutines.Job? = null
    private var hostShop: DiscoveredShop? = null
    private var pinnedFingerprint: String? = null

    fun startDiscovery() {
        if (_state.value.discovering) return
        val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) {
                _state.value = _state.value.copy(discovering = true)
            }

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                if (serviceInfo.serviceType.contains("_quaytaphoa")) {
                    resolveService(manager, serviceInfo)
                }
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                _state.value = _state.value.copy(shops = _state.value.shops.filter { it.serviceName != serviceInfo.serviceName })
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _state.value = _state.value.copy(discovering = false)
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                _state.value = _state.value.copy(discovering = false, pairingError = "Không tìm được cửa hàng trên mạng (mã $errorCode)")
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        }
        discoveryListener = listener
        manager.discoverServices(LanHost.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    fun stopDiscovery() {
        discoveryListener?.let { listener ->
            runCatching {
                (context.getSystemService(Context.NSD_SERVICE) as NsdManager).stopServiceDiscovery(listener)
            }
        }
        discoveryListener = null
        _state.value = _state.value.copy(discovering = false)
    }

    private fun resolveService(manager: NsdManager, info: NsdServiceInfo) {
        manager.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
            override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                val shop = DiscoveredShop(
                    serviceName = serviceInfo.serviceName,
                    host = serviceInfo.host?.hostAddress ?: return,
                    port = serviceInfo.port,
                    shopId = serviceInfo.attributes["shopId"]?.let { String(it) } ?: "",
                    hostDeviceId = serviceInfo.attributes["deviceId"]?.let { String(it) } ?: "",
                )
                _state.value = _state.value.copy(
                    shops = (_state.value.shops.filter { it.serviceName != shop.serviceName } + shop),
                )
            }
        })
    }

    /** Pair with a discovered host. Returns host fingerprint on success. */
    suspend fun pair(shop: DiscoveredShop, inviteCode: String): Result<String> {
        return try {
            val s = TlsHelper.connect(shop.host, shop.port, pinnedFingerprint = null)
            socket = s
            hostShop = shop
            val requestId = UUID.randomUUID().toString()
            val payload = JSONObject().apply {
                put("inviteCode", inviteCode)
                put("deviceName", deviceName)
                put("publicKey", TlsHelper.deviceFingerprint(deviceId))
                put("lastCatalogRevision", 0)
            }
            LanFraming.write(
                s.outputStream,
                LanEnvelope(messageType = "pair", requestId = requestId, shopId = shop.shopId, deviceId = deviceId, payload = payload).toJson(),
            )
            var fingerprint: String? = null
            // Read hello (paired) + catalog snapshot.
            repeat(2) {
                val text = LanFraming.read(s.inputStream) ?: throw LanException("PAIRING_FAILED", "Máy chủ đóng kết nối")
                val envelope = LanEnvelope.parse(text)
                when (envelope.messageType) {
                    "error" -> throw LanException(envelope.payload.optString("code", "PAIRING_FAILED"), envelope.payload.optString("message", "Ghép quầy thất bại"))
                    "hello" -> fingerprint = envelope.payload.optString("hostFingerprint")
                    "catalog_snapshot", "catalog_delta" -> applyCatalog(envelope)
                }
            }
            pinnedFingerprint = fingerprint ?: TlsHelper.peerFingerprint(s)
            _state.value = _state.value.copy(connected = true, pairingError = null, lastSyncAtUtc = System.currentTimeMillis())
            startSyncLoop()
            Result.success(pinnedFingerprint ?: "")
        } catch (e: LanException) {
            _state.value = _state.value.copy(pairingError = e.message, connected = false)
            Result.failure(e)
        } catch (e: Exception) {
            _state.value = _state.value.copy(pairingError = "Không kết nối được tới quầy chủ. Kiểm tra cùng mạng Wi-Fi rồi thử lại.", connected = false)
            Result.failure(e)
        }
    }

    /** Reconnect to a previously paired host and resume sync. */
    fun reconnect(shop: DiscoveredShop, fingerprint: String) {
        hostShop = shop
        pinnedFingerprint = fingerprint
        startSyncLoop()
    }

    /**
     * Tìm quầy chủ đã ghép trên Wi-Fi hiện tại trong tối đa [timeoutMs].
     * Trả null nếu không thấy (khác mạng, máy chủ chưa mở quầy chung…).
     */
    suspend fun discoverHost(shopId: String, timeoutMs: Long = 5_000): DiscoveredShop? {
        val wasDiscovering = _state.value.discovering
        startDiscovery()
        try {
            var waited = 0L
            while (waited < timeoutMs) {
                val match = _state.value.shops.firstOrNull { it.shopId == shopId }
                    ?: _state.value.shops.firstOrNull { shopId.isEmpty() }
                if (match != null) return match
                delay(200)
                waited += 200
            }
            return _state.value.shops.firstOrNull { it.shopId == shopId }
        } finally {
            // Chỉ dừng quét nếu chính lần tìm này đã bật, tránh tắt quét của màn Tìm shop.
            if (!wasDiscovering) stopDiscovery()
        }
    }

    fun disconnect() {
        syncJob?.cancel()
        runCatching { socket?.close() }
        socket = null
        _state.value = _state.value.copy(connected = false)
    }

    private fun startSyncLoop() {
        syncJob?.cancel()
        syncJob = scope.launch(Dispatchers.IO) {
            var backoffMs = 2_000L
            while (true) {
                try {
                    ensureConnected()
                    flushOutbox()
                    _state.value = _state.value.copy(connected = true, lastSyncAtUtc = System.currentTimeMillis())
                    backoffMs = 2_000L
                    delay(15_000)
                } catch (e: LanException) {
                    if (e.code == "DEVICE_REVOKED") {
                        _state.value = _state.value.copy(connected = false, revoked = true)
                        break
                    }
                    _state.value = _state.value.copy(connected = false)
                    delay(backoffMs + Random.nextLong(0, 500))
                    backoffMs = minOf(backoffMs * 2, 60_000L)
                } catch (e: Exception) {
                    _state.value = _state.value.copy(connected = false)
                    delay(backoffMs + Random.nextLong(0, 500))
                    backoffMs = minOf(backoffMs * 2, 60_000L)
                }
            }
        }
    }

    private suspend fun ensureConnected() {
        val current = socket
        if (current != null && !current.isClosed && current.isConnected) return
        val shop = hostShop ?: throw LanException("PAIRING_FAILED", "Chưa ghép quầy")
        val s = TlsHelper.connect(shop.host, shop.port, pinnedFingerprint)
        socket = s
        val shopEntity = db.shopDao().byId(shop.shopId)
        val requestId = UUID.randomUUID().toString()
        LanFraming.write(
            s.outputStream,
            LanEnvelope(
                messageType = "hello", requestId = requestId, shopId = shop.shopId, deviceId = deviceId,
                payload = LanPayloads.helloPayload(deviceName, "1.0.0", shopEntity?.catalogRevision ?: 0),
            ).toJson(),
        )
        // Read hello reply + catalog (snapshot or delta).
        repeat(2) {
            val text = LanFraming.read(s.inputStream) ?: throw LanException("SCHEMA_ERROR", "Máy chủ đóng kết nối")
            val envelope = LanEnvelope.parse(text)
            when (envelope.messageType) {
                "error" -> throw LanException(envelope.payload.optString("code"), envelope.payload.optString("message"))
                "catalog_snapshot", "catalog_delta" -> applyCatalog(envelope)
                "hello" -> applySyncInfo(envelope)
            }
        }
    }

    private suspend fun flushOutbox() {
        val s = socket ?: return
        val pending = db.outboxDao().pending()
        for (event in pending) {
            val payload = JSONObject(event.payloadJson)
            val requestId = UUID.randomUUID().toString()
            LanFraming.write(
                s.outputStream,
                LanEnvelope(messageType = "order_event", requestId = requestId, shopId = event.shopId, deviceId = deviceId, payload = payload).toJson(),
            )
            db.outboxDao().recordAttempt(event.id, System.currentTimeMillis())
            val text = LanFraming.read(s.inputStream) ?: throw LanException("SCHEMA_ERROR", "Mất kết nối khi chờ xác nhận")
            val envelope = LanEnvelope.parse(text)
            when (envelope.messageType) {
                "ack" -> {
                    val orderId = envelope.payload.optString("orderId")
                    db.outboxDao().markAcked(event.id, System.currentTimeMillis())
                    if (orderId.isNotEmpty()) db.orderDao().setSyncState(orderId, "ACKED")
                }
                "error" -> throw LanException(envelope.payload.optString("code"), envelope.payload.optString("message"))
                else -> throw LanException("SCHEMA_ERROR", "Phản hồi không mong đợi từ máy chủ")
            }
        }
    }

    /** Áp hồ sơ shop, mã quầy và tài khoản VietQR máy chủ gửi kèm (lan-v1 mục 10). */
    private suspend fun applySyncInfo(envelope: LanEnvelope) {
        val shopId = envelope.shopId
        val profile = envelope.payload.optJSONObject("shopProfile")
        val existing = db.shopDao().byId(shopId)
        if (existing != null && profile != null) {
            db.shopDao().upsert(
                existing.copy(
                    name = profile.optString("name", existing.name),
                    timezone = profile.optString("timezone", existing.timezone),
                    address = profile.optString("address").takeIf { it.isNotEmpty() },
                    phone = profile.optString("phone").takeIf { it.isNotEmpty() },
                    updatedAtUtc = System.currentTimeMillis(),
                ),
            )
        }
        val counterCode = envelope.payload.optString("counterCode")
        if (counterCode.isNotEmpty()) {
            db.appStateDao().put(
                com.quaytaphoa.app.data.db.AppStateEntity(
                    "counter_code:$shopId",
                    com.quaytaphoa.app.domain.OrderCode.normalizedCounterCode(counterCode),
                ),
            )
        }
        if (envelope.payload.optBoolean("includesPaymentAccount", false)) {
            val account = LanPayloads.paymentAccountFromJson(envelope.payload.optJSONObject("paymentAccount"))
            if (account != null) {
                val normalized = account.normalized.copy(shopId = shopId)
                if (normalized.validate() == null) {
                    db.paymentAccountDao().upsert(
                        com.quaytaphoa.app.data.db.PaymentAccountEntity(
                            normalized.shopId, normalized.bankBin, normalized.bankName,
                            normalized.accountNumber, normalized.accountName,
                            normalized.enabled, normalized.updatedAtUtc,
                        ),
                    )
                }
            } else {
                db.paymentAccountDao().deleteByShop(shopId)
            }
        }
    }

    private suspend fun applyCatalog(envelope: LanEnvelope) {
        val shopId = envelope.shopId
        // Ensure the shop row exists locally (staff mirror of host shop).
        if (db.shopDao().byId(shopId) == null) {
            val now = System.currentTimeMillis()
            val profileName = envelope.payload.optJSONObject("shopProfile")?.optString("name")
            db.shopDao().upsert(
                com.quaytaphoa.app.data.db.ShopEntity(
                    shopId, profileName?.takeIf { it.isNotEmpty() } ?: "Cửa hàng đã ghép",
                    com.quaytaphoa.app.domain.DEFAULT_TIMEZONE, 0, now, now,
                ),
            )
        }
        applySyncInfo(envelope)
        db.withTransaction {
            when (envelope.messageType) {
                "catalog_snapshot" -> {
                    val revision = envelope.payload.getLong("revision")
                    val products = envelope.payload.getJSONArray("products")
                    for (i in 0 until products.length()) {
                        upsertCatalogProduct(shopId, products.getJSONObject(i))
                    }
                    db.shopDao().setCatalogRevision(shopId, revision, System.currentTimeMillis())
                }
                "catalog_delta" -> {
                    val toRevision = envelope.payload.getLong("toRevision")
                    val changes = envelope.payload.getJSONArray("changes")
                    for (i in 0 until changes.length()) {
                        val change = changes.getJSONObject(i)
                        if (change.optString("type") == "delete") {
                            db.productDao().delete(change.getString("productId"))
                        } else {
                            upsertCatalogProduct(shopId, change, idKey = "productId")
                        }
                    }
                    db.shopDao().setCatalogRevision(shopId, toRevision, System.currentTimeMillis())
                }
            }
        }
    }

    private suspend fun upsertCatalogProduct(shopId: String, json: JSONObject, idKey: String = "id") {
        val productId = json.getString(idKey)
        val now = System.currentTimeMillis()
        db.productDao().upsert(
            ProductEntity(
                id = productId, shopId = shopId, name = json.getString("name"),
                priceVnd = json.getLong("priceVnd"),
                productDescription = json.optString("productDescription").takeIf { it.isNotEmpty() },
                isHidden = json.optBoolean("isHidden", false),
                revision = json.optLong("revision", 0), createdAtUtc = now, updatedAtUtc = now,
            ),
        )
        db.barcodeDao().deleteByProduct(productId)
        val barcodes = json.optJSONArray("barcodes")
        if (barcodes != null) {
            for (i in 0 until barcodes.length()) {
                runCatching {
                    db.barcodeDao().insert(BarcodeEntity(UUID.randomUUID().toString(), shopId, productId, barcodes.getString(i)))
                }
            }
        }
    }
}
