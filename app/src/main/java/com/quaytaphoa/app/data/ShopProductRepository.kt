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
        if (!isPro && db.shopDao().count() >= 1) return DomainResult.Err(DomainError.PRO_REQUIRED)
        val now = System.currentTimeMillis()
        val shop = ShopEntity(UUID.randomUUID().toString(), trimmed, timezone, 1, now, now)
        db.shopDao().upsert(shop)
        return DomainResult.Ok(shop.toDomain())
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
}
