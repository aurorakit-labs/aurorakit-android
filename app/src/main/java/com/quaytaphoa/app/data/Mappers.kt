package com.quaytaphoa.app.data

import com.quaytaphoa.app.data.db.*
import com.quaytaphoa.app.domain.*

fun ShopEntity.toDomain() = Shop(id, name, timezone, catalogRevision, createdAtUtc, updatedAtUtc)

fun ProductEntity.toDomain(barcodes: List<String>) =
    Product(id, shopId, name, priceVnd, productDescription, barcodes, isHidden, revision, createdAtUtc, updatedAtUtc)

fun CartLineEntity.toDomain() =
    CartLine(id, productId, productNameSnapshot, barcodeSnapshot, unitPriceVndSnapshot, quantity, addedAtUtc)

fun OrderLineEntity.toDomain() =
    OrderLine(id, productId, productNameSnapshot, barcodeSnapshot, unitPriceVnd, quantity, lineTotalVnd)

fun OrderEntity.toDomain(lines: List<OrderLine>, cancellationReason: String?) = Order(
    id = id,
    shopId = shopId,
    deviceId = deviceId,
    receiptNumber = receiptNumber,
    status = if (status == "cancelled") OrderStatus.CANCELLED else OrderStatus.PAID,
    lines = lines,
    subtotalVnd = subtotalVnd,
    discountVnd = discountVnd,
    totalVnd = totalVnd,
    paymentMethod = if (paymentMethod == "transfer") PaymentMethod.TRANSFER else PaymentMethod.CASH,
    cashReceivedVnd = cashReceivedVnd,
    changeVnd = changeVnd,
    checkoutAttemptId = checkoutAttemptId,
    createdAtUtc = createdAtUtc,
    businessDate = businessDate,
    cancellationReason = cancellationReason,
    syncState = runCatching { SyncState.valueOf(syncState) }.getOrDefault(SyncState.LOCAL_ONLY),
)

fun DeviceEntity.toDomain() = DeviceInfo(
    id, shopId, displayName,
    if (role == "staff") Role.STAFF else Role.OWNER,
    publicKeyFingerprint, pairedAtUtc, revokedAtUtc, lastSeenAtUtc,
)

fun PrinterProfileEntity.toDomain() = PrinterProfile(
    id, shopId, displayName, paperWidthMm,
    runCatching { PrinterTransport.valueOf(transport) }.getOrDefault(PrinterTransport.SPP),
    address, modelName, useBitmapFallback, autoPrint,
)

fun PrintJobEntity.toDomain() = PrintJob(
    id, orderId, printerProfileId,
    runCatching { PrintJobStatus.valueOf(status) }.getOrDefault(PrintJobStatus.QUEUED),
    createdAtUtc, updatedAtUtc, errorCode,
)
