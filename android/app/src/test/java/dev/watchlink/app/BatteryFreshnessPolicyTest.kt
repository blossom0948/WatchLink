package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BatteryFreshnessPolicyTest {
    @Test fun sampleIsFreshOnlyInsideTheWindowAndNeverWhenFromTheFuture() {
        val now = 10_000_000L
        assertTrue(BatteryFreshnessPolicy.isFresh(now, now))
        assertTrue(BatteryFreshnessPolicy.isFresh(now - BatteryFreshnessPolicy.DEFAULT_MAX_AGE_MS, now))
        assertFalse(BatteryFreshnessPolicy.isFresh(now - BatteryFreshnessPolicy.DEFAULT_MAX_AGE_MS - 1, now))
        assertFalse(BatteryFreshnessPolicy.isFresh(now + 1, now))
        assertFalse(BatteryFreshnessPolicy.isFresh(null, now))
        assertFalse(BatteryFreshnessPolicy.isFresh(0L, now))
    }
}
