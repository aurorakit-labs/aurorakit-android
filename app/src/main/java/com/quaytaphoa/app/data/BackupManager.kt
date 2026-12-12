package com.quaytaphoa.app.data

import androidx.room.withTransaction
import com.quaytaphoa.app.data.db.*
import com.quaytaphoa.app.domain.DomainError
import com.quaytaphoa.app.domain.DomainResult
import kotlinx.coroutines.flow.first
import org.json.JSONArray
import org.json.JSONObject

/** Backup format v1 (domain-v1 section 8). Excludes entitlement, device keys, invite codes. */
object BackupCodec {
    const val FORMAT_VERSION = 1

    data class Preview(
        val shopCount: Int,
        val productCount: Int,
        val orderCount: Int,
        val exportedAtUtc: Long,
    )

    fun validate(json: String): DomainResult<Pair<JSONObject, Preview>> {
        return try {
            val root = JSONObject(json)
            if (!root.has("formatVersion")) return DomainResult.Err(DomainError.BACKUP_INVALID)
            if (root.getInt("formatVersion") != FORMAT_VERSION) return DomainResult.Err(DomainError.BACKUP_INVALID)
            val data = root.getJSONObject("data")
            val preview = Preview(
                shopCount = data.optJSONArray("shops")?.length() ?: 0,
                productCount = data.optJSONArray("products")?.length() ?: 0,
                orderCount = data.optJSONArray("orders")?.length() ?: 0,
                exportedAtUtc = root.optLong("exportedAtUtc", 0),
            )
            // Structural spot-checks: required arrays must exist.
            listOf("shops", "products", "barcodes", "orders", "orderLines", "cancellations", "printerProfiles")
                .forEach { if (!data.has(it)) return DomainResult.Err(DomainError.BACKUP_INVALID) }
            DomainResult.Ok(root to preview)
        } catch (e: Exception) {
            DomainResult.Err(DomainError.BACKUP_INVALID)
        }
    }
}

class BackupManager(private val db: AppDatabase) {

