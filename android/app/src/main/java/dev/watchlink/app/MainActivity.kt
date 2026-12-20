package dev.watchlink.app

import android.Manifest
import android.app.Activity
import android.bluetooth.BluetoothManager
import android.companion.AssociationInfo
import android.companion.AssociationRequest
import android.companion.BluetoothDeviceFilter
import android.companion.CompanionDeviceManager
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.telecom.TelecomManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.PermissionController
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.HeartRateRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.DistanceRecord
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.OxygenSaturationRecord
import androidx.health.connect.client.records.SleepSessionRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.time.format.DateTimeFormatter
import java.util.regex.Pattern

private val LinkBlue = Color(0xFF007AFF)
private val LinkMint = Color(0xFF34C759)
private val LightColors = lightColorScheme(
    primary = LinkBlue,
    onPrimary = Color.White,
    secondary = LinkMint,
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF17171B),
    surface = Color.White,
    onSurface = Color(0xFF17171B),
    surfaceVariant = Color(0xFFE8E8EF),
    onSurfaceVariant = Color(0xFF62636B),
    outline = Color(0xFF898A92),
    error = Color(0xFFB3261E),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF91BFFF),
    onPrimary = Color(0xFF062D64),
    secondary = Color(0xFF83D9CC),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4F4F7),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF4F4F7),
    surfaceVariant = Color(0xFF29292D),
    onSurfaceVariant = Color(0xFFB7B7BF),
    outline = Color(0xFF6E6E75),
    error = Color(0xFFFF8A80),
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { WatchLinkScreen(this) }
    }

    fun command(action: String) {
        val intent = Intent(this, BleLinkService::class.java).setAction(action)
        if (action == BleLinkService.ACTION_START) startForegroundService(intent) else startService(intent)
    }
}

private enum class MainTab(val label: String) {
    Link("내 시계"), Notifications("알림"), Calls("전화"), Health("건강"), Settings("설정"),
    Calendar("캘린더"), Weather("날씨"), Contacts("연락처"), Camera("카메라"),
    Gallery("기능"), Discover("발견하기")
}

private data class HomeRoute(val title: String, val detail: String, val tab: MainTab)

private data class AppUpdateUiState(
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val status: String = "앱을 열 때 새 버전을 확인합니다.",
    val release: AppUpdateRelease? = null,
    val downloadedApk: java.io.File? = null,
)

