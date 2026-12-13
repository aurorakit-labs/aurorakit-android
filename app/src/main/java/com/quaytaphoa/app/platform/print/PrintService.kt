package com.quaytaphoa.app.platform.print

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.quaytaphoa.app.data.OrderRepository
import com.quaytaphoa.app.data.ShopRepository
import com.quaytaphoa.app.data.db.AppDatabase
import com.quaytaphoa.app.data.db.PrintJobEntity
import com.quaytaphoa.app.data.toDomain
import com.quaytaphoa.app.domain.PrintJob
import com.quaytaphoa.app.domain.PrintJobStatus
import com.quaytaphoa.app.domain.PrinterProfile
import com.quaytaphoa.app.domain.PrinterTransport
import com.quaytaphoa.app.domain.ReceiptFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.net.Socket
import java.util.UUID
import kotlin.coroutines.resume

/** SPP (RFCOMM) transport for classic Bluetooth thermal printers. */
class SppTransport(private val context: Context) : PrintTransport {
    override suspend fun send(address: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ?: throw IOException("Thiết bị không có Bluetooth")
        if (!adapter.isEnabled) throw IOException("Bluetooth đang tắt")
        val device = adapter.getRemoteDevice(address)
        val socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
        var connected = false
        try {
            socket.connect()
            connected = true
            socket.outputStream.write(bytes)
            socket.outputStream.flush()
            // Most SPP printers give no reliable confirmation; a clean write+close
            // is treated as sent, a mid-send failure as unknown (never auto-retry).
            delay(300)
            true
        } catch (e: IOException) {
            if (connected) false else throw e
        } finally {
            runCatching { socket.close() }
        }
    }

    companion object {
        val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")
    }
}

/** BLE GATT transport: writes to the first writable characteristic (common thermal-printer profile). */
class BleTransport(private val context: Context) : PrintTransport {
    override suspend fun send(address: String, bytes: ByteArray): Boolean {
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
            ?: throw IOException("Thiết bị không có Bluetooth")
        if (!adapter.isEnabled) throw IOException("Bluetooth đang tắt")
        val device = adapter.getRemoteDevice(address)
        return withTimeoutOrNull(30_000) {
            suspendCancellableCoroutine { cont ->
                var gatt: BluetoothGatt? = null
                var offset = 0
                var writable: BluetoothGattCharacteristic? = null
                val callback = object : BluetoothGattCallback() {
                    override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
                        if (newState == BluetoothProfile.STATE_CONNECTED) {
                            g.discoverServices()
                        } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                            if (cont.isActive) cont.resume(offset > 0 && offset < bytes.size)
                            g.close()
                        }
                    }

                    override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
                        writable = g.services.flatMap { it.characteristics }.firstOrNull { c ->
                            (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0 ||
                                (c.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE) != 0
                        }
                        val target = writable
                        if (target == null) {
                            if (cont.isActive) cont.resume(false)
                            g.disconnect()
                            return
                        }
                        writeNext(g, target)
                    }

                    override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                        val target = writable ?: return
                        if (status != BluetoothGatt.GATT_SUCCESS) {
                            if (cont.isActive) cont.resume(false)
                            g.disconnect()
                            return
                        }
                        writeNext(g, target)
                    }

                    fun writeNext(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
                        if (offset >= bytes.size) {
                            if (cont.isActive) cont.resume(true)
                            g.disconnect()
                            return
                        }
                        val chunk = bytes.copyOfRange(offset, minOf(offset + 180, bytes.size))
                        offset += chunk.size
                        @Suppress("DEPRECATION")
                        characteristic.value = chunk
                        @Suppress("DEPRECATION")
                        val ok = g.writeCharacteristic(characteristic)
                        if (!ok && cont.isActive) cont.resume(false)
                    }
                }
                gatt = device.connectGatt(context, false, callback)
                cont.invokeOnCancellation { runCatching { gatt?.close() } }
            }
        } ?: false
    }
}

