package dev.watchlink.app

import android.Manifest
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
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
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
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
import androidx.compose.foundation.horizontalScroll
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
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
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
import kotlin.math.roundToInt

private val LinkSeaGlass = Color(0xFF007D70)
private val LightColors = lightColorScheme(
    primary = LinkSeaGlass,
    onPrimary = Color.White,
    secondary = Color(0xFF32796E),
    background = Color(0xFFF2F2F7),
    onBackground = Color(0xFF111315),
    surface = Color.White,
    onSurface = Color(0xFF111315),
    surfaceVariant = Color(0xFFE7EAEB),
    onSurfaceVariant = Color(0xFF62696B),
    outline = Color(0xFF898F91),
    error = Color(0xFFB3261E),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFF8FE2D2),
    onPrimary = Color(0xFF00201B),
    secondary = Color(0xFFA6D8CF),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF4F6F5),
    surface = Color(0xFF1C1C1E),
    onSurface = Color(0xFFF4F6F5),
    surfaceVariant = Color(0xFF282A2B),
    onSurfaceVariant = Color(0xFFB6BEBC),
    outline = Color(0xFF727A78),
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
    Link("내 Apple Watch"), Appearance("외형"), FacePreview("페이스"),
    Notifications("알림"), Calls("전화"), Health("건강"), Settings("설정"),
    Calendar("캘린더"), Weather("날씨"), Contacts("연락처"), Camera("카메라"),
    Music("음악"), Find("기기 찾기"), Gallery("기능"), Discover("호환성")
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
    val callEndpoints by LinkRuntime.callEndpoints.collectAsState()
    val prefs = remember { activity.getSharedPreferences("watchlink_settings", Context.MODE_PRIVATE) }
    var allowed by remember { mutableStateOf(prefs.getStringSet("allowed_packages", emptySet()).orEmpty().toSet()) }
    var tab by remember { mutableStateOf(MainTab.Link) }
    var themeMode by remember { mutableStateOf(prefs.getString("appearance_mode", "system") ?: "system") }
    var watchBatteryLowThreshold by remember {
        mutableIntStateOf(WatchBatteryAlertPolicy.lowThreshold(prefs.getInt("watch_battery_low_threshold", WatchBatteryAlertPolicy.LOW_LEVEL)))
    }
    val appearanceStore = remember(activity) { WatchAppearanceStore(activity) }
    val trustedIdentity = LinkRuntime.trustedPeerIdentity
    val appearanceProfileKey = remember(trustedIdentity) { WatchAppearanceIdentity.profileKey(trustedIdentity) }
    var watchAlias by remember(appearanceProfileKey) { mutableStateOf(appearanceStore.alias(appearanceProfileKey)) }
    var faceCrop by remember(appearanceProfileKey) { mutableStateOf(appearanceStore.crop(appearanceProfileKey)) }
    var faceBitmap by remember(appearanceProfileKey) { mutableStateOf(appearanceStore.loadFace(appearanceProfileKey)) }
    var appearanceStatus by remember(appearanceProfileKey) { mutableStateOf("") }
    var associationMessage by remember { mutableStateOf("") }
    var healthSummary by remember { mutableStateOf(TodayHealthSummary()) }
    var healthBusy by remember { mutableStateOf(false) }
    var healthPermissionStatus by remember { mutableStateOf("항목별 권한을 선택할 수 있습니다.") }
    var exerciseRoutePermissionStatus by remember { mutableStateOf("운동 경로는 별도 권한입니다.") }
    var appUpdate by remember { mutableStateOf(AppUpdateUiState()) }
    var showUnpairConfirmation by remember { mutableStateOf(false) }
    var showLocalDataDeleteConfirmation by remember { mutableStateOf(false) }
    var localDataEraseStatus by remember { mutableStateOf("") }
    var diagnosticExportStatus by remember { mutableStateOf("") }
    var healthExportStatus by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()
    val facePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) {
            appearanceStatus = "사진 선택을 취소했습니다."
        } else if (appearanceProfileKey == null) {
            appearanceStatus = "페어링을 확인한 뒤 워치별 미리보기를 저장할 수 있습니다."
        } else {
            scope.launch(Dispatchers.IO) {
                val decoded = runCatching {
                    activity.contentResolver.openInputStream(uri)?.use { input -> BitmapFactory.decodeStream(input) }
                        ?: error("이미지를 열 수 없습니다.")
                }
                val prepared = decoded.mapCatching { bitmap ->
                    val scale = minOf(1f, 2048f / maxOf(bitmap.width, bitmap.height).coerceAtLeast(1))
                    if (scale == 1f) bitmap else Bitmap.createScaledBitmap(bitmap,
                        (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                        (bitmap.height * scale).roundToInt().coerceAtLeast(1), true).also { bitmap.recycle() }
                }
                withContext(Dispatchers.Main) {
                    prepared.onSuccess {
                        faceBitmap = it
                        faceCrop = FaceCrop()
                        appearanceStatus = "사진을 선택했습니다. 화면에 맞춘 뒤 저장해 주세요."
                    }.onFailure { appearanceStatus = it.message ?: "사진을 열지 못했습니다." }
                }
            }
        }
    }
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
    val healthExportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri == null) {
            healthExportStatus = "건강 기록 내보내기를 취소했습니다."
        } else {
            scope.launch {
                healthExportStatus = "최근 30일 기록을 준비하는 중…"
                healthExportStatus = runCatching {
                    val result = withContext(Dispatchers.IO) { HealthRecordExporter(activity).exportLast30Days() }
                    withContext(Dispatchers.IO) {
                        activity.contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { writer ->
                            writer.write("\uFEFF")
                            writer.write(result.csv)
                        } ?: error("선택한 파일에 쓸 수 없습니다.")
                    }
                    "${result.exportedRows}개 기록을 선택한 파일에 저장했습니다.${if (result.truncated) " 최대 내보내기 행 수에 도달해 일부가 빠졌을 수 있습니다." else ""}"
                }.getOrElse { it.message ?: "건강 기록을 내보내지 못했습니다." }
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
        associationMessage = if (result.resultCode == Activity.RESULT_OK) "Android에서 연결된 WatchLink peer 등록을 승인했습니다. 통화 기능은 실제 Telecom 테스트가 필요합니다."
        else "동반 기기 등록을 취소했습니다."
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
    val exerciseRoutePermissions = remember { setOf(
        HealthPermission.getWritePermission(ExerciseSessionRecord::class),
        HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE,
    ) }
    val exerciseRouteLauncher = rememberLauncherForActivityResult(PermissionController.createRequestPermissionResultContract()) { granted ->
        exerciseRoutePermissionStatus = if (granted.contains(HealthPermission.PERMISSION_WRITE_EXERCISE_ROUTE))
            "운동 경로 쓰기 허용됨"
        else "운동 경로 권한이 없어 운동 기록만 동기화합니다."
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
    val hasAssociation = remember(associationMessage, state.paired, state.lastSeen) {
        hasAssociationForActivePeer(companionManager, LinkRuntime.activePeerAddress)
    }
    val hasCallPermission = activity.getSystemService(TelecomManager::class.java).hasManageOngoingCallsPermission()
    val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
    val useDark = when (themeMode) { "light" -> false; "dark" -> true; else -> systemDark }
    BackHandler(enabled = tab != MainTab.Link) { tab = MainTab.Link }
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !useDark
            isAppearanceLightNavigationBars = !useDark
        }
    }

    MaterialTheme(colorScheme = if (useDark) DarkColors else LightColors) {
        val colors = MaterialTheme.colorScheme
        val pageBackdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize().background(colors.background)) {
            CompositionLocalProvider(LocalContentColor provides colors.onBackground) {
                Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    Spacer(Modifier.height(70.dp))
                    Column(
                        Modifier.weight(1f).fillMaxWidth()
                            .verticalScroll(rememberScrollState())
                            .padding(bottom = 28.dp),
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
                        when (destination) {
                        MainTab.Link -> LinkPage(
                            state = state,
                            alias = watchAlias,
                            faceBitmap = faceBitmap,
                            faceCrop = faceCrop,
                            appearanceSelected = appearanceProfileKey != null,
                            onOpenAppearance = { tab = MainTab.Appearance },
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
                            endpoints = callEndpoints,
                            onAssociate = {
                                val peerAddress = LinkRuntime.activePeerAddress
                                if (!state.paired || peerAddress.isNullOrBlank()) {
                                    associationMessage = "먼저 WatchLink 워치와 연결하고 6자리 코드를 확인해 주세요."
                                    return@CallPage
                                }
                                if (hasAssociationForActivePeer(companionManager, peerAddress)) {
                                    associationMessage = "현재 WatchLink BLE peer와 일치하는 등록이 이미 있습니다."
                                    return@CallPage
                                }
                                if (Build.VERSION.SDK_INT < 31) {
                                    associationMessage = "Android 12 이상에서 동반 기기 프로필을 사용할 수 있습니다."
                                    return@CallPage
                                }
                                if (!activity.packageManager.hasSystemFeature(PackageManager.FEATURE_COMPANION_DEVICE_SETUP)) {
                                    associationMessage = "이 Android 기기는 Companion Device 등록 기능을 제공하지 않습니다."
                                    return@CallPage
                                }
                                runCatching {
                                    val filter = BluetoothDeviceFilter.Builder().setAddress(peerAddress).build()
                                    val requestBuilder = AssociationRequest.Builder()
                                        .addDeviceFilter(filter)
                                        .setDeviceProfile(AssociationRequest.DEVICE_PROFILE_WATCH)
                                        .setSingleDevice(true)
                                    if (Build.VERSION.SDK_INT >= 33) requestBuilder.setDisplayName("WatchLink Apple Watch")
                                    companionManager.associate(requestBuilder.build(), activity.mainExecutor,
                                        object : CompanionDeviceManager.Callback() {
                                            override fun onAssociationPending(sender: IntentSender) {
                                                associationLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                            }
                                            @Suppress("DEPRECATION")
                                            @Deprecated("Used by Android 12 and 12L companion selection")
                                            override fun onDeviceFound(sender: IntentSender) {
                                                associationLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                            }
                                            override fun onAssociationCreated(associationInfo: AssociationInfo) {
                                                associationMessage = if (associationInfo.deviceMacAddress?.toString().equals(peerAddress, true))
                                                    "현재 BLE peer를 동반 기기로 등록했습니다. 통화 기능의 실제 동작은 별도로 확인해야 합니다."
                                                else "등록 주소가 현재 WatchLink peer와 일치하지 않아 통화 권한으로 사용하지 않습니다."
                                            }
                                            override fun onFailure(error: CharSequence?) {
                                                associationMessage = error?.toString() ?: "현재 BLE peer를 등록할 수 없습니다. 워치 광고 또는 주소를 확인해 주세요."
                                            }
                                        })
                                }.onFailure { error ->
                                    associationMessage = error.message ?: "현재 WatchLink peer 등록을 시작하지 못했습니다."
                                }
                            },
                            onDisassociate = {
                                val peerAddress = LinkRuntime.activePeerAddress
                                val removed = if (peerAddress == null) 0 else disassociateActivePeer(companionManager, peerAddress)
                                associationMessage = if (removed > 0) "현재 WatchLink peer 등록을 해제했습니다. 다른 기기 등록은 유지했습니다."
                                    else "현재 BLE peer와 일치하는 등록을 찾지 못했습니다."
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
                            exportStatus = healthExportStatus,
                            onExportHistory = { healthExportLauncher.launch("WatchLink-health-last-30-days.csv") },
                            exerciseRoutePermissionStatus = exerciseRoutePermissionStatus,
                            onExerciseRoutePermissions = { exerciseRouteLauncher.launch(exerciseRoutePermissions) },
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
                                val revision = SettingsRevisionPolicy.next(
                                    prefs.getLong("settings_revision_galaxy", 0), System.currentTimeMillis(),
                                )
                                prefs.edit().putLong("settings_revision_galaxy", revision).apply()
                                LinkRuntime.send("settings_patch", org.json.JSONObject()
                                    .put("origin", "galaxy")
                                    .put("revision", revision)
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
                                val revision = SettingsRevisionPolicy.next(
                                    prefs.getLong("settings_revision_galaxy", 0), System.currentTimeMillis(),
                                )
                                prefs.edit().putLong("settings_revision_galaxy", revision).apply()
                                LinkRuntime.send("settings_patch", org.json.JSONObject()
                                    .put("origin", "galaxy")
                                    .put("revision", revision)
                                    .put("values", org.json.JSONObject()
                                        .put("hideNotificationContent", state.hideNotificationContent)
                                        .put("replyTemplates", org.json.JSONArray(normalized))), 30_000)
                            },
                            onHealthPermissions = { healthLauncher.launch(healthPermissions) },
                            onUnpair = { showUnpairConfirmation = true },
                            onDeleteLocalData = { showLocalDataDeleteConfirmation = true },
                            localDataEraseStatus = localDataEraseStatus,
                            watchBatteryLowThreshold = watchBatteryLowThreshold,
                            onWatchBatteryLowThresholdChange = { threshold ->
                                watchBatteryLowThreshold = WatchBatteryAlertPolicy.lowThreshold(threshold)
                                prefs.edit().putInt("watch_battery_low_threshold", watchBatteryLowThreshold).apply()
                            },
                            themeMode = themeMode,
                            onThemeModeChange = { value ->
                                themeMode = value
                                prefs.edit().putString("appearance_mode", value).apply()
                            },
                            onNavigate = { tab = it },
                            diagnosticExportStatus = diagnosticExportStatus,
                            onExportDiagnostics = { diagnosticLauncher.launch("WatchLink-diagnostics.txt") },
                        )
                        MainTab.Gallery -> FeatureGalleryPage(
                            onNavigate = { tab = it },
                        )
                        MainTab.Discover -> DiscoverPage(
                            activity = activity,
                            onNavigate = { tab = it },
                        )
                        MainTab.Calendar -> CalendarPage(activity)
                        MainTab.Weather -> WeatherPage(activity)
                        MainTab.Contacts -> ContactsPage(activity)
                        MainTab.Camera -> CameraPage(activity)
                        MainTab.Appearance -> WatchAppearancePage(
                            state = state,
                            trusted = appearanceProfileKey != null,
                            alias = watchAlias,
                            faceBitmap = faceBitmap,
                            crop = faceCrop,
                            hasSavedFace = appearanceStore.hasFace(appearanceProfileKey),
                            status = appearanceStatus,
                            onAliasChange = { watchAlias = it },
                            onSaveAlias = {
                                appearanceStore.saveAlias(appearanceProfileKey, watchAlias)
                                appearanceStatus = "이 페어링에만 표시 이름을 저장했습니다."
                            },
                            onPickPhoto = { facePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            onCropChange = { faceCrop = it.normalized() },
                            onSaveFace = {
                                val image = faceBitmap
                                appearanceStatus = if (image != null && appearanceStore.saveFace(appearanceProfileKey, image, faceCrop))
                                    "페이스 사진을 이 기기에 저장했습니다."
                                else "사진을 저장하지 못했습니다."
                            },
                            onDeleteFace = {
                                appearanceStore.deleteFace(appearanceProfileKey)
                                faceBitmap = null
                                faceCrop = FaceCrop()
                                appearanceStatus = "저장한 페이스 사진을 삭제했습니다."
                            },
                        )
                        MainTab.FacePreview -> FacePreviewPage(faceBitmap, faceCrop, state)
                        MainTab.Music -> MusicPage(activity)
                        MainTab.Find -> FindDevicesPage(
                            connected = state.paired,
                            onFindWatch = { LinkRuntime.send("find_watch", ttlMs = 10_000) },
                            onFindPhone = { DailyControls(activity).findPhone() },
                        )
                        }
                            }
                        }
                }
            }
            // Capture is a sibling of the glass controls so no reader samples its own subtree.
            Box(Modifier.fillMaxSize().layerBackdrop(pageBackdrop))
            MainScreenHeader(
                tab = tab,
                title = when (tab) {
                    MainTab.Link -> watchAlias.ifBlank { state.watchDeviceName.ifBlank { "내 Apple Watch" } }
                    else -> tab.label
                },
                backdrop = pageBackdrop,
                onSettings = { tab = MainTab.Settings },
                onBack = { tab = MainTab.Link },
            )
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
        if (showLocalDataDeleteConfirmation) {
            AlertDialog(
                onDismissRequest = { showLocalDataDeleteConfirmation = false },
                title = { Text("WatchLink 로컬 데이터 삭제") },
                text = { Text("Galaxy의 WatchLink 연결 키, 설정, 미리보기와 진단 캐시를 지웁니다. Apple Watch 앱 데이터는 워치에서 별도로 지워야 합니다. Android가 부여한 권한은 유지되므로 필요하면 Android 앱 정보에서 직접 회수해 주세요.") },
                confirmButton = {
                    TextButton(onClick = {
                        showLocalDataDeleteConfirmation = false
                        localDataEraseStatus = LocalDataEraser.erase(activity)
                        allowed = emptySet()
                        themeMode = "system"
                        watchBatteryLowThreshold = WatchBatteryAlertPolicy.LOW_LEVEL
                        appUpdate = AppUpdateUiState()
                        watchAlias = ""
                        faceBitmap = null
                        faceCrop = FaceCrop()
                        appearanceStatus = ""
                        LinkRuntime.trustedPeerIdentity = null
                        LinkRuntime.observedPackages.value = emptySet()
                        LinkRuntime.activeCalls.value = emptyList()
                        LinkRuntime.callEndpoints.value = emptyList()
                        LinkRuntime.state.value = LinkState(
                            status = "WatchLink 로컬 데이터 삭제됨",
                            settingsStatus = "Android 시스템 권한은 별도 관리됩니다",
                        )
                    }) { Text("이 Galaxy에서 삭제", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { showLocalDataDeleteConfirmation = false }) { Text("취소") } },
            )
        }
    }
}
}

