package dev.watchlink.app

import android.app.Notification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationGroupPolicyTest {
    @Test
    fun suppressesPlatformGroupSummariesAndKeepsChildren() {
        assertFalse(NotificationGroupPolicy.shouldMirror(Notification.FLAG_GROUP_SUMMARY))
        assertTrue(NotificationGroupPolicy.shouldMirror(0))
    }

    @Test
    fun makesStableOpaqueGroupTokens() {
        val first = NotificationGroupPolicy.stableToken("chat.app", "conversation-123")
        assertEquals(first, NotificationGroupPolicy.stableToken("chat.app", "conversation-123"))
        assertTrue(first.length == 24)
        assertTrue(first != NotificationGroupPolicy.stableToken("chat.app", "conversation-124"))
        assertTrue(first != NotificationGroupPolicy.stableToken("mail.app", "conversation-123"))
    }
}
