package dev.watchlink.app

import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class ProtocolTest {
    @Test fun dialRequestAcceptsPhoneCharactersAndBlocksEmergencyNumbers() {
        assertEquals("+821012345678", DialRequestNotifier.normalizeNumber("+82 10-1234-5678"))
        assertNull(DialRequestNotifier.normalizeNumber("119"))
        assertNull(DialRequestNotifier.normalizeNumber("112"))
        assertNull(DialRequestNotifier.normalizeNumber("12"))
        assertNull(DialRequestNotifier.normalizeNumber("010ABC1234"))
        assertNull(DialRequestNotifier.normalizeNumber("*67 01012345678"))
        assertNull(DialRequestNotifier.normalizeNumber("#31#+821012345678"))
        assertNull(DialRequestNotifier.normalizeNumber("+82+1012345678"))
        assertEquals("01012345678", DialRequestNotifier.normalizeNumber("010 1234 5678"))
    }

    @Test fun fragmentsRoundTripOutOfOrder() {
        val original = ByteArray(4096) { (it % 251).toByte() }
        val packets = Fragmenter(20).split(original)
        val reader = Reassembler()
        var result: ByteArray? = null
        for (packet in packets.reversed()) result = reader.accept(packet) ?: result
        assertArrayEquals(original, result)
    }

    @Test fun fragmentsRespectMtu23And185PacketLimits() {
        val original = ByteArray(8192) { (it % 239).toByte() }
        for (packetLimit in listOf(20, 185)) {
            val packets = Fragmenter(packetLimit).split(original)
            assertTrue(packets.all { it.size <= packetLimit })
            val reader = Reassembler()
            var rebuilt: ByteArray? = null
            packets.forEach { packet -> rebuilt = reader.accept(packet) ?: rebuilt }
            assertArrayEquals(original, rebuilt)
        }
    }

    @Test fun duplicateAndConflictingFragments() {
        val packets = Fragmenter(20).split(ByteArray(30) { it.toByte() })
        val reader = Reassembler()
        assertNull(reader.accept(packets[0]))
        assertNull(reader.accept(packets[0]))
        val changed = packets[0].clone().also { it[8] = 100 }
        try { reader.accept(changed); fail("must reject changed duplicate") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun expiredCommandRejected() {
        val message = JSONObject().put("version", 1).put("id", "x")
            .put("type", "reply").put("payload", JSONObject())
            .put("timestamp", 1).put("ttlMs", 1000)
        assertFalse(Protocol.valid(message, 2002))
    }

    @Test fun checkedInJsonFixturesUseCurrentV1Envelope() {
        val current = File(System.getProperty("user.dir") ?: ".").absoluteFile
        val ancestors = sequence {
            var directory: File? = current
            while (directory != null) {
                yield(directory)
                directory = directory.parentFile
            }
        }
        val start = ancestors.firstOrNull { File(it, "protocol/fixtures/v1/hello.json").isFile }
            ?: error("Cannot locate repository protocol fixtures")
        val directory = File(start, "protocol/fixtures/v1")
        val fixtures = directory.listFiles { file -> file.extension == "json" }?.sortedBy { it.name }.orEmpty()
        assertTrue("expected the full v1 message fixture suite", fixtures.size >= 17)
        fixtures.forEach { file ->
            val message = JSONObject(file.readText())
            assertTrue("invalid fixture ${file.name}", Protocol.valid(message, 1_700_000_000_000L))
        }
    }

    @Test fun malformedEnvelopeAndOutOfRangeTTLAreRejected() {
        val base = JSONObject().put("version", 1).put("id", "id-1")
            .put("type", "ping").put("timestamp", 1_700_000_000_000L).put("payload", JSONObject())
        assertTrue(Protocol.valid(base, 1_700_000_000_000L))
        assertFalse(Protocol.valid(JSONObject(base.toString()).put("ttlMs", 0), 1_700_000_000_000L))
        assertFalse(Protocol.valid(JSONObject(base.toString()).put("payload", "text"), 1_700_000_000_000L))
        assertFalse(Protocol.valid(JSONObject(base.toString()).put("type", "unknown_v1_message"), 1_700_000_000_000L))
    }

    @Test fun optionalHelloCapabilitiesRemainV1Compatible() {
        val now = System.currentTimeMillis()
        val legacyHello = Protocol.message("hello", JSONObject()
            .put("publicKey", "legacy-key-placeholder")
            .put("nonce", "legacy-nonce-placeholder"))
        val currentHello = Protocol.message("hello", JSONObject()
            .put("publicKey", "v8-key-placeholder")
            .put("nonce", "v8-nonce-placeholder")
            .put("capabilities", org.json.JSONArray(listOf("durable_outbox_v1", "app_ack_v1"))))
        assertTrue(Protocol.valid(legacyHello, now))
        assertTrue(Protocol.valid(currentHello, now))
        val markRead = Protocol.message("notification_mark_read", JSONObject().put("key", "n_opaque"))
        assertTrue(Protocol.valid(markRead, now))
        assertTrue(SendTicketStage.QUEUED.rank < SendTicketStage.TRANSPORT_DISPATCHED.rank)
        assertTrue(SendTicketStage.TRANSPORT_DISPATCHED.rank < SendTicketStage.PEER_RECEIVED.rank)
        assertTrue(SendTicketStage.PEER_RECEIVED.rank < SendTicketStage.REMOTE_RESULT.rank)
    }

    @Test fun relayConfigIsAValidShortLivedV1Message() {
        val message = Protocol.message("relay_config", JSONObject()
            .put("baseUrl", "https://relay.example.test")
            .put("pairId", "pair-1")
            .put("galaxyDeviceId", "galaxy")
            .put("watchDeviceId", "watch")
            .put("watchToken", "A".repeat(43))).put("ttlMs", 120_000)
        assertTrue(Protocol.valid(message))
        assertFalse(Protocol.valid(JSONObject(message.toString()).put("type", "untrusted_config")))
    }

    @Test fun reassemblerBoundsUntrustedFragmentState() {
        val reader = Reassembler()
        fun firstFragment(id: Int, total: Int): ByteArray = java.nio.ByteBuffer.allocate(9)
            .putInt(id).putShort(0.toShort()).putShort(total.toShort()).put(1).array()
        try { reader.accept(firstFragment(100, 8193)); fail("oversized fragment count must reject") }
        catch (_: IllegalArgumentException) { }
        repeat(8) { assertNull(reader.accept(firstFragment(it, 2))) }
        try { reader.accept(firstFragment(99, 2)); fail("pending state must be bounded") }
        catch (_: IllegalArgumentException) { }
    }

    @Test fun reassemblerExpiresOldPartialMessages() {
        var now = 1_000L
        val reader = Reassembler { now }
        fun firstFragment(id: Int): ByteArray = java.nio.ByteBuffer.allocate(9)
            .putInt(id).putShort(0.toShort()).putShort(2.toShort()).put(1).array()
        repeat(8) { assertNull(reader.accept(firstFragment(it))) }
        now += 15_001
        assertNull(reader.accept(firstFragment(99)))
    }

    @Test fun crossPlatformPairingVector() {
        val shared = (1..32).map { it.toByte() }.toByteArray()
        val first = byteArrayOf(4) + ByteArray(32) { 1 } + ByteArray(32) { 2 }
        val second = byteArrayOf(4) + ByteArray(32) { 3 } + ByteArray(32) { 4 }
        val firstNonce = ByteArray(16) { 5 }
        val secondNonce = ByteArray(16) { 6 }
        val one = PairDerivation.derive(shared, first, firstNonce, second, secondNonce)
        val two = PairDerivation.derive(shared, second, secondNonce, first, firstNonce)
        assertEquals("cb7dde7fa15c24c561f7a7b5d9afd15ddc6220ea8b48cac3b2e029c7d7880a56", one.key.hex())
        assertEquals("548913", one.sas)
        assertArrayEquals(one.key, two.key)
        assertEquals(one.sas, two.sas)
    }
}
