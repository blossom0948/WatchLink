package dev.watchlink.app

import android.app.Notification
import java.security.MessageDigest

object NotificationGroupPolicy {
    fun shouldMirror(flags: Int): Boolean = flags and Notification.FLAG_GROUP_SUMMARY == 0

    fun stableToken(packageName: String, sourceGroup: String?): String {
        val group = sourceGroup?.takeIf(String::isNotBlank) ?: return ""
        val input = "$packageName\u0000$group".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256").digest(input).take(12)
            .joinToString("") { "%02x".format(it) }
    }
}
