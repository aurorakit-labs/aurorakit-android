package com.quaytaphoa.app.data

import androidx.room.withTransaction
import com.quaytaphoa.app.data.db.*
import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.platform.lan.LanPayloads
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class CartRepository(private val db: AppDatabase) {

    suspend fun cartId(shopId: String, deviceId: String): String {
        val existing = db.cartDao().cart(shopId, deviceId)
        if (existing != null) return existing.id
        val cart = CartEntity(UUID.randomUUID().toString(), shopId, deviceId, null, System.currentTimeMillis())
        db.cartDao().upsertCart(cart)
        return cart.id
    }

    suspend fun checkoutAttemptId(shopId: String, deviceId: String): String {
        val id = cartId(shopId, deviceId)
        val cart = db.cartDao().cart(shopId, deviceId)!!
        cart.checkoutAttemptId?.let { return it }
        val attempt = UUID.randomUUID().toString()
        db.cartDao().setCheckoutAttempt(id, attempt, System.currentTimeMillis())
        return attempt
    }

    /** Cart changed -> a new checkout attempt is required (domain-v1 section 5). */
    private suspend fun invalidateAttempt(cartId: String) {
        db.cartDao().setCheckoutAttempt(cartId, null, System.currentTimeMillis())
    }

    fun observeLines(shopId: String, deviceId: String): Flow<List<CartLine>> =
        kotlinx.coroutines.flow.flow {
            val id = cartId(shopId, deviceId)
            db.cartDao().observeLines(id).collect { rows -> emit(rows.map { it.toDomain() }) }
        }

    suspend fun lines(shopId: String, deviceId: String): List<CartLine> =
        db.cartDao().lines(cartId(shopId, deviceId)).map { it.toDomain() }

    suspend fun addProduct(shopId: String, deviceId: String, product: Product, quantity: Int = 1) {
        val id = cartId(shopId, deviceId)
        val existing = db.cartDao().lines(id).firstOrNull { it.productId == product.id }
        if (existing != null) {
            db.cartDao().setQuantity(existing.id, existing.quantity + quantity)
        } else {
            db.cartDao().upsertLine(
                CartLineEntity(
                    UUID.randomUUID().toString(), id, product.id, product.name,
                    product.primaryBarcode, product.priceVnd, quantity, System.currentTimeMillis(),
                ),
            )
        }
        invalidateAttempt(id)
    }

    suspend fun setQuantity(shopId: String, deviceId: String, lineId: String, quantity: Int) {
        val id = cartId(shopId, deviceId)
        if (quantity <= 0) db.cartDao().deleteLine(lineId) else db.cartDao().setQuantity(lineId, quantity)
        invalidateAttempt(id)
    }

    suspend fun applyCatalogPrice(shopId: String, deviceId: String, lineId: String, product: Product) {
        db.cartDao().updateSnapshot(lineId, product.priceVnd, product.name)
        invalidateAttempt(cartId(shopId, deviceId))
    }

    suspend fun clear(shopId: String, deviceId: String) {
        val id = cartId(shopId, deviceId)
        db.cartDao().clearLines(id)
        invalidateAttempt(id)
    }
}

