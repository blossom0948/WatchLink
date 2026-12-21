package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsRevisionPolicyTest {
    @Test fun revisionIncreasesEvenWhenTheClockDoesNotAdvance() {
        assertEquals(101L, SettingsRevisionPolicy.next(100, 99))
        assertEquals(200L, SettingsRevisionPolicy.next(100, 200))
    }

    @Test fun staleWrongOriginAndFuturePatchesAreRejected() {
        assertTrue(SettingsRevisionPolicy.accepts("watch", "watch", 11, 10, 11))
        assertFalse(SettingsRevisionPolicy.accepts("watch", "watch", 10, 10, 11))
        assertFalse(SettingsRevisionPolicy.accepts("galaxy", "watch", 11, 10, 11))
        assertFalse(SettingsRevisionPolicy.accepts("watch", "watch", 61_012, 10, 11))
    }
}
