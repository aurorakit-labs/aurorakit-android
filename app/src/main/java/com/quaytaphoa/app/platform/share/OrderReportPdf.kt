package com.quaytaphoa.app.platform.share

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import com.quaytaphoa.app.domain.BusinessDate
import com.quaytaphoa.app.domain.Money
import com.quaytaphoa.app.domain.Order
import com.quaytaphoa.app.domain.OrderExport
import com.quaytaphoa.app.domain.PaymentMethod
import com.quaytaphoa.app.domain.Shop
import java.io.File
import java.io.FileOutputStream

/**
 * Báo cáo đơn hàng PDF A4 nhiều trang (domain-v1 §20): tổng kết + danh sách đơn,
 * số trang ở chân trang, ghi chú không phải hóa đơn điện tử thuế.
 * Mọi dòng chữ đều đo và xuống dòng theo bề rộng trang; khối đơn không vừa phần
 * trang còn lại thì sang trang mới, khối cao hơn một trang thì tách theo dòng.
 */
object OrderReportPdf {
    private const val PAGE_WIDTH = 595
    private const val PAGE_HEIGHT = 842
    private const val MARGIN = 36f
    private const val FOOTER_Y = PAGE_HEIGHT - 24f
    private const val CONTENT_BOTTOM = FOOTER_Y - 16f
    private const val PAGE_TOP = MARGIN + 14f

    /** Một dòng đã xuống dòng sẵn, sẵn sàng vẽ; [rightText] căn phải trên cùng dòng. */
    private data class PdfLine(
        val text: String,
        val paint: Paint,
        val height: Float,
        val rightText: String? = null,
        val rightPaint: Paint? = null,
    )

