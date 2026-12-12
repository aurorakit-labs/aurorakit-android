package com.quaytaphoa.app

import com.quaytaphoa.app.domain.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

/**
 * Runs the shared QA fixture scenarios (qa-fixtures-v1.json values inlined
 * so the JVM test has no file dependency) against the pure calculator.
 */
class CheckoutCalculatorTest {

    private fun fixtureCart(): List<CartLine> = listOf(
        CartLine("l1", "p1", "Mì Hảo Hảo", "000001", 4_500, 5),
        CartLine("l2", "p2", "Coca-Cola", "000002", 10_000, 2),
        CartLine("l3", "p3", "Oreo", "000003", 15_000, 1),
    )

    @Test
    fun `fixture checkout-cash-full totals 57500 change 42500`() {
        val result = CheckoutCalculator.validate(fixtureCart(), 0, PaymentMethod.CASH, 100_000, false)
        val totals = result.getOrNull() ?: throw AssertionError("expected Ok")
        assertEquals(57_500L, totals.subtotalVnd)
        assertEquals(57_500L, totals.totalVnd)
        assertEquals(42_500L, totals.changeVnd)
    }

    @Test
    fun `fixture checkout-cash-discount totals 55000`() {
        val totals = CheckoutCalculator.validate(fixtureCart(), 2_500, PaymentMethod.CASH, 100_000, false).getOrNull()!!
        assertEquals(57_500L, totals.subtotalVnd)
        assertEquals(55_000L, totals.totalVnd)
        assertEquals(45_000L, totals.changeVnd)
    }

    @Test
    fun `fixture checkout-insufficient-cash 54999 rejected`() {
        val result = CheckoutCalculator.validate(fixtureCart(), 2_500, PaymentMethod.CASH, 54_999, false)
        assertEquals(DomainError.INSUFFICIENT_CASH, result.errorOrNull())
    }

    @Test
    fun `fixture checkout-transfer-confirmed`() {
        val totals = CheckoutCalculator.validate(fixtureCart(), 0, PaymentMethod.TRANSFER, null, true).getOrNull()!!
        assertEquals(57_500L, totals.totalVnd)
        assertNull(totals.changeVnd)
        val unconfirmed = CheckoutCalculator.validate(fixtureCart(), 0, PaymentMethod.TRANSFER, null, false)
        assertEquals(DomainError.TRANSFER_NOT_CONFIRMED, unconfirmed.errorOrNull())
    }

    @Test
    fun `empty cart and discount overflow rejected`() {
        assertEquals(
            DomainError.EMPTY_CART,
            CheckoutCalculator.validate(emptyList(), 0, PaymentMethod.CASH, 100_000, false).errorOrNull(),
        )
        assertEquals(
            DomainError.DISCOUNT_EXCEEDS_SUBTOTAL,
            CheckoutCalculator.validate(fixtureCart(), 57_501, PaymentMethod.CASH, 100_000, false).errorOrNull(),
        )
    }

    @Test
    fun `price snapshot prompts when catalog price changes`() {
        assertTrue(CheckoutCalculator.needsPricePrompt(15_000, 16_000))
        assertFalse(CheckoutCalculator.needsPricePrompt(15_000, 15_000))
        // Cart keeps snapshot price until the user applies the new one.
        val line = CartLine("l", "p3", "Oreo", "000003", 15_000, 1)
        assertEquals(15_000L, CheckoutCalculator.subtotal(listOf(line)).getOrNull())
    }

    @Test
    fun `cancelled order contributes zero revenue`() {
        val order = Order(
            id = "o1", shopId = "s1", deviceId = "d1", receiptNumber = "HD20261212-0001",
            status = OrderStatus.CANCELLED,
            lines = listOf(OrderLine("l", "p1", "Mì Hảo Hảo", "000001", 4_500, 5, 22_500)),
            subtotalVnd = 57_500, discountVnd = 0, totalVnd = 57_500,
            paymentMethod = PaymentMethod.CASH, cashReceivedVnd = 100_000, changeVnd = 42_500,
            checkoutAttemptId = "a1", createdAtUtc = 0, businessDate = "2026-12-12",
            cancellationReason = "Khách đổi ý",
        )
        assertEquals(0L, CheckoutCalculator.revenueContribution(order))
        assertEquals(57_500L, CheckoutCalculator.revenueContribution(order.copy(status = OrderStatus.PAID)))
    }

    @Test
    fun `money format and parse keep fixture amounts`() {
        assertEquals("57.500 đ", Money.format(57_500))
        assertEquals("55.000 đ", Money.format(55_000))
        assertEquals("4.500 đ", Money.format(4_500))
        assertEquals(57_500L, Money.parse("57.500"))
        assertEquals(100_000L, Money.parse("100000 đ"))
        assertNull(Money.parse("abc"))
        assertNull(Money.parse(""))
    }

    @Test
    fun `money grouped input formats while typing`() {
        assertEquals("", Money.groupedInput(""))
        assertEquals("5", Money.groupedInput("5"))
        assertEquals("57.500", Money.groupedInput("57500"))
        assertEquals("57.500", Money.groupedInput("57.500"))
        assertEquals("1.000.000", Money.groupedInput("1000000"))
        assertEquals("4.500", Money.groupedInput("0004500"))
        assertEquals("0", Money.groupedInput("0"))
    }

    @Test
    fun `overflow is invalid price not silent wrap`() {
        val lines = listOf(CartLine("l", "p", "X", null, Long.MAX_VALUE, 2))
        assertEquals(DomainError.INVALID_PRICE, CheckoutCalculator.subtotal(lines).errorOrNull())
    }

    @Test
    fun `fixture json parses with expected scenarios`() {
        // Mirrors docs/contracts/qa-fixtures-v1.json structure.
        val json = JSONObject(
            """{"scenarios":[{"id":"checkout-cash-full","expected":{"subtotalVnd":57500,"totalVnd":57500,"changeVnd":42500}}]}""",
        )
        val scenario = json.getJSONArray("scenarios").getJSONObject(0)
        assertEquals("checkout-cash-full", scenario.getString("id"))
        assertEquals(57_500, scenario.getJSONObject("expected").getInt("totalVnd"))
    }
}
