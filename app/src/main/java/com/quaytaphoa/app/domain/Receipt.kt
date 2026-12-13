package com.quaytaphoa.app.domain

/** Receipt model: first step of the print pipeline Receipt -> Template -> PrintService -> Driver -> Transport. */
data class Receipt(
    val shopName: String,
    val receiptNumber: String,
    val orderId: String,
    val dateTimeText: String,
    val lines: List<ReceiptLine>,
    val subtotalVnd: Long,
    val discountVnd: Long,
    val totalVnd: Long,
    val paymentMethod: PaymentMethod,
    val cashReceivedVnd: Long?,
    val changeVnd: Long?,
    val isCancelled: Boolean,
    val cancellationReason: String?,
    val shopAddress: String? = null,
    val shopPhone: String? = null,
    val counterName: String? = null,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val customerNote: String? = null,
    val paymentReference: String? = null,
    val vietQrPayload: String? = null,
    val paymentBankName: String? = null,
    val paymentAccountName: String? = null,
    val paymentAccountLast4: String? = null,
    /** true khi đây là phiếu thanh toán QR in trước khi lưu đơn. */
    val isPaymentSlip: Boolean = false,
    /** true khi là bản in thử từ màn cấu hình máy in (có vạch căn mép). */
    val isTestPrint: Boolean = false,
) {
    val orderCode: String get() = receiptNumber
    val statusText: String
        get() = when {
            isPaymentSlip -> "Chờ thanh toán"
            isCancelled -> "Đã hủy"
            else -> "Đã thanh toán"
        }

    /** Chữ chìm chéo trên bản in/PDF: đơn đã thanh toán hoặc đã hủy; phiếu QR chờ thanh toán thì không. */
    val watermarkText: String?
        get() = when {
            isPaymentSlip -> null
            isCancelled -> "ĐÃ HỦY"
            else -> "ĐÃ THANH TOÁN"
        }

    /** Ảnh QR VietQR chỉ hiện trên phiếu thanh toán chưa thanh toán. */
    val showsQr: Boolean get() = isPaymentSlip && !vietQrPayload.isNullOrEmpty()
}

data class ReceiptLine(
    val name: String,
    val quantity: Int,
    val unitPriceVnd: Long,
    val lineTotalVnd: Long,
    val barcode: String? = null,
)

object ReceiptFactory {
    fun fromOrder(order: Order, shop: Shop, counterName: String? = null): Receipt = Receipt(
        shopName = shop.name,
        receiptNumber = order.displayOrderCode,
        orderId = order.id,
        dateTimeText = BusinessDate.formatDisplayDateTime(order.createdAtUtc, shop.timezone),
        lines = order.lines.map { ReceiptLine(it.productNameSnapshot, it.quantity, it.unitPriceVnd, it.lineTotalVnd, it.barcodeSnapshot) },
        subtotalVnd = order.subtotalVnd,
        discountVnd = order.discountVnd,
        totalVnd = order.totalVnd,
        paymentMethod = order.paymentMethod,
        cashReceivedVnd = order.cashReceivedVnd,
        changeVnd = order.changeVnd,
        isCancelled = order.status == OrderStatus.CANCELLED,
        cancellationReason = order.cancellationReason,
        shopAddress = shop.address,
        shopPhone = shop.phone,
        counterName = counterName ?: "Quầy ${order.counterCode}",
        customerName = order.customerName,
        customerPhone = order.customerPhone,
        customerNote = order.customerNote,
        paymentReference = order.paymentReference,
        vietQrPayload = order.vietQrPayload,
        paymentBankName = order.paymentBankName,
        paymentAccountName = order.paymentAccountName,
        paymentAccountLast4 = order.paymentAccountLast4,
    )

    /** Plain-text rendering used for sharing (S11) and as a print fallback. Không cắt nội dung. */
    fun toText(r: Receipt): String {
        val sb = StringBuilder()
        sb.appendLine(r.shopName.uppercase())
        r.shopAddress?.takeIf { it.isNotEmpty() }?.let { sb.appendLine(it) }
        r.shopPhone?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("Điện thoại: $it") }
        sb.appendLine(if (r.isPaymentSlip) "Phiếu thanh toán VietQR" else "Phiếu bán hàng")
        sb.appendLine("Mã đơn: ${r.orderCode}")
        sb.appendLine("Thời gian: ${r.dateTimeText}")
        sb.appendLine("Quầy: ${r.counterName ?: ""}")
        sb.appendLine("Trạng thái: ${r.statusText}")
        r.watermarkText?.let { sb.appendLine("*** $it ***") }
        sb.appendLine("Khách hàng: ${r.customerName ?: "Khách lẻ"}")
        r.customerPhone?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("SĐT khách: $it") }
        r.customerNote?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("Ghi chú: $it") }
        sb.appendLine("--------------------------------")
        for (line in r.lines) {
            sb.appendLine("${line.name} x${line.quantity}")
            line.barcode?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("  Mã: $it") }
            sb.appendLine("  ${Money.format(line.unitPriceVnd)}  =  ${Money.format(line.lineTotalVnd)}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("Tạm tính: ${Money.format(r.subtotalVnd)}")
        if (r.discountVnd > 0) sb.appendLine("Giảm giá: -${Money.format(r.discountVnd)}")
        sb.appendLine("TỔNG CỘNG: ${Money.format(r.totalVnd)}")
        when (r.paymentMethod) {
            PaymentMethod.CASH -> {
                sb.appendLine("Thanh toán: Tiền mặt")
                sb.appendLine("Khách đưa: ${Money.format(r.cashReceivedVnd ?: 0)}")
                sb.appendLine("Tiền thừa: ${Money.format(r.changeVnd ?: 0)}")
            }
            PaymentMethod.TRANSFER, PaymentMethod.VIETQR -> {
                sb.appendLine("Thanh toán: ${r.paymentMethod.displayName}")
                r.paymentBankName?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("Ngân hàng nhận: $it") }
                r.paymentAccountName?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("Chủ tài khoản: $it") }
                r.paymentAccountLast4?.takeIf { it.isNotEmpty() }?.let { sb.appendLine("Tài khoản nhận: ••••$it") }
                sb.appendLine("Nội dung chuyển khoản: ${r.paymentReference ?: r.orderCode}")
            }
        }
        if (r.isCancelled) {
            sb.appendLine("*** ĐƠN ĐÃ HỦY ***")
            r.cancellationReason?.let { sb.appendLine("Lý do: $it") }
        }
        sb.appendLine("Cảm ơn quý khách!")
        sb.appendLine("Phiếu bán hàng — không phải hóa đơn điện tử thuế.")
        sb.appendLine("Mã đối soát: ${r.orderCode}")
        return sb.toString().trimEnd()
    }
}
