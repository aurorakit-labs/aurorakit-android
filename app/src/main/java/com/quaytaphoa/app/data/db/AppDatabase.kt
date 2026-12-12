package com.quaytaphoa.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Schema v3 (VietQR + mã đơn nhiều quầy + thông tin khách/shop). Future versions must add
 * sequential migrations in [Migrations] and bump [version]; never use destructive fallback.
 */
@Database(
    entities = [
        ShopEntity::class, ProductEntity::class, BarcodeEntity::class,
        CartEntity::class, CartLineEntity::class,
        OrderEntity::class, OrderLineEntity::class, CancellationEntity::class,
        DeviceEntity::class, OutboxEntity::class, ProcessedEventEntity::class,
        EntitlementEntity::class, PrinterProfileEntity::class, PrintJobEntity::class,
        WidgetSnapshotEntity::class, AppStateEntity::class, PaymentAccountEntity::class,
    ],
    version = 3,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun shopDao(): ShopDao
    abstract fun productDao(): ProductDao
    abstract fun barcodeDao(): BarcodeDao
    abstract fun cartDao(): CartDao
    abstract fun orderDao(): OrderDao
    abstract fun cancellationDao(): CancellationDao
    abstract fun deviceDao(): DeviceDao
    abstract fun outboxDao(): OutboxDao
    abstract fun processedEventDao(): ProcessedEventDao
    abstract fun entitlementDao(): EntitlementDao
    abstract fun printerDao(): PrinterDao
    abstract fun widgetDao(): WidgetDao
    abstract fun appStateDao(): AppStateDao
    abstract fun paymentAccountDao(): PaymentAccountDao
}
