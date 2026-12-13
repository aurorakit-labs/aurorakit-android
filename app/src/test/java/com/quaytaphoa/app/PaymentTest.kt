package com.quaytaphoa.app

import com.quaytaphoa.app.domain.*
import com.quaytaphoa.app.platform.print.ReceiptLayout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PaymentTest {

    private fun config() = PaymentAccountConfig(
        shopId = "shop-1", bankBin = "970436", bankName = "Vietcombank",
        accountNumber = "0123456789", accountName = "Nguyễn Văn A", enabled = true,
    )

    @Test
    fun `vietqr payload vector`() {
        val payload = VietQR.payload(config(), 50_000, "HD1024").getOrNull()
        assertEquals(
            "00020101021238540010A00000072701240006970436011001234567890208QRIBFTTA5204000053037045405500005802VN5912NGUYEN VAN A6007Vietnam62100806HD1024630459CD",
            payload,
        )
    }

    @Test
    fun `vietqr payload carries amount and order code`() {
        val code = OrderCode.make("2026-12-12", "Q02", 7)
        val payload = VietQR.payload(config(), 55_000, code).getOrNull()!!
        assertTrue(payload.contains("540555000"))
        assertTrue(payload.contains(code))
        assertTrue(payload.startsWith("000201010212"))
        assertTrue(code.length <= 25)
    }

    @Test
    fun `vietqr static payload has no amount`() {
        val payload = VietQR.staticPayload(config()).getOrNull()!!
        assertTrue(payload.startsWith("000201010211"))
        assertFalse(payload.contains("5405"))
    }

    @Test
    fun `account name normalization removes diacritics`() {
        assertEquals("NGUYEN VAN DUC", VietQR.normalizedAccountName("Nguyễn Văn Đức"))
        assertEquals("DO THI HONG", VietQR.normalizedAccountName("Đỗ Thị Hồng"))
    }

    @Test
    fun `payment account validation`() {
        assertEquals(
            DomainError.PAYMENT_ACCOUNT_INVALID,
            PaymentAccountConfig("s", "123", "Bank", "0123456789", "A").validate(),
        )
        assertEquals(
            DomainError.PAYMENT_ACCOUNT_INVALID,
            PaymentAccountConfig("s", "970436", "Bank", "12", "A").validate(),
        )
        assertEquals(null, config().validate())
    }

    @Test
    fun `order code format and check digits`() {
        val first = OrderCode.make("2026-12-12", "Q01", 1)
        assertEquals("HD-20261212-Q01-0001-28", first)
        assertTrue(OrderCode.isValid(first))
        assertFalse(OrderCode.isValid("HD-20261212-Q01-0001-99"))
        assertFalse(OrderCode.isValid("HD-20261212-Q01-0001"))
    }

    @Test
    fun `different counters produce different codes same sequence`() {
        val owner = OrderCode.make("2026-12-12", "Q01", 1)
        val staff = OrderCode.make("2026-12-12", "Q02", 1)
        assertTrue(owner != staff)
        assertTrue(OrderCode.isValid(owner))
        assertTrue(OrderCode.isValid(staff))
    }

    @Test
    fun `vietqr checkout requires seller confirmation`() {
        val line = CartLine("l", "p1", "Mì Hảo Hảo", "000001", 4_500, 1)
        assertEquals(
            DomainError.TRANSFER_NOT_CONFIRMED,
            CheckoutCalculator.validate(listOf(line), 0, PaymentMethod.VIETQR, null, false).errorOrNull(),
        )
        val totals = CheckoutCalculator.validate(listOf(line), 0, PaymentMethod.VIETQR, null, true).getOrNull()!!
        assertEquals(4_500L, totals.totalVnd)
        assertEquals(null, totals.changeVnd)
    }

    @Test
    fun `receipt text contains order code and customer`() {
        val code = OrderCode.make("2026-12-12", "Q01", 3)
        val order = Order(
            id = "o1", shopId = "s1", deviceId = "d1", receiptNumber = code,
            status = OrderStatus.PAID,
            lines = listOf(OrderLine("l", "p1", "Xịt tóc ướt", "000009", 1_000_000, 1, 1_000_000)),
            subtotalVnd = 57_500, discountVnd = 2_500, totalVnd = 55_000,
            paymentMethod = PaymentMethod.VIETQR, cashReceivedVnd = null, changeVnd = null,
            checkoutAttemptId = "a1", createdAtUtc = 1_765_570_000_000, businessDate = "2026-12-12",
            orderCode = code, counterCode = "Q01", dailySequence = 3,
            customerName = "Chị Lan", customerPhone = "0901234567",
            paymentReference = code, vietQrPayload = "000201",
            paymentBankName = "Vietcombank", paymentAccountName = "NGUYEN VAN A", paymentAccountLast4 = "6789",
        )
        val shop = Shop("s1", "Tạp hóa Minh Anh", DEFAULT_TIMEZONE, 1, 0, 0, "12 Lê Lợi", "0909000000")
        val text = ReceiptFactory.toText(ReceiptFactory.fromOrder(order, shop))
        assertTrue(text.contains(code))
        assertTrue(text.contains("Chị Lan"))
        assertTrue(text.contains("0901234567"))
        assertTrue(text.contains("12 Lê Lợi"))
        assertTrue(text.contains("1.000.000 đ"))
        assertTrue(text.contains("không phải hóa đơn điện tử thuế"))
    }

    @Test
    fun `receipt text lines do not exceed paper width`() {
        val code = OrderCode.make("2026-12-12", "Q02", 12)
        val order = Order(
            id = "o2", shopId = "s1", deviceId = "d2", receiptNumber = code,
            status = OrderStatus.PAID,
            lines = listOf(OrderLine("l", "p1", "Xịt tóc ướt loại đặc biệt dung tích lớn", "000009", 1_000_000, 1, 1_000_000)),
            subtotalVnd = 1_000_000, discountVnd = 0, totalVnd = 1_000_000,
            paymentMethod = PaymentMethod.VIETQR, cashReceivedVnd = null, changeVnd = null,
            checkoutAttemptId = "a2", createdAtUtc = 1_765_570_000_000, businessDate = "2026-12-12",
            orderCode = code, counterCode = "Q02", dailySequence = 12,
            customerName = "Khách hàng có tên rất dài để kiểm tra xuống dòng trên phiếu in nhiệt",
            paymentReference = code, vietQrPayload = "000201010212",
        )
        val shop = Shop("s1", "Tạp Hoá Tuân Lê", DEFAULT_TIMEZONE, 1, 0, 0)
        val receipt = ReceiptFactory.fromOrder(order, shop)
        for (width in listOf(58, 80)) {
            val lines = ReceiptLayout.textLines(receipt, width)
            val limit = if (width >= 80) 42 else 32
            assertTrue("Có dòng vượt khổ giấy ${width}mm", lines.all { it.length <= limit })
            assertTrue(lines.any { it.contains("1.000.000 đ") })
            assertTrue(lines.any { it.contains(code) })
        }
    }

    @Test
    fun `paid receipt has watermark and no QR, slip has QR and no watermark`() {
        fun receipt(isCancelled: Boolean, isSlip: Boolean) = Receipt(
            shopName = "Tạp hóa Minh Anh",
            receiptNumber = "HD-20261213-Q01-0001-44",
            orderId = "o1",
            dateTimeText = "13/12/2026 08:06",
            lines = listOf(ReceiptLine("Mì Hảo Hảo", 1, 4500, 4500)),
            subtotalVnd = 4500, discountVnd = 0, totalVnd = 4500,
            paymentMethod = PaymentMethod.VIETQR,
            cashReceivedVnd = null, changeVnd = null,
            isCancelled = isCancelled,
            cancellationReason = if (isCancelled) "Khách đổi ý" else null,
            vietQrPayload = "000201010212",
            isPaymentSlip = isSlip,
        )

        val paid = receipt(isCancelled = false, isSlip = false)
        assertEquals("ĐÃ THANH TOÁN", paid.watermarkText)
        assertTrue(!paid.showsQr)
        assertTrue(ReceiptFactory.toText(paid).contains("*** ĐÃ THANH TOÁN ***"))

        val cancelled = receipt(isCancelled = true, isSlip = false)
        assertEquals("ĐÃ HỦY", cancelled.watermarkText)
        assertTrue(!cancelled.showsQr)

        val slip = receipt(isCancelled = false, isSlip = true)
        assertEquals(null, slip.watermarkText)
        assertTrue(slip.showsQr)

        // Bản in chữ (native ESC/POS) của đơn đã thanh toán không kèm QR nhưng có dấu watermark.
        val paidTextLines = ReceiptLayout.textLines(paid, 80)
        assertTrue(paidTextLines.any { it.contains("ĐÃ THANH TOÁN") })
        val slipTextLines = ReceiptLayout.textLines(slip, 80)
        assertTrue(slipTextLines.any { it.contains("Quét VietQR") })
    }
}
