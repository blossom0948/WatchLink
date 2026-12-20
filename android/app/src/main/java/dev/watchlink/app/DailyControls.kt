package dev.watchlink.app

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper

class DailyControls(private val context: Context) {
    private var ringtone: Ringtone? = null

    fun findPhone(): String {
        val filter = runCatching {
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).currentInterruptionFilter
        }.getOrNull()
        if (filter == NotificationManager.INTERRUPTION_FILTER_NONE) return "Galaxy 방해금지 중 · 소리 재생 안 함"
        val uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION)
            ?: return "알림 소리 설정 없음"
        val sound = RingtoneManager.getRingtone(context, uri) ?: return "소리 재생 불가"
        runCatching { ringtone?.stop() }
        ringtone = sound
        return runCatching {
            sound.play()
            Handler(Looper.getMainLooper()).postDelayed({ runCatching { sound.stop() } }, 5_000)
            "Galaxy 찾기 소리 재생 요청됨"
        }.getOrElse { "Galaxy에서 소리 재생할 수 없음" }
    }

    fun music(action: String): String {
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(context, NotificationBridge::class.java)
        val session = try { manager.getActiveSessions(component).firstOrNull() }
        catch (_: SecurityException) { return "알림 접근 권한 필요" }
            ?: return "재생 중인 미디어 없음"
        val controls = session.transportControls
        when (action) {
            "play" -> controls.play()
            "pause" -> controls.pause()
            "next" -> controls.skipToNext()
            "previous" -> controls.skipToPrevious()
            else -> return "지원하지 않는 음악 동작"
        }
        return "음악 앱에 ${action} 요청됨"
    }
}
