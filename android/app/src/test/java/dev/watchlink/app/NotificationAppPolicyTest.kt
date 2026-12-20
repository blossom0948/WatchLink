package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationAppPolicyTest {
    @Test
    fun sensitivePackageNamesAreExcludedAndOrdinaryAppsRemainSelectable() {
        assertTrue(NotificationAppPolicy.isSensitive("com.example.bankapp"))
        assertTrue(NotificationAppPolicy.isSensitive("com.example.authenticator"))
        assertTrue(NotificationAppPolicy.isSensitive("com.example.wallet"))
        assertFalse(NotificationAppPolicy.isSensitive("com.kakao.talk"))
        assertFalse(NotificationAppPolicy.isSensitive("com.samsung.android.messaging"))
    }
}
