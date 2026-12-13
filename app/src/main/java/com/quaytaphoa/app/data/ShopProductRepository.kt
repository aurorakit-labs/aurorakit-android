package com.quaytaphoa.app.data

import androidx.room.withTransaction
import com.quaytaphoa.app.data.db.*
import com.quaytaphoa.app.domain.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID

class ShopRepository(private val db: AppDatabase) {
    fun observeShops(): Flow<List<ShopEntity>> = db.shopDao().observeAll()
    suspend fun shops(): List<Shop> = db.shopDao().all().map { it.toDomain() }
    suspend fun shop(id: String): Shop? = db.shopDao().byId(id)?.toDomain()
    suspend fun shopCount(): Int = db.shopDao().count()

    suspend fun createShop(name: String, timezone: String = DEFAULT_TIMEZONE, isPro: Boolean): DomainResult<Shop> {
        val trimmed = name.trim()
        if (trimmed.isEmpty()) return DomainResult.Err(DomainError.INVALID_NAME)
        return try {
            if (!isPro && db.shopDao().count() >= 1) return DomainResult.Err(DomainError.PRO_REQUIRED)
            val now = System.currentTimeMillis()
            val shop = ShopEntity(UUID.randomUUID().toString(), trimmed, timezone, 1, now, now)
            db.shopDao().upsert(shop)
            DomainResult.Ok(shop.toDomain())
        } catch (e: Exception) {
            android.util.Log.e("QuayTapHoa", "createShop failed", e)
            DomainResult.Err(DomainError.STORAGE_ERROR)
        }
    }

    suspend fun renameShop(id: String, name: String): DomainResult<Unit> {
        val existing = db.shopDao().byId(id) ?: return DomainResult.Err(DomainError.SHOP_NOT_FOUND)
        if (name.trim().isEmpty()) return DomainResult.Err(DomainError.INVALID_NAME)
        db.shopDao().upsert(existing.copy(name = name.trim(), updatedAtUtc = System.currentTimeMillis()))
        return DomainResult.Ok(Unit)
    }

    suspend fun bumpCatalogRevision(shopId: String): Long {
        val shop = db.shopDao().byId(shopId) ?: return 1
        val next = shop.catalogRevision + 1
        db.shopDao().setCatalogRevision(shopId, next, System.currentTimeMillis())
        return next
    }

    suspend fun updateShopProfile(id: String, name: String, address: String?, phone: String?): DomainResult<Unit> {
        val existing = db.shopDao().byId(id) ?: return DomainResult.Err(DomainError.SHOP_NOT_FOUND)
        if (name.trim().isEmpty()) return DomainResult.Err(DomainError.INVALID_NAME)
        db.shopDao().upsert(
            existing.copy(
                name = name.trim(),
                address = CustomerInfoValidator.normalizedNote(address),
                phone = CustomerInfoValidator.normalizedNote(phone),
                updatedAtUtc = System.currentTimeMillis(),
            ),
        )
        return DomainResult.Ok(Unit)
    }

    // MARK: Tài khoản nhận VietQR

    suspend fun paymentAccount(shopId: String): PaymentAccountConfig? =
        db.paymentAccountDao().byShop(shopId)?.toDomain()

    fun observePaymentAccount(shopId: String): Flow<PaymentAccountConfig?> =
        db.paymentAccountDao().observeByShop(shopId).map { it?.toDomain() }

    suspend fun savePaymentAccount(config: PaymentAccountConfig): DomainResult<Unit> {
        val normalized = config.normalized.copy(updatedAtUtc = System.currentTimeMillis())
        normalized.validate()?.let { return DomainResult.Err(it) }
        db.paymentAccountDao().upsert(normalized.toEntity())
        return DomainResult.Ok(Unit)
    }

    suspend fun deletePaymentAccount(shopId: String) {
        db.paymentAccountDao().deleteByShop(shopId)
    }

    /** Áp thông tin đồng bộ từ máy chủ (hồ sơ shop + tài khoản VietQR) cho thiết bị nhân viên. */
    suspend fun applyShopSyncInfo(
        shopId: String,
        profileName: String?,
        profileTimezone: String?,
        profileAddress: String?,
        profilePhone: String?,
        paymentAccount: PaymentAccountConfig?,
        includesPaymentAccount: Boolean,
    ) {
        val existing = db.shopDao().byId(shopId)
        if (existing != null && profileName != null) {
            db.shopDao().upsert(
                existing.copy(
                    name = profileName,
                    timezone = profileTimezone ?: existing.timezone,
                    address = profileAddress,
                    phone = profilePhone,
                    updatedAtUtc = System.currentTimeMillis(),
                ),
            )
        }
        if (includesPaymentAccount) {
            if (paymentAccount != null) {
                val normalized = paymentAccount.normalized.copy(shopId = shopId)
                if (normalized.validate() == null) {
                    db.paymentAccountDao().upsert(normalized.toEntity())
                }
            } else {
                db.paymentAccountDao().deleteByShop(shopId)
            }
        }
    }

