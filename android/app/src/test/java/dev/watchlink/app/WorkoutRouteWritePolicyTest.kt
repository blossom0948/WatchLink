package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutRouteWritePolicyTest {
    @Test fun onlySkipsRouteLessUpdatesWhenBothPermissionAndKnownRouteExist() {
        assertTrue(WorkoutRouteWritePolicy.shouldSkipRouteLessUpdate(true, true))
        assertFalse(WorkoutRouteWritePolicy.shouldSkipRouteLessUpdate(true, false))
        assertFalse(WorkoutRouteWritePolicy.shouldSkipRouteLessUpdate(false, true))
        assertFalse(WorkoutRouteWritePolicy.shouldSkipRouteLessUpdate(false, false))
    }
}
