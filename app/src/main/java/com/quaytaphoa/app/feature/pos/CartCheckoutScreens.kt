package com.quaytaphoa.app.feature.pos

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.feature.CheckoutState
import com.quaytaphoa.app.platform.print.PrintOutcome
import com.quaytaphoa.app.platform.share.ShareHelper

/** S09 — Giỏ hàng: quantity, discount preview, continue scanning. */
@Composable
fun CartScreen(
    lines: List<CartLine>,
    subtotalVnd: Long,
    onSetQuantity: (CartLine, Int) -> Unit,
    onContinueScanning: () -> Unit,
    onCheckout: () -> Unit,
    onClearCart: () -> Unit,
    pricePrompt: com.quaytaphoa.app.feature.PricePrompt?,
    onResolvePricePrompt: (Boolean) -> Unit,
) {
    Column(Modifier.fillMaxSize().dismissKeyboardOnTap()) {
        Column(Modifier.padding(Space.lg)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Giỏ hàng", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                if (lines.isNotEmpty()) {
                    TextButton(onClick = onClearCart) { Text("Xóa giỏ") }
                }
            }
        }
        if (lines.isEmpty()) {
            EmptyState(
                title = "Giỏ hàng đang trống",
                message = "Quét mã hoặc tìm hàng để thêm vào giỏ.",
                actionText = "Quét mã",
                onAction = onContinueScanning,
            )
            return@Column
        }
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = Space.lg),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
        ) {
            items(lines, key = { it.id }) { line ->
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(Space.lg)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(line.productNameSnapshot, style = MaterialTheme.typography.titleMedium)
                                Text(
                                    Money.format(line.unitPriceVndSnapshot) + (line.barcodeSnapshot?.let { " · $it" } ?: ""),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            MoneyText(line.lineTotalVnd)
                        }
                        Spacer(Modifier.height(Space.sm))
                        QtyStepper(
                            quantity = line.quantity,
                            onMinus = { onSetQuantity(line, line.quantity - 1) },
                            onPlus = { onSetQuantity(line, line.quantity + 1) },
                            productName = line.productNameSnapshot,
                        )
                    }
                }
            }
        }
        Surface(shadowElevation = 4.dp) {
            Column(Modifier.padding(Space.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Tạm tính", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                    MoneyText(subtotalVnd, style = MaterialTheme.typography.headlineMedium)
                }
                Spacer(Modifier.height(Space.md))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
                    OutlinedButton(onClick = onContinueScanning, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                        Icon(Icons.Filled.QrCodeScanner, contentDescription = null)
                        Spacer(Modifier.width(Space.sm))
                        Text("Quét tiếp")
                    }
                    PrimaryButton("Thanh toán", onCheckout, Modifier.weight(1f))
                }
            }
        }
    }

    if (pricePrompt != null) {
        AlertDialog(
            onDismissRequest = { onResolvePricePrompt(false) },
            title = { Text("Giá đã thay đổi") },
            text = {
                Text(
                    "${pricePrompt.catalogProduct.name}: giá trong giỏ ${Money.format(pricePrompt.line.unitPriceVndSnapshot)}, " +
                        "giá danh mục mới ${Money.format(pricePrompt.catalogProduct.priceVnd)}. Áp dụng giá mới vào giỏ?",
                )
            },
            confirmButton = { TextButton(onClick = { onResolvePricePrompt(true) }) { Text("Áp dụng giá mới") } },
            dismissButton = { TextButton(onClick = { onResolvePricePrompt(false) }) { Text("Giữ giá cũ") } },
        )
    }
}

