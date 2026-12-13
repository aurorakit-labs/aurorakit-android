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
        val now = System.currentTimeMillis()
        db.cartDao().setCheckoutAttempt(cartId, null, now)
        // Mã đơn giữ trước cũng hết hiệu lực; số thứ tự đã cấp không tái sử dụng.
        db.cartDao().setReservation(cartId, null, null, null, null, now)
    }

    suspend fun cart(shopId: String, deviceId: String): CartEntity? = db.cartDao().cart(shopId, deviceId)

    /** Giữ mã đơn trước khi khách quét VietQR. Mã gắn với giỏ hiện tại; giỏ đổi thì giữ mã mới. */
    suspend fun reserveOrderCode(shop: Shop, deviceId: String, counterCode: String): DomainResult<OrderReservation> {
        val cartId = cartId(shop.id, deviceId)
        if (db.cartDao().lines(cartId).isEmpty()) return DomainResult.Err(DomainError.EMPTY_CART)
        val businessDate = BusinessDate.today(shop.timezone)
        val counter = OrderCode.normalizedCounterCode(counterCode)
        return db.withTransaction {
            val cart = db.cartDao().cart(shop.id, deviceId)
            if (cart != null && cart.reservedOrderCode != null &&
                cart.reservedBusinessDate == businessDate && cart.reservedCounterCode == counter
            ) {
                return@withTransaction DomainResult.Ok(
                    OrderReservation(cart.reservedOrderCode, counter, cart.reservedDailySequence ?: 1, businessDate),
                )
            }
            if (cart?.checkoutAttemptId == null) {
                db.cartDao().setCheckoutAttempt(cartId, UUID.randomUUID().toString(), System.currentTimeMillis())
            }
            val reservation = allocateReservation(shop.id, deviceId, counter, businessDate)
            db.cartDao().setReservation(
                cartId, reservation.orderCode, reservation.counterCode,
                reservation.dailySequence, reservation.businessDate, System.currentTimeMillis(),
            )
            DomainResult.Ok(reservation)
        }
    }

    /** Cấp số thứ tự kế tiếp cho (shop, device, businessDate) từ app_state; gọi trong transaction. */
    suspend fun allocateReservation(shopId: String, deviceId: String, counterCode: String, businessDate: String): OrderReservation {
        val counter = OrderCode.normalizedCounterCode(counterCode)
        val key = "order_seq:$shopId:$deviceId:$businessDate"
        val next = (db.appStateDao().get(key)?.toLongOrNull() ?: 0L) + 1
        db.appStateDao().put(AppStateEntity(key, next.toString()))
        return OrderReservation(OrderCode.make(businessDate, counter, next), counter, next, businessDate)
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
        counterCode: String = "Q01",
        customerName: String? = null,
        customerPhone: String? = null,
        customerNote: String? = null,
        paymentAccount: PaymentAccountConfig? = null,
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
        val phone = when (val r = CustomerInfoValidator.normalizedPhone(customerPhone)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        if (paymentMethod == PaymentMethod.VIETQR && (paymentAccount == null || !paymentAccount.enabled)) {
            return DomainResult.Err(DomainError.PAYMENT_ACCOUNT_MISSING)
        }
        val now = System.currentTimeMillis()
        val businessDate = BusinessDate.of(now, shop.timezone)
        val orderId = UUID.randomUUID().toString()
        val order = try {
            db.withTransaction {
                // Re-check inside the transaction (double-tap race).
                db.orderDao().byCheckoutAttempt(attemptId)?.let { return@withTransaction loadOrder(it.id) }
                val counter = OrderCode.normalizedCounterCode(counterCode)
                val cart = carts.cart(shop.id, deviceId)
                val reservation = if (cart != null && cart.reservedOrderCode != null &&
                    cart.reservedBusinessDate == businessDate && cart.reservedCounterCode == counter
                ) {
                    OrderReservation(cart.reservedOrderCode, counter, cart.reservedDailySequence ?: 1, businessDate)
                } else {
                    carts.allocateReservation(shop.id, deviceId, counter, businessDate)
                }
                var vietQrPayload: String? = null
                var paymentBankName: String? = null
                var paymentAccountName: String? = null
                var paymentAccountLast4: String? = null
                if (paymentMethod == PaymentMethod.VIETQR) {
                    val config = paymentAccount!!
                    vietQrPayload = when (val r = VietQR.payload(config, totals.totalVnd, reservation.orderCode)) {
                        is DomainResult.Ok -> r.value
                        is DomainResult.Err -> throw IllegalStateException(r.error.code)
                    }
                    paymentBankName = config.normalized.bankName
                    paymentAccountName = config.normalized.accountName
                    paymentAccountLast4 = config.normalized.accountLast4
                } else if (paymentMethod == PaymentMethod.TRANSFER && paymentAccount?.enabled == true) {
                    paymentBankName = paymentAccount.normalized.bankName
                    paymentAccountName = paymentAccount.normalized.accountName
                    paymentAccountLast4 = paymentAccount.normalized.accountLast4
                }
                val entity = OrderEntity(
                    id = orderId, shopId = shop.id, deviceId = deviceId,
                    receiptNumber = reservation.orderCode, status = "paid",
                    subtotalVnd = totals.subtotalVnd, discountVnd = totals.discountVnd,
                    totalVnd = totals.totalVnd,
                    paymentMethod = paymentMethod.toStorage(),
                    cashReceivedVnd = if (paymentMethod == PaymentMethod.CASH) cashReceivedVnd else null,
                    changeVnd = totals.changeVnd,
                    checkoutAttemptId = attemptId, createdAtUtc = now,
                    businessDate = businessDate,
                    syncState = if (isStaffDevice) "PENDING_SEND" else "LOCAL_ONLY",
                    orderCode = reservation.orderCode,
                    counterCode = reservation.counterCode,
                    dailySequence = reservation.dailySequence,
                    customerName = CustomerInfoValidator.normalizedName(customerName),
                    customerPhone = phone,
                    customerNote = CustomerInfoValidator.normalizedNote(customerNote),
                    paymentReference = if (paymentMethod.isBankTransfer) reservation.orderCode else null,
                    vietQrPayload = vietQrPayload,
                    paymentBankName = paymentBankName,
                    paymentAccountName = paymentAccountName,
                    paymentAccountLast4 = paymentAccountLast4,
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
                db.cartDao().setReservation(cartId, null, null, null, null, now)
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

    /** Phiếu thanh toán QR in trước khi lưu đơn: dùng mã đơn đã giữ, chưa ghi lịch sử/doanh thu. */
    suspend fun paymentSlip(
        shop: Shop,
        deviceId: String,
        counterCode: String,
        discountVnd: Long,
        customerName: String?,
        customerPhone: String?,
        customerNote: String?,
        paymentAccount: PaymentAccountConfig?,
    ): DomainResult<Receipt> {
        if (paymentAccount == null || !paymentAccount.enabled) {
            return DomainResult.Err(DomainError.PAYMENT_ACCOUNT_MISSING)
        }
        val reservation = when (val r = carts.reserveOrderCode(shop, deviceId, counterCode)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        val lines = carts.lines(shop.id, deviceId)
        val totals = when (val r = CheckoutCalculator.validate(lines, discountVnd, PaymentMethod.VIETQR, null, true)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        val phone = when (val r = CustomerInfoValidator.normalizedPhone(customerPhone)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        val payload = when (val r = VietQR.payload(paymentAccount, totals.totalVnd, reservation.orderCode)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        val now = System.currentTimeMillis()
        return DomainResult.Ok(
            Receipt(
                shopName = shop.name,
                receiptNumber = reservation.orderCode,
                orderId = carts.checkoutAttemptId(shop.id, deviceId),
                dateTimeText = BusinessDate.formatDisplayDateTime(now, shop.timezone),
                lines = lines.map { ReceiptLine(it.productNameSnapshot, it.quantity, it.unitPriceVndSnapshot, it.lineTotalVnd, it.barcodeSnapshot) },
                subtotalVnd = totals.subtotalVnd,
                discountVnd = totals.discountVnd,
                totalVnd = totals.totalVnd,
                paymentMethod = PaymentMethod.VIETQR,
                cashReceivedVnd = null,
                changeVnd = null,
                isCancelled = false,
                cancellationReason = null,
                shopAddress = shop.address,
                shopPhone = shop.phone,
                counterName = "Quầy ${reservation.counterCode} (máy này)",
                customerName = CustomerInfoValidator.normalizedName(customerName),
                customerPhone = phone,
                customerNote = CustomerInfoValidator.normalizedNote(customerNote),
                paymentReference = reservation.orderCode,
                vietQrPayload = payload,
                paymentBankName = paymentAccount.normalized.bankName,
                paymentAccountName = paymentAccount.normalized.accountName,
                paymentAccountLast4 = paymentAccount.normalized.accountLast4,
                isPaymentSlip = true,
            ),
        )
    }

    suspend fun loadOrder(orderId: String): Order? {
        val entity = db.orderDao().byId(orderId) ?: return null
        val lines = db.orderDao().linesOf(orderId).map { it.toDomain() }
        val cancellation = db.cancellationDao().byOrder(orderId)
        return entity.toDomain(lines, cancellation?.reason)
    }

    suspend fun page(shopId: String, limit: Int, offset: Int): List<Order> =
        db.orderDao().page(shopId, limit, offset).mapNotNull { loadOrder(it.id) }

    /**
     * Đơn trong khoảng ngày kinh doanh để xuất báo cáo (domain-v1 §20).
     * [deviceIdFilter] khác null khi nhân viên xuất: chỉ đơn của thiết bị mình.
     */
    suspend fun ordersInRange(shopId: String, fromDate: String, toDate: String, deviceIdFilter: String?): List<Order> {
        val rows = if (deviceIdFilter == null) {
            db.orderDao().inBusinessDateRange(shopId, fromDate, toDate)
        } else {
            db.orderDao().inBusinessDateRangeForDevice(shopId, deviceIdFilter, fromDate, toDate)
        }
        return rows.mapNotNull { loadOrder(it.id) }
    }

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
            // Phòng thủ cuối: mã đơn trùng với đơn khác (thiết bị sao chép) -> gắn hậu tố đối soát.
            var orderCode = order.displayOrderCode
            if (db.orderDao().byOrderCode(order.shopId, orderCode, order.id) != null) {
                val suffix = order.id.replace("-", "").take(4).uppercase()
                orderCode = "$orderCode-R$suffix"
            }
            db.orderDao().insertOrder(
                OrderEntity(
                    id = order.id, shopId = order.shopId, deviceId = order.deviceId,
                    receiptNumber = orderCode,
                    status = if (order.status == OrderStatus.CANCELLED) "cancelled" else "paid",
                    subtotalVnd = order.subtotalVnd, discountVnd = order.discountVnd, totalVnd = order.totalVnd,
                    paymentMethod = order.paymentMethod.toStorage(),
                    cashReceivedVnd = order.cashReceivedVnd, changeVnd = order.changeVnd,
                    checkoutAttemptId = order.checkoutAttemptId, createdAtUtc = order.createdAtUtc,
                    businessDate = order.businessDate, syncState = "ACKED",
                    orderCode = orderCode,
                    counterCode = order.counterCode,
                    dailySequence = order.dailySequence,
                    customerName = order.customerName,
                    customerPhone = order.customerPhone,
                    customerNote = order.customerNote,
                    paymentReference = order.paymentReference,
                    vietQrPayload = order.vietQrPayload,
                    paymentBankName = order.paymentBankName,
                    paymentAccountName = order.paymentAccountName,
                    paymentAccountLast4 = order.paymentAccountLast4,
                ),
            )
            val seqKey = "order_seq:${order.shopId}:${order.deviceId}:${order.businessDate}"
            val currentSeq = db.appStateDao().get(seqKey)?.toLongOrNull() ?: 0L
            if (order.dailySequence > currentSeq) {
                db.appStateDao().put(AppStateEntity(seqKey, order.dailySequence.toString()))
            }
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
