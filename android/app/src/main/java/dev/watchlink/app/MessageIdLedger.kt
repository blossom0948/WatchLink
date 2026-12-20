package dev.watchlink.app

import android.content.SharedPreferences
import org.json.JSONObject

internal enum class MessageClaim {
    ACCEPTED,
    DUPLICATE,
    EXPIRED,
    FULL,
    PERSISTENCE_FAILURE,
}

internal interface MessageLedgerStore {
    fun load(): Map<String, Long>
    fun save(values: Map<String, Long>): Boolean
}

internal class SharedPreferencesMessageLedgerStore(
    private val preferences: SharedPreferences,
) : MessageLedgerStore {
    override fun load(): Map<String, Long> {
        val encoded = preferences.getString(KEY, null) ?: return emptyMap()
        return runCatching {
            val json = JSONObject(encoded)
            buildMap {
                val keys = json.keys()
                while (keys.hasNext()) {
                    val id = keys.next()
                    val expiry = json.opt(id) as? Number ?: continue
                    if (id.isNotBlank() && expiry.toDouble().isFinite()) put(id, expiry.toLong())
                }
            }
        }.getOrDefault(emptyMap())
    }

    override fun save(values: Map<String, Long>): Boolean {
        val json = JSONObject()
        values.forEach { (id, expiresAtMs) -> json.put(id, expiresAtMs) }
        return preferences.edit().putString(KEY, json.toString()).commit()
    }

    private companion object {
        const val KEY = "received_message_ids_v1"
    }
}

/** A bounded, restart-safe replay ledger. It stores IDs and expiry only, never message content. */
internal class MessageIdLedger(
    private val store: MessageLedgerStore,
    private val nowMs: () -> Long = System::currentTimeMillis,
    private val capacity: Int = DEFAULT_CAPACITY,
) {
    private val entries = LinkedHashMap<String, Long>().apply { putAll(store.load()) }

    init {
        require(capacity > 0)
    }

    @Synchronized
    fun claim(id: String, expiresAtMs: Long): MessageClaim {
        val now = nowMs()
        if (id.isBlank() || id.toByteArray(Charsets.UTF_8).size > 128 || expiresAtMs <= now) {
            return MessageClaim.EXPIRED
        }
        entries.entries.removeIf { it.value <= now }
        if (entries.containsKey(id)) return MessageClaim.DUPLICATE
        if (entries.size >= capacity) return MessageClaim.FULL

        entries[id] = expiresAtMs
        if (!store.save(entries)) {
            entries.remove(id)
            return MessageClaim.PERSISTENCE_FAILURE
        }
        return MessageClaim.ACCEPTED
    }

    companion object {
        const val DEFAULT_CAPACITY = 16_384
        private const val DEFAULT_TTL_MS = 300_000L

        fun expiration(message: JSONObject): Long? {
            val timestamp = message.opt("timestamp") as? Number ?: return null
            val ttlValue = message.opt("ttlMs")
            val ttl = when (ttlValue) {
                null -> DEFAULT_TTL_MS
                is Number -> ttlValue.toLong().takeIf {
                    ttlValue.toDouble().isFinite() && ttlValue.toDouble() == it.toDouble()
                } ?: return null
                else -> return null
            }
            if (!timestamp.toDouble().isFinite() || timestamp.toDouble() != timestamp.toLong().toDouble()) return null
            return runCatching { Math.addExact(timestamp.toLong(), ttl) }.getOrNull()
        }
    }
}
