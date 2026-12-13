package com.quaytaphoa.app.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ShopDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(shop: ShopEntity)

    @Query("SELECT * FROM shop ORDER BY createdAtUtc ASC")
    fun observeAll(): Flow<List<ShopEntity>>

    @Query("SELECT * FROM shop ORDER BY createdAtUtc ASC")
    suspend fun all(): List<ShopEntity>

    @Query("SELECT * FROM shop WHERE id = :id")
    suspend fun byId(id: String): ShopEntity?

    @Query("SELECT COUNT(*) FROM shop")
    suspend fun count(): Int

    @Query("UPDATE shop SET catalogRevision = :revision, updatedAtUtc = :now WHERE id = :id")
    suspend fun setCatalogRevision(id: String, revision: Long, now: Long)
}

@Dao
interface ProductDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(product: ProductEntity)

    @Query("SELECT * FROM product WHERE shopId = :shopId ORDER BY name COLLATE NOCASE ASC")
    fun observeByShop(shopId: String): Flow<List<ProductEntity>>

    @Query("SELECT * FROM product WHERE shopId = :shopId AND isHidden = 0 AND name LIKE '%' || :query || '%' ESCAPE '\\' ORDER BY name COLLATE NOCASE ASC LIMIT 100")
    suspend fun searchVisible(shopId: String, query: String): List<ProductEntity>

    @Query("SELECT * FROM product WHERE shopId = :shopId AND isHidden = 0 ORDER BY name COLLATE NOCASE ASC LIMIT 100")
    suspend fun visible(shopId: String): List<ProductEntity>

    @Query("SELECT * FROM product WHERE id = :id")
    suspend fun byId(id: String): ProductEntity?

    @Query("SELECT * FROM product WHERE shopId = :shopId")
    suspend fun allByShop(shopId: String): List<ProductEntity>

    @Query("DELETE FROM product WHERE id = :id")
    suspend fun delete(id: String)
}

@Dao
interface BarcodeDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(barcode: BarcodeEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(barcodes: List<BarcodeEntity>)

    @Query("SELECT * FROM barcode WHERE shopId = :shopId AND code = :code LIMIT 1")
    suspend fun byCode(shopId: String, code: String): BarcodeEntity?

    @Query("SELECT * FROM barcode WHERE productId = :productId")
    suspend fun byProduct(productId: String): List<BarcodeEntity>

    @Query("SELECT * FROM barcode WHERE shopId = :shopId")
    suspend fun allByShop(shopId: String): List<BarcodeEntity>

    @Query("DELETE FROM barcode WHERE productId = :productId")
    suspend fun deleteByProduct(productId: String)
}

@Dao
interface CartDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCart(cart: CartEntity)

    @Query("SELECT * FROM cart WHERE shopId = :shopId AND deviceId = :deviceId LIMIT 1")
    suspend fun cart(shopId: String, deviceId: String): CartEntity?

    @Query("SELECT * FROM cart_line WHERE cartId = :cartId ORDER BY addedAtUtc ASC")
    fun observeLines(cartId: String): Flow<List<CartLineEntity>>

    @Query("SELECT * FROM cart_line WHERE cartId = :cartId ORDER BY addedAtUtc ASC")
    suspend fun lines(cartId: String): List<CartLineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLine(line: CartLineEntity)

    @Query("UPDATE cart_line SET quantity = :quantity WHERE id = :lineId")
    suspend fun setQuantity(lineId: String, quantity: Int)

    @Query("UPDATE cart_line SET unitPriceVndSnapshot = :price, productNameSnapshot = :name WHERE id = :lineId")
    suspend fun updateSnapshot(lineId: String, price: Long, name: String)

    @Query("DELETE FROM cart_line WHERE id = :lineId")
    suspend fun deleteLine(lineId: String)

    @Query("DELETE FROM cart_line WHERE cartId = :cartId")
    suspend fun clearLines(cartId: String)

    @Query("UPDATE cart SET checkoutAttemptId = :attemptId, updatedAtUtc = :now WHERE id = :cartId")
    suspend fun setCheckoutAttempt(cartId: String, attemptId: String?, now: Long)

    @Query(
        "UPDATE cart SET reservedOrderCode = :orderCode, reservedCounterCode = :counterCode, " +
            "reservedDailySequence = :dailySequence, reservedBusinessDate = :businessDate, updatedAtUtc = :now WHERE id = :cartId",
    )
    suspend fun setReservation(cartId: String, orderCode: String?, counterCode: String?, dailySequence: Long?, businessDate: String?, now: Long)
}

