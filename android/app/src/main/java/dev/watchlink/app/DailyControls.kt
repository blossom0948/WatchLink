package dev.watchlink.app

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.graphics.Bitmap
import android.media.AudioManager
import android.media.Ringtone
import android.media.RingtoneManager
import android.media.session.MediaSessionManager
import android.os.Handler
import android.os.Looper
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import kotlin.math.roundToInt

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
        if (action == "volume_up" || action == "volume_down") {
            adjustMusicVolume(if (action == "volume_up") AudioManager.ADJUST_RAISE else AudioManager.ADJUST_LOWER)
            return "Galaxy 음악 음량 변경 요청됨"
        }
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
            "refresh" -> return mediaSnapshot().optString("status")
            else -> return "지원하지 않는 음악 동작"
        }
        return "음악 앱에 ${action} 요청됨"
    }

    fun setMusicVolumePercent(percent: Int): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val level = (percent.coerceIn(0, 100) * maximum / 100f).roundToInt().coerceIn(0, maximum)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, level, 0)
        return musicVolumePercent()
    }

    fun mediaSnapshot(): JSONObject {
        val manager = context.getSystemService(Context.MEDIA_SESSION_SERVICE) as MediaSessionManager
        val component = ComponentName(context, NotificationBridge::class.java)
        val sessions = try { manager.getActiveSessions(component) }
        catch (_: SecurityException) { return JSONObject()
            .put("status", "미디어 메타데이터에 알림 접근 권한이 필요합니다")
            .put("hasSession", false)
            .put("isPlaying", false)
            .put("volumePercent", musicVolumePercent()) }
        val session = sessions.firstOrNull() ?: return JSONObject()
            .put("status", "재생 중인 미디어 없음")
            .put("hasSession", false)
            .put("isPlaying", false)
            .put("volumePercent", musicVolumePercent())
        val metadata = session.metadata
        val title = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE).orEmpty().take(120)
        val artist = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST).orEmpty().take(120)
        val album = metadata?.getString(android.media.MediaMetadata.METADATA_KEY_ALBUM).orEmpty().take(120)
        val playing = session.playbackState?.state == android.media.session.PlaybackState.STATE_PLAYING
        val payload = JSONObject()
            .put("status", when {
                title.isBlank() && artist.isBlank() -> "미디어 정보를 제공하지 않는 앱"
                playing -> "재생 중"
                else -> "일시 정지"
            })
            .put("title", title)
            .put("artist", artist)
            .put("album", album)
            .put("hasSession", true)
            .put("isPlaying", playing)
            .put("volumePercent", musicVolumePercent())
        val artwork = runCatching {
            metadata?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ART)
                ?: metadata?.getBitmap(android.media.MediaMetadata.METADATA_KEY_ALBUM_ART)
        }.getOrNull()
        artwork?.let { compressArtwork(it)?.let { encoded -> payload.put("artworkJpeg", encoded) } }
        return payload
    }

    private fun adjustMusicVolume(direction: Int) {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
    }

    private fun musicVolumePercent(): Int {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (audio.getStreamVolume(AudioManager.STREAM_MUSIC) * 100 / maximum).coerceIn(0, 100)
    }

    private fun compressArtwork(bitmap: Bitmap): String? {
        val scale = minOf(1f, 96f / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap,
            (bitmap.width * scale).toInt().coerceAtLeast(1), (bitmap.height * scale).toInt().coerceAtLeast(1), true) else bitmap
        return try {
            val output = ByteArrayOutputStream()
            for (quality in listOf(45, 32, 22)) {
                output.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                if (output.size() <= 1_400) return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            }
            null
        } finally {
            if (scaled !== bitmap) scaled.recycle()
        }
    }
}
