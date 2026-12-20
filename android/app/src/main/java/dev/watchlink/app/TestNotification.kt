package dev.watchlink.app

import android.Manifest
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.StatusBarNotification
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput

internal object WatchLinkTestNotification {
    const val TAG = "watchlink.reply-test"
    private const val CHANNEL_ID = "watchlink_test"
    private const val NOTIFICATION_ID = 8901
    private const val ACTION_REPLY = "dev.watchlink.TEST_NOTIFICATION_REPLY"
    private const val REPLY_KEY = "watchlink_test_reply"

    fun post(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                android.app.NotificationChannel(CHANNEL_ID, "WatchLink 테스트", android.app.NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
        val intent = Intent(context, WatchLinkTestReplyReceiver::class.java).setAction(ACTION_REPLY)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            NOTIFICATION_ID,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
        )
        val reply = RemoteInput.Builder(REPLY_KEY).setLabel("답장").build()
        val action = NotificationCompat.Action.Builder(android.R.drawable.ic_menu_send, "답장", pendingIntent)
            .addRemoteInput(reply)
            .build()
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("WatchLink 테스트 알림")
            .setContentText("워치에서 답장 보내기를 확인할 수 있습니다.")
            .setCategory(android.app.Notification.CATEGORY_MESSAGE)
            .setAutoCancel(true)
            .setOnlyAlertOnce(true)
            .addAction(action)
            .build()
        return runCatching {
            NotificationManagerCompat.from(context).notify(TAG, NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    fun isTest(sbn: StatusBarNotification, packageName: String): Boolean =
        sbn.packageName == packageName && sbn.tag == TAG

    internal fun isTestReply(action: String?): Boolean = action == ACTION_REPLY
    internal fun replyText(intent: Intent): CharSequence? =
        RemoteInput.getResultsFromIntent(intent)?.getCharSequence(REPLY_KEY)
}

class WatchLinkTestReplyReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!WatchLinkTestNotification.isTestReply(intent.action)) return
        val reply = WatchLinkTestNotification.replyText(intent)?.toString()?.trim().orEmpty()
        if (reply.isNotEmpty()) Toast.makeText(context, "워치 답장 수신 확인", Toast.LENGTH_SHORT).show()
    }
}
