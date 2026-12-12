package com.quaytaphoa.app.domain

/** Shared QA fixture (qa-fixtures-v1.json). Demo seed is opt-in only. */
object DemoFixtures {
    const val SHOP_NAME = "Tạp hóa Minh Anh"

    data class DemoProduct(val barcode: String, val name: String, val priceVnd: Long)

    val products = listOf(
        DemoProduct("000001", "Mì Hảo Hảo", 4_500),
        DemoProduct("000002", "Coca-Cola", 10_000),
        DemoProduct("000003", "Oreo", 15_000),
    )
}
