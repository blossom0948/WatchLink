package dev.watchlink.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class WatchBatteryWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, appWidgetIds: IntArray) {
        appWidgetIds.forEach { updateOne(context, manager, it) }
    }

    companion object {
        private const val PREFS = "watchlink_watch_battery_widget"
        fun publish(context: Context, level: Int, charging: Boolean?, observedAtMs: Long) {
            if (level !in 0..100) return
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putInt("level", level)
                .putBoolean("charging", charging == true)
                .putLong("observed_at", observedAtMs)
                .apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WatchBatteryWidgetProvider::class.java))
            ids.forEach { updateOne(context, manager, it) }
        }

        fun clear(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().clear().apply()
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, WatchBatteryWidgetProvider::class.java))
            ids.forEach { updateOne(context, manager, it) }
        }

        private fun updateOne(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val observedAt = prefs.getLong("observed_at", 0L)
            val fresh = WatchBatteryWidgetPolicy.isFresh(observedAt, System.currentTimeMillis())
            val level = prefs.getInt("level", -1)
            val charging = prefs.getBoolean("charging", false)
            val views = RemoteViews(context.packageName, R.layout.watch_battery_widget)
            views.setTextViewText(R.id.widget_title, "Apple Watch")
            views.setTextViewText(R.id.widget_battery, WatchBatteryWidgetPolicy.batteryText(level, fresh))
            views.setTextViewText(R.id.widget_status, WatchBatteryWidgetPolicy.statusText(fresh, charging))
            val openApp = PendingIntent.getActivity(
                context,
                widgetId,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            views.setOnClickPendingIntent(R.id.watch_battery_widget, openApp)
            manager.updateAppWidget(widgetId, views)
        }
    }
}
