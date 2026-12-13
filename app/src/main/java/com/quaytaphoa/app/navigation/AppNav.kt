package com.quaytaphoa.app.navigation

import android.app.Activity
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.ReceiptLong
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.material3.windowsizeclass.ExperimentalMaterial3WindowSizeClassApi
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.material3.windowsizeclass.calculateWindowSizeClass
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.quaytaphoa.app.app.AppContainer
import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.feature.*
import com.quaytaphoa.app.feature.history.OrderDetailScreen
import com.quaytaphoa.app.feature.history.OrderExportScreen
import com.quaytaphoa.app.feature.history.OrderListScreen
import com.quaytaphoa.app.feature.history.RevenueScreen
import com.quaytaphoa.app.feature.home.OwnerHomeScreen
import com.quaytaphoa.app.feature.home.StaffHomeScreen
import com.quaytaphoa.app.feature.lan.FindShopScreen
import com.quaytaphoa.app.feature.lan.JoinShopScreen
import com.quaytaphoa.app.feature.lan.SharedCounterScreen
import com.quaytaphoa.app.feature.onboarding.CreateShopScreen
import com.quaytaphoa.app.feature.onboarding.WelcomeScreen
import com.quaytaphoa.app.feature.pos.BillScreen
import com.quaytaphoa.app.feature.pos.CartScreen
import com.quaytaphoa.app.feature.pos.CheckoutScreen
import com.quaytaphoa.app.feature.products.LabelScreen
import com.quaytaphoa.app.feature.products.ProductEditScreen
import com.quaytaphoa.app.feature.products.ProductImportScreen
import com.quaytaphoa.app.feature.products.ProductListScreen
import com.quaytaphoa.app.feature.scan.ScannerScreen
import com.quaytaphoa.app.feature.settings.*
import com.quaytaphoa.app.platform.lan.DiscoveredShop
import com.quaytaphoa.app.platform.lan.TlsHelper
import com.quaytaphoa.app.platform.print.PrintOutcome
import com.quaytaphoa.app.platform.print.PaperWidthInference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.UUID

object Routes {
    const val WELCOME = "s01_welcome"
    const val CREATE_SHOP = "s02_create_shop"
    const val HOME = "home" // S03 owner / S04 staff
    const val PRODUCTS = "s05_products"
    const val PRODUCTS_IMPORT = "s05_import"
    const val PRODUCT_EDIT = "s06_product_edit?productId={productId}&barcode={barcode}"
    const val LABELS = "s07_labels"
    const val SCAN = "s08_scan?capture={capture}"
    const val CART = "s09_cart"
    const val CHECKOUT = "s10_checkout"
    const val BILL = "s11_bill/{orderId}"
    const val ORDERS = "s12_orders"
    const val ORDERS_EXPORT = "s12_export"
    const val ORDER_DETAIL = "s13_order/{orderId}"
    const val REVENUE = "s14_revenue"
    const val FIND_SHOP = "s15_find_shop"
    const val JOIN_SHOP = "s16_join_shop"
    const val SHARED_COUNTER = "s17_shared_counter"
    const val SHOPS = "s18_shops"
    const val PRO = "s19_pro"
    const val SETTINGS = "s20_settings"
    const val PAYMENT = "s20_payment_vietqr"
    const val SHOP_PROFILE = "s20_shop_profile"
    const val PRINTERS = "s21_printers"
    const val PRINTER_SEARCH = "s22_printer_search"
    const val PRINTER_CONFIG = "s23_printer_config/{profileId}"

    fun productEdit(productId: String?, barcode: String = "") =
        "s06_product_edit?productId=${productId ?: ""}&barcode=${android.net.Uri.encode(barcode)}"
    fun scan(capture: Boolean = false) = "s08_scan?capture=$capture"
    fun bill(orderId: String) = "s11_bill/$orderId"
    fun orderDetail(orderId: String) = "s13_order/$orderId"
    fun printerConfig(profileId: String) = "s23_printer_config/$profileId"
}

private data class NavTab(val route: String, val label: String, val icon: androidx.compose.ui.graphics.vector.ImageVector)

private val TABS = listOf(
    NavTab(Routes.HOME, "Trang chủ", Icons.Filled.Home),
    NavTab(Routes.PRODUCTS, "Sản phẩm", Icons.Filled.Inventory2),
    NavTab(Routes.ORDERS, "Đơn hàng", Icons.Filled.ReceiptLong),
    NavTab(Routes.SETTINGS, "Cài đặt", Icons.Filled.Settings),
)

