package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchFaceTransferPolicyTest {
    @Test fun onlyBoundedWatchFacePackagesAreAccepted() {
        assertTrue(WatchFaceTransferPolicy.isAcceptedFile("Series-7.watchface", 1))
        assertTrue(WatchFaceTransferPolicy.isAcceptedFile("FACE.WATCHFACE", 10_000_000))
        assertFalse(WatchFaceTransferPolicy.isAcceptedFile("photo.jpg", 4_000))
        assertFalse(WatchFaceTransferPolicy.isAcceptedFile("empty.watchface", 0))
        assertFalse(WatchFaceTransferPolicy.isAcceptedFile("large.watchface", 10_000_001))
    }

    @Test fun chunkCountUsesThreeThousandByteBoundaries() {
        assertEquals(1, WatchFaceTransferPolicy.chunkCount(1))
        assertEquals(1, WatchFaceTransferPolicy.chunkCount(3_000))
        assertEquals(2, WatchFaceTransferPolicy.chunkCount(3_001))
        assertEquals(3_334, WatchFaceTransferPolicy.chunkCount(10_000_000))
    }
}
