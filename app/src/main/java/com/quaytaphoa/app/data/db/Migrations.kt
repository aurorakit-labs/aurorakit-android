package com.quaytaphoa.app.data.db

import androidx.room.migration.Migration

/** Sequential migrations. v1 is the initial schema; add MIGRATION_1_2 etc. here. */
object Migrations {
    val ALL: Array<Migration> = arrayOf(
        // Example for the next schema change:
        // object : Migration(1, 2) { override fun migrate(db: SupportSQLiteDatabase) { ... } }
    )
}
