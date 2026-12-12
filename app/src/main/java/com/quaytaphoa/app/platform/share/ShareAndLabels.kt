package com.quaytaphoa.app.platform.share

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.quaytaphoa.app.domain.Code128
import com.quaytaphoa.app.domain.Money
import com.quaytaphoa.app.domain.Product
import com.quaytaphoa.app.domain.Receipt
import com.quaytaphoa.app.domain.ReceiptFactory
import com.quaytaphoa.app.platform.print.BitmapReceiptRenderer
import java.io.File
import java.io.FileOutputStream

object QrCode {
    fun bitmap(content: String, sizePx: Int = 512): Bitmap {
        val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx)
        val bitmap = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bitmap.setPixel(x, y, if (matrix[x, y]) Color.BLACK else Color.WHITE)
            }
        }
        return bitmap
    }
}

object Code128Bitmap {
    fun bitmap(code: String, widthPx: Int = 640, heightPx: Int = 160): Bitmap {
        val modules = Code128.encodeModules(code)
        val bitmap = Bitmap.createBitmap(widthPx, heightPx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val paint = Paint().apply { color = Color.BLACK }
        val moduleWidth = widthPx.toFloat() / modules.size
        modules.forEachIndexed { index, isBar ->
            if (isBar) {
                canvas.drawRect(index * moduleWidth, 0f, (index + 1) * moduleWidth, heightPx.toFloat(), paint)
            }
        }
        return bitmap
    }
}

/** Product label (S07): name, price, Code128 or QR. Exportable as PNG/PDF. */
object LabelRenderer {
    enum class Kind { CODE128, QR }

    fun render(product: Product, kind: Kind): Bitmap {
        val width = 640
        val height = if (kind == Kind.QR) 560 else 420
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(Color.WHITE)
        val title = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 40f; isFakeBoldText = true; color = Color.BLACK }
        val price = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 44f; isFakeBoldText = true; color = Color.BLACK }
        val small = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 30f; color = Color.BLACK }
        var y = 64f
        canvas.drawText(product.name.take(28), 24f, y, title); y += 56f
        canvas.drawText(Money.format(product.priceVnd), 24f, y, price); y += 32f
        val code = product.primaryBarcode ?: product.id.take(12)
        when (kind) {
            Kind.CODE128 -> {
                val barcode = Code128Bitmap.bitmap(code, width - 48, 150)
                canvas.drawBitmap(barcode, 24f, y, null); y += 170f
                val textWidth = small.measureText(code)
                canvas.drawText(code, (width - textWidth) / 2f, y + 36f, small)
            }
            Kind.QR -> {
                val qr = QrCode.bitmap(code, 320)
                canvas.drawBitmap(qr, (width - 320) / 2f, y, null); y += 340f
                val textWidth = small.measureText(code)
                canvas.drawText(code, (width - textWidth) / 2f, y + 36f, small)
            }
        }
        return bitmap
    }

    fun exportPng(context: Context, product: Product, kind: Kind): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "tem-${product.primaryBarcode ?: product.id.take(8)}.png")
        FileOutputStream(file).use { out ->
            render(product, kind).compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        return file
    }

    fun exportPdf(context: Context, products: List<Product>, kind: Kind): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "tem-san-pham.pdf")
        val document = PdfDocument()
        // A4-ish page 595x842pt, 2 columns of labels.
        val pageWidth = 595
        val pageHeight = 842
        val labelWidth = 270
        val labelHeight = 180
        var pageNumber = 1
        var index = 0
        while (index < products.size) {
            val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, pageNumber).create()
            val page = document.startPage(pageInfo)
            var y = 24
            while (y + labelHeight < pageHeight && index < products.size) {
                for (col in 0..1) {
                    if (index >= products.size) break
                    val label = render(products[index], kind)
                    val scaled = Bitmap.createScaledBitmap(label, labelWidth, labelHeight, true)
                    page.canvas.drawBitmap(scaled, (24 + col * (labelWidth + 16)).toFloat(), y.toFloat(), null)
                    index++
                }
                y += labelHeight + 16
            }
            document.finishPage(page)
            pageNumber++
        }
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        return file
    }
}

object ShareHelper {
    fun shareReceiptText(context: Context, receipt: Receipt) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, ReceiptFactory.toText(receipt))
            putExtra(Intent.EXTRA_SUBJECT, "Phiếu bán hàng ${receipt.receiptNumber}")
        }
        context.startActivity(Intent.createChooser(intent, "Chia sẻ phiếu bán hàng"))
    }

    fun shareReceiptPng(context: Context, receipt: Receipt) {
        val bitmap = BitmapReceiptRenderer.render(receipt, paperWidthMm = 80)
        val file = writePng(context, bitmap, "phieu-${receipt.orderCode}.png")
        shareFile(context, file, "image/png", "Chia sẻ phiếu bán hàng")
    }

    /** PDF phiếu khổ 420pt, chiều cao theo nội dung; layout đã xuống dòng nên không cắt số tiền. */
    fun shareReceiptPdf(context: Context, receipt: Receipt) {
        val bitmap = BitmapReceiptRenderer.render(receipt, paperWidthMm = 80)
        val pageWidth = 420
        val pageHeight = maxOf(320, bitmap.height * pageWidth / maxOf(1, bitmap.width))
        val document = android.graphics.pdf.PdfDocument()
        val page = document.startPage(
            android.graphics.pdf.PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create(),
        )
        page.canvas.drawColor(android.graphics.Color.WHITE)
        page.canvas.drawBitmap(bitmap, null, android.graphics.RectF(0f, 0f, pageWidth.toFloat(), pageHeight.toFloat()), null)
        document.finishPage(page)
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, "phieu-${receipt.orderCode}.pdf")
        FileOutputStream(file).use { document.writeTo(it) }
        document.close()
        shareFile(context, file, "application/pdf", "Chia sẻ phiếu PDF")
    }

    fun shareFile(context: Context, file: File, mimeType: String, title: String) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, title))
    }

    fun writePng(context: Context, bitmap: Bitmap, name: String): File {
        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
        val file = File(dir, name)
        FileOutputStream(file).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return file
    }
}
