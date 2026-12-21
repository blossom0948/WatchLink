package dev.watchlink.app

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.telecom.TelecomManager
import android.telephony.TelephonyManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object DialRequestNotifier {
    private const val CHANNEL_ID = "watchlink_dial_request"

    fun normalizeNumber(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.length !in 3..32) return null
        // ACTION_DIAL must never accept service codes, pauses, or extension syntax.
        // Restricting this to an international/national phone-number shape also
        // keeps the WatchLink request away from USSD/MMI command execution.
        if (trimmed.any { !it.isDigit() && it !in "+ ()-." }) return null
        val normalized = trimmed.filter { it.isDigit() || it == '+' }
        if (normalized.count(Char::isDigit) !in 7..24) return null
        if (normalized.drop(1).contains('+')) return null
        if (normalized.firstOrNull() == '+' && normalized.length < 9) return null
        return normalized
    }

    fun post(context: Context, raw: String): String {
        val number = normalizeNumber(raw) ?: return "전화번호 형식 오류 또는 긴급 번호입니다. Galaxy 전화 앱에서 직접 입력하세요."
        if (Build.VERSION.SDK_INT >= 29 && runCatching {
                context.getSystemService(TelephonyManager::class.java)?.isEmergencyNumber(number) == true
            }.getOrDefault(false)) {
            return "긴급 번호는 WatchLink에서 요청할 수 없습니다."
        }
        if (!NotificationManagerCompat.from(context).areNotificationsEnabled())
            return "WatchLink 알림을 허용하면 Galaxy 전화 앱 열기 요청을 받을 수 있습니다."

        val manager = context.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Galaxy 발신 확인", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val dial = Intent(Intent.ACTION_DIAL, Uri.fromParts("tel", number, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        PhoneAccountSelection.selectedHandle(context)?.let {
            dial.putExtra(TelecomManager.EXTRA_PHONE_ACCOUNT_HANDLE, it)
        }
        val openDialer = PendingIntent.getActivity(
            context,
            number.hashCode(),
            dial,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_call)
            .setContentTitle("WatchLink에서 발신을 요청했습니다")
            .setContentText("번호를 확인한 뒤 Galaxy 전화 앱에서 직접 발신하세요.")
            .setContentIntent(openDialer)
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .build()
        return runCatching {
            manager.notify(number.hashCode(), notification)
            "Galaxy 알림을 눌러 번호를 확인한 뒤 직접 발신하세요."
        }.getOrElse { "발신 화면 열기 요청 실패: ${it.javaClass.simpleName}" }
    }
}