@Composable
private fun WatchLinkScreen(activity: MainActivity) {
    val state by LinkRuntime.state.collectAsState()
    val observed by LinkRuntime.observedPackages.collectAsState()
    val prefs = remember { activity.getSharedPreferences("watchlink_settings", Context.MODE_PRIVATE) }
    var allowed by remember { mutableStateOf(prefs.getStringSet("allowed_packages", emptySet()).orEmpty().toSet()) }
    var tab by remember { mutableStateOf(MainTab.Link) }
    var associationMessage by remember { mutableStateOf("") }
    var healthSummary by remember { mutableStateOf(TodayHealthSummary()) }
    var healthBusy by remember { mutableStateOf(false) }
    var healthPermissionStatus by remember { mutableStateOf("항목별 권한을 선택할 수 있습니다.") }
    var appUpdate by remember { mutableStateOf(AppUpdateUiState()) }
    var showUnpairConfirmation by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val capabilities = remember(activity, associationMessage) { AndroidCapabilityRegistry(activity).capabilities() }
    val startPermissions = remember {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.POST_NOTIFICATIONS)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result[Manifest.permission.BLUETOOTH_CONNECT] == true && result[Manifest.permission.BLUETOOTH_ADVERTISE] == true)
            activity.command(BleLinkService.ACTION_START)
    }
    val associationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        associationMessage = if (result.resultCode == Activity.RESULT_OK)
            "기기 선택이 끝났습니다. Telecom 연결과 실제 통화 권한은 추가로 확인해야 합니다."
        else "기기 선택이 취소되었습니다."
    }
    val healthPermissions = remember { setOf(
        HealthPermission.getReadPermission(StepsRecord::class),
        HealthPermission.getReadPermission(HeartRateRecord::class),
        HealthPermission.getReadPermission(DistanceRecord::class),
        HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getReadPermission(OxygenSaturationRecord::class),
        HealthPermission.getReadPermission(SleepSessionRecord::class),
        HealthPermission.getReadPermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(OxygenSaturationRecord::class),
        HealthPermission.getWritePermission(SleepSessionRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
    ) }
    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        healthPermissionStatus = if (granted.containsAll(healthPermissions)) "건강 7개 항목의 읽기·쓰기 권한이 허용되었습니다."
        else "허용된 건강 항목만 사용할 수 있습니다."
        scope.launch { healthSummary = HealthReader(activity).readToday() }
    }
    fun checkAppUpdate() {
        if (appUpdate.checking || appUpdate.downloading) return
        appUpdate = appUpdate.copy(checking = true, status = "새 버전 확인 중…")
        prefs.edit().putLong("app_update_last_check", System.currentTimeMillis()).apply()
        scope.launch {
            try {
                when (val result = AppUpdateManager.checkLatest(activity)) {
                    is AppUpdateCheck.Current -> appUpdate = AppUpdateUiState(
                        status = "최신 버전입니다 · ${result.latestVersion}",
                    )
                    is AppUpdateCheck.Available -> appUpdate = AppUpdateUiState(
                        status = "새 버전 ${result.release.version}을 설치할 수 있습니다.",
                        release = result.release,
                    )
                }
            } catch (error: Exception) {
                appUpdate = appUpdate.copy(
                    checking = false,
                    status = error.message ?: "업데이트를 확인하지 못했습니다.",
                )
            }
        }
    }
    fun launchDownloadedUpdate(apk: java.io.File) {
        try {
            val installerOpened = AppUpdateManager.openInstaller(activity, apk)
            appUpdate = appUpdate.copy(status = if (installerOpened)
                "Android 설치 확인 화면에서 업데이트를 승인해 주세요."
            else "설정에서 WatchLink의 앱 설치를 허용한 뒤 이 버튼을 다시 눌러 주세요.")
        } catch (error: Exception) {
            appUpdate = appUpdate.copy(status = error.message ?: "설치 화면을 열지 못했습니다.")
        }
    }
    fun downloadOrInstallUpdate() {
        val cachedApk = appUpdate.downloadedApk
        if (cachedApk != null) {
            launchDownloadedUpdate(cachedApk)
            return
        }
        val release = appUpdate.release ?: return
        appUpdate = appUpdate.copy(downloading = true, progress = 0, status = "업데이트 파일 확인 중…")
        scope.launch {
            try {
                val apk = AppUpdateManager.downloadAndVerify(activity, release) { progress ->
                    scope.launch {
                        appUpdate = appUpdate.copy(progress = progress, status = "업데이트 다운로드 · $progress%")
                    }
                }
                appUpdate = appUpdate.copy(
                    downloading = false,
                    progress = 100,
                    downloadedApk = apk,
                    status = "APK 서명과 앱 버전을 확인했습니다.",
                )
                launchDownloadedUpdate(apk)
            } catch (error: Exception) {
                appUpdate = appUpdate.copy(
                    downloading = false,
                    status = error.message ?: "업데이트를 다운로드하지 못했습니다.",
                )
            }
        }
    }
    LaunchedEffect(Unit) {
        val lastCheck = prefs.getLong("app_update_last_check", 0L)
        if (System.currentTimeMillis() - lastCheck >= 12L * 60L * 60L * 1000L) checkAppUpdate()
    }
    val companionManager = remember { activity.getSystemService(CompanionDeviceManager::class.java) }
    val hasAssociation = remember(associationMessage) { hasAssociatedDevice(companionManager) }
    val hasCallPermission = activity.getSystemService(TelecomManager::class.java).hasManageOngoingCallsPermission()
    val rootTab = when (tab) {
        MainTab.Gallery -> MainTab.Gallery
        MainTab.Discover -> MainTab.Discover
        else -> MainTab.Link
    }

    MaterialTheme(colorScheme = if (androidx.compose.foundation.isSystemInDarkTheme()) DarkColors else LightColors) {
        val colors = MaterialTheme.colorScheme
        Box(Modifier.fillMaxSize().background(colors.background)) {
            CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
                Scaffold(
                    containerColor = Color.Transparent,
                    bottomBar = {
                        WatchLinkTabBar(selected = rootTab, onSelect = { tab = it })
                    },
                ) { padding ->
                    Column(
                        Modifier.fillMaxSize()
                            .padding(padding)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp)
                            .padding(top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp),
                    ) {
                        PageHeading(tab, onBack = { tab = MainTab.Link })
                        when (tab) {
                        MainTab.Link -> LinkPage(
                            state = state,
                            onStart = {
                                if (startPermissions.any { activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED })
                                    permissionLauncher.launch(startPermissions)
                                else activity.command(BleLinkService.ACTION_START)
                            },
                            onStop = { activity.command(BleLinkService.ACTION_STOP) },
                            onConfirm = { activity.command(BleLinkService.ACTION_CONFIRM) },
                            onFindWatch = { LinkRuntime.send("find_watch", ttlMs = 10_000) },
                            onNavigate = { tab = it },
                        )
                        MainTab.Notifications -> NotificationPage(
                            activity = activity,
                            observed = observed,
                            allowed = allowed,
                            onAllowedChange = { pkg, checked ->
                                allowed = if (checked) allowed + pkg else allowed - pkg
                                prefs.edit().putStringSet("allowed_packages", allowed).apply()
                                NotificationBridge.active?.syncActive()
                            },
                        )
                        MainTab.Calls -> CallPage(
                            activity = activity,
                            hasPermission = hasCallPermission,
                            hasAssociation = hasAssociation,
                            message = associationMessage,
                            onAssociate = {
                                if (Build.VERSION.SDK_INT >= 31) {
                                    try {
                                        if (hasAssociatedDevice(companionManager)) {
                                            associationMessage = "이미 Android 동반 기기가 등록되어 있습니다."
                                            return@CallPage
                                        }
                                        val request = AssociationRequest.Builder()
                                            .addDeviceFilter(BluetoothDeviceFilter.Builder().setNamePattern(Pattern.compile(".*")).build())
                                            .setDeviceProfile(AssociationRequest.DEVICE_PROFILE_WATCH)
                                            .setDisplayName("WatchLink Apple Watch")
                                            .build()
                                        companionManager.associate(request, activity.mainExecutor, object : CompanionDeviceManager.Callback() {
                                            override fun onAssociationPending(sender: IntentSender) {
                                                associationLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                            }
                                            @Suppress("DEPRECATION")
                                            @Deprecated("Used by Android 12 and 12L companion selection")
                                            override fun onDeviceFound(sender: IntentSender) {
                                                associationLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                            }
                                            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                                                associationMessage = "동반 기기 등록됨 · 전화 서비스 결합은 실기기에서 확인해야 합니다."
                                            }
                                            override fun onFailure(error: CharSequence?) {
                                                associationMessage = error?.toString() ?: "동반 기기 등록에 실패했습니다."
                                            }
                                        })
                                    } catch (error: Exception) {
                                        associationMessage = error.message ?: "동반 기기 등록을 사용할 수 없습니다."
                                    }
                                } else associationMessage = "Android 12 이상이 필요합니다."
                            },
                            onDisassociate = {
                                disassociateAll(companionManager)
                                associationMessage = "Android 동반 기기 등록을 해제했습니다."
                            },
                        )
                        MainTab.Health -> HealthPage(
                            activity = activity,
                            summary = healthSummary,
                            busy = healthBusy,
                            permissionStatus = healthPermissionStatus,
                            onRefresh = {
                                scope.launch {
                                    healthBusy = true
                                    healthSummary = HealthReader(activity).readToday()
                                    healthBusy = false
                                }
                            },
                            onPermissions = { healthLauncher.launch(healthPermissions) },
                        )
                        MainTab.Settings -> SettingsPage(
                            activity = activity,
                            state = state,
                            appVersion = activity.packageManager.getPackageInfo(activity.packageName, 0).versionName.orEmpty(),
                            appUpdate = appUpdate,
                            onCheckUpdates = ::checkAppUpdate,
                            onInstallUpdate = ::downloadOrInstallUpdate,
                            onHideContent = { hidden ->
                                prefs.edit().putBoolean("hide_notification_content", hidden).apply()
                                NotificationBridge.active?.syncActive()
                                LinkRuntime.state.value = LinkRuntime.state.value.copy(
                                    hideNotificationContent = hidden,
                                    settingsStatus = if (state.paired) "Galaxy에 저장 · 워치 반영 대기" else "Galaxy에 저장 · 워치 연결 시 동기화",
                                )
                                LinkRuntime.send("settings_patch", org.json.JSONObject()
                                    .put("revision", System.currentTimeMillis())
                                    .put("values", org.json.JSONObject().put("hideNotificationContent", hidden)), 30_000)
                            },
                            onHealthPermissions = { healthLauncher.launch(healthPermissions) },
                            onUnpair = { showUnpairConfirmation = true },
                        )
                        MainTab.Gallery -> FeatureGalleryPage(
                            onNavigate = { tab = it },
                        )
                        MainTab.Discover -> DiscoverPage(
                            onNavigate = { tab = it },
                        )
                        MainTab.Calendar -> CalendarPage(activity)
                        MainTab.Weather -> WeatherPage(activity)
                        MainTab.Contacts -> ContactsPage(activity)
                        MainTab.Camera -> CameraPage(activity)
                        }
                }
            }
        }
        if (showUnpairConfirmation) {
            AlertDialog(
                onDismissRequest = { showUnpairConfirmation = false },
                title = { Text("Galaxy 연결 정보 삭제") },
                text = { Text("이 Galaxy에 저장된 WatchLink 앱 연결 키만 삭제합니다. 워치 쪽 연결 정보는 워치 앱에서 별도로 삭제해야 합니다.") },
                confirmButton = {
                    TextButton(onClick = {
                        showUnpairConfirmation = false
                        activity.command(BleLinkService.ACTION_UNPAIR)
                    }) { Text("이 Galaxy에서 삭제") }
                },
                dismissButton = { TextButton(onClick = { showUnpairConfirmation = false }) { Text("취소") } },
            )
        }
    }
}
}

