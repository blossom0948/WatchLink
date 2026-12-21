package dev.watchlink.app

import android.os.BatteryManager

internal object PhoneBatterySnapshotPolicy {
    fun percent(level: Int, scale: Int): Int? {
        if (level < 0 || scale <= 0) return null
        return (level * 100 / scale).coerceIn(0, 100)
    }

    fun isCharging(status: Int): Boolean =
        status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

    fun isFull(status: Int): Boolean = status == BatteryManager.BATTERY_STATUS_FULL
}
