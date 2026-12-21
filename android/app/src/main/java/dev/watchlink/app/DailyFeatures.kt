package dev.watchlink.app

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.view.CameraController
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.Date
import java.util.UUID
import java.text.SimpleDateFormat
import kotlin.math.roundToInt

internal data class CalendarEventSummary(val title: String, val startMs: Long, val endMs: Long)
internal data class SharedPhoneContact(val id: String, val name: String, val number: String)
internal data class WeatherLocation(
    val name: String,
    val region: String,
    val country: String,
    val latitude: Double,
    val longitude: Double,
    val timezone: String,
) {
    val label: String get() = listOf(name, region, country).filter { it.isNotBlank() }.distinct().joinToString(", ")
}
internal data class CurrentWeather(
    val location: String,
    val temperatureC: Double,
    val feelsLikeC: Double,
    val humidityPercent: Int,
    val precipitationMm: Double,
    val weatherCode: Int,
    val windKmh: Double,
    val isDay: Boolean,
    val localTime: String,
    val timezone: String,
) {
    fun toPayload(): JSONObject = JSONObject()
        .put("location", location.take(80))
        .put("temperatureC", temperatureC)
        .put("feelsLikeC", feelsLikeC)
        .put("humidityPercent", humidityPercent.coerceIn(0, 100))
        .put("precipitationMm", precipitationMm.coerceAtLeast(0.0))
        .put("weatherCode", weatherCode)
        .put("condition", weatherCodeLabel(weatherCode, isDay))
        .put("windKmh", windKmh.coerceAtLeast(0.0))
        .put("isDay", isDay)
        .put("localTime", localTime.take(40))
        .put("timezone", timezone.take(60))
        .put("source", "Open-Meteo")
        .put("observedAtMs", System.currentTimeMillis())
}

internal object CalendarFeature {
    suspend fun readUpcoming(context: Context, nowMs: Long = System.currentTimeMillis()): List<CalendarEventSummary> =
        withContext(Dispatchers.IO) {
            val endMs = nowMs + 7L * 24L * 60L * 60L * 1000L
            val projection = arrayOf(
                CalendarContract.Instances.BEGIN,
                CalendarContract.Instances.END,
                CalendarContract.Events.TITLE,
            )
            val events = mutableListOf<CalendarEventSummary>()
            CalendarContract.Instances.query(context.contentResolver, projection, nowMs, endMs)?.use { cursor ->
                val beginColumn = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endColumn = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val titleColumn = cursor.getColumnIndexOrThrow(CalendarContract.Events.TITLE)
                while (cursor.moveToNext() && events.size < 8) {
                    val start = cursor.getLong(beginColumn)
                    val end = cursor.getLong(endColumn)
                    if (end < nowMs || end < start) continue
                    val title = cursor.getString(titleColumn)?.trim().orEmpty().ifBlank { "일정" }
                    events += CalendarEventSummary(title.take(100), start, end)
                }
            }
            events.sortedBy { it.startMs }.take(8)
        }

    fun toPayload(events: List<CalendarEventSummary>): JSONObject {
        val rows = JSONArray()
        events.take(8).forEachIndexed { index, event ->
            rows.put(JSONObject()
                .put("id", "event-$index-${event.startMs}")
                .put("title", event.title.take(100))
                .put("startMs", event.startMs)
                .put("endMs", event.endMs))
        }
        return JSONObject().put("events", rows).put("rangeDays", 7)
            .put("sentAtMs", System.currentTimeMillis())
    }
}

internal object ContactsFeature {
    private const val PREFS = "watchlink_settings"
    private const val KEY = "user_selected_watch_contacts"
    private const val MAX_CONTACTS = 20

