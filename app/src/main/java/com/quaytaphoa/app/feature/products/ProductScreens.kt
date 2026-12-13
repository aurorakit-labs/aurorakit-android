package com.quaytaphoa.app.feature.products

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Label
import androidx.compose.material.icons.filled.QrCodeScanner
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import com.quaytaphoa.app.designsystem.*
import com.quaytaphoa.app.domain.DomainResult
import com.quaytaphoa.app.domain.Money
import com.quaytaphoa.app.domain.Product
import com.quaytaphoa.app.platform.share.LabelRenderer
import com.quaytaphoa.app.platform.share.ShareHelper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Hình đại diện chữ cái đầu với màu theo tên, giúp danh sách đỡ đơn điệu và dễ quét mắt. */
@Composable
private fun ProductAvatar(name: String) {
    val palette = listOf(
        androidx.compose.ui.graphics.Color(0xFF075D56),
        androidx.compose.ui.graphics.Color(0xFF177245),
        androidx.compose.ui.graphics.Color(0xFF8A5A00),
        androidx.compose.ui.graphics.Color(0xFF21598C),
        androidx.compose.ui.graphics.Color(0xFF732E73),
        androidx.compose.ui.graphics.Color(0xFF993F33),
    )
    val color = palette[kotlin.math.abs(name.sumOf { it.code }) % palette.size]
    Box(
        modifier = Modifier.size(44.dp).background(color, androidx.compose.foundation.shape.RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = name.trim().firstOrNull()?.uppercase() ?: "?",
            style = MaterialTheme.typography.titleMedium,
            color = androidx.compose.ui.graphics.Color.White,
        )
    }
}

