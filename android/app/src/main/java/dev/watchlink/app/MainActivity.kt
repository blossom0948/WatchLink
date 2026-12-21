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
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.health.connect.client.records.RestingHeartRateRecord
import androidx.health.connect.client.records.Vo2MaxRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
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
    val activeCalls by LinkRuntime.activeCalls.collectAsState()
    val prefs = remember { activity.getSharedPreferences("watchlink_settings", Context.MODE_PRIVATE) }
    var allowed by remember { mutableStateOf(prefs.getStringSet("allowed_packages", emptySet()).orEmpty().toSet()) }
    var tab by remember { mutableStateOf(MainTab.Link) }
    var associationMessage by remember { mutableStateOf("") }
    var healthSummary by remember { mutableStateOf(TodayHealthSummary()) }
    var healthBusy by remember { mutableStateOf(false) }
    var healthPermissionStatus by remember { mutableStateOf("항목별 권한을 선택할 수 있습니다.") }
    var appUpdate by remember { mutableStateOf(AppUpdateUiState()) }
    var showUnpairConfirmation by remember { mutableStateOf(false) }
    var diagnosticExportStatus by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val diagnosticLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        if (uri == null) {
            diagnosticExportStatus = "진단 저장을 취소했습니다."
        } else {
            val report = DiagnosticReport.format(DiagnosticReport.collect(activity, state))
            scope.launch {
                diagnosticExportStatus = runCatching {
                    withContext(Dispatchers.IO) {
                        activity.contentResolver.openOutputStream(uri)?.use { output ->
                            output.write(report.toByteArray(Charsets.UTF_8))
                        } ?: error("파일을 열 수 없습니다.")
                    }
                    "개인 정보 없이 진단 파일을 저장했습니다."
                }.getOrElse { it.message ?: "진단 파일 저장에 실패했습니다." }
            }
        }
    }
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
        HealthPermission.getReadPermission(RestingHeartRateRecord::class),
        HealthPermission.getReadPermission(Vo2MaxRecord::class),
        HealthPermission.getWritePermission(StepsRecord::class),
        HealthPermission.getWritePermission(HeartRateRecord::class),
        HealthPermission.getWritePermission(DistanceRecord::class),
        HealthPermission.getWritePermission(ActiveCaloriesBurnedRecord::class),
        HealthPermission.getWritePermission(OxygenSaturationRecord::class),
        HealthPermission.getWritePermission(SleepSessionRecord::class),
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.getWritePermission(RestingHeartRateRecord::class),
        HealthPermission.getWritePermission(Vo2MaxRecord::class),
    ) }
    val healthLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        healthPermissionStatus = if (granted.containsAll(healthPermissions)) "건강 9개 항목의 읽기·쓰기 권한이 허용되었습니다."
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
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                (fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 18 }) togetherWith
                                    (fadeOut(tween(120)) + slideOutVertically(tween(160)) { -it / 24 })
                            },
                            label = "watchlink-page-transition",
                        ) { destination ->
                            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        PageHeading(destination, onBack = { tab = MainTab.Link })
                        when (destination) {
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
                            connected = state.paired,
                            onTestNotification = { WatchLinkTestNotification.post(activity) },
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
                            activeCalls = activeCalls,
                            onAssociate = {
                                if (Build.VERSION.SDK_INT >= 31) {
                                    try {
                                        if (hasAssociatedDevice(companionManager)) {
                                            associationMessage = "이미 Android 동반 기기가 등록되어 있습니다."
                                            return@CallPage
                                        }
                                        val associationRequestBuilder = AssociationRequest.Builder()
                                            .addDeviceFilter(BluetoothDeviceFilter.Builder().setNamePattern(Pattern.compile(".*")).build())
                                            .setDeviceProfile(AssociationRequest.DEVICE_PROFILE_WATCH)
                                        if (Build.VERSION.SDK_INT >= 33) {
                                            associationRequestBuilder.setDisplayName("WatchLink Apple Watch")
                                        }
                                        val request = associationRequestBuilder.build()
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
                                    .put("values", org.json.JSONObject()
                                        .put("hideNotificationContent", hidden)
                                        .put("replyTemplates", org.json.JSONArray(state.replyTemplates))), 30_000)
                            },
                            onReplyTemplatesChange = { templates ->
                                val normalized = ReplyTemplatePolicy.normalize(templates)
                                prefs.edit().putString("reply_templates", ReplyTemplatePolicy.encode(normalized)).apply()
                                LinkRuntime.state.value = LinkRuntime.state.value.copy(
                                    replyTemplates = normalized,
                                    settingsStatus = if (state.paired) "워치에 답장 문구 적용 대기" else "Galaxy에 저장 · 워치 연결 시 동기화",
                                )
                                LinkRuntime.send("settings_patch", org.json.JSONObject()
                                    .put("revision", System.currentTimeMillis())
                                    .put("values", org.json.JSONObject()
                                        .put("hideNotificationContent", state.hideNotificationContent)
                                        .put("replyTemplates", org.json.JSONArray(normalized))), 30_000)
                            },
                            onHealthPermissions = { healthLauncher.launch(healthPermissions) },
                            onUnpair = { showUnpairConfirmation = true },
                            diagnosticExportStatus = diagnosticExportStatus,
                            onExportDiagnostics = { diagnosticLauncher.launch("WatchLink-diagnostics.txt") },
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
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        if (tab !in setOf(MainTab.Link, MainTab.Gallery, MainTab.Discover)) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 0.dp, vertical = 4.dp)) {
                Text("‹  내 시계")
            }
        }
        Text(tab.label, style = MaterialTheme.typography.headlineLarge.copy(
            fontSize = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp,
        ))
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
    val lastSeen = state.lastSeen?.let {
        DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
    } ?: "—"

    Column(verticalArrangement = Arrangement.spacedBy(18.dp)) {
        GroupCard(modifier = Modifier.animateContentSize(spring(dampingRatio = 0.82f, stiffness = 380f))) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier.size(68.dp).clip(RoundedCornerShape(22.dp))
                        .background(Brush.linearGradient(listOf(Color(0xFFEAF2FF), Color(0xFFF7FAFF))))
                        .border(1.dp, Color.White.copy(alpha = 0.9f), RoundedCornerShape(22.dp)),
                    contentAlignment = Alignment.Center,
                ) { WatchGlyph(46.dp, MaterialTheme.colorScheme.primary) }
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Apple Watch Series 7 GPS", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("Galaxy와 BLE 직접 연결",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill(text = when {
                    state.paired -> "연결됨"
                    state.advertising -> "대기"
                    else -> "미연결"
                }, positive = state.paired)
            }
            Spacer(Modifier.height(18.dp))
            Button(
                onClick = if (state.paired) onFindWatch else onStart,
                enabled = state.paired || !state.advertising,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp),
            ) {
                Text(when {
                    state.paired -> "워치 찾기"
                    state.advertising -> "연결을 기다리는 중"
                    else -> "Apple Watch 연결"
                }, fontWeight = FontWeight.SemiBold)
            }
            if (state.advertising || state.paired) {
                TextButton(onClick = onStop, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("연결 중지")
                }
            }
            AnimatedVisibility(
                visible = state.sas != null && !state.paired,
                enter = fadeIn(tween(160)) + expandVertically(tween(200)),
                exit = fadeOut(tween(100)) + shrinkVertically(tween(160)),
            ) {
                Spacer(Modifier.height(6.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.60f)).padding(16.dp)) {
                    Text("양쪽 코드가 같을 때 승인", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(state.sas.orEmpty(), style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 4.sp),
                        fontWeight = FontWeight.SemiBold)
                    if (!state.paired) {
                        Spacer(Modifier.height(10.dp))
                        Button(onClick = onConfirm, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(14.dp)) {
                            Text("이 코드로 연결")
                        }
                    }
                }
            }
            Spacer(Modifier.height(2.dp))
            InsetDivider()
            DetailRow("배터리", state.watchBattery?.let {
                "$it%${if (state.watchCharging == true) " · 충전 중" else ""}"
            } ?: "—", "▰")
            InsetDivider()
            DetailRow("마지막 통신", lastSeen, "↗")
            state.lastResult?.takeIf { it.isNotBlank() }?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.lastError?.let {
                Text(it, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.error)
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("알림과 건강")
            GroupCard {
                listOf(
                    HomeRoute("알림", "", MainTab.Notifications),
                    HomeRoute("전화", "", MainTab.Calls),
                    HomeRoute("건강", "", MainTab.Health),
                ).forEachIndexed { index, route ->
                    if (index > 0) InsetDivider()
                    HomeRouteRow(route, onClick = { onNavigate(route.tab) })
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("앱")
            GroupCard {
                listOf(
                    HomeRoute("캘린더", "", MainTab.Calendar),
                    HomeRoute("날씨", "", MainTab.Weather),
                    HomeRoute("연락처", "", MainTab.Contacts),
                    HomeRoute("카메라", "", MainTab.Camera),
                ).forEachIndexed { index, route ->
                    if (index > 0) InsetDivider()
                    HomeRouteRow(route, onClick = { onNavigate(route.tab) })
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("WatchLink")
            GroupCard {
                HomeRouteRow(HomeRoute("설정 및 진단", "", MainTab.Settings), onClick = { onNavigate(MainTab.Settings) })
            }
        }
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
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 15.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            NavigationGlyph(route.tab, tint, 19.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(route.title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
        }
        Text("›", modifier = Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.outline, fontSize = 22.sp)
    }
}

@Composable
private fun FeatureGalleryPage(onNavigate: (MainTab) -> Unit) {
    val groups = listOf(
        "연결" to listOf(
            FeatureEntry("알림", "연결 필요", MainTab.Notifications),
            FeatureEntry("전화", "권한 필요", MainTab.Calls),
            FeatureEntry("건강", "권한 필요", MainTab.Health),
        ),
        "앱" to listOf(
            FeatureEntry("캘린더", "일정 권한", MainTab.Calendar),
            FeatureEntry("날씨", "도시 선택", MainTab.Weather),
            FeatureEntry("연락처", "직접 선택", MainTab.Contacts),
            FeatureEntry("카메라", "WatchLink 카메라", MainTab.Camera),
            FeatureEntry("음악과 기기 찾기", "연결 필요", MainTab.Link),
        ),
    )
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        groups.forEach { (title, entries) ->
            SectionLabel(title)
            GroupCard {
                entries.forEachIndexed { index, entry ->
                    if (index > 0) InsetDivider()
                    FeatureEntryRow(entry) { onNavigate(entry.tab) }
                }
            }
        }
    }
}

private data class FeatureEntry(val title: String, val status: String, val tab: MainTab)

@Composable
private fun FeatureEntryRow(entry: FeatureEntry, onClick: () -> Unit) {
    val tint = when (entry.tab) {
        MainTab.Notifications -> Color(0xFFFF9500)
        MainTab.Calls -> Color(0xFF34C759)
        MainTab.Health -> Color(0xFFFF3B30)
        MainTab.Calendar -> Color(0xFF5856D6)
        MainTab.Weather -> Color(0xFF5AC8FA)
        MainTab.Contacts -> Color(0xFFAF52DE)
        MainTab.Camera -> Color(0xFF007AFF)
        else -> MaterialTheme.colorScheme.primary
    }
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(11.dp)).background(tint.copy(alpha = 0.12f)),
            contentAlignment = Alignment.Center) {
            NavigationGlyph(entry.tab, tint, 19.dp)
        }
        Spacer(Modifier.width(12.dp))
        Text(entry.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium)
        Text(entry.status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("›", modifier = Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.outline, fontSize = 22.sp)
    }
}

