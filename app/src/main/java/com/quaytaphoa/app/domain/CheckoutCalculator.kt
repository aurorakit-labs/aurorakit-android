package com.quaytaphoa.app.domain

/**
 * Pure checkout math shared by UI, repositories and tests.
 * Rules from domain-v1 section 5.
 */
object CheckoutCalculator {

    data class Totals(
        val subtotalVnd: Long,
        val discountVnd: Long,
        val totalVnd: Long,
        val changeVnd: Long?,
    )

    fun subtotal(lines: List<CartLine>): DomainResult<Long> {
        var sum = 0L
        for (line in lines) {
            if (line.quantity <= 0) return DomainResult.Err(DomainError.INVALID_QUANTITY)
            if (line.unitPriceVndSnapshot < 0) return DomainResult.Err(DomainError.INVALID_PRICE)
            val lineTotal = Money.multiplyChecked(line.unitPriceVndSnapshot, line.quantity.toLong())
                ?: return DomainResult.Err(DomainError.INVALID_PRICE)
            sum = Money.addChecked(sum, lineTotal)
                ?: return DomainResult.Err(DomainError.INVALID_PRICE)
        }
        return DomainResult.Ok(sum)
    }

    fun validate(
        lines: List<CartLine>,
        discountVnd: Long,
        paymentMethod: PaymentMethod,
        cashReceivedVnd: Long?,
        transferConfirmed: Boolean,
    ): DomainResult<Totals> {
        if (lines.isEmpty()) return DomainResult.Err(DomainError.EMPTY_CART)
        val subtotal = when (val r = subtotal(lines)) {
            is DomainResult.Ok -> r.value
            is DomainResult.Err -> return r
        }
        if (discountVnd < 0 || discountVnd > subtotal) {
            return DomainResult.Err(DomainError.DISCOUNT_EXCEEDS_SUBTOTAL)
        }
        val total = subtotal - discountVnd
        return when (paymentMethod) {
            PaymentMethod.CASH -> {
                val received = cashReceivedVnd ?: return DomainResult.Err(DomainError.INSUFFICIENT_CASH)
                if (received < total) return DomainResult.Err(DomainError.INSUFFICIENT_CASH)
                DomainResult.Ok(Totals(subtotal, discountVnd, total, received - total))
            }
            PaymentMethod.TRANSFER, PaymentMethod.VIETQR -> {
                if (!transferConfirmed) return DomainResult.Err(DomainError.TRANSFER_NOT_CONFIRMED)
                DomainResult.Ok(Totals(subtotal, discountVnd, total, null))
            }
        }
    }

    /** Revenue contribution of an order: cancelled orders contribute 0. */
    fun revenueContribution(order: Order): Long =
        if (order.status == OrderStatus.CANCELLED) 0L else order.totalVnd

    /** Whether a catalog price change needs a prompt before applying to a cart line. */
    fun needsPricePrompt(cartUnitPriceVnd: Long, catalogPriceVnd: Long): Boolean =
        cartUnitPriceVnd != catalogPriceVnd
}