@Dao
interface OrderDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertOrder(order: OrderEntity)

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertLines(lines: List<OrderLineEntity>)

    @Query("SELECT * FROM orders WHERE checkoutAttemptId = :attemptId LIMIT 1")
    suspend fun byCheckoutAttempt(attemptId: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun byId(id: String): OrderEntity?

    @Query("SELECT * FROM orders WHERE shopId = :shopId AND orderCode = :orderCode AND id != :excludeId LIMIT 1")
    suspend fun byOrderCode(shopId: String, orderCode: String, excludeId: String): OrderEntity?

    @Query("SELECT DISTINCT counterCode FROM orders WHERE shopId = :shopId")
    suspend fun counterCodes(shopId: String): List<String>

    @Query("SELECT * FROM order_line WHERE orderId = :orderId")
    suspend fun linesOf(orderId: String): List<OrderLineEntity>

    @Query("SELECT * FROM orders WHERE shopId = :shopId ORDER BY createdAtUtc DESC LIMIT :limit OFFSET :offset")
    suspend fun page(shopId: String, limit: Int, offset: Int): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE shopId = :shopId ORDER BY createdAtUtc DESC LIMIT :limit OFFSET :offset")
    fun observePage(shopId: String, limit: Int, offset: Int): Flow<List<OrderEntity>>

    @Query("SELECT COALESCE(SUM(totalVnd),0) FROM orders WHERE shopId = :shopId AND businessDate = :date AND status = 'paid'")
    suspend fun revenueOn(shopId: String, date: String): Long

    @Query("SELECT COUNT(*) FROM orders WHERE shopId = :shopId AND businessDate = :date AND status = 'paid'")
    suspend fun orderCountOn(shopId: String, date: String): Int

    @Query(
        "SELECT l.productNameSnapshot AS name, SUM(l.quantity) AS qty FROM order_line l " +
            "JOIN orders o ON o.id = l.orderId " +
            "WHERE o.shopId = :shopId AND o.businessDate = :date AND o.status = 'paid' " +
            "GROUP BY l.productNameSnapshot ORDER BY qty DESC LIMIT 1",
    )
    suspend fun topProductOn(shopId: String, date: String): TopProductRow?

    @Query("SELECT deviceId, COALESCE(SUM(totalVnd),0) AS revenue, COUNT(*) AS cnt FROM orders WHERE shopId = :shopId AND businessDate = :date AND status = 'paid' GROUP BY deviceId")
    suspend fun revenueByDevice(shopId: String, date: String): List<DeviceRevenueRow>

    @Query("UPDATE orders SET status = 'cancelled' WHERE id = :id")
    suspend fun markCancelled(id: String)

    @Query("UPDATE orders SET syncState = :state WHERE id = :id")
    suspend fun setSyncState(id: String, state: String)

    @Query("SELECT COUNT(*) FROM orders WHERE shopId = :shopId AND syncState = 'PENDING_SEND'")
    fun observePendingCount(shopId: String): Flow<Int>

    @Query("SELECT * FROM orders WHERE shopId = :shopId")
    suspend fun allByShop(shopId: String): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE shopId = :shopId AND businessDate >= :fromDate AND businessDate <= :toDate ORDER BY createdAtUtc ASC")
    suspend fun inBusinessDateRange(shopId: String, fromDate: String, toDate: String): List<OrderEntity>

    @Query("SELECT * FROM orders WHERE shopId = :shopId AND deviceId = :deviceId AND businessDate >= :fromDate AND businessDate <= :toDate ORDER BY createdAtUtc ASC")
    suspend fun inBusinessDateRangeForDevice(shopId: String, deviceId: String, fromDate: String, toDate: String): List<OrderEntity>

    @Query("SELECT COUNT(*) FROM orders WHERE shopId = :shopId")
    suspend fun countByShop(shopId: String): Int
}

data class DeviceRevenueRow(val deviceId: String, val revenue: Long, val cnt: Int)

data class TopProductRow(val name: String, val qty: Long)

@Dao
interface CancellationDao {
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(cancellation: CancellationEntity)

    @Query("SELECT * FROM cancellation WHERE orderId = :orderId LIMIT 1")
    suspend fun byOrder(orderId: String): CancellationEntity?

    @Query("SELECT * FROM cancellation")
    suspend fun all(): List<CancellationEntity>
}

