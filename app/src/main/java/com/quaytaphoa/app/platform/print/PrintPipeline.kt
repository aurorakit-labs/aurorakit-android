package com.quaytaphoa.app.platform.print

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import com.quaytaphoa.app.domain.Money
import com.quaytaphoa.app.domain.PaymentMethod
import com.quaytaphoa.app.domain.Receipt
import java.io.ByteArrayOutputStream

/**
 * Print pipeline (domain-v1 section 9):
 * Receipt -> Template (text layout / bitmap) -> PrintService -> Driver (ESC/POS)
 * -> Transport (BLE/SPP/LAN). Vietnamese text uses the bitmap fallback by
 * default because most thermal printers lack Vietnamese code pages.
 */

object EscPos {
    val INIT = byteArrayOf(0x1B, 0x40)
    val ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)
    val ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)
    val BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)
    val BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)
    val FEED_AND_CUT = byteArrayOf(0x1B, 0x64, 0x03, 0x1D, 0x56, 0x42, 0x00)
    val LINE_FEED = byteArrayOf(0x0A)

    fun text(line: String): ByteArray = line.toByteArray(Charsets.US_ASCII) + LINE_FEED

    /** QR ESC/POS gốc (GS ( k) cho chế độ chữ native; bitmap đã chứa QR trong ảnh. */
    fun qr(payload: String): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(ALIGN_CENTER)
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00)) // model 2
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, 0x08)) // cỡ module 8
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x31)) // sửa lỗi M
        val bytes = payload.toByteArray(Charsets.UTF_8)
        val storeLength = bytes.size + 3
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, (storeLength and 0xFF).toByte(), ((storeLength ushr 8) and 0xFF).toByte(), 0x31, 0x50, 0x30))
        out.write(bytes)
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30)) // in QR
        out.write(ALIGN_LEFT)
        out.write(LINE_FEED)
        return out.toByteArray()
    }

    /** ESC/POS raster image (GS v 0) for a monochrome bitmap. */
    fun rasterImage(bitmap: Bitmap): ByteArray {
        val width = bitmap.width
        val height = bitmap.height
        val bytesPerRow = (width + 7) / 8
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x1D, 0x76, 0x30, 0x00))
        out.write(bytesPerRow and 0xFF)
        out.write((bytesPerRow ushr 8) and 0xFF)
        out.write(height and 0xFF)
        out.write((height ushr 8) and 0xFF)
        val pixels = IntArray(width * height)
        bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
        for (y in 0 until height) {
            var x = 0
            while (x < width) {
                var byte = 0
                for (bit in 0 until 8) {
                    val px = x + bit
                    val dark = px < width && isDark(pixels[y * width + px], px, y)
                    if (dark) byte = byte or (0x80 ushr bit)
                }
                out.write(byte)
                x += 8
            }
        }
        return out.toByteArray()
    }

    /** Ma trận Bayer 4x4 cho dithering khi chuyển đơn sắc: vùng xám (watermark) thành chấm mờ. */
    private val bayer4x4 = arrayOf(
        intArrayOf(0, 8, 2, 10),
        intArrayOf(12, 4, 14, 6),
        intArrayOf(3, 11, 1, 9),
        intArrayOf(15, 7, 13, 5),
    )

    private fun luminance(pixel: Int): Double {
        val r = Color.red(pixel); val g = Color.green(pixel); val b = Color.blue(pixel)
        return 0.299 * r + 0.587 * g + 0.114 * b
    }

    private fun isDark(pixel: Int, x: Int, y: Int): Boolean {
        val threshold = (bayer4x4[y % 4][x % 4] + 0.5) * 255.0 / 16.0
        return luminance(pixel) < threshold
    }

    fun dotsForPaper(paperWidthMm: Int): Int = if (paperWidthMm >= 80) 576 else 384
}

/** Khối nội dung phiếu dùng chung cho bitmap nhiệt, PDF và chữ native. */
sealed class ReceiptBlock {
    data class Center(val text: String, val style: ReceiptStyle) : ReceiptBlock()
    data class Row(val left: String, val right: String, val style: ReceiptStyle) : ReceiptBlock()
    data class Wrapped(val text: String, val style: ReceiptStyle) : ReceiptBlock()
    object Divider : ReceiptBlock()
    /** Vạch căn mép cho bản in thử: đường kẻ hết chiều rộng nội dung để nhìn là biết fit khổ giấy chưa. */
    object EdgeCheck : ReceiptBlock()
    data class Qr(val payload: String) : ReceiptBlock()
}

