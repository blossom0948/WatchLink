package dev.watchlink.app

import android.app.KeyguardManager
import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.graphics.Bitmap
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Base64
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.UUID

class NotificationBridge : NotificationListenerService() {
    companion object { @Volatile var active: NotificationBridge? = null }

    override fun onListenerConnected() {
        active = this
        syncActive()
    }
    override fun onListenerDisconnected() { active = null }
    override fun onDestroy() { active = null; super.onDestroy() }

    override fun onNotificationPosted(sbn: StatusBarNotification) { process(sbn) }
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        LinkRuntime.send("notification_remove", JSONObject().put("key", sbn.key))
    }

    fun syncActive() {
        if (LinkRuntime.service?.isReady() != true) return
        val snapshot = runCatching { activeNotifications?.sortedByDescending { it.postTime }?.take(40) }
            .getOrNull() ?: return
        val snapshotId = UUID.randomUUID().toString()
        LinkRuntime.send("notification_snapshot_begin", JSONObject().put("snapshotId", snapshotId), ttlMs = 30_000)
        snapshot.forEach { process(it, snapshotId) }
        LinkRuntime.send("notification_snapshot_end", JSONObject().put("snapshotId", snapshotId), ttlMs = 30_000)
    }

    private fun process(sbn: StatusBarNotification, snapshotId: String? = null) {
        val testNotification = WatchLinkTestNotification.isTest(sbn, packageName)
        if (!testNotification && NotificationAppPolicy.isSensitive(sbn.packageName)) return
        LinkRuntime.observedPackages.value = LinkRuntime.observedPackages.value + sbn.packageName
        val prefs = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
        val allowed = prefs.getStringSet("allowed_packages", emptySet()).orEmpty()
        if (!testNotification && sbn.packageName !in allowed) return
        if (sbn.isOngoing || sbn.notification.category == Notification.CATEGORY_SERVICE) return
        if (!NotificationGroupPolicy.shouldMirror(sbn.notification.flags)) return
        val extras = sbn.notification.extras
        val hideContent = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
            .getBoolean("hide_notification_content", false)
        val title = if (hideContent) "알림 내용 가림" else
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().take(120)
        val body = if (hideContent) "" else extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && body.isBlank()) return
        val actions = sbn.notification.actions.orEmpty()
        val canReply = actions.any { NotificationReplyPolicy.supportsTextReply(it.remoteInputs) }
        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        val payload = JSONObject()
            .put("key", sbn.key)
            .put("package", sbn.packageName)
            .put("appLabel", appLabel.take(80))
            .put("groupKey", NotificationGroupPolicy.stableToken(sbn.packageName, sbn.notification.group))
            .put("title", title)
            .put("body", body.take(1000))
            .put("postedAt", sbn.postTime)
            .put("canReply", canReply)
        if (snapshotId != null) payload.put("snapshotId", snapshotId)
        if (!hideContent) notificationImageJpeg(sbn.notification)?.let { payload.put("imageJpeg", it) }
        LinkRuntime.send("notification", payload)
    }

    @Suppress("DEPRECATION")
    private fun notificationImageJpeg(notification: Notification): String? {
        val extras = notification.extras
        val image = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_PICTURE) as? Bitmap
        } ?: return null
        val longestSide = maxOf(image.width, image.height)
        val scaled = if (longestSide > 256) {
            val scale = 256f / longestSide
            Bitmap.createScaledBitmap(image, (image.width * scale).toInt().coerceAtLeast(1),
                (image.height * scale).toInt().coerceAtLeast(1), true)
        } else image
        return try {
            val output = ByteArrayOutputStream()
            for (quality in listOf(58, 45, 32)) {
                output.reset()
                scaled.compress(Bitmap.CompressFormat.JPEG, quality, output)
                if (output.size() <= 3_000) return Base64.encodeToString(output.toByteArray(), Base64.NO_WRAP)
            }
            null
        } finally {
            if (scaled !== image) scaled.recycle()
        }
    }

    fun reply(key: String, text: String): String {
        if (key.isBlank() || text.isBlank() || text.length > 1000) return "답장 내용 오류"
        val sbn = activeNotifications?.firstOrNull { it.key == key } ?: return "원본 알림 만료"
        val testNotification = WatchLinkTestNotification.isTest(sbn, packageName)
        val allowed = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
            .getStringSet("allowed_packages", emptySet()).orEmpty()
        if (!testNotification && sbn.packageName !in allowed) return "앱 허용 필요"
        val action = sbn.notification.actions.orEmpty().firstOrNull {
            NotificationReplyPolicy.supportsTextReply(it.remoteInputs)
        }
            ?: return "원본 앱 답장 미지원"
        if (action.isAuthenticationRequired && (getSystemService(KEYGUARD_SERVICE) as KeyguardManager).isDeviceLocked)
            return "Galaxy 잠금 해제 필요"
        val remoteInput = action.remoteInputs?.firstOrNull {
            NotificationReplyPolicy.supportsTextReply(it.allowFreeFormInput, it.isDataOnly)
        } ?: return "자유 입력 답장 미지원"
        val remoteInputs = arrayOf(remoteInput)
        val fillIn = Intent()
        val results = Bundle()
        results.putCharSequence(remoteInput.resultKey, text)
        RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
        return try {
            action.actionIntent.send(this, 0, fillIn)
            "원본 앱에 전송 요청됨"
        } catch (_: PendingIntent.CanceledException) { "원본 알림 동작 만료" }
    }

    fun snooze(key: String, durationMs: Long): String {
        if (durationMs !in 60_000..86_400_000 || activeNotifications?.none { it.key == key } != false)
            return "알림 또는 시간 오류"
        snoozeNotification(key, durationMs)
        return "알림 미루기 요청됨"
    }

    fun dismiss(key: String): String {
        if (key.isBlank() || key.length > 512 || activeNotifications?.none { it.key == key } != false)
            return "알림이 이미 사라졌거나 접근할 수 없습니다"
        return runCatching {
            cancelNotification(key)
            "Galaxy 알림 지우기 요청됨"
        }.getOrElse { "Galaxy 알림을 지우지 못했습니다" }
    }
}
