package dev.watchlink.app

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.AlarmClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object TimerHandoffPolicy {
    const val MIN_SECONDS = 1
    const val MAX_SECONDS = 86_400

    fun accepts(seconds: Int): Boolean = seconds in MIN_SECONDS..MAX_SECONDS

    fun label(seconds: Int): String {
        if (!accepts(seconds)) return "시간 오류"
        val hours = seconds / 3600
        val minutes = (seconds % 3600) / 60
        val remainder = seconds % 60
        return buildList {
            if (hours > 0) add("${hours}시간")
            if (minutes > 0) add("${minutes}분")
            if (remainder > 0) add("${remainder}초")
        }.joinToString(" ")
    }
}

object TimerHandoffNotifier {
    private const val CHANNEL_ID = "watchlink_galaxy_timer"
    private const val NOTIFICATION_ID = 7302
    private const val REQUEST_CODE = 7302

    fun post(context: Context, seconds: Int): String {
        if (!TimerHandoffPolicy.accepts(seconds)) return "타이머는 1초에서 24시간 사이로 설정해 주세요."
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            return "WatchLink 알림 권한이 없어 Galaxy Clock 요청을 표시할 수 없습니다. 설정에서 알림을 허용해 주세요."
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled())
            return "WatchLink 알림을 허용해야 Galaxy Clock 타이머 요청을 받을 수 있습니다."

        val timerIntent = Intent(AlarmClock.ACTION_SET_TIMER)
            .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            .putExtra(AlarmClock.EXTRA_MESSAGE, "WatchLink")
            .putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (timerIntent.resolveActivity(context.packageManager) == null)
            return "이 Galaxy에서 타이머 앱을 찾지 못했습니다. Clock 앱에서 직접 설정해 주세요."

        val request = PendingIntent.getActivity(
            context,
            REQUEST_CODE,
            timerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID,
                "Galaxy 타이머 요청",
                NotificationManager.IMPORTANCE_DEFAULT,
            ))
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Galaxy 타이머 · ${TimerHandoffPolicy.label(seconds)}")
            .setContentText("눌러서 Galaxy Clock에서 타이머를 시작하세요.")
            .setContentIntent(request)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            "Galaxy에 타이머 요청을 보냈습니다. 알림을 눌러 Clock에서 시작하세요."
        }.getOrElse { "Galaxy 타이머 알림 실패: ${it.javaClass.simpleName}" }
    }
}
