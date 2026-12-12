package com.quaytaphoa.app.feature.history

import kotlinx.coroutines.launch

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.platform.print.PrintOutcome
import com.quaytaphoa.app.platform.share.ShareHelper

/** S12 — Danh sách đơn (includes sending state for staff). */
@Composable
fun OrderListScreen(
    orders: List<Order>,
    loading: Boolean,
    isStaff: Boolean,
    onLoadMore: () -> Unit,
    onOpen: (Order) -> Unit,
) {
    Column(Modifier.fillMaxSize().dismissKeyboardOnTap()) {
        Text(
            if (isStaff) "Đơn của tôi" else "Đơn hàng",
            style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(Space.lg),
        )
        if (orders.isEmpty() && !loading) {
            EmptyState("Chưa có đơn nào", "Đơn đã bán sẽ hiện ở đây, kể cả khi không có Internet.")
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = Space.lg, vertical = Space.sm),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            items(orders, key = { it.id }) { order ->
                Card(
                    onClick = { onOpen(order) },
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(
                        Modifier.padding(Space.lg).heightIn(min = 48.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(order.displayOrderCode, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${order.customerName ?: "Khách lẻ"} · ${order.paymentMethod.displayName} · Quầy ${order.counterCode}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                BusinessDate.formatDisplayDateTime(order.createdAtUtc, DEFAULT_TIMEZONE) +
                                    " · ${order.lines.sumOf { it.quantity }} món",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm), modifier = Modifier.padding(top = Space.xs)) {
                                when (order.status) {
                                    OrderStatus.CANCELLED -> StatusChip("Đã hủy", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                                    OrderStatus.PAID -> StatusChip("Đã bán", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                                }
                                when (order.syncState) {
                                    SyncState.PENDING_SEND -> StatusChip("Đang gửi đơn…", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    SyncState.ACKED -> StatusChip("Quầy chủ đã nhận", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    SyncState.LOCAL_ONLY -> Unit
                                }
                            }
                        }
                        MoneyText(order.totalVnd)
                    }
                }
            }
            item {
                if (loading) {
                    Box(Modifier.fillMaxWidth().padding(Space.lg), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    OutlinedButton(
                        onClick = onLoadMore,
                        modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    ) { Text("Xem thêm đơn cũ hơn") }
                }
            }
        }
    }
}

/** S13 — Chi tiết đơn (cancel with reason for owner, reprint, share). */
@Composable
fun OrderDetailScreen(
    order: Order,
    shop: Shop,
    isOwner: Boolean,
    printOutcome: PrintOutcome?,
    printing: Boolean,
    onPrint: () -> Unit,
    onCancel: suspend (String) -> DomainResult<Order>,
    onCancelled: () -> Unit,
) {
    val context = LocalContext.current
    val receipt = remember(order, shop) { ReceiptFactory.fromOrder(order, shop) }
    var showCancel by remember { mutableStateOf(false) }
    var cancelReason by remember { mutableStateOf("") }
    var cancelError by remember { mutableStateOf<String?>(null) }
    var cancelling by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Chi tiết đơn", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.md))
        SectionCard(Modifier.fillMaxWidth()) {
            Text(shop.name, style = MaterialTheme.typography.titleLarge, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            shop.address?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            shop.phone?.takeIf { it.isNotBlank() }?.let {
                Text("Điện thoại: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            Spacer(Modifier.height(Space.md))
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(Modifier.padding(Space.md)) {
                    Text("MÃ ĐƠN", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(
                        order.displayOrderCode,
                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace),
                        maxLines = 1,
                    )
                    Text(
                        "${receipt.dateTimeText} · ${receipt.counterName ?: "Quầy ${order.counterCode}"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Spacer(Modifier.height(Space.md))
            Row { Text("Khách hàng", Modifier.weight(1f)); Text(order.customerName ?: "Khách lẻ") }
            order.customerPhone?.takeIf { it.isNotEmpty() }?.let {
                Row { Text("SĐT khách", Modifier.weight(1f)); Text(it) }
            }
            order.customerNote?.takeIf { it.isNotEmpty() }?.let {
                Text("Ghi chú: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(Space.sm))
            Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                when (order.status) {
                    OrderStatus.CANCELLED -> StatusChip("Đã hủy", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                    OrderStatus.PAID -> StatusChip("Đã bán", MaterialTheme.colorScheme.primaryContainer, MaterialTheme.colorScheme.onPrimaryContainer)
                }
                when (order.syncState) {
                    SyncState.PENDING_SEND -> StatusChip("Đang chờ gửi", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    SyncState.ACKED -> StatusChip("Quầy chủ đã nhận", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                    SyncState.LOCAL_ONLY -> Unit
                }
            }
            if (order.status == OrderStatus.CANCELLED) {
                order.cancellationReason?.let {
                    Spacer(Modifier.height(Space.sm))
                    Text("Lý do hủy: $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.md))
            order.lines.forEach { line ->
                Row(Modifier.padding(vertical = Space.xs)) {
                    Column(Modifier.weight(1f)) {
                        Text("${line.productNameSnapshot} x${line.quantity}", style = MaterialTheme.typography.bodyLarge)
                        line.barcodeSnapshot?.takeIf { it.isNotEmpty() }?.let {
                            Text("Mã: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(Money.format(line.unitPriceVnd), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    MoneyText(line.lineTotalVnd, style = MaterialTheme.typography.bodyLarge)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.md))
            Row { Text("Tạm tính", Modifier.weight(1f)); MoneyText(order.subtotalVnd) }
            if (order.discountVnd > 0) Row { Text("Giảm giá", Modifier.weight(1f)); Text("-${Money.format(order.discountVnd)}") }
            Row {
                Text("TỔNG", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                MoneyText(order.totalVnd, style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.height(Space.sm))
            when (order.paymentMethod) {
                PaymentMethod.CASH -> {
                    Row { Text("Tiền mặt", Modifier.weight(1f)); MoneyText(order.cashReceivedVnd ?: 0) }
                    Row { Text("Tiền thừa", Modifier.weight(1f)); MoneyText(order.changeVnd ?: 0) }
                }
                PaymentMethod.TRANSFER, PaymentMethod.VIETQR -> {
                    Row { Text("Thanh toán", Modifier.weight(1f)); Text(order.paymentMethod.displayName) }
                    order.paymentBankName?.takeIf { it.isNotEmpty() }?.let {
                        Row { Text("Ngân hàng nhận", Modifier.weight(1f)); Text(it) }
                    }
                    order.paymentAccountName?.takeIf { it.isNotEmpty() }?.let {
                        Row { Text("Chủ tài khoản", Modifier.weight(1f)); Text(it) }
                    }
                    order.paymentAccountLast4?.takeIf { it.isNotEmpty() }?.let {
                        Row { Text("Tài khoản nhận", Modifier.weight(1f)); Text("••••$it") }
                    }
                    Text(
                        "Nội dung chuyển khoản: ${order.paymentReference ?: order.displayOrderCode}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    order.vietQrPayload?.takeIf { it.isNotEmpty() }?.let { payload ->
                        Spacer(Modifier.height(Space.sm))
                        val qrBitmap = remember(payload) { com.quaytaphoa.app.platform.share.QrCode.bitmap(payload, 660) }
                        androidx.compose.foundation.Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "VietQR của đơn này",
                            modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(horizontal = Space.xxl),
                            contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                        )
                    }
                }
            }
        }

        when {
            printing -> {
                Spacer(Modifier.height(Space.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(Space.md))
                    Text("Đang gửi dữ liệu in…")
                }
            }
            printOutcome is PrintOutcome.Sent -> {
                Spacer(Modifier.height(Space.md))
                Text("Đã gửi dữ liệu in.", color = LocalQthTokens.current.success)
            }
            printOutcome is PrintOutcome.Unknown -> {
                Spacer(Modifier.height(Space.md))
                Text("Chưa rõ kết quả in — kiểm tra giấy rồi bấm In lại nếu cần.", color = MaterialTheme.colorScheme.error)
            }
            printOutcome is PrintOutcome.Failed -> {
                Spacer(Modifier.height(Space.md))
                Text("In thất bại: ${printOutcome.message}", color = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            PrimaryButton(if (printOutcome == null) "In bill" else "In lại", onPrint, Modifier.weight(1f), enabled = !printing)
            OutlinedButton(
                onClick = { ShareHelper.shareReceiptText(context, receipt) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text("Chia sẻ") }
        }
        if (isOwner && order.status == OrderStatus.PAID) {
            // Hủy đơn là thao tác nhạy cảm: để kín đáo ở cuối màn, không chiếm chỗ như nút chính.
            Spacer(Modifier.height(Space.lg))
            HorizontalDivider()
            TextButton(
                onClick = { showCancel = true },
                modifier = Modifier.heightIn(min = 48.dp),
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Hủy đơn này") }
            Text(
                "Đơn đã thanh toán chỉ nên hủy khi đã hoàn tiền cho khách. Đơn hủy vẫn giữ trong lịch sử nhưng không tính vào doanh thu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (!isOwner && order.status == OrderStatus.PAID) {
            Spacer(Modifier.height(Space.md))
            Text(
                "Chỉ chủ cửa hàng mới hủy được đơn đã lưu. Hãy nhờ chủ hủy nếu cần.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }

    if (showCancel) {
        val reasons = listOf("Khách đổi ý", "Nhập sai hàng", "Sai giá", "Khách trả hàng", "Lý do khác")
        var selectedReason by remember { mutableStateOf(reasons.first()) }
        var refunded by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showCancel = false },
            title = { Text("Hủy đơn ${order.displayOrderCode}?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Row { Text("Số tiền cần hoàn", Modifier.weight(1f)); MoneyText(order.totalVnd) }
                    Row { Text("Hình thức đã nhận", Modifier.weight(1f)); Text(order.paymentMethod.displayName) }
                    Spacer(Modifier.height(Space.md))
                    Text("Lý do hủy", style = MaterialTheme.typography.titleSmall)
                    reasons.forEach { reason ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                        ) {
                            RadioButton(selected = selectedReason == reason, onClick = { selectedReason = reason })
                            Text(reason, style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    QthTextField("Ghi chú thêm (không bắt buộc)", cancelReason, { cancelReason = it; cancelError = null }, errorText = cancelError)
                    Spacer(Modifier.height(Space.sm))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = refunded, onCheckedChange = { refunded = it }, modifier = Modifier.size(48.dp))
                        Text(
                            "Đã hoàn ${Money.format(order.totalVnd)} cho khách",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    Text(
                        "Đơn hủy vẫn giữ trong lịch sử nhưng không tính vào doanh thu.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        cancelling = true
                        val note = cancelReason.trim()
                        val fullReason = if (note.isEmpty()) selectedReason else "$selectedReason — $note"
                        scope.launch {
                            when (val result = onCancel(fullReason)) {
                                is DomainResult.Ok -> {
                                    showCancel = false
                                    onCancelled()
                                }
                                is DomainResult.Err -> {
                                    cancelError = result.error.messageVi
                                    cancelling = false
                                }
                            }
                        }
                    },
                    enabled = !cancelling && refunded,
                ) { Text("Xác nhận hủy đơn", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = { TextButton(onClick = { showCancel = false }) { Text("Giữ đơn") } },
        )
    }
}

/** S14 — Doanh thu (owner only; per-counter breakdown is Pro). */
@Composable
fun RevenueScreen(
    shop: Shop,
    revenueVnd: Long,
    orderCount: Int,
    byDevice: List<com.quaytaphoa.app.data.db.DeviceRevenueRow>,
    deviceNames: Map<String, String>,
    isPro: Boolean,
    onUpgradePro: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Doanh thu", style = MaterialTheme.typography.headlineMedium)
        Text(
            "Ngày ${BusinessDate.today(shop.timezone)} · múi giờ ${shop.timezone}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))
        SectionCard(Modifier.fillMaxWidth()) {
            Text("Doanh thu hôm nay", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(revenueVnd, style = MaterialTheme.typography.displaySmall)
            Text("$orderCount đơn hợp lệ (đã loại đơn hủy)", style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(Space.lg))
        Text("Doanh thu theo quầy", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        if (!isPro) {
            SectionCard(Modifier.fillMaxWidth()) {
                Text("Tính năng Pro", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Doanh thu theo từng quầy nhân viên nằm trong gói Pro Lifetime. Doanh thu tổng của ngày vẫn xem miễn phí.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(Space.md))
                PrimaryButton("Xem gói Pro", onUpgradePro)
            }
        } else if (byDevice.isEmpty()) {
            Text("Chưa có đơn nào hôm nay.", style = MaterialTheme.typography.bodyMedium)
        } else {
            byDevice.forEach { row ->
                Card(
                    Modifier.fillMaxWidth().padding(vertical = Space.xs),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(deviceNames[row.deviceId] ?: "Quầy này", style = MaterialTheme.typography.titleMedium)
                            Text("${row.cnt} đơn", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        MoneyText(row.revenue)
                    }
                }
            }
        }
    }
}
