package com.quaytaphoa.app.domain

enum class Role { OWNER, STAFF }
enum class PaymentMethod {
    CASH, TRANSFER, VIETQR;

    val displayName: String
        get() = when (this) {
            CASH -> "Tiền mặt"
            TRANSFER -> "Chuyển khoản"
            VIETQR -> "VietQR"
        }

    val isBankTransfer: Boolean get() = this == TRANSFER || this == VIETQR

    companion object {
        fun fromStorage(value: String?): PaymentMethod = when (value) {
            "transfer" -> TRANSFER
            "vietqr" -> VIETQR
            else -> CASH
        }
    }
}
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
    /** Địa chỉ/SĐT in trên phiếu (không bắt buộc). */
    val address: String? = null,
    val phone: String? = null,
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
    /** Mã đơn đối soát HD-YYYYMMDD-Q##-####-CC (giữ tên receiptNumber để tương thích). */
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
    val orderCode: String = "",
    val counterCode: String = "Q01",
    val dailySequence: Long = 0,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val customerNote: String? = null,
    /** Nội dung chuyển khoản dùng để đối soát sao kê (thường bằng orderCode). */
    val paymentReference: String? = null,
    /** Snapshot payload VietQR tại thời điểm bán. */
    val vietQrPayload: String? = null,
    val paymentBankName: String? = null,
    val paymentAccountName: String? = null,
    val paymentAccountLast4: String? = null,
) {
    val displayOrderCode: String
        get() = orderCode.ifEmpty {
            if (receiptNumber.startsWith("HD-")) receiptNumber
            else OrderCode.make(businessDate, counterCode, if (dailySequence > 0) dailySequence else 1)
        }
}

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
    /** Mã quầy Q## do máy chủ cấp; là một phần của mã đơn. */
    val counterCode: String = "Q02",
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
    /** true khi hồ sơ LAN trỏ tới phần mềm giả lập ESC/POS trên máy tính (chỉ dev). */
    val isEmulator: Boolean = false,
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
