package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationReplyPolicyTest {
    @Test fun onlyFreeFormTextInputsAreReportedAsReplyCapable() {
        assertTrue(NotificationReplyPolicy.supportsTextReply(allowFreeFormInput = true, dataOnly = false))
        assertFalse(NotificationReplyPolicy.supportsTextReply(allowFreeFormInput = false, dataOnly = false))
        assertFalse(NotificationReplyPolicy.supportsTextReply(allowFreeFormInput = false, dataOnly = true))
        assertFalse(NotificationReplyPolicy.supportsTextReply(allowFreeFormInput = true, dataOnly = true))
    }
}