class OrderRepository(
    private val db: AppDatabase,
    private val carts: CartRepository,
    private val onOrderCommitted: suspend (Order) -> Unit = {},
) {
    /**
     * Save an order in ONE transaction: order + lines + outbox event + cart release.
     * Double-tap / replay with the same checkoutAttemptId returns the existing order.
     */
    suspend fun checkout(
        shop: Shop,
        deviceId: String,
        role: Role,
        discountVnd: Long,
        paymentMethod: PaymentMethod,
        cashReceivedVnd: Long?,
        transferConfirmed: Boolean,
        isStaffDevice: Boolean,
    ): DomainResult<Order> {
        val attemptId = carts.checkoutAttemptId(shop.id, deviceId)
        // Idempotency: same attempt already committed -> return that order.
        db.orderDao().byCheckoutAttempt(attemptId)?.let { existing ->
            return DomainResult.Ok(loadOrder(existing.id)!!)
        }
        val lines = carts.lines(shop.id, deviceId)
        val totals = when (val r = CheckoutCalculator.validate(lines, discountVnd, paymentMethod, cashReceivedVnd, transferConfirmed)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        val now = System.currentTimeMillis()
        val businessDate = BusinessDate.of(now, shop.timezone)
        val orderId = UUID.randomUUID().toString()
        val order = try {
            db.withTransaction {
                // Re-check inside the transaction (double-tap race).
                db.orderDao().byCheckoutAttempt(attemptId)?.let { return@withTransaction loadOrder(it.id) }
                val receiptNumber = nextReceiptNumber(shop.id, businessDate)
                val entity = OrderEntity(
                    id = orderId, shopId = shop.id, deviceId = deviceId,
                    receiptNumber = receiptNumber, status = "paid",
                    subtotalVnd = totals.subtotalVnd, discountVnd = totals.discountVnd,
                    totalVnd = totals.totalVnd,
                    paymentMethod = if (paymentMethod == PaymentMethod.TRANSFER) "transfer" else "cash",
                    cashReceivedVnd = if (paymentMethod == PaymentMethod.CASH) cashReceivedVnd else null,
                    changeVnd = totals.changeVnd,
                    checkoutAttemptId = attemptId, createdAtUtc = now,
                    businessDate = businessDate,
                    syncState = if (isStaffDevice) "PENDING_SEND" else "LOCAL_ONLY",
                )
                db.orderDao().insertOrder(entity)
                val lineEntities = lines.map { line ->
                    OrderLineEntity(
                        UUID.randomUUID().toString(), orderId, line.productId,
                        line.productNameSnapshot, line.barcodeSnapshot,
                        line.unitPriceVndSnapshot, line.quantity,
                        Money.multiplyChecked(line.unitPriceVndSnapshot, line.quantity.toLong()) ?: 0,
                    )
                }
                db.orderDao().insertLines(lineEntities)
                if (isStaffDevice) {
                    val domainOrder = entity.toDomain(lineEntities.map { it.toDomain() }, null)
                    db.outboxDao().insert(
                        OutboxEntity(
                            id = UUID.randomUUID().toString(), shopId = shop.id, deviceId = deviceId,
                            type = "order_event", payloadJson = LanPayloads.orderEventPayload(domainOrder),
                            createdAtUtc = now, attemptCount = 0, lastAttemptAtUtc = null, ackedAtUtc = null,
                        ),
                    )
                }
                val cartId = carts.cartId(shop.id, deviceId)
                db.cartDao().clearLines(cartId)
                db.cartDao().setCheckoutAttempt(cartId, null, now)
                loadOrder(orderId)
            }
        } catch (e: Exception) {
            // Unique constraint on checkoutAttemptId -> another tap won the race.
            db.orderDao().byCheckoutAttempt(attemptId)?.let { return DomainResult.Ok(loadOrder(it.id)!!) }
            throw e
        } ?: return DomainResult.Err(DomainError.EMPTY_CART)
        onOrderCommitted(order)
        return DomainResult.Ok(order)
    }

    private suspend fun nextReceiptNumber(shopId: String, businessDate: String): String {
        val key = "receipt_seq:$shopId:$businessDate"
        val current = db.appStateDao().get(key)?.toIntOrNull() ?: 0
        val next = current + 1
        db.appStateDao().put(AppStateEntity(key, next.toString()))
        val compactDate = businessDate.replace("-", "")
        return "HD$compactDate-${next.toString().padStart(4, '0')}"
    }

    suspend fun loadOrder(orderId: String): Order? {
        val entity = db.orderDao().byId(orderId) ?: return null
        val lines = db.orderDao().linesOf(orderId).map { it.toDomain() }
        val cancellation = db.cancellationDao().byOrder(orderId)
        return entity.toDomain(lines, cancellation?.reason)
    }

    suspend fun page(shopId: String, limit: Int, offset: Int): List<Order> =
        db.orderDao().page(shopId, limit, offset).mapNotNull { loadOrder(it.id) }

    fun observePendingCount(shopId: String): Flow<Int> = db.outboxDao().observePendingCount(shopId)

    suspend fun cancelOrder(orderId: String, reason: String, actorDeviceId: String, actorRole: Role): DomainResult<Order> {
        if (actorRole != Role.OWNER) return DomainResult.Err(DomainError.PERMISSION_DENIED)
        if (reason.trim().isEmpty()) return DomainResult.Err(DomainError.INVALID_NAME)
        val entity = db.orderDao().byId(orderId) ?: return DomainResult.Err(DomainError.ORDER_NOT_FOUND)
        if (entity.status == "cancelled") return DomainResult.Err(DomainError.ALREADY_CANCELLED)
        db.withTransaction {
            db.cancellationDao().insert(
                CancellationEntity(
                    UUID.randomUUID().toString(), orderId, reason.trim(),
                    actorDeviceId, "owner", System.currentTimeMillis(),
                ),
            )
            db.orderDao().markCancelled(orderId)
        }
        val order = loadOrder(orderId)!!
        onOrderCommitted(order)
        return DomainResult.Ok(order)
    }

    /** Host-side: accept an order_event from a staff device. Dedupes by eventId/orderId. Returns true if newly stored. */
    suspend fun acceptRemoteOrder(eventId: String, order: Order): Boolean {
        if (db.processedEventDao().byId(eventId) != null) return false
        if (db.orderDao().byId(order.id) != null) {
            db.processedEventDao().insert(ProcessedEventEntity(eventId, order.id, System.currentTimeMillis()))
            return false
        }
        db.withTransaction {
            db.orderDao().insertOrder(
                OrderEntity(
                    id = order.id, shopId = order.shopId, deviceId = order.deviceId,
                    receiptNumber = order.receiptNumber,
                    status = if (order.status == OrderStatus.CANCELLED) "cancelled" else "paid",
                    subtotalVnd = order.subtotalVnd, discountVnd = order.discountVnd, totalVnd = order.totalVnd,
                    paymentMethod = if (order.paymentMethod == PaymentMethod.TRANSFER) "transfer" else "cash",
                    cashReceivedVnd = order.cashReceivedVnd, changeVnd = order.changeVnd,
                    checkoutAttemptId = order.checkoutAttemptId, createdAtUtc = order.createdAtUtc,
                    businessDate = order.businessDate, syncState = "ACKED",
                ),
            )
            db.orderDao().insertLines(order.lines.map { line ->
                OrderLineEntity(line.id, order.id, line.productId, line.productNameSnapshot, line.barcodeSnapshot, line.unitPriceVnd, line.quantity, line.lineTotalVnd)
            })
            if (order.status == OrderStatus.CANCELLED && order.cancellationReason != null) {
                db.cancellationDao().insert(
                    CancellationEntity(UUID.randomUUID().toString(), order.id, order.cancellationReason, order.deviceId, "owner", order.createdAtUtc),
                )
            }
            db.processedEventDao().insert(ProcessedEventEntity(eventId, order.id, System.currentTimeMillis()))
        }
        onOrderCommitted(order)
        return true
    }
}

class RevenueRepository(private val db: AppDatabase) {
    data class DayRevenue(val revenueVnd: Long, val orderCount: Int, val byDevice: List<DeviceRevenueRow>)

    suspend fun dayRevenue(shop: Shop, businessDate: String): DayRevenue = DayRevenue(
        revenueVnd = db.orderDao().revenueOn(shop.id, businessDate),
        orderCount = db.orderDao().orderCountOn(shop.id, businessDate),
        byDevice = db.orderDao().revenueByDevice(shop.id, businessDate),
    )

    suspend fun refreshWidgetSnapshot(shop: Shop) {
        val date = BusinessDate.today(shop.timezone)
        val revenue = dayRevenue(shop, date)
        db.widgetDao().upsert(
            WidgetSnapshotEntity(shop.id, date, revenue.revenueVnd, revenue.orderCount, System.currentTimeMillis()),
        )
    }
}
