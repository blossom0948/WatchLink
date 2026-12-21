package dev.watchlink.app

internal object SettingsRevisionPolicy {
    fun next(previous: Long, now: Long): Long = maxOf(previous + 1, now).coerceAtLeast(1)

    fun accepts(origin: String, expectedOrigin: String, revision: Long, lastAccepted: Long, now: Long): Boolean =
        origin == expectedOrigin && revision > lastAccepted && revision > 0 && revision <= now + 60_000
}
