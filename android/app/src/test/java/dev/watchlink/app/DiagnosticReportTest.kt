package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticReportTest {
    @Test
    fun formattedReportContainsCapabilityStateWithoutPersonalPayloads() {
        val report = DiagnosticReport.format(
            DiagnosticSnapshot(
                createdAtMs = 1_800_000_000_000,
                appVersion = "0.6.2",
                appVersionCode = 8,
                androidRelease = "16",
                apiLevel = 36,
                manufacturer = "Samsung",
                model = "Galaxy Test",
                bleSupported = true,
                bluetoothEnabled = true,
                connectPermission = true,
                advertisePermission = true,
                notificationAccess = true,
                allowedNotificationAppCount = 2,
                healthConnectAvailable = true,
                telecomPermission = false,
                watchLinkStatus = "연결 안 됨",
                watchBatteryPercent = null,
                lastSeenAtMs = null,
                usbHostSupported = true,
                usbDeviceCount = 0,
            ),
        )

        assertTrue(report.contains("Health Connect · 사용 가능"))
        assertTrue(report.contains("허용 앱 수 · 2"))
        assertTrue(report.contains("USB Host · 사용 가능"))
        assertTrue(report.contains("전화번호"))
        assertFalse(report.contains("com.example"))
        assertFalse(report.contains("010-"))
        assertFalse(report.contains("HEALTH_SAMPLE"))
    }

    @Test
    fun onlyExplicitWatchLinkReplyActionIsRecognizedAsTestReply() {
        assertTrue(WatchLinkTestNotification.isTestReply("dev.watchlink.TEST_NOTIFICATION_REPLY"))
        assertFalse(WatchLinkTestNotification.isTestReply("other.action"))
        assertFalse(WatchLinkTestNotification.isTestReply(null))
    }
}
