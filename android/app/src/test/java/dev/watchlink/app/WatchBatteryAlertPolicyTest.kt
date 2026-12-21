package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchBatteryAlertPolicyTest {
    @Test
    fun alertsAtOrBelowFifteenWhenUnplugged() {
        assertTrue(WatchBatteryAlertPolicy.shouldAlert(15, false, false))
        assertTrue(WatchBatteryAlertPolicy.shouldAlert(5, false, false))
        assertFalse(WatchBatteryAlertPolicy.shouldAlert(16, false, false))
    }

    @Test
    fun avoidsAlertsDuringChargingOrUnknownChargeState() {
        assertFalse(WatchBatteryAlertPolicy.shouldAlert(10, true, false))
        assertFalse(WatchBatteryAlertPolicy.shouldAlert(10, null, false))
    }

    @Test
    fun rearmsAfterChargingOrTwentyTwoPercentAndDoesNotRepeat() {
        assertFalse(WatchBatteryAlertPolicy.shouldAlert(10, false, true))
        assertFalse(WatchBatteryAlertPolicy.shouldRearm(21, false))
        assertTrue(WatchBatteryAlertPolicy.shouldRearm(22, false))
        assertTrue(WatchBatteryAlertPolicy.shouldRearm(10, true))
    }

    @Test
    fun userThresholdIsBoundedAndUsesHysteresis() {
        assertTrue(WatchBatteryAlertPolicy.shouldAlert(10, false, false, 10))
        assertFalse(WatchBatteryAlertPolicy.shouldAlert(11, false, false, 10))
        assertEquals(5, WatchBatteryAlertPolicy.lowThreshold(-1))
        assertEquals(30, WatchBatteryAlertPolicy.lowThreshold(99))
        assertFalse(WatchBatteryAlertPolicy.shouldRearm(16, false, WatchBatteryAlertPolicy.resetThreshold(10)))
        assertTrue(WatchBatteryAlertPolicy.shouldRearm(17, false, WatchBatteryAlertPolicy.resetThreshold(10)))
    }
}