    fun export(context: Context, shop: Shop, rangeLabel: String, orders: List<Order>): File {
        val sorted = orders.sortedBy { it.createdAtUtc }
        val totals = OrderExport.totals(sorted)
        val document = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 18f; isFakeBoldText = true; color = Color.BLACK }
        val headingPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 12f; isFakeBoldText = true; color = Color.BLACK }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; color = Color.BLACK }
        val smallPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 9.5f; color = Color.rgb(70, 70, 70) }
        val monoPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 10.5f; typeface = android.graphics.Typeface.MONOSPACE; color = Color.BLACK }
        val linePaint = Paint().apply { color = Color.rgb(190, 190, 190); strokeWidth = 0.7f }
        val contentWidth = PAGE_WIDTH - MARGIN * 2

        /** Xuống dòng theo bề rộng đo thật; từ đơn lẻ dài hơn bề rộng thì cắt theo ký tự. */
        fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
            val lines = mutableListOf<String>()
            for (paragraph in text.split("\n")) {
                var current = ""
                for (word in paragraph.split(" ")) {
                    when {
                        paint.measureText(word) > maxWidth -> {
                            if (current.isNotEmpty()) {
                                lines += current
                                current = ""
                            }
                            var rest = word
                            while (paint.measureText(rest) > maxWidth) {
                                var cut = rest.length
                                while (cut > 1 && paint.measureText(rest.substring(0, cut)) > maxWidth) cut--
                                lines += rest.substring(0, cut)
                                rest = rest.substring(cut)
                            }
                            current = rest
                        }
                        current.isEmpty() -> current = word
                        paint.measureText("$current $word") <= maxWidth -> current += " $word"
                        else -> { lines += current; current = word }
                    }
                }
                lines += current
            }
            return lines
        }

        var pageNumber = 0
        var page: PdfDocument.Page? = null
        var y = 0f

        fun finishPage() {
            val current = page ?: return
            val footer = "Trang $pageNumber · Báo cáo nội bộ — không phải hóa đơn điện tử thuế."
            current.canvas.drawText(footer, MARGIN, FOOTER_Y, smallPaint)
            document.finishPage(current)
            page = null
        }

        fun startPage() {
            pageNumber++
            val info = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNumber).create()
            page = document.startPage(info)
            page!!.canvas.drawColor(Color.WHITE)
            y = PAGE_TOP
            if (pageNumber == 1) {
                val canvas = page!!.canvas
                for (line in wrap(shop.name, titlePaint, contentWidth)) {
                    canvas.drawText(line, MARGIN, y, titlePaint); y += 22f
                }
                for (line in wrap("Báo cáo đơn hàng · $rangeLabel", headingPaint, contentWidth)) {
                    canvas.drawText(line, MARGIN, y, headingPaint); y += 18f
                }
                shop.address?.takeIf { it.isNotEmpty() }?.let { address ->
                    for (line in wrap(address, smallPaint, contentWidth)) {
                        canvas.drawText(line, MARGIN, y, smallPaint); y += 14f
                    }
                }
                shop.phone?.takeIf { it.isNotEmpty() }?.let { phone ->
                    for (line in wrap("Điện thoại: $phone", smallPaint, contentWidth)) {
                        canvas.drawText(line, MARGIN, y, smallPaint); y += 14f
                    }
                }
                y += 4f
                canvas.drawText("Số đơn đã thanh toán: ${totals.paidCount}", MARGIN, y, bodyPaint); y += 15f
                canvas.drawText("Doanh thu (chỉ đơn đã thanh toán): ${Money.format(totals.paidRevenueVnd)}", MARGIN, y, bodyPaint); y += 15f
                canvas.drawText("Tổng giảm giá: ${Money.format(totals.paidDiscountVnd)}", MARGIN, y, bodyPaint); y += 15f
                canvas.drawText("Số đơn đã hủy (không tính doanh thu): ${totals.cancelledCount}", MARGIN, y, bodyPaint); y += 18f
                canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint); y += 16f
            }
        }

        fun ensureSpace(needed: Float) {
            if (page == null) startPage()
            if (y + needed > CONTENT_BOTTOM) {
                finishPage()
                startPage()
            }
        }

        fun drawLine(line: PdfLine) {
            ensureSpace(line.height)
            val canvas = page!!.canvas
            canvas.drawText(line.text, MARGIN, y, line.paint)
            if (line.rightText != null) {
                val rightPaint = line.rightPaint ?: line.paint
                canvas.drawText(line.rightText, PAGE_WIDTH - MARGIN - rightPaint.measureText(line.rightText), y, rightPaint)
            }
            y += line.height
        }

        /** Dựng khối một đơn thành các dòng đã xuống dòng: mã đơn + tổng, meta, sản phẩm, chi tiết thêm. */
        fun orderBlockLines(order: Order): List<PdfLine> {
            val lines = mutableListOf<PdfLine>()
            val totalText = Money.format(order.totalVnd)
            val codeWidth = monoPaint.measureText(order.displayOrderCode)
            val totalWidth = bodyPaint.measureText(totalText)
            if (codeWidth + totalWidth + 12f <= contentWidth) {
                lines += PdfLine(order.displayOrderCode, monoPaint, 15f, rightText = totalText, rightPaint = bodyPaint)
            } else {
                for (line in wrap(order.displayOrderCode, monoPaint, contentWidth)) {
                    lines += PdfLine(line, monoPaint, 15f)
                }
                lines += PdfLine("Tổng cộng: $totalText", bodyPaint, 15f)
            }
            val meta = "${BusinessDate.formatDisplayDateTime(order.createdAtUtc, shop.timezone)} · Quầy ${order.counterCode} · " +
                "${order.customerName ?: "Khách lẻ"} · ${order.paymentMethod.displayName} · ${OrderExport.statusText(order)}"
            for (line in wrap(meta, smallPaint, contentWidth)) {
                lines += PdfLine(line, smallPaint, 14f)
            }
            for (line in wrap(OrderExport.productsSummary(order), smallPaint, contentWidth)) {
                lines += PdfLine(line, smallPaint, 13f)
            }
            if (order.discountVnd > 0) {
                val discountText = "Tạm tính ${Money.format(order.subtotalVnd)} · Giảm giá -${Money.format(order.discountVnd)}"
                for (line in wrap(discountText, smallPaint, contentWidth)) {
                    lines += PdfLine(line, smallPaint, 13f)
                }
            }
            order.customerPhone?.takeIf { it.isNotEmpty() }?.let { phone ->
                for (line in wrap("SĐT khách: $phone", smallPaint, contentWidth)) {
                    lines += PdfLine(line, smallPaint, 13f)
                }
            }
            if (order.paymentMethod != PaymentMethod.CASH) {
                for (line in wrap("Nội dung CK: ${OrderExport.transferReference(order)}", smallPaint, contentWidth)) {
                    lines += PdfLine(line, smallPaint, 13f)
                }
            }
            order.cancellationReason?.takeIf { it.isNotEmpty() }?.let { reason ->
                for (line in wrap("Lý do hủy: $reason", smallPaint, contentWidth)) {
                    lines += PdfLine(line, smallPaint, 13f)
                }
            }
            return lines
        }

        startPage()
        if (sorted.isEmpty()) {
            drawLine(PdfLine("Không có đơn nào trong khoảng đã chọn.", bodyPaint, 15f))
        }
        val fullPageHeight = CONTENT_BOTTOM - PAGE_TOP
        for (order in sorted) {
            val blockLines = orderBlockLines(order)
            val blockHeight = blockLines.sumOf { it.height.toDouble() }.toFloat() + 13f
            // Khối vừa một trang nhưng không vừa phần còn lại: sang trang mới để khối không bị cắt đôi.
            // Khối cao hơn một trang: vẽ theo từng dòng, drawLine tự sang trang khi hết chỗ.
            if (blockHeight <= fullPageHeight && y + blockHeight > CONTENT_BOTTOM) {
                finishPage()
                startPage()
            }
            for (line in blockLines) drawLine(line)
            ensureSpace(13f)
            val canvas = page!!.canvas
            y += 3f
            canvas.drawLine(MARGIN, y, PAGE_WIDTH - MARGIN, y, linePaint)
            y += 10f
        }
        finishPage()

        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "bao-cao-don-hang-${System.currentTimeMillis()}.pdf")
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }
}
