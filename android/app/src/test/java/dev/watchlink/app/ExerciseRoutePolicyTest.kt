package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExerciseRoutePolicyTest {
    private val validPoints = listOf(
        ExerciseRoutePoint(1_000, 37.5, 127.0, null),
        ExerciseRoutePoint(2_000, 37.6, 127.1, 25.0),
    )

    @Test fun validatesAndOrdersBoundedRoutePoints() {
        assertEquals(validPoints, ExerciseRoutePolicy.normalize(validPoints.reversed(), 1_000, 2_000))
        assertNull(ExerciseRoutePolicy.normalize(validPoints, 1_001, 2_000))
        val tooMany = (0..ExerciseRoutePolicy.MAX_POINTS).map {
            ExerciseRoutePoint(1_000L + it, 37.5, 127.0, null)
        }
        assertNull(ExerciseRoutePolicy.normalize(tooMany, 1_000L, 1_000L + ExerciseRoutePolicy.MAX_POINTS))
    }

    @Test fun rejectsCoordinatesOutsideEarthBoundsAndNonFinitePoints() {
        assertNull(ExerciseRoutePolicy.normalize(listOf(
            validPoints[0], validPoints[1].copy(latitude = 91.0),
        ), 1_000, 2_000))
        assertNull(ExerciseRoutePolicy.normalize(listOf(
            validPoints[0], validPoints[1].copy(longitude = Double.NaN),
        ), 1_000, 2_000))
    }
}
