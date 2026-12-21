package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchBatteryWidgetPolicyTest {
    @Test fun staleOrFutureBatteryNeverLooksCurrent() {
        val now = 1_000_000L
        assertTrue(WatchBatteryWidgetPolicy.isFresh(now, now))
        assertTrue(WatchBatteryWidgetPolicy.isFresh(now - WatchBatteryWidgetPolicy.STALE_AFTER_MS, now))
        assertFalse(WatchBatteryWidgetPolicy.isFresh(now - WatchBatteryWidgetPolicy.STALE_AFTER_MS - 1, now))
        assertFalse(WatchBatteryWidgetPolicy.isFresh(now + 1, now))
        assertEquals("—", WatchBatteryWidgetPolicy.batteryText(90, false))
    }

    @Test fun displayIncludesOnlyFreshChargeState() {
        assertEquals("47%", WatchBatteryWidgetPolicy.batteryText(47, true))
        assertEquals("충전 중 · 최근 연결", WatchBatteryWidgetPolicy.statusText(true, true))
        assertEquals("WatchLink 연결 후 갱신", WatchBatteryWidgetPolicy.statusText(false, false))
    }
}
