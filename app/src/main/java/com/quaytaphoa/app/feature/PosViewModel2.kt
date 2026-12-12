package com.quaytaphoa.app.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quaytaphoa.app.app.AppContainer
import com.quaytaphoa.app.domain.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

data class PosState(
    val searchQuery: String = "",
    val searchResults: List<Product> = emptyList(),
    val cartLines: List<CartLine> = emptyList(),
    val subtotalVnd: Long = 0,
    val message: String? = null,
    val unknownCode: String? = null,
    val pricePrompt: PricePrompt? = null,
    val lastScannedName: String? = null,
)

data class PricePrompt(val line: CartLine, val catalogProduct: Product)

class PosViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(PosState())
    val state: StateFlow<PosState> = _state

    private var shop: Shop? = null
    private var deviceId: String = ""
    private var searchJob: Job? = null
    private var cartJob: Job? = null

    fun bind(shop: Shop?, deviceId: String) {
        if (this.shop?.id == shop?.id && this.deviceId == deviceId) return
        this.shop = shop
        this.deviceId = deviceId
        cartJob?.cancel()
        if (shop == null) {
            _state.value = PosState()
            return
        }
        cartJob = viewModelScope.launch {
            container.carts.observeLines(shop.id, deviceId).collect { lines ->
                val subtotal = CheckoutCalculator.subtotal(lines).getOrNull() ?: 0
                _state.value = _state.value.copy(cartLines = lines, subtotalVnd = subtotal)
                checkPriceChanges(lines)
            }
        }
        search("")
    }

    fun search(query: String) {
        _state.value = _state.value.copy(searchQuery = query)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            delay(200) // debounce 200ms (handoff section 5)
            val currentShop = shop ?: return@launch
            val results = container.products.search(currentShop.id, query)
            _state.value = _state.value.copy(searchResults = results)
        }
    }

    fun addProduct(product: Product) {
        val currentShop = shop ?: return
        viewModelScope.launch {
            container.carts.addProduct(currentShop.id, deviceId, product)
            _state.value = _state.value.copy(message = "Đã thêm ${product.name}", lastScannedName = product.name)
        }
    }

    fun onBarcodeScanned(code: String, role: Role) {
        val currentShop = shop ?: return
        viewModelScope.launch {
            val product = container.products.findByBarcode(currentShop.id, code)
            if (product != null) {
                container.carts.addProduct(currentShop.id, deviceId, product)
                _state.value = _state.value.copy(message = "Đã thêm ${product.name}", lastScannedName = product.name, unknownCode = null)
            } else {
                _state.value = _state.value.copy(
                    unknownCode = code,
                    message = if (role == Role.OWNER) "Mã lạ: $code — thêm sản phẩm mới?" else "Mã lạ: $code — cần chủ cửa hàng thêm hàng",
                )
            }
        }
    }

    fun addByManualCode(code: String, role: Role) {
        if (code.isBlank()) return
        onBarcodeScanned(code.trim(), role)
    }

    fun dismissUnknownCode() {
        _state.value = _state.value.copy(unknownCode = null)
    }

    suspend fun quickAddUnknown(code: String, name: String, priceVnd: Long, productDescription: String? = null): DomainResult<Product> {
        val currentShop = shop ?: return DomainResult.Err(DomainError.SHOP_NOT_FOUND)
        val result = container.products.createProduct(currentShop.id, name, priceVnd, code, Role.OWNER, productDescription)
        if (result is DomainResult.Ok) {
            container.carts.addProduct(currentShop.id, deviceId, result.value)
            _state.value = _state.value.copy(unknownCode = null, message = "Đã thêm ${result.value.name}")
            search(_state.value.searchQuery)
        }
        return result
    }

    fun setQuantity(line: CartLine, quantity: Int) {
        val currentShop = shop ?: return
        viewModelScope.launch {
            container.carts.setQuantity(currentShop.id, deviceId, line.id, quantity)
        }
    }

    fun clearCart() {
        val currentShop = shop ?: return
        viewModelScope.launch {
            container.carts.clear(currentShop.id, deviceId)
            _state.value = _state.value.copy(message = "Đã xóa giỏ hàng")
        }
    }

    fun clearMessage() {
        _state.value = _state.value.copy(message = null)
    }

    private suspend fun checkPriceChanges(lines: List<CartLine>) {
        for (line in lines) {
            val catalog = container.products.product(line.productId) ?: continue
            if (CheckoutCalculator.needsPricePrompt(line.unitPriceVndSnapshot, catalog.priceVnd)) {
                if (_state.value.pricePrompt?.line?.id != line.id) {
                    _state.value = _state.value.copy(pricePrompt = PricePrompt(line, catalog))
                }
                return
            }
        }
        if (_state.value.pricePrompt != null) {
            _state.value = _state.value.copy(pricePrompt = null)
        }
    }

    fun resolvePricePrompt(applyNewPrice: Boolean) {
        val prompt = _state.value.pricePrompt ?: return
        val currentShop = shop ?: return
        viewModelScope.launch {
            if (applyNewPrice) {
                container.carts.applyCatalogPrice(currentShop.id, deviceId, prompt.line.id, prompt.catalogProduct)
            }
            _state.value = _state.value.copy(pricePrompt = null)
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = PosViewModel(container) as T
        }
    }
}

data class CheckoutState(
    val discountText: String = "",
    val cashText: String = "",
    val method: PaymentMethod = PaymentMethod.CASH,
    val transferConfirmed: Boolean = false,
    val saving: Boolean = false,
    val error: DomainError? = null,
    val savedOrder: Order? = null,
)

class CheckoutViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(CheckoutState())
    val state: StateFlow<CheckoutState> = _state

    fun setDiscount(text: String) { _state.value = _state.value.copy(discountText = text, error = null) }
    fun setCash(text: String) { _state.value = _state.value.copy(cashText = text, error = null) }
    fun setMethod(method: PaymentMethod) { _state.value = _state.value.copy(method = method, error = null) }
    fun setTransferConfirmed(value: Boolean) { _state.value = _state.value.copy(transferConfirmed = value, error = null) }
    fun reset() { _state.value = CheckoutState() }

    fun totals(lines: List<CartLine>): CheckoutCalculator.Totals? {
        val discount = Money.parse(_state.value.discountText) ?: 0
        val cash = Money.parse(_state.value.cashText)
        return CheckoutCalculator.validate(lines, discount, _state.value.method, cash, _state.value.transferConfirmed).getOrNull()
    }

    fun checkout(shop: Shop, deviceId: String, role: Role, isStaffDevice: Boolean, onSaved: (Order) -> Unit) {
        if (_state.value.saving) return // double-tap guard (repository also dedupes by checkoutAttemptId)
        _state.value = _state.value.copy(saving = true, error = null)
        viewModelScope.launch {
            val discount = Money.parse(_state.value.discountText) ?: 0
            val cash = Money.parse(_state.value.cashText)
            // Bấm nút ở phương thức chuyển khoản chính là xác nhận đã nhận đủ tiền.
            val transferConfirmed = _state.value.method == PaymentMethod.TRANSFER || _state.value.transferConfirmed
            when (val result = container.orders.checkout(shop, deviceId, role, discount, _state.value.method, cash, transferConfirmed, isStaffDevice)) {
                is DomainResult.Ok -> {
                    _state.value = _state.value.copy(saving = false, savedOrder = result.value)
                    onSaved(result.value)
                }
                is DomainResult.Err -> {
                    _state.value = _state.value.copy(saving = false, error = result.error)
                }
            }
        }
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = CheckoutViewModel(container) as T
        }
    }
}
