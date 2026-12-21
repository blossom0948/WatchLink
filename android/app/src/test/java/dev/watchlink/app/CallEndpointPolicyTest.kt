package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CallEndpointPolicyTest {
    @Test fun onlyCurrentTelecomEndpointIdsCanBeSelected() {
        val available = setOf("earpiece-1", "speaker-1", "bluetooth-1")
        assertTrue(CallEndpointPolicy.isAvailable("bluetooth-1", available))
        assertFalse(CallEndpointPolicy.isAvailable("watchlink-custom-endpoint", available))
        assertFalse(CallEndpointPolicy.isAvailable("", available))
    }

    @Test fun endpointSwitchNeedsAnActiveCall() {
        val available = setOf("speaker-1")
        assertTrue(CallEndpointPolicy.canRequest(1, "speaker-1", available))
        assertFalse(CallEndpointPolicy.canRequest(0, "speaker-1", available))
        assertFalse(CallEndpointPolicy.canRequest(1, "stale-endpoint", available))
    }
}
