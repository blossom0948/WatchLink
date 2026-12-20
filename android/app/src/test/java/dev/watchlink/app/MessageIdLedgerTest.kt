package dev.watchlink.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MessageIdLedgerTest {
    @Test
    fun duplicateRemainsSuppressedAfterLedgerRecreation() {
        var now = 10_000L
        val store = MemoryStore()
        val firstProcess = MessageIdLedger(store, { now })
        assertEquals(MessageClaim.ACCEPTED, firstProcess.claim("command-1", 20_000))

        val restartedProcess = MessageIdLedger(store, { now })
        assertEquals(MessageClaim.DUPLICATE, restartedProcess.claim("command-1", 20_000))

        now = 20_000
        assertEquals(MessageClaim.EXPIRED, restartedProcess.claim("command-1", 20_000))
    }

    @Test
    fun expiredEntriesAreRemovedBeforeCapacityCheck() {
        var now = 100L
        val store = MemoryStore()
        val ledger = MessageIdLedger(store, { now }, capacity = 1)
        assertEquals(MessageClaim.ACCEPTED, ledger.claim("old", 101))
        assertEquals(MessageClaim.FULL, ledger.claim("new", 500))
        now = 101
        assertEquals(MessageClaim.ACCEPTED, ledger.claim("new", 500))
    }

    @Test
    fun failedPersistenceDoesNotClaimMessage() {
        val store = MemoryStore().apply { failWrites = true }
        val ledger = MessageIdLedger(store, { 100L })
        assertEquals(MessageClaim.PERSISTENCE_FAILURE, ledger.claim("command-2", 200))
        assertTrue(store.values.isEmpty())
    }

    @Test
    fun calculatesMessageExpirationSafely() {
        assertEquals(1_300_000L, MessageIdLedger.expiration(
            JSONObject().put("timestamp", 1_000_000).put("ttlMs", 300_000),
        ))
        assertNull(MessageIdLedger.expiration(
            JSONObject().put("timestamp", Long.MAX_VALUE).put("ttlMs", 300_000),
        ))
    }

    private class MemoryStore : MessageLedgerStore {
        val values = mutableMapOf<String, Long>()
        var failWrites = false

        override fun load(): Map<String, Long> = values.toMap()

        override fun save(values: Map<String, Long>): Boolean {
            if (failWrites) return false
            this.values.clear()
            this.values.putAll(values)
            return true
        }
    }
}
