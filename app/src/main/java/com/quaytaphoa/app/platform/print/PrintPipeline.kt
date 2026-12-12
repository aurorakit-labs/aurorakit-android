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
                    val dark = px < width && isDark(pixels[y * width + px])
                    if (dark) byte = byte or (0x80 ushr bit)
                }
                out.write(byte)
                x += 8
            }
        }
        return out.toByteArray()
    }

    private fun isDark(pixel: Int): Boolean {
        val r = Color.red(pixel); val g = Color.green(pixel); val b = Color.blue(pixel)
        return (0.299 * r + 0.587 * g + 0.114 * b) < 128
    }

    fun dotsForPaper(paperWidthMm: Int): Int = if (paperWidthMm >= 80) 576 else 384
}

/** Renders a receipt to a monochrome bitmap (Vietnamese-safe fallback). */
object BitmapReceiptRenderer {
    fun render(receipt: Receipt, paperWidthMm: Int): Bitmap {
        val width = EscPos.dotsForPaper(paperWidthMm)
        val scale = width / 384f
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f * scale; isFakeBoldText = true; color = Color.BLACK }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 24f * scale; color = Color.BLACK }
        val boldPaint = Paint(bodyPaint).apply { isFakeBoldText = true }
        val smallPaint = Paint(bodyPaint).apply { textSize = 20f * scale }
        val lineHeight = 32f * scale
        val padding = 12f * scale

        // First pass: measure height.
        var height = padding * 2
        height += lineHeight * 3 // shop, title, datetime
        height += lineHeight // divider
        height += lineHeight * receipt.lines.size * 2
        height += lineHeight // divider
        height += lineHeight * 3 // subtotal, discount, total
        height += lineHeight * 2 // payment lines
        if (receipt.isCancelled) height += lineHeight * 2
        height += lineHeight * 2 // thanks + spacing

        val bitmap = Bitmap.createBitmap(width, height.toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        var y = padding + lineHeight * 0.8f

        fun center(text: String, paint: Paint) {
            val x = (width - paint.measureText(text)) / 2f
            canvas.drawText(text, x, y, paint)
            y += lineHeight
        }

        fun leftRight(left: String, right: String, paint: Paint = bodyPaint) {
            canvas.drawText(left, padding, y, paint)
            canvas.drawText(right, width - padding - paint.measureText(right), y, paint)
            y += lineHeight
        }

        fun divider() {
            canvas.drawLine(padding, y - lineHeight * 0.4f, width - padding, y - lineHeight * 0.4f, bodyPaint)
            y += lineHeight * 0.6f
        }

        center(receipt.shopName.uppercase(), titlePaint)
        center("Phiếu bán hàng ${receipt.receiptNumber}", boldPaint)
        center(receipt.dateTimeText, smallPaint)
        divider()
        for (line in receipt.lines) {
            canvas.drawText("${line.name} x${line.quantity}", padding, y, bodyPaint); y += lineHeight
            leftRight("  ${Money.format(line.unitPriceVnd)}", Money.format(line.lineTotalVnd))
        }
        divider()
        leftRight("Tạm tính", Money.format(receipt.subtotalVnd))
        if (receipt.discountVnd > 0) leftRight("Giảm giá", "-${Money.format(receipt.discountVnd)}")
        leftRight("TỔNG", Money.format(receipt.totalVnd), boldPaint)
        when (receipt.paymentMethod) {
            PaymentMethod.CASH -> {
                leftRight("Tiền mặt", Money.format(receipt.cashReceivedVnd ?: 0))
                leftRight("Tiền thừa", Money.format(receipt.changeVnd ?: 0))
            }
            PaymentMethod.TRANSFER -> {
                canvas.drawText("Chuyển khoản (đã nhận đủ)", padding, y, bodyPaint); y += lineHeight
            }
        }
        if (receipt.isCancelled) {
            center("*** ĐƠN ĐÃ HỦY ***", boldPaint)
            receipt.cancellationReason?.let { canvas.drawText("Lý do: $it", padding, y, bodyPaint); y += lineHeight }
        }
        center("Cảm ơn quý khách!", bodyPaint)
        center("Phiếu bán hàng — không phải hóa đơn điện tử thuế", smallPaint)
        return bitmap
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
            out.write(EscPos.ALIGN_CENTER)
            out.write(EscPos.BOLD_ON)
            out.write(EscPos.text(stripDiacritics(receipt.shopName.uppercase())))
            out.write(EscPos.BOLD_OFF)
            out.write(EscPos.text("Phieu ban hang ${receipt.receiptNumber}"))
            out.write(EscPos.text(receipt.dateTimeText))
            out.write(EscPos.ALIGN_LEFT)
            out.write(EscPos.text("--------------------------------"))
            for (line in receipt.lines) {
                out.write(EscPos.text("${stripDiacritics(line.name)} x${line.quantity}"))
                out.write(EscPos.text("  ${Money.format(line.unitPriceVnd)}  ${Money.format(line.lineTotalVnd)}"))
            }
            out.write(EscPos.text("--------------------------------"))
            out.write(EscPos.text("Tam tinh: ${Money.format(receipt.subtotalVnd)}"))
            if (receipt.discountVnd > 0) out.write(EscPos.text("Giam gia: -${Money.format(receipt.discountVnd)}"))
            out.write(EscPos.BOLD_ON)
            out.write(EscPos.text("TONG: ${Money.format(receipt.totalVnd)}"))
            out.write(EscPos.BOLD_OFF)
            if (receipt.isCancelled) out.write(EscPos.text("*** DON DA HUY ***"))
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
    object Sent : PrintOutcome()
    object Unknown : PrintOutcome()
    data class Failed(val errorCode: String, val message: String) : PrintOutcome()
}