@Dao
interface DeviceDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(device: DeviceEntity)

    @Query("SELECT * FROM device WHERE shopId = :shopId ORDER BY pairedAtUtc ASC")
    fun observeByShop(shopId: String): Flow<List<DeviceEntity>>

    @Query("SELECT * FROM device WHERE id = :id")
    suspend fun byId(id: String): DeviceEntity?

    @Query("UPDATE device SET revokedAtUtc = :now WHERE id = :id")
    suspend fun revoke(id: String, now: Long)

    @Query("UPDATE device SET lastSeenAtUtc = :now WHERE id = :id")
    suspend fun touch(id: String, now: Long)

    @Query("UPDATE device SET counterCode = :counterCode WHERE id = :id AND shopId = :shopId")
    suspend fun setCounterCode(id: String, shopId: String, counterCode: String)

    @Query("SELECT counterCode FROM device WHERE shopId = :shopId AND counterCode IS NOT NULL")
    suspend fun counterCodes(shopId: String): List<String>
}

@Dao
interface PaymentAccountDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(account: PaymentAccountEntity)

    @Query("SELECT * FROM payment_account WHERE shopId = :shopId LIMIT 1")
    suspend fun byShop(shopId: String): PaymentAccountEntity?

    @Query("SELECT * FROM payment_account WHERE shopId = :shopId LIMIT 1")
    fun observeByShop(shopId: String): Flow<PaymentAccountEntity?>

    @Query("DELETE FROM payment_account WHERE shopId = :shopId")
    suspend fun deleteByShop(shopId: String)

    @Query("SELECT * FROM payment_account")
    suspend fun all(): List<PaymentAccountEntity>
}

@Dao
interface OutboxDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: OutboxEntity)

    @Query("SELECT * FROM outbox WHERE ackedAtUtc IS NULL ORDER BY createdAtUtc ASC LIMIT 50")
    suspend fun pending(): List<OutboxEntity>

    @Query("UPDATE outbox SET ackedAtUtc = :now WHERE id = :id")
    suspend fun markAcked(id: String, now: Long)

    @Query("UPDATE outbox SET attemptCount = attemptCount + 1, lastAttemptAtUtc = :now WHERE id = :id")
    suspend fun recordAttempt(id: String, now: Long)

    @Query("SELECT COUNT(*) FROM outbox WHERE shopId = :shopId AND ackedAtUtc IS NULL")
    fun observePendingCount(shopId: String): Flow<Int>
}

@Dao
interface ProcessedEventDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(event: ProcessedEventEntity): Long

    @Query("SELECT * FROM processed_event WHERE eventId = :eventId LIMIT 1")
    suspend fun byId(eventId: String): ProcessedEventEntity?
}

@Dao
interface EntitlementDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entitlement: EntitlementEntity)

    @Query("SELECT * FROM entitlement WHERE id = 'pro' LIMIT 1")
    fun observePro(): Flow<EntitlementEntity?>

    @Query("SELECT * FROM entitlement WHERE id = 'pro' LIMIT 1")
    suspend fun pro(): EntitlementEntity?
}

@Dao
interface PrinterDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertProfile(profile: PrinterProfileEntity)

    @Query("SELECT * FROM printer_profile WHERE shopId = :shopId ORDER BY displayName ASC")
    fun observeProfiles(shopId: String): Flow<List<PrinterProfileEntity>>

    @Query("SELECT * FROM printer_profile WHERE id = :id")
    suspend fun profileById(id: String): PrinterProfileEntity?

    @Query("DELETE FROM printer_profile WHERE id = :id")
    suspend fun deleteProfile(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertJob(job: PrintJobEntity)

    @Update
    suspend fun updateJob(job: PrintJobEntity)

    @Query("SELECT * FROM print_job WHERE orderId = :orderId ORDER BY createdAtUtc DESC")
    fun observeJobs(orderId: String): Flow<List<PrintJobEntity>>

    @Query("SELECT * FROM print_job WHERE id = :id")
    suspend fun jobById(id: String): PrintJobEntity?
}

@Dao
interface WidgetDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(snapshot: WidgetSnapshotEntity)

    @Query("SELECT * FROM widget_snapshot WHERE shopId = :shopId")
    suspend fun byShop(shopId: String): WidgetSnapshotEntity?
}

@Dao
interface AppStateDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(state: AppStateEntity)

    @Query("SELECT value FROM app_state WHERE key = :key")
    suspend fun get(key: String): String?

    @Query("SELECT value FROM app_state WHERE key = :key")
    fun observe(key: String): Flow<String?>
}