    /** Cấp mã quầy ổn định cho thiết bị nhân viên. Q01 dành cho chủ quầy; không tái sử dụng. */
    suspend fun assignCounterCode(shopId: String, deviceId: String): String {
        val existing = db.deviceDao().byId(deviceId)
        if (existing != null && existing.shopId == shopId && !existing.counterCode.isNullOrEmpty()) {
            return OrderCode.normalizedCounterCode(existing.counterCode)
        }
        var maxNumber = 1
        for (code in db.deviceDao().counterCodes(shopId)) {
            maxNumber = maxOf(maxNumber, OrderCode.counterNumber(code))
        }
        for (code in db.orderDao().counterCodes(shopId)) {
            maxNumber = maxOf(maxNumber, OrderCode.counterNumber(code))
        }
        val assigned = OrderCode.normalizedCounterCode("Q${maxNumber + 1}")
        db.deviceDao().setCounterCode(deviceId, shopId, assigned)
        return assigned
    }

    /** Mã quầy của thiết bị này trong shop: chủ quầy Q01, nhân viên theo mã máy chủ cấp. */
    suspend fun counterCodeFor(shopId: String, deviceId: String, isStaff: Boolean): String {
        val stored = db.appStateDao().get("counter_code:$shopId")
        if (!stored.isNullOrEmpty()) return OrderCode.normalizedCounterCode(stored)
        if (!isStaff) {
            db.appStateDao().put(AppStateEntity("counter_code:$shopId", "Q01"))
            return "Q01"
        }
        return OrderCode.fallbackCounterCode(deviceId)
    }

    suspend fun storeCounterCode(shopId: String, counterCode: String) {
        db.appStateDao().put(AppStateEntity("counter_code:$shopId", OrderCode.normalizedCounterCode(counterCode)))
    }
}

class ProductRepository(private val db: AppDatabase, private val shops: ShopRepository) {

    fun observeProducts(shopId: String): Flow<List<Product>> =
        db.productDao().observeByShop(shopId).map { products ->
            products.map { p -> p.toDomain(db.barcodeDao().byProduct(p.id).map { it.code }) }
        }

    suspend fun products(shopId: String): List<Product> =
        db.productDao().allByShop(shopId).map { it.toDomain(db.barcodeDao().byProduct(it.id).map { b -> b.code }) }

    suspend fun search(shopId: String, query: String): List<Product> {
        val q = query.trim()
        val rows = if (q.isEmpty()) db.productDao().visible(shopId)
        else db.productDao().searchVisible(shopId, q.replace("%", "\\%").replace("_", "\\_"))
        // Also match by exact barcode so typing a code finds the product.
        val byBarcode = if (q.isNotEmpty()) db.barcodeDao().byCode(shopId, q)?.let { db.productDao().byId(it.productId) } else null
        val merged = (listOfNotNull(byBarcode) + rows).distinctBy { it.id }.filter { !it.isHidden }
        return merged.map { it.toDomain(db.barcodeDao().byProduct(it.id).map { b -> b.code }) }
    }

    suspend fun findByBarcode(shopId: String, code: String): Product? {
        val barcode = db.barcodeDao().byCode(shopId, code.trim()) ?: return null
        val product = db.productDao().byId(barcode.productId) ?: return null
        if (product.isHidden) return null
        return product.toDomain(listOf(barcode.code))
    }

    suspend fun product(id: String): Product? =
        db.productDao().byId(id)?.toDomain(db.barcodeDao().byProduct(id).map { it.code })

