package dev.watchlink.app

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import java.io.File

internal object LocalDataEraser {
    val preferenceFiles = listOf(
        "watchlink_settings",
        "watchlink_trust",
        "watchlink_appearance",
        "watchlink_call_settings",
        "watchlink_message_ledger",
        "watchlink_health",
        "watchlink_watch_battery_widget",
    )

    fun erase(context: Context): String {
        val app = context.applicationContext
        app.stopService(Intent(app, BleLinkService::class.java))
        LinkRuntime.configure(app)
        val outboxFailure = runCatching { LinkRuntime.outbox()?.clearAll() ?: -1 }.getOrDefault(-1) < 0
        LinkRuntime.resetAfterLocalErase()
        val preferenceFailure = preferenceFiles.map { name ->
            runCatching {
                val preferences = app.getSharedPreferences(name, Context.MODE_PRIVATE)
                val cleared = preferences.edit().clear().commit()
                app.deleteSharedPreferences(name)
                !cleared || preferences.all.isNotEmpty()
            }.getOrDefault(true)
        }.any { it }
        val identityFailure = !SecurePairing.eraseLocalIdentity(app)
        val outboxKeyFailure = !DurableMessageOutbox.eraseEncryptionKey()
        val appearanceFailure = !runCatching { File(app.filesDir, "appearance").deleteRecursively() }.getOrDefault(false)
        runCatching { app.cacheDir.deleteRecursively() }
        runCatching { NotificationManagerCompat.from(app).cancelAll() }
        runCatching { WatchBatteryWidgetProvider.clear(app) }
        return if (preferenceFailure || identityFailure || outboxKeyFailure || appearanceFailure || outboxFailure) {
            "일부 로컬 데이터를 지우지 못했습니다. Android 앱 정보에서 앱 저장공간을 확인해 주세요. 시스템 권한은 그대로 유지됩니다."
        } else {
            "WatchLink 로컬 설정·연결 키·미리보기 삭제 완료. Android 시스템 권한과 워치 앱 데이터는 남아 있습니다."
        }
    }
}
