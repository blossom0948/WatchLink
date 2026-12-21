package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WatchAppearancePolicyTest {
    @Test fun appearanceIdentityIsHashedAndStable() {
        val first = WatchAppearanceIdentity.profileKey("trusted-watch-public-key")
        assertEquals(first, WatchAppearanceIdentity.profileKey("trusted-watch-public-key"))
        assertNotEquals(first, WatchAppearanceIdentity.profileKey("another-watch-public-key"))
        assertTrue(first!!.matches(Regex("[a-f0-9]{32}")))
        assertNull(WatchAppearanceIdentity.profileKey(null))
    }

    @Test fun cropValuesStayWithinSafeBounds() {
        val crop = FaceCrop(zoom = 9f, offsetX = -4f, offsetY = 3f).normalized()
        assertEquals(3f, crop.zoom)
        assertEquals(-0.75f, crop.offsetX)
        assertEquals(0.75f, crop.offsetY)
    }
}
