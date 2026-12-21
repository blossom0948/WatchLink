package dev.watchlink.app

import org.junit.Assert.assertTrue
import org.junit.Test

class LocalDataEraserTest {
    @Test fun erasePlanCoversPairingAppearanceAndUserSettings() {
        assertTrue(LocalDataEraser.preferenceFiles.containsAll(listOf(
            "watchlink_settings",
            "watchlink_trust",
            "watchlink_appearance",
            "watchlink_call_settings",
            "watchlink_message_ledger",
            "watchlink_watch_battery_widget",
        )))
    }
}
