package com.quaytaphoa.app.data.db

import androidx.room.Database
import androidx.room.RoomDatabase

/**
 * Schema v2 (thêm product.productDescription). Future versions must add sequential migrations in
 * [Migrations] and bump [version]; never use destructive fallback in release.
 */
@Database(
    entities = [
        ShopEntity::class, ProductEntity::class, BarcodeEntity::class,
        CartEntity::class, CartLineEntity::class,
        OrderEntity::class, OrderLineEntity::class, CancellationEntity::class,
        DeviceEntity::class, OutboxEntity::class, ProcessedEventEntity::class,
        EntitlementEntity::class, PrinterProfileEntity::class, PrintJobEntity::class,
        WidgetSnapshotEntity::class, AppStateEntity::class,
    ],
    version = 2,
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
}
