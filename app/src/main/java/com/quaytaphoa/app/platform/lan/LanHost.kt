package com.quaytaphoa.app.platform.lan

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import com.quaytaphoa.app.data.OrderRepository
import com.quaytaphoa.app.data.ProductRepository
import com.quaytaphoa.app.data.ShopRepository
import com.quaytaphoa.app.data.db.AppDatabase
import com.quaytaphoa.app.data.db.DeviceEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.security.SecureRandom
import java.util.UUID
import javax.net.ssl.SSLServerSocket

data class PairingRequest(
    val deviceId: String,
    val deviceName: String,
    val fingerprint: String,
    val requestId: String,
)

data class HostState(
    val running: Boolean = false,
    val inviteCode: String? = null,
    val inviteExpiresAtUtc: Long = 0,
    val pendingPairing: PairingRequest? = null,
    val lastError: String? = null,
)

/**
 * Host (owner) side of lan-v1: NSD advertisement `_quaytaphoa._tcp`, TLS TCP
 * server, 6-digit invite code (5 minutes, max 5 attempts), owner confirmation,
 * catalog snapshot/delta, order_event dedupe + ACK after commit.
 * Invite codes and payloads are never logged.
 */
class LanHost(
    private val context: Context,
    private val db: AppDatabase,
    private val shops: ShopRepository,
    private val products: ProductRepository,
    private val orders: OrderRepository,
    private val scope: CoroutineScope,
    private val hostDeviceId: String,
    private val hostDeviceName: String,
) {
    private val _state = MutableStateFlow(HostState())
    val state: StateFlow<HostState> = _state

    private var serverSocket: SSLServerSocket? = null
    private var acceptJob: Job? = null
    private var nsdManager: NsdManager? = null
    private var registrationListener: NsdManager.RegistrationListener? = null

    private var inviteCode: String? = null
    private var inviteExpiresAt: Long = 0
    private var inviteAttempts: Int = 0
    private var pairingLockedUntil: Long = 0
    private var currentShopId: String? = null

    // Pairing decisions are completed by the owner in the UI (S17).
    private val pendingDecisions = mutableMapOf<String, kotlinx.coroutines.CompletableDeferred<Boolean>>()

    fun start(shopId: String) {
        if (_state.value.running) return
        currentShopId = shopId
        try {
            val socket = TlsHelper.createServerSocket(0)
            serverSocket = socket
            registerNsd(socket.localPort)
            _state.value = HostState(running = true)
            acceptJob = scope.launch(Dispatchers.IO) {
                while (true) {
                    val client = try {
                        socket.accept()
                    } catch (e: Exception) {
                        break
                    }
                    launch { handleClient(client as javax.net.ssl.SSLSocket, shopId) }
                }
            }
        } catch (e: Exception) {
            _state.value = HostState(running = false, lastError = "Không mở được quầy chung: ${e.message}")
        }
    }

    fun stop() {
        acceptJob?.cancel()
        runCatching { serverSocket?.close() }
        serverSocket = null
        registrationListener?.let { listener ->
            runCatching { nsdManager?.unregisterService(listener) }
        }
        registrationListener = null
        _state.value = HostState(running = false)
    }

    fun generateInviteCode(): String {
        val code = (100000 + SecureRandom().nextInt(900000)).toString()
        inviteCode = code
        inviteExpiresAt = System.currentTimeMillis() + 5 * 60 * 1000
        inviteAttempts = 0
        _state.value = _state.value.copy(inviteCode = code, inviteExpiresAtUtc = inviteExpiresAt)
        return code
    }

    fun confirmPairing(approved: Boolean) {
        val pending = _state.value.pendingPairing ?: return
        pendingDecisions.remove(pending.requestId)?.complete(approved)
        _state.value = _state.value.copy(pendingPairing = null)
    }

    private fun registerNsd(port: Int) {
        val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsdManager = manager
        val info = NsdServiceInfo().apply {
            serviceName = "QuayTapHoa-$hostDeviceName"
            serviceType = SERVICE_TYPE
            setPort(port)
            setAttribute("shopId", currentShopId ?: "")
            setAttribute("deviceId", hostDeviceId)
            setAttribute("protocolVersion", LanEnvelope.PROTOCOL_VERSION.toString())
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                _state.value = _state.value.copy(lastError = "Không quảng bá được dịch vụ mạng cục bộ (mã $errorCode)")
            }
            override fun onServiceUnregistered(serviceInfo: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
        }
        registrationListener = listener
        manager.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
    }

    private suspend fun handleClient(socket: javax.net.ssl.SSLSocket, shopId: String) {
        var authedDeviceId: String? = null
        try {
            val input = socket.inputStream
            val output = socket.outputStream
            while (true) {
                val text = LanFraming.read(input) ?: break
                val envelope = try {
                    LanEnvelope.parse(text)
                } catch (e: LanException) {
                    LanFraming.write(output, LanEnvelope.error(null, shopId, hostDeviceId, e.code, e.message ?: "").toJson())
                    continue
                }
                if (envelope.shopId != shopId) {
                    LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "SCHEMA_ERROR", "Sai cửa hàng").toJson())
                    continue
                }
                when (envelope.messageType) {
                    "pair" -> {
                        val result = handlePair(envelope, socket)
                        if (result != null) {
                            authedDeviceId = result
                            sendCatalog(output, shopId, envelope.deviceId, envelope.payload.optLong("lastCatalogRevision", 0))
                        }
                    }
                    "hello" -> {
                        val device = db.deviceDao().byId(envelope.deviceId)
                        when {
                            device == null -> LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "PAIRING_FAILED", "Thiết bị chưa được ghép").toJson())
                            device.revokedAtUtc != null -> LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "DEVICE_REVOKED", "Thiết bị đã bị thu hồi").toJson())
                            else -> {
                                authedDeviceId = envelope.deviceId
                                db.deviceDao().touch(envelope.deviceId, System.currentTimeMillis())
                                val counterCode = shops.assignCounterCode(shopId, envelope.deviceId)
                                val shop = shops.shop(shopId)
                                val hello = LanPayloads.helloPayload(hostDeviceName, "1.0.0", 0)
                                if (shop != null) {
                                    LanPayloads.withSyncInfo(hello, shop, counterCode, shops.paymentAccount(shopId))
                                }
                                LanFraming.write(output, LanEnvelope(messageType = "hello", requestId = envelope.requestId, shopId = shopId, deviceId = hostDeviceId, payload = hello).toJson())
                                sendCatalog(output, shopId, envelope.deviceId, envelope.payload.optLong("lastCatalogRevision", 0))
                            }
                        }
                    }
                    "order_event" -> {
                        if (authedDeviceId == null || envelope.deviceId != authedDeviceId) {
                            LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "PAIRING_FAILED", "Thiết bị chưa xác thực").toJson())
                            continue
                        }
                        val device = db.deviceDao().byId(envelope.deviceId)
                        if (device?.revokedAtUtc != null) {
                            LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "DEVICE_REVOKED", "Thiết bị đã bị thu hồi").toJson())
                            continue
                        }
                        val eventId = envelope.payload.getString("eventId")
                        val order = LanPayloads.orderFromJson(envelope.payload.getJSONObject("order"))
                        if (order.deviceId != envelope.deviceId) {
                            LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "SCHEMA_ERROR", "Đơn không thuộc thiết bị gửi").toJson())
                            continue
                        }
                        // ACK only after the transaction commits; dedupe inside acceptRemoteOrder.
                        orders.acceptRemoteOrder(eventId, order)
                        LanFraming.write(
                            output,
                            LanEnvelope(
                                messageType = "ack", requestId = envelope.requestId,
                                shopId = shopId, deviceId = hostDeviceId,
                                payload = LanPayloads.ackPayload(eventId, order.id),
                            ).toJson(),
                        )
                    }
                    else -> LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "SCHEMA_ERROR", "Loại bản tin không hỗ trợ").toJson())
                }
            }
        } catch (e: Exception) {
            // Connection dropped (Wi-Fi loss, host backgrounded): staff keeps outbox and retries.
        } finally {
            runCatching { socket.close() }
        }
    }

    /** Returns the paired deviceId on success, null on failure (error already sent). */
    private suspend fun handlePair(envelope: LanEnvelope, socket: javax.net.ssl.SSLSocket): String? {
        val output = socket.outputStream
        val shopId = envelope.shopId
        val now = System.currentTimeMillis()
        fun fail(message: String): String? {
            LanFraming.write(output, LanEnvelope.error(envelope.requestId, shopId, hostDeviceId, "PAIRING_FAILED", message).toJson())
            return null
        }
        if (now < pairingLockedUntil) return fail("Ghép quầy đang tạm khóa, thử lại sau")
        val code = envelope.payload.optString("inviteCode")
        if (inviteCode == null || now > inviteExpiresAt) return fail("Mã mời đã hết hạn")
        if (code != inviteCode) {
            inviteAttempts++
            if (inviteAttempts >= 5) {
                pairingLockedUntil = now + 60_000
                inviteCode = null
                _state.value = _state.value.copy(inviteCode = null)
            }
            return fail("Mã mời không đúng")
        }
        // Owner confirmation (S17): show device name + short fingerprint.
        val fingerprint = TlsHelper.peerFingerprint(socket) ?: envelope.payload.optString("publicKey")
        val deviceName = envelope.payload.optString("deviceName", "Thiết bị nhân viên")
        val deferred = kotlinx.coroutines.CompletableDeferred<Boolean>()
        pendingDecisions[envelope.requestId] = deferred
        _state.value = _state.value.copy(
            pendingPairing = PairingRequest(envelope.deviceId, deviceName, TlsHelper.shortFingerprint(fingerprint), envelope.requestId),
        )
        val approved = try {
            kotlinx.coroutines.withTimeout(60_000) { deferred.await() }
        } catch (e: Exception) {
            false
        }
        pendingDecisions.remove(envelope.requestId)
        _state.value = _state.value.copy(pendingPairing = null)
        if (!approved) return fail("Chủ cửa hàng đã từ chối thiết bị này")
        db.deviceDao().upsert(
            DeviceEntity(
                id = envelope.deviceId, shopId = shopId, displayName = deviceName,
                role = "staff", publicKeyFingerprint = fingerprint,
                pairedAtUtc = now, revokedAtUtc = null, lastSeenAtUtc = now,
                counterCode = db.deviceDao().byId(envelope.deviceId)?.counterCode,
            ),
        )
        shops.assignCounterCode(shopId, envelope.deviceId)
        inviteCode = null
        _state.value = _state.value.copy(inviteCode = null)
        LanFraming.write(
            output,
            LanEnvelope(
                messageType = "hello", requestId = envelope.requestId, shopId = shopId, deviceId = hostDeviceId,
                payload = JSONObject().apply {
                    put("paired", true)
                    put("hostFingerprint", TlsHelper.hostFingerprint())
                    put("deviceName", hostDeviceName)
                },
            ).toJson(),
        )
        return envelope.deviceId
    }

    private suspend fun sendCatalog(output: java.io.OutputStream, shopId: String, staffDeviceId: String, staffRevision: Long) {
        val shop = shops.shop(shopId) ?: return
        val all = products.products(shopId)
        val counterCode = shops.assignCounterCode(shopId, staffDeviceId)
        val paymentAccount = shops.paymentAccount(shopId)
        val envelope = if (staffRevision in 1 until shop.catalogRevision) {
            val changed = all.filter { it.revision > staffRevision }
            LanEnvelope(
                messageType = "catalog_delta", requestId = UUID.randomUUID().toString(),
                shopId = shopId, deviceId = hostDeviceId,
                payload = LanPayloads.withSyncInfo(
                    LanPayloads.catalogDeltaPayload(staffRevision, shop.catalogRevision, changed),
                    shop, counterCode, paymentAccount,
                ),
            )
        } else {
            LanEnvelope(
                messageType = "catalog_snapshot", requestId = UUID.randomUUID().toString(),
                shopId = shopId, deviceId = hostDeviceId,
                payload = LanPayloads.withSyncInfo(
                    LanPayloads.catalogSnapshotPayload(shop.catalogRevision, all),
                    shop, counterCode, paymentAccount,
                ),
            )
        }
        LanFraming.write(output, envelope.toJson())
    }

    companion object {
        const val SERVICE_TYPE = "_quaytaphoa._tcp"
    }
}
