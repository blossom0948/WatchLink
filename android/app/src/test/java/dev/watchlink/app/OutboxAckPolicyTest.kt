package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OutboxAckPolicyTest {
    @Test fun acknowledgementRequiresAnAttemptAndAnUnexpiredMessage() {
        assertTrue(OutboxAckPolicy.mayAcknowledge(lastAttemptAtMs = 100, expiresAtMs = 500, nowMs = 200))
        assertFalse(OutboxAckPolicy.mayAcknowledge(lastAttemptAtMs = 0, expiresAtMs = 500, nowMs = 200))
        assertFalse(OutboxAckPolicy.mayAcknowledge(lastAttemptAtMs = 300, expiresAtMs = 500, nowMs = 200))
        assertFalse(OutboxAckPolicy.mayAcknowledge(lastAttemptAtMs = 100, expiresAtMs = 200, nowMs = 200))
    }
}