/** LAN (TCP 9100) transport. */
class LanTransport : PrintTransport {
    override suspend fun send(address: String, bytes: ByteArray): Boolean = withContext(Dispatchers.IO) {
        val parts = address.split(":")
        val host = parts[0]
        val port = parts.getOrNull(1)?.toIntOrNull() ?: 9100
        var connected = false
        try {
            Socket().use { socket ->
                // Timeout kết nối 4 giây: máy in cũ đã tắt/mất mạng phải lỗi nhanh
                // để cơ chế thử máy dự phòng kịp chuyển sang máy khác.
                socket.connect(java.net.InetSocketAddress(host, port), 4_000)
                connected = true
                socket.soTimeout = 10_000
                socket.outputStream.write(bytes)
                socket.outputStream.flush()
            }
            true
        } catch (e: IOException) {
            if (connected) false else throw e
        }
    }
}

data class DiscoveredPrinter(
    val name: String,
    val address: String,
    val transport: PrinterTransport,
    val bonded: Boolean,
    val isEmulator: Boolean = false,
    /** false = thiết bị Bluetooth không giống máy in (MacBook, tai nghe…), ẩn mặc định ở màn tìm kiếm. */
    val likelyPrinter: Boolean = true,
)

/**
 * Nhận diện máy in Bluetooth đã ghép: lớp thiết bị imaging/máy in, hoặc tên chứa từ khóa máy in.
 * Hàm thuần (không gọi API Android) để kiểm thử bằng unit test JVM.
 * Hằng số lớp khớp android.bluetooth.BluetoothClass: Major.IMAGING = 0x0600, Device IMAGING_PRINTER = 0x0680.
 */
object PrinterDeviceFilter {
    const val MAJOR_CLASS_IMAGING = 0x0600
    const val DEVICE_CLASS_IMAGING_PRINTER = 0x0680

    private val nameKeywords = listOf(
        "printer", "xprinter", "xp-", "pos", "rpp", "mtp", "gp-", "pt-", "thermal", "rongta",
        "hprt", "goojprt", "munbyn", "netum", "phomemo", "peripage", "jolimark", "sprt", "zj-",
        "mpt", "p58", "p80", "58mm", "80mm", "gprinter", "idprt", "sewoo", "bixolon", "epson",
        "citizen", "hoin", "label", "btprinter",
    )

    fun isLikelyPrinter(name: String?, majorDeviceClass: Int, deviceClass: Int): Boolean {
        if (deviceClass == DEVICE_CLASS_IMAGING_PRINTER || majorDeviceClass == MAJOR_CLASS_IMAGING) return true
        val lowered = name?.trim()?.lowercase().orEmpty()
        if (lowered.isEmpty()) return false
        return nameKeywords.any { lowered.contains(it) }
    }
}

/**
 * Suy khổ giấy theo tên máy in khi tạo hồ sơ từ tìm kiếm. Hàm thuần để unit test được.
 * Kiểm tra dấu hiệu 58mm trước (58/q200/mtp-2/rpp02/pt-210) để POS-580 → 58;
 * dấu hiệu 80mm phải cụ thể (80c/80mm/pos80/pos-80/xp-80/rp80/q80), không dùng "80" trần
 * vì "580" cũng chứa "80". Không rõ: máy LAN mặc định 80mm, Bluetooth mặc định 58mm.
 */
object PaperWidthInference {
    private val hints58 = listOf("58", "q200", "mtp-2", "rpp02", "pt-210", "pos-58", "xp-58")
    private val hints80 = listOf("80c", "80mm", "pos80", "pos-80", "xp-80", "rp80", "q80")

    fun infer(name: String, transport: PrinterTransport): Int {
        val lowered = name.lowercase()
        if (hints58.any { lowered.contains(it) }) return 58
        if (hints80.any { lowered.contains(it) }) return 80
        return if (transport == PrinterTransport.LAN) 80 else 58
    }
}

/**
 * PrintService: creates print jobs (queued -> sending -> sent/failed/unknown),
 * renders through the template and sends via the profile's transport.
 * Reprinting always creates a NEW job for the same orderId.
 */
