package com.quaytaphoa.app.platform.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Box
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import androidx.room.Room
import com.quaytaphoa.app.data.db.AppDatabase
import com.quaytaphoa.app.data.db.Migrations
import com.quaytaphoa.app.domain.BusinessDate
import com.quaytaphoa.app.domain.Money

/**
 * Android home-screen widget (Figma page 08): today's revenue + order count
 * with update timestamp, tap opens the app at the correct shop (deep link).
 * Staff devices never expose revenue in the widget (role check in app prefs).
 */
class RevenueWidget : GlanceAppWidget() {
    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val snapshot = loadSnapshot(context)
        provideContent {
            WidgetContent(snapshot)
        }
    }

    private suspend fun loadSnapshot(context: Context): WidgetData {
        return try {
            val db = Room.databaseBuilder(context, AppDatabase::class.java, "quaytaphoa.db")
                .addMigrations(*Migrations.ALL)
                .build()
            val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
            val shopId = prefs.getString("widget_shop_id", null)
            val role = prefs.getString("widget_role", "owner") ?: "owner"
            val shops = db.shopDao().all()
            val shop = shops.firstOrNull { it.id == shopId } ?: shops.firstOrNull()
                ?: return WidgetData(null, 0, 0, 0, role)
            val today = BusinessDate.today(shop.timezone)
            val revenue = db.orderDao().revenueOn(shop.id, today)
            val count = db.orderDao().orderCountOn(shop.id, today)
            val series = (6 downTo 0).map { offset ->
                db.orderDao().revenueOn(shop.id, BusinessDate.daysAgo(shop.timezone, offset))
            }
            val top = db.orderDao().topProductOn(shop.id, today)
            val stored = db.widgetDao().byShop(shop.id)
            WidgetData(
                shop.id, revenue, count, stored?.updatedAtUtc ?: System.currentTimeMillis(), role, shop.name,
                dailyRevenues = series, topProductName = top?.name, topProductQuantity = top?.qty ?: 0,
            )
        } catch (e: Exception) {
            WidgetData(null, 0, 0, 0, "owner")
        }
    }

    data class WidgetData(
        val shopId: String?,
        val revenueVnd: Long,
        val orderCount: Int,
        val updatedAtUtc: Long,
        val role: String,
        val shopName: String = "Quầy Tạp Hóa",
        val dailyRevenues: List<Long> = emptyList(),
        val topProductName: String? = null,
        val topProductQuantity: Long = 0,
    ) {
        val changePercent: Int?
            get() {
                if (dailyRevenues.size != 7 || dailyRevenues[5] <= 0) return null
                return ((dailyRevenues[6] - dailyRevenues[5]).toDouble() / dailyRevenues[5] * 100).toInt()
            }
    }
}

private object WidgetColors {
    val background = ColorProvider(Color(0xFF063A32))
    val mint = ColorProvider(Color(0xFF7DDBD0))
    val amber = ColorProvider(Color(0xFFFFB84D))
    val white = ColorProvider(Color.White)
    val softWhite = ColorProvider(Color(0xB8FFFFFF))
    val faintBar = ColorProvider(Color(0x407DDBD0))
}

