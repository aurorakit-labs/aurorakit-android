package com.quaytaphoa.app.feature.history

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.BusinessDate
import com.quaytaphoa.app.domain.Money
import com.quaytaphoa.app.domain.Order
import com.quaytaphoa.app.domain.OrderExport
import com.quaytaphoa.app.domain.Shop
import com.quaytaphoa.app.platform.share.OrderReportPdf
import com.quaytaphoa.app.platform.share.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.LocalDate

/**
 * Xuất báo cáo đơn hàng (domain-v1 §20): chọn khoảng ngày kinh doanh + CSV (Excel) hoặc PDF.
 * Tổng doanh thu chỉ tính đơn đã thanh toán. Nhân viên chỉ xuất đơn của thiết bị mình
 * (phạm vi do ViewModel/repository lọc sẵn).
 */
@Composable
fun OrderExportScreen(
    shop: Shop,
    loadOrders: suspend (fromDate: String, toDate: String) -> List<Order>,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val today = remember(shop.timezone) { BusinessDate.today(shop.timezone) }

    val presets = listOf("Hôm nay", "7 ngày qua", "Tháng này", "Tất cả", "Tùy chọn")
    var preset by remember { mutableStateOf(presets[0]) }
    var fromText by remember { mutableStateOf(BusinessDate.daysAgo(shop.timezone, 6)) }
    var toText by remember { mutableStateOf(today) }
    var format by remember { mutableStateOf("CSV") }
    var exporting by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }

    fun range(): Pair<String, String>? = when (preset) {
        "Hôm nay" -> today to today
        "7 ngày qua" -> BusinessDate.daysAgo(shop.timezone, 6) to today
        "Tháng này" -> (today.substring(0, 8) + "01") to today
        "Tất cả" -> "0000-01-01" to "9999-12-31"
        else -> {
            val from = runCatching { LocalDate.parse(fromText.trim()).toString() }.getOrNull()
            val to = runCatching { LocalDate.parse(toText.trim()).toString() }.getOrNull()
            if (from == null || to == null || from > to) null else from to to
        }
    }

    fun rangeLabel(from: String, to: String): String = when (preset) {
        "Hôm nay" -> "Hôm nay ($today)"
        "7 ngày qua" -> "7 ngày qua ($from → $to)"
        "Tháng này" -> "Tháng này ($from → $to)"
        "Tất cả" -> "Tất cả các ngày"
        else -> "$from → $to"
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Xuất báo cáo đơn hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Xuất danh sách đơn để đối soát, khai thuế hoặc lưu trữ. File CSV mở bằng Excel; PDF là báo cáo A4 nhiều trang. Tổng doanh thu chỉ tính đơn đã thanh toán, đơn hủy liệt kê riêng.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        Text("Khoảng ngày", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.fillMaxWidth()) {
            presets.take(3).forEach { option ->
                FilterChip(
                    selected = preset == option,
                    onClick = { preset = option; error = null },
                    label = { Text(option) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.fillMaxWidth()) {
            presets.drop(3).forEach { option ->
                FilterChip(
                    selected = preset == option,
                    onClick = { preset = option; error = null },
                    label = { Text(option) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }
        if (preset == "Tùy chọn") {
            Spacer(Modifier.height(Space.md))
            QthTextField("Từ ngày (yyyy-MM-dd)", fromText, { fromText = it; error = null }, placeholder = "Ví dụ: 2026-12-01")
            Spacer(Modifier.height(Space.md))
            QthTextField("Đến ngày (yyyy-MM-dd)", toText, { toText = it; error = null }, placeholder = "Ví dụ: 2026-12-31")
        }

        Spacer(Modifier.height(Space.lg))
        Text("Định dạng", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(
                selected = format == "CSV",
                onClick = { format = "CSV" },
                label = { Text("CSV (Excel)") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = format == "PDF",
                onClick = { format = "PDF" },
                label = { Text("PDF") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }

        Spacer(Modifier.height(Space.xl))
        PrimaryButton(
            text = if (exporting) "Đang tạo file…" else "Tạo và chia sẻ báo cáo",
            onClick = {
                val selected = range()
                if (selected == null) {
                    error = "Khoảng ngày chưa hợp lệ. Nhập ngày dạng yyyy-MM-dd và ngày bắt đầu không sau ngày kết thúc."
                    return@PrimaryButton
                }
                val (from, to) = selected
                exporting = true
                error = null
                message = null
                scope.launch {
                    try {
                        val orders = loadOrders(from, to)
                        if (orders.isEmpty()) {
                            message = "Không có đơn nào trong khoảng đã chọn."
                            return@launch
                        }
                        val totals = OrderExport.totals(orders)
                        val file = withContext(Dispatchers.IO) {
                            if (format == "CSV") {
                                val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                                File(dir, "bao-cao-don-hang-$from-$to.csv").apply {
                                    writeText(OrderExport.csv(orders, shop), Charsets.UTF_8)
                                }
                            } else {
                                OrderReportPdf.export(context, shop, rangeLabel(from, to), orders)
                            }
                        }
                        message = "Đã xuất ${orders.size} đơn · Doanh thu ${Money.format(totals.paidRevenueVnd)} " +
                            "(${totals.paidCount} đơn đã thanh toán, ${totals.cancelledCount} đơn hủy)."
                        ShareHelper.shareFile(
                            context,
                            file,
                            if (format == "CSV") "text/csv" else "application/pdf",
                            "Chia sẻ báo cáo đơn hàng",
                        )
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = "Không tạo được file báo cáo: ${e.message ?: "lỗi không xác định"}. Hãy thử lại."
                    } finally {
                        // Luôn tắt trạng thái "Đang tạo file…" kể cả khi lỗi.
                        exporting = false
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !exporting,
        )
        error?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
        }
        message?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = LocalQthTokens.current.success)
        }
        if (exporting) {
            Spacer(Modifier.height(Space.md))
            Row {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.width(Space.md))
                Text("Đang tạo file báo cáo…")
            }
        }
    }
}