    fun readPickedContact(context: Context, uri: android.net.Uri): SharedPhoneContact? = runCatching {
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER,
        )
        context.contentResolver.query(uri, projection, null, null, null)?.use { cursor ->
            if (!cursor.moveToFirst()) return null
            val name = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME))
                ?.trim().orEmpty()
            val number = cursor.getString(cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER))
                ?.trim().orEmpty()
            if (name.isBlank() || number.isBlank()) return null
            SharedPhoneContact(UUID.randomUUID().toString(), name.take(80), number.take(40))
        }
    }.getOrNull()

    fun load(context: Context): List<SharedPhoneContact> = runCatching {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, "[]") ?: "[]"
        val values = JSONArray(raw)
        (0 until values.length()).mapNotNull { index ->
            val item = values.optJSONObject(index) ?: return@mapNotNull null
            val name = item.optString("name")
            val number = item.optString("number")
            if (name.isBlank() || number.isBlank()) null
            else SharedPhoneContact(item.optString("id").ifBlank { UUID.randomUUID().toString() }, name, number)
        }.take(MAX_CONTACTS)
    }.getOrDefault(emptyList())

    fun save(context: Context, contacts: List<SharedPhoneContact>) {
        val values = JSONArray()
        contacts.take(MAX_CONTACTS).forEach {
            values.put(JSONObject().put("id", it.id).put("name", it.name.take(80)).put("number", it.number.take(40)))
        }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, values.toString()).apply()
    }

    fun toPayload(contacts: List<SharedPhoneContact>): JSONObject {
        val rows = JSONArray()
        contacts.take(MAX_CONTACTS).forEach { contact ->
            rows.put(JSONObject().put("id", contact.id.take(64))
                .put("name", contact.name.take(80)).put("number", contact.number.take(40)))
        }
        return JSONObject().put("contacts", rows).put("sentAtMs", System.currentTimeMillis())
    }
}

internal object WeatherFeature {
    suspend fun search(query: String): List<WeatherLocation> = withContext(Dispatchers.IO) {
        val cleaned = query.trim().take(80)
        require(cleaned.length >= 2) { "도시 이름을 두 글자 이상 입력해 주세요." }
        val encoded = URLEncoder.encode(cleaned, "UTF-8")
        val root = getJson("https://geocoding-api.open-meteo.com/v1/search?name=$encoded&count=5&language=ko&format=json")
        val results = root.optJSONArray("results") ?: JSONArray()
        (0 until results.length()).mapNotNull { index ->
            val item = results.optJSONObject(index) ?: return@mapNotNull null
            WeatherLocation(
                name = item.optString("name"),
                region = item.optString("admin1"),
                country = item.optString("country"),
                latitude = item.optDouble("latitude", Double.NaN),
                longitude = item.optDouble("longitude", Double.NaN),
                timezone = item.optString("timezone", "auto"),
            ).takeIf { it.name.isNotBlank() && it.latitude.isFinite() && it.longitude.isFinite() }
        }
    }

    suspend fun current(location: WeatherLocation): CurrentWeather = withContext(Dispatchers.IO) {
        require(location.latitude.isFinite() && location.longitude.isFinite()) { "위치 좌표가 올바르지 않습니다." }
        val params = "latitude=${location.latitude}&longitude=${location.longitude}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,precipitation,weather_code,wind_speed_10m,is_day" +
            "&timezone=auto"
        val root = getJson("https://api.open-meteo.com/v1/forecast?$params")
        val current = root.optJSONObject("current") ?: throw IllegalStateException("현재 날씨 응답이 비어 있습니다.")
        CurrentWeather(
            location = location.label,
            temperatureC = current.getDouble("temperature_2m"),
            feelsLikeC = current.optDouble("apparent_temperature", current.optDouble("temperature_2m")),
            humidityPercent = current.optInt("relative_humidity_2m", 0),
            precipitationMm = current.optDouble("precipitation", 0.0),
            weatherCode = current.optInt("weather_code", -1),
            windKmh = current.optDouble("wind_speed_10m", 0.0),
            isDay = current.optInt("is_day", 1) == 1,
            localTime = current.optString("time"),
            timezone = root.optString("timezone", location.timezone),
        )
    }

    private fun getJson(address: String): JSONObject {
        val connection = (URL(address).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("User-Agent", "WatchLink-Android/0.2")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("날씨 서버 응답 오류 · HTTP $code")
            val body = connection.inputStream.bufferedReader().use { it.readText() }
            require(body.length <= 500_000) { "날씨 응답이 너무 큽니다." }
            return JSONObject(body)
        } finally {
            connection.disconnect()
        }
    }
}