enum class ReceiptStyle { TITLE, HEADING, BODY, BOLD, SMALL }

object ReceiptLayout {
    fun blocks(receipt: Receipt): List<ReceiptBlock> {
        val blocks = mutableListOf<ReceiptBlock>()
        if (receipt.isTestPrint) blocks += ReceiptBlock.EdgeCheck
        blocks += ReceiptBlock.Center(receipt.shopName, ReceiptStyle.TITLE)
        receipt.shopAddress?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Center(it, ReceiptStyle.SMALL) }
        receipt.shopPhone?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Center("Điện thoại: $it", ReceiptStyle.SMALL) }
        blocks += ReceiptBlock.Center(if (receipt.isPaymentSlip) "PHIẾU THANH TOÁN VIETQR" else "PHIẾU BÁN HÀNG", ReceiptStyle.HEADING)
        blocks += ReceiptBlock.Row("Mã đơn", receipt.orderCode, ReceiptStyle.BOLD)
        blocks += ReceiptBlock.Row("Thời gian", receipt.dateTimeText, ReceiptStyle.BODY)
        blocks += ReceiptBlock.Row("Quầy", receipt.counterName ?: "", ReceiptStyle.BODY)
        blocks += ReceiptBlock.Row("Trạng thái", receipt.statusText, ReceiptStyle.BODY)
        blocks += ReceiptBlock.Row("Khách hàng", receipt.customerName ?: "Khách lẻ", ReceiptStyle.BODY)
        receipt.customerPhone?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Row("SĐT khách", it, ReceiptStyle.BODY) }
        receipt.customerNote?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Wrapped("Ghi chú: $it", ReceiptStyle.BODY) }
        blocks += ReceiptBlock.Divider
        for (line in receipt.lines) {
            blocks += ReceiptBlock.Wrapped(line.name, ReceiptStyle.BOLD)
            line.barcode?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Wrapped("Mã: $it", ReceiptStyle.SMALL) }
            blocks += ReceiptBlock.Row("${Money.format(line.unitPriceVnd)} × ${line.quantity}", Money.format(line.lineTotalVnd), ReceiptStyle.BODY)
        }
        blocks += ReceiptBlock.Divider
        blocks += ReceiptBlock.Row("Tạm tính", Money.format(receipt.subtotalVnd), ReceiptStyle.BODY)
        if (receipt.discountVnd > 0) blocks += ReceiptBlock.Row("Giảm giá", "-" + Money.format(receipt.discountVnd), ReceiptStyle.BODY)
        blocks += ReceiptBlock.Row("TỔNG CỘNG", Money.format(receipt.totalVnd), ReceiptStyle.BOLD)
        when (receipt.paymentMethod) {
            PaymentMethod.CASH -> {
                blocks += ReceiptBlock.Row("Thanh toán", "Tiền mặt", ReceiptStyle.BODY)
                blocks += ReceiptBlock.Row("Khách đưa", Money.format(receipt.cashReceivedVnd ?: 0), ReceiptStyle.BODY)
                blocks += ReceiptBlock.Row("Tiền thừa", Money.format(receipt.changeVnd ?: 0), ReceiptStyle.BODY)
            }
            PaymentMethod.TRANSFER, PaymentMethod.VIETQR -> {
                blocks += ReceiptBlock.Row("Thanh toán", receipt.paymentMethod.displayName, ReceiptStyle.BODY)
                receipt.paymentBankName?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Row("Ngân hàng nhận", it, ReceiptStyle.BODY) }
                receipt.paymentAccountName?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Row("Chủ tài khoản", it, ReceiptStyle.BODY) }
                receipt.paymentAccountLast4?.takeIf { it.isNotEmpty() }?.let { blocks += ReceiptBlock.Row("Tài khoản nhận", "••••$it", ReceiptStyle.BODY) }
                blocks += ReceiptBlock.Wrapped("Nội dung chuyển khoản: ${receipt.paymentReference ?: receipt.orderCode}", ReceiptStyle.BODY)
                // Ảnh QR chỉ in trên phiếu thanh toán chưa thanh toán; đơn đã thanh toán dùng watermark.
                if (receipt.showsQr) {
                    blocks += ReceiptBlock.Qr(receipt.vietQrPayload!!)
                    blocks += ReceiptBlock.Center("Quét VietQR để thanh toán", ReceiptStyle.SMALL)
                    blocks += ReceiptBlock.Center("Số tiền: ${Money.format(receipt.totalVnd)}", ReceiptStyle.SMALL)
                }
            }
        }
        if (receipt.isCancelled) {
            blocks += ReceiptBlock.Wrapped("ĐÃ HỦY: ${receipt.cancellationReason ?: ""}", ReceiptStyle.BOLD)
        }
        blocks += ReceiptBlock.Divider
        blocks += ReceiptBlock.Center("Cảm ơn quý khách!", ReceiptStyle.BODY)
        blocks += ReceiptBlock.Center("Phiếu bán hàng — không phải hóa đơn điện tử thuế.", ReceiptStyle.SMALL)
        blocks += ReceiptBlock.Center("Mã đối soát: ${receipt.orderCode}", ReceiptStyle.SMALL)
        if (receipt.isTestPrint) blocks += ReceiptBlock.EdgeCheck
        return blocks
    }

    /** Dòng chữ cho máy in native/PDF text: luôn xuống dòng theo độ rộng, không cắt tiền/mã đơn. */
    fun textLines(receipt: Receipt, paperWidthMm: Int): List<String> {
        val width = if (paperWidthMm >= 80) 42 else 32
        fun wrap(text: String, maxWidth: Int): List<String> {
            val lines = mutableListOf<String>()
            for (paragraph in text.split("\n")) {
                var current = ""
                for (rawWord in paragraph.split(" ")) {
                    var word = rawWord
                    while (word.length > maxWidth) {
                        if (current.isNotEmpty()) { lines += current; current = "" }
                        lines += word.take(maxWidth)
                        word = word.drop(maxWidth)
                    }
                    when {
                        current.isEmpty() -> current = word
                        current.length + 1 + word.length <= maxWidth -> current += " $word"
                        else -> { lines += current; current = word }
                    }
                }
                lines += current
            }
            return lines
        }
        fun centered(text: String): List<String> = wrap(text, width).map { line ->
            " ".repeat(maxOf(0, (width - line.length) / 2)) + line
        }
        fun row(left: String, right: String): List<String> {
            if (right.length > width * 52 / 100) {
                // Giá trị phải rộng hơn ~52% khổ giấy: nhãn một phần, giá trị xuống dòng căn phải.
                return wrap(left, width) + wrap(right, width).map { line ->
                    " ".repeat(maxOf(0, width - line.length)) + line
                }
            }
            val leftWidth = width - right.length - 1
            val lines = wrap(left, leftWidth).toMutableList()
            if (lines.isEmpty()) lines += ""
            val last = lines.removeAt(lines.lastIndex)
            val space = maxOf(1, width - last.length - right.length)
            lines += last + " ".repeat(space) + right
            return lines
        }
        val out = mutableListOf<String>()
        for (block in blocks(receipt)) {
            when (block) {
                is ReceiptBlock.Center -> out += centered(block.text)
                is ReceiptBlock.Wrapped -> out += wrap(block.text, width)
                is ReceiptBlock.Row -> out += row(block.left, block.right)
                ReceiptBlock.Divider -> out += "-".repeat(width)
                ReceiptBlock.EdgeCheck -> {
                    out += "=".repeat(width)
                    out += centered("Vạch căn mép khổ ${if (paperWidthMm >= 80) 80 else 58}mm")
                }
                is ReceiptBlock.Qr -> out += centered("[Mã VietQR in kèm]")
            }
        }
        // Chế độ chữ native không vẽ được watermark chéo: in dấu trạng thái rõ ràng cuối phiếu.
        receipt.watermarkText?.let { out += centered("*** $it ***") }
        return out
    }
}