/** S05 — Danh mục sản phẩm. */
@Composable
fun ProductListScreen(
    products: List<Product>,
    onAdd: () -> Unit,
    onEdit: (Product) -> Unit,
    onLabels: () -> Unit,
    onSearch: (String) -> Unit,
    searchResults: List<Product>?,
    /** Quét mã từ màn Sản phẩm: chủ quầy quét vào kho (thêm/sửa), nhân viên quét để bán. */
    onScan: () -> Unit = {},
    scanContentDescription: String = "Quét mã vạch",
    /** Nhập sản phẩm theo lô bằng file mẫu CSV; null = ẩn nút (nhân viên). */
    onImport: (() -> Unit)? = null,
) {
    var query by remember { mutableStateOf("") }
    var showHidden by remember { mutableStateOf(false) }
    val visible = (searchResults ?: products).filter { showHidden || !it.isHidden }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(Space.lg)) {
            // Tiêu đề lớn kèm nút chức năng ngang hàng: Tem và Thêm nổi bật.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sản phẩm", style = MaterialTheme.typography.headlineLarge)
                    Text(
                        "${visible.size} sản phẩm",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                OutlinedButton(onClick = onScan, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.QrCodeScanner, contentDescription = scanContentDescription)
                }
                Spacer(Modifier.width(Space.sm))
                OutlinedButton(onClick = onLabels, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Label, contentDescription = null)
                    Spacer(Modifier.width(Space.xs))
                    Text("Tem")
                }
                Spacer(Modifier.width(Space.sm))
                Button(onClick = onAdd, modifier = Modifier.heightIn(min = 48.dp)) {
                    Icon(Icons.Filled.Add, contentDescription = null)
                    Spacer(Modifier.width(Space.xs))
                    Text("Thêm")
                }
            }
            Spacer(Modifier.height(Space.md))
            if (onImport != null) {
                OutlinedButton(onClick = onImport, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                    Text("Nhập sản phẩm theo lô (file mẫu CSV)")
                }
                Spacer(Modifier.height(Space.md))
            }
            OutlinedTextField(
                value = query,
                onValueChange = { query = it; onSearch(it) },
                placeholder = { Text("Tìm theo tên hoặc mã vạch") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = showHidden, onCheckedChange = { showHidden = it }, modifier = Modifier.size(48.dp))
                Text("Hiện sản phẩm đã ẩn", style = MaterialTheme.typography.bodyMedium)
            }
        }
        if (visible.isEmpty()) {
            // Chỉ một nút Thêm ở thanh tiêu đề; trạng thái trống không lặp lại nút.
            EmptyState(
                title = "Chưa có sản phẩm",
                message = "Bấm Thêm ở trên để tạo sản phẩm đầu tiên, hoặc quét mã vạch để thêm nhanh vào kho.",
            )
        } else {
            LazyColumn(
                contentPadding = PaddingValues(horizontal = Space.lg, vertical = Space.sm),
                verticalArrangement = Arrangement.spacedBy(Space.sm),
            ) {
                items(visible, key = { it.id }) { product ->
                    Card(
                        onClick = { onEdit(product) },
                        modifier = Modifier.fillMaxWidth(),
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    ) {
                        Row(
                            Modifier.padding(Space.lg).heightIn(min = 48.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ProductAvatar(product.name)
                            Spacer(Modifier.width(Space.md))
                            Column(Modifier.weight(1f)) {
                                Text(product.name, style = MaterialTheme.typography.titleMedium)
                                product.productDescription?.takeIf { it.isNotBlank() }?.let { description ->
                                    Text(
                                        description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        product.primaryBarcode?.let { "Mã: $it" } ?: "Chưa có mã vạch",
                                        style = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                                        ),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    if (product.isHidden) {
                                        Spacer(Modifier.width(Space.sm))
                                        StatusChip("Đã ẩn", MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                            }
                            MoneyText(product.priceVnd)
                        }
                    }
                }
            }
        }
    }
}

/** S06 — Thêm/sửa sản phẩm (Thông tin sản phẩm). */
@Composable
fun ProductEditScreen(
    existing: Product?,
    onSave: suspend (name: String, priceVnd: Long, barcode: String?, isHidden: Boolean, productDescription: String?) -> DomainResult<Product>,
    onSaved: () -> Unit,
    onScanBarcode: ((String) -> Unit) -> Unit,
    /** Mã vạch điền sẵn khi quét từ màn Sản phẩm để thêm sản phẩm mới vào kho. */
    initialBarcode: String = "",
) {
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var description by remember { mutableStateOf(existing?.productDescription ?: "") }
    var priceText by remember { mutableStateOf(existing?.priceVnd?.let { com.quaytaphoa.app.domain.Money.groupedInput(it.toString()) } ?: "") }
    val keyboardController = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    var barcode by remember(existing?.id, initialBarcode) { mutableStateOf(existing?.primaryBarcode ?: initialBarcode) }
    var isHidden by remember { mutableStateOf(existing?.isHidden ?: false) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var priceError by remember { mutableStateOf<String?>(null) }
    var barcodeError by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text(
            if (existing == null) "Thêm sản phẩm" else "Thông tin sản phẩm",
            style = MaterialTheme.typography.headlineMedium,
        )
        Spacer(Modifier.height(Space.xl))
        QthTextField("Tên sản phẩm", name, { name = it; nameError = null }, errorText = nameError)
        Spacer(Modifier.height(Space.lg))
        QthTextField("Mô tả (không bắt buộc)", description, { description = it })
        Spacer(Modifier.height(Space.lg))
        MoneyField("Giá bán", priceText, { priceText = it; priceError = null }, errorText = priceError)
        Spacer(Modifier.height(Space.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                QthTextField(
                    "Mã vạch (giữ số 0 đầu)",
                    barcode,
                    { barcode = it; barcodeError = null },
                    errorText = barcodeError,
                    placeholder = "Ví dụ: 000001",
                )
            }
            Spacer(Modifier.width(Space.sm))
            OutlinedButton(
                onClick = { onScanBarcode { scanned -> barcode = scanned } },
                modifier = Modifier.heightIn(min = 52.dp),
            ) { Text("Quét mã") }
        }
        if (existing != null) {
            Spacer(Modifier.height(Space.md))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(checked = isHidden, onCheckedChange = { isHidden = it }, modifier = Modifier.size(48.dp))
                Column {
                    Text("Ẩn sản phẩm", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Sản phẩm ẩn không hiện khi bán nhưng lịch sử đơn vẫn giữ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.xxl))
        PrimaryButton(
            text = if (saving) "Đang lưu…" else "Lưu sản phẩm",
            onClick = {
                var valid = true
                if (name.trim().isEmpty()) { nameError = "Tên sản phẩm không được để trống"; valid = false }
                val price = Money.parse(priceText)
                if (price == null || price < 0) { priceError = "Giá phải là số nguyên VND không âm"; valid = false }
                if (!valid || price == null) return@PrimaryButton
                saving = true
                scope.launch {
                    when (val result = onSave(name.trim(), price, barcode.trim().ifEmpty { null }, isHidden,
                        description.trim().ifEmpty { null })) {
                        is DomainResult.Ok -> {
                            keyboardController?.hide()
                            focusManager.clearFocus()
                            onSaved()
                        }
                        is DomainResult.Err -> {
                            saving = false
                            when (result.error) {
                                com.quaytaphoa.app.domain.DomainError.DUPLICATE_BARCODE ->
                                    barcodeError = "Mã vạch đã tồn tại trong cửa hàng"
                                com.quaytaphoa.app.domain.DomainError.INVALID_PRICE -> priceError = result.error.messageVi
                                else -> nameError = result.error.messageVi
                            }
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !saving,
        )
    }
}

/** S07 — Tạo/xem tem (Code128/QR, xuất PNG/PDF). */
@Composable
fun LabelScreen(products: List<Product>) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf<Product?>(products.firstOrNull()) }
    var kind by remember { mutableStateOf(LabelRenderer.Kind.CODE128) }
    var preview by remember { mutableStateOf<Bitmap?>(null) }
    var message by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(selected, kind) {
        val product = selected
        preview = if (product == null) null else withContext(Dispatchers.Default) {
            LabelRenderer.render(product, kind)
        }
    }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(Space.lg),
    ) {
        Text("Tem sản phẩm", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Tem gồm tên hàng, giá và mã vạch. Xuất PNG để in lẻ hoặc PDF để in nhiều tem.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Space.lg))

        if (products.isEmpty()) {
            EmptyState("Chưa có sản phẩm", "Thêm sản phẩm trước khi tạo tem.")
            return@Column
        }

        var expanded by remember { mutableStateOf(false) }
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(selected?.name ?: "Chọn sản phẩm")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                products.forEach { product ->
                    DropdownMenuItem(
                        text = { Text("${product.name} · ${Money.format(product.priceVnd)}") },
                        onClick = { selected = product; expanded = false },
                    )
                }
            }
        }
        Spacer(Modifier.height(Space.md))
        Row(horizontalArrangement = Arrangement.spacedBy(Space.sm)) {
            FilterChip(
                selected = kind == LabelRenderer.Kind.CODE128,
                onClick = { kind = LabelRenderer.Kind.CODE128 },
                label = { Text("Code 128") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            FilterChip(
                selected = kind == LabelRenderer.Kind.QR,
                onClick = { kind = LabelRenderer.Kind.QR },
                label = { Text("QR") },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
        Spacer(Modifier.height(Space.lg))
        preview?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = "Xem trước tem của ${selected?.name}",
                modifier = Modifier.fillMaxWidth().heightIn(min = 200.dp),
            )
        }
        message?.let {
            Spacer(Modifier.height(Space.md))
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary)
        }
        Spacer(Modifier.height(Space.lg))
        PrimaryButton(
            "Chia sẻ tem PNG",
            onClick = {
                val product = selected ?: return@PrimaryButton
                scope.launch {
                    val file = withContext(Dispatchers.IO) { LabelRenderer.exportPng(context, product, kind) }
                    ShareHelper.shareFile(context, file, "image/png", "Chia sẻ tem sản phẩm")
                }
            },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(Space.md))
        OutlinedButton(
            onClick = {
                scope.launch {
                    val file = withContext(Dispatchers.IO) { LabelRenderer.exportPdf(context, products, kind) }
                    ShareHelper.shareFile(context, file, "application/pdf", "Chia sẻ tem PDF")
                    message = "Đã tạo PDF tem cho ${products.size} sản phẩm"
                }
            },
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Xuất PDF tất cả tem") }
    }
}
