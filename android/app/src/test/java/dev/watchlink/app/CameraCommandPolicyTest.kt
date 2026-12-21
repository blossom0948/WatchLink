package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CameraCommandPolicyTest {
    @Test fun shutterTimersAndCameraSelectorsAreAllowlisted() {
        assertTrue(CameraCommandPolicy.accepts("shutter", 0))
        assertTrue(CameraCommandPolicy.accepts("shutter", 3))
        assertTrue(CameraCommandPolicy.accepts("shutter", 10))
        assertFalse(CameraCommandPolicy.accepts("shutter", 30))
        assertTrue(CameraCommandPolicy.accepts("lens_front", 0))
        assertTrue(CameraCommandPolicy.accepts("lens_back", 0))
        assertFalse(CameraCommandPolicy.accepts("lens_front", 3))
        assertFalse(CameraCommandPolicy.accepts("focus", 0))
    }
}
