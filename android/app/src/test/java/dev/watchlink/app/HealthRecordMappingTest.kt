package dev.watchlink.app

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HealthRecordMappingTest {
    @Test
    fun mapsSleepStagesAndRejectsUnknownValues() {
        assertEquals(SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED, HealthRecordMapping.sleepStage("inBed"))
        assertEquals(SleepSessionRecord.STAGE_TYPE_AWAKE, HealthRecordMapping.sleepStage("awake"))
        assertEquals(SleepSessionRecord.STAGE_TYPE_SLEEPING, HealthRecordMapping.sleepStage("sleeping"))
        assertEquals(SleepSessionRecord.STAGE_TYPE_LIGHT, HealthRecordMapping.sleepStage("light"))
        assertEquals(SleepSessionRecord.STAGE_TYPE_DEEP, HealthRecordMapping.sleepStage("deep"))
        assertEquals(SleepSessionRecord.STAGE_TYPE_REM, HealthRecordMapping.sleepStage("rem"))
        assertNull(HealthRecordMapping.sleepStage("unknown"))
    }

    @Test
    fun mapsSupportedWorkoutsAndKeepsFallbackDistinct() {
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_WALKING, HealthRecordMapping.exerciseType("walking"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_RUNNING, HealthRecordMapping.exerciseType("running"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_BIKING, HealthRecordMapping.exerciseType("cycling"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_HIKING, HealthRecordMapping.exerciseType("hiking"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL, HealthRecordMapping.exerciseType("swimming"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_YOGA, HealthRecordMapping.exerciseType("yoga"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_DANCING, HealthRecordMapping.exerciseType("dance"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_ROWING, HealthRecordMapping.exerciseType("rowing"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL, HealthRecordMapping.exerciseType("elliptical"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING, HealthRecordMapping.exerciseType("strengthTraining"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING, HealthRecordMapping.exerciseType("hiit"))
        assertEquals(ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT, HealthRecordMapping.exerciseType("other"))
    }

    @Test
    fun usesOwnStableExerciseNamesForCsvExport() {
        assertEquals("walking", HealthRecordMapping.exerciseTypeName(ExerciseSessionRecord.EXERCISE_TYPE_WALKING))
        assertEquals("cycling", HealthRecordMapping.exerciseTypeName(ExerciseSessionRecord.EXERCISE_TYPE_BIKING))
        assertEquals("type_999", HealthRecordMapping.exerciseTypeName(999))
    }
}
