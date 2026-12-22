package dev.watchlink.app

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import org.json.JSONObject
import java.security.MessageDigest
import java.util.UUID

object WatchFaceTransferPolicy {
    const val CHUNK_BYTES = 3_000
    const val MAX_FILE_BYTES = 10_000_000
    const val MESSAGE_TTL_MS = 120_000L

    fun isAcceptedFile(name: String, sizeBytes: Long): Boolean =
        name.trim().lowercase().endsWith(".watchface") && sizeBytes in 1..MAX_FILE_BYTES.toLong()

    fun chunkCount(sizeBytes: Long): Int {
        require(sizeBytes in 1..MAX_FILE_BYTES.toLong())
        return ((sizeBytes + CHUNK_BYTES - 1) / CHUNK_BYTES).toInt()
    }
}

object WatchFaceTransfer {
    private const val RESPONSE_TIMEOUT_MS = 45_000L

    suspend fun send(
        context: Context,
        uri: Uri,
        fileName: String,
        onProgress: (sentChunks: Int, totalChunks: Int, status: String) -> Unit,
    ): String {
        require(LinkRuntime.state.value.paired) { "Apple Watch와 연결된 상태가 필요합니다." }
        require(LinkRuntime.peerSupports("watch_face_import_v1")) {
            "현재 워치 앱이 페이스 가져오기를 지원하지 않습니다. 워치 앱을 V8 버전으로 업데이트해 주세요."
        }
        val cleanName = fileName.substringAfterLast('/').trim().take(160)
        require(cleanName.isNotEmpty() && cleanName.lowercase().endsWith(".watchface")) {
            "Apple Watch 페이스 파일(.watchface)을 선택해 주세요."
        }
        val digest = MessageDigest.getInstance("SHA-256")
        var totalBytes = 0L
        context.contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                totalBytes += read
                require(totalBytes <= WatchFaceTransferPolicy.MAX_FILE_BYTES) {
                    "페이스 파일은 10 MB 이하여야 합니다."
                }
                digest.update(buffer, 0, read)
            }
        } ?: error("선택한 파일을 열 수 없습니다.")
        require(WatchFaceTransferPolicy.isAcceptedFile(cleanName, totalBytes)) {
            "비어 있지 않은 .watchface 파일을 선택해 주세요."
        }
        val totalChunks = WatchFaceTransferPolicy.chunkCount(totalBytes)
        val sha256 = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        val transferId = UUID.randomUUID().toString()
        onProgress(0, totalChunks, "파일 확인 완료 · 워치 연결을 기다리는 중")
        var transferStarted = false
        var transferFinished = false
        try {
            val beginStatus = sendAndAwait("watch_face_import_begin", JSONObject()
                .put("transferId", transferId)
                .put("fileName", cleanName)
                .put("totalBytes", totalBytes)
                .put("totalChunks", totalChunks)
                .put("sha256", sha256))
            require(beginStatus == "begin_accepted") { "워치가 파일 전송을 시작하지 못했습니다: $beginStatus" }
            transferStarted = true

            context.contentResolver.openInputStream(uri)?.use { input ->
                val chunk = ByteArray(WatchFaceTransferPolicy.CHUNK_BYTES)
                for (index in 0 until totalChunks) {
                    var offset = 0
                    val expected = minOf(chunk.size.toLong(), totalBytes - index.toLong() * chunk.size).toInt()
                    while (offset < expected) {
                        val read = input.read(chunk, offset, expected - offset)
                        if (read < 0) error("전송 중 파일이 예상보다 짧아졌습니다.")
                        offset += read
                    }
                    val payload = JSONObject()
                        .put("transferId", transferId)
                        .put("index", index)
                        .put("data", android.util.Base64.encodeToString(chunk, 0, expected, android.util.Base64.NO_WRAP))
                    val status = sendAndAwait("watch_face_import_chunk", payload)
                    require(status == "chunk_${index}_accepted") { "워치가 조각 $index 전송을 거부했습니다: $status" }
                    onProgress(index + 1, totalChunks, "워치로 전송 중 · ${index + 1}/$totalChunks")
                }
            } ?: error("선택한 파일을 다시 열 수 없습니다.")

            val finishStatus = sendAndAwait("watch_face_import_finish", JSONObject().put("transferId", transferId))
            require(finishStatus == "pending_user_confirmation" || finishStatus == "apple_import_completed") {
                "워치에서 파일을 확인하지 못했습니다: $finishStatus"
            }
            transferFinished = true
            return if (finishStatus == "apple_import_completed") {
                "Apple 페이스 라이브러리 가져오기가 완료되었습니다."
            } else {
                "전송 완료 · Apple Watch에서 가져오기를 승인해 주세요."
            }
        } finally {
            if (transferStarted && !transferFinished) {
                LinkRuntime.send("watch_face_import_cancel", JSONObject().put("transferId", transferId),
                    WatchFaceTransferPolicy.MESSAGE_TTL_MS)
            }
        }
    }

    private suspend fun sendAndAwait(type: String, payload: JSONObject): String {
        val message = Protocol.message(type, payload).put("ttlMs", WatchFaceTransferPolicy.MESSAGE_TTL_MS)
        val ticket = LinkRuntime.sendTicket(message)
        if (ticket.stage == SendTicketStage.REJECTED || ticket.stage == SendTicketStage.EXPIRED) {
            error(ticket.detail ?: "메시지를 보안 전송함에 저장하지 못했습니다.")
        }
        LinkRuntime.delivery(message.optString("id"))?.let { current ->
            if (current.stage == SendTicketStage.REMOTE_RESULT) return current.detail.orEmpty()
            if (current.stage == SendTicketStage.REJECTED || current.stage == SendTicketStage.EXPIRED) {
                error(current.detail ?: "BLE 전송이 거부되었습니다.")
            }
        }
        val terminal = withTimeout(RESPONSE_TIMEOUT_MS) {
            LinkRuntime.deliveryEvents.first { event ->
                event.messageId == message.optString("id") &&
                    (event.stage == SendTicketStage.REMOTE_RESULT ||
                        event.stage == SendTicketStage.REJECTED || event.stage == SendTicketStage.EXPIRED)
            }
        }
        if (terminal.stage != SendTicketStage.REMOTE_RESULT) {
            error(terminal.detail ?: "워치 응답을 받지 못했습니다.")
        }
        return terminal.detail.orEmpty()
    }
}
