package com.quaytaphoa.app.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Print
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.platform.print.DiscoveredPrinter
import com.quaytaphoa.app.platform.print.PrintOutcome
import com.quaytaphoa.app.platform.share.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** S20 — Cài đặt / Backup (settings home with links to S18/S19/S21/S17). */
/** URL chính sách bảo mật công khai (khai trong Play Console và liên kết từ trong app). */
const val PRIVACY_POLICY_URL = "https://tuanldhe160710.github.io/quay-tap-hoa-privacy/"

@Composable
fun SettingsScreen(
    shop: Shop?,
    role: Role,
    isPro: Boolean,
    themeMode: String,
    onThemeChange: (String) -> Unit,
    onOpenShops: () -> Unit,
    onOpenPro: () -> Unit,
    onOpenPrinters: () -> Unit,
    onOpenSharedCounter: () -> Unit,
    onOpenPayment: () -> Unit,
    onOpenShopProfile: () -> Unit,
    onExportBackup: suspend () -> String,
    onPrepareRestore: (String) -> DomainResult<*>,
    backupPreviewText: String?,
    onConfirmRestore: suspend () -> DomainResult<Unit>,
    onCancelRestore: () -> Unit,
    message: String?,
    onClearMessage: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var busy by remember { mutableStateOf(false) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var showPrivacyPolicy by remember { mutableStateOf(false) }

    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            val json = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() ?: ""
                }.getOrDefault("")
            }
            when (val result = onPrepareRestore(json)) {
                is DomainResult.Ok -> showRestoreConfirm = true
                is DomainResult.Err -> onClearMessage()
            }
            busy = false
        }
    }

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Cài đặt", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            Text("Cửa hàng hiện tại", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(shop?.name ?: "Chưa có cửa hàng", style = MaterialTheme.typography.titleMedium)
            Text(
                if (role == Role.STAFF) "Vai trò: Nhân viên" else "Vai trò: Chủ cửa hàng",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(Space.md))
            OutlinedButton(onClick = onOpenShops, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Danh sách cửa hàng")
            }
            Spacer(Modifier.height(Space.sm))
            OutlinedButton(onClick = onOpenShopProfile, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Thông tin cửa hàng (in trên phiếu)")
            }
            Spacer(Modifier.height(Space.sm))
            OutlinedButton(onClick = onOpenPayment, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Thanh toán VietQR")
            }
        }

        Spacer(Modifier.height(Space.lg))
        SectionCard(Modifier.fillMaxWidth()) {
            Text("Thông tin", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(Space.md))
            OutlinedButton(onClick = { showPrivacyPolicy = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Chính sách bảo mật (Privacy Policy)")
            }
            Spacer(Modifier.height(Space.sm))
            Text(
                "Dữ liệu bán hàng lưu trên máy này. App không cần Internet để bán hàng.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        if (showPrivacyPolicy) {
            AlertDialog(
                onDismissRequest = { showPrivacyPolicy = false },
                title = { Text("Chính sách bảo mật") },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        Text(
                            "Quầy Tạp Hóa là ứng dụng bán hàng tại quầy hoạt động không cần Internet. " +
                                "Toàn bộ dữ liệu cửa hàng, sản phẩm, đơn hàng và thông tin khách hàng do bạn nhập " +
                                "được lưu ngay trên thiết bị của bạn. Ứng dụng không có máy chủ riêng và không gửi " +
                                "dữ liệu bán hàng ra ngoài.\n\n" +
                                "Đồng bộ giữa các quầy chỉ truyền trực tiếp qua mạng Wi-Fi nội bộ của cửa hàng, " +
                                "không qua Internet. Mã VietQR được tạo ngay trên thiết bị; ứng dụng không xử lý " +
                                "hay xác minh giao dịch ngân hàng.\n\n" +
                                "Camera chỉ dùng để quét mã vạch và mã QR ghép quầy. Bluetooth và mạng nội bộ chỉ " +
                                "dùng để kết nối máy in và ghép quầy. Ứng dụng không truy cập danh bạ, vị trí, " +
                                "ảnh hay micro; không thu thập dữ liệu cá nhân, không quảng cáo, không theo dõi " +
                                "và không chia sẻ dữ liệu với bên thứ ba.\n\n" +
                                "Bạn có thể sao lưu dữ liệu trong Cài đặt. Xóa ứng dụng sẽ xóa toàn bộ dữ liệu " +
                                "trên thiết bị; hãy sao lưu trước khi xóa. Cập nhật: 13/12/2026.\n\n" +
                                "Bản đầy đủ: $PRIVACY_POLICY_URL",
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showPrivacyPolicy = false }) { Text("Đóng") }
                },
            )
        }

        Spacer(Modifier.height(Space.lg))
        SectionCard(Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(if (isPro) "Pro Lifetime đã kích hoạt" else "Gói miễn phí", style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (isPro) "Nhiều cửa hàng, quầy chung, doanh thu theo quầy, tự động in."
                        else "Nâng cấp để mở quầy chung, nhiều cửa hàng và doanh thu theo quầy.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (isPro) Icon(Icons.Filled.Check, contentDescription = "Đã có Pro", tint = LocalQthTokens.current.success)
            }
            Spacer(Modifier.height(Space.md))
            PrimaryButton(if (isPro) "Quản lý Pro" else "Nâng cấp Pro Lifetime", onOpenPro, Modifier.fillMaxWidth())
        }

        Spacer(Modifier.height(Space.lg))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.md)) {
            OutlinedButton(onClick = onOpenPrinters, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Icon(Icons.Filled.Print, contentDescription = null)
                Spacer(Modifier.width(Space.sm))
                Text("Máy in của tôi")
            }
            OutlinedButton(onClick = onOpenSharedCounter, modifier = Modifier.weight(1f).heightIn(min = 52.dp)) {
                Text("Quầy chung")
            }
        }

        Spacer(Modifier.height(Space.xl))
        Text("Giao diện", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            listOf("system" to "Theo hệ thống", "light" to "Sáng", "dark" to "Tối").forEach { (value, label) ->
                FilterChip(
                    selected = themeMode == value,
                    onClick = { onThemeChange(value) },
                    label = { Text(label) },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
        }

        Spacer(Modifier.height(Space.xl))
        Text("Sao lưu và khôi phục", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "File sao lưu chứa cửa hàng, sản phẩm và đơn hàng. Không chứa quyền Pro hay khóa thiết bị. Khôi phục sẽ tạo bản an toàn trước khi thay dữ liệu.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.md))
        PrimaryButton(
            text = if (busy) "Đang xử lý…" else "Xuất file sao lưu",
            onClick = {
                busy = true
                scope.launch {
                    val json = onExportBackup()
                    val file = withContext(Dispatchers.IO) {
                        val dir = File(context.cacheDir, "shared").apply { mkdirs() }
                        File(dir, "quaytaphoa-backup.json").apply { writeText(json) }
                    }
                    ShareHelper.shareFile(context, file, "application/json", "Chia sẻ file sao lưu")
                    busy = false
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !busy,
        )
        Spacer(Modifier.height(Space.md))
        OutlinedButton(
            onClick = { importLauncher.launch(arrayOf("application/json", "text/plain")) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
            enabled = !busy,
        ) { Text("Khôi phục từ file sao lưu") }

        message?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        Spacer(Modifier.height(Space.xl))
        Text(
            "Quầy Tạp Hóa 1.0.0 · Bán hàng offline, dữ liệu lưu trên thiết bị này.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showRestoreConfirm) {
        AlertDialog(
            onDismissRequest = {
                showRestoreConfirm = false
                onCancelRestore()
            },
            title = { Text("Khôi phục dữ liệu?") },
            text = {
                Text(
                    (backupPreviewText ?: "File sao lưu hợp lệ.") +
                        "\n\nDữ liệu hiện tại sẽ được lưu thành bản an toàn trước khi thay. Tiếp tục?",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    scope.launch { onConfirmRestore() }
                }) { Text("Khôi phục") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    onCancelRestore()
                }) { Text("Hủy") }
            },
        )
    }
}

/** S18 — Danh sách shop (switch/create; multiple shops need Pro). */
@Composable
fun ShopListScreen(
    shops: List<Shop>,
    currentShopId: String?,
    isPro: Boolean,
    onSelect: (Shop) -> Unit,
    onCreate: () -> Unit,
    onUpgradePro: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Danh sách cửa hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.lg))
        shops.forEach { shop ->
            Card(
                onClick = { onSelect(shop) },
                modifier = Modifier.fillMaxWidth().padding(vertical = Space.xs),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (shop.id == currentShopId) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                ),
            ) {
                Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(shop.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Múi giờ ${shop.timezone}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (shop.id == currentShopId) {
                        Icon(Icons.Filled.Check, contentDescription = "Đang chọn", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.lg))
        if (isPro || shops.isEmpty()) {
            PrimaryButton("Tạo cửa hàng mới", onCreate, Modifier.fillMaxWidth())
        } else {
            SectionCard(Modifier.fillMaxWidth()) {
                Text("Nhiều cửa hàng là tính năng Pro", style = MaterialTheme.typography.titleMedium)
                Text(
                    "Gói miễn phí gồm một cửa hàng. Nâng cấp Pro Lifetime để tạo thêm cửa hàng; dữ liệu cũ vẫn mở được kể cả khi mất Pro.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(Space.md))
                PrimaryButton("Xem gói Pro", onUpgradePro)
            }
        }
    }
}

/** S19 — Pro Lifetime (one-time purchase, restore, lose-Pro behavior). */
@Composable
fun ProScreen(
    isPro: Boolean,
    priceText: String?,
    onPurchase: () -> Unit,
    onRestore: () -> Unit,
    message: String?,
    debugOverrideEnabled: Boolean,
    onDebugOverrideChange: (Boolean) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Pro Lifetime", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Mua một lần, dùng mãi. Giá hiển thị lấy từ Google Play theo tài khoản của bạn.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        SectionCard(Modifier.fillMaxWidth()) {
            Text("Miễn phí gồm", style = MaterialTheme.typography.titleMedium)
            listOf(
                "Một cửa hàng, sản phẩm và đơn không giới hạn theo gói",
                "Bán hàng, phiếu, lịch sử, doanh thu ngày",
                "Sao lưu, widget cơ bản, in phiếu cơ bản",
                "Tham gia quầy với vai trò nhân viên",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
        Spacer(Modifier.height(Space.md))
        SectionCard(Modifier.fillMaxWidth()) {
            Text("Pro bổ sung", style = MaterialTheme.typography.titleMedium)
            listOf(
                "Nhiều cửa hàng",
                "Mở quầy chung cho nhân viên",
                "Doanh thu theo từng quầy",
                "Tự động in phiếu sau khi lưu đơn",
            ).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
            Spacer(Modifier.height(Space.md))
            Text(
                "Nhân viên không cần mua Pro. Khi mất quyền Pro, bạn vẫn mở được mọi đơn và phiếu đã lưu.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }

        Spacer(Modifier.height(Space.xl))
        if (isPro) {
            SectionCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = LocalQthTokens.current.success)
                    Spacer(Modifier.width(Space.md))
                    Text("Pro Lifetime đã kích hoạt trên thiết bị này", style = MaterialTheme.typography.titleMedium)
                }
            }
        } else {
            PrimaryButton(
                text = "Mua Pro Lifetime" + (priceText?.let { " · $it" } ?: ""),
                onClick = onPurchase,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(Space.md))
        OutlinedButton(onClick = onRestore, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Text("Khôi phục mua hàng")
        }
        message?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }

        if (com.quaytaphoa.app.BuildConfig.DEBUG) {
            Spacer(Modifier.height(Space.xl))
            SectionCard(Modifier.fillMaxWidth()) {
                Text("Chỉ bản gỡ lỗi (DEBUG)", style = MaterialTheme.typography.titleMedium)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Bật Pro thử nghiệm trên máy này", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = debugOverrideEnabled, onCheckedChange = onDebugOverrideChange, modifier = Modifier.heightIn(min = 48.dp))
                }
                Text(
                    "Dùng để kiểm tra các tính năng Pro khi chưa có sandbox Play. Bản phát hành không có tùy chọn này.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** S21 — Máy in của tôi (saved printer profiles). */
@Composable
fun PrinterListScreen(
    profiles: List<PrinterProfile>,
    onAdd: () -> Unit,
    onOpen: (PrinterProfile) -> Unit,
    lastUsedProfileId: String? = null,
) {
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Máy in của tôi", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            // Khi chưa có máy in, nút duy nhất nằm ở trạng thái trống bên dưới — không lặp thêm nút ở tiêu đề.
            if (profiles.isNotEmpty()) {
                IconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = "Thêm máy in")
                }
            }
        }
        Spacer(Modifier.height(Space.md))
        if (profiles.isEmpty()) {
            EmptyState(
                title = "Chưa có máy in nào",
                message = "Kết nối máy in nhiệt 58mm hoặc 80mm qua Bluetooth để in phiếu. Không có máy in vẫn chia sẻ phiếu được.",
                actionText = "Tìm và kết nối máy in",
                onAction = onAdd,
            )
        } else {
            profiles.forEach { profile ->
                Card(
                    onClick = { onOpen(profile) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = Space.xs),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Row(Modifier.padding(Space.lg), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.Print, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(Space.md))
                        Column(Modifier.weight(1f)) {
                            Text(profile.displayName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                "${profile.paperWidthMm}mm · ${transportLabel(profile.transport)}" +
                                    (if (profile.isEmulator) " · Giả lập dev" else "") +
                                    (if (profile.autoPrint) " · Tự động in" else "") +
                                    if (profile.id == lastUsedProfileId) " · Dùng gần nhất" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (profile.transport == PrinterTransport.LAN) {
                                Text(
                                    profile.address,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

fun isAndroidEmulator(): Boolean {
    val fingerprint = android.os.Build.FINGERPRINT ?: ""
    val model = android.os.Build.MODEL ?: ""
    val product = android.os.Build.PRODUCT ?: ""
    return fingerprint.contains("generic", ignoreCase = true) ||
        model.contains("Emulator", ignoreCase = true) ||
        product.contains("sdk", ignoreCase = true)
}

fun transportLabel(transport: PrinterTransport): String = when (transport) {
    PrinterTransport.SPP -> "Bluetooth (SPP)"
    PrinterTransport.BLE -> "Bluetooth LE"
    PrinterTransport.LAN -> "Mạng LAN"
}

/** S22 — Tìm và kết nối máy in (searching state, Bluetooth permission). */
@Composable
fun PrinterSearchScreen(
    bonded: List<DiscoveredPrinter>,
    bluetoothEnabled: Boolean,
    onSelect: (DiscoveredPrinter) -> Unit,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            android.os.Build.VERSION.SDK_INT < 31 ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED,
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { results ->
        hasPermission = results.values.all { it }
        if (hasPermission) onRefresh()
    }
    var showOtherDevices by remember { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Tìm và kết nối máy in", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Ghép máy in trong cài đặt Bluetooth của điện thoại trước, rồi chọn máy ở đây. Ứng dụng hỗ trợ máy in nhiệt ESC/POS 58mm và 80mm.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        if (!hasPermission) {
            SectionCard(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Bluetooth, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                    Spacer(Modifier.width(Space.md))
                    Text("Cần quyền Bluetooth để tìm máy in", style = MaterialTheme.typography.titleMedium)
                }
                Spacer(Modifier.height(Space.md))
                PrimaryButton(
                    "Cấp quyền Bluetooth",
                    onClick = {
                        launcher.launch(
                            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_SCAN),
                        )
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            return@Column
        }

        if (!bluetoothEnabled) {
            Text(
                "Bluetooth đang tắt. Hãy bật Bluetooth rồi quay lại màn này.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(Space.md))
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(22.dp))
            Spacer(Modifier.width(Space.md))
            Text("Máy in đã ghép nối trên điện thoại này", style = MaterialTheme.typography.titleMedium)
        }
        Spacer(Modifier.height(Space.md))
        val likelyPrinters = bonded.filter { it.likelyPrinter }
        val otherDevices = bonded.filter { !it.likelyPrinter }
        val printerCard: @Composable (DiscoveredPrinter) -> Unit = { printer ->
            Card(
                onClick = { onSelect(printer) },
                modifier = Modifier.fillMaxWidth().padding(vertical = Space.xs),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            ) {
                Column(Modifier.padding(Space.lg)) {
                    Text(printer.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "${transportLabel(printer.transport)} · ${printer.address}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        if (bonded.isEmpty()) {
            EmptyState(
                title = "Chưa thấy máy in đã ghép",
                message = "Mở Cài đặt Bluetooth của điện thoại, ghép máy in, rồi quay lại bấm Làm mới.",
                actionText = "Làm mới",
                onAction = onRefresh,
            )
        } else {
            if (likelyPrinters.isEmpty()) {
                Text(
                    "Chưa thấy thiết bị nào giống máy in trong các thiết bị đã ghép. Nếu máy in của bạn có tên lạ, bật \"Hiện thiết bị Bluetooth khác\" bên dưới để tìm trong mọi thiết bị đã ghép.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.sm))
            }
            likelyPrinters.forEach { printer -> printerCard(printer) }
            Spacer(Modifier.height(Space.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Hiện thiết bị Bluetooth khác", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "MacBook, tai nghe, điện thoại… chỉ hiện khi bật. Chỉ chọn khi bạn chắc chắn đó là máy in.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(
                    checked = showOtherDevices,
                    onCheckedChange = { showOtherDevices = it },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            if (showOtherDevices) {
                if (otherDevices.isEmpty()) {
                    Text(
                        "Không có thiết bị Bluetooth nào khác đã ghép.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                otherDevices.forEach { printer -> printerCard(printer) }
            }
            Spacer(Modifier.height(Space.md))
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Làm mới danh sách")
            }
        }

        Spacer(Modifier.height(Space.xl))
        Text("Máy in mạng LAN", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Máy in mạng tự quảng bá trên Wi-Fi sẽ hiện ở đây. Giả lập trên máy tính thường không quảng bá — nhập IP tay ở dưới.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.sm))
        val lanPrinters = rememberLanPrinters()
        if (lanPrinters.isEmpty()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(Modifier.size(20.dp))
                Spacer(Modifier.width(Space.md))
                Text(
                    "Đang tìm máy in mạng…",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(Space.sm))
        } else {
            lanPrinters.forEach { printer ->
                Card(
                    onClick = { onSelect(printer) },
                    modifier = Modifier.fillMaxWidth().padding(vertical = Space.xs),
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                ) {
                    Column(Modifier.padding(Space.lg)) {
                        Text(printer.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            "Mạng LAN · ${printer.address}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
            Spacer(Modifier.height(Space.sm))
        }
        var lanAddress by remember { mutableStateOf("") }
        QthTextField("Địa chỉ IP máy in (cổng 9100)", lanAddress, { lanAddress = it }, placeholder = "Ví dụ: 192.168.1.50")
        Spacer(Modifier.height(Space.sm))
        OutlinedButton(
            onClick = {
                if (lanAddress.isNotBlank()) {
                    onSelect(DiscoveredPrinter("Máy in LAN", lanAddress.trim(), PrinterTransport.LAN, bonded = false))
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Kết nối máy in LAN") }

        Spacer(Modifier.height(Space.xl))
        Text("Giả lập máy in trên máy tính (dev)", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Mở phần mềm giả lập ESC/POS trên máy tính (ví dụ CrossEscPos) cho nghe cổng 9100. " +
                "Máy thật nhập IP LAN của máy tính; Android Emulator dùng 10.0.2.2. " +
                "Hồ sơ giả lập chỉ lưu trên máy dev, không ảnh hưởng bản phát hành/TestFlight.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.sm))
        var emulatorAddress by remember { mutableStateOf(if (isAndroidEmulator()) "10.0.2.2:9100" else "") }
        QthTextField("IP máy tính chạy giả lập", emulatorAddress, { emulatorAddress = it }, placeholder = "Ví dụ: 192.168.1.20:9100")
        Spacer(Modifier.height(Space.sm))
        OutlinedButton(
            onClick = {
                if (emulatorAddress.isNotBlank()) {
                    onSelect(
                        DiscoveredPrinter(
                            "Giả lập ESC/POS trên máy tính",
                            emulatorAddress.trim(),
                            PrinterTransport.LAN,
                            bonded = false,
                            isEmulator = true,
                        ),
                    )
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Thêm giả lập máy in") }
    }
}

/**
 * Tìm máy in mạng qua NSD (Bonjour): _pdl-datastream (RAW 9100), _ipp, _printer.
 * Trả danh sách máy in đã phân giải được host; dừng quét khi rời màn hình.
 */
@Composable
private fun rememberLanPrinters(): List<DiscoveredPrinter> {
    val context = LocalContext.current
    var printers by remember { mutableStateOf<List<DiscoveredPrinter>>(emptyList()) }
    DisposableEffect(context) {
        val nsdManager = context.getSystemService(android.net.nsd.NsdManager::class.java)
        val listeners = mutableListOf<android.net.nsd.NsdManager.DiscoveryListener>()
        if (nsdManager != null) {
            val resolveListener = object : android.net.nsd.NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: android.net.nsd.NsdServiceInfo, errorCode: Int) = Unit
                override fun onServiceResolved(serviceInfo: android.net.nsd.NsdServiceInfo) {
                    val host = serviceInfo.host?.hostAddress ?: return
                    val printer = DiscoveredPrinter(
                        name = serviceInfo.serviceName ?: "Máy in mạng",
                        address = "$host:9100",
                        transport = PrinterTransport.LAN,
                        bonded = false,
                    )
                    printers = (printers + printer).distinctBy { it.address }
                }
            }
            listOf("_pdl-datastream._tcp", "_ipp._tcp", "_printer._tcp").forEach { type ->
                val listener = object : android.net.nsd.NsdManager.DiscoveryListener {
                    override fun onDiscoveryStarted(serviceType: String) = Unit
                    override fun onDiscoveryStopped(serviceType: String) = Unit
                    override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
                    override fun onServiceLost(serviceInfo: android.net.nsd.NsdServiceInfo) = Unit
                    override fun onServiceFound(serviceInfo: android.net.nsd.NsdServiceInfo) {
                        try {
                            nsdManager.resolveService(serviceInfo, resolveListener)
                        } catch (e: Exception) {
                            // Dịch vụ biến mất giữa chừng: bỏ qua, lần quét sau sẽ thấy lại.
                        }
                    }
                }
                listeners += listener
                try {
                    nsdManager.discoverServices(type, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, listener)
                } catch (e: Exception) {
                    // NSD không khả dụng trên thiết bị này: vẫn còn nhập IP tay.
                }
            }
        }
        onDispose {
            listeners.forEach { listener ->
                try {
                    nsdManager?.stopServiceDiscovery(listener)
                } catch (e: Exception) {
                    // Đã dừng trước đó.
                }
            }
        }
    }
    return printers
}

/** Banner kết quả in thử: cùng bề rộng với nút In thử để hai khối thẳng hàng, cân đối. */
@Composable
private fun PrintResultBanner(success: Boolean, message: String) {
    val color = if (success) LocalQthTokens.current.success else MaterialTheme.colorScheme.error
    Surface(
        color = color.copy(alpha = 0.10f),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            Modifier.padding(Space.md),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = if (success) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(22.dp),
            )
            Spacer(Modifier.width(Space.sm))
            Text(message, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        }
    }
}

/** S23 — Cấu hình và in thử (paper size, bitmap fallback, auto-print, test states incl. out-of-paper hint). */
@Composable
fun PrinterConfigScreen(
    initial: PrinterProfile,
    isPro: Boolean,
    testOutcome: PrintOutcome?,
    testing: Boolean,
    onSave: (PrinterProfile) -> Unit,
    onTest: (PrinterProfile) -> Unit,
    onDelete: (() -> Unit)?,
    onUpgradePro: () -> Unit,
) {
    var name by remember { mutableStateOf(initial.displayName) }
    var paper by remember { mutableStateOf(initial.paperWidthMm) }
    var transport by remember { mutableStateOf(initial.transport) }
    var address by remember { mutableStateOf(initial.address) }
    var isEmulator by remember { mutableStateOf(initial.isEmulator) }
    var useBitmap by remember { mutableStateOf(initial.useBitmapFallback) }
    var autoPrint by remember { mutableStateOf(initial.autoPrint) }

    fun current() = initial.copy(
        displayName = name.ifBlank { initial.displayName },
        paperWidthMm = paper,
        transport = transport,
        address = address.trim().ifEmpty { initial.address },
        useBitmapFallback = useBitmap,
        autoPrint = autoPrint && isPro,
        isEmulator = isEmulator && transport == PrinterTransport.LAN,
    )

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Cấu hình máy in", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.lg))
        QthTextField("Tên máy in", name, { name = it })
        Spacer(Modifier.height(Space.md))
        if (transport == PrinterTransport.LAN) {
            QthTextField("Địa chỉ IP:cổng", address, { address = it }, placeholder = "Ví dụ: 192.168.1.20:9100")
            Spacer(Modifier.height(Space.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Đây là giả lập trên máy tính (dev)", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Mở phần mềm giả lập ESC/POS trên máy tính, cho nghe cổng 9100. Máy thật nhập IP LAN của máy tính; Android Emulator dùng 10.0.2.2.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Switch(checked = isEmulator, onCheckedChange = { isEmulator = it }, modifier = Modifier.heightIn(min = 48.dp))
            }
        } else {
            Text("Địa chỉ: ${initial.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        Spacer(Modifier.height(Space.lg))
        Text("Khổ giấy", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(selected = paper == 58, onClick = { paper = 58 }, label = { Text("58mm") }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(selected = paper == 80, onClick = { paper = 80 }, label = { Text("80mm") }, modifier = Modifier.heightIn(min = 48.dp))
        }
        Spacer(Modifier.height(Space.sm))
        Text(
            "Phiếu bị cắt mép: đổi khổ giấy cho khớp máy in rồi in thử lại. XP-Q200/POS-58 là 58mm; XP-80C/POS-80 là 80mm. Bản in thử có vạch căn mép ở đầu và cuối phiếu để kiểm tra.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(Modifier.height(Space.lg))
        Text("Kết nối", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(selected = transport == PrinterTransport.SPP, onClick = { transport = PrinterTransport.SPP }, label = { Text("Bluetooth SPP") }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(selected = transport == PrinterTransport.BLE, onClick = { transport = PrinterTransport.BLE }, label = { Text("Bluetooth LE") }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(selected = transport == PrinterTransport.LAN, onClick = { transport = PrinterTransport.LAN }, label = { Text("LAN") }, modifier = Modifier.heightIn(min = 48.dp))
        }

        Spacer(Modifier.height(Space.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("In tiếng Việt dạng ảnh (bitmap)", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Khuyên dùng: dấu tiếng Việt hiện đúng trên hầu hết máy in. Tắt nếu máy in của bạn hỗ trợ tiếng Việt sẵn.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(checked = useBitmap, onCheckedChange = { useBitmap = it }, modifier = Modifier.heightIn(min = 48.dp))
        }

        Spacer(Modifier.height(Space.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Tự động in sau khi lưu đơn", style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (isPro) "In ngay khi đơn được lưu." else "Tính năng Pro.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = autoPrint && isPro,
                onCheckedChange = { if (isPro) autoPrint = it else onUpgradePro() },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }

        Spacer(Modifier.height(Space.xl))
        PrimaryButton(
            text = if (testing) "Đang in thử…" else "In thử",
            onClick = { onTest(current()) },
            modifier = Modifier.fillMaxWidth(),
            enabled = !testing,
        )
        when {
            testing -> {
                Spacer(Modifier.height(Space.md))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(24.dp))
                    Spacer(Modifier.width(Space.md))
                    Text("Đang gửi dữ liệu in thử…")
                }
            }
            testOutcome is PrintOutcome.Sent -> {
                Spacer(Modifier.height(Space.md))
                PrintResultBanner(
                    success = true,
                    message = "Đã gửi bản in thử. Kiểm tra hai vạch căn mép ở đầu và cuối phiếu có nằm trọn trong giấy không; nếu bị cắt, đổi khổ giấy cho khớp máy rồi in thử lại. Chữ tiếng Việt có dấu phải rõ, không vỡ.",
                )
            }
            testOutcome is PrintOutcome.Unknown -> {
                Spacer(Modifier.height(Space.md))
                PrintResultBanner(
                    success = false,
                    message = "Chưa rõ kết quả in thử. Kiểm tra giấy đã ra chưa; nếu hết giấy hoặc kẹt giấy, nạp giấy rồi in thử lại. Ứng dụng không tự gửi lại.",
                )
            }
            testOutcome is PrintOutcome.Failed -> {
                Spacer(Modifier.height(Space.md))
                PrintResultBanner(success = false, message = testOutcome.message)
            }
        }

        Spacer(Modifier.height(Space.lg))
        PrimaryButton("Lưu cấu hình", { onSave(current()) }, Modifier.fillMaxWidth())
        if (onDelete != null) {
            Spacer(Modifier.height(Space.md))
            OutlinedButton(
                onClick = onDelete,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
            ) { Text("Xóa máy in này") }
        }
    }
}

/** Thông tin cửa hàng in trên phiếu/PDF. Chỉ chủ quầy sửa. */
@Composable
fun ShopProfileScreen(
    shop: Shop,
    role: Role,
    onSave: suspend (String, String?, String?) -> DomainResult<Unit>,
    onBack: () -> Unit,
) {
    var name by remember(shop.id) { mutableStateOf(shop.name) }
    var address by remember(shop.id) { mutableStateOf(shop.address ?: "") }
    var phone by remember(shop.id) { mutableStateOf(shop.phone ?: "") }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val readOnly = role == Role.STAFF

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Thông tin cửa hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Tên, địa chỉ và số điện thoại sẽ in ở đầu phiếu bán hàng và file PDF.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))
        OutlinedTextField(
            value = name, onValueChange = { name = it; saved = false },
            label = { Text("Tên cửa hàng") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, enabled = !readOnly,
        )
        Spacer(Modifier.height(Space.md))
        OutlinedTextField(
            value = address, onValueChange = { address = it; saved = false },
            label = { Text("Địa chỉ") }, modifier = Modifier.fillMaxWidth(),
            minLines = 2, maxLines = 3, enabled = !readOnly,
        )
        Spacer(Modifier.height(Space.md))
        OutlinedTextField(
            value = phone, onValueChange = { phone = it; saved = false },
            label = { Text("Số điện thoại") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, enabled = !readOnly,
            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                keyboardType = androidx.compose.ui.text.input.KeyboardType.Phone,
            ),
        )
        if (readOnly) {
            Spacer(Modifier.height(Space.md))
            Text(
                "Thông tin cửa hàng do chủ quầy quản lý và đồng bộ qua quầy chung. Nhân viên chỉ xem.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        error?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (saved) {
            Spacer(Modifier.height(Space.md))
            Text("Đã lưu thông tin cửa hàng.", color = LocalQthTokens.current.success, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(Space.xl))
        PrimaryButton(
            text = "Lưu thông tin cửa hàng",
            onClick = {
                scope.launch {
                    when (val result = onSave(name, address, phone)) {
                        is DomainResult.Ok -> { saved = true; error = null }
                        is DomainResult.Err -> error = result.error.messageVi
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !readOnly,
        )
        Spacer(Modifier.height(Space.md))
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Quay lại") }
    }
}

/** Danh sách chọn ngân hàng nhận VietQR: tìm theo tên/mã BIN, kèm mục ngân hàng khác. */
@Composable
private fun BankPickerDialog(
    selectedBin: String?,
    onSelectBank: (BankInfo) -> Unit,
    onSelectCustom: () -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) VietQRBanks.common
        else VietQRBanks.common.filter {
            it.shortName.lowercase().contains(q) || it.fullName.lowercase().contains(q) || it.bin.contains(q)
        }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Card(
            modifier = Modifier.fillMaxWidth().heightIn(max = 560.dp),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        ) {
            Column(Modifier.padding(Space.lg)) {
                Text("Chọn ngân hàng", style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(Space.md))
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Tìm ngân hàng") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                )
                Spacer(Modifier.height(Space.sm))
                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier.fillMaxWidth().heightIn(max = 320.dp),
                ) {
                    items(filtered.size) { index ->
                        val bank = filtered[index]
                        Row(
                            Modifier.fillMaxWidth()
                                .heightIn(min = 52.dp)
                                .clickable { onSelectBank(bank) }
                            .padding(horizontal = Space.md, vertical = Space.xs)
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                Text(bank.shortName, style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${bank.fullName} · BIN ${bank.bin}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                                if (bank.bin == selectedBin) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = "Đang chọn", tint = MaterialTheme.colorScheme.primary)
                            }
                            TextButton(onClick = { onSelectBank(bank) }) { Text("Chọn") }
                        }
                    }
                }
                Spacer(Modifier.height(Space.sm))
                OutlinedButton(onClick = onSelectCustom, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Ngân hàng khác (nhập mã BIN)")
                }
                Spacer(Modifier.height(Space.xs))
                Text(
                    "Mã BIN là mã 6 chữ số định danh ngân hàng trong hệ thống VietQR. Ngân hàng trong danh sách đã có sẵn mã BIN, bạn không cần nhập.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(Space.sm))
                TextButton(onClick = onDismiss, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Đóng") }
            }
        }
    }
}

/** Cấu hình tài khoản nhận VietQR offline. Chỉ chủ quầy sửa; nhân viên xem bản đồng bộ. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PaymentAccountScreen(
    shop: Shop,
    role: Role,
    initial: PaymentAccountConfig?,
    onSave: suspend (PaymentAccountConfig) -> DomainResult<Unit>,
    onDelete: suspend () -> DomainResult<Unit>,
    onBack: () -> Unit,
) {
    var selectedBin by remember(shop.id, initial?.bankBin) {
        mutableStateOf(initial?.bankBin?.takeIf { VietQRBanks.bank(it) != null } ?: VietQRBanks.common.first().bin)
    }
    var useCustomBank by remember(shop.id, initial?.bankBin) {
        mutableStateOf(initial != null && VietQRBanks.bank(initial.bankBin) == null)
    }
    var customBankName by remember(shop.id, initial?.bankName) {
        mutableStateOf(if (initial != null && VietQRBanks.bank(initial.bankBin) == null) initial.bankName else "")
    }
    var customBin by remember(shop.id, initial?.bankBin) {
        mutableStateOf(initial?.bankBin?.takeIf { VietQRBanks.bank(it) == null } ?: "")
    }
    var accountNumber by remember(shop.id, initial?.accountNumber) { mutableStateOf(initial?.accountNumber ?: "") }
    var accountName by remember(shop.id, initial?.accountName) { mutableStateOf(initial?.accountName ?: "") }
    var enabled by remember(shop.id, initial?.enabled) { mutableStateOf(initial?.enabled ?: true) }
    var showBankPicker by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saved by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val readOnly = role == Role.STAFF
    val effectiveBin = if (useCustomBank) customBin.trim() else selectedBin
    val effectiveBankName = if (useCustomBank) customBankName.trim() else (VietQRBanks.bank(selectedBin)?.name ?: "")

    val previewConfig = remember(shop.id, effectiveBin, effectiveBankName, accountNumber, accountName, enabled) {
        val config = PaymentAccountConfig(shop.id, effectiveBin, effectiveBankName, accountNumber, accountName, enabled).normalized
        if (config.validate() == null) config else null
    }

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Thanh toán VietQR", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "App tạo mã VietQR ngay trên máy, không cần Internet. Mỗi đơn có mã riêng gồm số tiền và mã đơn để đối soát với sao kê ngân hàng.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        OutlinedButton(
            onClick = { showBankPicker = true },
            modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
            enabled = !readOnly,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Ngân hàng", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    if (useCustomBank) customBankName.ifEmpty { "Ngân hàng khác (nhập mã BIN)" } else effectiveBankName,
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
                if (effectiveBin.isNotEmpty()) {
                    Text(
                        "Mã BIN $effectiveBin",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            Text("Đổi ngân hàng", style = MaterialTheme.typography.labelLarge)
        }
        if (useCustomBank) {
            Spacer(Modifier.height(Space.md))
            OutlinedTextField(
                value = customBankName, onValueChange = { customBankName = it; saved = false },
                label = { Text("Tên ngân hàng") }, modifier = Modifier.fillMaxWidth(),
                singleLine = true, enabled = !readOnly,
            )
            Spacer(Modifier.height(Space.md))
            OutlinedTextField(
                value = customBin, onValueChange = { customBin = it.filter { ch -> ch.isDigit() }.take(6); saved = false },
                label = { Text("Mã BIN (6 chữ số)") },
                modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !readOnly,
                keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                    keyboardType = androidx.compose.ui.text.input.KeyboardType.Number,
                ),
                supportingText = {
                    Text("Mã BIN là mã 6 chữ số định danh ngân hàng trong hệ thống VietQR/NAPAS, app dùng mã này để tạo QR đúng ngân hàng nhận. Chỉ nhập khi ngân hàng không có trong danh sách — tra mã BIN trên trang NAPAS hoặc hỏi ngân hàng.")
                },
            )
        }
        Spacer(Modifier.height(Space.md))
        OutlinedTextField(
            value = accountNumber, onValueChange = { accountNumber = it; saved = false },
            label = { Text("Số tài khoản") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, enabled = !readOnly,
        )
        Spacer(Modifier.height(Space.md))
        OutlinedTextField(
            value = accountName, onValueChange = { accountName = it; saved = false },
            label = { Text("Tên chủ tài khoản") }, modifier = Modifier.fillMaxWidth(),
            singleLine = true, enabled = !readOnly,
            supportingText = { Text("App tự chuyển thành chữ in hoa không dấu trong mã QR.") },
        )
        Spacer(Modifier.height(Space.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Bật thanh toán VietQR", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
            Switch(checked = enabled, onCheckedChange = { enabled = it; saved = false }, enabled = !readOnly)
        }

        if (previewConfig != null) {
            val payload = remember(previewConfig) { VietQR.staticPayload(previewConfig).getOrNull() }
            if (payload != null) {
                Spacer(Modifier.height(Space.lg))
                Text("Mã QR tĩnh xem trước", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(Space.sm))
                val qrBitmap = remember(payload) { com.quaytaphoa.app.platform.share.QrCode.bitmap(payload, 660) }
                androidx.compose.foundation.Image(
                    bitmap = qrBitmap.asImageBitmap(),
                    contentDescription = "Mã VietQR tĩnh xem trước",
                    modifier = Modifier.fillMaxWidth().aspectRatio(1f).padding(horizontal = Space.xxl),
                    contentScale = androidx.compose.ui.layout.ContentScale.Fit,
                )
                Text(
                    "Mã này chưa có số tiền/mã đơn. Khi thanh toán, app tạo mã động riêng cho từng đơn.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (readOnly) {
            Spacer(Modifier.height(Space.md))
            Text(
                "Tài khoản nhận tiền do chủ quầy cấu hình và đồng bộ qua quầy chung. Nhân viên chỉ xem, không sửa được.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        error?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
        }
        if (saved) {
            Spacer(Modifier.height(Space.md))
            Text("Đã lưu tài khoản VietQR.", color = LocalQthTokens.current.success, style = MaterialTheme.typography.bodyMedium)
        }
        Spacer(Modifier.height(Space.xl))
        PrimaryButton(
            text = "Lưu tài khoản VietQR",
            onClick = {
                scope.launch {
                    val config = PaymentAccountConfig(shop.id, effectiveBin, effectiveBankName, accountNumber, accountName, enabled)
                    when (val result = onSave(config)) {
                        is DomainResult.Ok -> { saved = true; error = null }
                        is DomainResult.Err -> error = result.error.messageVi
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !readOnly,
        )
        if (initial != null) {
            Spacer(Modifier.height(Space.md))
            OutlinedButton(
                onClick = {
                    scope.launch {
                        when (val result = onDelete()) {
                            is DomainResult.Ok -> { saved = true; error = null; accountNumber = ""; accountName = "" }
                            is DomainResult.Err -> error = result.error.messageVi
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                enabled = !readOnly,
            ) { Text("Xóa cấu hình VietQR") }
        }
        Spacer(Modifier.height(Space.md))
        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Quay lại") }
    }

    if (showBankPicker) {
        BankPickerDialog(
            selectedBin = if (useCustomBank) null else selectedBin,
            onSelectBank = { bank ->
                useCustomBank = false
                selectedBin = bank.bin
                saved = false
                showBankPicker = false
            },
            onSelectCustom = {
                useCustomBank = true
                saved = false
                showBankPicker = false
            },
            onDismiss = { showBankPicker = false },
        )
    }
}
