package dev.watchlink.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.security.KeyStore
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class RelayAppConfig(
    val baseUrl: String,
    val pairId: String,
    val localDeviceId: String,
    val remoteDeviceId: String,
    val bearerToken: String,
)

object RelayConfigPolicy {
    fun valid(config: RelayAppConfig, allowLocalHttp: Boolean = false): Boolean {
        val url = runCatching { java.net.URI(config.baseUrl) }.getOrNull() ?: return false
        val localHost = url.host in setOf("localhost", "127.0.0.1", "10.0.2.2", "::1")
        val secureScheme = url.scheme.equals("https", true) ||
            (allowLocalHttp && localHost && url.scheme.equals("http", true))
        return secureScheme && url.host != null && url.rawUserInfo == null &&
            url.rawQuery == null && url.rawFragment == null &&
            config.pairId.matches(Regex("[A-Za-z0-9._:-]{1,128}")) &&
            config.localDeviceId.matches(Regex("[A-Za-z0-9._:-]{1,128}")) &&
            config.remoteDeviceId.matches(Regex("[A-Za-z0-9._:-]{1,128}")) &&
            config.localDeviceId != config.remoteDeviceId &&
            config.bearerToken.matches(Regex("[A-Za-z0-9_-]{40,128}"))
    }
}

/** The relay bearer credential is AES-GCM sealed with an Android Keystore key. */
class RelayConfigStore(context: Context) {
    private val appContext = context.applicationContext
    private val preferences = appContext.getSharedPreferences("watchlink_relay", Context.MODE_PRIVATE)
    private val key: SecretKey by lazy(::loadOrCreateKey)

    @Synchronized
    fun load(): RelayAppConfig? = runCatching {
        val tokenBox = Base64.getDecoder().decode(preferences.getString("token_box", null))
        require(tokenBox.size in 29..512)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, tokenBox.copyOfRange(0, 12)))
        cipher.updateAAD("WatchLink-relay-credential-v1".toByteArray())
        val token = cipher.doFinal(tokenBox.copyOfRange(12, tokenBox.size)).toString(Charsets.US_ASCII)
        RelayAppConfig(
            preferences.getString("base_url", "") ?: "",
            preferences.getString("pair_id", "") ?: "",
            preferences.getString("local_device_id", "") ?: "",
            preferences.getString("remote_device_id", "") ?: "",
            token,
        ).takeIf { RelayConfigPolicy.valid(it, allowLocalHttp = BuildConfig.DEBUG) }
    }.getOrNull()

    @Synchronized
    fun save(config: RelayAppConfig): Boolean {
        if (!RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG)) return false
        return runCatching {
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key)
            cipher.updateAAD("WatchLink-relay-credential-v1".toByteArray())
            val sealed = cipher.iv + cipher.doFinal(config.bearerToken.toByteArray(Charsets.US_ASCII))
            preferences.edit()
                .putString("base_url", config.baseUrl.trimEnd('/'))
                .putString("pair_id", config.pairId)
                .putString("local_device_id", config.localDeviceId)
                .putString("remote_device_id", config.remoteDeviceId)
                .putString("token_box", Base64.getEncoder().encodeToString(sealed))
                .commit()
        }.getOrDefault(false)
    }

    @Synchronized
    fun clear(): Boolean = preferences.edit().clear().commit().also { if (it) RelayCiphertextCache(appContext).clear() }

    private fun loadOrCreateKey(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private companion object { const val KEY_ALIAS = "WatchLinkRelayCredentialV1" }
}

data class RelayInboxItem(
    val sequence: Long,
    val logicalMessageId: String,
    val senderDeviceId: String,
    val createdAtMs: Long,
    val expiresAtMs: Long,
    val ciphertext: ByteArray,
)

/** Stores the already encrypted bytes so a retry with the same logical ID is idempotent. */
class RelayCiphertextCache(context: Context) {
    private val preferences = context.applicationContext.getSharedPreferences("watchlink_relay_envelopes", Context.MODE_PRIVATE)

