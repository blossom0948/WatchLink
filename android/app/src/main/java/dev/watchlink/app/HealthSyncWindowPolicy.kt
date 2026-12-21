package dev.watchlink.app

internal object HealthSyncWindowPolicy {
    private const val DAY_MS = 86_400_000L

    fun isSupported(days: Int): Boolean = days == 7 || days == 30

    fun isWithinWindow(startMs: Long, nowMs: Long, days: Int): Boolean =
        isSupported(days) && startMs > 0 && startMs >= nowMs - days * DAY_MS - 60_000 && startMs <= nowMs + 60_000
}