/** S10 — Thanh toán: cash/transfer, change, bank-verification disclaimer. */
@Composable
fun CheckoutScreen(
    lines: List<CartLine>,
    state: CheckoutState,
    totals: CheckoutCalculator.Totals?,
    onDiscountChange: (String) -> Unit,
    onCashChange: (String) -> Unit,
    onMethodChange: (PaymentMethod) -> Unit,
    onTransferConfirmedChange: (Boolean) -> Unit,
    onConfirm: () -> Unit,
    onBack: () -> Unit,
) {
    val subtotal = CheckoutCalculator.subtotal(lines).getOrNull() ?: 0
    val discount = Money.parse(state.discountText) ?: 0
    val total = (subtotal - discount).coerceAtLeast(0)
    val cash = Money.parse(state.cashText)
    val change = if (cash != null && cash >= total) cash - total else null

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Thanh toán", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            lines.forEach { line ->
                Row(Modifier.padding(vertical = Space.xs)) {
                    Text("${line.productNameSnapshot} x${line.quantity}", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    MoneyText(line.lineTotalVnd, style = MaterialTheme.typography.bodyLarge)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.sm))
            Row {
                Text("Tạm tính", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                MoneyText(subtotal, style = MaterialTheme.typography.bodyLarge)
            }
            if (discount > 0) {
                Row {
                    Text("Giảm giá", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    Text("-${Money.format(discount)}", style = MaterialTheme.typography.bodyLarge)
                }
            }
            Row(Modifier.padding(top = Space.sm)) {
                Text("Tổng thanh toán", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                MoneyText(total, style = MaterialTheme.typography.headlineMedium)
            }
        }

        Spacer(Modifier.height(Space.lg))
        MoneyField(
            label = "Giảm giá (0 đến tạm tính)",
            value = state.discountText,
            onValueChange = onDiscountChange,
            errorText = if (state.error == DomainError.DISCOUNT_EXCEEDS_SUBTOTAL) state.error.messageVi else null,
        )
        Spacer(Modifier.height(Space.lg))

        Text("Phương thức thanh toán", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(
                selected = state.method == PaymentMethod.CASH,
                onClick = { onMethodChange(PaymentMethod.CASH) },
                label = { Text("Tiền mặt") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = state.method == PaymentMethod.TRANSFER,
                onClick = { onMethodChange(PaymentMethod.TRANSFER) },
                label = { Text("Chuyển khoản") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }

        Spacer(Modifier.height(Space.lg))
        when (state.method) {
            PaymentMethod.CASH -> {
                MoneyField(
                    label = "Tiền khách đưa",
                    value = state.cashText,
                    onValueChange = onCashChange,
                    errorText = if (state.error == DomainError.INSUFFICIENT_CASH) state.error.messageVi else null,
                )
                // Quick cash buttons
                Spacer(Modifier.height(Space.sm))
                Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
                    listOf(50_000L, 100_000L, 200_000L, 500_000L).forEach { amount ->
                        OutlinedButton(onClick = { onCashChange(amount.toString()) }, modifier = Modifier.heightIn(min = 48.dp)) {
                            Text(Money.format(amount).removeSuffix(" đ"))
                        }
                    }
                }
                if (change != null) {
                    Spacer(Modifier.height(Space.md))
                    SectionCard(Modifier.fillMaxWidth()) {
                        Row {
                            Text("Tiền trả lại khách", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                            MoneyText(change, style = MaterialTheme.typography.headlineMedium)
                        }
                    }
                } else if (cash != null) {
                    Spacer(Modifier.height(Space.md))
                    Text(
                        "Còn thiếu ${Money.format(total - cash)}",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                }
            }
            PaymentMethod.TRANSFER -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Số tiền cần nhận", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                    MoneyText(total, style = MaterialTheme.typography.titleLarge)
                }
                Spacer(Modifier.height(Space.sm))
                Text(
                    "Kiểm tra tài khoản ngân hàng của bạn. Khi đã nhận đủ tiền, bấm nút \"Đã nhận tiền\" bên dưới để lưu đơn và xem phiếu ngay.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.sm))
                Text(
                    "Ứng dụng không xác minh giao dịch ngân hàng. Chỉ bấm \"Đã nhận tiền\" khi bạn đã kiểm tra tiền vào tài khoản.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (state.error == DomainError.TRANSFER_NOT_CONFIRMED) {
                    Spacer(Modifier.height(Space.sm))
                    Text(state.error.messageVi, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        if (state.error != null && state.error != DomainError.INSUFFICIENT_CASH &&
            state.error != DomainError.DISCOUNT_EXCEEDS_SUBTOTAL && state.error != DomainError.TRANSFER_NOT_CONFIRMED
        ) {
            Spacer(Modifier.height(Space.md))
            Text(state.error.messageVi, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
        }

        Spacer(Modifier.height(Space.xxl))
        PrimaryButton(
            text = when {
                state.saving -> "Đang lưu đơn…"
                state.method == PaymentMethod.TRANSFER -> "Đã nhận tiền — lưu đơn · ${Money.format(total)}"
                else -> "Lưu đơn · ${Money.format(total)}"
            },
            onClick = onConfirm,
            modifier = Modifier.fillMaxWidth(),
            enabled = !state.saving && lines.isNotEmpty(),
        )
        Spacer(Modifier.height(Space.md))
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Quay lại giỏ hàng")
        }
    }
}

/** S11 — Bill/Phiếu bán hàng (with S11-P unknown-print and S11-S sent states). */
@Composable
fun BillScreen(
    order: Order,
    shop: Shop,
    printOutcome: PrintOutcome?,
    printing: Boolean,
    hasPrinter: Boolean,
    onPrint: () -> Unit,
    onNewOrder: () -> Unit,
    onViewOrder: () -> Unit,
) {
    val context = LocalContext.current
    val receipt = remember(order, shop) { ReceiptFactory.fromOrder(order, shop) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Phiếu bán hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Phiếu bán hàng nội bộ — không phải hóa đơn điện tử thuế.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            Text(shop.name.uppercase(), style = MaterialTheme.typography.titleMedium)
            Text("Phiếu ${order.receiptNumber}", style = MaterialTheme.typography.bodyMedium)
            Text(receipt.dateTimeText, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (order.status == OrderStatus.CANCELLED) {
                Spacer(Modifier.height(Space.sm))
                StatusChip("ĐƠN ĐÃ HỦY", MaterialTheme.colorScheme.errorContainer, MaterialTheme.colorScheme.onErrorContainer)
                order.cancellationReason?.let {
                    Text("Lý do: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.md))
            order.lines.forEach { line ->
                Row(Modifier.padding(vertical = Space.xs)) {
                    Column(Modifier.weight(1f)) {
                        Text("${line.productNameSnapshot} x${line.quantity}", style = MaterialTheme.typography.bodyLarge)
                        Text(Money.format(line.unitPriceVnd), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    MoneyText(line.lineTotalVnd, style = MaterialTheme.typography.bodyLarge)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = Space.md))
            Row {
                Text("Tạm tính", Modifier.weight(1f))
                MoneyText(order.subtotalVnd)
            }
            if (order.discountVnd > 0) {
                Row {
                    Text("Giảm giá", Modifier.weight(1f))
                    Text("-${Money.format(order.discountVnd)}")
                }
            }
            Row {
                Text("TỔNG", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                MoneyText(order.totalVnd, style = MaterialTheme.typography.headlineMedium)
            }
            Spacer(Modifier.height(Space.sm))
            when (order.paymentMethod) {
                PaymentMethod.CASH -> {
                    Row {
                        Text("Tiền mặt", Modifier.weight(1f))
                        MoneyText(order.cashReceivedVnd ?: 0)
                    }
                    Row {
                        Text("Tiền thừa", Modifier.weight(1f))
                        MoneyText(order.changeVnd ?: 0)
                    }
                }
                PaymentMethod.TRANSFER -> Text("Chuyển khoản (đã nhận đủ)", style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(Space.md))
            Text("Cảm ơn quý khách!", style = MaterialTheme.typography.bodyMedium)
        }

        // Print states: S11-S (sent), S11-P (unknown result), failed.
        when {
            printing -> {
                Spacer(Modifier.height(Space.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(Space.md))
                    Text("Đang gửi dữ liệu in…", style = MaterialTheme.typography.bodyLarge)
                }
            }
            printOutcome is PrintOutcome.Sent -> {
                Spacer(Modifier.height(Space.md))
                Text("Đã gửi dữ liệu in tới máy in.", style = MaterialTheme.typography.bodyLarge, color = LocalQthTokens.current.success)
            }
            printOutcome is PrintOutcome.Unknown -> {
                Spacer(Modifier.height(Space.md))
                SectionCard(Modifier.fillMaxWidth()) {
                    Text("Chưa rõ kết quả in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    Text(
                        "Kết nối bị ngắt giữa chừng. Hãy kiểm tra giấy đã ra chưa; nếu chưa, bấm In lại. Ứng dụng không tự in lại để tránh in trùng.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            printOutcome is PrintOutcome.Failed -> {
                Spacer(Modifier.height(Space.md))
                Text("In thất bại: ${printOutcome.message}", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
            }
        }

        Spacer(Modifier.height(Space.xl))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            PrimaryButton(
                text = if (printOutcome == null) "In bill" else "In lại",
                onClick = onPrint,
                modifier = Modifier.weight(1f),
                enabled = !printing,
            )
            OutlinedButton(
                onClick = { ShareHelper.shareReceiptText(context, receipt) },
                modifier = Modifier.weight(1f).heightIn(min = 52.dp),
            ) { Text("Chia sẻ") }
        }
        if (!hasPrinter) {
            Spacer(Modifier.height(Space.sm))
            Text(
                "Chưa thiết lập máy in — vào Cài đặt → Máy in của tôi để kết nối. Bạn vẫn chia sẻ phiếu được.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.height(Space.md))
        OutlinedButton(
            onClick = { ShareHelper.shareReceiptPng(context, receipt) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Chia sẻ ảnh phiếu (PNG)") }
        Spacer(Modifier.height(Space.md))
        PrimaryButton("Đơn mới", onNewOrder, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.sm))
        TextButton(onClick = onViewOrder, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Xem chi tiết đơn")
        }
    }
}
