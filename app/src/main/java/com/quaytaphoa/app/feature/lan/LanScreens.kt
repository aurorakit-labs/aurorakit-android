package com.quaytaphoa.app.feature.lan

import kotlinx.coroutines.launch

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.DeviceInfo
import com.quaytaphoa.app.domain.Role
import com.quaytaphoa.app.platform.lan.ClientState
import com.quaytaphoa.app.platform.lan.DiscoveredShop
import com.quaytaphoa.app.platform.lan.HostState
import com.quaytaphoa.app.platform.share.QrCode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** S15 — Tìm shop (NSD discovery on the local network). */
@Composable
fun FindShopScreen(
    clientState: ClientState,
    onStartDiscovery: () -> Unit,
    onStopDiscovery: () -> Unit,
    onSelect: (DiscoveredShop) -> Unit,
    onManualJoin: () -> Unit,
) {
    DisposableEffect(Unit) {
        onStartDiscovery()
        onDispose { onStopDiscovery() }
    }
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Tìm cửa hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Điện thoại của chủ và nhân viên cần cùng mạng Wi-Fi. Chủ mở Quầy chung trước, rồi chọn cửa hàng ở đây.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))
        if (clientState.discovering) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(24.dp))
                Spacer(Modifier.width(Space.md))
                Text("Đang tìm cửa hàng trên mạng…")
            }
            Spacer(Modifier.height(Space.lg))
        }
        clientState.pairingError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(Space.md))
        }
        if (clientState.shops.isEmpty()) {
            EmptyState(
                title = "Chưa thấy cửa hàng nào",
                message = "Kiểm tra hai máy cùng Wi-Fi, chủ đã mở Quầy chung chưa. Một số Wi-Fi công cộng chặn các máy thấy nhau — khi đó hãy nhập mã mời thủ công.",
                actionText = "Nhập mã mời thủ công",
                onAction = onManualJoin,
            )
        } else {
            clientState.shops.forEach { shop ->
                Card(
                    onClick = { onSelect(shop) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = Space.xs),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(Space.lg)) {
                        Text(shop.serviceName.removePrefix("QuayTapHoa-"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Chạm để nhập mã mời và tham gia",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.lg))
        TextButton(onClick = onManualJoin, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Không thấy cửa hàng? Nhập mã mời thủ công")
        }
    }
}

/** S16 — Tham gia shop (invite code / QR). */
@Composable
fun JoinShopScreen(
    shop: DiscoveredShop?,
    clientState: ClientState,
    onPair: suspend (String) -> Result<String>,
    onJoined: () -> Unit,
    onScanQr: ((String) -> Unit) -> Unit,
) {
    var code by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Tham gia cửa hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Nhập mã mời 6 số mà chủ cửa hàng đang hiển thị (mã có hiệu lực 5 phút), hoặc quét QR trên máy chủ.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (shop == null) {
            Spacer(Modifier.height(Space.md))
            Text(
                "Chưa chọn cửa hàng trên mạng. Quay lại màn Tìm cửa hàng, hoặc hỏi chủ kiểm tra Wi-Fi.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        Spacer(Modifier.height(Space.xl))
        QthTextField(
            label = "Mã mời 6 số",
            value = code,
            onValueChange = { code = it.filter { c -> c.isDigit() }.take(6); error = null },
            errorText = error ?: clientState.pairingError,
            keyboardType = KeyboardType.NumberPassword,
            placeholder = "Ví dụ: 482913",
        )
        Spacer(Modifier.height(Space.md))
        OutlinedButton(
            onClick = {
                onScanQr { scanned ->
                    // QR content: quaytaphoa-pair:<code>
                    code = scanned.removePrefix("quaytaphoa-pair:").filter { it.isDigit() }.take(6)
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Quét QR mã mời") }
        Spacer(Modifier.height(Space.lg))
        PrimaryButton(
            text = if (pairing) "Đang chờ chủ xác nhận…" else "Tham gia quầy",
            onClick = {
                if (code.length != 6) {
                    error = "Mã mời gồm 6 số"
                    return@PrimaryButton
                }
                if (shop == null) {
                    error = "Chưa chọn cửa hàng trên mạng"
                    return@PrimaryButton
                }
                pairing = true
                scope.launch {
                    val result = onPair(code)
                    pairing = false
                    if (result.isSuccess) onJoined()
                    else error = result.exceptionOrNull()?.message ?: "Ghép quầy thất bại"
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !pairing,
        )
        Spacer(Modifier.height(Space.md))
        Text(
            "Sau khi nhập mã đúng, chủ cửa hàng sẽ xác nhận thiết bị này trên máy của họ. Ghép thất bại không ảnh hưởng việc bán offline.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** S17 — Thiết bị / Quầy chung (host controls, invite code, paired devices, revoke). */
@Composable
fun SharedCounterScreen(
    hostState: HostState,
    devices: List<DeviceInfo>,
    isPro: Boolean,
    hostFingerprintShort: String,
    onStartHost: () -> Unit,
    onStopHost: () -> Unit,
    onGenerateInvite: () -> Unit,
    onConfirmPairing: (Boolean) -> Unit,
    onRevoke: (DeviceInfo) -> Unit,
    onUpgradePro: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Quầy chung", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Mở quầy chung để nhân viên bán trên máy của họ và gửi đơn về máy chủ này qua Wi-Fi nội bộ.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        if (!isPro) {
            SectionCard(Modifier.fillMaxWidth()) {
                Text("Mở quầy chung là tính năng Pro", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Nhân viên tham gia quầy miễn phí, không cần mua Pro. Chủ cần Pro Lifetime để mở quầy chung.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(Space.md))
                PrimaryButton("Xem gói Pro", onUpgradePro)
            }
            Spacer(Modifier.height(Space.lg))
        }

        SectionCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        if (hostState.running) "Quầy chung đang mở" else "Quầy chung đang đóng",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        "Dấu vân tay máy chủ: $hostFingerprintShort",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = hostState.running,
                    onCheckedChange = { if (it) onStartHost() else onStopHost() },
                    enabled = isPro,
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            hostState.lastError?.let {
                Spacer(Modifier.height(Space.sm))
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            if (hostState.running) {
                Spacer(Modifier.height(Space.md))
                if (hostState.inviteCode == null) {
                    PrimaryButton("Tạo mã mời cho nhân viên", onGenerateInvite, Modifier.fillMaxWidth())
                } else {
                    InviteCodeView(hostState.inviteCode, hostState.inviteExpiresAtUtc)
                    Spacer(Modifier.height(Space.sm))
                    TextButton(onClick = onGenerateInvite) { Text("Tạo mã mới") }
                }
            }
        }

        Spacer(Modifier.height(Space.xl))
        Text("Thiết bị đã ghép", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        if (devices.isEmpty()) {
            Text("Chưa có thiết bị nhân viên nào.", style = MaterialTheme.typography.bodyMedium)
        } else {
            devices.forEach { device ->
                Card(
                    Modifier.fillMaxWidth().padding(vertical = Space.xs),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(device.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (device.revokedAtUtc != null) "Đã thu hồi" else "Nhân viên · đang hoạt động",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (device.revokedAtUtc != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (device.revokedAtUtc == null) {
                            TextButton(onClick = { onRevoke(device) }) {
                                Text("Thu hồi", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.md))
        Text(
            "Thu hồi chặn thiết bị gửi đơn mới; đơn đã nhận vẫn giữ nguyên. Nhân viên bị thu hồi vẫn xem được dữ liệu trên máy của họ.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    hostState.pendingPairing?.let { pending ->
        AlertDialog(
            onDismissRequest = { onConfirmPairing(false) },
            title = { Text("Xác nhận thiết bị mới") },
            text = {
                Text(
                    "Thiết bị \"${pending.deviceName}\" (dấu vân tay ${pending.fingerprint}) muốn tham gia quầy. Chỉ xác nhận nếu đây là máy nhân viên của bạn.",
                )
            },
            confirmButton = { TextButton(onClick = { onConfirmPairing(true) }) { Text("Xác nhận") } },
            dismissButton = { TextButton(onClick = { onConfirmPairing(false) }) { Text("Từ chối") } },
        )
    }
}

@Composable
private fun InviteCodeView(code: String, expiresAtUtc: Long) {
    var qrBitmap by remember { mutableStateOf<android.graphics.Bitmap?>(null) }
    LaunchedEffect(code) {
        qrBitmap = withContext(Dispatchers.Default) { QrCode.bitmap("quaytaphoa-pair:$code", 360) }
    }
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Text("Mã mời cho nhân viên", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(code, style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
        qrBitmap?.let {
            Image(it.asImageBitmap(), contentDescription = "QR mã mời ghép quầy", modifier = Modifier.size(180.dp))
        }
        val remaining = ((expiresAtUtc - System.currentTimeMillis()) / 1000).coerceAtLeast(0)
        Text(
            "Mã hết hạn sau ${remaining / 60}:${(remaining % 60).toString().padStart(2, '0')}. Không chia sẻ mã ngoài nhân viên.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
