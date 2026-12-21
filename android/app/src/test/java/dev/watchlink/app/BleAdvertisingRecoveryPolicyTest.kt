package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BleAdvertisingRecoveryPolicyTest {
    @Test fun advertisementRetryBackoffIsBounded() {
        assertTrue(BleAdvertisingRecoveryPolicy.retryDelayMs(1) == 1_000L)
        assertTrue(BleAdvertisingRecoveryPolicy.retryDelayMs(2) == 2_000L)
        assertTrue(BleAdvertisingRecoveryPolicy.retryDelayMs(3) == 5_000L)
        assertTrue(BleAdvertisingRecoveryPolicy.retryDelayMs(20) == 15_000L)
    }

    @Test fun restartsOnlyWhenServerIsOpenAndPeerIsGone() {
        assertTrue(BleAdvertisingRecoveryPolicy.shouldRestart(true, false, true, true, true))
        assertFalse(BleAdvertisingRecoveryPolicy.shouldRestart(false, false, true, true, true))
        assertFalse(BleAdvertisingRecoveryPolicy.shouldRestart(true, true, true, true, true))
    }

    @Test fun ignoresRecoveryWhenBluetoothPermissionOrTokenIsInvalid() {
        assertFalse(BleAdvertisingRecoveryPolicy.shouldRestart(true, false, false, true, true))
        assertFalse(BleAdvertisingRecoveryPolicy.shouldRestart(true, false, true, false, true))
        assertFalse(BleAdvertisingRecoveryPolicy.shouldRestart(true, false, true, true, false))
    }
}
