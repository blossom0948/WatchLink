package dev.watchlink.app

import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.SleepSessionRecord

internal object HealthRecordMapping {
    fun sleepStage(value: String): Int? = when (value) {
        "inBed" -> SleepSessionRecord.STAGE_TYPE_AWAKE_IN_BED
        "awake" -> SleepSessionRecord.STAGE_TYPE_AWAKE
        "sleeping" -> SleepSessionRecord.STAGE_TYPE_SLEEPING
        "light" -> SleepSessionRecord.STAGE_TYPE_LIGHT
        "deep" -> SleepSessionRecord.STAGE_TYPE_DEEP
        "rem" -> SleepSessionRecord.STAGE_TYPE_REM
        else -> null
    }

    fun exerciseType(value: String): Int = when (value) {
        "walking" -> ExerciseSessionRecord.EXERCISE_TYPE_WALKING
        "running" -> ExerciseSessionRecord.EXERCISE_TYPE_RUNNING
        "cycling" -> ExerciseSessionRecord.EXERCISE_TYPE_BIKING
        "hiking" -> ExerciseSessionRecord.EXERCISE_TYPE_HIKING
        "swimming" -> ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL
        "yoga" -> ExerciseSessionRecord.EXERCISE_TYPE_YOGA
        "dance" -> ExerciseSessionRecord.EXERCISE_TYPE_DANCING
        "rowing" -> ExerciseSessionRecord.EXERCISE_TYPE_ROWING
        "elliptical" -> ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL
        "strengthTraining" -> ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING
        "hiit" -> ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING
        else -> ExerciseSessionRecord.EXERCISE_TYPE_OTHER_WORKOUT
    }

    fun exerciseTypeName(value: Int): String = when (value) {
        ExerciseSessionRecord.EXERCISE_TYPE_WALKING -> "walking"
        ExerciseSessionRecord.EXERCISE_TYPE_RUNNING -> "running"
        ExerciseSessionRecord.EXERCISE_TYPE_BIKING -> "cycling"
        ExerciseSessionRecord.EXERCISE_TYPE_HIKING -> "hiking"
        ExerciseSessionRecord.EXERCISE_TYPE_SWIMMING_POOL -> "swimming"
        ExerciseSessionRecord.EXERCISE_TYPE_YOGA -> "yoga"
        ExerciseSessionRecord.EXERCISE_TYPE_DANCING -> "dance"
        ExerciseSessionRecord.EXERCISE_TYPE_ROWING -> "rowing"
        ExerciseSessionRecord.EXERCISE_TYPE_ELLIPTICAL -> "elliptical"
        ExerciseSessionRecord.EXERCISE_TYPE_STRENGTH_TRAINING -> "strengthTraining"
        ExerciseSessionRecord.EXERCISE_TYPE_HIGH_INTENSITY_INTERVAL_TRAINING -> "hiit"
        else -> "type_$value"
    }
}
