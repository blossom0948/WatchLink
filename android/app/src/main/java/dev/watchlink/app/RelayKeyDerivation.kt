package dev.watchlink.app

import java.security.MessageDigest
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** HKDF-SHA256 domain separated from the short-lived BLE traffic key. */
internal object RelayKeyDerivation {
    fun derive(shared: ByteArray, ownPublic: ByteArray, peerPublic: ByteArray, peerId: String): ByteArray {
        require(shared.size == 32 && ownPublic.size == 65 && peerPublic.size == 65)
        require(peerId.matches(Regex("[A-Za-z0-9._:-]{1,128}")))
        val ordered = if (compare(ownPublic, peerPublic) < 0) ownPublic + peerPublic else peerPublic + ownPublic
        val salt = MessageDigest.getInstance("SHA-256")
            .digest(("WatchLink-relay-kdf-v1\u0000$peerId\u0000").toByteArray(Charsets.UTF_8) + ordered)
        return expand(hmac(salt, shared), "envelope-e2ee-v1".toByteArray(Charsets.UTF_8), 32)
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256"))
        doFinal(data)
    }

    private fun expand(prk: ByteArray, info: ByteArray, length: Int): ByteArray {
        var previous = ByteArray(0)
        val output = ArrayList<Byte>()
        var index = 1
        while (output.size < length) {
            previous = hmac(prk, previous + info + index.toByte())
            output.addAll(previous.toList())
            index++
        }
        return output.take(length).toByteArray()
    }

    private fun compare(a: ByteArray, b: ByteArray): Int {
        for (i in a.indices) {
            val difference = (a[i].toInt() and 255) - (b[i].toInt() and 255)
            if (difference != 0) return difference
        }
        return 0
    }
}
