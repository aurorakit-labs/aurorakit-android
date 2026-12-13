package com.quaytaphoa.app.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quaytaphoa.app.app.AppContainer
import com.quaytaphoa.app.data.BackupCodec
import com.quaytaphoa.app.data.RevenueRepository
import com.quaytaphoa.app.data.toDomain
import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.platform.lan.ClientState
import com.quaytaphoa.app.platform.lan.DiscoveredShop
import com.quaytaphoa.app.platform.lan.HostState
import com.quaytaphoa.app.platform.print.PrintOutcome
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

class ProductsViewModel(private val container: AppContainer) : ViewModel() {
    private val _products = MutableStateFlow<List<Product>>(emptyList())
    val products: StateFlow<List<Product>> = _products
    private var shopId: String? = null
    private var job: kotlinx.coroutines.Job? = null

    fun bind(shopId: String?) {
        if (this.shopId == shopId) return
        this.shopId = shopId
        job?.cancel()
        if (shopId == null) {
            _products.value = emptyList()
            return
        }
        job = viewModelScope.launch {
            container.products.observeProducts(shopId).collect { _products.value = it }
        }
    }

    suspend fun save(productId: String?, shopId: String, name: String, priceVnd: Long, barcode: String?, isHidden: Boolean,
                     productDescription: String? = null): DomainResult<Product> {
        return if (productId == null) {
            container.products.createProduct(shopId, name, priceVnd, barcode, Role.OWNER, productDescription)
        } else {
            container.products.updateProduct(productId, name, priceVnd, barcode, isHidden, productDescription)
        }
    }

    /** Nhập sản phẩm theo lô từ file CSV mẫu; danh sách tự cập nhật qua Flow sau khi nhập. */
    suspend fun importProducts(shopId: String, rows: List<com.quaytaphoa.app.domain.ImportRow>, updateExisting: Boolean): com.quaytaphoa.app.domain.ImportReport =
        container.products.importProducts(shopId, rows, updateExisting)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = ProductsViewModel(container) as T
        }
    }
}

class OrdersViewModel(private val container: AppContainer) : ViewModel() {
    private val _orders = MutableStateFlow<List<Order>>(emptyList())
    val orders: StateFlow<List<Order>> = _orders
    private val _loading = MutableStateFlow(false)
    val loading: StateFlow<Boolean> = _loading
    private val _revenue = MutableStateFlow<RevenueRepository.DayRevenue?>(null)
    val revenue: StateFlow<RevenueRepository.DayRevenue?> = _revenue

    private var shop: Shop? = null
    private var exportDeviceId: String? = null
    private var offset = 0
    private val pageSize = 30
    var endReached: Boolean = false
        private set

    fun bind(shop: Shop?, deviceId: String? = null, isStaff: Boolean = false) {
        // Nhân viên chỉ xuất đơn của thiết bị mình, như phạm vi lịch sử của máy nhân viên.
        exportDeviceId = if (isStaff) deviceId else null
        if (this.shop?.id == shop?.id) return
        this.shop = shop
        offset = 0
        endReached = false
        _orders.value = emptyList()
        if (shop != null) {
            loadNextPage()
            refreshRevenue()
        }
    }

    /** Đơn trong khoảng ngày kinh doanh (yyyy-MM-dd) để xuất báo cáo. */
    suspend fun exportOrders(fromDate: String, toDate: String): List<Order> {
        val currentShop = shop ?: return emptyList()
        return container.orders.ordersInRange(currentShop.id, fromDate, toDate, exportDeviceId)
    }

    fun loadNextPage() {
        val currentShop = shop ?: return
        if (_loading.value || endReached) return
        _loading.value = true
        viewModelScope.launch {
            val page = container.orders.page(currentShop.id, pageSize, offset)
            if (page.size < pageSize) endReached = true
            offset += page.size
            _orders.value = _orders.value + page
            _loading.value = false
        }
    }

    fun refresh() {
        offset = 0
        endReached = false
        _orders.value = emptyList()
        loadNextPage()
        refreshRevenue()
    }

    fun refreshRevenue() {
        val currentShop = shop ?: return
        viewModelScope.launch {
            _revenue.value = container.revenue.dayRevenue(currentShop, BusinessDate.today(currentShop.timezone))
        }
    }

