package dev.watchlink.app

import android.content.Context
import android.provider.CallLog
import org.json.JSONArray
import org.json.JSONObject

internal data class RecentCall(
    val id: String,
    val name: String,
    val number: String,
    val type: String,
    val dateMs: Long,
    val durationSeconds: Long,
)

internal object CallHistoryFeature {
    private const val MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private const val MAX_SHARED_CALLS = 10

    fun read(context: Context, nowMs: Long = System.currentTimeMillis()): List<RecentCall> {
        val minimum = nowMs - MAX_AGE_MS
        val calls = mutableListOf<RecentCall>()
        context.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DATE,
                CallLog.Calls.DURATION,
            ),
            "${CallLog.Calls.DATE} >= ?",
            arrayOf(minimum.toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { cursor ->
            val numberColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val nameColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val typeColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val dateColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.DATE)
            val durationColumn = cursor.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            while (cursor.moveToNext() && calls.size < MAX_SHARED_CALLS) {
                val number = cursor.getString(numberColumn)?.take(40).orEmpty()
                val date = cursor.getLong(dateColumn)
                if (number.isBlank() || date !in minimum..nowMs) continue
                calls += RecentCall(
                    id = "${date}_${number.hashCode()}",
                    name = cursor.getString(nameColumn)?.take(80).orEmpty(),
                    number = number,
                    type = when (cursor.getInt(typeColumn)) {
                        CallLog.Calls.INCOMING_TYPE -> "수신"
                        CallLog.Calls.OUTGOING_TYPE -> "발신"
                        CallLog.Calls.MISSED_TYPE -> "부재중"
                        CallLog.Calls.REJECTED_TYPE -> "거절"
                        else -> "통화"
                    },
                    dateMs = date,
                    durationSeconds = cursor.getLong(durationColumn).coerceAtLeast(0),
                )
            }
        }
        return calls
    }

    fun toPayload(calls: List<RecentCall>): JSONObject {
        val rows = JSONArray()
        calls.take(MAX_SHARED_CALLS).forEach { call ->
            rows.put(JSONObject()
                .put("id", call.id.take(64))
                .put("name", call.name.take(80))
                .put("number", call.number.take(40))
                .put("type", call.type.take(16))
                .put("dateMs", call.dateMs)
                .put("durationSeconds", call.durationSeconds.coerceAtLeast(0)))
        }
        return JSONObject().put("calls", rows).put("sentAtMs", System.currentTimeMillis())
    }
}
