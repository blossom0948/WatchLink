package dev.watchlink.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import org.json.JSONObject
import java.math.BigInteger
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.KeyStore
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** A local app identity. Only the public half leaves the Android Keystore. */
class SecurePairing(private val context: Context) {
    companion object {
        private const val IDENTITY_ALIAS = "WatchLinkIdentityV1"

        fun eraseLocalIdentity(context: Context): Boolean = runCatching {
            val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            if (store.containsAlias(IDENTITY_ALIAS)) store.deleteEntry(IDENTITY_ALIAS)
            val preferences = context.getSharedPreferences("watchlink_trust", Context.MODE_PRIVATE)
            val cleared = preferences.edit().clear().commit()
            context.deleteSharedPreferences("watchlink_trust")
            cleared && preferences.all.isEmpty()
        }.getOrDefault(false)
    }

    private val keyPair: KeyPair = loadKey()
    private val publicBytes = rawPublic(keyPair.public as ECPublicKey)
    private val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }
    private val preferences = context.getSharedPreferences("watchlink_trust", Context.MODE_PRIVATE)
    private var peerPublic: ByteArray? = null
    private var trafficKey: ByteArray? = null
    var sas: String? = null
        private set
    @Volatile var ready: Boolean = false
        private set
    @Volatile var peerCapabilities: Set<String> = emptySet()
        private set

    fun peerSupports(capability: String): Boolean = capability in peerCapabilities

    /** Stable public peer identity used only to scope local appearance settings. */
    val trustedPeerIdentity: String?
        get() = preferences.getString("trustedPublicKey", null)

    fun hello(): JSONObject = Protocol.message("hello", JSONObject()
        .put("publicKey", publicBytes.b64())
        .put("nonce", nonce.b64())
        .put("capabilities", org.json.JSONArray(listOf(
            "durable_outbox_v1", "app_ack_v1", "notification_mark_read_v1", "watch_face_import_v1",
        ))))

    @Synchronized fun receiveHello(message: JSONObject): String? {
        require(Protocol.valid(message) && message.optString("type") == "hello")
        val payload = message.getJSONObject("payload")
        val remotePublic = payload.getString("publicKey").fromB64()
        val remoteNonce = payload.getString("nonce").fromB64()
        val capabilityArray = payload.optJSONArray("capabilities")
        peerCapabilities = buildSet {
            for (index in 0 until (capabilityArray?.length() ?: 0)) {
                capabilityArray?.optString(index)?.takeIf { it.length <= 64 }?.let(::add)
            }
        }
        require(remotePublic.size == 65 && remotePublic[0] == 4.toByte() && remoteNonce.size == 16)
        val remoteKey = decodePublic(remotePublic)
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(keyPair.private)
        agreement.doPhase(remoteKey, true)
        val shared = agreement.generateSecret()
        val material = PairDerivation.derive(shared, publicBytes, nonce, remotePublic, remoteNonce)
        trafficKey = material.key
        sas = material.sas
        peerPublic = remotePublic
        ready = preferences.getString("trustedPublicKey", null) == remotePublic.b64()
        return sas
    }

    @Synchronized fun confirm() {
        val peer = requireNotNull(peerPublic)
        check(trafficKey != null)
        preferences.edit().putString("trustedPublicKey", peer.b64()).apply()
        ready = true
    }

    @Synchronized fun resetTrust() {
        preferences.edit().remove("trustedPublicKey").apply()
        ready = false
        peerCapabilities = emptySet()
    }

    @Synchronized fun encrypt(message: JSONObject): JSONObject {
        check(ready)
        val key = SecretKeySpec(requireNotNull(trafficKey), "AES")
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD("WatchLink-v1".toByteArray())
        val encrypted = cipher.doFinal(Protocol.encode(message))
        return Protocol.message("secure", JSONObject().put("nonce", iv.b64()).put("ciphertext", encrypted.b64()))
    }

    @Synchronized fun decrypt(wrapped: JSONObject): JSONObject {
        check(ready)
        require(Protocol.valid(wrapped) && wrapped.optString("type") == "secure")
        val p = wrapped.getJSONObject("payload")
        val iv = p.getString("nonce").fromB64()
        val encrypted = p.getString("ciphertext").fromB64()
        require(iv.size == 12 && encrypted.size in 17..Protocol.MAX_MESSAGE_BYTES)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(requireNotNull(trafficKey), "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD("WatchLink-v1".toByteArray())
        return Protocol.decode(cipher.doFinal(encrypted)).also { require(Protocol.valid(it)) }
    }

    /** E2EE envelope key is derived from the long-term paired P-256 identity, not a BLE session nonce. */
    @Synchronized fun encryptRelay(message: JSONObject, pairId: String,
                                   senderDeviceId: String, recipientDeviceId: String): ByteArray {
        require(Protocol.valid(message))
        val id = message.optString("id")
        val createdAt = message.optLong("timestamp")
        val expiresAt = MessageIdLedger.expiration(message) ?: error("missing expiry")
        val key = relayKey(pairId)
        val aad = relayAad(pairId, senderDeviceId, recipientDeviceId, id, createdAt, expiresAt)
        val nonce = ByteArray(12).also(SecureRandom()::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(aad)
        return nonce + cipher.doFinal(Protocol.encode(message)).also { require(it.size <= 8_192 - 12) }
    }

    @Synchronized fun decryptRelay(ciphertext: ByteArray, pairId: String, senderDeviceId: String,
                                   recipientDeviceId: String, logicalMessageId: String,
                                   createdAtMs: Long, expiresAtMs: Long): JSONObject {
        require(ciphertext.size in 29..8_192 && createdAtMs > 0 && expiresAtMs > createdAtMs)
        val nonce = ciphertext.copyOfRange(0, 12)
        val encrypted = ciphertext.copyOfRange(12, ciphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(relayKey(pairId), "AES"), GCMParameterSpec(128, nonce))
        cipher.updateAAD(relayAad(pairId, senderDeviceId, recipientDeviceId, logicalMessageId, createdAtMs, expiresAtMs))
        return Protocol.decode(cipher.doFinal(encrypted)).also { plain ->
            require(Protocol.valid(plain) && plain.optString("id") == logicalMessageId &&
                plain.optLong("timestamp") == createdAtMs && MessageIdLedger.expiration(plain) == expiresAtMs)
        }
    }

    private fun relayKey(pairId: String): ByteArray {
        require(pairId.matches(Regex("[A-Za-z0-9._:-]{1,128}")))
        val remote = preferences.getString("trustedPublicKey", null)?.fromB64()
            ?: error("trusted peer is not paired")
        val agreement = KeyAgreement.getInstance("ECDH")
        agreement.init(keyPair.private)
        agreement.doPhase(decodePublic(remote), true)
        return RelayKeyDerivation.derive(agreement.generateSecret(), publicBytes, remote, pairId)
    }

    private fun relayAad(pairId: String, sender: String, recipient: String, id: String,
                         createdAtMs: Long, expiresAtMs: Long): ByteArray {
        require(sender.matches(Regex("[A-Za-z0-9._:-]{1,128}")) &&
            recipient.matches(Regex("[A-Za-z0-9._:-]{1,128}")) &&
            id.matches(Regex("[A-Za-z0-9._:-]{1,128}")))
        return ("WatchLink-relay-envelope-v1\u0000$pairId\u0000$sender\u0000$recipient\u0000$id\u0000$createdAtMs\u0000$expiresAtMs")
            .toByteArray(Charsets.UTF_8)
    }

    private fun loadKey(): KeyPair {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val existing = store.getEntry(IDENTITY_ALIAS, null) as? KeyStore.PrivateKeyEntry
        if (existing != null) return KeyPair(existing.certificate.publicKey, existing.privateKey)
        val generator = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, "AndroidKeyStore")
        val spec = KeyGenParameterSpec.Builder(IDENTITY_ALIAS, KeyProperties.PURPOSE_AGREE_KEY)
            .setAlgorithmParameterSpec(ECGenParameterSpec("secp256r1"))
            .build()
        generator.initialize(spec)
        return generator.generateKeyPair()
    }

    private fun rawPublic(key: ECPublicKey): ByteArray = byteArrayOf(4) + fixed(key.w.affineX) + fixed(key.w.affineY)
    private fun fixed(value: BigInteger): ByteArray = value.toByteArray().let { b ->
        when {
            b.size == 32 -> b
            b.size > 32 -> b.copyOfRange(b.size - 32, b.size)
            else -> ByteArray(32 - b.size) + b
        }
    }
    private fun decodePublic(raw: ByteArray): ECPublicKey {
        val params = AlgorithmParameters.getInstance("EC").apply { init(ECGenParameterSpec("secp256r1")) }
        val ec = params.getParameterSpec(java.security.spec.ECParameterSpec::class.java)
        val point = ECPoint(BigInteger(1, raw.copyOfRange(1, 33)), BigInteger(1, raw.copyOfRange(33, 65)))
        return KeyFactory.getInstance("EC").generatePublic(ECPublicKeySpec(point, ec)) as ECPublicKey
    }
}
