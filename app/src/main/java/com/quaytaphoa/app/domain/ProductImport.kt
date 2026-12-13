package com.quaytaphoa.app.domain

import java.text.Normalizer

/**
 * Nhập sản phẩm theo lô bằng file mẫu CSV (domain-v1 §20).
 * Parser thuần Kotlin, không phụ thuộc Android, để unit test trên JVM.
 */

object ProductCsvTemplate {
    const val HEADER = "ten_san_pham,gia_ban,ma_vach,mo_ta"
    val EXPECTED_COLUMNS = listOf("ten_san_pham", "gia_ban", "ma_vach", "mo_ta")

    /**
     * Nội dung file mẫu tải xuống: BOM UTF-8 để Excel hiện đúng tiếng Việt.
     * Mã vạch ví dụ ghi dạng text Excel (="000001") để Excel không nuốt số 0 đầu.
     */
    fun templateText(): String = buildString {
        append('\uFEFF')
        append(HEADER).append('\n')
        append("Mì Hảo Hảo,4500,=\"000001\",Mì gói\n")
        append("Coca-Cola,10000,=\"000002\",Nước ngọt lon\n")
        append("Oreo,15000,=\"000003\",Bánh quy\n")
    }
}

data class ImportRow(
    val lineNumber: Int,
    val name: String,
    val priceVnd: Long,
    val barcode: String?,
    val description: String?,
)

data class ImportLineError(val lineNumber: Int, val reason: String)

sealed class ImportParseResult {
    data class Parsed(val rows: List<ImportRow>, val errors: List<ImportLineError>) : ImportParseResult()
    data class HeaderError(val message: String) : ImportParseResult()
}

object ProductCsvParser {
    /**
     * Phân tích CSV theo mẫu. Hỗ trợ BOM, CRLF/LF, dấu ngoặc kép trong trường có ngoặc kép.
     * Dấu phân cách tự nhận diện theo dòng tiêu đề: ';' (Excel vi-VN) hoặc ','.
     * Tiêu đề chấp nhận 2–4 cột đầu của mẫu (thiếu ma_vach/mo_ta vẫn được), so khớp
     * không phân biệt hoa/thường/dấu tiếng Việt, khoảng trắng hiểu như '_'.
     * Giá chấp nhận "4500", "4.500", "4.500 đ" nhưng từ chối số thập phân ("4500.5", "4.5").
     * Mã vạch giữ nguyên số 0 đầu, kể cả dạng text Excel ="000001".
     */
    fun parse(csvText: String): ImportParseResult {
        val text = csvText.removePrefix("\uFEFF")
        val records = tokenize(text, detectDelimiter(text))
        val nonEmpty = records.filter { rec -> rec.fields.any { it.isNotBlank() } }
        if (nonEmpty.isEmpty()) {
            return ImportParseResult.HeaderError("File trống. Hãy dùng file mẫu CSV của app rồi điền sản phẩm vào đó.")
        }
        // Bỏ các cột trống ở cuối dòng tiêu đề (Excel hay để lại dấu phân cách thừa).
        val header = nonEmpty.first().fields.dropLastWhile { it.isBlank() }.map { normalizeHeaderField(it) }
        val expected = ProductCsvTemplate.EXPECTED_COLUMNS
        if (header.size !in 2..expected.size || header != expected.subList(0, header.size)) {
            return ImportParseResult.HeaderError(
                "Dòng tiêu đề không đúng mẫu (cần: ${ProductCsvTemplate.HEADER}). Hãy tải file mẫu CSV của app và chỉ điền dữ liệu bên dưới dòng tiêu đề.",
            )
        }
        val headerCount = header.size
        val rows = mutableListOf<ImportRow>()
        val errors = mutableListOf<ImportLineError>()
        val firstLineByBarcode = mutableMapOf<String, Int>()
        for (record in nonEmpty.drop(1)) {
            val fields = record.fields.dropLastWhile { it.isBlank() }
            if (fields.size > headerCount) {
                errors += ImportLineError(
                    record.lineNumber,
                    "Dòng có ${fields.size} cột, nhiều hơn dòng tiêu đề ($headerCount cột); hãy kiểm tra lại dấu phân cách hoặc ngoặc kép",
                )
                continue
            }
            val name = fields.getOrNull(0)?.trim().orEmpty()
            val priceText = fields.getOrNull(1)?.trim().orEmpty()
            val barcode = fields.getOrNull(2)?.let { stripExcelTextWrapper(it) }?.takeIf { it.isNotEmpty() }
            val description = fields.getOrNull(3)?.trim()?.takeIf { it.isNotEmpty() }
            if (name.isEmpty()) {
                errors += ImportLineError(record.lineNumber, "Tên sản phẩm trống")
                continue
            }
            val price = parseImportPrice(priceText)
            if (price == null || price <= 0) {
                errors += ImportLineError(record.lineNumber, "Giá bán không hợp lệ (\"$priceText\"); giá phải là số nguyên VND lớn hơn 0")
                continue
            }
            if (barcode != null) {
                val firstLine = firstLineByBarcode[barcode]
                if (firstLine != null) {
                    errors += ImportLineError(record.lineNumber, "Mã vạch $barcode trùng với dòng $firstLine trong file")
                    continue
                }
                firstLineByBarcode[barcode] = record.lineNumber
            }
            rows += ImportRow(record.lineNumber, name, price, barcode, description)
        }
        if (rows.isEmpty() && errors.isEmpty()) {
            return ImportParseResult.HeaderError("File chưa có dòng sản phẩm nào dưới dòng tiêu đề.")
        }
        return ImportParseResult.Parsed(rows, errors)
    }