    suspend fun loadOrder(orderId: String): Order? = container.orders.loadOrder(orderId)

    suspend fun cancel(orderId: String, reason: String, deviceId: String, role: Role): DomainResult<Order> {
        val result = container.orders.cancelOrder(orderId, reason, deviceId, role)
        if (result is DomainResult.Ok) refresh()
        return result
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = OrdersViewModel(container) as T
        }
    }
}

class LanViewModel(private val container: AppContainer) : ViewModel() {
    private val _hostState = MutableStateFlow(HostState())
    val hostState: StateFlow<HostState> = _hostState
    private val _clientState = MutableStateFlow(ClientState())
    val clientState: StateFlow<ClientState> = _clientState
    val devices = MutableStateFlow<List<DeviceInfo>>(emptyList())
    private var devicesJob: kotlinx.coroutines.Job? = null

    init {
        viewModelScope.launch {
            container.ensureLan()
            launch { container.lanHost?.state?.collect { _hostState.value = it } }
            launch { container.lanClient?.state?.collect { _clientState.value = it } }
        }
    }

    fun bindDevices(shopId: String?) {
        devicesJob?.cancel()
        if (shopId == null) return
        devicesJob = viewModelScope.launch {
            container.db.deviceDao().observeByShop(shopId).collect { rows ->
                devices.value = rows.map { it.toDomain() }
            }
        }
    }

    fun startHost(shopId: String) {
        viewModelScope.launch {
            container.ensureLan()
            container.lanHost?.start(shopId)
        }
    }

    fun stopHost() = container.lanHost?.stop()
    fun generateInvite(): String? = container.lanHost?.generateInviteCode()
    fun confirmPairing(approved: Boolean) = container.lanHost?.confirmPairing(approved)

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            container.db.deviceDao().revoke(deviceId, System.currentTimeMillis())
        }
    }

    fun startDiscovery() {
        viewModelScope.launch {
            container.ensureLan()
            container.lanClient?.startDiscovery()
        }
    }

    fun stopDiscovery() = container.lanClient?.stopDiscovery()

    private var autoSyncJob: kotlinx.coroutines.Job? = null

    /**
     * Tự đồng bộ quầy nhân viên: còn đơn chờ trong outbox thì tìm quầy chủ trong Wi-Fi
     * (~5 giây), kết nối lại và gửi; chưa gửi hết thì thử lại sau 30 giây.
     * Gọi sau khi bán xong, khi vào shop/mở app và khi app trở lại foreground.
     * Nút "Đồng bộ ngay" thủ công gọi cùng hàm này.
     */
    fun scheduleAutoSync() {
        autoSyncJob?.cancel()
        autoSyncJob = viewModelScope.launch {
            container.ensureLan()
            val client = container.lanClient ?: return@launch
            while (isActive) {
                val shopId = container.prefs.hostShopId.first() ?: return@launch
                if (container.db.outboxDao().pending().isEmpty()) return@launch
                val fingerprint = container.prefs.hostFingerprint.first()
                val host = client.discoverHost(shopId, 5_000)
                if (host != null && fingerprint != null) {
                    client.reconnect(host, fingerprint)
                    // Chờ vòng đồng bộ gửi hết (tối đa ~25 giây) trước khi quyết định thử lại.
                    var waited = 0
                    while (waited < 25_000 && container.db.outboxDao().pending().isNotEmpty()) {
                        delay(1_000)
                        waited += 1_000
                    }
                }
                if (container.db.outboxDao().pending().isEmpty()) return@launch
                delay(30_000)
            }
        }
    }

    suspend fun pair(shop: DiscoveredShop, inviteCode: String): Result<String> {
        container.ensureLan()
        val result = container.lanClient?.pair(shop, inviteCode) ?: Result.failure(IllegalStateException("LAN chưa sẵn sàng"))
        if (result.isSuccess) {
            container.prefs.setHost(shop.shopId, result.getOrNull(), "${shop.host}:${shop.port}")
            container.prefs.setCurrentShop(shop.shopId)
            container.prefs.setRole("staff")
        }
        return result
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = LanViewModel(container) as T
        }
    }
}

class SettingsViewModel(private val container: AppContainer) : ViewModel() {
    val priceText: StateFlow<String?> = container.billing.priceText
    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message
    private val _backupPreview = MutableStateFlow<BackupCodec.Preview?>(null)
    val backupPreview: StateFlow<BackupCodec.Preview?> = _backupPreview
    private var pendingRestore: JSONObject? = null

