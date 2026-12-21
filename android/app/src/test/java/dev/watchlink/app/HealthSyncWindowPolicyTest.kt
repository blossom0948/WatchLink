package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HealthSyncWindowPolicyTest {
    @Test fun acceptsSupportedSevenAndThirtyDayWindows() {
        val now = 90L * 86_400_000
        assertTrue(HealthSyncWindowPolicy.isWithinWindow(now - 7L * 86_400_000, now, 7))
        assertTrue(HealthSyncWindowPolicy.isWithinWindow(now - 7L * 86_400_000 - 60_000, now, 7))
        assertFalse(HealthSyncWindowPolicy.isWithinWindow(now - 7L * 86_400_000 - 60_001, now, 7))
        assertFalse(HealthSyncWindowPolicy.isWithinWindow(now - 8L * 86_400_000, now, 7))
        assertTrue(HealthSyncWindowPolicy.isWithinWindow(now - 30L * 86_400_000, now, 30))
        assertFalse(HealthSyncWindowPolicy.isWithinWindow(now - 31L * 86_400_000, now, 30))
        assertFalse(HealthSyncWindowPolicy.isWithinWindow(now, now, 14))
    }
}
