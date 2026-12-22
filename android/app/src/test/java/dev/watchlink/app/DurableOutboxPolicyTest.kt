package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DurableOutboxPolicyTest {
    @Test fun acknowledgementsAndApplicationResultsOutrankSnapshots() {
        assertTrue(DurableOutboxPolicy.priority("ack") > DurableOutboxPolicy.priority("notification"))
        assertTrue(DurableOutboxPolicy.priority("health_ack") > DurableOutboxPolicy.priority("notification"))
    }

    @Test fun notificationSnapshotMessagesKeepOneOrderedPriorityClass() {
        val priorities = listOf("notification_snapshot_begin", "notification", "notification_remove", "notification_snapshot_end")
            .map(DurableOutboxPolicy::priority)
        assertEquals(listOf(70, 70, 70, 70), priorities)
    }

    @Test fun retryDelayIsBoundedAndBacksOff() {
        assertEquals(1_000, DurableOutboxPolicy.retryDelayMs(1, 1_000))
        assertEquals(2_000, DurableOutboxPolicy.retryDelayMs(2, 1_000))
        assertEquals(60_000, DurableOutboxPolicy.retryDelayMs(20, 1_000))
        assertEquals(800, DurableOutboxPolicy.retryDelayMs(1, 800))
        assertEquals(1_200, DurableOutboxPolicy.retryDelayMs(1, 1_200))
    }

    @Test fun onlyReplaceableSnapshotsAreCoalesced() {
        assertTrue(DurableOutboxPolicy.coalesce("battery"))
        assertTrue(DurableOutboxPolicy.coalesce("call_state"))
        assertTrue(!DurableOutboxPolicy.coalesce("notification"))
        assertTrue(!DurableOutboxPolicy.coalesce("notification_remove"))
        assertTrue(!DurableOutboxPolicy.coalesce("health"))
    }
}