    @Synchronized
    fun getOrCreate(config: RelayAppConfig, message: JSONObject, expiresAtMs: Long, create: () -> ByteArray): ByteArray {
        val id = message.getString("id")
        val key = cacheKey(config, id)
        val now = System.currentTimeMillis()
        preferences.all.keys.filter { it.startsWith("envelope_") }.forEach { existingKey ->
            val cached = runCatching { JSONObject(preferences.getString(existingKey, "{}") ?: "{}") }.getOrNull()
            if (cached != null && cached.optLong("expires_at_ms") in 1..now) {
                preferences.edit().remove(existingKey).apply()
            }
        }
        val stored = preferences.getString(key, null)
        if (stored != null) {
            val existing = JSONObject(stored)
            require(existing.optLong("expires_at_ms") == expiresAtMs) { "logical message ID reused with different expiry" }
            return Base64.getDecoder().decode(existing.getString("ciphertext_b64"))
                .also { require(it.size in 29..8_192) { "cached relay ciphertext is invalid" } }
        }
        val ciphertext = create().also { require(it.size in 29..8_192) }
        val cachedEntries = preferences.all.keys.filter { it.startsWith("envelope_") }
        if (cachedEntries.size >= 128) {
            val oldest = cachedEntries.minByOrNull { entry ->
                runCatching { JSONObject(preferences.getString(entry, "{}") ?: "{}").optLong("expires_at_ms") }
                    .getOrDefault(Long.MAX_VALUE)
            }
            if (oldest != null && oldest != key) preferences.edit().remove(oldest).apply()
        }
        val saved = JSONObject().put("expires_at_ms", expiresAtMs)
            .put("ciphertext_b64", Base64.getEncoder().encodeToString(ciphertext))
        check(preferences.edit().putString(key, saved.toString()).commit()) { "relay ciphertext cache write failed" }
        return ciphertext
    }

    @Synchronized fun remove(config: RelayAppConfig, logicalMessageId: String) {
        preferences.edit().remove(cacheKey(config, logicalMessageId)).apply()
    }

    @Synchronized fun clear() { preferences.edit().clear().commit() }

    private fun cacheKey(config: RelayAppConfig, id: String): String {
        val material = "${config.pairId}\u0000${config.localDeviceId}\u0000${config.remoteDeviceId}\u0000$id"
            .toByteArray(Charsets.UTF_8)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(material)
        return "envelope_" + digest.joinToString("") { "%02x".format(it.toInt() and 0xff) }
    }
}

