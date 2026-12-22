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
import androidx.health.connect.client.records.ExerciseRoute
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Energy
import androidx.health.connect.client.units.Percentage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

class HealthWriter(private val context: Context) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val writeMutex = Mutex()

    fun apply(payload: JSONObject, complete: (HealthWriteOutcome) -> Unit) {
        scope.launch {
            writeMutex.withLock {
                val outcome = runCatching { applyNow(payload) }
                    .getOrElse { HealthWriteOutcome.Failed("건강 기록 실패: ${it.javaClass.simpleName}") }
                LinkRuntime.state.value = LinkRuntime.state.value.copy(healthStatus = outcome.detail)
                complete(outcome)
            }
        }
    }

    private suspend fun applyNow(payload: JSONObject): HealthWriteOutcome {
        if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE)
            return HealthWriteOutcome.Failed("Health Connect 사용 불가")
        val kind = payload.optString("kind")
        val id = payload.optString("sourceId")
        if (id.isBlank() || id.length > 128) return HealthWriteOutcome.Malformed("건강 원본 ID 오류")
        val operation = payload.optString("operation", "upsert")
        val client = HealthConnectClient.getOrCreate(context)
        if (operation == "delete") {
            val permission = writePermission(kind) ?: return HealthWriteOutcome.Skipped("건강 항목 미지원")
            if (permission !in client.permissionController.getGrantedPermissions())
                return HealthWriteOutcome.PermissionDenied("Galaxy 건강 쓰기 권한 필요")
            val clientId = "watchlink-$id"
            when (kind) {
                "steps" -> client.deleteRecords(StepsRecord::class, emptyList(), listOf(clientId))
                "heartRate" -> client.deleteRecords(HeartRateRecord::class, emptyList(), listOf(clientId))
                "distance" -> client.deleteRecords(DistanceRecord::class, emptyList(), listOf(clientId))
                "cyclingDistance" -> client.deleteRecords(DistanceRecord::class, emptyList(), listOf(clientId))
                "activeCalories" -> client.deleteRecords(ActiveCaloriesBurnedRecord::class, emptyList(), listOf(clientId))
                "oxygenSaturation" -> client.deleteRecords(OxygenSaturationRecord::class, emptyList(), listOf(clientId))
                "sleepSession" -> client.deleteRecords(SleepSessionRecord::class, emptyList(), listOf(clientId))
                "workout" -> {
                    client.deleteRecords(ExerciseSessionRecord::class, emptyList(), listOf(clientId))
                    WorkoutRouteWritePolicy.forget(context, id)
                }
                "restingHeartRate" -> client.deleteRecords(RestingHeartRateRecord::class, emptyList(), listOf(clientId))
                "vo2Max" -> client.deleteRecords(Vo2MaxRecord::class, emptyList(), listOf(clientId))
                else -> return HealthWriteOutcome.Skipped("건강 항목 미지원")
            }
            return HealthWriteOutcome.Deleted("Health Connect에서 WatchLink 기록 삭제됨")
        }
        if (operation != "upsert") return HealthWriteOutcome.Skipped("건강 동작 미지원")
        val startMs = payload.optLong("startMs")
        val endMs = payload.optLong("endMs")
        val value = payload.optDouble("value")
        val syncWindowDays = payload.optInt("syncWindowDays", 7)
        val now = System.currentTimeMillis()
        if (id.isBlank() || startMs <= 0 || endMs < startMs || endMs > now + 60_000 ||
            !HealthSyncWindowPolicy.isSupported(syncWindowDays) ||
            !HealthSyncWindowPolicy.isWithinWindow(startMs, now, syncWindowDays) ||
            (kind != "workout" && !value.isFinite())) return HealthWriteOutcome.Malformed("건강 기록 형식 오류")
        val permission = writePermission(kind) ?: return HealthWriteOutcome.Skipped("건강 항목 미지원")
        if (permission !in client.permissionController.getGrantedPermissions())
            return HealthWriteOutcome.PermissionDenied("Galaxy 건강 쓰기 권한 필요")
        val model = payload.optString("deviceModel", "unknown").take(80)
        val manufacturer = payload.optString("manufacturer", "unknown").take(80)
        val device = Device(type = if (model.contains("Watch", true)) Device.TYPE_WATCH else Device.TYPE_UNKNOWN,
            manufacturer = manufacturer, model = model)
        val recordVersion = payload.optLong("recordVersion", 1L).coerceAtLeast(1L)
        val metadata = Metadata.unknownRecordingMethod(clientRecordId = "watchlink-$id", clientRecordVersion = recordVersion,
            device = device)
        val start = Instant.ofEpochMilli(startMs)
        val end = Instant.ofEpochMilli(maxOf(startMs + 1, endMs))
        val startZone = ZoneOffset.ofTotalSeconds(payload.optInt("startOffsetSeconds", ZoneId.systemDefault().rules.getOffset(start).totalSeconds))
        val endZone = ZoneOffset.ofTotalSeconds(payload.optInt("endOffsetSeconds", startZone.totalSeconds))
        when (kind) {
            "steps" -> {
                val count = value.toLong()
                if (count !in 1..1_000_000) return HealthWriteOutcome.Malformed("걸음 수 범위 오류")
                client.insertRecords(listOf(StepsRecord(start, startZone, end, endZone, count, metadata)))
            }
            "heartRate" -> {
                val bpm = value.toLong()
                if (bpm !in 1..300) return HealthWriteOutcome.Malformed("심박수 범위 오류")
                client.insertRecords(listOf(HeartRateRecord(start, startZone, end, endZone,
                    listOf(HeartRateRecord.Sample(start, bpm)), metadata)))
            }
            "distance" -> {
                if (value !in 0.01..100_000.0) return HealthWriteOutcome.Malformed("거리 범위 오류")
                client.insertRecords(listOf(DistanceRecord(start, startZone, end, endZone, Length.meters(value), metadata)))
            }
            "cyclingDistance" -> {
                if (value !in 0.01..100_000.0) return HealthWriteOutcome.Malformed("자전거 거리 범위 오류")
                client.insertRecords(listOf(DistanceRecord(start, startZone, end, endZone, Length.meters(value), metadata)))
            }
            "activeCalories" -> {
                if (value !in 0.01..20_000.0) return HealthWriteOutcome.Malformed("활동 칼로리 범위 오류")
                client.insertRecords(listOf(ActiveCaloriesBurnedRecord(start, startZone, end, endZone, Energy.kilocalories(value), metadata)))
            }
            "oxygenSaturation" -> {
                if (value !in 0.0..100.0) return HealthWriteOutcome.Malformed("혈중 산소 범위 오류")
                client.insertRecords(listOf(OxygenSaturationRecord(start, startZone, Percentage(value), metadata)))
            }
            "sleepSession" -> {
                val stageType = HealthRecordMapping.sleepStage(payload.optString("stage"))
                    ?: return HealthWriteOutcome.Malformed("수면 단계 오류")
                val stage = SleepSessionRecord.Stage(start, end, stageType)
                val record = SleepSessionRecord(start, startZone, end, endZone, metadata,
                    payload.optString("title").takeIf { it.isNotBlank() } ?: "WatchLink 수면 기록",
                    null, listOf(stage))
                client.insertRecords(listOf(record))
            }
            "workout" -> {
                val exerciseType = HealthRecordMapping.exerciseType(payload.optString("exerciseType"))
                val title = payload.optString("title", "운동").take(80)
                val routePayload = payload.optJSONArray("routePoints")
                if (payload.has("routePoints") && routePayload == null)
                    return HealthWriteOutcome.Malformed("운동 경로 형식 오류")
                val hasRouteWritePermission = HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE in
                    client.permissionController.getGrantedPermissions()
                if (routePayload == null && WorkoutRouteWritePolicy.shouldSkipRouteLessUpdate(
                        hasRouteWritePermission, WorkoutRouteWritePolicy.hasKnownRoute(context, id))) {
                    return HealthWriteOutcome.Deferred("기존 운동 경로 보존 · 경로 없는 세션 갱신은 보류됨")
                }
                val route = if (routePayload == null) null else {
                    if (!hasRouteWritePermission)
                        return HealthWriteOutcome.PermissionDenied("Galaxy 운동 경로 쓰기 권한 필요")
                    if (routePayload.length() > ExerciseRoutePolicy.MAX_POINTS)
                        return HealthWriteOutcome.Malformed("운동 경로 좌표 수 오류")
                    val points = (0 until routePayload.length()).map { index ->
                        val point = routePayload.optJSONArray(index)
                            ?: return HealthWriteOutcome.Malformed("운동 경로 좌표 형식 오류")
                        if (point.length() !in 3..4) return HealthWriteOutcome.Malformed("운동 경로 좌표 형식 오류")
                        val timeMs = point.optLong(0, -1L)
                        val latitude = point.optDouble(1, Double.NaN)
                        val longitude = point.optDouble(2, Double.NaN)
                        val altitude = if (point.length() > 3 && !point.isNull(3))
                            point.optDouble(3, Double.NaN) else null
                        ExerciseRoutePoint(timeMs, latitude, longitude, altitude)
                    }
                    val normalized = ExerciseRoutePolicy.normalize(points, startMs, endMs)
                        ?: return HealthWriteOutcome.Malformed("운동 경로 좌표·시간 오류")
                    ExerciseRoute(normalized.map { point ->
                        ExerciseRoute.Location(
                            time = Instant.ofEpochMilli(point.timestampMs),
                            latitude = point.latitude,
                            longitude = point.longitude,
                            altitude = point.altitudeMeters?.let(Length::meters),
                        )
                    })
                }
                client.insertRecords(listOf(ExerciseSessionRecord(start, startZone, end, endZone,
                    metadata, exerciseType, title, exerciseRoute = route)))
                if (route != null) WorkoutRouteWritePolicy.remember(context, id)
            }
            "restingHeartRate" -> {
                val bpm = value.toLong()
                if (bpm !in 1..300) return HealthWriteOutcome.Malformed("안정 시 심박 범위 오류")
                client.insertRecords(listOf(RestingHeartRateRecord(
                    time = start,
                    zoneOffset = startZone,
                    beatsPerMinute = bpm,
                    metadata = metadata,
                )))
            }
            "vo2Max" -> {
                if (value !in 5.0..100.0) return HealthWriteOutcome.Malformed("VO₂ max 범위 오류")
                client.insertRecords(listOf(Vo2MaxRecord(
                    time = start,
                    zoneOffset = startZone,
                    metadata = metadata,
                    vo2MillilitersPerMinuteKilogram = value,
                    measurementMethod = Vo2MaxRecord.MEASUREMENT_METHOD_OTHER,
                )))
            }
        }
        val label = when (kind) {
            "steps" -> "걸음"
            "heartRate" -> "심박"
            "distance" -> "거리"
            "cyclingDistance" -> "자전거 거리"
            "oxygenSaturation" -> "혈중 산소"
            "sleepSession" -> "수면"
            "workout" -> "운동"
            "restingHeartRate" -> "안정 시 심박"
            "vo2Max" -> "VO₂ max"
            else -> "활동 칼로리"
        }
        return HealthWriteOutcome.Applied("Health Connect에 $label 기록됨 · Samsung Health 표시 미확인")
    }

    private fun writePermission(kind: String) = when (kind) {
        "steps" -> HealthPermission.getWritePermission(StepsRecord::class)
        "heartRate" -> HealthPermission.getWritePermission(HeartRateRecord::class)
        "distance" -> HealthPermission.getWritePermission(DistanceRecord::class)
        "cyclingDistance" -> HealthPermission.getWritePermission(DistanceRecord::class)
        "activeCalories" -> HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class)
        "oxygenSaturation" -> HealthPermission.getWritePermission(OxygenSaturationRecord::class)
        "sleepSession" -> HealthPermission.getWritePermission(SleepSessionRecord::class)
        "workout" -> HealthPermission.getWritePermission(ExerciseSessionRecord::class)
        "restingHeartRate" -> HealthPermission.getWritePermission(RestingHeartRateRecord::class)
        "vo2Max" -> HealthPermission.getWritePermission(Vo2MaxRecord::class)
        else -> null
    }
}
