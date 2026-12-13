package com.quaytaphoa.app.domain

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

object BusinessDate {
    private val fmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun of(epochMillisUtc: Long, timezone: String): String {
        val zone = try {
            ZoneId.of(timezone)
        } catch (e: Exception) {
            ZoneId.of(DEFAULT_TIMEZONE)
        }
        return Instant.ofEpochMilli(epochMillisUtc).atZone(zone).format(fmt)
    }

    fun today(timezone: String, nowUtc: Long = System.currentTimeMillis()): String = of(nowUtc, timezone)

    /** Ngày nghiệp vụ cách hôm nay [days] ngày (0 = hôm nay), theo múi giờ shop. */
    fun daysAgo(timezone: String, days: Int, nowUtc: Long = System.currentTimeMillis()): String {
        val zone = try {
            ZoneId.of(timezone)
        } catch (e: Exception) {
            ZoneId.of(DEFAULT_TIMEZONE)
        }
        return Instant.ofEpochMilli(nowUtc).atZone(zone).minusDays(days.toLong()).format(fmt)
    }

    fun formatDisplayDateTime(epochMillisUtc: Long, timezone: String): String {
        val zone = try {
            ZoneId.of(timezone)
        } catch (e: Exception) {
            ZoneId.of(DEFAULT_TIMEZONE)
        }
        val dt = Instant.ofEpochMilli(epochMillisUtc).atZone(zone)
        return DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm").format(dt)
    }
}
