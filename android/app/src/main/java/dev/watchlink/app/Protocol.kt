package dev.watchlink.app

import org.json.JSONObject
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

object Protocol {
    const val SERVICE = "8b376f92-38d0-4ff8-99eb-6f6b7e604a51"
    const val PHONE_RX = "78e620f6-b202-4a90-b79b-9f7e40fa8cb0"
    const val WATCH_RX = "a79ad52a-bec8-4e45-b36b-030c9df37a80"
    const val VERSION = 1
    const val MAX_MESSAGE_BYTES = 8192
    private val knownTypes = setOf(
        "hello", "secure", "ping", "ack", "result", "error",
        "notification", "notification_remove", "notification_snapshot_begin", "notification_snapshot_end", "notification_refresh", "reply", "snooze", "notification_dismiss", "notification_mark_read", "watch_face_import_begin", "watch_face_import_chunk", "watch_face_import_finish", "watch_face_import_cancel", "workout_live",
        "call_state", "call_command", "unpair", "health", "health_ack", "battery",
        "music_command", "find_phone", "find_watch", "settings_patch", "settings_result", "relay_config",
        "calendar_snapshot", "weather_snapshot", "contacts_snapshot", "camera_command", "message_compose", "call_history_snapshot", "timer_request", "phone_battery"
    )

    fun message(type: String, payload: JSONObject = JSONObject()): JSONObject = JSONObject()
        .put("version", VERSION)
        .put("id", UUID.randomUUID().toString())
        .put("type", type)
        .put("timestamp", System.currentTimeMillis())
        .put("payload", payload)

    fun valid(message: JSONObject, now: Long = System.currentTimeMillis()): Boolean {
        val version = message.opt("version") as? Number ?: return false
        if (version.toDouble() != VERSION.toDouble()) return false
        val id = message.opt("id") as? String ?: return false
        if (id.isBlank() || id.toByteArray(Charsets.UTF_8).size > 128) return false
        val type = message.opt("type") as? String ?: return false
        if (type !in knownTypes) return false
        val timeValue = message.opt("timestamp") as? Number ?: return false
        val timestamp = timeValue.toLong()
        if (!timeValue.toDouble().isFinite() || timeValue.toDouble() != timestamp.toDouble()) return false
        val ttlValue = message.opt("ttlMs")
        val ttl = if (ttlValue == null) 5 * 60 * 1000L else {
            val number = ttlValue as? Number ?: return false
            if (!number.toDouble().isFinite() || number.toDouble() != number.toLong().toDouble()) return false
            number.toLong()
        }
        if (message.opt("payload") !is JSONObject || ttl !in 1..604_800_000L) return false
        return timestamp > 0 && timestamp <= now + 60_000 && now - timestamp <= ttl
    }

    fun encode(message: JSONObject): ByteArray = message.toString().toByteArray(Charsets.UTF_8).also {
        require(it.size <= MAX_MESSAGE_BYTES) { "message too large" }
    }
    fun decode(bytes: ByteArray): JSONObject {
        require(bytes.size <= MAX_MESSAGE_BYTES)
        return JSONObject(bytes.toString(Charsets.UTF_8))
    }
}

/** Eight byte header: random message identifier, 16-bit index, 16-bit total. */
class Fragmenter(private val maxPacket: Int) {
    init { require(maxPacket >= 9) }
    fun split(data: ByteArray): List<ByteArray> {
        require(data.size <= Protocol.MAX_MESSAGE_BYTES)
        val bodySize = maxPacket - 8
        val count = (data.size + bodySize - 1) / bodySize
        require(count in 1..65535)
        val id = java.security.SecureRandom().nextInt()
        return (0 until count).map { index ->
            val start = index * bodySize
            val body = data.copyOfRange(start, minOf(data.size, start + bodySize))
            ByteBuffer.allocate(8 + body.size).putInt(id).putShort(index.toShort()).putShort(count.toShort()).put(body).array()
        }
    }
}

class Reassembler(private val clock: () -> Long = System::currentTimeMillis) {
    companion object { private const val MAX_PENDING_MESSAGES = 8 }
    private data class Pending(val total: Int, val created: Long, val chunks: Array<ByteArray?>)
    private val pending = ConcurrentHashMap<Int, Pending>()

    @Synchronized fun accept(packet: ByteArray): ByteArray? {
        require(packet.size >= 9) { "short packet" }
        val now = clock()
        pending.entries.removeIf { now - it.value.created > 15_000 }
        val header = ByteBuffer.wrap(packet)
        val id = header.int
        val index = header.short.toInt() and 65535
        val total = header.short.toInt() and 65535
        require(total in 1..Protocol.MAX_MESSAGE_BYTES && index < total) { "bad fragment" }
        if (!pending.containsKey(id)) require(pending.size < MAX_PENDING_MESSAGES) { "too many pending messages" }
        val p = pending.computeIfAbsent(id) { Pending(total, now, arrayOfNulls(total)) }
        require(p.total == total) { "fragment count changed" }
        val body = packet.copyOfRange(8, packet.size)
        require(p.chunks[index] == null || p.chunks[index]!!.contentEquals(body)) { "fragment changed" }
        p.chunks[index] = body
        val size = p.chunks.sumOf { it?.size ?: 0 }
        require(size <= Protocol.MAX_MESSAGE_BYTES) { "message too large" }
        if (p.chunks.any { it == null }) return null
        pending.remove(id)
        return p.chunks.filterNotNull().fold(ByteArray(0)) { acc, part -> acc + part }
    }
}

fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }
fun ByteArray.b64(): String = Base64.getEncoder().encodeToString(this)
fun String.fromB64(): ByteArray = Base64.getDecoder().decode(this)
fun sha256(input: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(input)
