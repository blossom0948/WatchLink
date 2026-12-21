package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MessageComposePolicyTest {
    @Test fun normalizesPhoneNumbersAndRejectsServiceCodes() {
        assertEquals("+821012345678", MessageComposePolicy.normalizeNumber("+82 10-1234-5678"))
        assertEquals("01012345678", MessageComposePolicy.normalizeNumber("010 1234 5678"))
        assertNull(MessageComposePolicy.normalizeNumber("119"))
        assertNull(MessageComposePolicy.normalizeNumber("*67 01012345678"))
        assertNull(MessageComposePolicy.normalizeNumber("010abc1234"))
        assertNull(MessageComposePolicy.normalizeNumber("+82+1012345678"))
    }

    @Test fun trimsBodyAndBoundsPayload() {
        assertEquals("안녕하세요", MessageComposePolicy.normalizeBody("  안녕하세요  "))
        assertNull(MessageComposePolicy.normalizeBody("  "))
        assertNull(MessageComposePolicy.normalizeBody("x".repeat(1001)))
    }
}
