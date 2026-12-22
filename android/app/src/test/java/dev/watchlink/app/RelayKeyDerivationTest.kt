package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class RelayKeyDerivationTest {
    @Test fun stablePairKeyIsSymmetricAndPairScoped() {
        val shared = ByteArray(32) { (it + 1).toByte() }
        val first = byteArrayOf(4) + ByteArray(32) { 1 } + ByteArray(32) { 2 }
        val second = byteArrayOf(4) + ByteArray(32) { 3 } + ByteArray(32) { 4 }
        val forward = RelayKeyDerivation.derive(shared, first, second, "pair-alpha")
        val reverse = RelayKeyDerivation.derive(shared, second, first, "pair-alpha")
        assertEquals(forward.toHex(), reverse.toHex())
        assertEquals("0f18e1c8de3e1859eadc894006ee5ecb1d342177b5dcc35c74ed388d5c193977", forward.toHex())
        assertNotEquals(forward.toHex(), RelayKeyDerivation.derive(shared, first, second, "another-pair").toHex())
    }

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it.toInt() and 0xff) }
}
