package dev.watchlink.app

object BatteryFreshnessPolicy {
    const val DEFAULT_MAX_AGE_MS = 15 * 60_000L

    fun isFresh(sampleAtMs: Long?, nowMs: Long, maxAgeMs: Long = DEFAULT_MAX_AGE_MS): Boolean {
        if (sampleAtMs == null || sampleAtMs <= 0L || nowMs < sampleAtMs || maxAgeMs < 0L) return false
        return nowMs - sampleAtMs <= maxAgeMs
    }
}
