package com.quaytaphoa.app.feature

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.quaytaphoa.app.app.AppContainer
import com.quaytaphoa.app.data.toDomain
import com.quaytaphoa.app.domain.*
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SessionState(
    val loading: Boolean = true,
    val shops: List<Shop> = emptyList(),
    val currentShop: Shop? = null,
    val role: Role = Role.OWNER,
    val isPro: Boolean = false,
    val themeMode: String = "system",
    val deviceId: String = "",
    val pendingSendCount: Int = 0,
    val todayRevenueVnd: Long = 0,
    val todayOrderCount: Int = 0,
)

class SessionViewModel(private val container: AppContainer) : ViewModel() {
    private val _state = MutableStateFlow(SessionState())
    val state: StateFlow<SessionState> = _state

    init {
        viewModelScope.launch {
            val deviceId = container.prefs.deviceId()
            combine(
                container.shops.observeShops(),
                container.prefs.currentShopId,
                container.prefs.role,
                container.isPro,
                container.prefs.themeMode,
            ) { shopRows, currentId, roleText, isPro, theme ->
                val shops = shopRows.map { it.toDomain() }
                val current = shops.firstOrNull { it.id == currentId } ?: shops.firstOrNull()
                SessionState(
                    loading = false,
                    shops = shops,
                    currentShop = current,
                    role = if (roleText == "staff") Role.STAFF else Role.OWNER,
                    isPro = isPro,
                    themeMode = theme,
                    deviceId = deviceId,
                )
            }.collect { session ->
                _state.value = session.copy(
                    pendingSendCount = _state.value.pendingSendCount,
                    todayRevenueVnd = _state.value.todayRevenueVnd,
                    todayOrderCount = _state.value.todayOrderCount,
                )
                refreshToday()
            }
        }
        viewModelScope.launch {
            // Pending-send badge (staff outbox), follows the current shop.
            @OptIn(ExperimentalCoroutinesApi::class)
            container.prefs.currentShopId
                .flatMapLatest { shopId ->
                    val resolved = shopId ?: container.shops.shops().firstOrNull()?.id
                    if (resolved == null) flowOf(0)
                    else container.orders.observePendingCount(resolved)
                }
                .collect { count ->
                    _state.value = _state.value.copy(pendingSendCount = count)
                }
        }
    }

    fun refreshToday() {
        val shop = _state.value.currentShop ?: return
        viewModelScope.launch {
            val date = BusinessDate.today(shop.timezone)
            val revenue = container.revenue.dayRevenue(shop, date)
            _state.value = _state.value.copy(
                todayRevenueVnd = revenue.revenueVnd,
                todayOrderCount = revenue.orderCount,
            )
        }
    }

    fun selectShop(shopId: String) {
        viewModelScope.launch {
            container.prefs.setCurrentShop(shopId)
            com.quaytaphoa.app.platform.widget.WidgetUpdater.refresh(
                container.appContext, shopId, if (_state.value.role == Role.STAFF) "staff" else "owner",
            )
        }
    }

    fun setRole(role: Role) {
        viewModelScope.launch {
            container.prefs.setRole(if (role == Role.STAFF) "staff" else "owner")
        }
    }

    fun setThemeMode(mode: String) {
        viewModelScope.launch { container.prefs.setThemeMode(mode) }
    }

    suspend fun createShop(name: String, useDemoData: Boolean): DomainResult<Shop> {
        val isPro = container.isPro.first()
        val result = container.shops.createShop(name, isPro = isPro)
        if (result is DomainResult.Ok) {
            container.prefs.setCurrentShop(result.value.id)
            if (useDemoData) container.products.seedDemo(result.value.id)
        }
        return result
    }

    companion object {
        fun factory(container: AppContainer): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T = SessionViewModel(container) as T
        }
    }
}
