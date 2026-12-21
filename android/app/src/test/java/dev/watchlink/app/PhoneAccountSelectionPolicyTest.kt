package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PhoneAccountSelectionPolicyTest {
    @Test fun selectedAccountMustStillBeAvailable() {
        assertEquals("sim-b", PhoneAccountSelectionPolicy.preferredKey("sim-b", listOf("sim-a", "sim-b")))
        assertNull(PhoneAccountSelectionPolicy.preferredKey("removed-sim", listOf("sim-a", "sim-b")))
        assertNull(PhoneAccountSelectionPolicy.preferredKey(null, listOf("sim-a")))
    }
}
