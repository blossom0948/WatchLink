package dev.watchlink.app

internal object WatchBatteryWidgetPolicy {
    const val STALE_AFTER_MS = 15 * 60 * 1000L

    fun isFresh(observedAtMs: Long, nowMs: Long): Boolean =
        observedAtMs > 0 && nowMs >= observedAtMs && nowMs - observedAtMs <= STALE_AFTER_MS

    fun batteryText(level: Int, fresh: Boolean): String =
        if (fresh && level in 0..100) "$level%" else "—"

    fun statusText(fresh: Boolean, charging: Boolean): String = when {
        !fresh -> "WatchLink 연결 후 갱신"
        charging -> "충전 중 · 최근 연결"
        else -> "최근 연결된 상태"
    }
}
