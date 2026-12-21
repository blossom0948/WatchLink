package dev.watchlink.app

import org.json.JSONObject

internal data class WatchWorkoutLiveSnapshot(
    val action: String,
    val activity: String,
    val heartRateBpm: Int?,
    val sampleAtMs: Long,
)

internal object WatchWorkoutLivePolicy {
    private val actions = setOf("start", "sample", "pause", "resume", "end")
    private val activities = setOf("walking", "running", "cycling", "other")

    fun parse(payload: JSONObject, nowMs: Long): WatchWorkoutLiveSnapshot? {
        val action = payload.optString("action")
        val activity = payload.optString("activity")
        val sampleAtMs = payload.optLong("sampleAtMs", -1L)
        val bpm = if (payload.has("heartRateBpm")) payload.optInt("heartRateBpm", -1) else null
        if (action !in actions || activity !in activities || sampleAtMs <= 0 ||
            sampleAtMs > nowMs + 60_000 || nowMs - sampleAtMs > 30_000 ||
            (bpm != null && bpm !in 30..240) || (action == "sample" && bpm == null)) return null
        return WatchWorkoutLiveSnapshot(action, activity, bpm, sampleAtMs)
    }
}