@Composable
private fun WidgetContent(data: RevenueWidget.WidgetData) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(WidgetColors.background)
            .padding(14.dp)
            .clickable(actionRunCallback<OpenAppAction>()),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = data.shopName,
            style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 14.sp, color = WidgetColors.softWhite),
            maxLines = 1,
        )
        if (data.shopId == null) {
            Text(
                text = "Mở ứng dụng để tạo cửa hàng",
                style = TextStyle(fontSize = 13.sp, color = WidgetColors.softWhite),
            )
        } else if (data.role == "staff") {
            Text(
                text = "Quầy nhân viên — chạm để bán hàng",
                style = TextStyle(fontSize = 13.sp, color = WidgetColors.softWhite),
            )
        } else {
            Text(
                text = Money.format(data.revenueVnd),
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, color = WidgetColors.white),
                maxLines = 1,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "${data.orderCount} đơn hôm nay",
                    style = TextStyle(fontSize = 12.sp, color = WidgetColors.softWhite),
                )
                data.changePercent?.let { change ->
                    Spacer(GlanceModifier.width(6.dp))
                    Text(
                        text = if (change >= 0) "▲ $change%" else "▼ ${-change}%",
                        style = TextStyle(
                            fontWeight = FontWeight.Bold, fontSize = 12.sp,
                            color = if (change >= 0) WidgetColors.mint else WidgetColors.amber,
                        ),
                    )
                }
            }
            if (data.dailyRevenues.size == 7) {
                Spacer(GlanceModifier.height(6.dp))
                RevenueBars(data.dailyRevenues)
            }
            if (!data.topProductName.isNullOrBlank() && data.topProductQuantity > 0) {
                Spacer(GlanceModifier.height(4.dp))
                Text(
                    text = "Bán chạy: ${data.topProductName} ×${data.topProductQuantity}",
                    style = TextStyle(fontSize = 11.sp, color = WidgetColors.amber),
                    maxLines = 1,
                )
            }
            if (data.updatedAtUtc > 0) {
                Text(
                    text = "Cập nhật ${BusinessDate.formatDisplayDateTime(data.updatedAtUtc, com.quaytaphoa.app.domain.DEFAULT_TIMEZONE)}",
                    style = TextStyle(fontSize = 10.sp, color = WidgetColors.softWhite),
                )
            }
        }
    }
}

/** Biểu đồ cột 7 ngày: cột hôm nay màu hổ phách, các ngày trước màu bạc hà. */
@Composable
private fun RevenueBars(values: List<Long>) {
    val maxValue = maxOf(values.maxOrNull() ?: 0L, 1L)
    Row(verticalAlignment = Alignment.Bottom) {
        values.forEachIndexed { index, value ->
            val isToday = index == values.lastIndex
            val barHeight = (6 + 30 * value / maxValue).toInt().dp
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = GlanceModifier.width(10.dp).height(barHeight)
                        .background(
                            when {
                                isToday -> WidgetColors.amber
                                value > 0 -> WidgetColors.mint
                                else -> WidgetColors.faintBar
                            },
                        ),
                ) {}
                Text(
                    text = if (isToday) "Nay" else dayShortLabel(6 - index),
                    style = TextStyle(
                        fontSize = 8.sp,
                        fontWeight = if (isToday) FontWeight.Bold else FontWeight.Normal,
                        color = if (isToday) WidgetColors.white else WidgetColors.softWhite,
                    ),
                )
            }
            if (!isToday) Spacer(GlanceModifier.width(5.dp))
        }
    }
}

private fun dayShortLabel(daysAgo: Int): String {
    val date = java.time.LocalDate.now().minusDays(daysAgo.toLong())
    return when (date.dayOfWeek) {
        java.time.DayOfWeek.MONDAY -> "T2"
        java.time.DayOfWeek.TUESDAY -> "T3"
        java.time.DayOfWeek.WEDNESDAY -> "T4"
        java.time.DayOfWeek.THURSDAY -> "T5"
        java.time.DayOfWeek.FRIDAY -> "T6"
        java.time.DayOfWeek.SATURDAY -> "T7"
        java.time.DayOfWeek.SUNDAY -> "CN"
    }
}

class OpenAppAction : ActionCallback {
    override suspend fun onAction(context: Context, glanceId: GlanceId, parameters: ActionParameters) {
        val prefs = context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE)
        val shopId = prefs.getString("widget_shop_id", null)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            data = Uri.parse("quaytaphoa://open?shopId=${shopId ?: ""}&tab=home")
            setPackage(context.packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }
}

class RevenueWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = RevenueWidget()
}

object WidgetUpdater {
    suspend fun refresh(context: Context, shopId: String?, role: String) {
        context.getSharedPreferences("widget_prefs", Context.MODE_PRIVATE).edit()
            .putString("widget_shop_id", shopId)
            .putString("widget_role", role)
            .apply()
        val manager = androidx.glance.appwidget.GlanceAppWidgetManager(context)
        val ids = manager.getGlanceIds(RevenueWidget::class.java)
        ids.forEach { RevenueWidget().update(context, it) }
    }
}
