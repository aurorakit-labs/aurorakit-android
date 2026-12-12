package com.quaytaphoa.app.app

import android.content.Context
import androidx.room.Room
import com.quaytaphoa.app.BuildConfig
import com.quaytaphoa.app.data.AppPreferences
import com.quaytaphoa.app.data.BackupManager
import com.quaytaphoa.app.data.CartRepository
import com.quaytaphoa.app.data.OrderRepository
import com.quaytaphoa.app.data.ProductRepository
import com.quaytaphoa.app.data.RevenueRepository
import com.quaytaphoa.app.data.ShopRepository
import com.quaytaphoa.app.data.db.AppDatabase
import com.quaytaphoa.app.data.db.EntitlementEntity
import com.quaytaphoa.app.data.db.Migrations
import com.quaytaphoa.app.platform.billing.BillingGateway
import com.quaytaphoa.app.platform.billing.PlayBillingGateway
import com.quaytaphoa.app.platform.lan.LanClient
import com.quaytaphoa.app.platform.lan.LanHost
import com.quaytaphoa.app.platform.print.PrintService
import com.quaytaphoa.app.platform.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/** Manual dependency container (no DI framework; keeps startup light). */
class AppContainer(private val context: Context) {
    val appContext: Context get() = context
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val db: AppDatabase = Room.databaseBuilder(context, AppDatabase::class.java, "quaytaphoa.db")
        .addMigrations(*Migrations.ALL)
        .build()

    val prefs = AppPreferences(context)
    val shops = ShopRepository(db)
    val products = ProductRepository(db, shops)
    val carts = CartRepository(db)
    val revenue = RevenueRepository(db)
    val backup = BackupManager(db)

    val orders = OrderRepository(db, carts) { order ->
        // After commit: refresh widget snapshot + widget UI.
        shops.shop(order.shopId)?.let { shop -> revenue.refreshWidgetSnapshot(shop) }
        val role = prefs.role.first()
        WidgetUpdater.refresh(context, order.shopId, role)
        // Staff device: kick the sync loop so the outbox drains promptly.
        lanClient?.let { /* sync loop already polls every 15s; nothing else needed */ }
    }

    val billing: BillingGateway = PlayBillingGateway(context) { isPro ->
        db.entitlementDao().upsert(
            EntitlementEntity("pro", "android", com.quaytaphoa.app.platform.billing.PRO_PRODUCT_ID, isPro, if (isPro) "store" else "none", System.currentTimeMillis()),
        )
    }

    /** Effective Pro: store entitlement, plus a DEBUG-only local override for testing Pro gates. */
    val isPro: Flow<Boolean> = combine(
        db.entitlementDao().observePro(),
        db.appStateDao().observe("debug_pro_override"),
    ) { entitlement, override ->
        (entitlement?.isPro == true) || (BuildConfig.DEBUG && override == "1")
    }

    val printService = PrintService(context, db, orders, shops)

    var lanHost: LanHost? = null
        private set
    var lanClient: LanClient? = null
        private set

    suspend fun ensureLan() {
        if (lanHost != null && lanClient != null) return
        val deviceId = prefs.deviceId()
        val deviceName = prefs.deviceName()
        lanHost = LanHost(context, db, shops, products, orders, appScope, deviceId, deviceName)
        lanClient = LanClient(context, db, appScope, deviceId, deviceName)
    }

    fun refreshBilling() {
        appScope.launch { billing.refresh() }
    }
}