@Composable
private fun DiscoverPage(onNavigate: (MainTab) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupCard {
            SectionLabel("시작하기")
            SetupStep("1", "Apple Watch 설정", "처음 설정은 iPhone에서 한 번 진행")
            InsetDivider()
            SetupStep("2", "WatchLink 설치", "워치에서 앱을 열고 권한 허용")
            InsetDivider()
            SetupStep("3", "Galaxy 연결", "양쪽의 확인 코드가 같을 때 승인")
            Button(onClick = { onNavigate(MainTab.Link) }, modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(15.dp)) {
                Text("내 시계 열기", fontWeight = FontWeight.SemiBold)
            }
        }
        GroupCard {
            SectionLabel("WatchLink로 쓸 수 있는 기능")
            Text(
                "앱 기능 구현 기준 · Series 7 GPS 실기기 연결 확인 전",
                modifier = Modifier.padding(top = 2.dp, bottom = 2.dp),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            FeatureStateRow("Galaxy ↔ 워치 BLE", "직접 연결", true)
            InsetDivider()
            FeatureStateRow("Galaxy 앱 알림", "선택한 앱", true)
            InsetDivider()
            FeatureStateRow("알림 답장", "원본 앱 지원 시", true)
            InsetDivider()
            FeatureStateRow("건강 동기화", "10개 HealthKit 항목", true)
            InsetDivider()
            FeatureStateRow("음악·기기 찾기", "앱 연결 기능", true)
            InsetDivider()
            FeatureStateRow("캘린더·날씨·연락처", "앱 연결 기능", true)
            InsetDivider()
            FeatureStateRow("워치 카메라 셔터", "WatchLink 카메라", true)
            InsetDivider()
            FeatureStateRow("전화 제어", "Android 권한 필요", false, conditional = true)
        }
        GroupCard {
            SectionLabel("아직 지원하지 않는 기능")
            FeatureStateRow("Apple Watch 최초 활성화", "iPhone 필요", false)
            InsetDivider()
            FeatureStateRow("Apple 기본 알림·통화 음성", "연동 경로 없음", false)
            InsetDivider()
            FeatureStateRow("워치 시스템 설정·페이스 변경", "공개 API 없음", false)
            InsetDivider()
            FeatureStateRow("Samsung Camera 앱 셔터", "WatchLink 카메라만", false)
            InsetDivider()
            FeatureStateRow("Bluetooth 범위 밖 알림", "APNs 서버 미연동", false)
        }
        Text(
            "워치 최초 활성화는 iPhone이 필요합니다. 이후 WatchLink는 Galaxy와 BLE로 직접 통신합니다. 백그라운드 전달은 두 기기의 절전 정책에 따라 지연될 수 있습니다.",
            modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        }
    }

@Composable
private fun FeatureStateRow(title: String, detail: String, available: Boolean, conditional: Boolean = false) {
    val stateColor = when {
        available -> Color(0xFF34C759)
        conditional -> Color(0xFFFF9F0A)
        else -> MaterialTheme.colorScheme.outline
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(stateColor))
        Spacer(Modifier.width(12.dp))
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SetupStep(number: String, title: String, detail: String) {
    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(26.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary.copy(alpha = 0.13f)),
            contentAlignment = Alignment.Center) {
            Text(number, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.width(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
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
    connected: Boolean,
    onTestNotification: () -> Boolean,
    onAllowedChange: (String, Boolean) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var testStatus by remember { mutableStateOf("") }
    val listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)
    val notificationsEnabled = NotificationManagerCompat.from(activity).areNotificationsEnabled()
    val launchableApps = remember(activity) { NotificationAppPolicy.launchablePackages(activity) }
    val appRows = (observed + allowed + launchableApps).map { packageName ->
        val label = runCatching {
            activity.packageManager.getApplicationLabel(activity.packageManager.getApplicationInfo(packageName, 0)).toString()
        }.getOrDefault(packageName.substringAfterLast('.'))
        packageName to label
    }.distinctBy { it.first }.filterNot { NotificationAppPolicy.isSensitive(it.first) }
        .sortedBy { it.second.lowercase() }.filter { (pkg, label) ->
        query.isBlank() || label.contains(query.trim(), true) || pkg.contains(query.trim(), true)
    }
    GroupCard {
        SectionLabel("알림 접근")
        DetailRow("상태", if (listenerEnabled) "허용됨" else "설정 필요", if (listenerEnabled) "✓" else "!")
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedButton(
                onClick = { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp),
            ) { Text("권한 설정") }
            Button(
                onClick = {
                    testStatus = when {
                        !connected -> "먼저 워치를 연결해 주세요."
                        !notificationsEnabled -> "WatchLink 알림을 허용해 주세요."
                        onTestNotification() -> "테스트 알림을 보냈습니다. 워치에서 답장해 보세요."
                        else -> "테스트 알림을 표시하지 못했습니다."
                    }
                },
                enabled = listenerEnabled && notificationsEnabled,
                modifier = Modifier.weight(1f).height(46.dp), shape = RoundedCornerShape(14.dp),
            ) { Text("테스트 알림") }
        }
        if (testStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(testStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    GroupCard {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            SectionLabel("앱 알림")
            Spacer(Modifier.weight(1f))
            StatusPill("${allowed.size}개 허용", positive = allowed.isNotEmpty())
        }
        Spacer(Modifier.height(8.dp))
        TextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("앱 검색", maxLines = 1) },
            leadingIcon = { SearchGlyph(18.dp, MaterialTheme.colorScheme.onSurfaceVariant) },
            singleLine = true,
            shape = RoundedCornerShape(15.dp),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
            ),
        )
        Spacer(Modifier.height(6.dp))
        if (appRows.isEmpty()) {
            Text(if (observed.isEmpty()) "알림이 도착하면 여기에 표시됩니다." else "검색 결과가 없습니다.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            appRows.forEachIndexed { index, (pkg, label) ->
                if (index > 0) InsetDivider()
                NotificationAppRow(activity, pkg, label, pkg in allowed) { onAllowedChange(pkg, it) }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text("결제·인증 앱은 목록에서 제외됩니다.", style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun NotificationAppRow(
    activity: MainActivity,
    packageName: String,
    title: String,
    allowed: Boolean,
    onAllowedChange: (Boolean) -> Unit,
) {
    val icon = remember(activity, packageName) {
        runCatching {
            val drawable = activity.packageManager.getApplicationIcon(packageName)
            val bitmap = android.graphics.Bitmap.createBitmap(96, 96, android.graphics.Bitmap.Config.ARGB_8888)
            drawable.setBounds(0, 0, 96, 96)
            drawable.draw(android.graphics.Canvas(bitmap))
            bitmap.asImageBitmap()
        }.getOrNull()
    }
    Row(
        Modifier.fillMaxWidth().clickable { onAllowedChange(!allowed) }.padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.50f)), contentAlignment = Alignment.Center) {
            if (icon != null) {
                Image(icon, contentDescription = null, modifier = Modifier.fillMaxSize())
            } else {
                Text(title.take(1).uppercase(), color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.width(12.dp))
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Switch(checked = allowed, onCheckedChange = onAllowedChange)
    }
}

@Composable
private fun CallPage(
    activity: MainActivity,
    hasPermission: Boolean,
    hasAssociation: Boolean,
    message: String,
    activeCalls: List<ActiveCallSnapshot>,
    onAssociate: () -> Unit,
    onDisassociate: () -> Unit,
) {
    var callActionStatus by remember { mutableStateOf("") }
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
        SectionLabel("현재 통화")
        if (activeCalls.isEmpty()) {
            Text("진행 중인 통화가 없습니다.", modifier = Modifier.padding(vertical = 10.dp),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            activeCalls.forEachIndexed { index, call ->
                if (index > 0) InsetDivider()
                val callStateLabel = when (call.state) {
                    "RINGING" -> "수신 중"
                    "DIALING" -> "발신 중"
                    "ACTIVE" -> "통화 중"
                    "HOLDING" -> "보류"
                    "DISCONNECTED" -> "종료됨"
                    else -> "상태 확인 중"
                }
                Text(call.displayName.ifBlank { call.maskedNumber },
                    modifier = Modifier.padding(top = 10.dp), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                DetailRow("상태", callStateLabel, if (call.state == "ACTIVE") "●" else "○")
                DetailRow("오디오 경로", call.audioRoute, "♫")
                val actionEnabled = hasPermission && hasAssociation && CallBridge.active != null
                fun runCallAction(action: String) {
                    callActionStatus = CallBridge.active?.execute(call.id, action)
                        ?: "Telecom 통화 연결을 사용할 수 없습니다."
                }
                when (call.state) {
                    "RINGING" -> Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { runCallAction("answer") }, enabled = actionEnabled,
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) { Text("수락") }
                        OutlinedButton(onClick = { runCallAction("reject") }, enabled = actionEnabled,
                            modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp)) { Text("거절") }
                    }
                    "ACTIVE", "DIALING", "HOLDING" -> OutlinedButton(
                        onClick = { runCallAction("hangup") }, enabled = actionEnabled,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp), shape = RoundedCornerShape(14.dp),
                    ) { Text("통화 종료") }
                }
            }
        }
        if (callActionStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(callActionStatus, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            HealthMetric("안정 시 심박", summary.restingHeartRate?.let { "$it bpm" } ?: "—", Modifier.weight(1f))
            HealthMetric("VO₂ max · 30일", summary.latestVo2Max?.let {
                String.format(java.util.Locale.getDefault(), "%.1f", it) + " ml/kg/min"
            } ?: "—", Modifier.weight(1f))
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
    onReplyTemplatesChange: (List<String>) -> Unit,
    onHealthPermissions: () -> Unit,
    onUnpair: () -> Unit,
    diagnosticExportStatus: String,
    onExportDiagnostics: () -> Unit,
) {
    val notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)
    val healthAvailable = HealthConnectClient.getSdkStatus(activity) == HealthConnectClient.SDK_AVAILABLE
    var usbSnapshot by remember(activity) { mutableStateOf(UsbHostDiagnostics.inspect(activity)) }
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
    var replyDraft by remember(state.replyTemplates) { mutableStateOf(state.replyTemplates.joinToString("\n")) }
    GroupCard {
        SectionLabel("워치 빠른 답장")
        OutlinedTextField(
            value = replyDraft,
            onValueChange = { replyDraft = it.take(120) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("한 줄에 답장 하나") },
            minLines = 3,
            maxLines = 3,
            shape = RoundedCornerShape(16.dp),
        )
        Spacer(Modifier.height(6.dp))
        Text("최대 3개, 각 문구는 24자까지 워치 알림 답장에 표시합니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { onReplyTemplatesChange(ReplyTemplatePolicy.normalize(replyDraft.lines())) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(15.dp),
        ) { Text("답장 문구 저장") }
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
        DetailRow("WatchLink BLE", if (state.paired) "연결됨" else "연결 안 됨", "◌")
        InsetDivider()
        DetailRow("워치 배터리", state.watchBattery?.let {
            "$it%${if (state.watchCharging == true) " · 충전 중" else ""}"
        } ?: "—", "▰")
        InsetDivider()
        DetailRow("마지막 통신", lastSeen, "↗")
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onExportDiagnostics, modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(15.dp)) {
            Text("진단 정보 내보내기")
        }
        if (diagnosticExportStatus.isNotBlank()) {
            Spacer(Modifier.height(6.dp))
            Text(diagnosticExportStatus, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    GroupCard {
        SectionLabel("외장 USB 연구 진단")
        DetailRow("USB Host", if (usbSnapshot.hostSupported) "지원" else "미지원", if (usbSnapshot.hostSupported) "✓" else "—")
        InsetDivider()
        DetailRow("연결된 장치", usbSnapshot.devices.size.toString(), "⌁")
        Spacer(Modifier.height(8.dp))
        if (!usbSnapshot.hostSupported) {
            Text("이 Galaxy의 Android 시스템에서 USB Host 기능을 확인하지 못했습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else if (usbSnapshot.devices.isEmpty()) {
            Text("USB 장치가 연결되지 않았습니다. 장치를 연결한 뒤 다시 검색하세요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            usbSnapshot.devices.forEachIndexed { index, device ->
                if (index > 0) InsetDivider()
                Text(device.displayName, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                    "${device.vendorId.toString(16).padStart(4, '0').uppercase()}:${device.productId.toString(16).padStart(4, '0').uppercase()} · 인터페이스 ${device.interfaceCount}개 · 클래스 ${device.deviceClass}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        OutlinedButton(
            onClick = { usbSnapshot = UsbHostDiagnostics.inspect(activity) },
            modifier = Modifier.fillMaxWidth().height(48.dp),
            shape = RoundedCornerShape(15.dp),
        ) { Text("USB 장치 다시 검색") }
        Spacer(Modifier.height(6.dp))
        Text("장치 목록만 읽습니다. USB 인터페이스를 열거나 펌웨어를 올리지 않으며, 워치 활성화·페어링 성공을 뜻하지 않습니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupCard {
        SectionLabel("앱 연결 정보")
        Text("Galaxy의 연결 키를 삭제합니다. 워치에서도 별도로 삭제해야 합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(12.dp))
        OutlinedButton(onClick = onUnpair, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(17.dp)) {
            Text("이 Galaxy의 연결 키 삭제", color = MaterialTheme.colorScheme.error)
        }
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
private fun WatchLinkTabBar(selected: MainTab, onSelect: (MainTab) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val dark = androidx.compose.foundation.isSystemInDarkTheme()
    val shape = RoundedCornerShape(30.dp)
    val glass = Brush.verticalGradient(
        if (dark) listOf(Color(0xFF3D3D42).copy(alpha = 0.80f), Color(0xFF19191D).copy(alpha = 0.94f))
        else listOf(Color.White.copy(alpha = 0.93f), Color(0xFFF8F8FB).copy(alpha = 0.90f)),
    )
    Row(
        Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 22.dp, vertical = 7.dp)
            .shadow(10.dp, shape)
            .clip(shape)
            .background(glass)
            .border(1.dp, Color.White.copy(alpha = if (dark) 0.16f else 0.80f), shape)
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
            val progress by animateFloatAsState(
                if (active) 1f else 0f,
                animationSpec = spring(dampingRatio = 0.78f, stiffness = 520f),
                label = "tab-selection-${item.name}",
            )
            val glyphSize by animateDpAsState(
                if (active) 22.dp else 20.dp,
                animationSpec = spring(dampingRatio = 0.74f, stiffness = 460f),
                label = "tab-glyph-${item.name}",
            )
            Column(
                Modifier.weight(1f).height(54.dp).clip(CircleShape)
                    .background(colors.primary.copy(alpha = progress * if (dark) 0.19f else 0.11f))
                    .clickable { onSelect(item) }
                    .animateContentSize(spring(dampingRatio = 0.8f, stiffness = 520f))
                    .padding(vertical = 5.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                NavigationGlyph(item, tint, glyphSize)
                Text(item.label, color = tint, fontSize = 10.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium)
            }
        }
    }
}

@Composable
internal fun GroupCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(21.dp)
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Column(
            modifier.fillMaxWidth()
                .shadow(1.dp, shape)
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.outline.copy(alpha = 0.07f), shape)
                .padding(horizontal = 17.dp, vertical = 7.dp),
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
    val color by animateColorAsState(
        if (positive) Color(0xFF34C759) else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = tween(200),
        label = "status-color",
    )
    Row(
        Modifier.padding(start = 8.dp).animateContentSize(spring(dampingRatio = 0.82f, stiffness = 480f)),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(Modifier.size(6.dp).clip(CircleShape).background(color))
        AnimatedContent(
            targetState = text,
            transitionSpec = { fadeIn(tween(120)) + slideInVertically(tween(150)) { it / 2 } togetherWith fadeOut(tween(80)) },
            label = "status-label",
        ) { label ->
            Text(label, style = MaterialTheme.typography.labelSmall, color = color, fontWeight = FontWeight.SemiBold)
        }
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