    fun clearMessage() { _message.value = null }
    fun setMessage(text: String?) { _message.value = text }

    fun refreshBilling() {
        viewModelScope.launch { container.billing.refresh() }
    }

    fun purchase(activity: android.app.Activity) {
        viewModelScope.launch {
            val result = container.billing.purchase(activity)
            _message.value = if (result.isSuccess) "Đã kích hoạt Pro Lifetime. Cảm ơn bạn!" else result.exceptionOrNull()?.message
        }
    }

    fun restorePurchase() {
        viewModelScope.launch {
            val result = container.billing.restore()
            _message.value = if (result.isSuccess) "Đã kiểm tra khôi phục mua hàng" else result.exceptionOrNull()?.message
        }
    }

    fun setDebugProOverride(enabled: Boolean) {
        viewModelScope.launch {
            container.db.appStateDao().put(
                com.quaytaphoa.app.data.db.AppStateEntity("debug_pro_override", if (enabled) "1" else "0"),
            )
        }
    }

    suspend fun exportBackup(): String = container.backup.exportJson()

    fun prepareRestore(json: String): DomainResult<BackupCodec.Preview> {
        return when (val result = BackupCodec.validate(json)) {
            is DomainResult.Ok -> {
                pendingRestore = result.value.first
                _backupPreview.value = result.value.second
                DomainResult.Ok(result.value.second)
            }
            is DomainResult.Err -> result
        }
    }

    fun cancelRestore() {
        pendingRestore = null
        _backupPreview.value = null
    }

    suspend fun confirmRestore(): DomainResult<Unit> {
        val root = pendingRestore ?: return DomainResult.Err(DomainError.BACKUP_INVALID)
        // Safety snapshot of current data before replacing anything.
        val safety = container.backup.exportJson()
        val dir = File(container.appContext.filesDir, "backups").apply { mkdirs() }
        File(dir, "safety-${System.currentTimeMillis()}.json").writeText(safety)
        val result = container.backup.restore(root)
        if (result is DomainResult.Ok) {
            _message.value = "Đã khôi phục dữ liệu. Bản an toàn trước khi khôi phục đã được lưu."
        }
        pendingRestore = null
        _backupPreview.value = null
        return result
    }

    suspend fun paymentAccount(shopId: String): PaymentAccountConfig? =
        container.shops.paymentAccount(shopId)

    suspend fun savePaymentAccount(config: PaymentAccountConfig, role: Role): DomainResult<Unit> {
        if (role == Role.STAFF) return DomainResult.Err(DomainError.PERMISSION_DENIED)
        val result = container.shops.savePaymentAccount(config)
        if (result is DomainResult.Ok) _message.value = "Đã lưu tài khoản VietQR. Màn thanh toán sẽ hiện mã theo từng đơn."
        return result
    }

    suspend fun deletePaymentAccount(shopId: String, role: Role): DomainResult<Unit> {
        if (role == Role.STAFF) return DomainResult.Err(DomainError.PERMISSION_DENIED)
        container.shops.deletePaymentAccount(shopId)
        _message.value = "Đã xóa cấu hình VietQR khỏi cửa hàng này."
        return DomainResult.Ok(Unit)
    }

    suspend fun saveShopProfile(shopId: String, name: String, address: String?, phone: String?, role: Role): DomainResult<Unit> {
        if (role == Role.STAFF) return DomainResult.Err(DomainError.PERMISSION_DENIED)
        val result = container.shops.updateShopProfile(shopId, name, address, phone)
        if (result is DomainResult.Ok) _message.value = "Đã lưu thông tin cửa hàng. Phiếu và PDF mới sẽ hiện thông tin này."
        return result
    }

    /** In đơn: ưu tiên máy in dùng thành công gần nhất, lỗi trước khi gửi thì thử máy tiếp theo. */
    suspend fun printOrder(orderId: String, profiles: List<PrinterProfile>): PrintOutcome =
        container.printService.printOrder(orderId, profiles)

    suspend fun printTest(profile: PrinterProfile, shopName: String): PrintOutcome =
        container.printService.printTest(profile, shopName)

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SettingsViewModel(container) as T
        }
    }
}
