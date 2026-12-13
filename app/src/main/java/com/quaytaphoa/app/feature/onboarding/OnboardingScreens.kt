package com.quaytaphoa.app.feature.onboarding

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.font.FontWeight
import com.quaytaphoa.app.designsystem.dismissKeyboardOnTap
import com.quaytaphoa.app.designsystem.PrimaryButton
import com.quaytaphoa.app.designsystem.QthTextField
import com.quaytaphoa.app.designsystem.SectionCard
import com.quaytaphoa.app.designsystem.Space
import com.quaytaphoa.app.domain.DomainResult
import com.quaytaphoa.app.domain.Role
import kotlinx.coroutines.launch

/** S01 — Chào mừng. */
@Composable
fun WelcomeScreen(
    onCreateShop: () -> Unit,
    onJoinShop: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.xl),
        verticalArrangement = Arrangement.Center,
    ) {
        Text("Quầy Tạp Hóa", style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.height(Space.md))
        Text(
            "Tính tiền tại quầy, bán được cả khi mất Internet. Quét mã, lưu đơn và xem phiếu ngay trên điện thoại.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Spacer(Modifier.height(Space.xxl))
        PrimaryButton("Tạo cửa hàng của tôi", onCreateShop, Modifier.fillMaxWidth())
        Spacer(Modifier.height(Space.md))
        OutlinedButton(
            onClick = onJoinShop,
            modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
        ) { Text("Tham gia quầy của chủ cửa hàng") }
        Spacer(Modifier.height(Space.lg))
        Text(
            "Nhân viên tham gia quầy không cần mua Pro.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/** S02 — Tạo cửa hàng. */
@Composable
fun CreateShopScreen(
    onCreate: suspend (String, Boolean) -> DomainResult<*>,
    onCreated: () -> Unit,
    onBack: (() -> Unit)? = null,
    proLimitReached: Boolean = false,
    onOpenPro: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf("") }
    var useDemo by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showProLimitDialog by remember { mutableStateOf(proLimitReached) }
    var createErrorDialog by remember { mutableStateOf<String?>(null) }
    var createdShopName by remember { mutableStateOf<String?>(null) }
    var isCreating by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    Column(
        modifier = Modifier.fillMaxSize().dismissKeyboardOnTap().verticalScroll(rememberScrollState()).padding(Space.xl),
    ) {
        Text("Tạo cửa hàng", style = MaterialTheme.typography.headlineMedium)
        Spacer(Modifier.height(Space.sm))
        Text(
            "Tên cửa hàng sẽ hiện trên phiếu bán hàng. Bạn đổi được sau trong Cài đặt.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (proLimitReached) {
            Spacer(Modifier.height(Space.md))
            SectionCard(Modifier.fillMaxWidth()) {
                Text(
                    "Bạn đang dùng bản miễn phí với 1 cửa hàng. Thêm cửa hàng nữa cần gói Pro Lifetime.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                if (onOpenPro != null) {
                    Spacer(Modifier.height(Space.sm))
                    OutlinedButton(onClick = onOpenPro, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Xem gói Pro")
                    }
                }
                if (onBack != null) {
                    Spacer(Modifier.height(Space.sm))
                    OutlinedButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                        Text("Vào cửa hàng hiện tại")
                    }
                }
            }
        }
        Spacer(Modifier.height(Space.xl))
        QthTextField(
            label = "Tên cửa hàng",
            value = name,
            onValueChange = { name = it; error = null },
            errorText = error,
            placeholder = "Ví dụ: Tạp hóa Minh Anh",
        )
        Spacer(Modifier.height(Space.lg))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = useDemo, onCheckedChange = { useDemo = it }, modifier = Modifier.size(48.dp))
            Column {
                Text("Thêm dữ liệu mẫu để dùng thử", style = MaterialTheme.typography.bodyLarge)
                Text(
                    "Mì Hảo Hảo, Coca-Cola, Oreo — xóa hoặc sửa được sau.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(Space.xxl))
        PrimaryButton(
            text = if (saving) "Đang tạo…" else "Tạo cửa hàng",
            onClick = {
                if (name.trim().isEmpty()) {
                    error = "Hãy nhập tên cửa hàng"
                    return@PrimaryButton
                }
                if (proLimitReached) {
                    showProLimitDialog = true
                    return@PrimaryButton
                }
                saving = true
                scope.launch {
                    when (val result = onCreate(name.trim(), useDemo)) {
                        is DomainResult.Ok -> {
                            saving = false
                            // Xác nhận rõ ràng trước khi vào app, không chuyển màn im lặng.
                            createdShopName = name.trim()
                        }
                        is DomainResult.Err -> {
                            if (result.error == com.quaytaphoa.app.domain.DomainError.PRO_REQUIRED) {
                                showProLimitDialog = true
                            } else {
                                error = result.error.messageVi
                                createErrorDialog = result.error.messageVi
                            }
                            saving = false
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth(),
            enabled = !saving,
        )
        if (onBack != null) {
            Spacer(Modifier.height(Space.md))
            TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                Text("Quay lại")
            }
        }
    }

    createdShopName?.let { created ->
        AlertDialog(
            onDismissRequest = {
                createdShopName = null
                onCreated()
            },
            title = { Text("Đã tạo cửa hàng") },
            text = {
                Text("Cửa hàng “$created” đã sẵn sàng. Thêm sản phẩm ở tab Sản phẩm, hoặc bấm Quét mã bán hàng ở Trang chủ để bán ngay.")
            },
            confirmButton = {
                TextButton(onClick = {
                    createdShopName = null
                    onCreated()
                }) { Text("Bắt đầu bán hàng") }
            },
        )
    }

    createErrorDialog?.let { message ->
        AlertDialog(
            onDismissRequest = { createErrorDialog = null },
            title = { Text("Không tạo được cửa hàng") },
            text = { Text(message) },
            confirmButton = {
                TextButton(onClick = { createErrorDialog = null }) { Text("Đã hiểu") }
            },
        )
    }

    if (showProLimitDialog) {
        AlertDialog(
            onDismissRequest = { showProLimitDialog = false },
            title = { Text("Cần gói Pro để thêm cửa hàng") },
            text = {
                Text("Bản miễn phí dùng 1 cửa hàng và bạn đang có một cửa hàng. Nâng cấp Pro Lifetime để thêm cửa hàng, hoặc vào cửa hàng hiện tại để bán tiếp.")
            },
            confirmButton = {
                if (onOpenPro != null) {
                    TextButton(onClick = {
                        showProLimitDialog = false
                        onOpenPro()
                    }) { Text("Xem gói Pro") }
                }
            },
            dismissButton = {
                Row {
                    if (onBack != null) {
                        TextButton(onClick = {
                            showProLimitDialog = false
                            onBack()
                        }) { Text("Vào cửa hàng hiện tại") }
                    }
                    TextButton(onClick = { showProLimitDialog = false }) { Text("Đóng") }
                }
            },
        )
    }
}
