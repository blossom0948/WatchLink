package dev.watchlink.app

import java.nio.ByteBuffer
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class PairMaterial(val key: ByteArray, val sas: String)

object PairDerivation {
    fun derive(shared: ByteArray, ownPublic: ByteArray, ownNonce: ByteArray,
               peerPublic: ByteArray, peerNonce: ByteArray): PairMaterial {
        require(shared.size == 32 && ownPublic.size == 65 && peerPublic.size == 65 &&
            ownNonce.size == 16 && peerNonce.size == 16)
        val order = if (compare(ownPublic, peerPublic) < 0)
            ownPublic + ownNonce + peerPublic + peerNonce
        else peerPublic + peerNonce + ownPublic + ownNonce
        val salt = sha256("WatchLink-v1".toByteArray() + order)
        val prk = hmac(salt, shared)
        val key = expand(prk, "traffic".toByteArray(), 32)
        val digits = ByteBuffer.wrap(expand(prk, "sas".toByteArray(), 4)).int.toLong() and 0xffffffffL
        return PairMaterial(key, "%06d".format(digits % 1_000_000))
    }

    private fun hmac(key: ByteArray, data: ByteArray): ByteArray = Mac.getInstance("HmacSHA256").run {
        init(SecretKeySpec(key, "HmacSHA256")); doFinal(data)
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