@Composable
private fun MainScreenHeader(
    tab: MainTab,
    title: String,
    backdrop: com.kyant.backdrop.backdrops.LayerBackdrop,
    onSettings: () -> Unit,
    onBack: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().height(62.dp).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (tab == MainTab.Link) {
            Spacer(Modifier.size(48.dp))
        } else {
            WatchLinkGlassIconButton(backdrop, "‹", "내 Apple Watch로 돌아가기", onBack)
        }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, letterSpacing = (-0.25).sp),
                fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (tab == MainTab.Link) {
            WatchLinkGlassIconButton(backdrop, "⚙", "설정", onSettings)
        } else {
            Spacer(Modifier.size(48.dp))
        }
    }
}

@Composable
private fun LinkPage(
    state: LinkState,
    alias: String,
    faceBitmap: Bitmap?,
    faceCrop: FaceCrop,
    appearanceSelected: Boolean,
    onOpenAppearance: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onConfirm: () -> Unit,
    onFindWatch: () -> Unit,
    onNavigate: (MainTab) -> Unit,
) {
    val connectedText = when {
        state.paired -> "Galaxy와 연결됨"
        state.advertising -> "워치 연결 대기 중"
        else -> "연결되지 않음"
    }
    Column(verticalArrangement = Arrangement.spacedBy(22.dp)) {
        Box(
            Modifier.fillMaxWidth().height(390.dp).clip(RoundedCornerShape(32.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF151A1B), Color(0xFF050607), Color.Black)))
                .border(1.dp, Color.White.copy(alpha = 0.09f), RoundedCornerShape(32.dp)),
        ) {
            WatchArtwork(faceBitmap, faceCrop,
                modifier = Modifier.fillMaxWidth().height(352.dp).align(Alignment.Center),
                showWatchLinkFace = true)
            Column(
                Modifier.align(Alignment.TopStart).padding(start = 18.dp, top = 17.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Text("APPLE WATCH", color = Color.White.copy(alpha = 0.66f), fontSize = 9.sp,
                    letterSpacing = 1.6.sp, fontWeight = FontWeight.SemiBold)
                Text("Series 7 · 41 mm", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            WatchBatteryRing(state.watchBattery, state.watchCharging, state.watchBatteryUpdatedAt,
                modifier = Modifier.align(Alignment.TopEnd).padding(16.dp), diameter = 46.dp)
            Row(
                Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 18.dp, vertical = 17.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(Modifier.size(7.dp).clip(CircleShape).background(
                    if (state.paired) Color(0xFF8FE2D2) else Color.White.copy(alpha = 0.42f)))
                Spacer(Modifier.width(8.dp))
                Text(connectedText, color = Color.White.copy(alpha = 0.82f), fontSize = 12.sp,
                    fontWeight = FontWeight.Medium)
                Spacer(Modifier.weight(1f))
                Text("${state.watchSystemVersion.takeIf { state.paired && it.isNotBlank() }?.let { "watchOS $it" } ?: "Starlight"}",
                    color = Color.White.copy(alpha = 0.52f), fontSize = 11.sp)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(alias.ifBlank { state.watchDeviceName.ifBlank { "Apple Watch" } },
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 23.sp, letterSpacing = (-0.45).sp),
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(if (appearanceSelected) "선택한 외형 · 알루미늄 스타라이트" else "Series 7 · 41 mm · 외형 미리보기",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(onClick = onOpenAppearance) { Text("외형 편집") }
            }
            Text("워치의 공개 기기 정보는 페어링 뒤 표시합니다. 크기만으로 세대나 마감을 추정하지 않습니다.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        WatchLinkGlassCapsule(
            text = when {
                state.paired -> "워치 찾기"
                state.advertising -> "연결을 기다리는 중"
                else -> "Apple Watch 연결"
            },
            enabled = state.paired || !state.advertising,
            onClick = if (state.paired) onFindWatch else onStart,
            modifier = Modifier.fillMaxWidth(),
        )
        if (state.advertising || state.paired) {
            TextButton(onClick = onStop, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("연결 중지") }
        }
        AnimatedVisibility(
            visible = state.sas != null && !state.paired,
            enter = fadeIn(tween(160)) + expandVertically(tween(200)),
            exit = fadeOut(tween(100)) + shrinkVertically(tween(160)),
        ) {
            GroupCard(modifier = Modifier.animateContentSize(spring(dampingRatio = 0.82f, stiffness = 380f))) {
                Text("양쪽 코드가 같을 때 승인", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                Text(state.sas.orEmpty(), style = MaterialTheme.typography.headlineMedium.copy(letterSpacing = 4.sp),
                    fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                WatchLinkGlassCapsule("이 코드로 연결", onConfirm, true, Modifier.fillMaxWidth())
            }
        }
        GroupCard {
            DetailRow("페어링", if (state.paired) "보안 연결됨" else state.status, if (state.paired) "✓" else "○")
            InsetDivider()
            DetailRow("마지막 통신", state.lastSeen?.let {
                DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
            } ?: "—", "↗")
            if (state.watchDeviceName.isNotBlank() || state.watchDeviceModel.isNotBlank()) {
                InsetDivider()
                DetailRow("워치 정보", state.watchDeviceName.ifBlank { state.watchLocalizedModel }, "⌁")
            }
            state.lastResult?.takeIf(String::isNotBlank)?.let {
                InsetDivider()
                Text(it, Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            state.lastError?.let {
                InsetDivider()
                Text(it, Modifier.padding(vertical = 10.dp), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.error)
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("WatchLink")
            GroupCard {
                listOf(
                    HomeRoute("알림", "", MainTab.Notifications),
                    HomeRoute("전화", "", MainTab.Calls),
                    HomeRoute("건강", "", MainTab.Health),
                ).forEachIndexed { index, route ->
                    if (index > 0) InsetDivider()
                    HomeRouteRow(route) { onNavigate(route.tab) }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("연결된 앱")
            GroupCard {
                listOf(
                    HomeRoute("캘린더", "", MainTab.Calendar),
                    HomeRoute("날씨", "", MainTab.Weather),
                    HomeRoute("연락처", "", MainTab.Contacts),
                    HomeRoute("카메라", "", MainTab.Camera),
                    HomeRoute("음악", "", MainTab.Music),
                    HomeRoute("기기 찾기", "", MainTab.Find),
                ).forEachIndexed { index, route ->
                    if (index > 0) InsetDivider()
                    HomeRouteRow(route) { onNavigate(route.tab) }
                }
            }
        }
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SectionLabel("화면")
            GroupCard {
                HomeRouteRow(HomeRoute("외형 및 이름", "", MainTab.Appearance)) { onNavigate(MainTab.Appearance) }
                InsetDivider()
                HomeRouteRow(HomeRoute("페이스 미리보기", "", MainTab.FacePreview)) { onNavigate(MainTab.FacePreview) }
            }
        }
    }
}

@Composable
private fun HomeRouteRow(route: HomeRoute, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(32.dp), contentAlignment = Alignment.Center) {
            NavigationGlyph(route.tab, MaterialTheme.colorScheme.onSurfaceVariant, 20.dp)
        }
        Spacer(Modifier.width(12.dp))
        Text(route.title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium)
        Text("›", modifier = Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.outline, fontSize = 22.sp)
    }
}

@Composable
private fun WatchAppearancePage(
    state: LinkState,
    trusted: Boolean,
    alias: String,
    faceBitmap: Bitmap?,
    crop: FaceCrop,
    hasSavedFace: Boolean,
    status: String,
    onAliasChange: (String) -> Unit,
    onSaveAlias: () -> Unit,
    onPickPhoto: () -> Unit,
    onCropChange: (FaceCrop) -> Unit,
    onSaveFace: () -> Unit,
    onDeleteFace: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(15.dp)) {
        GroupCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Apple Watch Series 7", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Text("41 mm · 알루미늄 · 스타라이트", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                StatusPill("미리보기 기준", positive = false)
            }
            Spacer(Modifier.height(8.dp))
            Text("사용자가 고른 외형입니다. 기기에서 직접 읽은 정보와 크기만으로는 세대·마감·GPS 여부를 확정하지 않습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        GroupCard {
            SectionLabel("이 워치")
            OutlinedTextField(
                value = alias,
                onValueChange = onAliasChange,
                enabled = trusted,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("내부 이름") },
                placeholder = { Text("예: 매일 차는 워치") },
                singleLine = true,
                shape = RoundedCornerShape(18.dp),
            )
            Spacer(Modifier.height(8.dp))
            WatchLinkGlassCapsule("이름 저장", onSaveAlias, trusted, Modifier.fillMaxWidth())
            if (!trusted) {
                Spacer(Modifier.height(7.dp))
                Text("이름과 페이스 미리보기는 확인된 페어링별로 저장됩니다.",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GroupCard {
            SectionLabel("페이스 미리보기")
            Box(
                Modifier.fillMaxWidth().height(330.dp).clip(RoundedCornerShape(26.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                WatchArtwork(faceBitmap, crop, Modifier.fillMaxWidth().height(315.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text("사진은 이 Galaxy 안에만 저장됩니다. Apple Watch의 현재 페이스를 읽거나 바꾸지는 않습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(10.dp))
            WatchLinkGlassCapsule("사진 선택", onPickPhoto, trusted, Modifier.fillMaxWidth())
            if (faceBitmap != null) {
                Spacer(Modifier.height(13.dp))
                AppearanceSliderRow("확대", crop.zoom, 1f..3f) {
                    onCropChange(crop.copy(zoom = it))
                }
                AppearanceSliderRow("가로", crop.offsetX, -0.75f..0.75f) {
                    onCropChange(crop.copy(offsetX = it))
                }
                AppearanceSliderRow("세로", crop.offsetY, -0.75f..0.75f) {
                    onCropChange(crop.copy(offsetY = it))
                }
                Spacer(Modifier.height(5.dp))
                WatchLinkGlassCapsule("이 화면 배치 저장", onSaveFace, trusted, Modifier.fillMaxWidth())
                if (hasSavedFace) {
                    Spacer(Modifier.height(7.dp))
                    TextButton(onClick = onDeleteFace, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text("저장한 사진 삭제", color = MaterialTheme.colorScheme.error)
                    }
                }
            }
            if (status.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(status, style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GroupCard {
            SectionLabel("워치에서 읽은 정보")
            DetailRow("이름", state.watchDeviceName.ifBlank { "확인 전" }, "⌁")
            InsetDivider()
            DetailRow("모델", state.watchDeviceModel.ifBlank { "미제공" }, "◌")
            InsetDivider()
            DetailRow("지역 모델", state.watchLocalizedModel.ifBlank { "미제공" }, "◌")
            InsetDivider()
            DetailRow("watchOS", state.watchSystemVersion.ifBlank { "미제공" }, "◌")
            Spacer(Modifier.height(5.dp))
            Text("공개 WKInterfaceDevice 항목만 표시합니다. 화면 크기는 모델·케이스 마감 추정에 사용하지 않습니다.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun AppearanceSliderRow(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(1.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${((value - range.start) / (range.endInclusive - range.start) * 100).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        WatchLinkGlassSlider(
            value = ((value - range.start) / (range.endInclusive - range.start)).coerceIn(0f, 1f),
            onValueChange = { normalized -> onChange(range.start + (range.endInclusive - range.start) * normalized) },
            onValueChangeFinished = {},
            description = "$label 조정",
            leadingGlyph = when (label) { "확대" -> "＋"; else -> "↔" },
        )
    }
}

@Composable
private fun FacePreviewPage(faceBitmap: Bitmap?, crop: FaceCrop, state: LinkState) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(
            Modifier.fillMaxWidth().height(440.dp).clip(RoundedCornerShape(32.dp))
                .background(Brush.verticalGradient(listOf(Color(0xFF171A1A), Color.Black))),
            contentAlignment = Alignment.Center,
        ) {
            WatchArtwork(faceBitmap, crop, Modifier.fillMaxWidth().height(420.dp))
        }
        GroupCard {
            Text(if (faceBitmap == null) "WatchLink 디지털 페이스 미리보기" else "선택한 사진 미리보기",
                style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(6.dp))
            Text(if (faceBitmap == null)
                "WatchLink 앱 안에서만 움직이는 시계 화면입니다. Apple 기본 페이스에는 적용되지 않습니다."
            else "마지막으로 직접 선택한 사진입니다. 현재 Apple Watch 페이스를 자동으로 가져온 화면은 아닙니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(4.dp))
            DetailRow("기기 연결", if (state.paired) "연결됨" else "연결 전", if (state.paired) "✓" else "○")
        }
    }
}

@Composable
private fun MusicPage(activity: MainActivity) {
    val controls = remember(activity) { DailyControls(activity) }
    var snapshot by remember { mutableStateOf(controls.mediaSnapshot()) }
    var message by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        while (true) {
            snapshot = controls.mediaSnapshot()
            kotlinx.coroutines.delay(1_500)
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            SectionLabel("지금 재생 중")
            Spacer(Modifier.height(9.dp))
            Text(snapshot.optString("title").ifBlank { "재생 중인 미디어 없음" },
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val artist = snapshot.optString("artist")
            if (artist.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(artist, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            val permissionNeeded = snapshot.optString("status").contains("알림 접근")
            if (permissionNeeded) {
                Spacer(Modifier.height(4.dp))
                Text("미디어 앱을 표시하려면 알림 접근 권한이 필요합니다.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(
                    onClick = { activity.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) },
                    contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                ) { Text("알림 접근 설정 열기") }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("previous" to "|‹", if (snapshot.optBoolean("isPlaying")) "pause" to "Ⅱ" else "play" to "▶", "next" to "›|").forEach { (action, glyph) ->
                    OutlinedButton(enabled = snapshot.optBoolean("hasSession"), onClick = {
                        message = controls.music(action)
                        snapshot = controls.mediaSnapshot()
                    }, modifier = Modifier.weight(1f).heightIn(min = 48.dp), shape = CircleShape) {
                        Text(glyph, fontSize = 17.sp)
                    }
                }
            }
        }
        GroupCard {
            SectionLabel("Galaxy 미디어 음량")
            Text("기기의 현재 미디어 음량을 조절합니다.", Modifier.padding(top = 4.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            WatchLinkGlassSlider(
                value = snapshot.optInt("volumePercent", 0) / 100f,
                onValueChange = { value ->
                    controls.setMusicVolumePercent((value * 100).roundToInt())
                    snapshot = controls.mediaSnapshot()
                },
                onValueChangeFinished = { snapshot = controls.mediaSnapshot() },
                modifier = Modifier.padding(top = 8.dp),
                description = "Galaxy 미디어 음량",
                leadingGlyph = "◖",
            )
        }
        if (message.isNotBlank()) {
            Text(message, modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text("미디어 앱의 세션과 알림 접근 권한을 사용합니다. 잠금화면 오디오 경로나 Apple 기본 앱 연결은 제공하지 않습니다.",
            modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun FindDevicesPage(connected: Boolean, onFindWatch: () -> Unit, onFindPhone: () -> String) {
    var status by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            SectionLabel("Apple Watch 찾기")
            Text("WatchLink BLE가 연결된 상태에서 워치에 소리 재생을 요청합니다.", Modifier.padding(top = 5.dp),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            WatchLinkGlassCapsule("Apple Watch 찾기", onFindWatch, connected, Modifier.fillMaxWidth())
            if (!connected) {
                Spacer(Modifier.height(8.dp))
                Text("워치와 연결되어 있지 않습니다.", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        GroupCard {
            SectionLabel("Galaxy 찾기")
            Text("이 Galaxy에서 알림음을 잠깐 재생합니다. 방해 금지 상태에서는 소리가 나지 않을 수 있습니다.",
                Modifier.padding(top = 5.dp), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(14.dp))
            WatchLinkGlassCapsule("Galaxy에서 소리 재생", { status = onFindPhone() }, true, Modifier.fillMaxWidth())
        }
        if (status.isNotBlank()) Text(status, Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
private fun DiscoverPage(activity: MainActivity, onNavigate: (MainTab) -> Unit) {
    val inventory = remember(activity) { runCatching { FeatureInventory.load(activity) }.getOrDefault(emptyList()) }
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("전체") }
    val statusCounts = remember(inventory) { inventory.groupingBy { it.status }.eachCount() }
    val filters = listOf("전체", "구현", "부분", "미구현·조사", "시스템 제한", "미검증")
    val filtered = remember(inventory, query, selectedFilter) {
        inventory.filter { item ->
            val statusMatch = when (selectedFilter) {
                "구현" -> item.status == "IMPLEMENTED_UNVERIFIED"
                "부분" -> item.status == "PARTIAL"
                "미구현·조사" -> item.status == "NOT_IMPLEMENTED" || item.status == "RESEARCH"
                "시스템 제한" -> item.status == "OS_BLOCKED"
                "미검증" -> item.status == "NOT_TESTED"
                else -> true
            }
            statusMatch && (query.isBlank() || listOf(item.id, item.title, item.scope, item.limitation)
                .any { it.contains(query.trim(), ignoreCase = true) })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupCard {
            SectionLabel("기능 호환성")
            Text("V5 기준 83개 기능을 구현 상태와 기술적 제한까지 표시합니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusSummary(Modifier.weight(1f), "구현", statusCounts["IMPLEMENTED_UNVERIFIED"] ?: 0, Color(0xFF34C759))
                StatusSummary(Modifier.weight(1f), "부분", statusCounts["PARTIAL"] ?: 0, Color(0xFFFF9F0A))
                StatusSummary(Modifier.weight(1f), "미구현", statusCounts["NOT_IMPLEMENTED"] ?: 0, Color(0xFFFF453A))
            }
            Spacer(Modifier.height(8.dp))
            Text("구현으로 표시된 항목도 Galaxy와 Series 7 실기기에서 검증된 것은 아닙니다.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("시스템 제한 ${statusCounts["OS_BLOCKED"] ?: 0} · 조사 중 ${statusCounts["RESEARCH"] ?: 0} · 기기 확인 대기 ${statusCounts["NOT_TESTED"] ?: 0}",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(12.dp))
            Button(onClick = { onNavigate(MainTab.Link) }, modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(15.dp)) { Text("연결 화면 열기", fontWeight = FontWeight.SemiBold) }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(17.dp),
            placeholder = { Text("기능 이름 또는 ID 검색") },
            leadingIcon = { Text("⌕", fontSize = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) },
        )
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            filters.forEach { filter ->
                FilterChip(
                    selected = selectedFilter == filter,
                    onClick = { selectedFilter = filter },
                    label = { Text(filter) },
                )
            }
        }
        if (inventory.isEmpty()) {
            GroupCard { Text("기능 목록을 불러오지 못했습니다.", color = MaterialTheme.colorScheme.error) }
        } else {
            Text("${filtered.size}개 항목", modifier = Modifier.padding(horizontal = 4.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            filtered.forEach { item -> FeatureInventoryRow(item) }
        }
        Text("Apple Watch 최초 설정은 iPhone에서 해야 합니다. WatchLink 앱 설치 뒤에는 Galaxy와 워치가 BLE로 통신합니다. 백그라운드와 인터넷 경로는 운영체제·서버 조건의 영향을 받습니다.",
            modifier = Modifier.padding(horizontal = 4.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun StatusSummary(modifier: Modifier, label: String, count: Int, color: Color) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.09f)).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.size(7.dp).clip(CircleShape).background(color))
        Column {
            Text(count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun FeatureInventoryRow(item: FeatureInventoryItem) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val (label, color) = when (item.status) {
        "IMPLEMENTED_UNVERIFIED" -> "구현 · 미검증" to Color(0xFF34C759)
        "PARTIAL" -> "부분 구현" to Color(0xFFFF9F0A)
        "NOT_IMPLEMENTED" -> "미구현" to Color(0xFFFF453A)
        "OS_BLOCKED" -> "시스템 제한" to Color(0xFF8E8E93)
        "RESEARCH" -> "조사 중" to Color(0xFF5E5CE6)
        else -> "미검증" to Color(0xFF8E8E93)
    }
    GroupCard {
        Row(Modifier.fillMaxWidth().clickable { expanded = !expanded }.padding(vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(8.dp).clip(CircleShape).background(color))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(item.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(item.id, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
            Text(if (expanded) "⌃" else "⌄", modifier = Modifier.padding(start = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically(tween(180)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(120))) {
            Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                InventoryDetail("구현 경로", item.scope)
                InventoryDetail("필요 조건", item.requirements)
                InventoryDetail("제한·대안", item.limitation)
                InventoryDetail("검증 상태", item.evidence)
            }
        }
    }
}

@Composable
private fun InventoryDetail(title: String, body: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold)
        Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    endpoints: List<CallEndpointSnapshot>,
    onAssociate: () -> Unit,
    onDisassociate: () -> Unit,
) {
    var callActionStatus by remember { mutableStateOf("") }
    var hasCallLogPermission by remember(activity) {
        mutableStateOf(activity.checkSelfPermission(Manifest.permission.READ_CALL_LOG) == PackageManager.PERMISSION_GRANTED)
    }
    var recentCalls by remember { mutableStateOf(emptyList<RecentCall>()) }
    var callHistoryStatus by remember { mutableStateOf("최근 7일 통화 기록은 선택할 때만 읽습니다.") }
    var hasPhoneStatePermission by remember(activity) {
        mutableStateOf(activity.checkSelfPermission(Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED)
    }
    var callAccounts by remember { mutableStateOf(emptyList<CallAccountOption>()) }
    var selectedCallAccount by remember { mutableStateOf(PhoneAccountSelection.selectedKey(activity)) }
    val connected by LinkRuntime.state.collectAsState()
    val callHistoryScope = rememberCoroutineScope()
    fun refreshCallHistory() {
        if (!hasCallLogPermission) return
        callHistoryScope.launch {
            val result = runCatching {
                withContext(Dispatchers.IO) { CallHistoryFeature.read(activity) }
            }
            result.onSuccess {
                recentCalls = it
                callHistoryStatus = if (it.isEmpty()) "최근 7일 통화 기록이 없습니다." else "최근 7일 · ${it.size}건 · Galaxy에만 표시"
            }.onFailure {
                callHistoryStatus = "통화 기록을 읽지 못했습니다. 권한을 다시 확인하세요."
            }
        }
    }
    val callHistoryPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasCallLogPermission = granted
        callHistoryStatus = if (granted) "권한 허용됨 · 최근 통화 확인 중" else "권한을 허용하지 않아 최근 통화를 표시하지 않습니다."
        if (granted) refreshCallHistory()
    }
    fun refreshCallAccounts() {
        if (!hasPhoneStatePermission) return
        callAccounts = PhoneAccountSelection.available(activity)
        selectedCallAccount = PhoneAccountSelection.selectedKey(activity)
    }
    val phoneStatePermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPhoneStatePermission = granted
        if (granted) refreshCallAccounts()
    }
    LaunchedEffect(hasPhoneStatePermission) {
        if (hasPhoneStatePermission) refreshCallAccounts()
    }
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
        DetailRow("동반 기기", if (hasAssociation) "연결된 워치와 일치" else "연결된 워치 등록 없음", if (hasAssociation) "✓" else "○")
        InsetDivider()
        DetailRow("Telecom 권한", if (hasPermission) "허용됨 · 통화 검증 전" else "권한 대기", if (hasPermission) "✓" else "○")
        Spacer(Modifier.height(14.dp))
        Button(onClick = onAssociate, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(17.dp),
            enabled = !hasAssociation) {
            Text(if (hasAssociation) "연결된 워치 등록됨" else "연결된 워치만 등록")
        }
        if (hasAssociation) {
            TextButton(onClick = onDisassociate, modifier = Modifier.align(Alignment.End)) { Text("연결된 워치 등록 해제") }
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
                if (endpoints.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("사용 가능한 Galaxy 출력", style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        endpoints.forEach { endpoint ->
                            val select: (Boolean) -> Unit = { requested ->
                                if (requested) callActionStatus = CallBridge.active?.setAudioEndpoint(endpoint.id)
                                    ?: "Telecom 통화 연결을 사용할 수 없습니다."
                            }
                            FilterChip(
                                selected = endpoint.current,
                                onClick = { select(true) },
                                label = { Text(endpoint.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                enabled = actionEnabled,
                            )
                        }
                    }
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
    GroupCard {
        SectionLabel("최근 통화 · 최근 7일")
        Text("통화 기록은 이 기기에서만 표시합니다. 워치로 보낼 때는 아래 버튼을 직접 눌러 최대 10건을 공유합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        if (hasCallLogPermission) {
            OutlinedButton(onClick = { refreshCallHistory() }, modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(15.dp)) { Text("통화 기록 새로고침") }
            if (recentCalls.isNotEmpty()) {
                Button(
                    onClick = {
                        LinkRuntime.send("call_history_snapshot", CallHistoryFeature.toPayload(recentCalls))
                        callHistoryStatus = "최근 통화 ${recentCalls.size}건을 워치로 보냈습니다."
                    },
                    enabled = connected.paired,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp),
                ) { Text("최근 통화를 워치로 공유") }
                recentCalls.take(5).forEach { call ->
                    InsetDivider()
                    DetailRow(
                        call.name.ifBlank { call.number },
                        "${call.type} · ${DateTimeFormatter.ofPattern("M/d HH:mm").format(java.time.Instant.ofEpochMilli(call.dateMs).atZone(java.time.ZoneId.systemDefault()))}",
                        if (call.type == "부재중") "!" else "↗",
                    )
                }
            }
        } else {
            Button(onClick = { callHistoryPermissionLauncher.launch(Manifest.permission.READ_CALL_LOG) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                Text("최근 통화 권한 선택")
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(callHistoryStatus, style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    GroupCard {
        SectionLabel("발신 SIM 선택")
        Text("선택한 Galaxy 전화 계정을 워치 발신 요청의 다이얼러에 전달합니다. 전화를 거는 마지막 동작은 Galaxy 사용자가 합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(9.dp))
        if (!hasPhoneStatePermission) {
            OutlinedButton(onClick = { phoneStatePermissionLauncher.launch(Manifest.permission.READ_PHONE_STATE) },
                modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                Text("SIM 목록 권한 선택")
            }
        } else if (callAccounts.isEmpty()) {
            Text("현재 선택 가능한 통신사 전화 계정을 찾지 못했습니다. Galaxy 전화 앱에서 SIM을 선택할 수 있습니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        } else {
            callAccounts.forEach { account ->
                val isSelected = selectedCallAccount == account.key
                if (isSelected) {
                    Button(onClick = { }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                        Text("${account.label} · 선택됨")
                    }
                } else {
                    OutlinedButton(
                        onClick = {
                            PhoneAccountSelection.save(activity, account.key)
                            selectedCallAccount = account.key
                        },
                        modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp),
                    ) { Text(account.label) }
                }
            }
            OutlinedButton(onClick = {
                PhoneAccountSelection.save(activity, null)
                selectedCallAccount = null
            }, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
                Text("다이얼러 기본값 사용")
            }
        }
        Spacer(Modifier.height(5.dp))
        Text("SIM 이름과 선택값은 Galaxy 안에만 저장합니다. Android나 통신사가 계정 extra를 무시하면 기본 다이얼러 선택이 적용됩니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    exportStatus: String,
    onExportHistory: () -> Unit,
    exerciseRoutePermissionStatus: String,
    onExerciseRoutePermissions: () -> Unit,
) {
    val available = HealthConnectClient.getSdkStatus(activity) == HealthConnectClient.SDK_AVAILABLE
    val linkState by LinkRuntime.state.collectAsState()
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
        if (linkState.watchWorkoutUpdatedAt != null) {
            Spacer(Modifier.height(8.dp))
            HealthMetric("워치 실시간 심박", linkState.watchWorkoutHeartRateBpm?.let { "$it bpm" } ?: "—", Modifier.fillMaxWidth())
            Text(
                buildString {
                    append(linkState.watchWorkoutActivity.ifBlank { "워치 운동" })
                    append(" · ")
                    append(when {
                        linkState.watchWorkoutActive && linkState.watchWorkoutPaused -> "일시 정지"
                        linkState.watchWorkoutActive -> "운동 중"
                        else -> "마지막 세션 종료"
                    })
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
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
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onExerciseRoutePermissions, enabled = available && !busy,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(17.dp)) {
            Text("운동 경로 쓰기 권한")
        }
        Text(exerciseRoutePermissionStatus,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        OutlinedButton(onClick = onExportHistory, enabled = available && !busy,
            modifier = Modifier.fillMaxWidth().height(50.dp), shape = RoundedCornerShape(17.dp)) {
            Text("최근 30일 기록 CSV 내보내기")
        }
        Text("허용한 Health Connect 기록만 내보냅니다. 파일은 저장 위치를 직접 선택하며 WatchLink 서버로 전송하지 않습니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (exportStatus.isNotBlank()) {
            Text(exportStatus, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
    onDeleteLocalData: () -> Unit,
    localDataEraseStatus: String,
    watchBatteryLowThreshold: Int,
    onWatchBatteryLowThresholdChange: (Int) -> Unit,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    onNavigate: (MainTab) -> Unit,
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
        SectionLabel("화면 스타일")
        Text("WatchLink 색상 모드", Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("system" to "기기", "light" to "라이트", "dark" to "다크").forEach { (value, label) ->
                val selected = themeMode == value
                if (selected) {
                    Button(onClick = { onThemeModeChange(value) }, modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp), shape = CircleShape) { Text(label, maxLines = 1) }
                } else {
                    OutlinedButton(onClick = { onThemeModeChange(value) }, modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp), shape = CircleShape) { Text(label, maxLines = 1) }
                }
            }
        }
    }
    GroupCard {
        SectionLabel("WatchLink 기능")
        listOf(
            HomeRoute("외형과 페이스 미리보기", "", MainTab.Appearance),
            HomeRoute("전체 기능 목록", "", MainTab.Gallery),
            HomeRoute("호환성과 제한 사항", "", MainTab.Discover),
        ).forEachIndexed { index, route ->
            if (index > 0) InsetDivider()
            HomeRouteRow(route) { onNavigate(route.tab) }
        }
    }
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
    var thresholdPreview by remember(watchBatteryLowThreshold) { mutableIntStateOf(watchBatteryLowThreshold) }
    GroupCard {
        SectionLabel("워치 배터리 알림")
        Text("${thresholdPreview}% 이하", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text("워치 배터리가 이 값 이하이고 충전 중이 아닐 때 Galaxy 알림을 한 번 표시합니다. 충전하거나 ${WatchBatteryAlertPolicy.resetThreshold(thresholdPreview)}%까지 회복하면 다음 경고를 준비합니다.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        WatchLinkGlassSlider(
            value = (thresholdPreview - 5) / 25f,
            onValueChange = { progress -> thresholdPreview = (5 + progress * 25).roundToInt() },
            onValueChangeFinished = { onWatchBatteryLowThresholdChange(thresholdPreview) },
            description = "워치 배터리 경고 임계값 ${thresholdPreview}%",
            leadingGlyph = "▰",
        )
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text("5%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("30%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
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
        DetailRow("Galaxy 배터리", state.galaxyBattery?.let {
            "$it%${if (state.galaxyCharging == true) " · 충전 중" else ""}"
        } ?: "—", "▰")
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
        Spacer(Modifier.height(10.dp))
        OutlinedButton(onClick = onDeleteLocalData, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(17.dp)) {
            Text("WatchLink 로컬 데이터 삭제", color = MaterialTheme.colorScheme.error)
        }
        if (localDataEraseStatus.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text(localDataEraseStatus, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(6.dp))
            OutlinedButton(
                onClick = {
                    val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        android.net.Uri.parse("package:${activity.packageName}"))
                    activity.startActivity(intent)
                },
                modifier = Modifier.fillMaxWidth().height(44.dp), shape = RoundedCornerShape(15.dp),
            ) { Text("Android 앱 권한 관리") }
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
    val shape = RoundedCornerShape(28.dp)
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Column(
            modifier.fillMaxWidth()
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
            MainTab.Appearance, MainTab.FacePreview -> {
                val left = this.size.width * .23f
                val top = this.size.height * .11f
                val width = this.size.width * .54f
                val height = this.size.height * .78f
                drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
                    androidx.compose.ui.geometry.Size(width, height),
                    androidx.compose.ui.geometry.CornerRadius(this.size.width * .15f), style = Stroke(line))
                drawLine(color, androidx.compose.ui.geometry.Offset(left + width * .25f, top + height * .84f),
                    androidx.compose.ui.geometry.Offset(left + width * .75f, top + height * .84f), line, cap = StrokeCap.Round)
            }
            MainTab.Music -> {
                path.moveTo(this.size.width * .40f, this.size.height * .68f)
                path.lineTo(this.size.width * .40f, this.size.height * .22f)
                path.lineTo(this.size.width * .77f, this.size.height * .15f)
                path.lineTo(this.size.width * .77f, this.size.height * .61f)
                drawPath(path, color, style = Stroke(line, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
                drawOval(color, androidx.compose.ui.geometry.Offset(this.size.width * .17f, this.size.height * .63f),
                    androidx.compose.ui.geometry.Size(this.size.width * .28f, this.size.height * .20f))
                drawOval(color, androidx.compose.ui.geometry.Offset(this.size.width * .55f, this.size.height * .55f),
                    androidx.compose.ui.geometry.Size(this.size.width * .28f, this.size.height * .20f))
            }
            MainTab.Find -> {
                val center = androidx.compose.ui.geometry.Offset(this.size.width * .5f, this.size.height * .5f)
                drawCircle(color, this.size.width * .13f, center)
                drawCircle(color, this.size.width * .27f, center, style = Stroke(line))
                drawCircle(color, this.size.width * .42f, center, style = Stroke(line))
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
    WatchLinkToggle(title, subtitle, checked, onCheckedChange = onCheckedChange)
}

@Composable
private fun InsetDivider() {
    HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.10f))
}

@Suppress("DEPRECATION")
private fun hasAssociationForActivePeer(manager: CompanionDeviceManager, activePeerAddress: String?): Boolean {
    return CompanionBindingPolicy.isActivePeerAssociated(manager, activePeerAddress)
}

@Suppress("DEPRECATION")
private fun disassociateActivePeer(manager: CompanionDeviceManager, peerAddress: String): Int = runCatching {
    if (Build.VERSION.SDK_INT >= 33) {
        val matching = manager.myAssociations.filter { it.deviceMacAddress?.toString().equals(peerAddress, true) }
        matching.forEach { manager.disassociate(it.id) }
        matching.size
    } else {
        val matching = manager.associations.filter { it.equals(peerAddress, true) }
        matching.forEach(manager::disassociate)
        matching.size
    }
}.getOrDefault(0)
