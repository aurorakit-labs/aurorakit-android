package com.quaytaphoa.app.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "shop")
data class ShopEntity(
    @PrimaryKey val id: String,
    val name: String,
    val timezone: String,
    val catalogRevision: Long,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val address: String? = null,
    val phone: String? = null,
)

@Entity(
    tableName = "product",
    foreignKeys = [ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("shopId")],
)
data class ProductEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val name: String,
    val priceVnd: Long,
    val productDescription: String? = null,
    val isHidden: Boolean,
    val revision: Long,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "barcode",
    foreignKeys = [
        ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(entity = ProductEntity::class, parentColumns = ["id"], childColumns = ["productId"], onDelete = ForeignKey.CASCADE),
    ],
    indices = [Index(value = ["shopId", "code"], unique = true), Index("productId")],
)
data class BarcodeEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val productId: String,
    val code: String,
)

@Entity(tableName = "cart", indices = [Index(value = ["shopId", "deviceId"], unique = true)])
data class CartEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val deviceId: String,
    val checkoutAttemptId: String?,
    val updatedAtUtc: Long,
    /** Mã đơn giữ trước để hiển thị/in VietQR; giỏ đổi thì xóa, số đã cấp không tái sử dụng. */
    val reservedOrderCode: String? = null,
    val reservedCounterCode: String? = null,
    val reservedDailySequence: Long? = null,
    val reservedBusinessDate: String? = null,
)

@Entity(
    tableName = "cart_line",
    foreignKeys = [ForeignKey(entity = CartEntity::class, parentColumns = ["id"], childColumns = ["cartId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("cartId"), Index(value = ["cartId", "productId"], unique = true)],
)
data class CartLineEntity(
    @PrimaryKey val id: String,
    val cartId: String,
    val productId: String,
    val productNameSnapshot: String,
    val barcodeSnapshot: String?,
    val unitPriceVndSnapshot: Long,
    val quantity: Int,
    val addedAtUtc: Long,
)

@Entity(
    tableName = "orders",
    indices = [
        Index(value = ["shopId", "businessDate", "status"]),
        Index(value = ["checkoutAttemptId"], unique = true),
        Index(value = ["shopId", "orderCode"], unique = true),
        Index(value = ["shopId", "deviceId", "businessDate", "dailySequence"], unique = true),
        Index("shopId"),
    ],
)
data class OrderEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val deviceId: String,
    val receiptNumber: String,
    val status: String, // paid | cancelled
    val subtotalVnd: Long,
    val discountVnd: Long,
    val totalVnd: Long,
    val paymentMethod: String, // cash | transfer | vietqr
    val cashReceivedVnd: Long?,
    val changeVnd: Long?,
    val checkoutAttemptId: String,
    val createdAtUtc: Long,
    val businessDate: String,
    val syncState: String, // LOCAL_ONLY | PENDING_SEND | ACKED
    @ColumnInfo(defaultValue = "''") val orderCode: String = "",
    @ColumnInfo(defaultValue = "'Q01'") val counterCode: String = "Q01",
    @ColumnInfo(defaultValue = "0") val dailySequence: Long = 0,
    val customerName: String? = null,
    val customerPhone: String? = null,
    val customerNote: String? = null,
    val paymentReference: String? = null,
    val vietQrPayload: String? = null,
    val paymentBankName: String? = null,
    val paymentAccountName: String? = null,
    val paymentAccountLast4: String? = null,
)

@Entity(
    tableName = "order_line",
    foreignKeys = [ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["orderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("orderId")],
)
data class OrderLineEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val productId: String?,
    val productNameSnapshot: String,
    val barcodeSnapshot: String?,
    val unitPriceVnd: Long,
    val quantity: Int,
    val lineTotalVnd: Long,
)

@Entity(
    tableName = "cancellation",
    foreignKeys = [ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["orderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index(value = ["orderId"], unique = true)],
)
data class CancellationEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val reason: String,
    val actorDeviceId: String,
    val actorRole: String,
    val createdAtUtc: Long,
)

@Entity(tableName = "device", indices = [Index("shopId")])
data class DeviceEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val displayName: String,
    val role: String,
    val publicKeyFingerprint: String,
    val pairedAtUtc: Long,
    val revokedAtUtc: Long?,
    val lastSeenAtUtc: Long,
    val counterCode: String? = null,
)

@Entity(tableName = "outbox", indices = [Index("shopId"), Index("ackedAtUtc")])
data class OutboxEntity(
    @PrimaryKey val id: String, // eventId
    val shopId: String,
    val deviceId: String,
    val type: String,
    val payloadJson: String,
    val createdAtUtc: Long,
    val attemptCount: Int,
    val lastAttemptAtUtc: Long?,
    val ackedAtUtc: Long?,
)

@Entity(tableName = "processed_event")
data class ProcessedEventEntity(
    @PrimaryKey val eventId: String,
    val orderId: String?,
    val processedAtUtc: Long,
)

@Entity(tableName = "entitlement")
data class EntitlementEntity(
    @PrimaryKey val id: String,
    val platform: String,
    val productId: String,
    val isPro: Boolean,
    val source: String,
    val updatedAtUtc: Long,
)

@Entity(tableName = "printer_profile", indices = [Index("shopId")])
data class PrinterProfileEntity(
    @PrimaryKey val id: String,
    val shopId: String,
    val displayName: String,
    val paperWidthMm: Int,
    val transport: String,
    val address: String,
    val modelName: String,
    val useBitmapFallback: Boolean,
    val autoPrint: Boolean,
    @ColumnInfo(defaultValue = "0") val isEmulator: Boolean = false,
)

@Entity(
    tableName = "payment_account",
    foreignKeys = [ForeignKey(entity = ShopEntity::class, parentColumns = ["id"], childColumns = ["shopId"], onDelete = ForeignKey.CASCADE)],
)
data class PaymentAccountEntity(
    @PrimaryKey val shopId: String,
    val bankBin: String,
    val bankName: String,
    val accountNumber: String,
    val accountName: String,
    val enabled: Boolean,
    val updatedAtUtc: Long,
)

@Entity(
    tableName = "print_job",
    foreignKeys = [ForeignKey(entity = OrderEntity::class, parentColumns = ["id"], childColumns = ["orderId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("orderId")],
)
data class PrintJobEntity(
    @PrimaryKey val id: String,
    val orderId: String,
    val printerProfileId: String?,
    val status: String,
    val createdAtUtc: Long,
    val updatedAtUtc: Long,
    val errorCode: String?,
)

@Entity(tableName = "widget_snapshot")
data class WidgetSnapshotEntity(
    @PrimaryKey val shopId: String,
    val businessDate: String,
    val revenueVnd: Long,
    val orderCount: Int,
    val updatedAtUtc: Long,
)

@Entity(tableName = "app_state")
data class AppStateEntity(
    @PrimaryKey val key: String,
    val value: String,
)
