package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Test

class NotificationContentPolicyTest {
    @Test fun messagingSummaryKeepsLatestThreeAndNamesSenders() {
        assertEquals("B: two\nthree\nC: four", NotificationContentPolicy.messagingSummary(listOf(
            "A" to "one", "B" to "two", null to "three", "C" to "four",
        )))
    }

    @Test fun emptyMessagesAreIgnoredAndOutputIsBounded() {
        assertEquals("X: hi", NotificationContentPolicy.messagingSummary(listOf(
            "X" to " ", "X" to "hi",
        )))
        assertEquals(5, NotificationContentPolicy.messagingSummary(listOf(null to "123456"), maxChars = 5).length)
    }
}
