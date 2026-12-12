package com.quaytaphoa.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.quaytaphoa.app.domain.OrderCode

/** Sequential migrations. v1 is the initial schema; add MIGRATION_1_2 etc. here. */
object Migrations {
    val MIGRATION_1_2 = object : Migration(1, 2) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE product ADD COLUMN productDescription TEXT")
        }
    }

    val MIGRATION_2_3 = object : Migration(2, 3) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE shop ADD COLUMN address TEXT")
            db.execSQL("ALTER TABLE shop ADD COLUMN phone TEXT")
            db.execSQL("ALTER TABLE cart ADD COLUMN reservedOrderCode TEXT")
            db.execSQL("ALTER TABLE cart ADD COLUMN reservedCounterCode TEXT")
            db.execSQL("ALTER TABLE cart ADD COLUMN reservedDailySequence INTEGER")
            db.execSQL("ALTER TABLE cart ADD COLUMN reservedBusinessDate TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN orderCode TEXT NOT NULL DEFAULT ''")
            db.execSQL("ALTER TABLE orders ADD COLUMN counterCode TEXT NOT NULL DEFAULT 'Q01'")
            db.execSQL("ALTER TABLE orders ADD COLUMN dailySequence INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE orders ADD COLUMN customerName TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN customerPhone TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN customerNote TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN paymentReference TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN vietQrPayload TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN paymentBankName TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN paymentAccountName TEXT")
            db.execSQL("ALTER TABLE orders ADD COLUMN paymentAccountLast4 TEXT")
            db.execSQL("ALTER TABLE device ADD COLUMN counterCode TEXT")
            db.execSQL("ALTER TABLE printer_profile ADD COLUMN isEmulator INTEGER NOT NULL DEFAULT 0")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS payment_account (
                    shopId TEXT NOT NULL PRIMARY KEY,
                    bankBin TEXT NOT NULL,
                    bankName TEXT NOT NULL,
                    accountNumber TEXT NOT NULL,
                    accountName TEXT NOT NULL,
                    enabled INTEGER NOT NULL,
                    updatedAtUtc INTEGER NOT NULL,
                    FOREIGN KEY(shopId) REFERENCES shop(id) ON UPDATE NO ACTION ON DELETE CASCADE
                )
                """.trimIndent(),
            )

            // Điền mã đơn cho dữ liệu cũ: mã quầy theo thứ tự thiết bị xuất hiện trong shop,
            // số thứ tự riêng theo shop + thiết bị + ngày (domain-v1 mục 19.2).
            val counterByShopDevice = mutableMapOf<String, String>()
            val nextCounterByShop = mutableMapOf<String, Int>()
            val sequenceByGroup = mutableMapOf<String, Long>()
            val cursor = db.query(
                "SELECT id, shopId, deviceId, businessDate FROM orders ORDER BY shopId, createdAtUtc, id",
            )
            cursor.use {
                while (it.moveToNext()) {
                    val orderId = it.getString(0)
                    val shopId = it.getString(1)
                    val deviceId = it.getString(2)
                    val businessDate = it.getString(3)
                    val deviceKey = "$shopId|$deviceId"
                    val counterCode = counterByShopDevice.getOrPut(deviceKey) {
                        val next = (nextCounterByShop[shopId] ?: 0) + 1
                        nextCounterByShop[shopId] = next
                        val assigned = OrderCode.normalizedCounterCode("Q$next")
                        db.execSQL(
                            "UPDATE device SET counterCode = ? WHERE id = ? AND shopId = ?",
                            arrayOf(assigned, deviceId, shopId),
                        )
                        assigned
                    }
                    val groupKey = "$shopId|$deviceId|$businessDate"
                    val sequence = (sequenceByGroup[groupKey] ?: 0L) + 1
                    sequenceByGroup[groupKey] = sequence
                    val orderCode = OrderCode.make(businessDate, counterCode, sequence)
                    db.execSQL(
                        """
                        UPDATE orders SET orderCode = ?, counterCode = ?, dailySequence = ?,
                            receiptNumber = ?, paymentReference = COALESCE(paymentReference, ?)
                        WHERE id = ?
                        """.trimIndent(),
                        arrayOf(orderCode, counterCode, sequence, orderCode, orderCode, orderId),
                    )
                }
            }
            // Bộ đếm số thứ tự dùng app_state: order_seq:<shop>:<device>:<date>
            for ((groupKey, lastSequence) in sequenceByGroup) {
                val parts = groupKey.split("|", limit = 3)
                if (parts.size != 3) continue
                val key = "order_seq:${parts[0]}:${parts[1]}:${parts[2]}"
                db.execSQL(
                    "INSERT OR REPLACE INTO app_state (key, value) VALUES (?, ?)",
                    arrayOf(key, lastSequence.toString()),
                )
            }
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_orders_shopId_orderCode ON orders (shopId, orderCode)")
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS index_orders_shopId_deviceId_businessDate_dailySequence " +
                    "ON orders (shopId, deviceId, businessDate, dailySequence)",
            )
        }
    }

    val ALL: Array<Migration> = arrayOf(MIGRATION_1_2, MIGRATION_2_3)
}
