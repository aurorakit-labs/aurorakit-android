package com.quaytaphoa.app.platform.widget

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.ActionParameters
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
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
            GlanceTheme {
                WidgetContent(snapshot)
            }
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
            val stored = db.widgetDao().byShop(shop.id)
            WidgetData(shop.id, revenue, count, stored?.updatedAtUtc ?: System.currentTimeMillis(), role, shop.name)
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
    )
}

@Composable
private fun WidgetContent(data: RevenueWidget.WidgetData) {
    Column(
        modifier = GlanceModifier.fillMaxSize()
            .background(GlanceTheme.colors.widgetBackground)
            .padding(16.dp)
            .clickable(actionRunCallback<OpenAppAction>()),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = data.shopName,
            style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 15.sp, color = GlanceTheme.colors.onSurface),
        )
        if (data.shopId == null) {
            Text(
                text = "Mở ứng dụng để tạo cửa hàng",
                style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant),
            )
        } else if (data.role == "staff") {
            Text(
                text = "Quầy nhân viên — chạm để bán hàng",
                style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant),
            )
        } else {
            Text(
                text = Money.format(data.revenueVnd),
                style = TextStyle(fontWeight = FontWeight.Bold, fontSize = 24.sp, color = GlanceTheme.colors.primary),
            )
            Text(
                text = "${data.orderCount} đơn hôm nay",
                style = TextStyle(fontSize = 13.sp, color = GlanceTheme.colors.onSurfaceVariant),
            )
            if (data.updatedAtUtc > 0) {
                Text(
                    text = "Cập nhật ${BusinessDate.formatDisplayDateTime(data.updatedAtUtc, com.quaytaphoa.app.domain.DEFAULT_TIMEZONE)}",
                    style = TextStyle(fontSize = 11.sp, color = GlanceTheme.colors.onSurfaceVariant),
                )
            }
        }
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