/**
 * Adaptive shell: compact = bottom navigation bar; expanded = navigation rail
 * with a two-column POS (catalog | cart) on the Home tab when width allows.
 * Four tabs: Trang chủ / Sản phẩm / Đơn hàng / Cài đặt (Figma).
 */
@OptIn(ExperimentalMaterial3WindowSizeClassApi::class)
@Composable
fun AppRoot(container: AppContainer, deepLinkShopId: String?) {
    val activity = LocalContext.current as Activity
    val windowSize = calculateWindowSizeClass(activity)
    val expanded = windowSize.widthSizeClass == WindowWidthSizeClass.Expanded

    val sessionVm: SessionViewModel = viewModel(factory = SessionViewModel.factory(container))
    val posVm: PosViewModel = viewModel(factory = PosViewModel.factory(container))
    val checkoutVm: CheckoutViewModel = viewModel(factory = CheckoutViewModel.factory(container))
    val productsVm: ProductsViewModel = viewModel(factory = ProductsViewModel.factory(container))
    val ordersVm: OrdersViewModel = viewModel(factory = OrdersViewModel.factory(container))
    val lanVm: LanViewModel = viewModel(factory = LanViewModel.factory(container))
    val settingsVm: SettingsViewModel = viewModel(factory = SettingsViewModel.factory(container))

    val session by sessionVm.state.collectAsStateWithLifecycle()
    val pos by posVm.state.collectAsStateWithLifecycle()
    val checkout by checkoutVm.state.collectAsStateWithLifecycle()
    val productList by productsVm.products.collectAsStateWithLifecycle()
    val orders by ordersVm.orders.collectAsStateWithLifecycle()
    val ordersLoading by ordersVm.loading.collectAsStateWithLifecycle()
    val revenue by ordersVm.revenue.collectAsStateWithLifecycle()
    val hostState by lanVm.hostState.collectAsStateWithLifecycle()
    val clientState by lanVm.clientState.collectAsStateWithLifecycle()
    val devices by lanVm.devices.collectAsStateWithLifecycle()
    val settingsMessage by settingsVm.message.collectAsStateWithLifecycle()
    val backupPreview by settingsVm.backupPreview.collectAsStateWithLifecycle()
    val priceText by settingsVm.priceText.collectAsStateWithLifecycle()

    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    var selectedDiscoveredShop by remember { mutableStateOf<DiscoveredShop?>(null) }
    var prefilledInviteCode by remember { mutableStateOf("") }
    var scanCaptureCallback by remember { mutableStateOf<((String) -> Unit)?>(null) }
    var printOutcome by remember { mutableStateOf<PrintOutcome?>(null) }
    var printing by remember { mutableStateOf(false) }
    var testOutcome by remember { mutableStateOf<PrintOutcome?>(null) }
    var testing by remember { mutableStateOf(false) }
    var bondedPrinters by remember { mutableStateOf(emptyList<com.quaytaphoa.app.platform.print.DiscoveredPrinter>()) }
    var debugProOverride by remember { mutableStateOf(false) }

    LaunchedEffect(session.currentShop?.id, session.deviceId) {
        posVm.bind(session.currentShop, session.deviceId)
        checkoutVm.bind(session.currentShop, session.deviceId, session.role == Role.STAFF)
        productsVm.bind(session.currentShop?.id)
        ordersVm.bind(session.currentShop, session.deviceId, session.role == Role.STAFF)
        lanVm.bindDevices(session.currentShop?.id)
        sessionVm.refreshToday()
        // Vào shop/mở app: quầy nhân viên tự gửi đơn còn chờ về quầy chủ.
        if (session.role == Role.STAFF) lanVm.scheduleAutoSync()
    }
    // App trở lại foreground: thử đồng bộ tiếp các đơn đang chờ.
    androidx.lifecycle.compose.LifecycleEventEffect(androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
        if (session.role == Role.STAFF) lanVm.scheduleAutoSync()
    }
    LaunchedEffect(deepLinkShopId) {
        if (!deepLinkShopId.isNullOrEmpty()) sessionVm.selectShop(deepLinkShopId)
    }
    LaunchedEffect(Unit) {
        debugProOverride = container.db.appStateDao().get("debug_pro_override") == "1"
    }

    val shop = session.currentShop
    val isStaff = session.role == Role.STAFF
    val printerProfiles by remember(shop?.id) {
        if (shop == null) kotlinx.coroutines.flow.flowOf(emptyList())
        else container.printService.observeProfiles(shop.id)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    // Kết quả in chỉ thuộc về đơn vừa in: mở đơn cũ từ lịch sử không hiện spinner/cảnh báo của lần in trước.
    var printOutcomeOrderId by remember { mutableStateOf<String?>(null) }
    var lastUsedPrinterId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(shop?.id, printerProfiles, printOutcome) {
        lastUsedPrinterId = shop?.let { container.printService.lastUsedProfileId(it.id) }
    }

    fun printOrder(orderId: String) {
        printOutcomeOrderId = orderId
        if (printerProfiles.isEmpty()) {
            printOutcome = PrintOutcome.Failed("NO_PRINTER", "Chưa thiết lập máy in")
            return
        }
        printing = true
        scope.launch {
            try {
                printOutcome = settingsVm.printOrder(orderId, printerProfiles)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                printOutcome = PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Lỗi in không xác định. Hãy thử in lại.")
            } finally {
                // Luôn tắt trạng thái đang in kể cả khi lỗi, tránh nút in quay mãi.
                printing = false
            }
        }
    }

    /** Quét mã ở màn Sản phẩm (chủ quầy): quét vào kho — đã có thì sửa, chưa có thì thêm mới điền sẵn mã. */
    fun scanToCatalog() {
        val currentShop = shop ?: return
        scanCaptureCallback = { code ->
            scope.launch {
                val found = container.products.findByBarcode(currentShop.id, code)
                if (found != null) {
                    navController.navigate(Routes.productEdit(found.id))
                } else {
                    navController.navigate(Routes.productEdit(null, code))
                }
            }
        }
        navController.navigate(Routes.scan(capture = true))
    }

    if (session.loading) {
        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center)) }
        return
    }

    val startDestination = if (shop == null) Routes.WELCOME else Routes.HOME
    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route
    val showTabs = shop != null && currentRoute in TABS.map { it.route } + listOf(Routes.CART, Routes.SCAN)

    fun navigateTab(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    val content: @Composable () -> Unit = {
        NavHost(navController = navController, startDestination = startDestination) {
            composable(Routes.WELCOME) {
                WelcomeScreen(
                    onCreateShop = { navController.navigate(Routes.CREATE_SHOP) },
                    onJoinShop = { navController.navigate(Routes.FIND_SHOP) },
                )
            }
            composable(Routes.CREATE_SHOP) {
                CreateShopScreen(
                    onCreate = { name, demo -> sessionVm.createShop(name, demo) },
                    onCreated = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.WELCOME) { inclusive = true }
                        }
                    },
                    onBack = { navController.popBackStack() },
                    proLimitReached = session.shops.isNotEmpty() && !session.isPro,
                    onOpenPro = { navController.navigate(Routes.PRO) },
                )
            }
            composable(Routes.HOME) {
                if (shop == null) {
                    LaunchedEffect(Unit) { navController.navigate(Routes.WELCOME) }
                } else if (expanded && !isStaff) {
                    // Expanded POS: catalog | cart side by side.
                    Row(Modifier.fillMaxSize()) {
                        Box(Modifier.weight(1.2f)) {
                            ProductListScreen(
                                products = productList,
                                onAdd = { navController.navigate(Routes.productEdit(null)) },
                                onEdit = { navController.navigate(Routes.productEdit(it.id)) },
                                onLabels = { navController.navigate(Routes.LABELS) },
                                onSearch = { posVm.search(it) },
                                searchResults = if (pos.searchQuery.isEmpty()) null else pos.searchResults,
                                onScan = { scanToCatalog() },
                                scanContentDescription = "Quét mã để thêm vào kho",
                                onImport = { navController.navigate(Routes.PRODUCTS_IMPORT) },
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            CartScreen(
                                lines = pos.cartLines,
                                subtotalVnd = pos.subtotalVnd,
                                onSetQuantity = { line, qty -> posVm.setQuantity(line, qty) },
                                onContinueScanning = { navController.navigate(Routes.scan()) },
                                onCheckout = { navController.navigate(Routes.CHECKOUT) },
                                onClearCart = { posVm.clearCart() },
                                pricePrompt = pos.pricePrompt,
                                onResolvePricePrompt = { posVm.resolvePricePrompt(it) },
                            )
                        }
                    }
                } else if (isStaff) {
                    StaffHomeScreen(
                        shop = shop,
                        pendingSendCount = session.pendingSendCount,
                        cartSubtotalVnd = pos.subtotalVnd,
                        cartItemCount = pos.cartLines.sumOf { it.quantity },
                        connected = clientState.connected,
                        onScan = { navController.navigate(Routes.scan()) },
                        onSearch = { navigateTab(Routes.PRODUCTS) },
                        onCart = { navController.navigate(Routes.CART) },
                        onMyOrders = { navigateTab(Routes.ORDERS) },
                        onSyncNow = { lanVm.scheduleAutoSync() },
                    )
                } else {
                    OwnerHomeScreen(
                        shop = shop,
                        revenueVnd = session.todayRevenueVnd,
                        orderCount = session.todayOrderCount,
                        pendingSendCount = session.pendingSendCount,
                        cartSubtotalVnd = pos.subtotalVnd,
                        cartItemCount = pos.cartLines.sumOf { it.quantity },
                        onScan = { navController.navigate(Routes.scan()) },
                        onSearch = { navigateTab(Routes.PRODUCTS) },
                        onCart = { navController.navigate(Routes.CART) },
                        onSharedCounter = { navController.navigate(Routes.SHARED_COUNTER) },
                        onPrinter = { navController.navigate(Routes.PRINTERS) },
                        onRevenue = { navController.navigate(Routes.REVENUE) },
                    )
                }
            }
            composable(Routes.PRODUCTS) {
                ProductListScreen(
                    products = productList,
                    onAdd = { navController.navigate(Routes.productEdit(null)) },
                    onEdit = { product ->
                        if (isStaff) {
                            posVm.addProduct(product)
                        } else {
                            navController.navigate(Routes.productEdit(product.id))
                        }
                    },
                    onLabels = { navController.navigate(Routes.LABELS) },
                    onSearch = { posVm.search(it) },
                    searchResults = if (pos.searchQuery.isEmpty()) null else pos.searchResults,
                    onScan = {
                        // Chủ quầy quét vào kho; nhân viên quét để bán.
                        if (isStaff) navController.navigate(Routes.scan()) else scanToCatalog()
                    },
                    scanContentDescription = if (isStaff) "Quét mã để bán hàng" else "Quét mã để thêm vào kho",
                    onImport = if (isStaff) null else ({ navController.navigate(Routes.PRODUCTS_IMPORT) }),
                )
            }
            composable(Routes.PRODUCTS_IMPORT) {
                if (shop != null && !isStaff) {
                    ProductImportScreen(
                        products = productList,
                        onImport = { rows, updateExisting -> productsVm.importProducts(shop.id, rows, updateExisting) },
                        onDone = { navController.popBackStack() },
                    )
                }
            }
            composable(
                Routes.PRODUCT_EDIT,
                arguments = listOf(
                    navArgument("productId") { type = NavType.StringType; defaultValue = "" },
                    navArgument("barcode") { type = NavType.StringType; defaultValue = "" },
                ),
            ) { entry ->
                val productId = entry.arguments?.getString("productId")?.ifEmpty { null }
                val initialBarcode = entry.arguments?.getString("barcode") ?: ""
                val existing = productList.firstOrNull { it.id == productId }
                ProductEditScreen(
                    existing = existing,
                    initialBarcode = initialBarcode,
                    onSave = { name, price, barcode, hidden, description ->
                        if (shop == null) DomainResult.Err(DomainError.SHOP_NOT_FOUND)
                        else productsVm.save(productId, shop.id, name, price, barcode, hidden, description)
                    },
                    onSaved = { navController.popBackStack() },
                    onScanBarcode = { callback ->
                        scanCaptureCallback = callback
                        navController.navigate(Routes.scan(capture = true))
                    },
                )
            }
            composable(Routes.LABELS) {
                LabelScreen(products = productList)
            }
            composable(
                Routes.SCAN,
                arguments = listOf(navArgument("capture") { type = NavType.BoolType; defaultValue = false }),
            ) { entry ->
                val capture = entry.arguments?.getBoolean("capture") ?: false
                ScannerScreen(
                    cartSubtotalVnd = pos.subtotalVnd,
                    cartItemCount = pos.cartLines.sumOf { it.quantity },
                    cartLines = pos.cartLines,
                    onSetQuantity = { line, qty -> posVm.setQuantity(line, qty) },
                    lastScannedName = pos.lastScannedName,
                    message = pos.message,
                    unknownCode = pos.unknownCode,
                    canQuickAdd = !isStaff,
                    onBarcode = { code ->
                        if (capture) {
                            scanCaptureCallback?.invoke(code)
                            scanCaptureCallback = null
                        } else {
                            posVm.onBarcodeScanned(code, session.role)
                        }
                    },
                    onManualCode = { code ->
                        if (capture) {
                            scanCaptureCallback?.invoke(code)
                            scanCaptureCallback = null
                            navController.popBackStack()
                        } else {
                            posVm.addByManualCode(code, session.role)
                        }
                    },
                    onQuickAdd = { code, name, price, description ->
                        scope.launch {
                            when (val result = posVm.quickAddUnknown(code, name, price, description)) {
                                is DomainResult.Ok -> Unit
                                is DomainResult.Err -> posVm.clearMessage()
                            }
                        }
                    },
                    onDismissUnknown = { posVm.dismissUnknownCode() },
                    onOpenCart = { navController.navigate(Routes.CART) },
                    onClose = { navController.popBackStack() },
                    captureOnce = capture,
                )
            }
            composable(Routes.CART) {
                CartScreen(
                    lines = pos.cartLines,
                    subtotalVnd = pos.subtotalVnd,
                    onSetQuantity = { line, qty -> posVm.setQuantity(line, qty) },
                    onContinueScanning = { navController.navigate(Routes.scan()) },
                    onCheckout = { navController.navigate(Routes.CHECKOUT) },
                    onClearCart = { posVm.clearCart() },
                    pricePrompt = pos.pricePrompt,
                    onResolvePricePrompt = { posVm.resolvePricePrompt(it) },
                )
            }
            composable(Routes.CHECKOUT) {
                if (shop != null) {
                    CheckoutScreen(
                        lines = pos.cartLines,
                        state = checkout,
                        totals = checkoutVm.totals(pos.cartLines),
                        vietQrPayload = checkoutVm.vietQrPayload(
                            (pos.subtotalVnd - (com.quaytaphoa.app.domain.Money.parse(checkout.discountText) ?: 0)).coerceAtLeast(0),
                        ),
                        onDiscountChange = { checkoutVm.setDiscount(it) },
                        onCashChange = { checkoutVm.setCash(it) },
                        onMethodChange = { checkoutVm.setMethod(it) },
                        onTransferConfirmedChange = { checkoutVm.setTransferConfirmed(it) },
                        onCustomerNameChange = { checkoutVm.setCustomerName(it) },
                        onCustomerPhoneChange = { checkoutVm.setCustomerPhone(it) },
                        onCustomerNoteChange = { checkoutVm.setCustomerNote(it) },
                        onPrintSlip = { checkoutVm.printPaymentSlip(shop, session.deviceId) },
                        onConfirm = {
                            checkoutVm.checkout(shop, session.deviceId, session.role, isStaff) { order ->
                                printOutcome = null
                                printOutcomeOrderId = order.id
                                // Tự động in (Pro) chỉ chạy ngay sau khi thanh toán trong luồng bán này;
                                // mở đơn cũ từ lịch sử không bao giờ tự in. Ưu tiên máy dùng gần nhất,
                                // máy lỗi trước khi gửi thì tự thử máy tiếp theo.
                                if (session.isPro && printerProfiles.any { it.autoPrint }) {
                                    scope.launch {
                                        printing = true
                                        try {
                                            printOutcome = settingsVm.printOrder(order.id, printerProfiles)
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            printOutcome = PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Lỗi in không xác định. Hãy thử in lại.")
                                        } finally {
                                            printing = false
                                        }
                                    }
                                }
                                sessionVm.refreshToday()
                                ordersVm.refresh()
                                // Bán xong: quầy nhân viên tự gửi đơn này về quầy chủ ngay khi có kết nối.
                                if (isStaff) lanVm.scheduleAutoSync()
                                navController.navigate(Routes.bill(order.id)) {
                                    popUpTo(Routes.HOME)
                                }
                            }
                        },
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(
                Routes.BILL,
                arguments = listOf(navArgument("orderId") { type = NavType.StringType }),
            ) { entry ->
                val orderId = entry.arguments?.getString("orderId") ?: ""
                var order by remember { mutableStateOf<Order?>(null) }
                LaunchedEffect(orderId) { order = ordersVm.loadOrder(orderId) }
                // Rời màn phiếu: xóa kết quả in của đơn này để mở lại đơn sau này
                // không hiện lại thông báo của lần in cũ.
                DisposableEffect(orderId) {
                    onDispose {
                        if (printOutcomeOrderId == orderId) {
                            printOutcome = null
                            printOutcomeOrderId = null
                        }
                    }
                }
                val currentOrder = order
                if (currentOrder != null && shop != null) {
                    BillScreen(
                        order = currentOrder,
                        shop = shop,
                        printOutcome = if (printOutcomeOrderId == currentOrder.id) printOutcome else null,
                        printing = printing && printOutcomeOrderId == currentOrder.id,
                        hasPrinter = printerProfiles.isNotEmpty(),
                        onPrint = { printOrder(currentOrder.id) },
                        onNewOrder = {
                            checkoutVm.reset()
                            printOutcome = null
                            printOutcomeOrderId = null
                            navController.navigate(Routes.scan()) {
                                popUpTo(Routes.HOME)
                            }
                        },
                        onGoHome = {
                            checkoutVm.reset()
                            printOutcome = null
                            printOutcomeOrderId = null
                            navigateTab(Routes.HOME)
                        },
                        onViewOrder = { navController.navigate(Routes.orderDetail(currentOrder.id)) },
                    )
                } else {
                    Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center)) }
                }
            }
            composable(Routes.ORDERS) {
                OrderListScreen(
                    orders = orders,
                    loading = ordersLoading,
                    isStaff = isStaff,
                    onLoadMore = { ordersVm.loadNextPage() },
                    onOpen = { navController.navigate(Routes.orderDetail(it.id)) },
                    onExport = { navController.navigate(Routes.ORDERS_EXPORT) },
                )
            }
            composable(Routes.ORDERS_EXPORT) {
                if (shop != null) {
                    OrderExportScreen(
                        shop = shop,
                        loadOrders = { from, to -> ordersVm.exportOrders(from, to) },
                    )
                }
            }
            composable(
                Routes.ORDER_DETAIL,
                arguments = listOf(navArgument("orderId") { type = NavType.StringType }),
            ) { entry ->
                val orderId = entry.arguments?.getString("orderId") ?: ""
                var order by remember { mutableStateOf<Order?>(null) }
                var reload by remember { mutableStateOf(0) }
                LaunchedEffect(orderId, reload) { order = ordersVm.loadOrder(orderId) }
                // Rời màn chi tiết đơn: xóa kết quả in của đơn này để mở lại đơn
                // sau này không hiện lại thông báo của lần in cũ.
                DisposableEffect(orderId) {
                    onDispose {
                        if (printOutcomeOrderId == orderId) {
                            printOutcome = null
                            printOutcomeOrderId = null
                        }
                    }
                }
                val currentOrder = order
                if (currentOrder != null && shop != null) {
                    OrderDetailScreen(
                        order = currentOrder,
                        shop = shop,
                        isOwner = !isStaff,
                        printOutcome = if (printOutcomeOrderId == currentOrder.id) printOutcome else null,
                        printing = printing && printOutcomeOrderId == currentOrder.id,
                        onPrint = { printOrder(currentOrder.id) },
                        onCancel = { reason -> ordersVm.cancel(currentOrder.id, reason, session.deviceId, session.role) },
                        onCancelled = {
                            reload++
                            sessionVm.refreshToday()
                        },
                    )
                } else {
                    Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center)) }
                }
            }
            composable(Routes.REVENUE) {
                if (shop != null) {
                    LaunchedEffect(Unit) { ordersVm.refreshRevenue() }
                    RevenueScreen(
                        shop = shop,
                        revenueVnd = revenue?.revenueVnd ?: session.todayRevenueVnd,
                        orderCount = revenue?.orderCount ?: session.todayOrderCount,
                        byDevice = revenue?.byDevice ?: emptyList(),
                        deviceNames = devices.associate { it.id to "Quầy ${it.counterCode} — ${it.displayName}" } +
                            (session.deviceId to "Quầy ${checkout.counterCode} (máy này)"),
                        isPro = session.isPro,
                        onUpgradePro = { navController.navigate(Routes.PRO) },
                    )
                }
            }
            composable(Routes.FIND_SHOP) {
                FindShopScreen(
                    clientState = clientState,
                    onStartDiscovery = { lanVm.startDiscovery() },
                    onStopDiscovery = { lanVm.stopDiscovery() },
                    onSelect = { discovered ->
                        selectedDiscoveredShop = discovered
                        prefilledInviteCode = ""
                        navController.navigate(Routes.JOIN_SHOP)
                    },
                    onManualJoin = {
                        prefilledInviteCode = ""
                        navController.navigate(Routes.JOIN_SHOP)
                    },
                    onScanQr = { callback ->
                        scanCaptureCallback = callback
                        navController.navigate(Routes.scan(capture = true))
                    },
                    onJoinWithCode = { discovered, code ->
                        selectedDiscoveredShop = discovered
                        prefilledInviteCode = code
                        navController.navigate(Routes.JOIN_SHOP)
                    },
                )
            }
            composable(Routes.JOIN_SHOP) {
                JoinShopScreen(
                    shop = selectedDiscoveredShop,
                    clientState = clientState,
                    prefilledCode = prefilledInviteCode,
                    onPair = { code ->
                        val target = selectedDiscoveredShop
                            ?: return@JoinShopScreen Result.failure(IllegalStateException("Chưa chọn cửa hàng trên mạng"))
                        lanVm.pair(target, code)
                    },
                    onJoined = {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.WELCOME) { inclusive = true }
                        }
                    },
                    onScanQr = { callback ->
                        scanCaptureCallback = callback
                        navController.navigate(Routes.scan(capture = true))
                    },
                )
            }
            composable(Routes.SHARED_COUNTER) {
                SharedCounterScreen(
                    hostState = hostState,
                    devices = devices,
                    isPro = session.isPro,
                    hostFingerprintShort = remember { runCatching { TlsHelper.shortFingerprint(TlsHelper.hostFingerprint()) }.getOrDefault("—") },
                    onStartHost = { shop?.let { lanVm.startHost(it.id) } },
                    onStopHost = { lanVm.stopHost() },
                    onGenerateInvite = { lanVm.generateInvite() },
                    onConfirmPairing = { lanVm.confirmPairing(it) },
                    onRevoke = { lanVm.revokeDevice(it.id) },
                    onUpgradePro = { navController.navigate(Routes.PRO) },
                )
            }
            composable(Routes.SHOPS) {
                ShopListScreen(
                    shops = session.shops,
                    currentShopId = shop?.id,
                    isPro = session.isPro,
                    onSelect = { selected ->
                        sessionVm.selectShop(selected.id)
                        navController.popBackStack()
                    },
                    onCreate = { navController.navigate(Routes.CREATE_SHOP) },
                    onUpgradePro = { navController.navigate(Routes.PRO) },
                )
            }
            composable(Routes.PRO) {
                LaunchedEffect(Unit) { settingsVm.refreshBilling() }
                ProScreen(
                    isPro = session.isPro,
                    priceText = priceText,
                    onPurchase = { settingsVm.purchase(activity) },
                    onRestore = { settingsVm.restorePurchase() },
                    message = settingsMessage,
                    debugOverrideEnabled = debugProOverride,
                    onDebugOverrideChange = { enabled ->
                        debugProOverride = enabled
                        settingsVm.setDebugProOverride(enabled)
                    },
                )
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    shop = shop,
                    role = session.role,
                    isPro = session.isPro,
                    themeMode = session.themeMode,
                    onThemeChange = { sessionVm.setThemeMode(it) },
                    onOpenShops = { navController.navigate(Routes.SHOPS) },
                    onOpenPro = { navController.navigate(Routes.PRO) },
                    onOpenPrinters = { navController.navigate(Routes.PRINTERS) },
                    onOpenSharedCounter = { navController.navigate(Routes.SHARED_COUNTER) },
                    onOpenPayment = { navController.navigate(Routes.PAYMENT) },
                    onOpenShopProfile = { navController.navigate(Routes.SHOP_PROFILE) },
                    onExportBackup = { settingsVm.exportBackup() },
                    onPrepareRestore = { json ->
                        val result = settingsVm.prepareRestore(json)
                        if (result is DomainResult.Err) {
                            settingsVm.setMessage(result.error.messageVi)
                        }
                        result
                    },
                    backupPreviewText = backupPreview?.let {
                        "File chứa ${it.shopCount} cửa hàng, ${it.productCount} sản phẩm, ${it.orderCount} đơn hàng."
                    },
                    onConfirmRestore = {
                        val result = settingsVm.confirmRestore()
                        if (result is DomainResult.Ok) {
                            ordersVm.refresh()
                            sessionVm.refreshToday()
                        }
                        result
                    },
                    onCancelRestore = { settingsVm.cancelRestore() },
                    message = settingsMessage,
                    onClearMessage = { settingsVm.clearMessage() },
                )
            }
            composable(Routes.PAYMENT) {
                if (shop != null) {
                    var account by remember { mutableStateOf<com.quaytaphoa.app.domain.PaymentAccountConfig?>(null) }
                    var loaded by remember { mutableStateOf(false) }
                    LaunchedEffect(shop.id) {
                        account = settingsVm.paymentAccount(shop.id)
                        loaded = true
                    }
                    if (loaded) {
                        com.quaytaphoa.app.feature.settings.PaymentAccountScreen(
                            shop = shop,
                            role = session.role,
                            initial = account,
                            onSave = { config ->
                                val result = settingsVm.savePaymentAccount(config, session.role)
                                if (result is DomainResult.Ok) {
                                    account = settingsVm.paymentAccount(shop.id)
                                    checkoutVm.bind(shop, session.deviceId, isStaff)
                                }
                                result
                            },
                            onDelete = {
                                val result = settingsVm.deletePaymentAccount(shop.id, session.role)
                                if (result is DomainResult.Ok) {
                                    account = null
                                    checkoutVm.bind(shop, session.deviceId, isStaff)
                                }
                                result
                            },
                            onBack = { navController.popBackStack() },
                        )
                    } else {
                        Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center)) }
                    }
                }
            }
            composable(Routes.SHOP_PROFILE) {
                if (shop != null) {
                    com.quaytaphoa.app.feature.settings.ShopProfileScreen(
                        shop = shop,
                        role = session.role,
                        onSave = { name, address, phone ->
                            val result = settingsVm.saveShopProfile(shop.id, name, address, phone, session.role)
                            if (result is DomainResult.Ok) sessionVm.refreshToday()
                            result
                        },
                        onBack = { navController.popBackStack() },
                    )
                }
            }
            composable(Routes.PRINTERS) {
                PrinterListScreen(
                    profiles = printerProfiles,
                    onAdd = {
                        bondedPrinters = container.printService.bondedPrinters()
                        navController.navigate(Routes.PRINTER_SEARCH)
                    },
                    onOpen = { navController.navigate(Routes.printerConfig(it.id)) },
                    lastUsedProfileId = lastUsedPrinterId,
                )
            }
            composable(Routes.PRINTER_SEARCH) {
                PrinterSearchScreen(
                    bonded = bondedPrinters,
                    bluetoothEnabled = container.printService.bluetoothEnabled(),
                    onSelect = { discovered ->
                        val currentShop = shop ?: return@PrinterSearchScreen
                        val profile = PrinterProfile(
                            id = UUID.randomUUID().toString(),
                            shopId = currentShop.id,
                            displayName = discovered.name,
                            // Tự suy khổ giấy theo tên máy (XP-Q200→58mm, XP-80C→80mm…);
                            // người dùng đổi lại được ở màn cấu hình.
                            paperWidthMm = PaperWidthInference.infer(discovered.name, discovered.transport),
                            transport = discovered.transport,
                            address = discovered.address,
                            modelName = discovered.name,
                            useBitmapFallback = true,
                            autoPrint = false,
                            isEmulator = discovered.isEmulator,
                        )
                        scope.launch {
                            container.printService.saveProfile(profile)
                            navController.navigate(Routes.printerConfig(profile.id))
                        }
                    },
                    onRefresh = { bondedPrinters = container.printService.bondedPrinters() },
                )
            }
            composable(
                Routes.PRINTER_CONFIG,
                arguments = listOf(navArgument("profileId") { type = NavType.StringType }),
            ) { entry ->
                val profileId = entry.arguments?.getString("profileId") ?: ""
                val profile = printerProfiles.firstOrNull { it.id == profileId }
                if (profile != null) {
                    PrinterConfigScreen(
                        initial = profile,
                        isPro = session.isPro,
                        testOutcome = testOutcome,
                        testing = testing,
                        onSave = { updated ->
                            scope.launch {
                                container.printService.saveProfile(updated)
                                navController.popBackStack()
                            }
                        },
                        onTest = { candidate ->
                            testing = true
                            scope.launch {
                                try {
                                    testOutcome = settingsVm.printTest(candidate, shop?.name ?: "Quầy Tạp Hóa")
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    testOutcome = PrintOutcome.Failed("PRINT_FAILED", e.message ?: "Lỗi in thử không xác định. Hãy thử lại.")
                                } finally {
                                    testing = false
                                }
                            }
                        },
                        onDelete = {
                            scope.launch {
                                container.printService.deleteProfile(profile.id)
                                navController.popBackStack()
                            }
                        },
                        onUpgradePro = { navController.navigate(Routes.PRO) },
                    )
                } else {
                    Box(Modifier.fillMaxSize()) { CircularProgressIndicator(Modifier.align(androidx.compose.ui.Alignment.Center)) }
                }
            }
        }
    }

    Scaffold(
        bottomBar = {
            if (showTabs && !expanded) {
                NavigationBar {
                    TABS.forEach { tab ->
                        NavigationBarItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        Row(Modifier.fillMaxSize().padding(padding)) {
            if (showTabs && expanded) {
                NavigationRail {
                    TABS.forEach { tab ->
                        NavigationRailItem(
                            selected = currentRoute == tab.route,
                            onClick = { navigateTab(tab.route) },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) },
                        )
                    }
                }
            }
            Box(Modifier.weight(1f)) { content() }
        }
    }
}