internal fun weatherCodeLabel(code: Int, isDay: Boolean): String = when (code) {
    0 -> if (isDay) "맑음" else "맑은 밤"
    1 -> "대체로 맑음"
    2 -> "구름 조금"
    3 -> "흐림"
    45, 48 -> "안개"
    51, 53, 55 -> "이슬비"
    56, 57 -> "어는 이슬비"
    61, 63, 65 -> "비"
    66, 67 -> "어는 비"
    71, 73, 75, 77 -> "눈"
    80, 81, 82 -> "소나기"
    85, 86 -> "눈 소나기"
    95, 96, 99 -> "뇌우"
    else -> "날씨 코드 $code"
}

@Composable
fun CalendarPage(context: Context) {
    var events by remember { mutableStateOf(emptyList<CalendarEventSummary>()) }
    var status by remember { mutableStateOf("다음 7일의 일정 제목과 시간만 읽습니다.") }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val state by LinkRuntime.state.collectAsState()

    suspend fun readAndSend() {
        loading = true
        status = "일정 읽는 중…"
        try {
            val result = CalendarFeature.readUpcoming(context)
            events = result
            if (LinkRuntime.service?.isReady() == true) {
                LinkRuntime.send("calendar_snapshot", CalendarFeature.toPayload(result))
                status = if (result.isEmpty()) "일정 없음 · 워치에 빈 목록을 보냈습니다." else "${result.size}개 일정 전송 · 워치 응답 대기"
            } else {
                status = if (result.isEmpty()) "다음 7일 일정이 없습니다. 워치 연결 후 다시 확인할 수 있습니다." else "${result.size}개 일정 읽음 · 워치 연결 후 전송할 수 있습니다."
            }
        } catch (error: Exception) {
            status = error.message ?: "일정을 읽지 못했습니다."
        } finally {
            loading = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) scope.launch { readAndSend() } else status = "일정 접근 권한이 없어 읽지 않았습니다."
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            SectionLabel("다음 7일")
            Text("다음 7일의 일정 제목과 시간만 WatchLink로 보냅니다. 설명, 참석자, 알림은 공유하지 않습니다.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    if (context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED)
                        scope.launch { readAndSend() }
                    else permissionLauncher.launch(Manifest.permission.READ_CALENDAR)
                },
                enabled = !loading,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text(if (loading) "일정 읽는 중…" else "일정 읽고 워치에 보내기") }
            Spacer(Modifier.height(8.dp))
            Text(status, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.lastResult == "calendar_received") {
                Text("워치가 캘린더 수신을 확인했습니다.",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
            }
            if (!state.paired) {
                Text("워치가 연결되지 않아 현재 전송은 대기 상태입니다.",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
            }
        }
        if (events.isNotEmpty()) {
            GroupCard {
                SectionLabel("미리보기")
                events.forEachIndexed { index, event ->
                    if (index > 0) androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(event.title, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatEventTime(event.startMs, event.endMs),
                            style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
fun WeatherPage(context: Context) {
    val prefs = remember { context.getSharedPreferences("watchlink_settings", Context.MODE_PRIVATE) }
    var query by remember { mutableStateOf(prefs.getString("weather_city_query", "서울") ?: "서울") }
    var locations by remember { mutableStateOf(emptyList<WeatherLocation>()) }
    var selected by remember {
        val latitude = prefs.getString("weather_latitude", null)?.toDoubleOrNull()
        val longitude = prefs.getString("weather_longitude", null)?.toDoubleOrNull()
        mutableStateOf(if (latitude != null && longitude != null) WeatherLocation(
            prefs.getString("weather_city_name", "서울") ?: "서울",
            prefs.getString("weather_city_region", "") ?: "",
            prefs.getString("weather_city_country", "") ?: "",
            latitude, longitude, prefs.getString("weather_timezone", "auto") ?: "auto",
        ) else null)
    }
    var weather by remember { mutableStateOf<CurrentWeather?>(null) }
    var status by remember { mutableStateOf("도시를 검색하고 현재 날씨를 확인하세요.") }
    var busy by remember { mutableStateOf(false) }
    val state by LinkRuntime.state.collectAsState()
    val scope = rememberCoroutineScope()

    fun selectCity(location: WeatherLocation) {
        selected = location
        prefs.edit()
            .putString("weather_city_query", query)
            .putString("weather_city_name", location.name)
            .putString("weather_city_region", location.region)
            .putString("weather_city_country", location.country)
            .putString("weather_latitude", location.latitude.toString())
            .putString("weather_longitude", location.longitude.toString())
            .putString("weather_timezone", location.timezone)
            .apply()
        locations = emptyList()
        scope.launch {
            busy = true
            status = "${location.label} 날씨 확인 중…"
            try {
                val current = WeatherFeature.current(location)
                weather = current
                status = "${current.conditionLabel()} · ${current.localTime} · Open-Meteo"
                if (LinkRuntime.service?.isReady() == true) {
                    LinkRuntime.send("weather_snapshot", current.toPayload())
                    status = "${current.conditionLabel()} · 워치에 전송했습니다."
                }
            } catch (error: Exception) {
                status = error.message ?: "날씨를 가져오지 못했습니다."
            } finally {
                busy = false
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            SectionLabel("도시 선택")
            Text("도시 이름과 선택한 좌표를 Open-Meteo에 요청합니다. 위치 권한은 요청하지 않습니다.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it.take(80) },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("도시") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = {
                    scope.launch {
                        busy = true
                        status = "도시 검색 중…"
                        try {
                            locations = WeatherFeature.search(query)
                            status = if (locations.isEmpty()) "일치하는 도시가 없습니다." else "지역을 선택하세요."
                        } catch (error: Exception) {
                            status = error.message ?: "도시 검색에 실패했습니다."
                        } finally {
                            busy = false
                        }
                    }
                },
                enabled = !busy && query.trim().length >= 2,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text(if (busy) "불러오는 중…" else "도시 검색") }
            selected?.let { savedLocation ->
                Spacer(Modifier.height(6.dp))
                OutlinedButton(
                    onClick = {
                        scope.launch {
                            busy = true
                            status = "${savedLocation.label} 날씨 확인 중…"
                            try {
                                val current = WeatherFeature.current(savedLocation)
                                weather = current
                                status = if (state.paired) "${current.conditionLabel()} · 워치에 전송했습니다."
                                    else "${current.conditionLabel()} · 워치 연결 후 전송할 수 있습니다."
                                if (state.paired) LinkRuntime.send("weather_snapshot", current.toPayload())
                            } catch (error: Exception) {
                                status = error.message ?: "날씨를 가져오지 못했습니다."
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text("저장한 도시 날씨 새로고침") }
            }
            locations.forEach { location ->
                androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = 5.dp))
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !busy) { selectCity(location) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(location.label, modifier = Modifier.weight(1f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("›", fontSize = 24.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(status, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.lastResult == "weather_received") {
                    Text("워치가 날씨 수신을 확인했습니다.",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
                }
        }
        weather?.let { current ->
            GroupCard {
                SectionLabel(current.location)
                Text("${current.temperatureC.roundToInt()}°", style = androidx.compose.material3.MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.SemiBold, color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
                Text(current.conditionLabel(), style = androidx.compose.material3.MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Text("체감 ${current.feelsLikeC.roundToInt()}°  ·  습도 ${current.humidityPercent}%  ·  바람 ${current.windKmh.roundToInt()} km/h",
                    style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                if (state.paired) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = { LinkRuntime.send("weather_snapshot", current.toPayload()) },
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(16.dp),
                    ) { Text("워치에 날씨 보내기") }
                } else {
                    Spacer(Modifier.height(8.dp))
                    Text("WatchLink 연결 후 날씨를 전송할 수 있습니다.",
                        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text("출처 · Open-Meteo", style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun ContactsPage(context: Context) {
    var contacts by remember { mutableStateOf(ContactsFeature.load(context)) }
    var status by remember { mutableStateOf("공유할 연락처만 직접 선택하세요. 전체 주소록 권한은 요청하지 않습니다.") }
    val state by LinkRuntime.state.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val uri = result.data?.data
        val selected = uri?.let { ContactsFeature.readPickedContact(context, it) }
        if (selected == null) {
            status = if (result.resultCode == android.app.Activity.RESULT_CANCELED) "연락처 선택을 취소했습니다." else "연락처 정보를 읽지 못했습니다."
        } else if (contacts.size >= 20) {
            status = "워치에 공유할 연락처는 최대 20명입니다."
        } else if (contacts.any { it.number == selected.number }) {
            status = "이미 선택한 전화번호입니다."
        } else {
            contacts = contacts + selected
            ContactsFeature.save(context, contacts)
            status = "${selected.name}을 선택 목록에 추가했습니다."
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            SectionLabel("선택한 연락처")
            Text("선택한 이름과 전화번호만 Galaxy에 저장하고, 사용자가 누를 때 워치로 보냅니다.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    picker.launch(Intent(Intent.ACTION_PICK).apply {
                        type = ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE
                    })
                },
                enabled = contacts.size < 20,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("연락처 선택") }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    if (LinkRuntime.service?.isReady() == true) {
                        LinkRuntime.send("contacts_snapshot", ContactsFeature.toPayload(contacts))
                        status = "${contacts.size}개 연락처 전송 · 워치 응답 대기"
                    } else status = "먼저 WatchLink 워치를 연결해 주세요."
                },
                enabled = state.paired,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(16.dp),
            ) { Text("선택한 연락처를 워치로 보내기") }
            Spacer(Modifier.height(6.dp))
            Text(status, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            if (state.lastResult == "contacts_received") {
                Text("워치가 연락처 수신을 확인했습니다.",
                    style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
            }
        }
        if (contacts.isNotEmpty()) {
            GroupCard {
                contacts.forEachIndexed { index, contact ->
                    if (index > 0) androidx.compose.material3.HorizontalDivider(modifier = Modifier.padding(vertical = 5.dp))
                    Row(Modifier.fillMaxWidth().padding(vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(contact.name, fontWeight = FontWeight.Medium)
                            Text(contact.number, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        androidx.compose.material3.TextButton(onClick = {
                            contacts = contacts.filterNot { it.id == contact.id }
                            ContactsFeature.save(context, contacts)
                            status = "${contact.name}을 목록에서 제거했습니다."
                        }) { Text("삭제") }
                    }
                }
            }
        }
    }
}

@Composable
fun CameraPage(activity: MainActivity) {
    var cameraGranted by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(activity, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    var busy by remember { mutableStateOf(false) }
    var frontLens by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf("WatchLink 카메라를 열어 워치 셔터를 준비합니다.") }
    var cameraForeground by remember { mutableStateOf(activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) }
    val state by LinkRuntime.state.collectAsState()
    val scope = rememberCoroutineScope()
    val controller = remember(activity) {
        LifecycleCameraController(activity).apply {
            cameraSelector = CameraSelector.DEFAULT_BACK_CAMERA
            setEnabledUseCases(CameraController.IMAGE_CAPTURE)
        }
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        cameraGranted = granted
        status = if (granted) "카메라 준비 중…" else "카메라 권한이 없어 미리보기와 촬영을 사용할 수 없습니다."
    }

    fun selectLens(useFront: Boolean, requestId: String? = null) {
        val selector = if (useFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
        val available = runCatching { controller.hasCamera(selector) }.getOrDefault(false)
        if (available) {
            controller.cameraSelector = selector
            frontLens = useFront
            status = if (useFront) "전면 카메라로 전환했습니다." else "후면 카메라로 전환했습니다."
            requestId?.let { LinkRuntime.send("result", JSONObject().put("for", it)
                .put("status", if (useFront) "camera_lens_front" else "camera_lens_back")) }
        } else {
            status = "요청한 렌즈를 사용할 수 없습니다."
            requestId?.let { LinkRuntime.send("result", JSONObject().put("for", it).put("status", "camera_lens_unavailable")) }
        }
    }

    fun capture(requestId: String? = null, delaySeconds: Int = 0) {
        if (!cameraGranted || busy) {
            if (requestId != null) LinkRuntime.send("result", JSONObject().put("for", requestId).put("status", "camera_busy"))
            return
        }
        busy = true
        status = if (delaySeconds > 0) "${delaySeconds}초 타이머 · 촬영 준비" else "촬영 중…"
        scope.launch {
            if (delaySeconds > 0) delay(delaySeconds * 1_000L)
            if (!cameraGranted || !cameraForeground || !LinkRuntime.cameraPageActive) {
                busy = false
                status = "카메라 화면이 닫혀 촬영을 취소했습니다."
                requestId?.let { LinkRuntime.send("result", JSONObject().put("for", it).put("status", "camera_not_open")) }
                return@launch
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "WatchLink_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.jpg")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/WatchLink")
            }
            val output = ImageCapture.OutputFileOptions.Builder(
                activity.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values,
            ).build()
            controller.takePicture(output, ContextCompat.getMainExecutor(activity), object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                    busy = false
                    status = "사진을 Pictures/WatchLink에 저장했습니다."
                    requestId?.let { LinkRuntime.send("result", JSONObject().put("for", it).put("status", "camera_saved")) }
                }

                override fun onError(error: ImageCaptureException) {
                    busy = false
                    status = error.message?.let { "촬영 실패 · $it" } ?: "촬영하지 못했습니다."
                    requestId?.let { LinkRuntime.send("result", JSONObject().put("for", it).put("status", "camera_failed")) }
                }
            })
        }
    }

    DisposableEffect(controller, cameraGranted) {
        var observer: LifecycleEventObserver? = null
        if (cameraGranted) {
            controller.bindToLifecycle(activity)
            observer = LifecycleEventObserver { _, _ ->
                val active = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                cameraForeground = active
                LinkRuntime.cameraPageActive = active
            }
            activity.lifecycle.addObserver(observer)
            cameraForeground = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
            LinkRuntime.cameraPageActive = cameraForeground
        } else LinkRuntime.cameraPageActive = false
        onDispose {
            observer?.let(activity.lifecycle::removeObserver)
            LinkRuntime.cameraPageActive = false
            controller.unbind()
        }
    }
    LaunchedEffect(cameraGranted, state.paired, cameraForeground) {
        if (cameraGranted && state.paired && cameraForeground)
            LinkRuntime.send("result", JSONObject().put("status", "camera_ready"))
    }
    LaunchedEffect(cameraGranted) {
        if (cameraGranted) LinkRuntime.cameraRequests.collect { request ->
            when (request.action) {
                "shutter" -> capture(request.messageId, request.delaySeconds)
                "lens_front" -> selectLens(true, request.messageId)
                "lens_back" -> selectLens(false, request.messageId)
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            SectionLabel("WatchLink 카메라")
            Text("워치 셔터를 쓰는 동안 이 화면을 Galaxy에 열어 두세요. 촬영 사진은 Pictures/WatchLink에 저장됩니다.",
                style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            if (cameraGranted) {
                AndroidView(
                    factory = { context -> PreviewView(context).apply {
                        scaleType = PreviewView.ScaleType.FILL_CENTER
                        this.controller = controller
                    } },
                    update = { it.controller = controller },
                    modifier = Modifier.fillMaxWidth().height(320.dp).clip(RoundedCornerShape(18.dp)),
                )
                Spacer(Modifier.height(10.dp))
                Button(
                    onClick = { capture() },
                    enabled = !busy,
                    modifier = Modifier.fillMaxWidth().height(52.dp),
                    shape = RoundedCornerShape(17.dp),
                ) { Text(if (busy) "촬영 중…" else "Galaxy에서 직접 촬영") }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { selectLens(false) },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) { Text("후면") }
                    OutlinedButton(onClick = { selectLens(true) },
                        modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) { Text("전면") }
                }
                Text(if (frontLens) "전면 렌즈" else "후면 렌즈", style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(
                    onClick = { LinkRuntime.send("result", JSONObject().put("status", "camera_ready")) },
                    enabled = state.paired,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp),
                ) { Text(if (state.paired) "워치 셔터 연결됨" else "워치 연결 대기") }
            } else {
                Button(
                    onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.fillMaxWidth().height(50.dp),
                    shape = RoundedCornerShape(17.dp),
                ) { Text("카메라 권한 허용") }
            }
            Spacer(Modifier.height(6.dp))
            Text(status, style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (state.lastResult == "camera_saved") {
            GroupCard {
                Text("워치 원격 촬영이 완료되었습니다.",
                    style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.primary)
            }
        }
    }
}

private fun CurrentWeather.conditionLabel(): String = weatherCodeLabel(weatherCode, isDay)

private fun formatEventTime(startMs: Long, endMs: Long): String {
    val zone = ZoneId.systemDefault()
    val date = DateTimeFormatter.ofPattern("M월 d일 (E)", Locale.KOREAN)
    val time = DateTimeFormatter.ofPattern("HH:mm", Locale.KOREAN)
    val start = Instant.ofEpochMilli(startMs).atZone(zone)
    val end = Instant.ofEpochMilli(endMs).atZone(zone)
    return if (start.toLocalDate() == end.toLocalDate()) {
        "${start.format(date)} · ${start.format(time)}–${end.format(time)}"
    } else "${start.format(date)} ${start.format(time)} – ${end.format(date)} ${end.format(time)}"
}