@Composable
private fun PageHeading(tab: MainTab, onBack: () -> Unit) {
    val subtitle = when (tab) {
        MainTab.Link -> ""
        MainTab.Notifications -> "필요한 알림만 안전하게"
        MainTab.Calls -> "Galaxy 통화 제어"
        MainTab.Health -> "걸음·심박·활동 기록"
        MainTab.Settings -> "개인정보와 연결 진단"
        MainTab.Calendar -> "다음 7일 일정을 워치로"
        MainTab.Weather -> "도시 날씨를 워치로"
        MainTab.Contacts -> "직접 고른 연락처만 공유"
        MainTab.Camera -> "Galaxy 카메라 원격 셔터"
        MainTab.Gallery -> "WatchLink 기능을 둘러보세요"
        MainTab.Discover -> "처음 연결하는 방법과 지원 범위"
    }
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        if (tab !in setOf(MainTab.Link, MainTab.Gallery, MainTab.Discover)) {
            TextButton(onClick = onBack) { Text("‹  내 시계") }
        }
        Text(tab.label, style = MaterialTheme.typography.headlineLarge.copy(
            fontSize = 34.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
        ))
        if (subtitle.isNotEmpty()) {
            Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun LinkPage(
    state: LinkState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onConfirm: () -> Unit,
    onFindWatch: () -> Unit,
    onNavigate: (MainTab) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val routes = remember {
        listOf(
            HomeRoute("알림", "미러링할 앱을 선택하고 답장을 관리합니다", MainTab.Notifications),
            HomeRoute("전화", "통화 수락·거절 요청과 동반 기기 상태", MainTab.Calls),
            HomeRoute("건강", "HealthKit과 Health Connect 기록", MainTab.Health),
            HomeRoute("캘린더", "다음 7일 일정 제목과 시간만 공유", MainTab.Calendar),
            HomeRoute("날씨", "도시를 선택해 현재 날씨 공유", MainTab.Weather),
            HomeRoute("연락처", "직접 선택한 번호를 워치에 공유", MainTab.Contacts),
            HomeRoute("카메라", "WatchLink 화면에서 워치 셔터로 촬영", MainTab.Camera),
            HomeRoute("개인정보 및 연결 진단", "알림 가리기, 권한, 연결 정보", MainTab.Settings),
        )
    }
    val filteredRoutes = routes.filter {
        query.isBlank() || "${it.title} ${it.detail}".contains(query.trim(), ignoreCase = true)
    }
    val lastSeen = state.lastSeen?.let {
        DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
    } ?: "없음"

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WatchGlyph(48.dp, MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Apple Watch", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text(if (state.paired) "WatchLink 앱이 연결되었습니다" else "WatchLink 기기 연결",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(text = when {
                    state.paired -> "연결됨"
                    state.advertising -> "대기 중"
                    else -> "미연결"
                }, positive = state.paired)
            }
            Spacer(Modifier.height(14.dp))
            Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(12.dp)) {
                Text(when {
                    state.paired -> "연결 다시 시작"
                    state.advertising -> "연결 대기 중"
                    else -> "워치 연결 시작"
                }, fontWeight = FontWeight.SemiBold)
            }
            if (state.advertising || state.paired) {
                TextButton(onClick = onStop, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("연결 중지")
                }
            }
            if (state.sas != null) {
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)).padding(14.dp)) {
                    Text("연결 확인 코드", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.sas, style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 3.sp),
                        fontWeight = FontWeight.SemiBold)
                    if (!state.paired) {
                        Spacer(Modifier.height(8.dp))
                        Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Text("두 기기의 코드가 같아요")
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            InsetDivider()
            DetailRow("워치 배터리", state.watchBattery?.let { "$it%" } ?: "수신 대기", "▰")
            InsetDivider()
            DetailRow("마지막 통신", lastSeen, "↗")
            OutlinedButton(onClick = onFindWatch, enabled = state.paired,
                modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(12.dp)) {
                Text("워치에서 햅틱 재생")
            }
            state.lastResult?.let {
                Spacer(Modifier.height(7.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("설정 검색") },
            leadingIcon = { SearchGlyph(18.dp, MaterialTheme.colorScheme.onSurfaceVariant) },
            trailingIcon = if (query.isNotEmpty()) ({ TextButton(onClick = { query = "" }) { Text("지우기") } }) else null,
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surface,
                unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                disabledContainerColor = MaterialTheme.colorScheme.surface,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("WatchLink 설정")
            GroupCard {
                if (filteredRoutes.isEmpty()) {
                    Text("‘$query’에 해당하는 항목이 없습니다.",
                        modifier = Modifier.padding(vertical = 8.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else filteredRoutes.forEachIndexed { index, route ->
                    if (index > 0) InsetDivider()
                    HomeRouteRow(route, onClick = { onNavigate(route.tab) })
                }
            }
        }

        if (state.lastError != null) {
            GroupCard { Text(state.lastError, color = MaterialTheme.colorScheme.error) }
        }
        Text(
            "새 Apple Watch는 iPhone의 Watch 앱에서 먼저 설정해야 합니다. 그 다음 워치에서 WatchLink를 열어 연결하세요.",
            modifier = Modifier.padding(horizontal = 3.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun HomeRouteRow(route: HomeRoute, onClick: () -> Unit) {
    val tint = when (route.tab) {
        MainTab.Notifications -> Color(0xFFFF9500)
        MainTab.Calls -> Color(0xFF34C759)
        MainTab.Health -> Color(0xFFFF3B30)
        MainTab.Settings -> Color(0xFF8E8E93)
        MainTab.Calendar -> Color(0xFF5856D6)
        MainTab.Weather -> Color(0xFF5AC8FA)
        MainTab.Contacts -> Color(0xFFAF52DE)
        MainTab.Camera -> Color(0xFF007AFF)
        MainTab.Link -> MaterialTheme.colorScheme.primary
        MainTab.Gallery -> Color(0xFFAF52DE)
        MainTab.Discover -> Color(0xFF5E5CE6)
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(8.dp)).background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            NavigationGlyph(route.tab, tint, 18.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(route.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(route.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Text("›", modifier = Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.outline, fontSize = 24.sp)
    }
}

@Composable
private fun FeatureGalleryPage(onNavigate: (MainTab) -> Unit) {
    val notifications = HomeRoute("알림과 답장", "선택한 앱의 알림을 전달하고 답장", MainTab.Notifications)
    val calls = HomeRoute("전화 제어", "권한이 허용된 통화 동작 요청", MainTab.Calls)
    val health = HomeRoute("건강 동기화", "HealthKit과 Health Connect 연동", MainTab.Health)
    val controls = HomeRoute("음악과 기기 찾기", "재생 제어와 워치 햅틱 요청", MainTab.Link)
    val calendar = HomeRoute("캘린더", "다음 7일 일정 공유", MainTab.Calendar)
    val weather = HomeRoute("날씨", "선택한 도시의 현재 날씨", MainTab.Weather)
    val contacts = HomeRoute("연락처", "직접 고른 번호만 워치에 공유", MainTab.Contacts)
    val camera = HomeRoute("카메라 리모컨", "WatchLink 화면에서 원격 셔터", MainTab.Camera)

    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GroupCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(54.dp).clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
                    contentAlignment = Alignment.Center,
                ) { WatchGlyph(34.dp, MaterialTheme.colorScheme.primary) }
                Spacer(Modifier.width(14.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("WatchLink", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                    Text("Galaxy와 Apple Watch 사이의 기능", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            Spacer(Modifier.height(12.dp))
            Text("카드를 눌러 기능 설정으로 이동하세요. 실제 워치 연결 전에는 동작 여부를 확인할 수 없습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }

        SectionLabel("기능 둘러보기")
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FeatureTile(notifications, "실기기 확인 전", Color(0xFFFF9500), Modifier.weight(1f)) {
                onNavigate(notifications.tab)
            }
            FeatureTile(health, "권한 필요", Color(0xFFFF3B30), Modifier.weight(1f)) {
                onNavigate(health.tab)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FeatureTile(calendar, "권한 필요", Color(0xFF5856D6), Modifier.weight(1f)) {
                onNavigate(calendar.tab)
            }
            FeatureTile(weather, "도시 선택", Color(0xFF5AC8FA), Modifier.weight(1f)) {
                onNavigate(weather.tab)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FeatureTile(contacts, "선택 공유", Color(0xFFAF52DE), Modifier.weight(1f)) {
                onNavigate(contacts.tab)
            }
            FeatureTile(camera, "CameraX", Color(0xFF007AFF), Modifier.weight(1f)) {
                onNavigate(camera.tab)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            FeatureTile(calls, "OS 지원 확인 필요", Color(0xFF34C759), Modifier.weight(1f)) {
                onNavigate(calls.tab)
            }
            FeatureTile(controls, "연결 후 사용", Color(0xFF007AFF), Modifier.weight(1f)) {
                onNavigate(controls.tab)
            }
        }
    }
}

@Composable
private fun FeatureTile(
    route: HomeRoute,
    evidence: String,
    tint: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        Box(
            Modifier.fillMaxWidth().height(82.dp).clip(RoundedCornerShape(13.dp))
                .background(Brush.verticalGradient(listOf(tint.copy(alpha = 0.16f), tint.copy(alpha = 0.07f)))),
            contentAlignment = Alignment.Center,
        ) { NavigationGlyph(route.tab, tint, 38.dp) }
        Text(route.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(route.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(evidence, style = MaterialTheme.typography.labelSmall, color = tint, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DiscoverPage(onNavigate: (MainTab) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        GroupCard {
            SectionLabel("처음 시작하기")
            SetupStep("1", "Apple Watch 활성화", "새 워치의 최초 활성화와 Apple 페어링은 iPhone Watch 앱에서 진행합니다.")
            InsetDivider()
            SetupStep("2", "WatchLink 설치", "워치에 WatchLink 앱을 설치한 뒤 앱을 열어 둡니다.")
            InsetDivider()
            SetupStep("3", "Galaxy에서 연결", "내 시계 탭에서 연결을 시작하고 양쪽에 표시된 확인 코드를 비교합니다.")
            Spacer(Modifier.height(8.dp))
            Button(onClick = { onNavigate(MainTab.Link) }, modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp)) {
                Text("내 시계 설정 열기", fontWeight = FontWeight.SemiBold)
            }
        }
        GroupCard {
            SectionLabel("지원 범위")
            DetailRow("Galaxy 설정과 연결", "WatchLink에서 관리", "↗")
            InsetDivider()
            DetailRow("Apple Watch 초기 활성화", "iPhone 필요", "ⓘ")
            InsetDivider()
            DetailRow("통화·건강·백그라운드", "워치 실기기 검증 전", "…")
        }
        GroupCard {
            SectionLabel("외출할 때 iPhone 두고 가기")
            Text("WatchLink를 워치에 설치하고 Galaxy와 한 번 연결한 뒤에는 앱끼리 Bluetooth LE로 직접 통신합니다. Series 7 GPS도 이 연결에는 LTE가 필요하지 않습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            Text("‘워치 연결 시작’을 누르면 Galaxy 재시작 뒤 연결 서비스 복구를 요청하도록 저장합니다. Samsung 설정 → 배터리 → 백그라운드 사용 제한에서 WatchLink를 ‘절전 예외 앱’에 넣으면 더 안정적입니다. Apple 시스템 전화·메시지 기능은 Galaxy SIM을 대신 사용하지 않으며, watchOS가 백그라운드 재연결을 늦출 수 있습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GroupCard {
            Text("WatchLink 연결은 Apple의 공식 페어링과 별개입니다. Apple Watch의 초기 활성화나 잠금 해제를 대체하지 않습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SetupStep(number: String, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.Top) {
        Box(Modifier.size(28.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center) {
            Text(number, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun SearchGlyph(size: androidx.compose.ui.unit.Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val line = (this.size.width * 0.10f).coerceAtLeast(1.5f)
        drawCircle(color, radius = this.size.width * 0.30f,
            center = androidx.compose.ui.geometry.Offset(this.size.width * 0.42f, this.size.height * 0.42f),
            style = Stroke(line))
        drawLine(color,
            androidx.compose.ui.geometry.Offset(this.size.width * 0.63f, this.size.height * 0.63f),
            androidx.compose.ui.geometry.Offset(this.size.width * 0.90f, this.size.height * 0.90f),
            line, cap = StrokeCap.Round)
    }
}

@Composable
private fun NotificationPage(
    activity: MainActivity,
    observed: Set<String>,
    allowed: Set<String>,
    onAllowedChange: (String, Boolean) -> Unit,
) {
    val listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)
    GroupCard {
        SectionLabel("알림 접근")
        DetailRow("상태", if (listenerEnabled) "허용됨" else "설정에서 직접 허용", if (listenerEnabled) "✓" else "!")
        Spacer(Modifier.height(14.dp))
        Button(onClick = { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(17.dp)) {
            Text(if (listenerEnabled) "알림 접근 설정 열기" else "알림 접근 허용")
        }
    }
    GroupCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("허용할 앱")
            Spacer(Modifier.weight(1f))
            StatusPill("${allowed.size}개", positive = allowed.isNotEmpty())
        }
        Spacer(Modifier.height(10.dp))
        if (observed.isEmpty()) {
            Text("알림이 도착하면 앱이 여기 표시됩니다. 결제·OTP 등 민감 앱은 기본 제외됩니다.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            observed.sorted().forEachIndexed { index, pkg ->
                if (index > 0) InsetDivider()
                SettingsSwitchRow(
                    title = pkg.substringAfterLast('.'),
                    subtitle = pkg,
                    checked = pkg in allowed,
                    onCheckedChange = { onAllowedChange(pkg, it) },
                )
            }
        }
    }
}

@Composable
private fun CallPage(
    activity: MainActivity,
    hasPermission: Boolean,
    hasAssociation: Boolean,
    message: String,
    onAssociate: () -> Unit,
    onDisassociate: () -> Unit,
) {
    GroupCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(56.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondary.copy(alpha = 0.13f)), contentAlignment = Alignment.Center) {
                NavigationGlyph(MainTab.Calls, MaterialTheme.colorScheme.secondary, 28.dp)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text("통화 제어", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text("수락·거절·종료 요청은 Galaxy Telecom 권한이 필요합니다.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        Spacer(Modifier.height(16.dp))
        DetailRow("동반 기기", if (hasAssociation) "등록됨" else "등록 필요", if (hasAssociation) "✓" else "○")
        InsetDivider()
        DetailRow("Telecom 권한", if (hasPermission) "허용됨 · 통화 검증 전" else "권한 대기", if (hasPermission) "✓" else "○")
        Spacer(Modifier.height(14.dp))
        Button(onClick = onAssociate, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(17.dp)) {
            Text(if (hasAssociation) "동반 기기 등록 확인" else "근처 워치 등록")
        }
        if (hasAssociation) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onDisassociate, modifier = Modifier.align(Alignment.End)) { Text("등록 해제") }
        }
        if (message.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    GroupCard {
        SectionLabel("현재 경로")
        Text("수락, 거절, 통화 종료는 Galaxy 통화 상태에 연결됩니다. Galaxy SIM 통화 음성은 Galaxy의 현재 오디오 장치에서 재생됩니다.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        Text("워치에서 번호를 입력하면 Galaxy에 확인 알림을 보내고, 사용자가 눌렀을 때 전화 앱의 발신 화면을 엽니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HealthPage(
    activity: MainActivity,
    summary: TodayHealthSummary,
    busy: Boolean,
    permissionStatus: String,
    onRefresh: () -> Unit,
    onPermissions: () -> Unit,
) {
    val available = HealthConnectClient.getSdkStatus(activity) == HealthConnectClient.SDK_AVAILABLE
    GroupCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                SectionLabel("오늘 · Health Connect")
                Text(summary.message, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            StatusPill(if (available) "연결 가능" else "확인 필요", positive = available)
        }
        Spacer(Modifier.height(18.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthMetric("걸음", summary.steps?.let { NumberFormat.getIntegerInstance().format(it) } ?: "—", Modifier.weight(1f))
            HealthMetric("최근 심박", summary.latestHeartRate?.let { "$it bpm" } ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthMetric("이동 거리", summary.distanceMeters?.let { String.format(java.util.Locale.getDefault(), "%.1f km", it / 1000.0) } ?: "—", Modifier.weight(1f))
            HealthMetric("활동 칼로리", summary.activeCaloriesKcal?.let { "${it.toLong()} kcal" } ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HealthMetric("혈중 산소", summary.latestOxygenSaturation?.let { "${it.toInt()}%" } ?: "—", Modifier.weight(1f))
            HealthMetric("수면", summary.sleepMinutes?.let { "${it / 60}시간 ${it % 60}분" } ?: "—", Modifier.weight(1f))
        }
        Spacer(Modifier.height(10.dp))
        HealthMetric("운동", summary.exerciseMinutes?.let { "${it}분" } ?: "—", Modifier.fillMaxWidth())
        summary.lastHeartRateAt?.let {
            Spacer(Modifier.height(8.dp))
            Text("심박 측정 · ${DateTimeFormatter.ofPattern("HH:mm").format(it.atZone(java.time.ZoneId.systemDefault()))}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))
        Button(onClick = onRefresh, enabled = available && !busy,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(17.dp)) {
            Text(if (busy) "읽는 중…" else "오늘 기록 새로고침")
        }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onPermissions, enabled = available,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(17.dp)) {
            Text("건강 항목 권한 관리")
        }
        Spacer(Modifier.height(6.dp))
        Text(permissionStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupCard {
        SectionLabel("기능별 상태")
        Text("HealthKit → WatchLink → Health Connect 순서로 전달합니다. Samsung Health의 실제 표시 상태는 별도로 확인해야 합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        AndroidCapabilityRegistry(activity).capabilities().forEachIndexed { index, capability ->
            if (index > 0) InsetDivider()
            CapabilityRow(capability)
        }
    }
}

@Composable
private fun SettingsPage(
    activity: MainActivity,
    state: LinkState,
    appVersion: String,
    appUpdate: AppUpdateUiState,
    onCheckUpdates: () -> Unit,
    onInstallUpdate: () -> Unit,
    onHideContent: (Boolean) -> Unit,
    onHealthPermissions: () -> Unit,
    onUnpair: () -> Unit,
) {
    val notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)
    val healthAvailable = HealthConnectClient.getSdkStatus(activity) == HealthConnectClient.SDK_AVAILABLE
    val lastSeen = state.lastSeen?.let {
        DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
    } ?: "없음"
    GroupCard {
        SectionLabel("앱 업데이트")
        DetailRow("설치된 버전", "v$appVersion", "↻")
        Spacer(Modifier.height(8.dp))
        Text(appUpdate.status, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (appUpdate.downloading) {
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(
                progress = { appUpdate.progress / 100f },
                modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)),
            )
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = onCheckUpdates,
            enabled = !appUpdate.checking && !appUpdate.downloading,
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(17.dp),
        ) { Text(if (appUpdate.checking) "업데이트 확인 중…" else "새 버전 확인") }
        if (appUpdate.release != null) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = onInstallUpdate,
                enabled = !appUpdate.downloading,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(17.dp),
            ) {
                Text(if (appUpdate.downloadedApk != null) "설치 화면 다시 열기" else "업데이트 다운로드 및 설치")
            }
            if (appUpdate.release.notes.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(appUpdate.release.notes.take(500), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 5, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("새 버전은 앱이 열릴 때 자동 확인합니다. 설치는 Android 확인 화면에서 승인해야 합니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupCard {
        SectionLabel("개인정보 보호")
        SettingsSwitchRow(
            title = "알림 내용 가리기",
            subtitle = "워치에 제목과 본문을 보내지 않고 앱 이름만 표시합니다.",
            checked = state.hideNotificationContent,
            onCheckedChange = onHideContent,
        )
        Spacer(Modifier.height(7.dp))
        Text(state.settingsStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupCard {
        SectionLabel("권한과 연결")
        DetailRow("WatchLink BLE", if (state.paired) "연결됨" else state.status, if (state.paired) "✓" else "○")
        InsetDivider()
        DetailRow("마지막 통신", lastSeen, "↗")
        InsetDivider()
        DetailRow("알림 접근", if (notificationAccess) "허용됨" else "허용 필요", if (notificationAccess) "✓" else "!")
        InsetDivider()
        DetailRow("Health Connect", if (healthAvailable) "사용 가능" else "설치·업데이트 확인 필요", if (healthAvailable) "✓" else "○")
        Spacer(Modifier.height(12.dp))
        OutlinedButton(
            onClick = { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(17.dp),
        ) { Text("알림 접근 설정") }
        Spacer(Modifier.height(8.dp))
        OutlinedButton(
            onClick = onHealthPermissions,
            enabled = healthAvailable,
            modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(17.dp),
        ) { Text("건강 항목 권한 관리") }
    }
    GroupCard {
        SectionLabel("연결 진단")
        DetailRow("Android", "API ${Build.VERSION.SDK_INT}", "◌")
        InsetDivider()
        DetailRow("워치 배터리", state.watchBattery?.let { "$it% · 최근 수신" } ?: "수신 기록 없음", "▰")
        InsetDivider()
        DetailRow("통화 오디오", "Galaxy 현재 오디오 장치", "◉")
        Spacer(Modifier.height(8.dp))
        Text("진단은 공개 Android API 상태만 보여줍니다. 워치 BLE, 통화, 건강 기록의 실기기 성공은 별도로 시험해야 합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupCard {
        SectionLabel("앱 연결 정보")
        Text("Galaxy의 WatchLink pairing 키만 이 기기에서 삭제합니다. 워치 앱에서도 연결 정보를 따로 삭제해야 재설정이 끝납니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onUnpair, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(17.dp)) {
            Text("이 Galaxy의 연결 키 삭제", color = MaterialTheme.colorScheme.error)
        }
    }
    GroupCard {
        SectionLabel("시스템 설정")
        Text("밝기, 집중 모드, 워치 페이스, Apple 계정, 초기 설정은 WatchLink에서 제어하지 않습니다. Apple의 공식 iPhone 설정 경로를 유지합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HealthMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.58f)).padding(14.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(6.dp))
        Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun CapabilityRow(capability: Capability) {
    Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(capability.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            StatusPill(capability.status.label(), positive = capability.status == CapabilityStatus.SUPPORTED)
        }
        Text("${capability.evidence.label()} · ${capability.scope}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(capability.detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun WatchLinkTabBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val shape = RoundedCornerShape(30.dp)
    val glass = Brush.verticalGradient(
        if (dark) listOf(Color(0xFF55555B).copy(alpha = 0.62f), Color(0xFF242428).copy(alpha = 0.88f))
        else listOf(Color.White.copy(alpha = 0.90f), Color(0xFFE3E3EA).copy(alpha = 0.84f)),
    )
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 18.dp, vertical = 8.dp)
            .shadow(16.dp, shape)
            .clip(shape)
            .background(glass)
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.20f else 0.62f), shape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        listOf(MainTab.Link, MainTab.Gallery, MainTab.Discover).forEach { item ->
            val active = selected == item
            val tint by animateColorAsState(
                if (active) colors.primary else colors.onSurfaceVariant,
                label = "tab-tint-${item.name}",
            )
            Column(
                Modifier.weight(1f).height(54.dp).clip(CircleShape)
                    .background(if (active) colors.primary.copy(alpha = if (dark) 0.17f else 0.12f) else Color.Transparent)
                    .clickable { onSelect(item) }
                    .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NavigationGlyph(item, tint, 21.dp)
                Text(item.label, color = tint, fontSize = 10.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun GroupCard(content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(colors.surface)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(0.dp),
            content = content,
        )
    }
}

@Composable
private fun NavigationGlyph(tab: MainTab, color: Color, size: androidx.compose.ui.unit.Dp) {
    if (tab == MainTab.Link) {
        WatchGlyph(size, color)
        return
    }
    Canvas(Modifier.size(size)) {
        val line = (size.toPx() * 0.095f).coerceAtLeast(1.7f)
        val path = Path()
        when (tab) {
            MainTab.Notifications -> {
                path.moveTo(this.size.width * .20f, this.size.height * .72f)
                path.cubicTo(this.size.width * .31f, this.size.height * .61f, this.size.width * .26f, this.size.height * .47f, this.size.width * .32f, this.size.height * .32f)
                path.cubicTo(this.size.width * .42f, this.size.height * .08f, this.size.width * .70f, this.size.height * .10f, this.size.width * .78f, this.size.height * .33f)
                path.cubicTo(this.size.width * .84f, this.size.height * .50f, this.size.width * .76f, this.size.height * .62f, this.size.width * .86f, this.size.height * .72f)
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round))
                drawLine(color, androidx.compose.ui.geometry.Offset(this.size.width * .18f, this.size.height * .77f), androidx.compose.ui.geometry.Offset(this.size.width * .88f, this.size.height * .77f), line, cap = StrokeCap.Round)
                drawCircle(color, line * .85f, androidx.compose.ui.geometry.Offset(this.size.width * .52f, this.size.height * .89f))
            }
            MainTab.Calls -> {
                path.moveTo(this.size.width * .29f, this.size.height * .12f)
                path.cubicTo(this.size.width * .21f, this.size.height * .08f, this.size.width * .15f, this.size.height * .17f, this.size.width * .18f, this.size.height * .31f)
                path.cubicTo(this.size.width * .25f, this.size.height * .59f, this.size.width * .45f, this.size.height * .78f, this.size.width * .70f, this.size.height * .84f)
                path.cubicTo(this.size.width * .84f, this.size.height * .87f, this.size.width * .91f, this.size.height * .79f, this.size.width * .87f, this.size.height * .69f)
                path.lineTo(this.size.width * .69f, this.size.height * .57f)
                path.lineTo(this.size.width * .56f, this.size.height * .67f)
                path.cubicTo(this.size.width * .43f, this.size.height * .59f, this.size.width * .35f, this.size.height * .50f, this.size.width * .30f, this.size.height * .37f)
                path.lineTo(this.size.width * .39f, this.size.height * .24f)
                path.close()
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            MainTab.Health -> {
                path.moveTo(this.size.width * .50f, this.size.height * .85f)
                path.cubicTo(this.size.width * .41f, this.size.height * .76f, this.size.width * .12f, this.size.height * .54f, this.size.width * .15f, this.size.height * .32f)
                path.cubicTo(this.size.width * .18f, this.size.height * .12f, this.size.width * .42f, this.size.height * .13f, this.size.width * .50f, this.size.height * .31f)
                path.cubicTo(this.size.width * .61f, this.size.height * .12f, this.size.width * .84f, this.size.height * .14f, this.size.width * .86f, this.size.height * .34f)
                path.cubicTo(this.size.width * .88f, this.size.height * .54f, this.size.width * .60f, this.size.height * .78f, this.size.width * .50f, this.size.height * .85f)
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            MainTab.Settings -> {
                val cx = this.size.width * .5f
                val cy = this.size.height * .5f
                drawCircle(color, radius = this.size.width * .25f,
                    center = androidx.compose.ui.geometry.Offset(cx, cy), style = Stroke(line))
                for (i in 0 until 8) {
                    val angle = i * (Math.PI / 4.0)
                    drawLine(color,
                        androidx.compose.ui.geometry.Offset(cx + (this.size.width * .31f * kotlin.math.cos(angle)).toFloat(), cy + (this.size.height * .31f * kotlin.math.sin(angle)).toFloat()),
                        androidx.compose.ui.geometry.Offset(cx + (this.size.width * .45f * kotlin.math.cos(angle)).toFloat(), cy + (this.size.height * .45f * kotlin.math.sin(angle)).toFloat()),
                        line, cap = StrokeCap.Round)
                }
            }
            MainTab.Calendar -> {
                val left = this.size.width * .20f
                val top = this.size.height * .20f
                val width = this.size.width * .60f
                val height = this.size.height * .62f
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                    androidx.compose.ui.geometry.Size(width, height), androidx.compose.ui.geometry.CornerRadius(line * 1.6f), style = Stroke(line))
                drawLine(color, androidx.compose.ui.geometry.Offset(left, top + height * .26f),
                    androidx.compose.ui.geometry.Offset(left + width, top + height * .26f), line, cap = StrokeCap.Round)
                drawCircle(color, line, androidx.compose.ui.geometry.Offset(left + width * .28f, top + height * .53f))
                drawCircle(color, line, androidx.compose.ui.geometry.Offset(left + width * .70f, top + height * .53f))
                drawCircle(color, line, androidx.compose.ui.geometry.Offset(left + width * .28f, top + height * .78f))
            }
            MainTab.Weather -> {
                val cx = this.size.width * .43f
                val cy = this.size.height * .50f
                drawCircle(color, this.size.width * .16f, androidx.compose.ui.geometry.Offset(cx, cy), style = Stroke(line))
                for (i in 0 until 8) {
                    val angle = i * (Math.PI / 4.0)
                    val inner = this.size.width * .21f
                    val outer = this.size.width * .31f
                    drawLine(color,
                        androidx.compose.ui.geometry.Offset(cx + (inner * kotlin.math.cos(angle)).toFloat(), cy + (inner * kotlin.math.sin(angle)).toFloat()),
                        androidx.compose.ui.geometry.Offset(cx + (outer * kotlin.math.cos(angle)).toFloat(), cy + (outer * kotlin.math.sin(angle)).toFloat()),
                        line, cap = StrokeCap.Round)
                }
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(this.size.width * .42f, this.size.height * .48f),
                    androidx.compose.ui.geometry.Size(this.size.width * .45f, this.size.height * .26f),
                    androidx.compose.ui.geometry.CornerRadius(this.size.width * .12f), style = Stroke(line))
            }
            MainTab.Contacts -> {
                drawCircle(color, this.size.width * .16f,
                    androidx.compose.ui.geometry.Offset(this.size.width * .50f, this.size.height * .34f), style = Stroke(line))
                path.moveTo(this.size.width * .20f, this.size.height * .84f)
                path.cubicTo(this.size.width * .22f, this.size.height * .61f, this.size.width * .36f, this.size.height * .53f,
                    this.size.width * .50f, this.size.height * .53f)
                path.cubicTo(this.size.width * .64f, this.size.height * .53f, this.size.width * .78f, this.size.height * .61f,
                    this.size.width * .80f, this.size.height * .84f)
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round))
            }
            MainTab.Camera -> {
                val left = this.size.width * .14f
                val top = this.size.height * .28f
                val width = this.size.width * .72f
                val height = this.size.height * .52f
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                    androidx.compose.ui.geometry.Size(width, height), androidx.compose.ui.geometry.CornerRadius(line * 2f), style = Stroke(line))
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left + width * .14f, top - height * .15f),
                    androidx.compose.ui.geometry.Size(width * .31f, height * .18f), androidx.compose.ui.geometry.CornerRadius(line), style = Stroke(line))
                drawCircle(color, width * .17f,
                    androidx.compose.ui.geometry.Offset(left + width * .60f, top + height * .52f), style = Stroke(line))
            }
            MainTab.Gallery -> {
                val box = this.size.width * 0.31f
                val gap = this.size.width * 0.09f
                val left = this.size.width * 0.15f
                val top = this.size.height * 0.15f
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                    androidx.compose.ui.geometry.Size(box, box), androidx.compose.ui.geometry.CornerRadius(line * 2))
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left + box + gap, top),
                    androidx.compose.ui.geometry.Size(box, box), androidx.compose.ui.geometry.CornerRadius(line * 2))
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top + box + gap),
                    androidx.compose.ui.geometry.Size(box, box), androidx.compose.ui.geometry.CornerRadius(line * 2))
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left + box + gap, top + box + gap),
                    androidx.compose.ui.geometry.Size(box, box), androidx.compose.ui.geometry.CornerRadius(line * 2))
            }
            MainTab.Discover -> {
                val center = androidx.compose.ui.geometry.Offset(this.size.width * .5f, this.size.height * .5f)
                drawCircle(color, this.size.width * .39f, center, style = Stroke(line))
                path.moveTo(this.size.width * .61f, this.size.height * .37f)
                path.lineTo(this.size.width * .44f, this.size.height * .61f)
                path.lineTo(this.size.width * .56f, this.size.height * .55f)
                path.lineTo(this.size.width * .61f, this.size.height * .37f)
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
            }
            MainTab.Link -> Unit
        }
    }
}

@Composable
private fun WatchGlyph(size: androidx.compose.ui.unit.Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val line = (w * 0.055f).coerceAtLeast(1.5f)
        val strapWidth = w * .32f
        val strapLeft = w * .34f
        drawRoundRect(color.copy(alpha = 0.56f),
            topLeft = androidx.compose.ui.geometry.Offset(strapLeft, h * .02f),
            size = androidx.compose.ui.geometry.Size(strapWidth, h * .24f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * .12f))
        drawRoundRect(color.copy(alpha = 0.56f),
            topLeft = androidx.compose.ui.geometry.Offset(strapLeft, h * .74f),
            size = androidx.compose.ui.geometry.Size(strapWidth, h * .24f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * .12f))
        drawRoundRect(color,
            topLeft = androidx.compose.ui.geometry.Offset(w * .13f, h * .20f),
            size = androidx.compose.ui.geometry.Size(w * .74f, h * .60f),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * .20f),
            style = Stroke(line))
        drawCircle(color, radius = w * .22f, center = androidx.compose.ui.geometry.Offset(w * .50f, h * .50f), style = Stroke(line))
        drawLine(color, androidx.compose.ui.geometry.Offset(w * .50f, h * .50f), androidx.compose.ui.geometry.Offset(w * .50f, h * .35f), line, cap = StrokeCap.Round)
        drawLine(color, androidx.compose.ui.geometry.Offset(w * .50f, h * .50f), androidx.compose.ui.geometry.Offset(w * .62f, h * .56f), line, cap = StrokeCap.Round)
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelLarge.copy(
        letterSpacing = 0.sp, fontWeight = FontWeight.SemiBold,
    ), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StatusPill(text: String, positive: Boolean) {
    val color = if (positive) Color(0xFF34C759) else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.padding(start = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        Text(text, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun DetailRow(title: String, value: String, glyph: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(glyph, modifier = Modifier.width(28.dp), color = MaterialTheme.colorScheme.primary, fontSize = 18.sp)
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onCheckedChange(!checked) }.padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun InsetDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.10f))
}

@Suppress("DEPRECATION")
private fun hasAssociatedDevice(manager: CompanionDeviceManager): Boolean =
    if (Build.VERSION.SDK_INT >= 33) manager.myAssociations.isNotEmpty() else manager.associations.isNotEmpty()

@Suppress("DEPRECATION")
private fun disassociateAll(manager: CompanionDeviceManager) {
    if (Build.VERSION.SDK_INT >= 33) manager.myAssociations.forEach { manager.disassociate(it.id) }
    else manager.associations.forEach(manager::disassociate)
}
