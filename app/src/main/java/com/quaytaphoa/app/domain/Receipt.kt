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
)

data class ReceiptLine(
    val name: String,
    val quantity: Int,
    val unitPriceVnd: Long,
    val lineTotalVnd: Long,
)

object ReceiptFactory {
    fun fromOrder(order: Order, shop: Shop): Receipt = Receipt(
        shopName = shop.name,
        receiptNumber = order.receiptNumber,
        orderId = order.id,
        dateTimeText = BusinessDate.formatDisplayDateTime(order.createdAtUtc, shop.timezone),
        lines = order.lines.map { ReceiptLine(it.productNameSnapshot, it.quantity, it.unitPriceVnd, it.lineTotalVnd) },
        subtotalVnd = order.subtotalVnd,
        discountVnd = order.discountVnd,
        totalVnd = order.totalVnd,
        paymentMethod = order.paymentMethod,
        cashReceivedVnd = order.cashReceivedVnd,
        changeVnd = order.changeVnd,
        isCancelled = order.status == OrderStatus.CANCELLED,
        cancellationReason = order.cancellationReason,
    )

    /** Plain-text rendering used for sharing (S11) and as a print fallback. */
    fun toText(r: Receipt): String {
        val sb = StringBuilder()
        sb.appendLine(r.shopName.uppercase())
        sb.appendLine("Phiếu bán hàng ${r.receiptNumber}")
        sb.appendLine(r.dateTimeText)
        sb.appendLine("--------------------------------")
        for (line in r.lines) {
            sb.appendLine("${line.name} x${line.quantity}")
            sb.appendLine("  ${Money.format(line.unitPriceVnd)}  =  ${Money.format(line.lineTotalVnd)}")
        }
        sb.appendLine("--------------------------------")
        sb.appendLine("Tạm tính: ${Money.format(r.subtotalVnd)}")
        if (r.discountVnd > 0) sb.appendLine("Giảm giá: -${Money.format(r.discountVnd)}")
        sb.appendLine("TỔNG: ${Money.format(r.totalVnd)}")
        when (r.paymentMethod) {
            PaymentMethod.CASH -> {
                sb.appendLine("Tiền mặt: ${Money.format(r.cashReceivedVnd ?: 0)}")
                sb.appendLine("Tiền thừa: ${Money.format(r.changeVnd ?: 0)}")
            }
            PaymentMethod.TRANSFER -> sb.appendLine("Thanh toán: Chuyển khoản (đã nhận đủ)")
        }
        if (r.isCancelled) {
            sb.appendLine("*** ĐƠN ĐÃ HỦY ***")
            r.cancellationReason?.let { sb.appendLine("Lý do: $it") }
        }
        sb.appendLine("Cảm ơn quý khách!")
        return sb.toString().trimEnd()
    }
}
