package com.quaytaphoa.app.platform.lan

import com.quaytaphoa.app.domain.Order
import com.quaytaphoa.app.domain.OrderLine
import com.quaytaphoa.app.domain.OrderStatus
import com.quaytaphoa.app.domain.PaymentAccountConfig
import com.quaytaphoa.app.domain.PaymentMethod
import com.quaytaphoa.app.domain.Product
import com.quaytaphoa.app.domain.Shop
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Payload builders/parsers for lan-v1 message types. Never log payloads (may contain invoice data). */
object LanPayloads {

    fun orderToJson(order: Order): JSONObject = JSONObject().apply {
        put("id", order.id); put("shopId", order.shopId); put("deviceId", order.deviceId)
        put("receiptNumber", order.displayOrderCode)
        put("orderCode", order.displayOrderCode)
        put("counterCode", order.counterCode)
        put("dailySequence", order.dailySequence)
        put("status", if (order.status == OrderStatus.CANCELLED) "cancelled" else "paid")
        put("subtotalVnd", order.subtotalVnd); put("discountVnd", order.discountVnd); put("totalVnd", order.totalVnd)
        put("paymentMethod", when (order.paymentMethod) {
            PaymentMethod.CASH -> "cash"
            PaymentMethod.TRANSFER -> "transfer"
            PaymentMethod.VIETQR -> "vietqr"
        })
        order.cashReceivedVnd?.let { put("cashReceivedVnd", it) }
        order.changeVnd?.let { put("changeVnd", it) }
        order.customerName?.let { put("customerName", it) }
        order.customerPhone?.let { put("customerPhone", it) }
        order.customerNote?.let { put("customerNote", it) }
        order.paymentReference?.let { put("paymentReference", it) }
        order.vietQrPayload?.let { put("vietQrPayload", it) }
        order.paymentBankName?.let { put("paymentBankName", it) }
        order.paymentAccountName?.let { put("paymentAccountName", it) }
        order.paymentAccountLast4?.let { put("paymentAccountLast4", it) }
        put("checkoutAttemptId", order.checkoutAttemptId)
        put("createdAtUtc", order.createdAtUtc); put("businessDate", order.businessDate)
        order.cancellationReason?.let { put("cancellationReason", it) }
        put("lines", JSONArray().apply {
            order.lines.forEach { line ->
                put(JSONObject().apply {
                    put("id", line.id)
                    line.productId?.let { put("productId", it) }
                    put("productNameSnapshot", line.productNameSnapshot)
                    line.barcodeSnapshot?.let { put("barcodeSnapshot", it) }
                    put("unitPriceVnd", line.unitPriceVnd); put("quantity", line.quantity); put("lineTotalVnd", line.lineTotalVnd)
                })
            }
        })
    }

    fun orderFromJson(json: JSONObject): Order {
        val linesJson = json.getJSONArray("lines")
        val lines = mutableListOf<OrderLine>()
        for (i in 0 until linesJson.length()) {
            val l = linesJson.getJSONObject(i)
            lines.add(
                OrderLine(
                    id = l.getString("id"),
                    productId = if (l.has("productId")) l.getString("productId") else null,
                    productNameSnapshot = l.getString("productNameSnapshot"),
                    barcodeSnapshot = if (l.has("barcodeSnapshot")) l.getString("barcodeSnapshot") else null,
                    unitPriceVnd = l.getLong("unitPriceVnd"),
                    quantity = l.getInt("quantity"),
                    lineTotalVnd = l.getLong("lineTotalVnd"),
                ),
            )
        }
        val businessDate = json.getString("businessDate")
        val deviceId = json.getString("deviceId")
        val legacyReceipt = json.getString("receiptNumber")
        val counterCode = json.optString("counterCode").takeIf { it.isNotEmpty() }
            ?: com.quaytaphoa.app.domain.OrderCode.fallbackCounterCode(deviceId)
        val dailySequence = if (json.has("dailySequence")) json.getLong("dailySequence")
        else legacyReceipt.substringAfterLast("-").toLongOrNull() ?: 1
        val orderCode = json.optString("orderCode").takeIf { it.isNotEmpty() }
            ?: if (legacyReceipt.startsWith("HD-")) legacyReceipt
            else com.quaytaphoa.app.domain.OrderCode.make(businessDate, counterCode, dailySequence)
        return Order(
            id = json.getString("id"),
            shopId = json.getString("shopId"),
            deviceId = deviceId,
            receiptNumber = orderCode,
            status = if (json.optString("status") == "cancelled") OrderStatus.CANCELLED else OrderStatus.PAID,
            lines = lines,
            subtotalVnd = json.getLong("subtotalVnd"),
            discountVnd = json.getLong("discountVnd"),
            totalVnd = json.getLong("totalVnd"),
            paymentMethod = PaymentMethod.fromStorage(json.optString("paymentMethod")),
            cashReceivedVnd = if (json.has("cashReceivedVnd")) json.getLong("cashReceivedVnd") else null,
            changeVnd = if (json.has("changeVnd")) json.getLong("changeVnd") else null,
            checkoutAttemptId = json.getString("checkoutAttemptId"),
            createdAtUtc = json.getLong("createdAtUtc"),
            businessDate = businessDate,
            cancellationReason = if (json.has("cancellationReason")) json.getString("cancellationReason") else null,
            orderCode = orderCode,
            counterCode = counterCode,
            dailySequence = dailySequence,
            customerName = json.optString("customerName").takeIf { it.isNotEmpty() },
            customerPhone = json.optString("customerPhone").takeIf { it.isNotEmpty() },
            customerNote = json.optString("customerNote").takeIf { it.isNotEmpty() },
            paymentReference = json.optString("paymentReference").takeIf { it.isNotEmpty() },
            vietQrPayload = json.optString("vietQrPayload").takeIf { it.isNotEmpty() },
            paymentBankName = json.optString("paymentBankName").takeIf { it.isNotEmpty() },
            paymentAccountName = json.optString("paymentAccountName").takeIf { it.isNotEmpty() },
            paymentAccountLast4 = json.optString("paymentAccountLast4").takeIf { it.isNotEmpty() },
        )
    }