/** Native authenticated HTTPS client for the durable relay v1 contract. */
class RelayHttpClient(
    private val connectionFactory: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val ciphertextCache: RelayCiphertextCache? = null,
) {
    fun healthProbe(config: RelayAppConfig): Boolean {
        require(RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG))
        val nonce = java.util.UUID.randomUUID().toString()
        val response = request(config.baseUrl + "/healthz?nonce=$nonce", "GET", null, null)
        return response.optBoolean("ok") && response.optString("nonce") == nonce
    }

    fun authenticatedProbe(config: RelayAppConfig): Boolean {
        if (!healthProbe(config)) return false
        inbox(config, after = 0, limit = 1)
        return true
    }

    fun enqueue(config: RelayAppConfig, message: JSONObject, pairing: SecurePairing): JSONObject {
        require(RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG))
        require(Protocol.valid(message))
        val created = message.optLong("timestamp")
        val expires = MessageIdLedger.expiration(message) ?: error("message expiry missing")
        val ciphertext = ciphertextCache?.getOrCreate(config, message, expires) {
            pairing.encryptRelay(message, config.pairId, config.localDeviceId, config.remoteDeviceId)
        } ?: pairing.encryptRelay(message, config.pairId, config.localDeviceId, config.remoteDeviceId)
        return enqueueCiphertext(config, message, ciphertext)
    }

    /** HTTP boundary used by both the paired production path and the loopback contract test. */
    internal fun enqueueCiphertext(config: RelayAppConfig, message: JSONObject, ciphertext: ByteArray): JSONObject {
        require(RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG))
        require(Protocol.valid(message))
        require(ciphertext.size in 29..8_192)
        val created = message.optLong("timestamp")
        val expires = MessageIdLedger.expiration(message) ?: error("message expiry missing")
        val body = JSONObject()
            .put("recipient_device_id", config.remoteDeviceId)
            .put("logical_message_id", message.getString("id"))
            .put("created_at_ms", created)
            .put("ttl_ms", expires - created)
            .put("notification_mode", if (message.optString("type") == "notification") "alert" else "background")
            .put("ciphertext_b64", Base64.getEncoder().encodeToString(ciphertext))
        return request(config.baseUrl + "/v1/envelopes", "POST", config.bearerToken, body)
    }

    fun inbox(config: RelayAppConfig, after: Long? = null, limit: Int = 50): List<RelayInboxItem> {
        require(RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG))
        require(limit in 1..100)
        val afterQuery = after?.let { "&after=$it" } ?: ""
        val response = request(config.baseUrl + "/v1/inbox?limit=$limit$afterQuery", "GET", config.bearerToken, null)
        val messages = response.optJSONArray("messages") ?: JSONArray()
        require(messages.length() <= limit)
        return buildList {
            for (index in 0 until messages.length()) {
                val item = messages.getJSONObject(index)
                val encoded = item.getString("ciphertext_b64")
                require(encoded.length <= 10_924)
                val ciphertext = Base64.getDecoder().decode(encoded)
                require(ciphertext.size in 29..8_192)
                add(RelayInboxItem(item.getLong("sequence"), item.getString("logical_message_id"),
                    item.getString("sender_device_id"), item.getLong("created_at_ms"),
                    item.getLong("expires_at_ms"), ciphertext))
            }
        }
    }

    fun acknowledge(config: RelayAppConfig, item: RelayInboxItem, applied: Boolean): JSONObject {
        require(RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG))
        return request(config.baseUrl + "/v1/acks", "POST", config.bearerToken,
            JSONObject().put("sequence", item.sequence).put("logical_message_id", item.logicalMessageId)
                .put("result", if (applied) "applied" else "rejected"))
    }

    fun revoke(config: RelayAppConfig): JSONObject {
        require(RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG))
        return request(config.baseUrl + "/v1/revoke", "POST", config.bearerToken, JSONObject()).also {
            ciphertextCache?.clear()
        }
    }

    fun removeCached(config: RelayAppConfig, logicalMessageId: String) =
        ciphertextCache?.remove(config, logicalMessageId)

    private fun request(url: String, method: String, bearer: String?, body: JSONObject?): JSONObject {
        val parsed = URL(url)
        require(parsed.protocol == "https" || (BuildConfig.DEBUG && parsed.protocol == "http" &&
            parsed.host in setOf("localhost", "127.0.0.1", "10.0.2.2", "::1")))
        val connection = connectionFactory(parsed)
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 8_000
        connection.readTimeout = 8_000
        connection.requestMethod = method
        connection.setRequestProperty("Accept", "application/json")
        connection.setRequestProperty("Cache-Control", "no-store")
        if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
        if (body != null) {
            connection.doOutput = true
            connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        }
        try {
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val bytes = stream?.use { input ->
                val buffer = ByteArray(16_385)
                val count = input.read(buffer)
                require(count in 0..16_384 && input.read() == -1) { "relay response too large" }
                buffer.copyOf(count)
            } ?: ByteArray(0)
            require(status in 200..299) { "relay_http_$status" }
            require(bytes.isNotEmpty()) { "relay_empty_response" }
            return JSONObject(bytes.toString(Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }
}