/** Renders a receipt to a monochrome bitmap (Vietnamese-safe fallback). Đo chữ thật, xuống dòng. */
object BitmapReceiptRenderer {
    fun render(receipt: Receipt, paperWidthMm: Int): Bitmap {
        val width = EscPos.dotsForPaper(paperWidthMm)
        val scale = width / 384f
        // Lề an toàn hai bên để nội dung luôn nằm trọn trong khổ giấy thật.
        val padding = if (paperWidthMm >= 80) 28f else 20f
        val contentWidth = width - padding * 2
        val paints = mapOf(
            ReceiptStyle.TITLE to Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 27f * scale; isFakeBoldText = true; color = Color.BLACK },
            ReceiptStyle.HEADING to Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 23f * scale; isFakeBoldText = true; color = Color.BLACK },
            ReceiptStyle.BODY to Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 21f * scale; color = Color.BLACK },
            ReceiptStyle.BOLD to Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 21f * scale; isFakeBoldText = true; color = Color.BLACK },
            ReceiptStyle.SMALL to Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 17f * scale; color = Color.BLACK },
        )
        fun lineHeight(style: ReceiptStyle): Float = paints.getValue(style).textSize * 1.32f
        fun wrap(text: String, paint: Paint, maxWidth: Float): List<String> {
            val lines = mutableListOf<String>()
            for (paragraph in text.split("\n")) {
                var current = ""
                for (rawWord in paragraph.split(" ")) {
                    var word = rawWord
                    while (paint.measureText(word) > maxWidth && word.length > 1) {
                        var prefix = ""
                        for (ch in word) {
                            if (paint.measureText(prefix + ch) > maxWidth) break
                            prefix += ch
                        }
                        if (prefix.isEmpty()) prefix = word.take(1)
                        if (current.isNotEmpty()) { lines += current; current = "" }
                        lines += prefix
                        word = word.drop(prefix.length)
                    }
                    when {
                        current.isEmpty() -> current = word
                        paint.measureText("$current $word") <= maxWidth -> current += " $word"
                        else -> { lines += current; current = word }
                    }
                }
                lines += current
            }
            return if (lines.isEmpty()) listOf("") else lines
        }

        val blocks = ReceiptLayout.blocks(receipt)
        val qrSize = if (paperWidthMm >= 80) 300f else 230f
        var height = padding * 2
        for (block in blocks) {
            height += when (block) {
                is ReceiptBlock.Center -> wrap(block.text, paints.getValue(block.style), contentWidth).size * lineHeight(block.style)
                is ReceiptBlock.Wrapped -> wrap(block.text, paints.getValue(block.style), contentWidth).size * lineHeight(block.style)
                is ReceiptBlock.Row -> {
                    val paint = paints.getValue(block.style)
                    val rightWidth = paint.measureText(block.right)
                    if (rightWidth > contentWidth * 0.52f) {
                        (wrap(block.left, paint, contentWidth).size +
                            wrap(block.right, paint, contentWidth).size) * lineHeight(block.style)
                    } else {
                        val leftWidth = contentWidth - rightWidth - 12f
                        wrap(block.left, paint, leftWidth).size * lineHeight(block.style)
                    }
                }
                ReceiptBlock.Divider -> lineHeight(ReceiptStyle.BODY) * 0.75f
                ReceiptBlock.EdgeCheck -> lineHeight(ReceiptStyle.SMALL) * 1.9f
                is ReceiptBlock.Qr -> qrSize + lineHeight(ReceiptStyle.SMALL)
            }
        }

        val bitmap = Bitmap.createBitmap(width, height.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        drawWatermark(canvas, receipt.watermarkText, width.toFloat(), height)
        var y = padding
        for (block in blocks) {
            when (block) {
                is ReceiptBlock.Center -> {
                    val paint = paints.getValue(block.style)
                    for (line in wrap(block.text, paint, contentWidth)) {
                        val x = padding + maxOf(0f, (contentWidth - paint.measureText(line)) / 2f)
                        canvas.drawText(line, x, y + paint.textSize, paint)
                        y += lineHeight(block.style)
                    }
                }
                is ReceiptBlock.Wrapped -> {
                    val paint = paints.getValue(block.style)
                    for (line in wrap(block.text, paint, contentWidth)) {
                        canvas.drawText(line, padding, y + paint.textSize, paint)
                        y += lineHeight(block.style)
                    }
                }
                is ReceiptBlock.Row -> {
                    val paint = paints.getValue(block.style)
                    val rightWidth = paint.measureText(block.right)
                    if (rightWidth > contentWidth * 0.52f) {
                        // Giá trị phải rộng hơn ~52% nội dung: nhãn một phần, giá trị xuống dòng căn phải, không cắt mép.
                        for (line in wrap(block.left, paint, contentWidth)) {
                            canvas.drawText(line, padding, y + paint.textSize, paint)
                            y += lineHeight(block.style)
                        }
                        for (line in wrap(block.right, paint, contentWidth)) {
                            canvas.drawText(line, width - padding - paint.measureText(line), y + paint.textSize, paint)
                            y += lineHeight(block.style)
                        }
                    } else {
                        val leftWidth = contentWidth - rightWidth - 12f
                        val lines = wrap(block.left, paint, leftWidth)
                        val rowTop = y
                        for (line in lines) {
                            canvas.drawText(line, padding, y + paint.textSize, paint)
                            y += lineHeight(block.style)
                        }
                        canvas.drawText(block.right, width - padding - rightWidth, rowTop + paint.textSize, paint)
                    }
                }
                ReceiptBlock.Divider -> {
                    val paint = paints.getValue(ReceiptStyle.BODY)
                    val lineY = y + lineHeight(ReceiptStyle.BODY) * 0.35f
                    canvas.drawLine(padding, lineY, width - padding, lineY, paint)
                    y += lineHeight(ReceiptStyle.BODY) * 0.75f
                }
                ReceiptBlock.EdgeCheck -> {
                    val small = paints.getValue(ReceiptStyle.SMALL)
                    val linePaint = Paint().apply { color = Color.BLACK; strokeWidth = 3f }
                    val lineY = y + lineHeight(ReceiptStyle.SMALL) * 0.4f
                    canvas.drawLine(padding, lineY, width - padding, lineY, linePaint)
                    canvas.drawLine(padding, lineY - 8f, padding, lineY + 8f, linePaint)
                    canvas.drawLine(width - padding, lineY - 8f, width - padding, lineY + 8f, linePaint)
                    val label = "Vạch căn mép · khổ ${if (paperWidthMm >= 80) 80 else 58}mm"
                    val labelWidth = small.measureText(label)
                    canvas.drawText(label, padding + maxOf(0f, (contentWidth - labelWidth) / 2f), y + lineHeight(ReceiptStyle.SMALL) * 1.5f, small)
                    y += lineHeight(ReceiptStyle.SMALL) * 1.9f
                }
                is ReceiptBlock.Qr -> {
                    val qr = com.quaytaphoa.app.platform.share.QrCode.bitmap(block.payload, (qrSize * 3).toInt())
                    val x = (width - qrSize) / 2f
                    canvas.drawBitmap(qr, null, android.graphics.RectF(x, y, x + qrSize, y + qrSize), null)
                    y += qrSize + lineHeight(ReceiptStyle.SMALL)
                }
            }
        }
        return bitmap
    }

    /**
     * Chữ chìm chéo xám nhạt phía sau nội dung. Khi chuyển đơn sắc bằng dithering Bayer,
     * vùng xám thành chấm mờ nên vẫn đọc được chữ chính và thấy watermark trên giấy nhiệt.
     */
    private fun drawWatermark(canvas: Canvas, text: String?, width: Float, height: Float) {
        if (text.isNullOrEmpty()) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(195, 195, 195)
            isFakeBoldText = true
            textSize = width * 0.105f
            letterSpacing = 0.06f
        }
        val textWidth = paint.measureText(text)
        val positions = listOf(0.30f, 0.55f, 0.80f)
        for (fraction in positions) {
            val cy = height * fraction
            canvas.save()
            canvas.rotate(-28f, width / 2f, cy)
            canvas.drawText(text, (width - textWidth) / 2f, cy, paint)
            canvas.restore()
        }
    }
}

