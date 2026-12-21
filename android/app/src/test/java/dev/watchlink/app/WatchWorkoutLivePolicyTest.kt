package dev.watchlink.app

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WatchWorkoutLivePolicyTest {
    @Test fun acceptsRecentSupportedHeartRateSample() {
        val sample = WatchWorkoutLivePolicy.parse(JSONObject()
            .put("action", "sample").put("activity", "running")
            .put("heartRateBpm", 142).put("sampleAtMs", 10_000), nowMs = 10_000)
        assertEquals(142, sample?.heartRateBpm)
    }

    @Test fun rejectsExpiredUnsupportedAndImplausibleSamples() {
        val base = JSONObject().put("action", "sample").put("activity", "running")
            .put("heartRateBpm", 142).put("sampleAtMs", 10_000)
        assertNull(WatchWorkoutLivePolicy.parse(JSONObject(base.toString()).put("sampleAtMs", 1), 40_000))
        assertNull(WatchWorkoutLivePolicy.parse(JSONObject(base.toString()).put("activity", "invalid"), 10_000))
        assertNull(WatchWorkoutLivePolicy.parse(JSONObject(base.toString()).put("heartRateBpm", 299), 10_000))
        assertNull(WatchWorkoutLivePolicy.parse(JSONObject(base.toString()).put("heartRateBpm", JSONObject.NULL), 10_000))
    }
}
