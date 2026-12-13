package com.quaytaphoa.app.domain

/**
 * Xuất báo cáo đơn hàng (domain-v1 §20): CSV UTF-8 BOM mở bằng Excel, hoặc PDF.
 * Tổng doanh thu chỉ tính đơn paid; đơn cancelled liệt kê riêng và không cộng vào doanh thu.
 * Hàm thuần để unit test trên JVM.
 */

data class ExportTotals(
    val paidRevenueVnd: Long,
    val paidDiscountVnd: Long,
    val paidCount: Int,
    val cancelledCount: Int,
)

object OrderExport {
    val CSV_HEADER = listOf(
        "Mã đơn", "Thời gian", "Quầy", "Khách hàng", "SĐT khách", "Sản phẩm",
        "Tạm tính (đ)", "Giảm giá (đ)", "Tổng cộng (đ)", "Thanh toán", "Nội dung CK", "Trạng thái",
    )

    fun totals(orders: List<Order>): ExportTotals {
        val paid = orders.filter { it.status == OrderStatus.PAID }
        return ExportTotals(
            paidRevenueVnd = paid.sumOf { it.totalVnd },
            paidDiscountVnd = paid.sumOf { it.discountVnd },
            paidCount = paid.size,
            cancelledCount = orders.count { it.status == OrderStatus.CANCELLED },
        )
    }

    fun productsSummary(order: Order): String =
        order.lines.joinToString("; ") { "${it.productNameSnapshot} x${it.quantity}" }

    fun statusText(order: Order): String =
        if (order.status == OrderStatus.CANCELLED) "Đã hủy" else "Đã thanh toán"

    /**
     * Nội dung chuyển khoản để đối soát sao kê: đơn tiền mặt để trống;
     * đơn chuyển khoản/VietQR dùng paymentReference (thiếu thì lấy mã đơn).
     */
    fun transferReference(order: Order): String =
        if (order.paymentMethod == PaymentMethod.CASH) "" else order.paymentReference ?: order.displayOrderCode

    /** CSV có BOM UTF-8; cuối file có dòng tổng doanh thu (chỉ đơn đã thanh toán), số đơn và dòng lưu ý. */
    fun csv(orders: List<Order>, shop: Shop): String {
        val sorted = orders.sortedBy { it.createdAtUtc }
        val sb = StringBuilder()
        sb.append('\uFEFF')
        sb.append(CSV_HEADER.joinToString(",") { escape(it) }).append("\r\n")
        for (order in sorted) {
            val cells = listOf(
                escape(order.displayOrderCode),
                escape(BusinessDate.formatDisplayDateTime(order.createdAtUtc, shop.timezone)),
                escape(order.counterCode),
                escape(order.customerName ?: "Khách lẻ"),
                phoneCell(order.customerPhone),
                escape(productsSummary(order)),
                escape(order.subtotalVnd.toString()),
                escape(order.discountVnd.toString()),
                escape(order.totalVnd.toString()),
                escape(order.paymentMethod.displayName),
                escape(transferReference(order)),
                escape(statusText(order)),
            )
            sb.append(cells.joinToString(",")).append("\r\n")
        }
        val totals = totals(sorted)
        sb.append("\r\n")
        sb.append("Tổng doanh thu (đơn đã thanh toán),").append(totals.paidRevenueVnd).append("\r\n")
        sb.append("Tổng giảm giá (đơn đã thanh toán),").append(totals.paidDiscountVnd).append("\r\n")
        sb.append("Số đơn đã thanh toán,").append(totals.paidCount).append("\r\n")
        sb.append("Số đơn đã hủy,").append(totals.cancelledCount).append("\r\n")
        sb.append("Phiếu bán hàng — không phải hóa đơn điện tử thuế.").append("\r\n")
        return sb.toString()
    }

    /**
     * Ô số điện thoại: số toàn chữ số bắt đầu bằng 0 ghi dạng text Excel (="090...")
     * để Excel không nuốt số 0 đầu; các dạng còn lại đi qua [escape] như text thường.
     */
    fun phoneCell(phone: String?): String {
        val value = phone?.trim().orEmpty()
        if (value.isEmpty()) return ""
        return if (value.all { it.isDigit() } && value.startsWith("0")) {
            csvQuote("=\"$value\"")
        } else {
            escape(value)
        }
    }

    /**
     * Thoát một ô CSV: chống formula injection (ô bắt đầu bằng =, +, -, @ được
     * tiền tố dấu nháy đơn để Excel hiểu là text), rồi bọc ngoặc kép khi cần.
     */
    fun escape(cell: String): String {
        val first = cell.firstOrNull()
        val guarded = if (first != null && first in setOf('=', '+', '-', '@')) "'$cell" else cell
        return csvQuote(guarded)
    }

    private fun csvQuote(cell: String): String =
        if (cell.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) {
            "\"" + cell.replace("\"", "\"\"") + "\""
        } else {
            cell
        }
}
