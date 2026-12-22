package dev.watchlink.app

internal object OutboxAckPolicy {
    fun mayAcknowledge(lastAttemptAtMs: Long, expiresAtMs: Long, nowMs: Long): Boolean =
        lastAttemptAtMs > 0L && nowMs >= lastAttemptAtMs && nowMs < expiresAtMs
}
