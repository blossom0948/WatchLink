package dev.watchlink.app

internal object BleAdvertisingRecoveryPolicy {
    fun retryDelayMs(attempt: Int): Long = when {
        attempt <= 1 -> 1_000L
        attempt == 2 -> 2_000L
        attempt == 3 -> 5_000L
        else -> 15_000L
    }

    fun shouldRestart(
        serverOpen: Boolean,
        peerConnected: Boolean,
        bluetoothEnabled: Boolean,
        permissionGranted: Boolean,
        tokenCurrent: Boolean,
    ): Boolean = serverOpen && !peerConnected && bluetoothEnabled && permissionGranted && tokenCurrent
}