    suspend fun exportJson(): String {
        val data = JSONObject()
        data.put("shops", JSONArray().apply {
            db.shopDao().all().forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id); put("name", s.name); put("timezone", s.timezone)
                    put("catalogRevision", s.catalogRevision); put("createdAtUtc", s.createdAtUtc); put("updatedAtUtc", s.updatedAtUtc)
                    s.address?.let { put("address", it) }
                    s.phone?.let { put("phone", it) }
                })
            }
        })
        val shops = db.shopDao().all()
        data.put("products", JSONArray().apply {
            shops.forEach { shop ->
                db.productDao().allByShop(shop.id).forEach { p ->
                    put(JSONObject().apply {
                        put("id", p.id); put("shopId", p.shopId); put("name", p.name); put("priceVnd", p.priceVnd)
                        p.productDescription?.let { put("productDescription", it) }
                        put("isHidden", p.isHidden); put("revision", p.revision)
                        put("createdAtUtc", p.createdAtUtc); put("updatedAtUtc", p.updatedAtUtc)
                    })
                }
            }
        })
        data.put("barcodes", JSONArray().apply {
            shops.forEach { shop ->
                db.barcodeDao().allByShop(shop.id).forEach { b ->
                    put(JSONObject().apply {
                        put("id", b.id); put("shopId", b.shopId); put("productId", b.productId); put("code", b.code)
                    })
                }
            }
        })
        data.put("orders", JSONArray().apply {
            shops.forEach { shop ->
                db.orderDao().allByShop(shop.id).forEach { o ->
                    put(JSONObject().apply {
                        put("id", o.id); put("shopId", o.shopId); put("deviceId", o.deviceId)
                        put("receiptNumber", o.receiptNumber); put("status", o.status)
                        put("subtotalVnd", o.subtotalVnd); put("discountVnd", o.discountVnd); put("totalVnd", o.totalVnd)
                        put("paymentMethod", o.paymentMethod)
                        o.cashReceivedVnd?.let { put("cashReceivedVnd", it) }
                        o.changeVnd?.let { put("changeVnd", it) }
                        put("checkoutAttemptId", o.checkoutAttemptId); put("createdAtUtc", o.createdAtUtc)
                        put("businessDate", o.businessDate); put("syncState", o.syncState)
                        put("orderCode", o.orderCode); put("counterCode", o.counterCode); put("dailySequence", o.dailySequence)
                        o.customerName?.let { put("customerName", it) }
                        o.customerPhone?.let { put("customerPhone", it) }
                        o.customerNote?.let { put("customerNote", it) }
                        o.paymentReference?.let { put("paymentReference", it) }
                        o.vietQrPayload?.let { put("vietQrPayload", it) }
                        o.paymentBankName?.let { put("paymentBankName", it) }
                        o.paymentAccountName?.let { put("paymentAccountName", it) }
                        o.paymentAccountLast4?.let { put("paymentAccountLast4", it) }
                    })
                }
            }
        })
        data.put("orderLines", JSONArray().apply {
            shops.forEach { shop ->
                db.orderDao().allByShop(shop.id).forEach { o ->
                    db.orderDao().linesOf(o.id).forEach { l ->
                        put(JSONObject().apply {
                            put("id", l.id); put("orderId", l.orderId)
                            l.productId?.let { put("productId", it) }
                            put("productNameSnapshot", l.productNameSnapshot)
                            l.barcodeSnapshot?.let { put("barcodeSnapshot", it) }
                            put("unitPriceVnd", l.unitPriceVnd); put("quantity", l.quantity); put("lineTotalVnd", l.lineTotalVnd)
                        })
                    }
                }
            }
        })
        data.put("cancellations", JSONArray().apply {
            db.cancellationDao().all().forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id); put("orderId", c.orderId); put("reason", c.reason)
                    put("actorDeviceId", c.actorDeviceId); put("actorRole", c.actorRole); put("createdAtUtc", c.createdAtUtc)
                })
            }
        })
        val printers = JSONArray()
        shops.forEach { shop ->
            db.printerDao().observeProfiles(shop.id).first().forEach { p ->
                printers.put(JSONObject().apply {
                    put("id", p.id); put("shopId", p.shopId); put("displayName", p.displayName)
                    put("paperWidthMm", p.paperWidthMm); put("transport", p.transport); put("address", p.address)
                    put("modelName", p.modelName); put("useBitmapFallback", p.useBitmapFallback); put("autoPrint", p.autoPrint)
                    put("isEmulator", p.isEmulator)
                })
            }
        }
        data.put("printerProfiles", printers)
        data.put("paymentAccounts", JSONArray().apply {
            db.paymentAccountDao().all().forEach { a ->
                put(JSONObject().apply {
                    put("shopId", a.shopId); put("bankBin", a.bankBin); put("bankName", a.bankName)
                    put("accountNumber", a.accountNumber); put("accountName", a.accountName)
                    put("enabled", a.enabled); put("updatedAtUtc", a.updatedAtUtc)
                })
            }
        })

        return JSONObject().apply {
            put("formatVersion", BackupCodec.FORMAT_VERSION)
            put("exportedAtUtc", System.currentTimeMillis())
            put("appPlatform", "android")
            put("data", data)
        }.toString(2)
    }

    /** Apply a validated backup in one transaction. Caller must have created a safety snapshot first. */
    suspend fun restore(root: JSONObject): DomainResult<Unit> {
        return try {
            val data = root.getJSONObject("data")
            db.withTransaction {
                val shops = data.getJSONArray("shops")
                for (i in 0 until shops.length()) {
                    val s = shops.getJSONObject(i)
                    db.shopDao().upsert(
                        ShopEntity(s.getString("id"), s.getString("name"), s.optString("timezone", "Asia/Ho_Chi_Minh"),
                            s.optLong("catalogRevision", 1), s.getLong("createdAtUtc"), s.getLong("updatedAtUtc"),
                            s.optString("address").takeIf { it.isNotEmpty() },
                            s.optString("phone").takeIf { it.isNotEmpty() }),
                    )
                }
                val products = data.getJSONArray("products")
                for (i in 0 until products.length()) {
                    val p = products.getJSONObject(i)
                    db.productDao().upsert(
                        ProductEntity(p.getString("id"), p.getString("shopId"), p.getString("name"), p.getLong("priceVnd"),
                            p.optString("productDescription").takeIf { it.isNotEmpty() },
                            p.optBoolean("isHidden", false), p.optLong("revision", 1), p.getLong("createdAtUtc"), p.getLong("updatedAtUtc")),
                    )
                }
                val barcodes = data.getJSONArray("barcodes")
                for (i in 0 until barcodes.length()) {
                    val b = barcodes.getJSONObject(i)
                    runCatching {
                        db.barcodeDao().insert(BarcodeEntity(b.getString("id"), b.getString("shopId"), b.getString("productId"), b.getString("code")))
                    }
                }
                val orders = data.getJSONArray("orders")
                for (i in 0 until orders.length()) {
                    val o = orders.getJSONObject(i)
                    runCatching {
                        val businessDate = o.getString("businessDate")
                        val deviceId = o.getString("deviceId")
                        val legacyReceipt = o.getString("receiptNumber")
                        val counterCode = o.optString("counterCode").takeIf { it.isNotEmpty() }
                            ?: com.quaytaphoa.app.domain.OrderCode.fallbackCounterCode(deviceId)
                        val dailySequence = if (o.has("dailySequence")) o.getLong("dailySequence")
                        else legacyReceipt.substringAfterLast("-").toLongOrNull() ?: 1
                        val orderCode = o.optString("orderCode").takeIf { it.isNotEmpty() }
                            ?: if (legacyReceipt.startsWith("HD-")) legacyReceipt
                            else com.quaytaphoa.app.domain.OrderCode.make(businessDate, counterCode, dailySequence)
                        db.orderDao().insertOrder(
                            OrderEntity(
                                o.getString("id"), o.getString("shopId"), deviceId, orderCode,
                                o.getString("status"), o.getLong("subtotalVnd"), o.getLong("discountVnd"), o.getLong("totalVnd"),
                                o.getString("paymentMethod"),
                                if (o.has("cashReceivedVnd")) o.getLong("cashReceivedVnd") else null,
                                if (o.has("changeVnd")) o.getLong("changeVnd") else null,
                                o.getString("checkoutAttemptId"), o.getLong("createdAtUtc"), businessDate,
                                o.optString("syncState", "LOCAL_ONLY"),
                                orderCode = orderCode,
                                counterCode = counterCode,
                                dailySequence = dailySequence,
                                customerName = o.optString("customerName").takeIf { it.isNotEmpty() },
                                customerPhone = o.optString("customerPhone").takeIf { it.isNotEmpty() },
                                customerNote = o.optString("customerNote").takeIf { it.isNotEmpty() },
                                paymentReference = o.optString("paymentReference").takeIf { it.isNotEmpty() },
                                vietQrPayload = o.optString("vietQrPayload").takeIf { it.isNotEmpty() },
                                paymentBankName = o.optString("paymentBankName").takeIf { it.isNotEmpty() },
                                paymentAccountName = o.optString("paymentAccountName").takeIf { it.isNotEmpty() },
                                paymentAccountLast4 = o.optString("paymentAccountLast4").takeIf { it.isNotEmpty() },
                            ),
                        )
                        val seqKey = "order_seq:${o.getString("shopId")}:$deviceId:$businessDate"
                        val currentSeq = db.appStateDao().get(seqKey)?.toLongOrNull() ?: 0L
                        if (dailySequence > currentSeq) {
                            db.appStateDao().put(AppStateEntity(seqKey, dailySequence.toString()))
                        }
                    }
                }
                val lines = data.getJSONArray("orderLines")
                for (i in 0 until lines.length()) {
                    val l = lines.getJSONObject(i)
                    runCatching {
                        db.orderDao().insertLines(listOf(
                            OrderLineEntity(l.getString("id"), l.getString("orderId"),
                                if (l.has("productId")) l.getString("productId") else null,
                                l.getString("productNameSnapshot"),
                                if (l.has("barcodeSnapshot")) l.getString("barcodeSnapshot") else null,
                                l.getLong("unitPriceVnd"), l.getInt("quantity"), l.getLong("lineTotalVnd")),
                        ))
                    }
                }
                val cancellations = data.getJSONArray("cancellations")
                for (i in 0 until cancellations.length()) {
                    val c = cancellations.getJSONObject(i)
                    runCatching {
                        db.cancellationDao().insert(
                            CancellationEntity(c.getString("id"), c.getString("orderId"), c.getString("reason"),
                                c.getString("actorDeviceId"), c.getString("actorRole"), c.getLong("createdAtUtc")),
                        )
                    }
                }
                val printers = data.getJSONArray("printerProfiles")
                for (i in 0 until printers.length()) {
                    val p = printers.getJSONObject(i)
                    db.printerDao().upsertProfile(
                        PrinterProfileEntity(p.getString("id"), p.getString("shopId"), p.getString("displayName"),
                            p.getInt("paperWidthMm"), p.getString("transport"), p.getString("address"),
                            p.optString("modelName", ""), p.optBoolean("useBitmapFallback", true), p.optBoolean("autoPrint", false),
                            p.optBoolean("isEmulator", false)),
                    )
                }
                val paymentAccounts = data.optJSONArray("paymentAccounts")
                if (paymentAccounts != null) {
                    for (i in 0 until paymentAccounts.length()) {
                        val a = paymentAccounts.getJSONObject(i)
                        runCatching {
                            db.paymentAccountDao().upsert(
                                PaymentAccountEntity(
                                    a.getString("shopId"), a.getString("bankBin"), a.getString("bankName"),
                                    a.getString("accountNumber"), a.getString("accountName"),
                                    a.optBoolean("enabled", true), a.optLong("updatedAtUtc", System.currentTimeMillis()),
                                ),
                            )
                        }
                    }
                }
            }
            DomainResult.Ok(Unit)
        } catch (e: Exception) {
            DomainResult.Err(DomainError.BACKUP_INVALID)
        }
    }
}
