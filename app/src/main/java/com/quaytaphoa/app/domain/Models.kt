package com.quaytaphoa.app.domain

enum class Role { OWNER, STAFF }
enum class PaymentMethod { CASH, TRANSFER }
enum class OrderStatus { PAID, CANCELLED }
enum class PrintJobStatus { QUEUED, SENDING, SENT, FAILED, UNKNOWN }
enum class PrinterTransport { BLE, SPP, LAN }

data class Shop(
    val id: String,
    val name: String,
    val timezone: String = DEFAULT_TIMEZONE,
    val catalogRevision: Long = 1,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

data class Product(
    val id: String,
    val shopId: String,
    val name: String,
    val priceVnd: Long,
    val productDescription: String? = null,
    val barcodes: List<String> = emptyList(),
    val isHidden: Boolean = false,
    val revision: Long = 1,
    val createdAtUtc: Long = 0,
    val updatedAtUtc: Long = 0,
) {
    val primaryBarcode: String? get() = barcodes.firstOrNull()
}

data class CartLine(
    val id: String,
    val productId: String,
    val productNameSnapshot: String,
    val barcodeSnapshot: String?,
    val unitPriceVndSnapshot: Long,
    val quantity: Int,
    val addedAtUtc: Long = 0,
) {
    val lineTotalVnd: Long get() = Money.multiplyChecked(unitPriceVndSnapshot, quantity.toLong()) ?: Long.MAX_VALUE
}

data class OrderLine(
    val id: String,
    val productId: String?,
    val productNameSnapshot: String,
    val barcodeSnapshot: String?,
    val unitPriceVnd: Long,
    val quantity: Int,
    val lineTotalVnd: Long,
)

data class Order(
    val id: String,
    val shopId: String,
    val deviceId: String,
    val receiptNumber: String,
    val status: OrderStatus,
    val lines: List<OrderLine>,
    val subtotalVnd: Long,
    val discountVnd: Long,
    val totalVnd: Long,
    val paymentMethod: PaymentMethod,
    val cashReceivedVnd: Long?,
    val changeVnd: Long?,
    val checkoutAttemptId: String,
    val createdAtUtc: Long,
    val businessDate: String,
    val cancellationReason: String? = null,
    val syncState: SyncState = SyncState.LOCAL_ONLY,
)

enum class SyncState { LOCAL_ONLY, PENDING_SEND, ACKED }

data class DeviceInfo(
    val id: String,
    val shopId: String,
    val displayName: String,
    val role: Role,
    val fingerprint: String,
    val pairedAtUtc: Long,
    val revokedAtUtc: Long? = null,
    val lastSeenAtUtc: Long = 0,
)

data class PrinterProfile(
    val id: String,
    val shopId: String,
    val displayName: String,
    val paperWidthMm: Int, // 58 or 80
    val transport: PrinterTransport,
    val address: String, // Bluetooth MAC or host:port for LAN
    val modelName: String = "",
    val useBitmapFallback: Boolean = true,
    val autoPrint: Boolean = false,
)

data class PrintJob(
    val id: String,
    val orderId: String,
    val printerProfileId: String?,
    val status: PrintJobStatus,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val errorCode: String? = null,
)

const val DEFAULT_TIMEZONE = "Asia/Ho_Chi_Minh"
