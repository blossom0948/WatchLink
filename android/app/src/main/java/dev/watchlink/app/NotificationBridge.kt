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
import java.util.LinkedHashMap
import java.util.UUID

class NotificationBridge : NotificationListenerService() {
    companion object { @Volatile var active: NotificationBridge? = null }

    private data class MirroredNotification(
        val sourceKey: String,
        val packageName: String,
        val mirrorId: String,
        var lastObservedAtMs: Long,
    )

    private val mirrorLock = Any()
    private val mirroredBySource = LinkedHashMap<String, MirroredNotification>()
    private val sourceByMirror = HashMap<String, MirroredNotification>()
    private val actionLedger = NotificationActionLedger()

    private val maxMirroredNotifications = 256
    private val mirroredNotificationTtlMs = 24 * 60 * 60 * 1000L
    private val snapshotLimit = 40

    override fun onListenerConnected() {
        active = this
        LinkRuntime.configure(applicationContext)
        syncActive()
    }
    override fun onListenerDisconnected() { active = null }
    override fun onDestroy() {
        active = null
        synchronized(mirrorLock) {
            mirroredBySource.clear()
            sourceByMirror.clear()
        }
        actionLedger.clear()
        super.onDestroy()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) { process(sbn) }
    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        val mirrored = forgetSource(sbn.key) ?: return
        sendSecure("notification_remove", JSONObject().put("key", mirrored.mirrorId), ttlMs = 30_000)
    }

    fun syncActive() {
        if (LinkRuntime.service?.isReady() != true) return
        val active = runCatching { activeNotifications?.toList() }.getOrNull() ?: return
        val snapshot = NotificationActionPolicy.latestAllowed(
            notifications = active,
            limit = snapshotLimit,
            postTime = { it.postTime },
            allowed = ::isEligibleForMirror,
        )
        val snapshotId = UUID.randomUUID().toString()
        if (!sendSecure("notification_snapshot_begin", JSONObject().put("snapshotId", snapshotId), ttlMs = 30_000)) return
        var allNotificationsDispatched = true
        snapshot.forEach { if (!process(it, snapshotId)) allNotificationsDispatched = false }
        if (allNotificationsDispatched && sendSecure(
                "notification_snapshot_end", JSONObject().put("snapshotId", snapshotId), ttlMs = 30_000,
            )) {
            retainOnlySources(snapshot.mapTo(HashSet()) { it.key })
        }
    }

    private fun process(sbn: StatusBarNotification, snapshotId: String? = null): Boolean {
        if (!isEligibleForMirror(sbn)) return false
        LinkRuntime.observedPackages.value = LinkRuntime.observedPackages.value + sbn.packageName
        val extras = sbn.notification.extras
        val hideContent = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
            .getBoolean("hide_notification_content", false)
        val mirrorId = candidateMirrorId(sbn)
        val title = if (hideContent) "알림 내용 가림" else
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().take(120)
        val body = if (hideContent) "" else extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty().ifBlank {
                messagingStyleSummary(sbn.notification)
            }
        if (title.isBlank() && body.isBlank()) return false
        val actions = sbn.notification.actions.orEmpty()
        val canReply = actions.any { action ->
            hasTrustedPendingIntent(sbn, action) && NotificationReplyPolicy.supportsTextReply(action.remoteInputs)
        }
        val canMarkRead = actions.any { action ->
            hasTrustedPendingIntent(sbn, action) && NotificationActionPolicy.isMarkReadAction(action.semanticAction)
        }
        val appLabel = runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        }.getOrDefault(sbn.packageName)
        val payload = JSONObject()
            .put("key", mirrorId)
            .put("package", sbn.packageName)
            .put("appLabel", appLabel.take(80))
            .put("groupKey", NotificationGroupPolicy.stableToken(sbn.packageName, sbn.notification.group))
            .put("title", title)
            .put("body", body.take(1000))
            .put("postedAt", sbn.postTime)
            .put("canReply", canReply)
            .put("canMarkRead", canMarkRead)
        if (snapshotId != null) payload.put("snapshotId", snapshotId)
        if (!hideContent) notificationImageJpeg(sbn.notification)?.let { payload.put("imageJpeg", it) }
        val sent = sendSecure("notification", payload)
        if (sent) rememberMirrored(sbn, mirrorId)
        return sent
    }

    private fun isEligibleForMirror(sbn: StatusBarNotification): Boolean {
        val testNotification = WatchLinkTestNotification.isTest(sbn, packageName)
        val allowed = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
            .getStringSet("allowed_packages", emptySet()).orEmpty()
        val hasRenderableContent = getSharedPreferences("watchlink_settings", MODE_PRIVATE)
            .getBoolean("hide_notification_content", false) || run {
                val extras = sbn.notification.extras
                !extras.getCharSequence(Notification.EXTRA_TITLE).isNullOrBlank() ||
                    !extras.getCharSequence(Notification.EXTRA_BIG_TEXT).isNullOrBlank() ||
                    !extras.getCharSequence(Notification.EXTRA_TEXT).isNullOrBlank()
            }
        return hasRenderableContent && NotificationActionPolicy.shouldMirror(
            packageName = sbn.packageName,
            isWatchLinkTest = testNotification,
            isAllowed = sbn.packageName in allowed,
            isSensitive = NotificationAppPolicy.isSensitive(sbn.packageName),
            isOngoing = sbn.isOngoing,
            isServiceCategory = sbn.notification.category == Notification.CATEGORY_SERVICE,
            flags = sbn.notification.flags,
        )
    }

    private fun candidateMirrorId(sbn: StatusBarNotification): String = synchronized(mirrorLock) {
        val now = System.currentTimeMillis()
        pruneMirroredNotifications(now)
        mirroredBySource[sbn.key]?.takeIf { it.packageName == sbn.packageName }?.let {
            it.lastObservedAtMs = now
            return@synchronized it.mirrorId
        }
        "n_${UUID.randomUUID()}"
    }

    private fun rememberMirrored(sbn: StatusBarNotification, mirrorId: String) = synchronized(mirrorLock) {
        val now = System.currentTimeMillis()
        pruneMirroredNotifications(now)
        mirroredBySource.remove(sbn.key)?.let { sourceByMirror.remove(it.mirrorId) }
        val record = MirroredNotification(sbn.key, sbn.packageName, mirrorId, now)
        mirroredBySource[sbn.key] = record
        sourceByMirror[mirrorId] = record
        while (mirroredBySource.size > maxMirroredNotifications) {
            val oldest = mirroredBySource.entries.firstOrNull()?.value ?: break
            mirroredBySource.remove(oldest.sourceKey)
            sourceByMirror.remove(oldest.mirrorId)
        }
    }

    private fun forgetSource(sourceKey: String): MirroredNotification? = synchronized(mirrorLock) {
        val record = mirroredBySource.remove(sourceKey) ?: return@synchronized null
        sourceByMirror.remove(record.mirrorId)
        record
    }

    private fun forgetMirror(mirrorId: String) = synchronized(mirrorLock) {
        val record = sourceByMirror.remove(mirrorId) ?: return@synchronized
        mirroredBySource.remove(record.sourceKey)
    }

    private fun retainOnlySources(sourceKeys: Set<String>) = synchronized(mirrorLock) {
        val excluded = mirroredBySource.values.filter { it.sourceKey !in sourceKeys }
        excluded.forEach {
            mirroredBySource.remove(it.sourceKey)
            sourceByMirror.remove(it.mirrorId)
        }
    }

    private fun pruneMirroredNotifications(now: Long) {
        val expired = mirroredBySource.values.filter { now - it.lastObservedAtMs > mirroredNotificationTtlMs }
        expired.forEach {
            mirroredBySource.remove(it.sourceKey)
            sourceByMirror.remove(it.mirrorId)
        }
    }

    private fun resolveMirroredNotification(mirrorId: String): StatusBarNotification? {
        if (!mirrorId.startsWith("n_") || mirrorId.length > 64) return null
        val record = synchronized(mirrorLock) {
            pruneMirroredNotifications(System.currentTimeMillis())
            sourceByMirror[mirrorId]
        } ?: return null
        val current = runCatching { activeNotifications?.firstOrNull { it.key == record.sourceKey } }.getOrNull()
            ?: return null
        if (current.packageName != record.packageName || !isEligibleForMirror(current)) {
            forgetMirror(mirrorId)
            return null
        }
        return current
    }

    private fun sendSecure(type: String, payload: JSONObject, ttlMs: Long = 5 * 60_000): Boolean {
        val message = Protocol.message(type, payload).put("ttlMs", ttlMs)
        return LinkSendRoutingPolicy.wasAccepted(LinkRuntime.sendTicket(message).stage)
    }

    private fun hasTrustedPendingIntent(sbn: StatusBarNotification, action: Notification.Action): Boolean =
        runCatching { NotificationActionPolicy.mayInvokeOriginalAction(sbn.packageName, action.actionIntent.creatorPackage) }
            .getOrDefault(false)

    @Suppress("DEPRECATION")
    private fun messagingStyleSummary(notification: Notification): String {
        if (Build.VERSION.SDK_INT < 30) return ""
        val rawMessages = notification.extras.getParcelableArray(Notification.EXTRA_MESSAGES) ?: return ""
        val parsedMessages = runCatching {
            Notification.MessagingStyle.Message.getMessagesFromBundleArray(rawMessages)
        }.getOrDefault(emptyList())
        val messages = parsedMessages.mapNotNull { message ->
            val text = message.text?.toString()?.take(500)?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val sender = if (Build.VERSION.SDK_INT >= 28) message.senderPerson?.name?.toString() else message.sender
            sender?.toString() to text
        }
        return NotificationContentPolicy.messagingSummary(messages)
    }

    @Suppress("DEPRECATION")
    private fun notificationImageJpeg(notification: Notification): String? {
        val extras = notification.extras
        val picture = if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_PICTURE, Bitmap::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_PICTURE) as? Bitmap
        }
        val image = picture ?: notificationPictureIcon(notification)?.let(::iconBitmap)
            ?: notificationLargeIcon(notification) ?: return null
        val source = if (maxOf(image.width, image.height) > 256) {
            val scale = 256f / maxOf(image.width, image.height)
            Bitmap.createScaledBitmap(image, (image.width * scale).toInt().coerceAtLeast(1),
                (image.height * scale).toInt().coerceAtLeast(1), true)
        } else image
        val scaled = if (source.width <= 256 && source.height <= 256) source else {
            val scale = 256f / maxOf(source.width, source.height)
            Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1),
                (source.height * scale).toInt().coerceAtLeast(1), true)
        }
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
            if (source !== image && source !== scaled) source.recycle()
            if (picture == null) image.recycle()
        }
    }

    private fun notificationLargeIcon(notification: Notification): Bitmap? {
        val icon = notification.getLargeIcon() ?: return null
        return iconBitmap(icon)
    }

    @Suppress("DEPRECATION")
    private fun notificationPictureIcon(notification: Notification): android.graphics.drawable.Icon? {
        val extras = notification.extras
        return if (Build.VERSION.SDK_INT >= 33) {
            extras.getParcelable(Notification.EXTRA_PICTURE_ICON, android.graphics.drawable.Icon::class.java)
        } else {
            extras.getParcelable(Notification.EXTRA_PICTURE_ICON) as? android.graphics.drawable.Icon
        }
    }

    private fun iconBitmap(icon: android.graphics.drawable.Icon): Bitmap? {
        val drawable = runCatching { icon.loadDrawable(this) }.getOrNull() ?: return null
        val width = drawable.intrinsicWidth.coerceIn(1, 1_024)
        val height = drawable.intrinsicHeight.coerceIn(1, 1_024)
        val scale = minOf(1f, 256f / maxOf(width, height))
        val bitmap = Bitmap.createBitmap((width * scale).toInt().coerceAtLeast(1),
            (height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        drawable.setBounds(0, 0, bitmap.width, bitmap.height)
        drawable.draw(canvas)
        return bitmap
    }

    fun reply(key: String, text: String): String {
        if (key.isBlank() || text.isBlank() || text.length > 1000) return "답장 내용 오류"
        val sbn = resolveMirroredNotification(key) ?: return "원본 알림이 만료되었거나 미러링되지 않았습니다"
        val action = sbn.notification.actions.orEmpty().firstOrNull {
            hasTrustedPendingIntent(sbn, it) && NotificationReplyPolicy.supportsTextReply(it.remoteInputs)
        }
            ?: return "원본 앱 답장 미지원"
        if (action.actionIntent.isImmutable) return "원본 앱 답장 동작이 변경을 허용하지 않습니다"
        if (action.isAuthenticationRequired &&
            (getSystemService(KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceLocked != false)
            return "Galaxy 잠금 해제 필요"
        val remoteInput = action.remoteInputs?.firstOrNull {
            NotificationReplyPolicy.supportsTextReply(it.allowFreeFormInput, it.isDataOnly)
        } ?: return "자유 입력 답장 미지원"
        val dedupeKey = actionLedger.begin(key, "reply", text) ?: return "중복 답장 요청을 차단했습니다"
        val remoteInputs = arrayOf(remoteInput)
        val fillIn = Intent()
        val results = Bundle()
        results.putCharSequence(remoteInput.resultKey, text)
        RemoteInput.addResultsToIntent(remoteInputs, fillIn, results)
        return try {
            action.actionIntent.send(this, 0, fillIn)
            actionLedger.complete(dedupeKey, succeeded = true)
            "원본 앱에 전송 요청됨"
        } catch (_: PendingIntent.CanceledException) {
            actionLedger.complete(dedupeKey, succeeded = false)
            "원본 알림 동작 만료"
        }
    }

    fun snooze(key: String, durationMs: Long): String {
        if (durationMs !in 60_000..86_400_000)
            return "알림 또는 시간 오류"
        val sbn = resolveMirroredNotification(key) ?: return "원본 알림이 만료되었거나 미러링되지 않았습니다"
        val dedupeKey = actionLedger.begin(key, "snooze:${durationMs}") ?: return "중복 요청을 차단했습니다"
        return runCatching {
            snoozeNotification(sbn.key, durationMs)
            actionLedger.complete(dedupeKey, succeeded = true)
            "알림 미루기 요청됨"
        }.getOrElse {
            actionLedger.complete(dedupeKey, succeeded = false)
            "알림을 미루지 못했습니다"
        }
    }

    fun dismiss(key: String): String {
        val sbn = resolveMirroredNotification(key)
            ?: return "원본 알림이 사라졌거나 미러링되지 않았습니다"
        val dedupeKey = actionLedger.begin(key, "dismiss") ?: return "중복 요청을 차단했습니다"
        return runCatching {
            cancelNotification(sbn.key)
            actionLedger.complete(dedupeKey, succeeded = true)
            "Galaxy 알림 지우기 요청됨"
        }.getOrElse {
            actionLedger.complete(dedupeKey, succeeded = false)
            "Galaxy 알림을 지우지 못했습니다"
        }
    }

    fun markRead(key: String): String {
        val sbn = resolveMirroredNotification(key)
            ?: return "원본 알림이 만료되었거나 미러링되지 않았습니다"
        val action = sbn.notification.actions.orEmpty().firstOrNull {
            NotificationActionPolicy.isMarkReadAction(it.semanticAction) && hasTrustedPendingIntent(sbn, it)
        } ?: return "원본 앱에 읽음 처리 동작이 없습니다"
        if (action.isAuthenticationRequired &&
            (getSystemService(KEYGUARD_SERVICE) as? KeyguardManager)?.isDeviceLocked != false)
            return "Galaxy 잠금 해제 필요"
        val dedupeKey = actionLedger.begin(key, "mark_read") ?: return "중복 요청을 차단했습니다"
        return try {
            action.actionIntent.send(this, 0, Intent())
            actionLedger.complete(dedupeKey, succeeded = true)
            "원본 앱에 읽음 처리 요청됨"
        } catch (_: PendingIntent.CanceledException) {
            actionLedger.complete(dedupeKey, succeeded = false)
            "원본 알림 동작 만료"
        }
    }
}