    fun orderEventPayload(order: Order): String = JSONObject().apply {
        put("eventId", UUID.randomUUID().toString())
        put("order", orderToJson(order))
    }.toString()

    fun shopProfileJson(shop: Shop): JSONObject = JSONObject().apply {
        put("name", shop.name)
        put("timezone", shop.timezone)
        shop.address?.let { put("address", it) }
        shop.phone?.let { put("phone", it) }
    }

    fun paymentAccountJson(config: PaymentAccountConfig): JSONObject = JSONObject().apply {
        put("shopId", config.shopId)
        put("bankBin", config.bankBin)
        put("bankName", config.bankName)
        put("accountNumber", config.accountNumber)
        put("accountName", config.accountName)
        put("enabled", config.enabled)
        put("updatedAtUtc", config.updatedAtUtc)
    }

    fun paymentAccountFromJson(json: JSONObject?): PaymentAccountConfig? {
        if (json == null) return null
        return PaymentAccountConfig(
            shopId = json.optString("shopId"),
            bankBin = json.optString("bankBin"),
            bankName = json.optString("bankName"),
            accountNumber = json.optString("accountNumber"),
            accountName = json.optString("accountName"),
            enabled = json.optBoolean("enabled", true),
            updatedAtUtc = json.optLong("updatedAtUtc", System.currentTimeMillis()),
        )
    }

    /** Gắn hồ sơ shop + mã quầy + tài khoản VietQR vào payload máy chủ gửi cho nhân viên (lan-v1 mục 10). */
    fun withSyncInfo(payload: JSONObject, shop: Shop, counterCode: String?, paymentAccount: PaymentAccountConfig?): JSONObject {
        payload.put("shopProfile", shopProfileJson(shop))
        counterCode?.let { payload.put("counterCode", it) }
        payload.put("includesPaymentAccount", true)
        if (paymentAccount != null) payload.put("paymentAccount", paymentAccountJson(paymentAccount))
        return payload
    }

    fun catalogSnapshotPayload(revision: Long, products: List<Product>): JSONObject = JSONObject().apply {
        put("revision", revision)
        put("products", JSONArray().apply {
            products.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id); put("name", p.name); put("priceVnd", p.priceVnd)
                    p.productDescription?.let { put("productDescription", it) }
                    put("isHidden", p.isHidden); put("revision", p.revision)
                    put("barcodes", JSONArray(p.barcodes))
                })
            }
        })
    }

    fun catalogDeltaPayload(fromRevision: Long, toRevision: Long, changed: List<Product>): JSONObject = JSONObject().apply {
        put("fromRevision", fromRevision)
        put("toRevision", toRevision)
        put("changes", JSONArray().apply {
            changed.forEach { p ->
                put(JSONObject().apply {
                    put("productId", p.id); put("type", "upsert")
                    put("name", p.name); put("priceVnd", p.priceVnd)
                    p.productDescription?.let { put("productDescription", it) }
                    put("isHidden", p.isHidden); put("revision", p.revision)
                    put("barcodes", JSONArray(p.barcodes))
                })
            }
        })
    }

    fun ackPayload(eventId: String, orderId: String): JSONObject = JSONObject().apply {
        put("eventId", eventId)
        put("orderId", orderId)
        put("acceptedAtUtc", System.currentTimeMillis())
    }

    fun helloPayload(deviceName: String, appVersion: String, lastCatalogRevision: Long): JSONObject = JSONObject().apply {
        put("deviceName", deviceName)
        put("appVersion", appVersion)
        put("platform", "android")
        put("lastCatalogRevision", lastCatalogRevision)
    }
}
