package com.quaytaphoa.app

import com.quaytaphoa.app.domain.ImportParseResult
import com.quaytaphoa.app.domain.ProductCsvParser
import com.quaytaphoa.app.domain.ProductCsvTemplate
import com.quaytaphoa.app.domain.ProductImportPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductImportTest {

    @Test
    fun templateParsesCleanly() {
        val result = ProductCsvParser.parse(ProductCsvTemplate.templateText())
        assertTrue(result is ImportParseResult.Parsed)
        val parsed = result as ImportParseResult.Parsed
        assertEquals(3, parsed.rows.size)
        assertEquals(0, parsed.errors.size)
        assertEquals("Mì Hảo Hảo", parsed.rows[0].name)
        assertEquals(4500L, parsed.rows[0].priceVnd)
        assertEquals("000001", parsed.rows[0].barcode)
    }

    @Test
    fun quotedCommaCrlfBomAndDottedPrice() {
        val csv = "\uFEFFten_san_pham,gia_ban,ma_vach,mo_ta\r\n" +
            "\"Bánh, kẹo\",4.500 đ,000009,\"Ngon \"\"đặc biệt\"\"\"\r\n" +
            "Trà đá,5000,,\r\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        assertEquals(2, result.rows.size)
        assertEquals("Bánh, kẹo", result.rows[0].name)
        assertEquals(4500L, result.rows[0].priceVnd)
        assertEquals("Ngon \"đặc biệt\"", result.rows[0].description)
        assertEquals(null, result.rows[1].barcode)
    }

    @Test
    fun duplicateBarcodeInFileIsLineError() {
        val csv = "ten_san_pham,gia_ban,ma_vach,mo_ta\n" +
            "A,1000,000001,\n" +
            "B,2000,000001,\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        assertEquals(1, result.rows.size)
        assertEquals(1, result.errors.size)
        assertEquals(3, result.errors[0].lineNumber)
        assertTrue(result.errors[0].reason.contains("dòng 2"))
    }

    @Test
    fun invalidPriceAndEmptyNameAreLineErrors() {
        val csv = "ten_san_pham,gia_ban,ma_vach,mo_ta\n" +
            ",1000,,\n" +
            "B,0,,\n" +
            "C,abc,,\n" +
            "D,3000,,\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        assertEquals(1, result.rows.size)
        assertEquals(3, result.errors.size)
        assertEquals(listOf(2, 3, 4), result.errors.map { it.lineNumber })
    }

    @Test
    fun semicolonDelimiterFromExcelViVn() {
        val csv = "ten_san_pham;gia_ban;ma_vach;mo_ta\n" +
            "Mì Hảo Hảo;4.500;000001;Mì gói, vị tôm\n" +
            "Coca-Cola;10000;000002;Nước ngọt\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        assertEquals(2, result.rows.size)
        assertEquals(0, result.errors.size)
        assertEquals(4500L, result.rows[0].priceVnd)
        assertEquals("Mì gói, vị tôm", result.rows[0].description)
    }

    @Test
    fun headerFlexibilityTwoToFourColumns() {
        // 2 cột: thiếu ma_vach/mo_ta vẫn được.
        val twoCols = ProductCsvParser.parse("ten_san_pham,gia_ban\nKẹo,2000\n") as ImportParseResult.Parsed
        assertEquals(1, twoCols.rows.size)
        assertNull(twoCols.rows[0].barcode)
        assertNull(twoCols.rows[0].description)

        // 3 cột, tiêu đề có dấu tiếng Việt + khoảng trắng + hoa/thường lẫn lộn.
        val threeCols = ProductCsvParser.parse("Tên sản phẩm;Giá bán;Mã vạch\nKẹo;2000;000777\n") as ImportParseResult.Parsed
        assertEquals(1, threeCols.rows.size)
        assertEquals("000777", threeCols.rows[0].barcode)

        // Hơn 4 cột bị từ chối.
        val fiveCols = ProductCsvParser.parse("ten_san_pham,gia_ban,ma_vach,mo_ta,ghi_chu\nA,1000,,,x\n")
        assertTrue(fiveCols is ImportParseResult.HeaderError)

        // Sai thứ tự cột bị từ chối.
        val wrongOrder = ProductCsvParser.parse("gia_ban,ten_san_pham\n1000,A\n")
        assertTrue(wrongOrder is ImportParseResult.HeaderError)
    }

    @Test
    fun excelTextBarcodeWrapperIsStripped() {
        val csv = "ten_san_pham,gia_ban,ma_vach,mo_ta\n" +
            "Mì Hảo Hảo,4500,=\"000001\",Mì gói\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        assertEquals("000001", result.rows[0].barcode)
        // File mẫu dùng dạng text Excel cho mã vạch ví dụ.
        assertTrue(ProductCsvTemplate.templateText().contains("=\"000001\""))
    }

    @Test
    fun importPriceRejectsDecimals() {
        assertEquals(4500L, ProductCsvParser.parseImportPrice("4500"))
        assertEquals(4500L, ProductCsvParser.parseImportPrice("4.500"))
        assertEquals(4500L, ProductCsvParser.parseImportPrice("4,500"))
        assertEquals(4500L, ProductCsvParser.parseImportPrice("4.500 đ"))
        assertEquals(4500L, ProductCsvParser.parseImportPrice("4500₫"))
        assertEquals(1_234_567L, ProductCsvParser.parseImportPrice("1.234.567"))
        assertNull(ProductCsvParser.parseImportPrice("4500.5"))
        assertNull(ProductCsvParser.parseImportPrice("4.5"))
        assertNull(ProductCsvParser.parseImportPrice("12.34"))
        assertNull(ProductCsvParser.parseImportPrice("abc"))
        assertNull(ProductCsvParser.parseImportPrice(""))

        // Qua parser: giá thập phân là lỗi theo dòng, không bị hiểu thành 45005.
        val csv = "ten_san_pham,gia_ban,ma_vach,mo_ta\n" +
            "A,4500.5,,\n" +
            "B,3000,,\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        assertEquals(1, result.rows.size)
        assertEquals(1, result.errors.size)
        assertEquals(2, result.errors[0].lineNumber)
    }

    @Test
    fun rowWithMoreFieldsThanHeaderIsLineError() {
        val csv = "ten_san_pham,gia_ban,ma_vach,mo_ta\n" +
            "A,1000,000001,Mô tả,thừa cột\n" +
            "B,2000,000002,\n" +
            "C,3000,000003,Mô tả,\n"
        val result = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        // Dòng 2 thừa cột nội dung → lỗi; dòng 4 chỉ thừa dấu phân cách cuối (cột trống) → vẫn nhận.
        assertEquals(2, result.rows.size)
        assertEquals(1, result.errors.size)
        assertEquals(2, result.errors[0].lineNumber)
    }

    @Test
    fun headerOnlyFileReportsNoProductRows() {
        val result = ProductCsvParser.parse("ten_san_pham,gia_ban,ma_vach,mo_ta\n")
        assertTrue(result is ImportParseResult.HeaderError)
        assertTrue((result as ImportParseResult.HeaderError).message.contains("chưa có dòng sản phẩm"))
    }

    @Test
    fun wrongHeaderAsksForTemplate() {
        val result = ProductCsvParser.parse("name,price\nA,1000\n")
        assertTrue(result is ImportParseResult.HeaderError)
        assertTrue((result as ImportParseResult.HeaderError).message.contains("file mẫu"))
    }

    @Test
    fun plannerSkipsOrUpdatesExistingByBarcode() {
        val csv = "ten_san_pham,gia_ban,ma_vach,mo_ta\n" +
            "Mì mới,5000,000001,\n" +
            "Kẹo,2000,000777,\n" +
            "Không mã,1000,,\n"
        val parsed = ProductCsvParser.parse(csv) as ImportParseResult.Parsed
        val existing = mapOf("000001" to "p1")

        val skipPlan = ProductImportPlanner.plan(parsed.rows, existing, updateExisting = false)
        assertEquals(2, skipPlan.toCreate.size)
        assertEquals(0, skipPlan.toUpdate.size)
        assertEquals(1, skipPlan.skipped.size)
        assertEquals(2, skipPlan.skipped[0].lineNumber)

        val updatePlan = ProductImportPlanner.plan(parsed.rows, existing, updateExisting = true)
        assertEquals(2, updatePlan.toCreate.size)
        assertEquals(1, updatePlan.toUpdate.size)
        assertEquals("p1", updatePlan.toUpdate[0].second)
        assertEquals(0, updatePlan.skipped.size)
    }
}
