package com.quaytaphoa.app.feature.products

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.ImportLineError
import com.quaytaphoa.app.domain.ImportParseResult
import com.quaytaphoa.app.domain.ImportReport
import com.quaytaphoa.app.domain.ImportRow
import com.quaytaphoa.app.domain.Product
import com.quaytaphoa.app.domain.ProductCsvParser
import com.quaytaphoa.app.domain.ProductCsvTemplate
import com.quaytaphoa.app.domain.ProductImportPlanner
import com.quaytaphoa.app.platform.share.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Nhập sản phẩm theo lô bằng file mẫu CSV (domain-v1 §20):
 * tải mẫu → điền → chọn file → xem trước (thêm mới/cập nhật/bỏ qua + lỗi theo dòng) → nhập một lần.
 */
@Composable
fun ProductImportScreen(
    products: List<Product>,
    onImport: suspend (rows: List<ImportRow>, updateExisting: Boolean) -> ImportReport,
    onDone: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var parseResult by remember { mutableStateOf<ImportParseResult?>(null) }
    var fileName by remember { mutableStateOf<String?>(null) }
    var updateExisting by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var report by remember { mutableStateOf<ImportReport?>(null) }
    var readError by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }

    val existingByBarcode = remember(products) {
        products.flatMap { product -> product.barcodes.map { code -> code to product.id } }.toMap()
    }
    val parsed = parseResult as? ImportParseResult.Parsed
    val plan = remember(parsed, updateExisting, existingByBarcode) {
        parsed?.let { ProductImportPlanner.plan(it.rows, existingByBarcode, updateExisting) }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        readError = null
        report = null
        scope.launch {
            try {
                val text = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.readText()
                    }.getOrNull()
                }
                if (text == null) {
                    readError = "Không đọc được file đã chọn. Hãy chọn lại file CSV."
                } else {
                    fileName = uri.lastPathSegment
                    parseResult = withContext(Dispatchers.Default) { ProductCsvParser.parse(text) }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                readError = "Không đọc được file đã chọn (${e.message ?: "lỗi không xác định"}). Hãy chọn lại file CSV."
            }
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Nhập sản phẩm theo lô", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Nhập nhiều sản phẩm một lần bằng file mẫu CSV: tải mẫu, điền tên/giá/mã vạch/mô tả, rồi chọn file đã điền để xem trước trước khi nhập vào kho.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            Text("Bước 1 · File mẫu", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Space.sm))
            Text(
                "File mẫu có dòng tiêu đề ${ProductCsvTemplate.HEADER} và 3 dòng ví dụ. Giá ghi số nguyên VND (4500 hoặc 4.500 đều được), mã vạch giữ số 0 đầu, mã vạch và mô tả có thể để trống. File Excel lưu CSV bằng dấu chấm phẩy (;) vẫn đọc được.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Spacer(Modifier.height(Space.md))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        try {
                            val file = withContext(Dispatchers.IO) {
                                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                                File(dir, "mau-nhap-san-pham.csv").apply {
                                    writeText(ProductCsvTemplate.templateText(), Charsets.UTF_8)
                                }
                            }
                            ShareHelper.shareFile(context, file, "text/csv", "Chia sẻ file mẫu nhập sản phẩm")
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            readError = "Không tạo được file mẫu (${e.message ?: "lỗi không xác định"}). Hãy thử lại."
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            ) { Text("Tải file mẫu CSV") }
        }

        Spacer(Modifier.height(Space.lg))
        SectionCard(Modifier.fillMaxWidth()) {
            Text("Bước 2 · Chọn file đã điền", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Space.md))
            PrimaryButton(
                "Chọn file CSV",
                onClick = {
                    // MIME rộng để file CSV từ trình quản lý file/ứng dụng khác vẫn chọn được;
                    // tính hợp lệ kiểm chứng bằng nội dung (parser), không dựa vào MIME.
                    filePicker.launch(
                        arrayOf(
                            "text/csv", "text/comma-separated-values", "text/plain",
                            "application/csv", "application/vnd.ms-excel",
                            "application/octet-stream", "*/*",
                        ),
                    )
                },
                modifier = Modifier.fillMaxWidth(),
            )
            fileName?.let {
                Spacer(Modifier.height(Space.sm))
                Text("File đã chọn: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            readError?.let {
                Spacer(Modifier.height(Space.sm))
                Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            }
            when (val result = parseResult) {
                is ImportParseResult.HeaderError -> {
                    Spacer(Modifier.height(Space.md))
                    Text(result.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
                }
                is ImportParseResult.Parsed -> {
                    Spacer(Modifier.height(Space.md))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Cập nhật sản phẩm đã có (theo mã vạch)", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "Tắt: dòng trùng mã vạch trong kho bị bỏ qua. Bật: ghi đè tên/giá/mô tả của sản phẩm đã có.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = updateExisting,
                            onCheckedChange = { updateExisting = it },
                            modifier = Modifier.heightIn(min = 48.dp),
                        )
                    }
                    Spacer(Modifier.height(Space.md))
                    Text("Xem trước", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(Space.sm))
                    Text("Thêm mới: ${plan?.toCreate?.size ?: 0} sản phẩm", style = MaterialTheme.typography.bodyMedium)
                    Text("Cập nhật: ${plan?.toUpdate?.size ?: 0} sản phẩm", style = MaterialTheme.typography.bodyMedium)
                    val allSkipped = result.errors + (plan?.skipped ?: emptyList())
                    Text("Bỏ qua: ${allSkipped.size} dòng", style = MaterialTheme.typography.bodyMedium)
                    if (allSkipped.isNotEmpty()) {
                        Spacer(Modifier.height(Space.sm))
                        allSkipped.take(30).forEach { error ->
                            Text(
                                "Dòng ${error.lineNumber}: ${error.reason}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (allSkipped.size > 30) {
                            Text("… và ${allSkipped.size - 30} dòng lỗi nữa.", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(Space.lg))
                    PrimaryButton(
                        text = if (importing) "Đang nhập…" else "Nhập vào kho",
                        onClick = {
                            importing = true
                            importError = null
                            scope.launch {
                                try {
                                    val done = onImport(result.rows, updateExisting)
                                    // Báo cáo cuối gộp cả lỗi phân tích file (result.errors)
                                    // lẫn dòng bỏ qua khi nhập, không chỉ plan.skipped.
                                    report = done.copy(skipped = result.errors + done.skipped)
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    importError = "Không nhập được sản phẩm: ${e.message ?: "lỗi không xác định"}. " +
                                        "Hãy thử lại; nếu lỗi lặp lại, hãy tải file mẫu mới và điền lại."
                                } finally {
                                    // Luôn tắt trạng thái đang nhập kể cả khi lỗi.
                                    importing = false
                                }
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !importing && report == null &&
                            ((plan?.toCreate?.size ?: 0) + (plan?.toUpdate?.size ?: 0) > 0),
                    )
                }
                null -> Unit
            }
        }

        report?.let { done ->
            Spacer(Modifier.height(Space.lg))
            SectionCard(Modifier.fillMaxWidth()) {
                Text("Đã nhập xong", style = MaterialTheme.typography.titleMedium, color = LocalQthTokens.current.success)
                Spacer(Modifier.height(Space.sm))
                Text("Thêm mới: ${done.added} · Cập nhật: ${done.updated} · Bỏ qua: ${done.skipped.size}", style = MaterialTheme.typography.bodyMedium)
                if (done.skipped.isNotEmpty()) {
                    Spacer(Modifier.height(Space.sm))
                    done.skipped.take(30).forEach { error: ImportLineError ->
                        Text("Dòng ${error.lineNumber}: ${error.reason}", style = MaterialTheme.typography.bodySmall)
                    }
                }
                Spacer(Modifier.height(Space.md))
                PrimaryButton("Về danh sách sản phẩm", onDone, Modifier.fillMaxWidth())
            }
        }
    }

    importError?.let { message ->
        AlertDialog(
            onDismissRequest = { importError = null },
            title = { Text("Nhập sản phẩm thất bại") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { importError = null }) { Text("Đã hiểu") }
            },
        )
    }
}
