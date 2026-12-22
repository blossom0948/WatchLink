package dev.watchlink.app

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationActionPolicyTest {
    @Test
    fun watchLinkTestActionIsAllowedButSensitiveAndUnapprovedSourcesAreRejected() {
        assertTrue(NotificationActionPolicy.shouldMirror(
            "dev.watchlink.app", isWatchLinkTest = true, isAllowed = false, isSensitive = true,
            isOngoing = false, isServiceCategory = false, flags = 0,
        ))
        assertFalse(NotificationActionPolicy.shouldMirror(
            "com.example.bank", isWatchLinkTest = false, isAllowed = true, isSensitive = true,
            isOngoing = false, isServiceCategory = false, flags = 0,
        ))
        assertFalse(NotificationActionPolicy.shouldMirror(
            "com.example.chat", isWatchLinkTest = false, isAllowed = false, isSensitive = false,
            isOngoing = false, isServiceCategory = false, flags = 0,
        ))
    }

    @Test
    fun ongoingServiceAndGroupSummaryAreRejected() {
        assertFalse(NotificationActionPolicy.shouldMirror(
            "com.example.chat", false, true, false, true, false, 0,
        ))
        assertFalse(NotificationActionPolicy.shouldMirror(
            "com.example.chat", false, true, false, false, true, 0,
        ))
        assertFalse(NotificationActionPolicy.shouldMirror(
            "com.example.chat", false, true, false, false, false, Notification.FLAG_GROUP_SUMMARY,
        ))
    }

    @Test
    fun snapshotFiltersBeforeApplyingTheNewestLimit() {
        val visible = NotificationActionPolicy.latestAllowed(
            notifications = listOf("private-new", "allowed-old", "allowed-new"),
            limit = 2,
            postTime = { if (it == "private-new") 300L else if (it == "allowed-new") 200L else 100L },
            allowed = { !it.startsWith("private") },
        )
        assertEquals(listOf("allowed-new", "allowed-old"), visible)
    }

    @Test
    fun originalPendingIntentMustBeOwnedBySourcePackage() {
        assertTrue(NotificationActionPolicy.mayInvokeOriginalAction("com.example.chat", "com.example.chat"))
        assertFalse(NotificationActionPolicy.mayInvokeOriginalAction("com.example.chat", "android"))
        assertFalse(NotificationActionPolicy.mayInvokeOriginalAction("com.example.chat", null))
        assertFalse(NotificationActionPolicy.mayInvokeOriginalAction("", "com.example.chat"))
    }

    @Test
    fun readActionMustCarryThePlatformSemantic() {
        assertTrue(NotificationActionPolicy.isMarkReadAction(Notification.Action.SEMANTIC_ACTION_MARK_AS_READ))
        assertFalse(NotificationActionPolicy.isMarkReadAction(Notification.Action.SEMANTIC_ACTION_REPLY))
    }

    @Test
    fun duplicateSideEffectsAreBlockedAndFailedDispatchCanRetry() {
        var now = 1_000L
        val ledger = NotificationActionLedger(ttlMs = 500, nowMs = { now })
        val first = ledger.begin("n-1", "dismiss")
        assertNotNull(first)
        assertNull(ledger.begin("n-1", "dismiss"))
        ledger.complete(first!!, succeeded = false)
        val retry = ledger.begin("n-1", "dismiss")
        assertNotNull(retry)
        ledger.complete(retry!!, succeeded = true)
        assertNull(ledger.begin("n-1", "dismiss"))
        now += 501
        assertNotNull(ledger.begin("n-1", "dismiss"))
    }
}
