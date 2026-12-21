package dev.watchlink.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

internal object WatchBatteryAlertPolicy {
    const val LOW_LEVEL = 15
    const val RESET_LEVEL = 22

    fun lowThreshold(configured: Int): Int = configured.coerceIn(5, 30)
    fun resetThreshold(configured: Int): Int = lowThreshold(configured) + (RESET_LEVEL - LOW_LEVEL)

    fun shouldRearm(level: Int, charging: Boolean?, resetAt: Int = RESET_LEVEL): Boolean =
        charging == true || level >= resetAt.coerceIn(12, 37)

    fun shouldAlert(level: Int, charging: Boolean?, alertAlreadyActive: Boolean,
                    threshold: Int = LOW_LEVEL): Boolean =
        level <= lowThreshold(threshold) && charging == false && !alertAlreadyActive
}

internal object WatchBatteryAlert {
    private const val CHANNEL_ID = "watchlink_watch_battery"
    private const val NOTIFICATION_ID = 6401
    private const val PREFS = "watchlink_settings"
    private const val ALERT_ACTIVE_KEY = "watch_battery_low_alert_active"
    fun onBatteryUpdate(context: Context, level: Int, charging: Boolean?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val threshold = WatchBatteryAlertPolicy.lowThreshold(
            prefs.getInt("watch_battery_low_threshold", WatchBatteryAlertPolicy.LOW_LEVEL),
        )
        if (WatchBatteryAlertPolicy.shouldRearm(level, charging, WatchBatteryAlertPolicy.resetThreshold(threshold))) {
            prefs.edit().putBoolean(ALERT_ACTIVE_KEY, false).apply()
            return
        }
        if (!WatchBatteryAlertPolicy.shouldAlert(
                level,
                charging,
                prefs.getBoolean(ALERT_ACTIVE_KEY, false),
                threshold,
            )
        ) return
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID,
                "WatchLink 워치 배터리",
                NotificationManager.IMPORTANCE_DEFAULT,
            ))
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Apple Watch 배터리 부족")
            .setContentText("워치 배터리가 ${level}%입니다. 충전 상태를 확인하세요.")
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
            .onSuccess { prefs.edit().putBoolean(ALERT_ACTIVE_KEY, true).apply() }
    }
}
