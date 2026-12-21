package dev.watchlink.app

import android.content.Context
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.Record
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import androidx.health.connect.client.request.ReadRecordsRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import kotlin.reflect.KClass

data class HealthExportResult(
    val csv: String,
    val exportedRows: Int,
    val start: Instant,
    val end: Instant,
    val truncated: Boolean,
)

data class HealthCsvRow(
    val recordType: String,
    val start: String,
    val end: String,
    val value: String,
    val unit: String,
    val source: String,
)

object HealthCsvWriter {
    private val header = listOf("record_type", "start_time", "end_time", "value", "unit", "source_package")

    fun write(rows: List<HealthCsvRow>): String = buildString {
        appendLine(header.joinToString(",") { escape(it) })
        rows.forEach { row ->
            appendLine(listOf(row.recordType, row.start, row.end, row.value, row.unit, row.source)
                .joinToString(",") { escape(it) })
        }
    }

    private fun escape(value: String): String {
        val first = value.trimStart().firstOrNull()
        val safe = if (first != null && first in setOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
        return "\"${safe.replace("\"", "\"\"")}\""
    }
}

class HealthRecordExporter(private val context: Context) {
    suspend fun exportLast30Days(now: Instant = Instant.now()): HealthExportResult {
        check(HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE) {
            "Health Connect를 사용할 수 없습니다."
        }
        val client = HealthConnectClient.getOrCreate(context)
        val granted = client.permissionController.getGrantedPermissions()
        val end = now
        val start = now.minus(30, ChronoUnit.DAYS)
        val range = TimeRangeFilter.between(start, end)
        val rows = mutableListOf<HealthCsvRow>()
        var truncated = false

        suspend fun <T : Record> read(type: KClass<T>, permission: String, convert: (T) -> List<HealthCsvRow>) {
            if (permission !in granted) return
            if (rows.size >= MAX_ROWS) {
                truncated = true
                return
            }
            var pageToken: String? = null
            var pages = 0
            do {
                val response = client.readRecords(
                    ReadRecordsRequest(type, range, pageSize = 1000, pageToken = pageToken),
                )
                response.records.forEach { record ->
                    val converted = convert(record)
                    val remaining = (MAX_ROWS - rows.size).coerceAtLeast(0)
                    rows += converted.take(remaining)
                    if (converted.size > remaining) truncated = true
                }
                pageToken = response.pageToken
                pages += 1
            } while (pageToken != null && pages < MAX_PAGES && rows.size < MAX_ROWS)
            if (pageToken != null) truncated = true
        }

        fun source(record: Record) = record.metadata.dataOrigin.packageName
        fun instant(value: Instant) = value.toString()

        read(StepsRecord::class, HealthPermission.getReadPermission(StepsRecord::class)) { record ->
            listOf(HealthCsvRow("steps", instant(record.startTime), instant(record.endTime), record.count.toString(), "count", source(record)))
        }
        read(HeartRateRecord::class, HealthPermission.getReadPermission(HeartRateRecord::class)) { record ->
            record.samples.map { sample ->
                HealthCsvRow("heart_rate", instant(sample.time), instant(sample.time), sample.beatsPerMinute.toString(), "bpm", source(record))
            }
        }
        read(DistanceRecord::class, HealthPermission.getReadPermission(DistanceRecord::class)) { record ->
            listOf(HealthCsvRow("distance", instant(record.startTime), instant(record.endTime), record.distance.inMeters.toString(), "m", source(record)))
        }
        read(ActiveCaloriesBurnedRecord::class, HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class)) { record ->
            listOf(HealthCsvRow("active_calories", instant(record.startTime), instant(record.endTime), record.energy.inKilocalories.toString(), "kcal", source(record)))
        }
        read(OxygenSaturationRecord::class, HealthPermission.getReadPermission(OxygenSaturationRecord::class)) { record ->
            listOf(HealthCsvRow("oxygen_saturation", instant(record.time), instant(record.time), record.percentage.value.toString(), "%", source(record)))
        }
        read(SleepSessionRecord::class, HealthPermission.getReadPermission(SleepSessionRecord::class)) { record ->
            val total = Duration.between(record.startTime, record.endTime).toMinutes()
            listOf(HealthCsvRow("sleep_session", instant(record.startTime), instant(record.endTime), total.toString(), "min", source(record)))
        }
        read(ExerciseSessionRecord::class, HealthPermission.getReadPermission(ExerciseSessionRecord::class)) { record ->
            val type = ExerciseSessionRecord.EXERCISE_TYPE_INT_TO_STRING_MAP[record.exerciseType] ?: record.exerciseType.toString()
            val minutes = Duration.between(record.startTime, record.endTime).toMinutes()
            listOf(HealthCsvRow("exercise_$type", instant(record.startTime), instant(record.endTime), minutes.toString(), "min", source(record)))
        }
        read(RestingHeartRateRecord::class, HealthPermission.getReadPermission(RestingHeartRateRecord::class)) { record ->
            listOf(HealthCsvRow("resting_heart_rate", instant(record.time), instant(record.time), record.beatsPerMinute.toString(), "bpm", source(record)))
        }
        read(Vo2MaxRecord::class, HealthPermission.getReadPermission(Vo2MaxRecord::class)) { record ->
            listOf(HealthCsvRow("vo2_max", instant(record.time), instant(record.time), record.vo2MillilitersPerMinuteKilogram.toString(), "ml/kg/min", source(record)))
        }

        check(rows.isNotEmpty()) { "내보낼 기록이 없거나 Health Connect 읽기 권한을 허용하지 않았습니다." }
        rows.sortWith(compareBy<HealthCsvRow>({ it.start }, { it.recordType }))
        return HealthExportResult(HealthCsvWriter.write(rows), rows.size, start, end, truncated)
    }

    private companion object {
        const val MAX_ROWS = 100_000
        const val MAX_PAGES = 100
    }
}
