package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TimerHandoffPolicyTest {
    @Test
    fun restrictsTimerLengthToAndroidAlarmClockRange() {
        assertFalse(TimerHandoffPolicy.accepts(0))
        assertTrue(TimerHandoffPolicy.accepts(1))
        assertTrue(TimerHandoffPolicy.accepts(86_400))
        assertFalse(TimerHandoffPolicy.accepts(86_401))
    }

    @Test
    fun formatsTimerDurationWithoutEmptyUnits() {
        assertEquals("5분", TimerHandoffPolicy.label(300))
        assertEquals("1시간 1초", TimerHandoffPolicy.label(3601))
        assertEquals("1초", TimerHandoffPolicy.label(1))
    }
}
