package dev.watchlink.app

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateRequest
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

data class TodayHealthSummary(
    val steps: Long? = null,
    val latestHeartRate: Long? = null,
    val lastHeartRateAt: Instant? = null,
    val distanceMeters: Double? = null,
    val activeCaloriesKcal: Double? = null,
    val message: String = "새로고침해 오늘 기록을 읽습니다.",
)

class HealthReader(private val context: Context) {
    suspend fun readToday(): TodayHealthSummary {
        if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE)
            return TodayHealthSummary(message = "Health Connect를 사용할 수 없습니다.")

        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        val stepsPermission = HealthPermission.getReadPermission(StepsRecord::class)
        val heartPermission = HealthPermission.getReadPermission(HeartRateRecord::class)
        val distancePermission = HealthPermission.getReadPermission(DistanceRecord::class)
        val caloriesPermission = HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)
        if (setOf(stepsPermission, heartPermission, distancePermission, caloriesPermission).none { it in granted })
            return TodayHealthSummary(message = "건강 기록 읽기 권한을 허용해 주세요.")

        val zone = ZoneId.systemDefault()
        val start = LocalDate.now(zone).atStartOfDay(zone).toInstant()
        val end = Instant.now()
        val range = TimeRangeFilter.between(start, end)
        var readFailed = false
        val steps = if (stepsPermission in granted) try {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(StepsRecord.COUNT_TOTAL),
                    timeRangeFilter = range,
                )
            )[StepsRecord.COUNT_TOTAL]
        } catch (_: Exception) {
            readFailed = true
            null
        } else null

        val latestHeartSample = if (heartPermission in granted) try {
            client.readRecords(
                ReadRecordsRequest(
                    recordType = HeartRateRecord::class,
                    timeRangeFilter = range,
                    ascendingOrder = false,
                    pageSize = 100,
                )
            ).records.asSequence()
                .flatMap { it.samples.asSequence() }
                .maxByOrNull { it.time }
        } catch (_: Exception) {
            readFailed = true
            null
        } else null

        val distance = if (distancePermission in granted) try {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(DistanceRecord.DISTANCE_TOTAL),
                    timeRangeFilter = range,
                )
            )[DistanceRecord.DISTANCE_TOTAL]?.inMeters
        } catch (_: Exception) {
            readFailed = true
            null
        } else null

        val activeCalories = if (caloriesPermission in granted) try {
            client.aggregate(
                AggregateRequest(
                    metrics = setOf(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL),
                    timeRangeFilter = range,
                )
            )[ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL]?.inKilocalories
        } catch (_: Exception) {
            readFailed = true
            null
        } else null

        val available = buildList {
            if (stepsPermission in granted) add("걸음")
            if (heartPermission in granted) add("심박")
            if (distancePermission in granted) add("거리")
            if (caloriesPermission in granted) add("활동 칼로리")
        }
        return TodayHealthSummary(
            steps = steps?.takeIf { it > 0 },
            latestHeartRate = latestHeartSample?.beatsPerMinute,
            lastHeartRateAt = latestHeartSample?.time,
            distanceMeters = distance?.takeIf { it > 0.0 },
            activeCaloriesKcal = activeCalories?.takeIf { it > 0.0 },
            message = when {
                available.isEmpty() -> "읽기 권한이 없습니다."
                readFailed -> "일부 건강 기록을 읽지 못했습니다. 권한과 Health Connect 상태를 확인하세요."
                else -> "Health Connect에서 오늘의 ${available.joinToString("·")} 기록을 확인했습니다. 데이터가 없으면 대시(—)로 표시합니다."
            },
        )
    }
}
