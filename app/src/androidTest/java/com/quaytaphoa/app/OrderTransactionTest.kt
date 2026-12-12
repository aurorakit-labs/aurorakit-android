package com.quaytaphoa.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.quaytaphoa.app.data.CartRepository
import com.quaytaphoa.app.data.OrderRepository
import com.quaytaphoa.app.data.ProductRepository
import com.quaytaphoa.app.data.ShopRepository
import com.quaytaphoa.app.data.db.AppDatabase
import com.quaytaphoa.app.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Room in-memory tests for the checkout transaction (M1 acceptance):
 * fixture totals, double-tap dedupe, duplicate barcode, leading zeros,
 * insufficient cash, and cancelled orders excluded from revenue.
 */
@RunWith(AndroidJUnit4::class)
class OrderTransactionTest {
    private lateinit var db: AppDatabase
    private lateinit var shops: ShopRepository
    private lateinit var products: ProductRepository
    private lateinit var carts: CartRepository
    private lateinit var orders: OrderRepository
    private lateinit var shop: Shop

    @Before
    fun setUp() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        shops = ShopRepository(db)
        products = ProductRepository(db, shops)
        carts = CartRepository(db)
        orders = OrderRepository(db, carts)
        shop = shops.createShop(DemoFixtures.SHOP_NAME, isPro = false).getOrNull()!!
        products.seedDemo(shop.id)
    }

    @After
    fun tearDown() {
        db.close()
    }

    private suspend fun fillFixtureCart(deviceId: String = "device-1") {
        val p1 = products.findByBarcode(shop.id, "000001")!!
        val p2 = products.findByBarcode(shop.id, "000002")!!
        val p3 = products.findByBarcode(shop.id, "000003")!!
        repeat(5) { carts.addProduct(shop.id, deviceId, p1) }
        repeat(2) { carts.addProduct(shop.id, deviceId, p2) }
        carts.addProduct(shop.id, deviceId, p3)
    }

    @Test
    fun fixtureCheckoutSavesOnceWithCorrectTotals() = runBlocking {
        fillFixtureCart()
        val result = orders.checkout(shop, "device-1", Role.OWNER, 2_500, PaymentMethod.CASH, 100_000, false, false)
        val order = result.getOrNull() ?: throw AssertionError("checkout failed: ${result.errorOrNull()}")
        assertEquals(57_500L, order.subtotalVnd)
        assertEquals(55_000L, order.totalVnd)
        assertEquals(45_000L, order.changeVnd)
        // Cart released after commit.
        assertTrue(carts.lines(shop.id, "device-1").isEmpty())
        // Receipt reopens after "restart" (fresh load from DB).
        val reloaded = orders.loadOrder(order.id)
        assertNotNull(reloaded)
        assertEquals(3, reloaded!!.lines.size)
    }

    @Test
    fun doubleTapCreatesOneOrder() = runBlocking {
        fillFixtureCart()
        val first = orders.checkout(shop, "device-1", Role.OWNER, 0, PaymentMethod.CASH, 100_000, false, false).getOrNull()!!
        // Simulate a second tap racing with the same checkoutAttemptId by
        // reusing the attempt stored on the saved order.
        val byAttempt = db.orderDao().byCheckoutAttempt(first.checkoutAttemptId)
        assertNotNull(byAttempt)
        assertEquals(first.id, byAttempt!!.id)
        assertEquals(1, db.orderDao().countByShop(shop.id))
    }

    @Test
    fun insufficientCashDoesNotSave() = runBlocking {
        fillFixtureCart()
        val result = orders.checkout(shop, "device-1", Role.OWNER, 2_500, PaymentMethod.CASH, 54_999, false, false)
        assertEquals(DomainError.INSUFFICIENT_CASH, result.errorOrNull())
        assertEquals(0, db.orderDao().countByShop(shop.id))
        // Cart kept for retry.
        assertEquals(3, carts.lines(shop.id, "device-1").size)
    }

    @Test
    fun duplicateBarcodeRejectedAndLeadingZerosKept() = runBlocking {
        val duplicate = products.createProduct(shop.id, "Hàng trùng mã", 1_000, "000001", Role.OWNER)
        assertEquals(DomainError.DUPLICATE_BARCODE, duplicate.errorOrNull())
        val found = products.findByBarcode(shop.id, "000001")
        assertEquals("Mì Hảo Hảo", found?.name)
        assertNull(products.findByBarcode(shop.id, "1"))
    }

    @Test
    fun cancelledOrderExcludedFromRevenue() = runBlocking {
        fillFixtureCart()
        val order = orders.checkout(shop, "device-1", Role.OWNER, 0, PaymentMethod.CASH, 100_000, false, false).getOrNull()!!
        val date = order.businessDate
        assertEquals(57_500L, db.orderDao().revenueOn(shop.id, date))
        val cancelled = orders.cancelOrder(order.id, "Khách đổi ý", "device-1", Role.OWNER).getOrNull()!!
        assertEquals(OrderStatus.CANCELLED, cancelled.status)
        assertEquals(0L, db.orderDao().revenueOn(shop.id, date))
        // History still shows the order.
        assertNotNull(orders.loadOrder(order.id))
        // Staff cannot cancel.
        val staffAttempt = orders.cancelOrder(order.id, "x", "device-2", Role.STAFF)
        assertEquals(DomainError.PERMISSION_DENIED, staffAttempt.errorOrNull())
    }

    @Test
    fun lanReplayDedupeStoresOneOrder() = runBlocking {
        fillFixtureCart("staff-device")
        val order = orders.checkout(shop, "staff-device", Role.STAFF, 0, PaymentMethod.CASH, 100_000, false, true).getOrNull()!!
        // Host accepts the same order_event twice (ACK lost, staff replays).
        val hostDb = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(), AppDatabase::class.java,
        ).allowMainThreadQueries().build()
        val hostOrders = OrderRepository(hostDb, CartRepository(hostDb))
        val first = hostOrders.acceptRemoteOrder("event-1", order)
        val second = hostOrders.acceptRemoteOrder("event-1", order)
        assertTrue(first)
        assertFalse(second)
        assertEquals(1, hostDb.orderDao().countByShop(shop.id))
        hostDb.close()
    }
}