/** Template step: receipt -> ESC/POS bytes for a printer profile. */
object ReceiptTemplate {
    fun render(receipt: Receipt, paperWidthMm: Int, useBitmapFallback: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(EscPos.INIT)
        if (useBitmapFallback) {
            out.write(EscPos.ALIGN_CENTER)
            out.write(EscPos.rasterImage(BitmapReceiptRenderer.render(receipt, paperWidthMm)))
        } else {
            // Native text path: strip diacritics for printers without Vietnamese code pages.
            out.write(EscPos.ALIGN_LEFT)
            for (line in ReceiptLayout.textLines(receipt, paperWidthMm)) {
                if (line.contains("[Mã VietQR in kèm]") && receipt.vietQrPayload != null) {
                    out.write(EscPos.qr(receipt.vietQrPayload))
                } else {
                    out.write(EscPos.text(stripDiacritics(line)))
                }
            }
        }
        out.write(EscPos.FEED_AND_CUT)
        return out.toByteArray()
    }

    fun stripDiacritics(text: String): String {
        val normalized = java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFD)
        return normalized.replace(Regex("\\p{Mn}+"), "").replace('đ', 'd').replace('Đ', 'D')
    }
}

interface PrintTransport {
    /** Send bytes; throws on failure. Return value false means outcome unknown (e.g. link dropped mid-send). */
    suspend fun send(address: String, bytes: ByteArray): Boolean
}

sealed class PrintOutcome {
    /** Đã gửi thành công; [printerName] là máy in thực tế đã in (sau khi có thể đã thử máy dự phòng). */
    data class Sent(val printerName: String? = null) : PrintOutcome()
    object Unknown : PrintOutcome()
    data class Failed(val errorCode: String, val message: String) : PrintOutcome()
}
