package dev.watchlink.app

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.metadata.Device
import androidx.health.connect.client.records.metadata.Metadata
import androidx.health.connect.client.units.Length
import androidx.health.connect.client.units.Energy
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

    fun insert(payload: JSONObject) {
        scope.launch {
            writeMutex.withLock {
                val result = runCatching { insertNow(payload) }.getOrElse { "건강 기록 실패: ${it.javaClass.simpleName}" }
                LinkRuntime.state.value = LinkRuntime.state.value.copy(healthStatus = result)
            }
        }
    }

    private suspend fun insertNow(payload: JSONObject): String {
        if (HealthConnectClient.getSdkStatus(context) != HealthConnectClient.SDK_AVAILABLE)
            return "Health Connect 사용 불가"
        val kind = payload.optString("kind")
        val id = payload.optString("sourceId")
        val startMs = payload.optLong("startMs")
        val endMs = payload.optLong("endMs")
        val value = payload.optDouble("value")
        val now = System.currentTimeMillis()
        if (id.isBlank() || startMs <= 0 || endMs < startMs || endMs > now + 60_000 ||
            startMs < now - 7L * 86_400_000 || !value.isFinite()) return "건강 기록 형식 오류"
        val client = HealthConnectClient.getOrCreate(context)
        val permission = when (kind) {
            "steps" -> HealthPermission.getWritePermission(StepsRecord::class)
            "heartRate" -> HealthPermission.getWritePermission(HeartRateRecord::class)
            "distance" -> HealthPermission.getWritePermission(DistanceRecord::class)
            "activeCalories" -> HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class)
            else -> return "건강 항목 미지원"
        }
        if (permission !in client.permissionController.getGrantedPermissions()) return "Galaxy 건강 쓰기 권한 필요"
        val model = payload.optString("deviceModel", "unknown").take(80)
        val manufacturer = payload.optString("manufacturer", "unknown").take(80)
        val device = Device(type = if (model.contains("Watch", true)) Device.TYPE_WATCH else Device.TYPE_UNKNOWN,
            manufacturer = manufacturer, model = model)
        val metadata = Metadata.unknownRecordingMethod(clientRecordId = "watchlink-$id", clientRecordVersion = 1,
            device = device)
        val start = Instant.ofEpochMilli(startMs)
        val end = Instant.ofEpochMilli(maxOf(startMs + 1, endMs))
        val startZone = ZoneOffset.ofTotalSeconds(payload.optInt("startOffsetSeconds", ZoneId.systemDefault().rules.getOffset(start).totalSeconds))
        val endZone = ZoneOffset.ofTotalSeconds(payload.optInt("endOffsetSeconds", startZone.totalSeconds))
        when (kind) {
            "steps" -> {
                val count = value.toLong()
                if (count !in 1..1_000_000) return "걸음 수 범위 오류"
                client.insertRecords(listOf(StepsRecord(start, startZone, end, endZone, count, metadata)))
            }
            "heartRate" -> {
                val bpm = value.toLong()
                if (bpm !in 1..300) return "심박수 범위 오류"
                client.insertRecords(listOf(HeartRateRecord(start, startZone, end, endZone,
                    listOf(HeartRateRecord.Sample(start, bpm)), metadata)))
            }
            "distance" -> {
                if (value !in 0.01..100_000.0) return "거리 범위 오류"
                client.insertRecords(listOf(DistanceRecord(start, startZone, end, endZone, Length.meters(value), metadata)))
            }
            "activeCalories" -> {
                if (value !in 0.01..20_000.0) return "활동 칼로리 범위 오류"
                client.insertRecords(listOf(ActiveCaloriesBurnedRecord(start, startZone, end, endZone, Energy.kilocalories(value), metadata)))
            }
        }
        val label = when (kind) {
            "steps" -> "걸음"
            "heartRate" -> "심박"
            "distance" -> "거리"
            else -> "활동 칼로리"
        }
        return "Health Connect에 $label 기록됨 · Samsung Health 표시 미확인"
    }
}
