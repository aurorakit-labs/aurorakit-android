package com.quaytaphoa.app.data

import com.quaytaphoa.app.data.db.*
import com.quaytaphoa.app.domain.*

fun ShopEntity.toDomain() = Shop(id, name, timezone, catalogRevision, createdAtUtc, updatedAtUtc, address, phone)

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
    paymentMethod = PaymentMethod.fromStorage(paymentMethod),
    cashReceivedVnd = cashReceivedVnd,
    changeVnd = changeVnd,
    checkoutAttemptId = checkoutAttemptId,
    createdAtUtc = createdAtUtc,
    businessDate = businessDate,
    cancellationReason = cancellationReason,
    syncState = runCatching { SyncState.valueOf(syncState) }.getOrDefault(SyncState.LOCAL_ONLY),
    orderCode = orderCode,
    counterCode = counterCode,
    dailySequence = dailySequence,
    customerName = customerName,
    customerPhone = customerPhone,
    customerNote = customerNote,
    paymentReference = paymentReference,
    vietQrPayload = vietQrPayload,
    paymentBankName = paymentBankName,
    paymentAccountName = paymentAccountName,
    paymentAccountLast4 = paymentAccountLast4,
)

fun DeviceEntity.toDomain() = DeviceInfo(
    id, shopId, displayName,
    if (role == "staff") Role.STAFF else Role.OWNER,
    publicKeyFingerprint, pairedAtUtc, revokedAtUtc, lastSeenAtUtc,
    counterCode ?: OrderCode.fallbackCounterCode(id),
)

fun PrinterProfileEntity.toDomain() = PrinterProfile(
    id, shopId, displayName, paperWidthMm,
    runCatching { PrinterTransport.valueOf(transport) }.getOrDefault(PrinterTransport.SPP),
    address, modelName, useBitmapFallback, autoPrint, isEmulator,
)

fun PrintJobEntity.toDomain() = PrintJob(
    id, orderId, printerProfileId,
    runCatching { PrintJobStatus.valueOf(status) }.getOrDefault(PrintJobStatus.QUEUED),
    createdAtUtc, updatedAtUtc, errorCode,
)

fun PaymentAccountEntity.toDomain() = PaymentAccountConfig(
    shopId = shopId,
    bankBin = bankBin,
    bankName = bankName,
    accountNumber = accountNumber,
    accountName = accountName,
    enabled = enabled,
    updatedAtUtc = updatedAtUtc,
)

fun PaymentAccountConfig.toEntity() = PaymentAccountEntity(
    shopId = shopId,
    bankBin = bankBin,
    bankName = bankName,
    accountNumber = accountNumber,
    accountName = accountName,
    enabled = enabled,
    updatedAtUtc = updatedAtUtc,
)

fun PaymentMethod.toStorage(): String = when (this) {
    PaymentMethod.CASH -> "cash"
    PaymentMethod.TRANSFER -> "transfer"
    PaymentMethod.VIETQR -> "vietqr"
}
