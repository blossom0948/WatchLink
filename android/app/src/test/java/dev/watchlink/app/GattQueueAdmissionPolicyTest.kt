package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GattQueueAdmissionPolicyTest {
    @Test fun overflowIsRejectedInsteadOfReportedAsQueued() {
        assertFalse(GattQueueAdmissionPolicy.canAccept(currentPackets = 1020, incomingPackets = 5))
    }

    @Test fun exactCapacityIsAccepted() {
        assertTrue(GattQueueAdmissionPolicy.canAccept(currentPackets = 1020, incomingPackets = 4))
    }

    @Test fun invalidQueueMeasurementsAreRejected() {
        assertFalse(GattQueueAdmissionPolicy.canAccept(currentPackets = -1, incomingPackets = 1))
        assertFalse(GattQueueAdmissionPolicy.canAccept(currentPackets = 0, incomingPackets = 0))
        assertFalse(GattQueueAdmissionPolicy.canAccept(currentPackets = Int.MAX_VALUE, incomingPackets = 1))
    }
}
