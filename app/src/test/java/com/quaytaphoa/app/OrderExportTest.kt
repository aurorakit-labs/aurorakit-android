package com.quaytaphoa.app

import com.quaytaphoa.app.domain.Order
import com.quaytaphoa.app.domain.OrderExport
import com.quaytaphoa.app.domain.OrderLine
import com.quaytaphoa.app.domain.OrderStatus
import com.quaytaphoa.app.domain.PaymentMethod
import com.quaytaphoa.app.domain.Shop
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OrderExportTest {

    private fun shop() = Shop(
        id = "s1", name = "Tạp hóa Minh Anh", timezone = "Asia/Ho_Chi_Minh",
        createdAtUtc = 0L, updatedAtUtc = 0L,
    )

    private fun order(
        code: String,
        status: OrderStatus,
        total: Long,
        discount: Long = 0,
        customer: String? = "Khách, \"VIP\"",
        productName: String = "Mì Hảo Hảo",
        createdAtUtc: Long = 1_766_000_000_000L,
        customerPhone: String? = null,
        paymentMethod: PaymentMethod = PaymentMethod.CASH,
        paymentReference: String? = null,
    ) = Order(
        id = code,
        shopId = "s1",
        deviceId = "d1",
        receiptNumber = code,
        status = status,
        lines = listOf(
            OrderLine(
                id = "$code-l1", productId = "p1", productNameSnapshot = productName,
                barcodeSnapshot = null, unitPriceVnd = total, quantity = 1, lineTotalVnd = total,
            ),
        ),
        subtotalVnd = total + discount,
        discountVnd = discount,
        totalVnd = total,
        paymentMethod = paymentMethod,
        cashReceivedVnd = total,
        changeVnd = 0,
        checkoutAttemptId = "attempt-$code",
        createdAtUtc = createdAtUtc,
        businessDate = "2026-12-13",
        customerName = customer,
        customerPhone = customerPhone,
        paymentReference = paymentReference,
        orderCode = code,
    )

    @Test
    fun csvHeaderAndBom() {
        val csv = OrderExport.csv(emptyList(), shop())
        assertTrue(csv.startsWith("\uFEFF"))
        val lines = csv.removePrefix("\uFEFF").split("\r\n")
        assertEquals(
            "Mã đơn,Thời gian,Quầy,Khách hàng,SĐT khách,Sản phẩm,Tạm tính (đ),Giảm giá (đ),Tổng cộng (đ),Thanh toán,Nội dung CK,Trạng thái",
            lines[0],
        )
    }

    @Test
    fun totalsExcludeCancelledOrders() {
        val orders = listOf(
            order("HD-1", OrderStatus.PAID, 55000, discount = 2500),
            order("HD-2", OrderStatus.CANCELLED, 100000, discount = 5000, createdAtUtc = 1_766_003_600_000L),
            order("HD-3", OrderStatus.PAID, 4500, createdAtUtc = 1_766_007_200_000L),
        )
        val totals = OrderExport.totals(orders)
        assertEquals(59500L, totals.paidRevenueVnd)
        assertEquals(2500L, totals.paidDiscountVnd)
        assertEquals(2, totals.paidCount)
        assertEquals(1, totals.cancelledCount)

        val csv = OrderExport.csv(orders, shop())
        assertTrue(csv.contains("Tổng doanh thu (đơn đã thanh toán),59500"))
        assertTrue(csv.contains("Số đơn đã thanh toán,2"))
        assertTrue(csv.contains("Số đơn đã hủy,1"))
        assertTrue(csv.contains("Đã hủy"))
        assertTrue(csv.contains("Đã thanh toán"))
    }

    @Test
    fun csvEscapesCommasAndQuotes() {
        val orders = listOf(order("HD-1", OrderStatus.PAID, 10000, productName = "Kẹo, \"ngọt\""))
        val csv = OrderExport.csv(orders, shop())
        assertTrue(csv.contains("\"Khách, \"\"VIP\"\"\""))
        assertTrue(csv.contains("\"Kẹo, \"\"ngọt\"\" x1\""))
        assertEquals("plain", OrderExport.escape("plain"))
        assertEquals("\"a,b\"", OrderExport.escape("a,b"))
    }

    @Test
    fun phoneStartingWithZeroIsForcedExcelText() {
        val orders = listOf(order("HD-1", OrderStatus.PAID, 10000, customerPhone = "0901234567"))
        val csv = OrderExport.csv(orders, shop())
        // Ô SĐT ghi dạng ="0901234567" (đã thoát ngoặc kép CSV) để Excel giữ số 0 đầu.
        assertTrue(csv.contains("\"=\"\"0901234567\"\"\""))
        assertEquals("\"=\"\"0901234567\"\"\"", OrderExport.phoneCell("0901234567"))
        assertEquals("", OrderExport.phoneCell(null))
        assertEquals("", OrderExport.phoneCell("  "))
    }

    @Test
    fun cashOrderLeavesTransferReferenceEmpty() {
        val cash = order("HD-1", OrderStatus.PAID, 10000, paymentReference = "HD-1")
        val vietqr = order(
            "HD-2", OrderStatus.PAID, 20000,
            paymentMethod = PaymentMethod.VIETQR, paymentReference = "HD-2",
            createdAtUtc = 1_766_003_600_000L,
        )
        assertEquals("", OrderExport.transferReference(cash))
        assertEquals("HD-2", OrderExport.transferReference(vietqr))

        val csv = OrderExport.csv(listOf(cash, vietqr), shop())
        assertTrue(csv.contains(",Tiền mặt,,Đã thanh toán"))
        assertTrue(csv.contains(",VietQR,HD-2,Đã thanh toán"))
    }

    @Test
    fun csvEndsWithTaxDisclaimer() {
        val csv = OrderExport.csv(listOf(order("HD-1", OrderStatus.PAID, 10000)), shop())
        assertTrue(csv.trimEnd().endsWith("Phiếu bán hàng — không phải hóa đơn điện tử thuế."))
    }

    @Test
    fun formulaInjectionIsEscaped() {
        assertEquals("'=2+2", OrderExport.escape("=2+2"))
        assertEquals("'+8490", OrderExport.escape("+8490"))
        assertEquals("'-1", OrderExport.escape("-1"))
        assertEquals("'@SUM(A1)", OrderExport.escape("@SUM(A1)"))
        val orders = listOf(order("HD-1", OrderStatus.PAID, 10000, customer = "=HYPERLINK(\"x\")"))
        val csv = OrderExport.csv(orders, shop())
        assertTrue(csv.contains("\"'=HYPERLINK(\"\"x\"\")\""))
    }

    @Test
    fun productsSummaryJoinsLines() {
        val base = order("HD-1", OrderStatus.PAID, 10000)
        val twoLines = base.copy(
            lines = base.lines + OrderLine(
                id = "l2", productId = "p2", productNameSnapshot = "Coca-Cola",
                barcodeSnapshot = null, unitPriceVnd = 10000, quantity = 2, lineTotalVnd = 20000,
            ),
        )
        assertEquals("Mì Hảo Hảo x1; Coca-Cola x2", OrderExport.productsSummary(twoLines))
    }
}