    suspend fun createProduct(
        shopId: String,
        name: String,
        priceVnd: Long,
        barcode: String?,
        role: Role,
        productDescription: String? = null,
    ): DomainResult<Product> {
        if (name.trim().isEmpty()) return DomainResult.Err(DomainError.INVALID_NAME)
        if (priceVnd < 0) return DomainResult.Err(DomainError.INVALID_PRICE)
        val code = barcode?.trim()?.takeIf { it.isNotEmpty() }
        if (code != null && db.barcodeDao().byCode(shopId, code) != null) {
            return DomainResult.Err(DomainError.DUPLICATE_BARCODE)
        }
        val now = System.currentTimeMillis()
        val revision = shops.bumpCatalogRevision(shopId)
        val entity = ProductEntity(UUID.randomUUID().toString(), shopId, name.trim(), priceVnd,
            productDescription?.trim()?.takeIf { it.isNotEmpty() }, false, revision, now, now)
        return try {
            db.withTransaction {
                db.productDao().upsert(entity)
                if (code != null) {
                    db.barcodeDao().insert(BarcodeEntity(UUID.randomUUID().toString(), shopId, entity.id, code))
                }
            }
            DomainResult.Ok(entity.toDomain(listOfNotNull(code)))
        } catch (e: Exception) {
            DomainResult.Err(DomainError.DUPLICATE_BARCODE)
        }
    }

    suspend fun updateProduct(
        productId: String,
        name: String,
        priceVnd: Long,
        barcode: String?,
        isHidden: Boolean,
        productDescription: String? = null,
    ): DomainResult<Product> {
        val existing = db.productDao().byId(productId) ?: return DomainResult.Err(DomainError.PRODUCT_NOT_FOUND)
        if (name.trim().isEmpty()) return DomainResult.Err(DomainError.INVALID_NAME)
        if (priceVnd < 0) return DomainResult.Err(DomainError.INVALID_PRICE)
        val code = barcode?.trim()?.takeIf { it.isNotEmpty() }
        if (code != null) {
            val clash = db.barcodeDao().byCode(existing.shopId, code)
            if (clash != null && clash.productId != productId) return DomainResult.Err(DomainError.DUPLICATE_BARCODE)
        }
        val now = System.currentTimeMillis()
        val revision = shops.bumpCatalogRevision(existing.shopId)
        val updated = existing.copy(
            name = name.trim(), priceVnd = priceVnd, isHidden = isHidden,
            productDescription = productDescription?.trim()?.takeIf { it.isNotEmpty() },
            revision = revision, updatedAtUtc = now,
        )
        return try {
            db.withTransaction {
                db.productDao().upsert(updated)
                db.barcodeDao().deleteByProduct(productId)
                if (code != null) {
                    db.barcodeDao().insert(BarcodeEntity(UUID.randomUUID().toString(), existing.shopId, productId, code))
                }
            }
            DomainResult.Ok(updated.toDomain(listOfNotNull(code)))
        } catch (e: Exception) {
            DomainResult.Err(DomainError.DUPLICATE_BARCODE)
        }
    }

    suspend fun seedDemo(shopId: String) {
        if (db.productDao().allByShop(shopId).isNotEmpty()) return
        for (demo in DemoFixtures.products) {
            createProduct(shopId, demo.name, demo.priceVnd, demo.barcode, Role.OWNER)
        }
    }

    /**
     * Nhập sản phẩm theo lô (domain-v1 §20) trong một transaction:
     * thêm mới, cập nhật theo mã vạch khi [updateExisting], còn lại bỏ qua kèm lý do.
     */
    suspend fun importProducts(shopId: String, rows: List<ImportRow>, updateExisting: Boolean): ImportReport {
        val existingByBarcode = db.barcodeDao().allByShop(shopId).associate { it.code to it.productId }
        val plan = ProductImportPlanner.plan(rows, existingByBarcode, updateExisting)
        if (plan.toCreate.isEmpty() && plan.toUpdate.isEmpty()) {
            return ImportReport(added = 0, updated = 0, skipped = plan.skipped)
        }
        val now = System.currentTimeMillis()
        val revision = shops.bumpCatalogRevision(shopId)
        db.withTransaction {
            for (row in plan.toCreate) {
                val entity = ProductEntity(
                    UUID.randomUUID().toString(), shopId, row.name, row.priceVnd,
                    row.description, false, revision, now, now,
                )
                db.productDao().upsert(entity)
                if (row.barcode != null) {
                    db.barcodeDao().insert(BarcodeEntity(UUID.randomUUID().toString(), shopId, entity.id, row.barcode))
                }
            }
            for ((row, productId) in plan.toUpdate) {
                val existing = db.productDao().byId(productId) ?: continue
                db.productDao().upsert(
                    existing.copy(
                        name = row.name,
                        priceVnd = row.priceVnd,
                        // Mô tả nhập trống thì giữ mô tả cũ; sản phẩm đang ẩn được hiện lại khi cập nhật.
                        productDescription = row.description ?: existing.productDescription,
                        isHidden = false,
                        revision = revision,
                        updatedAtUtc = now,
                    ),
                )
            }
        }
        return ImportReport(added = plan.toCreate.size, updated = plan.toUpdate.size, skipped = plan.skipped)
    }
}
