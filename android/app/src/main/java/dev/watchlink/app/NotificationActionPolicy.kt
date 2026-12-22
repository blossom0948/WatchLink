package dev.watchlink.app

import android.app.Notification
import java.security.MessageDigest

internal object NotificationActionPolicy {
    fun shouldMirror(
        packageName: String,
        isWatchLinkTest: Boolean,
        isAllowed: Boolean,
        isSensitive: Boolean,
        isOngoing: Boolean,
        isServiceCategory: Boolean,
        flags: Int,
    ): Boolean {
        if (packageName.isBlank() || isOngoing || isServiceCategory) return false
        if (!isWatchLinkTest && (!isAllowed || isSensitive)) return false
        return NotificationGroupPolicy.shouldMirror(flags)
    }

    fun <T> latestAllowed(
        notifications: Iterable<T>,
        limit: Int,
        postTime: (T) -> Long,
        allowed: (T) -> Boolean,
    ): List<T> {
        if (limit <= 0) return emptyList()
        return notifications.asSequence()
            .filter(allowed)
            .sortedByDescending(postTime)
            .take(limit)
            .toList()
    }

    fun mayInvokeOriginalAction(notificationPackage: String, creatorPackage: String?): Boolean =
        notificationPackage.isNotBlank() && creatorPackage == notificationPackage

    fun isMarkReadAction(semanticAction: Int): Boolean =
        semanticAction == Notification.Action.SEMANTIC_ACTION_MARK_AS_READ
}

/** Short-lived application-action journal to reduce duplicate effects on distinct transport retries. */
internal class NotificationActionLedger(
    private val ttlMs: Long = 60_000,
    private val maxEntries: Int = 256,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    private data class Entry(val firstAtMs: Long, var inFlight: Boolean)
    private val entries = linkedMapOf<String, Entry>()

    @Synchronized
    fun begin(notificationId: String, action: String, payload: String = ""): String? {
        if (notificationId.isBlank() || action.isBlank()) return null
        val digest = MessageDigest.getInstance("SHA-256")
            .digest(payload.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }
        val key = "$notificationId\u0000$action\u0000$digest"
        prune()
        if (key in entries) return null
        entries[key] = Entry(nowMs(), inFlight = true)
        while (entries.size > maxEntries.coerceAtLeast(1)) entries.remove(entries.keys.first())
        return key
    }

    @Synchronized
    fun complete(key: String, succeeded: Boolean) {
        val entry = entries[key] ?: return
        if (succeeded) entry.inFlight = false else entries.remove(key)
    }

    @Synchronized
    fun clear() = entries.clear()

    private fun prune() {
        val now = nowMs()
        val iterator = entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next().value
            if (!entry.inFlight && now - entry.firstAtMs > ttlMs) iterator.remove()
        }
    }
}
