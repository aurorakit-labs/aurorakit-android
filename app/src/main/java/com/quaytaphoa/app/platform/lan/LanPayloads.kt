package com.quaytaphoa.app.platform.lan

import com.quaytaphoa.app.domain.Order
import com.quaytaphoa.app.domain.OrderLine
import com.quaytaphoa.app.domain.OrderStatus
import com.quaytaphoa.app.domain.PaymentMethod
import com.quaytaphoa.app.domain.Product
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Payload builders/parsers for lan-v1 message types. Never log payloads (may contain invoice data). */
object LanPayloads {

    fun orderToJson(order: Order): JSONObject = JSONObject().apply {
        put("id", order.id); put("shopId", order.shopId); put("deviceId", order.deviceId)
        put("receiptNumber", order.receiptNumber)
        put("status", if (order.status == OrderStatus.CANCELLED) "cancelled" else "paid")
        put("subtotalVnd", order.subtotalVnd); put("discountVnd", order.discountVnd); put("totalVnd", order.totalVnd)
        put("paymentMethod", if (order.paymentMethod == PaymentMethod.TRANSFER) "transfer" else "cash")
        order.cashReceivedVnd?.let { put("cashReceivedVnd", it) }
        order.changeVnd?.let { put("changeVnd", it) }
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
        return Order(
            id = json.getString("id"),
            shopId = json.getString("shopId"),
            deviceId = json.getString("deviceId"),
            receiptNumber = json.getString("receiptNumber"),
            status = if (json.optString("status") == "cancelled") OrderStatus.CANCELLED else OrderStatus.PAID,
            lines = lines,
            subtotalVnd = json.getLong("subtotalVnd"),
            discountVnd = json.getLong("discountVnd"),
            totalVnd = json.getLong("totalVnd"),
            paymentMethod = if (json.optString("paymentMethod") == "transfer") PaymentMethod.TRANSFER else PaymentMethod.CASH,
            cashReceivedVnd = if (json.has("cashReceivedVnd")) json.getLong("cashReceivedVnd") else null,
            changeVnd = if (json.has("changeVnd")) json.getLong("changeVnd") else null,
            checkoutAttemptId = json.getString("checkoutAttemptId"),
            createdAtUtc = json.getLong("createdAtUtc"),
            businessDate = json.getString("businessDate"),
            cancellationReason = if (json.has("cancellationReason")) json.getString("cancellationReason") else null,
        )
    }

    fun orderEventPayload(order: Order): String = JSONObject().apply {
        put("eventId", UUID.randomUUID().toString())
        put("order", orderToJson(order))
    }.toString()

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
