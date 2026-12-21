package dev.watchlink.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object MessageRequestNotifier {
    private const val CHANNEL_ID = "watchlink_message_compose"

    fun post(context: Context, rawNumber: String, rawName: String, rawBody: String, requestId: String): String {
        val number = MessageComposePolicy.normalizeNumber(rawNumber)
            ?: return "전화번호 형식 오류 또는 긴급 번호입니다. Galaxy에서 직접 입력하세요."
        val body = MessageComposePolicy.normalizeBody(rawBody)
            ?: return "문자 내용을 입력해 주세요."
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled())
            return "WatchLink 알림을 허용해야 Galaxy 문자 작성 화면을 열 수 있습니다."

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(NotificationChannel(
                CHANNEL_ID,
                "Galaxy 문자 작성",
                NotificationManager.IMPORTANCE_DEFAULT,
            ))
        }
        val compose = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
            .putExtra("sms_body", body)
        val requestCode = requestId.hashCode()
        val openComposer = PendingIntent.getActivity(
            context,
            requestCode,
            compose,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val name = rawName.trim().take(80).ifBlank { number.takeLast(4).let { "연락처 · $it" } }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_email)
            .setContentTitle("$name 문자 작성")
            .setContentText("알림을 눌러 수신자와 내용을 확인한 뒤 직접 보내세요.")
            .setContentIntent(openComposer)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .build()
        return runCatching {
            manager.notify(requestCode, notification)
            "Galaxy 문자 작성 알림을 보냈습니다. 내용을 확인한 뒤 직접 전송하세요."
        }.getOrElse { "문자 작성 알림 실패: ${it.javaClass.simpleName}" }
    }
}
