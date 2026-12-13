package com.quaytaphoa.app.feature.home

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Store
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.Money
import com.quaytaphoa.app.domain.Shop

/** S03 — Home chủ (Tổng quan chủ). Owner sees revenue + shortcuts. */
@Composable
fun OwnerHomeScreen(
    shop: Shop,
    revenueVnd: Long,
    orderCount: Int,
    pendingSendCount: Int,
    cartSubtotalVnd: Long,
    cartItemCount: Int,
    onScan: () -> Unit,
    onSearch: () -> Unit,
    onCart: () -> Unit,
    onSharedCounter: () -> Unit,
    onPrinter: () -> Unit,
    onRevenue: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text(shop.name, style = MaterialTheme.typography.titleLarge)
        Text("Tổng quan chủ", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            Text("Doanh thu hôm nay", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            MoneyText(revenueVnd, style = MaterialTheme.typography.displaySmall)
            Text("$orderCount đơn đã bán", style = MaterialTheme.typography.bodyMedium)
            if (pendingSendCount > 0) {
                Spacer(Modifier.height(Space.sm))
                StatusChip(
                    "Đang chờ gửi $pendingSendCount đơn",
                    MaterialTheme.colorScheme.primaryContainer,
                    MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
            Spacer(Modifier.height(Space.md))
            TextButton(onClick = onRevenue) { Text("Xem doanh thu") }
        }

        Spacer(Modifier.height(Space.lg))
        PrimaryButton("Quét mã để bán", onScan, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.md))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            OutlinedButton(onClick = onSearch, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(Space.sm))
                Text("Tìm hàng")
            }
            OutlinedButton(onClick = onCart, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(if (cartItemCount > 0) "Giỏ · ${Money.format(cartSubtotalVnd)}" else "Giỏ hàng")
            }
        }
        Spacer(Modifier.height(Space.lg))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            ShortcutCard("Quầy chung", Icons.Filled.Store, onSharedCounter, Modifier.weight(1f))
            ShortcutCard("Máy in", Icons.Filled.Print, onPrinter, Modifier.weight(1f))
        }
    }
}

/** S04 — Home nhân viên (Quầy nhân viên). Staff sells only; no revenue shown. */
@Composable
fun StaffHomeScreen(
    shop: Shop,
    pendingSendCount: Int,
    cartSubtotalVnd: Long,
    cartItemCount: Int,
    connected: Boolean,
    onScan: () -> Unit,
    onSearch: () -> Unit,
    onCart: () -> Unit,
    onMyOrders: () -> Unit,
    onSyncNow: () -> Unit = {},
) {
    Column(
        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text(shop.name, style = MaterialTheme.typography.titleLarge)
        Text("Quầy nhân viên", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.QrCodeScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Space.md))
                Column {
                    Text(
                        if (connected) "Đang kết nối với quầy chủ" else "Đang bán offline trên thiết bị này",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        if (pendingSendCount > 0) "$pendingSendCount đơn trên thiết bị này đang chờ gửi"
                        else "Mọi đơn đã được gửi",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            if (pendingSendCount > 0) {
                Spacer(Modifier.height(Space.sm))
                Text(
                    "App tự gửi khi gặp quầy chủ trong cùng Wi-Fi. Bấm Đồng bộ ngay để thử gửi ngay bây giờ.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.sm))
                OutlinedButton(onClick = onSyncNow, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                    Text("Đồng bộ ngay")
                }
            }
        }

        Spacer(Modifier.height(Space.lg))
        PrimaryButton("Quét mã để bán", onScan, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.md))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            OutlinedButton(onClick = onSearch, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Icon(Icons.Filled.Search, contentDescription = null)
                Spacer(Modifier.width(Space.sm))
                Text("Tìm hàng")
            }
            OutlinedButton(onClick = onCart, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text(if (cartItemCount > 0) "Giỏ · ${Money.format(cartSubtotalVnd)}" else "Giỏ hàng")
            }
        }
        Spacer(Modifier.height(Space.md))
        TextButton(onClick = onMyOrders, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Đơn của tôi")
        }
    }
}

@Composable
private fun ShortcutCard(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Card(
        onClick = onClick,
        modifier = modifier.heightIn(min = 88.dp),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Column(Modifier.padding(Space.lg)) {
            Icon(icon, contentDescription = title, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(Space.sm))
            Text(title, style = MaterialTheme.typography.titleMedium)
        }
    }
}