    /**
     * Giá nhập từ file CSV: chỉ số nguyên VND — chữ số thuần hoặc nhóm nghìn
     * (^\d{1,3}([.,]\d{3})+$), kèm hậu tố tiền tùy chọn (đ/₫/d/vnđ/vnd).
     * Số thập phân như "4500.5" hay "4.5" bị từ chối thay vì bị hiểu thành 45005/45.
     * Tách riêng khỏi [Money.parse] (dùng chung cho nhập tay ở màn bán hàng) để
     * không đổi hành vi nhập tay.
     */
    fun parseImportPrice(raw: String): Long? {
        var text = raw.trim().lowercase()
        if (text.isEmpty()) return null
        for (suffix in listOf("vnđ", "vnd", "₫", "đ", "d")) {
            if (text.endsWith(suffix)) {
                text = text.removeSuffix(suffix).trim()
                break
            }
        }
        val plainDigits = Regex("^\\d+$")
        val thousandGrouped = Regex("^\\d{1,3}([.,]\\d{3})+$")
        if (!plainDigits.matches(text) && !thousandGrouped.matches(text)) return null
        return text.replace(".", "").replace(",", "").toLongOrNull()
    }

    /** Excel vi-VN lưu CSV bằng ';', các bản khác bằng ',' — nhận diện theo dòng tiêu đề. */
    private fun detectDelimiter(text: String): Char {
        val firstContentLine = text.lineSequence().firstOrNull { it.isNotBlank() } ?: return ','
        return if (firstContentLine.contains(';')) ';' else ','
    }

    /** Chuẩn hóa một trường tiêu đề: bỏ BOM, bỏ dấu tiếng Việt, thường hóa, khoảng trắng → '_'. */
    private fun normalizeHeaderField(raw: String): String {
        val decomposed = Normalizer.normalize(raw.replace("\uFEFF", ""), Normalizer.Form.NFD)
        val withoutMarks = decomposed.replace(Regex("\\p{Mn}+"), "")
        return withoutMarks
            .replace('đ', 'd')
            .replace('Đ', 'D')
            .trim()
            .lowercase()
            .replace(Regex("\\s+"), "_")
    }

    /** Bỏ lớp bọc text của Excel quanh mã vạch: ="000001" → 000001. */
    private fun stripExcelTextWrapper(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.length >= 3 && trimmed.startsWith("=\"") && trimmed.endsWith("\"")) {
            trimmed.substring(2, trimmed.length - 1)
        } else {
            trimmed
        }
    }

    private data class Record(val lineNumber: Int, val fields: List<String>)

    /** Tách bản ghi CSV: trường trong ngoặc kép có thể chứa dấu phân cách, xuống dòng và "" (ngoặc kép thoát). */
    private fun tokenize(text: String, delimiter: Char): List<Record> {
        val records = mutableListOf<Record>()
        var fields = mutableListOf<String>()
        var field = StringBuilder()
        var inQuotes = false
        var lineNumber = 1
        var recordStartLine = 1
        var i = 0
        fun endField() {
            fields += field.toString()
            field = StringBuilder()
        }
        fun endRecord() {
            endField()
            records += Record(recordStartLine, fields)
            fields = mutableListOf()
        }
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                when {
                    c == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i += 2 }
                    c == '"' -> { inQuotes = false; i++ }
                    else -> {
                        if (c == '\n') lineNumber++
                        field.append(c); i++
                    }
                }
            } else {
                when (c) {
                    '"' -> {
                        if (field.isEmpty()) inQuotes = true else field.append(c)
                        i++
                    }
                    delimiter -> { endField(); i++ }
                    '\r' -> {
                        endRecord()
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                        lineNumber++
                        recordStartLine = lineNumber
                        i++
                    }
                    '\n' -> {
                        endRecord()
                        lineNumber++
                        recordStartLine = lineNumber
                        i++
                    }
                    else -> { field.append(c); i++ }
                }
            }
        }
        if (field.isNotEmpty() || fields.isNotEmpty()) endRecord()
        return records
    }
}

/** Kế hoạch nhập: dòng nào thêm mới, dòng nào cập nhật theo mã vạch, dòng nào bỏ qua kèm lý do. */
data class ImportPlan(
    val toCreate: List<ImportRow>,
    val toUpdate: List<Pair<ImportRow, String>>, // dòng -> productId đã có
    val skipped: List<ImportLineError>,
)

object ProductImportPlanner {
    fun plan(rows: List<ImportRow>, existingProductIdByBarcode: Map<String, String>, updateExisting: Boolean): ImportPlan {
        val toCreate = mutableListOf<ImportRow>()
        val toUpdate = mutableListOf<Pair<ImportRow, String>>()
        val skipped = mutableListOf<ImportLineError>()
        for (row in rows) {
            val existingId = row.barcode?.let { existingProductIdByBarcode[it] }
            when {
                existingId == null -> toCreate += row
                updateExisting -> toUpdate += row to existingId
                else -> skipped += ImportLineError(row.lineNumber, "Mã vạch ${row.barcode} đã có trong kho (bật \"Cập nhật sản phẩm đã có\" nếu muốn ghi đè)")
            }
        }
        return ImportPlan(toCreate, toUpdate, skipped)
    }
}

data class ImportReport(
    val added: Int,
    val updated: Int,
    val skipped: List<ImportLineError>,
)
