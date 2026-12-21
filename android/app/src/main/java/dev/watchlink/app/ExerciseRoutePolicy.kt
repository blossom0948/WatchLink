package dev.watchlink.app

internal data class ExerciseRoutePoint(
    val timestampMs: Long,
    val latitude: Double,
    val longitude: Double,
    val altitudeMeters: Double?,
)

internal object ExerciseRoutePolicy {
    const val MAX_POINTS = 64

    fun normalize(points: List<ExerciseRoutePoint>, startMs: Long, endMs: Long): List<ExerciseRoutePoint>? {
        if (points.size !in 2..MAX_POINTS || endMs <= startMs) return null
        val ordered = points.sortedBy { it.timestampMs }
        if (ordered.any {
                it.timestampMs !in startMs..endMs ||
                    !it.latitude.isFinite() || it.latitude !in -90.0..90.0 ||
                    !it.longitude.isFinite() || it.longitude !in -180.0..180.0 ||
                    (it.altitudeMeters != null && (!it.altitudeMeters.isFinite() || it.altitudeMeters !in -500.0..10_000.0))
            }) return null
        return ordered.distinctBy { it.timestampMs }.takeIf { it.size >= 2 }
    }
}
