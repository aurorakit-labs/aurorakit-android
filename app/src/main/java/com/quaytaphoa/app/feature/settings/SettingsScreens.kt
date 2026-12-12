package com.quaytaphoa.app.feature.settings

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Print
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
) {
    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Máy in của tôi", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
            IconButton(onClick = onAdd, modifier = Modifier.size(48.dp)) {
                Icon(Icons.Filled.Add, contentDescription = "Thêm máy in")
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
                                    if (profile.autoPrint) " · Tự động in" else "",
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
        if (bonded.isEmpty()) {
            EmptyState(
                title = "Chưa thấy máy in đã ghép",
                message = "Mở Cài đặt Bluetooth của điện thoại, ghép máy in, rồi quay lại bấm Làm mới.",
                actionText = "Làm mới",
                onAction = onRefresh,
            )
        } else {
            bonded.forEach { printer ->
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
            Spacer(Modifier.height(Space.md))
            OutlinedButton(onClick = onRefresh, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text("Làm mới danh sách")
            }
        }

        Spacer(Modifier.height(Space.xl))
        Text("Máy in mạng LAN", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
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
    var useBitmap by remember { mutableStateOf(initial.useBitmapFallback) }
    var autoPrint by remember { mutableStateOf(initial.autoPrint) }

    fun current() = initial.copy(
        displayName = name.ifBlank { initial.displayName },
        paperWidthMm = paper,
        transport = transport,
        useBitmapFallback = useBitmap,
        autoPrint = autoPrint && isPro,
    )

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Cấu hình máy in", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.lg))
        QthTextField("Tên máy in", name, { name = it })
        Spacer(Modifier.height(Space.md))
        Text("Địa chỉ: ${initial.address}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

        Spacer(Modifier.height(Space.lg))
        Text("Khổ giấy", style = MaterialTheme.typography.titleMedium)
        Spacer(Modifier.height(Space.sm))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(selected = paper == 58, onClick = { paper = 58 }, label = { Text("58mm") }, modifier = Modifier.heightIn(min = 48.dp))
            FilterChip(selected = paper == 80, onClick = { paper = 80 }, label = { Text("80mm") }, modifier = Modifier.heightIn(min = 48.dp))
        }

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
                Text("Đã gửi bản in thử. Kiểm tra giấy: chữ tiếng Việt có dấu phải rõ, không vỡ.", color = LocalQthTokens.current.success)
            }
            testOutcome is PrintOutcome.Unknown -> {
                Spacer(Modifier.height(Space.md))
                SectionCard(Modifier.fillMaxWidth()) {
                    Text("Chưa rõ kết quả in thử", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.error)
                    Text(
                        "Kiểm tra giấy đã ra chưa. Nếu máy hết giấy hoặc kẹt giấy, nạp giấy rồi in thử lại. Ứng dụng không tự gửi lại.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
            testOutcome is PrintOutcome.Failed -> {
                Spacer(Modifier.height(Space.md))
                Text("In thử thất bại: ${testOutcome.message}", color = MaterialTheme.colorScheme.error)
                Text(
                    "Kiểm tra máy in đã bật, còn giấy, và ở gần điện thoại.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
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
