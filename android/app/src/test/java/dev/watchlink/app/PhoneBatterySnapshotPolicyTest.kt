package dev.watchlink.app

import android.os.BatteryManager
import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneBatterySnapshotPolicyTest {
    @Test fun scalesAndBoundsBatteryPercentage() {
        assertEquals(50, PhoneBatterySnapshotPolicy.percent(1, 2))
        assertEquals(100, PhoneBatterySnapshotPolicy.percent(9, 8))
        assertEquals(null, PhoneBatterySnapshotPolicy.percent(-1, 100))
        assertEquals(null, PhoneBatterySnapshotPolicy.percent(1, 0))
    }

    @Test fun treatsChargingAndFullAsChargingStates() {
        assertEquals(true, PhoneBatterySnapshotPolicy.isCharging(BatteryManager.BATTERY_STATUS_CHARGING))
        assertEquals(true, PhoneBatterySnapshotPolicy.isCharging(BatteryManager.BATTERY_STATUS_FULL))
        assertEquals(false, PhoneBatterySnapshotPolicy.isCharging(BatteryManager.BATTERY_STATUS_DISCHARGING))
        assertEquals(true, PhoneBatterySnapshotPolicy.isFull(BatteryManager.BATTERY_STATUS_FULL))
        assertEquals(false, PhoneBatterySnapshotPolicy.isFull(BatteryManager.BATTERY_STATUS_CHARGING))
    }
}