class PrintService(
    private val context: Context,
    private val db: AppDatabase,
    private val orders: OrderRepository,
    private val shops: ShopRepository,
) {
    fun observeJobs(orderId: String): Flow<List<PrintJob>> =
        db.printerDao().observeJobs(orderId).map { rows -> rows.map { it.toDomain() } }

    fun observeProfiles(shopId: String): Flow<List<PrinterProfile>> =
        db.printerDao().observeProfiles(shopId).map { rows -> rows.map { it.toDomain() } }

    suspend fun saveProfile(profile: PrinterProfile) {
        db.printerDao().upsertProfile(
            com.quaytaphoa.app.data.db.PrinterProfileEntity(
                profile.id, profile.shopId, profile.displayName, profile.paperWidthMm,
                profile.transport.name, profile.address, profile.modelName,
                profile.useBitmapFallback, profile.autoPrint, profile.isEmulator,
            ),
        )
    }

    suspend fun deleteProfile(id: String) {
        db.printerDao().deleteProfile(id)
    }

    // MARK: Máy in dùng gần nhất + thử máy dự phòng

    private fun lastPrinterKey(shopId: String) = "last_printer_profile:$shopId"

    suspend fun lastUsedProfileId(shopId: String): String? =
        db.appStateDao().get(lastPrinterKey(shopId))?.takeIf { it.isNotEmpty() }

    private suspend fun markPrinterUsed(shopId: String, profileId: String) {
        db.appStateDao().put(com.quaytaphoa.app.data.db.AppStateEntity(lastPrinterKey(shopId), profileId))
    }

    /**
     * Thứ tự thử máy in: máy dùng thành công gần nhất trước, rồi các máy thật,
     * hồ sơ giả lập (emulator) luôn thử cuối cùng; trong cùng nhóm, máy bật tự in trước.
     * Hồ sơ đã lưu giữ nguyên trong DB; lựa chọn gần nhất lưu bền vững theo shop.
     */
    suspend fun orderedProfiles(profiles: List<PrinterProfile>): List<PrinterProfile> {
        if (profiles.size <= 1) return profiles
        val shopId = profiles.first().shopId
        val lastId = lastUsedProfileId(shopId)
        return profiles.sortedWith(
            compareByDescending<PrinterProfile> { it.id == lastId }
                .thenBy { it.isEmulator }
                .thenByDescending { it.autoPrint },
        )
    }

    /** Lỗi xảy ra trước khi gửi dữ liệu (chưa có byte nào tới máy in) thì được thử máy khác. */
    private fun isPreSendFailure(outcome: PrintOutcome): Boolean = outcome is PrintOutcome.Failed &&
        outcome.errorCode in setOf("PRINTER_CONNECTION_FAILED", "PRINTER_TIMEOUT", "PERMISSION_DENIED", "PRINT_FAILED")

    suspend fun printOrder(orderId: String, profile: PrinterProfile): PrintOutcome =
        printOrder(orderId, listOf(profile))

    /** In đơn với danh sách máy in ứng viên: ưu tiên máy dùng gần nhất, lỗi trước khi gửi thì thử máy tiếp theo. */
    suspend fun printOrder(orderId: String, profiles: List<PrinterProfile>): PrintOutcome {
        val order = orders.loadOrder(orderId) ?: return PrintOutcome.Failed("ORDER_NOT_FOUND", "Không tìm thấy đơn")
        val shop = shops.shop(order.shopId) ?: return PrintOutcome.Failed("SHOP_NOT_FOUND", "Không tìm thấy cửa hàng")
        if (profiles.isEmpty()) return PrintOutcome.Failed("NO_PRINTER", "Chưa thiết lập máy in")
        val candidates = orderedProfiles(profiles)
        val now = System.currentTimeMillis()
        val job = PrintJobEntity(
            id = UUID.randomUUID().toString(), orderId = orderId, printerProfileId = candidates.first().id,
            status = PrintJobStatus.QUEUED.name, createdAtUtc = now, updatedAtUtc = now, errorCode = null,
        )
        db.printerDao().upsertJob(job)
        return executeJob(job, ReceiptFactory.fromOrder(order, shop), candidates)
    }

    /** In một phiếu bất kỳ (gồm phiếu thanh toán QR trước khi lưu đơn) không tạo print job gắn đơn. */
    suspend fun printReceipt(receipt: com.quaytaphoa.app.domain.Receipt, profile: PrinterProfile): PrintOutcome =
        printReceipt(receipt, listOf(profile))

    suspend fun printReceipt(receipt: com.quaytaphoa.app.domain.Receipt, profiles: List<PrinterProfile>): PrintOutcome {
        if (profiles.isEmpty()) return PrintOutcome.Failed("NO_PRINTER", "Chưa thiết lập máy in")
        val candidates = orderedProfiles(profiles)
        var lastFailure: PrintOutcome = PrintOutcome.Failed("NO_PRINTER", "Chưa thiết lập máy in")
        for (profile in candidates) {
            // Dựng bytes nằm trong try: lỗi render (vd khổ giấy lạ) thành kết quả
            // thất bại rõ ràng thay vì ném ngoại lệ làm kẹt trạng thái đang in.
            val outcome = try {
                val bytes = ReceiptTemplate.render(receipt, profile.paperWidthMm, profile.useBitmapFallback)
                sendBytes(profile, bytes)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Không dựng được phiếu in. Hãy thử in lại.")
            }
            when (outcome) {
                is PrintOutcome.Sent -> {
                    markPrinterUsed(profile.shopId, profile.id)
                    return PrintOutcome.Sent(profile.displayName)
                }
                // Không rõ kết quả (có thể đã gửi một phần): dừng, không thử máy khác để tránh in trùng.
                is PrintOutcome.Unknown -> return outcome
                is PrintOutcome.Failed -> {
                    lastFailure = outcome
                    if (!isPreSendFailure(outcome)) return outcome
                }
            }
        }
        return lastFailure
    }

    suspend fun printTest(profile: PrinterProfile, shopName: String): PrintOutcome {
        val now = System.currentTimeMillis()
        val businessDate = com.quaytaphoa.app.domain.BusinessDate.of(now, com.quaytaphoa.app.domain.DEFAULT_TIMEZONE)
        val orderCode = com.quaytaphoa.app.domain.OrderCode.make(businessDate, "Q01", 1)
        val receipt = com.quaytaphoa.app.domain.Receipt(
            shopName = shopName, receiptNumber = orderCode, orderId = "test",
            dateTimeText = com.quaytaphoa.app.domain.BusinessDate.formatDisplayDateTime(now, com.quaytaphoa.app.domain.DEFAULT_TIMEZONE),
            lines = listOf(
                com.quaytaphoa.app.domain.ReceiptLine("Mì Hảo Hảo", 5, 4_500, 22_500, "000001"),
                com.quaytaphoa.app.domain.ReceiptLine("Coca-Cola", 2, 10_000, 20_000, "000002"),
                com.quaytaphoa.app.domain.ReceiptLine("Oreo", 1, 15_000, 15_000, "000003"),
            ),
            subtotalVnd = 57_500, discountVnd = 2_500, totalVnd = 55_000,
            paymentMethod = com.quaytaphoa.app.domain.PaymentMethod.VIETQR,
            cashReceivedVnd = null, changeVnd = null, isCancelled = false, cancellationReason = null,
            counterName = "Quầy Q01 (máy này)",
            customerName = "Khách in thử",
            paymentReference = "IN-THU-MAY-IN",
            vietQrPayload = "QUAYTAPHOA-TEST-PRINT",
            paymentBankName = "Máy in thử",
            paymentAccountName = "QUAY TAP HOA",
            paymentAccountLast4 = "0000",
            // Phiếu in thử là đơn ĐÃ THANH TOÁN để kiểm chứng luôn watermark
            // "*** ĐÃ THANH TOÁN ***" như phiếu bán thật (vẫn giữ thước căn mép).
            isPaymentSlip = false,
            isTestPrint = true,
        )
        val outcome = printReceipt(receipt, profile)
        if (outcome is PrintOutcome.Sent) markPrinterUsed(profile.shopId, profile.id)
        return outcome
    }

    private suspend fun executeJob(
        job: PrintJobEntity,
        receipt: com.quaytaphoa.app.domain.Receipt,
        candidates: List<PrinterProfile>,
    ): PrintOutcome {
        updateJob(job, PrintJobStatus.SENDING, null)
        var lastFailure: PrintOutcome = PrintOutcome.Failed("NO_PRINTER", "Chưa thiết lập máy in")
        for (profile in candidates) {
            // Dựng bytes nằm trong try: lỗi render thành kết quả thất bại để job
            // luôn được chốt FAILED thay vì kẹt ở SENDING.
            val outcome = try {
                val bytes = ReceiptTemplate.render(receipt, profile.paperWidthMm, profile.useBitmapFallback)
                sendBytes(profile, bytes)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Không dựng được phiếu in. Hãy thử in lại.")
            }
            when (outcome) {
                is PrintOutcome.Sent -> {
                    markPrinterUsed(profile.shopId, profile.id)
                    updateJob(job.copy(printerProfileId = profile.id), PrintJobStatus.SENT, null)
                    return PrintOutcome.Sent(profile.displayName)
                }
                is PrintOutcome.Unknown -> {
                    updateJob(job.copy(printerProfileId = profile.id), PrintJobStatus.UNKNOWN, "PRINT_UNKNOWN")
                    return outcome
                }
                is PrintOutcome.Failed -> {
                    lastFailure = outcome
                    if (!isPreSendFailure(outcome)) {
                        updateJob(job.copy(printerProfileId = profile.id), PrintJobStatus.FAILED, outcome.errorCode)
                        return outcome
                    }
                }
            }
        }
        val failed = lastFailure as? PrintOutcome.Failed
        updateJob(
            job.copy(printerProfileId = candidates.lastOrNull()?.id ?: job.printerProfileId),
            PrintJobStatus.FAILED,
            failed?.errorCode ?: "PRINT_FAILED",
        )
        return lastFailure
    }

    private suspend fun sendBytes(profile: PrinterProfile, bytes: ByteArray): PrintOutcome {
        val transport: PrintTransport = when (profile.transport) {
            PrinterTransport.SPP -> SppTransport(context)
            PrinterTransport.BLE -> BleTransport(context)
            PrinterTransport.LAN -> LanTransport()
        }
        return try {
            val confirmed = transport.send(profile.address, bytes)
            if (confirmed) PrintOutcome.Sent() else PrintOutcome.Unknown
        } catch (e: SecurityException) {
            PrintOutcome.Failed("PERMISSION_DENIED", "Chưa cấp quyền Bluetooth. Hãy cấp quyền Bluetooth cho app trong Cài đặt.")
        } catch (e: java.net.ConnectException) {
            PrintOutcome.Failed(
                "PRINTER_CONNECTION_FAILED",
                if (profile.transport == PrinterTransport.LAN) {
                    "Không kết nối được tới ${profile.address}. Kiểm tra máy in/giả lập đã mở và điện thoại cùng mạng Wi-Fi."
                } else {
                    "Không kết nối được máy in Bluetooth. Hãy bật máy in, đưa lại gần và thử lại."
                },
            )
        } catch (e: java.net.SocketTimeoutException) {
            PrintOutcome.Failed(
                "PRINTER_TIMEOUT",
                if (profile.transport == PrinterTransport.LAN) {
                    "Máy in không phản hồi. Kiểm tra IP/cổng ${profile.address} và máy giả lập hoặc máy in LAN đã mở."
                } else {
                    "Máy in Bluetooth không phản hồi. Hãy kiểm tra máy in đã bật, còn giấy và ở gần điện thoại."
                },
            )
        } catch (e: IOException) {
            PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Không kết nối được máy in. Kiểm tra máy in đã bật và còn giấy.")
        } catch (e: Exception) {
            PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Lỗi in không xác định. Hãy thử in lại.")
        }
    }

    private suspend fun updateJob(job: PrintJobEntity, status: PrintJobStatus, errorCode: String?) {
        db.printerDao().updateJob(job.copy(status = status.name, updatedAtUtc = System.currentTimeMillis(), errorCode = errorCode))
    }

    fun hasBluetoothPermission(): Boolean {
        return if (android.os.Build.VERSION.SDK_INT >= 31) {
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun bluetoothEnabled(): Boolean {
        val adapter: BluetoothAdapter? = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
        return adapter?.isEnabled == true
    }

    /** Bonded devices as candidate printers (S22 list before scanning). */
    fun bondedPrinters(): List<DiscoveredPrinter> {
        if (!hasBluetoothPermission()) return emptyList()
        val adapter = (context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter ?: return emptyList()
        return try {
            adapter.bondedDevices.map { device: BluetoothDevice ->
                val deviceClass = device.bluetoothClass
                DiscoveredPrinter(
                    name = device.name ?: "Thiết bị không tên",
                    address = device.address,
                    transport = PrinterTransport.SPP,
                    bonded = true,
                    likelyPrinter = PrinterDeviceFilter.isLikelyPrinter(
                        name = device.name,
                        majorDeviceClass = deviceClass?.majorDeviceClass ?: 0,
                        deviceClass = deviceClass?.deviceClass ?: 0,
                    ),
                )
            }
        } catch (e: SecurityException) {
            emptyList()
        }
    }
}
