package com.quaytaphoa.app.feature.scan

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.quaytaphoa.app.designsystem.LocalQthTokens
import com.quaytaphoa.app.domain.Money
import androidx.compose.foundation.lazy.items
import com.quaytaphoa.app.designsystem.MoneyText
import com.quaytaphoa.app.designsystem.PrimaryButton
import com.quaytaphoa.app.designsystem.QthTextField
import com.quaytaphoa.app.designsystem.dismissKeyboardOnTap
import com.quaytaphoa.app.designsystem.Space
import com.quaytaphoa.app.platform.camera.BarcodeAnalyzer
import com.quaytaphoa.app.platform.camera.ScanGate
import java.util.concurrent.Executors

/**
 * S08 — Quét mã: camera (CameraX + ML Kit bundled), manual code entry fallback,
 * and a cart subtotal bar. Permission is requested only when this screen opens.
 */
@Composable
fun ScannerScreen(
    cartSubtotalVnd: Long,
    cartItemCount: Int,
    cartLines: List<com.quaytaphoa.app.domain.CartLine> = emptyList(),
    onSetQuantity: (com.quaytaphoa.app.domain.CartLine, Int) -> Unit = { _, _ -> },
    lastScannedName: String?,
    message: String?,
    unknownCode: String?,
    canQuickAdd: Boolean,
    onBarcode: (String) -> Unit,
    onManualCode: (String) -> Unit,
    onQuickAdd: (code: String, name: String, priceVnd: Long, productDescription: String?) -> Unit,
    onDismissUnknown: () -> Unit,
    onOpenCart: () -> Unit,
    onClose: () -> Unit,
    captureOnce: Boolean = false,
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        permissionDenied = !granted
    }
    LaunchedEffect(Unit) {
        if (!hasPermission) launcher.launch(Manifest.permission.CAMERA)
    }

    val tokens = LocalQthTokens.current
    Column(Modifier.fillMaxSize().dismissKeyboardOnTap().background(tokens.scanZone)) {
        Row(
            Modifier.fillMaxWidth().padding(Space.lg),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Quét mã vạch", style = MaterialTheme.typography.titleLarge, color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Đóng", color = Color.White) }
        }

        Box(
            Modifier.fillMaxWidth().weight(1f).padding(horizontal = Space.lg),
            contentAlignment = Alignment.Center,
        ) {
            if (hasPermission) {
                CameraPreview(onBarcode = { code ->
                    onBarcode(code)
                    if (captureOnce) onClose()
                })
                Box(
                    Modifier.fillMaxWidth(0.85f).height(180.dp)
                        .border(3.dp, tokens.accentWarm, RoundedCornerShape(16.dp)),
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        if (permissionDenied) "Camera chưa được cấp quyền. Bạn vẫn nhập mã bằng tay ở dưới."
                        else "Đang xin quyền camera…",
                        color = Color.White,
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    if (permissionDenied) {
                        Spacer(Modifier.height(Space.md))
                        OutlinedButton(onClick = { launcher.launch(Manifest.permission.CAMERA) }) {
                            Text("Cấp quyền camera", color = Color.White)
                        }
                    }
                }
            }
        }

        message?.let {
            Text(
                it,
                color = Color.White,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm),
            )
        }

        // Manual entry fallback (always available, including when camera is denied).
        var manualCode by remember { mutableStateOf("") }
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp),
        ) {
            Column(Modifier.padding(Space.lg)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) {
                        QthTextField("Nhập mã bằng tay", manualCode, { manualCode = it }, placeholder = "Ví dụ: 000001")
                    }
                    Spacer(Modifier.width(Space.sm))
                    PrimaryButton(
                        "Thêm",
                        onClick = {
                            if (manualCode.isNotBlank()) {
                                onManualCode(manualCode.trim())
                                manualCode = ""
                            }
                        },
                    )
                }
                if (!captureOnce) {
                    Spacer(Modifier.height(Space.md))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (cartItemCount > 0) "Giỏ có $cartItemCount món" else "Giỏ đang trống",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            MoneyText(cartSubtotalVnd, style = MaterialTheme.typography.headlineMedium)
                        }
                        PrimaryButton("Xem giỏ", onOpenCart)
                    }
                    lastScannedName?.let {
                        Spacer(Modifier.height(Space.sm))
                        Text("Vừa thêm: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                    }
                    // Chỉ hiện hàng đã quét vào giỏ, không đổ toàn bộ danh mục ra màn quét.
                    Spacer(Modifier.height(Space.md))
                    Text("Đã quét vào giỏ", style = MaterialTheme.typography.titleMedium)
                    if (cartLines.isEmpty()) {
                        Text(
                            "Chưa quét sản phẩm nào. Quét mã để thêm hàng vào giỏ.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 220.dp)) {
                            items(cartLines, key = { it.id }) { line ->
                                Row(
                                    Modifier.fillMaxWidth().padding(vertical = Space.xs),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(Modifier.weight(1f)) {
                                        Text(line.productNameSnapshot, style = MaterialTheme.typography.bodyLarge)
                                        Text(
                                            "${Money.format(line.unitPriceVndSnapshot)} × ${line.quantity}",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    com.quaytaphoa.app.designsystem.QtyStepper(
                                        quantity = line.quantity,
                                        onMinus = { onSetQuantity(line, line.quantity - 1) },
                                        onPlus = { onSetQuantity(line, line.quantity + 1) },
                                        productName = line.productNameSnapshot,
                                    )
                                    Box(Modifier.width(104.dp), contentAlignment = Alignment.CenterEnd) {
                                        MoneyText(line.lineTotalVnd, style = MaterialTheme.typography.titleMedium)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (unknownCode != null) {
        UnknownCodeDialog(
            code = unknownCode,
            canQuickAdd = canQuickAdd,
            onDismiss = onDismissUnknown,
            onQuickAdd = { name, price, description -> onQuickAdd(unknownCode, name, price, description) },
        )
    }
}

@Composable
private fun UnknownCodeDialog(
    code: String,
    canQuickAdd: Boolean,
    onDismiss: () -> Unit,
    onQuickAdd: (String, Long, String?) -> Unit,
) {
    var name by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Mã lạ: $code") },
        text = {
            if (canQuickAdd) {
                Column {
                    Text("Thêm sản phẩm mới với mã này?", style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(Space.md))
                    QthTextField("Tên sản phẩm", name, { name = it; error = null })
                    Spacer(Modifier.height(Space.md))
                    QthTextField("Mô tả (không bắt buộc)", description, { description = it })
                    Spacer(Modifier.height(Space.md))
                    com.quaytaphoa.app.designsystem.MoneyField("Giá bán", priceText, { priceText = it; error = null }, errorText = error)
                }
            } else {
                Text("Mã này chưa có trong danh mục. Hãy nhờ chủ cửa hàng thêm hàng, hoặc nhập mã khác.")
            }
        },
        confirmButton = {
            if (canQuickAdd) {
                TextButton(onClick = {
                    val price = com.quaytaphoa.app.domain.Money.parse(priceText)
                    if (name.trim().isEmpty()) error = "Hãy nhập tên sản phẩm"
                    else if (price == null || price < 0) error = "Giá không hợp lệ"
                    else {
                        keyboardController?.hide()
                        focusManager.clearFocus()
                        onQuickAdd(name.trim(), price, description.trim().ifEmpty { null })
                    }
                }) { Text("Thêm vào giỏ") }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Bỏ qua") }
        },
    )
}

@Composable
private fun CameraPreview(onBarcode: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val gate = remember { ScanGate() }
    val analyzer = remember { BarcodeAnalyzer(gate, onBarcode) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    DisposableEffect(Unit) {
        onDispose {
            analyzer.close()
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { ctx ->
            val previewView = PreviewView(ctx)
            val providerFuture = ProcessCameraProvider.getInstance(ctx)
            providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { it.setAnalyzer(executor, analyzer) }
                runCatching {
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
            }, ContextCompat.getMainExecutor(ctx))
            previewView
        },
        modifier = Modifier.fillMaxSize(),
    )
}
