package dev.watchlink.app

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

data class TodayHealthSummary(
    val steps: Long? = null,
    val latestHeartRate: Long? = null,
    val lastHeartRateAt: Instant? = null,
    val distanceMeters: Double? = null,
    val activeCaloriesKcal: Double? = null,
    val latestOxygenSaturation: Double? = null,
    val sleepMinutes: Long? = null,
    val exerciseMinutes: Long? = null,
    val restingHeartRate: Long? = null,
    val latestVo2Max: Double? = null,
    val message: String = "새로고침해 오늘 기록을 읽습니다.",
)

class HealthReader(private val context: Context) {
    suspend fun readToday(): TodayHealthSummary {
        if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE)
            return TodayHealthSummary(message = "Health Connect를 사용할 수 없습니다.")

        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        val permissionByLabel = listOf(
            "걸음" to HealthPermission.getReadPermission(StepsRecord::class),
            "심박" to HealthPermission.getReadPermission(HeartRateRecord::class),
            "거리" to HealthPermission.getReadPermission(DistanceRecord::class),
            "활동 칼로리" to HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            "혈중 산소" to HealthPermission.getReadPermission(OxygenSaturationRecord::class),
            "수면" to HealthPermission.getReadPermission(SleepSessionRecord::class),
            "운동" to HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            "안정 시 심박" to HealthPermission.getReadPermission(RestingHeartRateRecord::class),
            "VO₂ max" to HealthPermission.getReadPermission(Vo2MaxRecord::class),
        )
        val available = permissionByLabel.filter { it.second in granted }.map { it.first }
        if (available.isEmpty()) return TodayHealthSummary(message = "건강 기록 읽기 권한을 허용해 주세요.")

        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val end = Instant.now()
        val range = TimeRangeFilter.between(start, end)
        var readFailed = false

        suspend fun <T> read(block: suspend () -> T): T? = try {
            block()
        } catch (_: Exception) {
            readFailed = true
            null
        }

        val stepsPermission = permissionByLabel.first { it.first == "걸음" }.second
        val heartPermission = permissionByLabel.first { it.first == "심박" }.second
        val distancePermission = permissionByLabel.first { it.first == "거리" }.second
        val caloriesPermission = permissionByLabel.first { it.first == "활동 칼로리" }.second
        val oxygenPermission = permissionByLabel.first { it.first == "혈중 산소" }.second
        val sleepPermission = permissionByLabel.first { it.first == "수면" }.second
        val exercisePermission = permissionByLabel.first { it.first == "운동" }.second
        val restingHeartPermission = permissionByLabel.first { it.first == "안정 시 심박" }.second
        val vo2MaxPermission = permissionByLabel.first { it.first == "VO₂ max" }.second

        val steps = if (stepsPermission in granted) read {
            client.aggregate(AggregateRequest(setOf(StepsRecord.COUNT_TOTAL), range))[StepsRecord.COUNT_TOTAL]
        } else null
        val latestHeartSample = if (heartPermission in granted) read {
            client.readRecords(ReadRecordsRequest(HeartRateRecord::class, range, ascendingOrder = false, pageSize = 100))
                .records.asSequence().flatMap { it.samples.asSequence() }.maxByOrNull { it.time }
        } else null
        val distance = if (distancePermission in granted) read {
            client.aggregate(AggregateRequest(setOf(DistanceRecord.DISTANCE_TOTAL), range))[DistanceRecord.DISTANCE_TOTAL]?.inMeters
        } else null
        val activeCalories = if (caloriesPermission in granted) read {
            client.aggregate(AggregateRequest(setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL), range))[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
        } else null
        val latestOxygen = if (oxygenPermission in granted) read {
            client.readRecords(ReadRecordsRequest(OxygenSaturationRecord::class, range,
                ascendingOrder = false, pageSize = 100)).records.maxByOrNull { it.time }?.percentage?.value
        } else null
        val sleepMinutes = if (sleepPermission in granted) read {
            client.aggregate(AggregateRequest(setOf(SleepSessionRecord.SLEEP_DURATION_TOTAL), range))[SleepSessionRecord.SLEEP_DURATION_TOTAL]?.toMinutes()
        } else null
        val exerciseMinutes = if (exercisePermission in granted) read {
            client.aggregate(AggregateRequest(setOf(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL), range))[ExerciseSessionRecord.EXERCISE_DURATION_TOTAL]?.toMinutes()
        } else null
        val restingHeartRate = if (restingHeartPermission in granted) read {
            client.readRecords(ReadRecordsRequest(RestingHeartRateRecord::class, range,
                ascendingOrder = false, pageSize = 100)).records.maxByOrNull { it.time }?.beatsPerMinute
        } else null
        val vo2Range = TimeRangeFilter.between(start.minus(Duration.ofDays(30)), end)
        val latestVo2Max = if (vo2MaxPermission in granted) read {
            client.readRecords(ReadRecordsRequest(Vo2MaxRecord::class, vo2Range,
                ascendingOrder = false, pageSize = 100)).records.maxByOrNull { it.time }?.vo2MillilitersPerMinuteKilogram
        } else null

        return TodayHealthSummary(
            steps = steps?.takeIf { it > 0 },
            latestHeartRate = latestHeartSample?.beatsPerMinute,
            lastHeartRateAt = latestHeartSample?.time,
            distanceMeters = distance?.takeIf { it > 0.0 },
            activeCaloriesKcal = activeCalories?.takeIf { it > 0.0 },
            latestOxygenSaturation = latestOxygen?.takeIf { it in 0.0..100.0 },
            sleepMinutes = sleepMinutes?.takeIf { it > 0 },
            exerciseMinutes = exerciseMinutes?.takeIf { it > 0 },
            restingHeartRate = restingHeartRate?.takeIf { it in 1..300 },
            latestVo2Max = latestVo2Max?.takeIf { it in 5.0..100.0 },
            message = when {
                readFailed -> "일부 건강 기록을 읽지 못했습니다. 권한과 Health Connect 상태를 확인하세요."
                else -> "Health Connect에서 오늘의 ${available.joinToString("·")} 기록을 확인했습니다. 데이터가 없으면 대시(—)로 표시합니다."
            },
        )
    }
}
