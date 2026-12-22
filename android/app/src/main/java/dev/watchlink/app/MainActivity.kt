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
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.telecom.TelecomManager
import android.widget.Toast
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
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.*
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.core.app.NotificationManagerCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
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
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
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
        WindowCompat.setDecorFitsSystemWindows(window, false)
        LinkRuntime.configure(applicationContext)
        setContent { WatchLinkScreen(this) }
    }

    override fun onResume() {
        super.onResume()
        LinkRuntime.refreshGalaxyInternet(applicationContext)
    }

    fun command(action: String) {
        val intent = Intent(this, BleLinkService::class.java).setAction(action)
        if (action == BleLinkService.ACTION_START) startForegroundService(intent) else startService(intent)
    }

    fun sendRelaySetupToWatch(config: RelayAppConfig, watchToken: String) {
        command(BleLinkService.ACTION_START)
        val intent = Intent(this, BleLinkService::class.java)
            .setAction(BleLinkService.ACTION_RELAY_SETUP_WATCH)
            .putExtra("base_url", config.baseUrl)
            .putExtra("pair_id", config.pairId)
            .putExtra("galaxy_device_id", config.localDeviceId)
            .putExtra("watch_device_id", config.remoteDeviceId)
            .putExtra("watch_token", watchToken)
        startService(intent)
    }
}

private enum class MainTab(val label: String) {
    Link("워치"), Appearance("외형"), FacePreview("페이스"),
    Notifications("알림"), Calls("전화"), Health("건강"), Settings("설정"),
    Calendar("캘린더"), Weather("날씨"), Contacts("연락처"), Camera("카메라"),
    Music("음악"), Find("기기 찾기"), Gallery("기능"), Discover("기능 상태"),
    Tutorial("사용 방법"), Setup("워치 연결"), Help("도움말"), Troubleshooting("문제 해결")
}

private data class HomeRoute(val title: String, val detail: String, val tab: MainTab)

private fun bluetoothPermissionsGranted(activity: MainActivity, snapshot: Int): Boolean {
    @Suppress("UNUSED_VARIABLE") val refresh = snapshot
    return activity.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
        activity.checkSelfPermission(Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
}

private fun bluetoothEnabled(activity: MainActivity, snapshot: Int): Boolean {
    @Suppress("UNUSED_VARIABLE") val refresh = snapshot
    if (!bluetoothPermissionsGranted(activity, snapshot)) return false
    return runCatching { activity.getSystemService(BluetoothManager::class.java)?.adapter?.isEnabled == true }.getOrDefault(false)
}

private fun postNotificationsGranted(activity: MainActivity, snapshot: Int): Boolean {
    @Suppress("UNUSED_VARIABLE") val refresh = snapshot
    return Build.VERSION.SDK_INT < 33 ||
        activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
}

private data class AppUpdateUiState(
    val checking: Boolean = false,
    val downloading: Boolean = false,
    val progress: Int = 0,
    val status: String = "앱을 열 때 새 버전을 확인합니다.",
    val release: AppUpdateRelease? = null,
    val downloadedApk: java.io.File? = null,
)

private data class WatchFaceDocument(val uri: Uri, val name: String, val sizeBytes: Long?)

@Composable
private fun WatchLinkScreen(activity: MainActivity) {
    val state by LinkRuntime.state.collectAsState()
    val galaxyInternet by LinkRuntime.galaxyInternet.collectAsState()
    val observed by LinkRuntime.observedPackages.collectAsState()
    val activeCalls by LinkRuntime.activeCalls.collectAsState()
    val callEndpoints by LinkRuntime.callEndpoints.collectAsState()
    val prefs = remember { activity.getSharedPreferences("watchlink_settings", Context.MODE_PRIVATE) }
    var allowed by remember { mutableStateOf(prefs.getStringSet("allowed_packages", emptySet()).orEmpty().toSet()) }
    var routeNames by rememberSaveable {
        val firstRoute = if (prefs.getInt("seen_tutorial_version", 0) < 11) MainTab.Tutorial else MainTab.Link
        mutableStateOf(listOf(firstRoute.name))
    }
    val routeStateHolder = rememberSaveableStateHolder()
    var navigatingBack by rememberSaveable { mutableStateOf(false) }
    val tab = MainTab.entries.firstOrNull { it.name == routeNames.lastOrNull() } ?: MainTab.Link
    fun navigateTo(destination: MainTab) {
        if (routeNames.lastOrNull() == destination.name) return
        if (destination == MainTab.Tutorial) routeStateHolder.removeState(destination.name)
        navigatingBack = false
        routeNames = routeNames + destination.name
    }
    fun returnHome() { navigatingBack = true; routeNames = listOf(MainTab.Link.name) }
    fun selectPrimaryTab(destination: MainTab) {
        if (destination !in setOf(MainTab.Link, MainTab.Gallery, MainTab.Discover)) return
        navigatingBack = false
        routeNames = listOf(destination.name)
    }
    val isPrimaryTab = tab == MainTab.Link || tab == MainTab.Gallery || tab == MainTab.Discover
    fun goBack() {
        navigatingBack = true
        routeNames = when {
            routeNames.size > 1 -> routeNames.dropLast(1)
            tab != MainTab.Link -> listOf(MainTab.Link.name)
            else -> routeNames
        }
    }
    var themeMode by remember { mutableStateOf(prefs.getString("appearance_mode", "system") ?: "system") }
    var designMode by remember {
        mutableStateOf(if (prefs.getString("design_mode", "ios") == "android") WatchLinkDesignMode.Android else WatchLinkDesignMode.Ios)
    }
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
    var pendingWatchFace by remember { mutableStateOf<WatchFaceDocument?>(null) }
    var watchFaceTransferRunning by remember { mutableStateOf(false) }
    var watchFaceTransferJob by remember { mutableStateOf<Job?>(null) }
    var watchFaceTransferStatus by remember { mutableStateOf("") }
    var watchFaceTransferProgress by remember { mutableIntStateOf(0) }
    var watchFaceTransferTotal by remember { mutableIntStateOf(0) }
    var permissionSnapshot by remember { mutableIntStateOf(0) }
    DisposableEffect(activity) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) permissionSnapshot++
        }
        activity.lifecycle.addObserver(observer)
        onDispose { activity.lifecycle.removeObserver(observer) }
    }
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
    val watchFacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            watchFaceTransferStatus = "페이스 파일 선택을 취소했습니다."
        } else {
            val metadata = runCatching {
                activity.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (!cursor.moveToFirst()) null else {
                            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                            val name = if (nameIndex >= 0) cursor.getString(nameIndex) else null
                            val size = if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) cursor.getLong(sizeIndex) else null
                            name to size
                        }
                    }
            }.getOrNull()
            val name = metadata?.first?.takeIf { it.isNotBlank() }
                ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')
                ?: "Apple-Face.watchface"
            val size = metadata?.second
            if (!name.lowercase().endsWith(".watchface")) {
                watchFaceTransferStatus = "Apple Watch 페이스 파일(.watchface)을 선택해 주세요."
            } else if (size != null && size !in 1..WatchFaceTransferPolicy.MAX_FILE_BYTES.toLong()) {
                watchFaceTransferStatus = "페이스 파일은 10 MB 이하여야 합니다."
            } else if (!state.paired) {
                watchFaceTransferStatus = "Galaxy와 Apple Watch 앱을 페어링한 뒤 다시 시도해 주세요."
            } else if (!LinkRuntime.peerSupports("watch_face_import_v1")) {
                watchFaceTransferStatus = "워치 앱에 페이스 가져오기 기능이 없습니다. 워치 앱을 같은 V8 버전으로 업데이트해 주세요."
            } else {
                pendingWatchFace = WatchFaceDocument(uri, name, size)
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
    val nearbyPermissions = remember {
        arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        permissionSnapshot++
        val accepted = listOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
            .all { permission -> result[permission] == true || activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED }
        if (!accepted) {
            Toast.makeText(activity, "워치 연결에 필요한 Bluetooth 권한이 없어 WatchLink를 종료합니다.", Toast.LENGTH_LONG).show()
            activity.finish()
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionSnapshot++
    }
    val nearbyPermissionsGranted = bluetoothPermissionsGranted(activity, permissionSnapshot)
    LaunchedEffect(tab, nearbyPermissionsGranted) {
        if (tab != MainTab.Tutorial && !nearbyPermissionsGranted) {
            permissionLauncher.launch(nearbyPermissions)
        }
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
                        status = AppUpdateManager.currentVersionStatus(result.installedVersion, result.latestVersion),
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
    val motionEnabled = android.animation.ValueAnimator.areAnimatorsEnabled()
    BackHandler(enabled = tab != MainTab.Link) { goBack() }
    SideEffect {
        WindowCompat.getInsetsController(activity.window, activity.window.decorView).apply {
            isAppearanceLightStatusBars = !useDark
            isAppearanceLightNavigationBars = !useDark
        }
    }

    val appColors = when {
        designMode == WatchLinkDesignMode.Android && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useDark ->
            dynamicDarkColorScheme(activity)
        designMode == WatchLinkDesignMode.Android && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            dynamicLightColorScheme(activity)
        useDark -> DarkColors
        else -> LightColors
    }
    MaterialTheme(colorScheme = appColors) {
        val colors = MaterialTheme.colorScheme
        val pageBackdrop = rememberLayerBackdrop()
        Box(Modifier.fillMaxSize().background(colors.background)) {
            CompositionLocalProvider(
                LocalContentColor provides colors.onBackground,
                LocalWatchLinkDesignMode provides designMode,
            ) {
                Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing)
                    .imePadding()
                    .widthIn(max = 640.dp)
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .align(Alignment.TopCenter)
                    .padding(horizontal = WatchLinkDesignTokens.ScreenHorizontalPadding)) {
                    Box(Modifier.fillMaxWidth().height(WatchLinkDesignTokens.HeaderHeight)) {
                        Box(Modifier.matchParentSize().background(colors.surface.copy(alpha = 0.56f)).layerBackdrop(pageBackdrop))
                        MainScreenHeader(
                            tab = tab,
                            title = when (tab) {
                                MainTab.Link -> watchAlias.ifBlank {
                                    if (state.transportPhase == GattTransportPhase.READY) state.watchDeviceName.ifBlank { "워치" }
                                    else "워치"
                                }
                                else -> tab.label
                            },
                            backdrop = pageBackdrop,
                            isPrimaryTab = isPrimaryTab,
                            onSettings = { navigateTo(MainTab.Settings) },
                            onBack = ::goBack,
                            modifier = Modifier.fillMaxWidth().height(WatchLinkDesignTokens.HeaderHeight),
                        )
                    }
                    Column(
                        Modifier.weight(1f).fillMaxWidth()
                            .padding(bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        AnimatedContent(
                            targetState = tab,
                            transitionSpec = {
                                val duration = if (motionEnabled) 280 else 0
                                val incomingOffset: (Int) -> Int = { fullWidth ->
                                    if (!motionEnabled) 0 else if (navigatingBack) -fullWidth / 24 else fullWidth / 12
                                }
                                val outgoingOffset: (Int) -> Int = { fullWidth ->
                                    if (!motionEnabled) 0 else if (navigatingBack) fullWidth / 12 else -fullWidth / 24
                                }
                                (fadeIn(tween(if (motionEnabled) 210 else 0)) + slideInHorizontally(tween(duration), initialOffsetX = incomingOffset)) togetherWith
                                    (fadeOut(tween(if (motionEnabled) 180 else 0)) + slideOutHorizontally(tween(duration), targetOffsetX = outgoingOffset))
                            },
                            label = "watchlink-page-transition",
                        ) { destination ->
                            routeStateHolder.SaveableStateProvider(destination.name) {
                              Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()),
                                  verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        when (destination) {
                        MainTab.Link -> LinkPage(
                            state = state,
                            faceBitmap = faceBitmap,
                            faceCrop = faceCrop,
                            bluetoothPermissionsGranted = nearbyPermissionsGranted,
                            bluetoothEnabled = bluetoothEnabled(activity, permissionSnapshot),
                            onOpenBluetoothSettings = { activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                            onStart = {
                                if (!nearbyPermissionsGranted)
                                    permissionLauncher.launch(nearbyPermissions)
                                else activity.command(BleLinkService.ACTION_START)
                            },
                            onStop = { activity.command(BleLinkService.ACTION_STOP) },
                            onConfirm = { activity.command(BleLinkService.ACTION_CONFIRM) },
                            onFindWatch = { LinkRuntime.send("find_watch", ttlMs = 10_000) },
                            onNavigate = ::navigateTo,
                        )
                        MainTab.Notifications -> NotificationPage(
                            activity = activity,
                            observed = observed,
                            allowed = allowed,
                            connected = state.paired,
                            appNotificationsAllowed = postNotificationsGranted(activity, permissionSnapshot),
                            onRequestAppNotifications = {
                                if (Build.VERSION.SDK_INT >= 33 && !postNotificationsGranted(activity, permissionSnapshot))
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            },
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
                                if (Build.VERSION.SDK_INT < 33) {
                                    associationMessage = "Watch 프로필 동반 기기 등록에는 Android 13 이상이 필요합니다."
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
                                            @androidx.annotation.RequiresApi(33)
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
                            designMode = designMode,
                            onDesignModeChange = { value ->
                                designMode = value
                                prefs.edit().putString("design_mode", if (value == WatchLinkDesignMode.Android) "android" else "ios").apply()
                            },
                            onNavigate = ::navigateTo,
                            diagnosticExportStatus = diagnosticExportStatus,
                            onExportDiagnostics = { diagnosticLauncher.launch("WatchLink-diagnostics.txt") },
                        )
                        MainTab.Gallery -> FeatureGalleryPage(
                            onNavigate = ::navigateTo,
                        )
                        MainTab.Discover -> DiscoverPage(
                            activity = activity,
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
                        MainTab.FacePreview -> FacePreviewPage(
                            faceBitmap, faceCrop, state,
                            transferStatus = watchFaceTransferStatus,
                            transferRunning = watchFaceTransferRunning,
                            transferProgress = watchFaceTransferProgress,
                            transferTotal = watchFaceTransferTotal,
                            onImportWatchFace = { watchFacePicker.launch(arrayOf("*/*")) },
                        )
                        MainTab.Music -> MusicPage(activity)
                        MainTab.Find -> FindDevicesPage(
                            connected = state.paired,
                            onFindWatch = { LinkRuntime.send("find_watch", ttlMs = 10_000) },
                            onFindPhone = { DailyControls(activity).findPhone() },
                        )
                        MainTab.Tutorial -> WatchLinkTutorialPage(
                            initialPage = prefs.getInt("tutorial_page_v11", 0).coerceIn(0, tutorialSlides.lastIndex),
                            onPageChanged = { prefs.edit().putInt("tutorial_page_v11", it).apply() },
                            onSkip = {
                                prefs.edit().putInt("seen_tutorial_version", 11).apply()
                                returnHome()
                            },
                            onStartSetup = {
                                prefs.edit().putInt("seen_tutorial_version", 11).apply()
                                navigateTo(MainTab.Setup)
                            },
                        )
                        MainTab.Setup -> SetupWizardPage(
                            state = state,
                            galaxyInternet = galaxyInternet,
                            bluetoothPermissionsGranted = nearbyPermissionsGranted,
                            bluetoothEnabled = bluetoothEnabled(activity, permissionSnapshot),
                            onRequestBluetoothPermissions = { permissionLauncher.launch(nearbyPermissions) },
                            onStart = {
                                activity.command(BleLinkService.ACTION_START)
                            },
                            onStop = { activity.command(BleLinkService.ACTION_STOP) },
                            onConfirm = { activity.command(BleLinkService.ACTION_CONFIRM) },
                            onOpenBluetoothSettings = { activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                            onFindWatch = { LinkRuntime.send("find_watch", ttlMs = 10_000) },
                            onRequestHotspot = {
                                GalaxyOnlyConnectivity.requestWifiHotspot(activity) { result, detail ->
                                    LinkRuntime.reportHotspotRequest(activity.applicationContext, result, detail)
                                    if (result != HotspotRequestResult.STARTED) GalaxyOnlyConnectivity.openHotspotSettings(activity)
                                }
                            },
                            onOpenHotspotSettings = { GalaxyOnlyConnectivity.openHotspotSettings(activity) },
                            onRefreshNetwork = { LinkRuntime.refreshGalaxyInternet(activity.applicationContext) },
                        )
                        MainTab.Help -> WatchLinkHelpPage(
                            onOpenTutorial = { navigateTo(MainTab.Tutorial) },
                            onOpenSetup = { navigateTo(MainTab.Setup) },
                            onOpenTroubleshooting = { navigateTo(MainTab.Troubleshooting) },
                            onNavigate = ::navigateTo,
                        )
                        MainTab.Troubleshooting -> WatchLinkTroubleshootingPage(
                            state = state,
                            galaxyInternet = galaxyInternet,
                            bluetoothPermissionsGranted = nearbyPermissionsGranted,
                            bluetoothEnabled = bluetoothEnabled(activity, permissionSnapshot),
                            notificationAccessGranted = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName),
                            onOpenBluetoothSettings = { activity.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) },
                            onOpenNotifications = { navigateTo(MainTab.Notifications) },
                            onOpenSetup = { navigateTo(MainTab.Setup) },
                            onOpenSettings = { navigateTo(MainTab.Settings) },
                            onRestartLink = {
                                if (nearbyPermissionsGranted) activity.command(BleLinkService.ACTION_START)
                                else permissionLauncher.launch(nearbyPermissions)
                            },
                            onRefreshNetwork = { LinkRuntime.refreshGalaxyInternet(activity.applicationContext) },
                        )
                        }
                            }
                        }
                }
                }
                if (isPrimaryTab) {
                    WatchLinkTabBar(selected = tab, onSelect = ::selectPrimaryTab)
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
        pendingWatchFace?.let { document ->
            AlertDialog(
                onDismissRequest = { if (!watchFaceTransferRunning) pendingWatchFace = null },
                title = { Text("Apple Watch로 페이스 전송") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(document.name, style = MaterialTheme.typography.titleSmall)
                        Text("파일을 암호화된 BLE로 워치에 전송합니다. 워치 화면에서 Apple의 가져오기 승인을 한 번 더 눌러야 합니다. 최대 10 MB입니다.")
                        if (watchFaceTransferRunning) {
                            LinearProgressIndicator(
                                progress = { if (watchFaceTransferTotal > 0) watchFaceTransferProgress.toFloat() / watchFaceTransferTotal else 0f },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        if (watchFaceTransferStatus.isNotBlank()) Text(watchFaceTransferStatus, style = MaterialTheme.typography.bodySmall)
                    }
                },
                confirmButton = {
                    TextButton(enabled = !watchFaceTransferRunning, onClick = {
                        val selected = pendingWatchFace ?: return@TextButton
                        watchFaceTransferRunning = true
                        watchFaceTransferStatus = "선택한 파일을 검사합니다."
                        watchFaceTransferJob = scope.launch(Dispatchers.IO) {
                            try {
                                val result =
                                WatchFaceTransfer.send(activity, selected.uri, selected.name) { sent, total, message ->
                                    activity.runOnUiThread {
                                        watchFaceTransferProgress = sent
                                        watchFaceTransferTotal = total
                                        watchFaceTransferStatus = message
                                    }
                                }
                                withContext(Dispatchers.Main) {
                                    watchFaceTransferStatus = result
                                    pendingWatchFace = null
                                }
                            } catch (cancelled: CancellationException) {
                                withContext(NonCancellable + Dispatchers.Main) {
                                    watchFaceTransferStatus = "워치에 전송 취소 요청을 보냈습니다."
                                    pendingWatchFace = null
                                }
                            } catch (error: Exception) {
                                withContext(Dispatchers.Main) {
                                    watchFaceTransferStatus = error.message ?: "워치로 페이스를 보내지 못했습니다."
                                }
                            } finally {
                                withContext(NonCancellable + Dispatchers.Main) {
                                    watchFaceTransferRunning = false
                                    watchFaceTransferJob = null
                                }
                            }
                        }
                    }) { Text(if (watchFaceTransferRunning) "전송 중…" else "전송") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        if (watchFaceTransferRunning) watchFaceTransferJob?.cancel()
                        else pendingWatchFace = null
                    }) { Text(if (watchFaceTransferRunning) "전송 중단" else "취소") }
                },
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
                        designMode = WatchLinkDesignMode.Ios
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

@Composable
private fun MainScreenHeader(
    tab: MainTab,
    title: String,
    backdrop: com.kyant.backdrop.backdrops.LayerBackdrop,
    isPrimaryTab: Boolean,
    onSettings: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier.fillMaxWidth().height(WatchLinkDesignTokens.HeaderHeight).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (isPrimaryTab) {
            Spacer(Modifier.size(WatchLinkDesignTokens.HeaderButtonSize))
        } else {
            WatchLinkGlassIconButton(backdrop, R.drawable.ic_arrow_back_24, "이전 화면", onBack)
        }
        Box(Modifier.weight(1f).padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 20.sp, letterSpacing = (-0.25).sp),
                fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
        if (isPrimaryTab) {
            WatchLinkGlassIconButton(backdrop, R.drawable.ic_settings_24, "설정", onSettings)
        } else {
            Spacer(Modifier.size(WatchLinkDesignTokens.HeaderButtonSize))
        }
    }
}

@Composable
private fun LinkPage(
    state: LinkState,
    faceBitmap: Bitmap?,
    faceCrop: FaceCrop,
    bluetoothPermissionsGranted: Boolean,
    bluetoothEnabled: Boolean,
    onOpenBluetoothSettings: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onConfirm: () -> Unit,
    onFindWatch: () -> Unit,
    onNavigate: (MainTab) -> Unit,
) {
    val transportPresentation = GattTransportPresentationPolicy.forPhase(state.transportPhase)
    val ready = state.transportPhase == GattTransportPhase.READY
    val statusTitle = when {
        ready -> "연결됨"
        state.sas != null -> "코드를 확인해 주세요"
        !bluetoothPermissionsGranted -> "Bluetooth 권한 필요"
        !bluetoothEnabled -> "Bluetooth를 켜 주세요"
        state.advertising || state.transportPhase == GattTransportPhase.CONNECTING -> "기기를 확인하고 있어요"
        state.transportPhase == GattTransportPhase.RETRY_WAIT -> "연결을 다시 시도 중"
        else -> "워치 연결 준비됨"
    }
    val statusDetail = when {
        ready -> "최근 응답 확인"
        state.sas != null -> "워치 화면의 코드와 비교"
        !bluetoothPermissionsGranted -> "필수 권한을 허용해 주세요"
        !bluetoothEnabled -> "Bluetooth 설정에서 켜 주세요"
        state.advertising || state.transportPhase == GattTransportPhase.CONNECTING -> transportPresentation.label
        state.transportPhase == GattTransportPhase.RETRY_WAIT -> state.lastError ?: "연결 다시 시도"
        else -> "워치에서 WatchLink를 열어 주세요"
    }
    val batteryFresh = BatteryFreshnessPolicy.isFresh(state.watchBatteryUpdatedAt, System.currentTimeMillis())
    val mainAction = when {
        ready -> "워치 찾기"
        state.sas != null -> "코드가 같아요"
        state.advertising || state.transportPhase == GattTransportPhase.CONNECTING -> "연결 대기 중"
        !bluetoothPermissionsGranted -> "Bluetooth 권한 허용"
        !bluetoothEnabled -> "Bluetooth 켜기"
        state.transportPhase == GattTransportPhase.RETRY_WAIT -> "다시 연결"
        else -> "워치 연결하기"
    }
    val mainActionEnabled = !(state.advertising || state.transportPhase == GattTransportPhase.CONNECTING)

    Column(verticalArrangement = Arrangement.spacedBy(WatchLinkDesignTokens.SectionGap)) {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val artHeight = (maxWidth * 0.48f).coerceIn(148.dp, 190.dp)
            WatchArtwork(faceBitmap, faceCrop, Modifier.fillMaxWidth().height(artHeight), showWatchLinkFace = true)
        }
        GroupCard {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                WatchBatteryRing(state.watchBattery, state.watchCharging, state.watchBatteryUpdatedAt, diameter = 46.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(statusTitle, Modifier.testTag("watch-connection-status"),
                        style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(statusDetail, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val batteryLabel = when {
                    state.watchBattery == null -> "배터리 · —"
                    !batteryFresh -> "배터리 · 마지막 확인"
                    state.watchCharging == true -> "배터리 · 충전 중"
                    else -> "배터리 · ${state.watchBattery}%"
                }
                Text(batteryLabel, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (state.lastSeen != null && !ready) {
                    Text("마지막 응답 · ${DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(state.lastSeen).atZone(java.time.ZoneId.systemDefault()))}",
                        style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.height(12.dp))
            if (state.sas != null && !ready) {
                Text(state.sas, Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = 4.sp),
                    fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
            WatchLinkGlassCapsule(
                text = mainAction,
                enabled = mainActionEnabled,
                onClick = when {
                    ready -> onFindWatch
                    state.sas != null -> onConfirm
                    !bluetoothPermissionsGranted -> onStart
                    !bluetoothEnabled -> onOpenBluetoothSettings
                    else -> onStart
                },
                modifier = Modifier.fillMaxWidth(),
            )
            if (state.advertising || state.transportPhase == GattTransportPhase.CONNECTING) {
                TextButton(onClick = onStop, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("연결 취소") }
            }
        }
        HomeGroup(
            title = "자주 쓰는 기능",
            modifier = Modifier.testTag("home-primary-actions"),
        ) {
            HomeActionRow("알림", "", MainTab.Notifications, onNavigate)
            InsetDivider()
            HomeActionRow("건강 기록", "", MainTab.Health, onNavigate)
            InsetDivider()
            HomeActionRow("전화", "", MainTab.Calls, onNavigate)
            InsetDivider()
            HomeActionRow("외형과 페이스", "", MainTab.Appearance, onNavigate)
        }
    }
}

@Composable
private fun HomeGroup(
    title: String,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        SectionLabel(title)
        GroupCard(content = content)
    }
}

@Composable
private fun HomeActionRow(title: String, detail: String, tab: MainTab, onNavigate: (MainTab) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = WatchLinkDesignTokens.GroupRowMinimumHeight)
            .clickable { onNavigate(tab) }
            .then(if (tab == MainTab.Tutorial) Modifier.testTag("home-tutorial") else Modifier)
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(WatchLinkDesignTokens.RowTitleToDescriptionGap)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (detail.isNotBlank()) Text(detail, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        NavigationGlyph(tab, MaterialTheme.colorScheme.onSurfaceVariant, 19.dp)
        Text("›", Modifier.padding(start = 8.dp), color = MaterialTheme.colorScheme.outline, fontSize = 22.sp)
    }
}

private data class TutorialSlide(val title: String, val body: String, val tag: String)

private val tutorialSlides = listOf(
    TutorialSlide("워치 상태를 한눈에.", "연결 상태와 확인된 데이터, 다음 작업을 Galaxy에서 살펴봅니다.", "상태 화면 예시"),
    TutorialSlide("처음 설정 뒤 Galaxy에 연결.", "Apple Watch의 초기 설정에는 iPhone이 필요합니다. 설정을 마친 뒤 Galaxy와 Bluetooth 연결을 확인하세요.", "연결 흐름 예시"),
    TutorialSlide("필요한 기능만 선택.", "알림과 건강 기록은 권한을 따로 선택합니다. 실제 연결에서 확인한 기능만 상태에 표시합니다.", "기능 선택 예시"),
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WatchLinkTutorialPage(
    initialPage: Int,
    onPageChanged: (Int) -> Unit,
    onSkip: () -> Unit,
    onStartSetup: () -> Unit,
) {
    val pager = rememberPagerState(initialPage = initialPage.coerceIn(0, tutorialSlides.lastIndex), pageCount = { tutorialSlides.size })
    val animationsEnabled = android.animation.ValueAnimator.areAnimatorsEnabled()
    val scope = rememberCoroutineScope()
    val pageMinHeight = (LocalConfiguration.current.screenHeightDp.dp - 162.dp).coerceAtLeast(560.dp)
    LaunchedEffect(pager.currentPage) { onPageChanged(pager.currentPage) }
    Box(Modifier.fillMaxWidth().heightIn(min = pageMinHeight)) {
      Column(Modifier.fillMaxWidth().align(Alignment.Center), verticalArrangement = Arrangement.spacedBy(WatchLinkDesignTokens.SectionGap)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("ECHO WATCH", style = MaterialTheme.typography.labelMedium,
                    letterSpacing = 1.3.sp, fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary)
                Text("처음 사용하기", style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onSkip) { Text("건너뛰기") }
        }
        HorizontalPager(
            state = pager,
            modifier = Modifier.fillMaxWidth().heightIn(min = 190.dp, max = 228.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) { page ->
            TutorialScene(page = page)
        }
        Row(Modifier.fillMaxWidth().testTag("tutorial-progress"), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            tutorialSlides.indices.forEach { index ->
                val selected = index == pager.currentPage
                Box(
                    Modifier.padding(horizontal = 4.dp).size(if (selected) 9.dp else 7.dp)
                        .clip(CircleShape)
                        .background(if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.46f))
                        .semantics { contentDescription = "${index + 1} / ${tutorialSlides.size}" },
                )
            }
            Spacer(Modifier.width(9.dp))
            Text("${pager.currentPage + 1} / ${tutorialSlides.size}",
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedContent(
            targetState = pager.currentPage,
            transitionSpec = {
                val duration = if (animationsEnabled) 250 else 0
                (fadeIn(tween(duration)) + slideInVertically(tween(duration)) { it / 18 }) togetherWith
                    (fadeOut(tween(duration)) + slideOutVertically(tween(duration)) { -it / 24 })
            },
            label = "tutorial-copy",
        ) { page ->
            Column(Modifier.fillMaxWidth().heightIn(min = 88.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(tutorialSlides[page].title, style = MaterialTheme.typography.headlineSmall.copy(fontSize = 25.sp),
                    fontWeight = FontWeight.SemiBold, lineHeight = 31.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(tutorialSlides[page].body, style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, lineHeight = 22.sp, maxLines = 3,
                    overflow = TextOverflow.Ellipsis)
            }
        }
        if (pager.currentPage == tutorialSlides.lastIndex) {
            WatchLinkGlassCapsule("계속", onStartSetup, enabled = true, modifier = Modifier.fillMaxWidth())
            TextButton(onClick = onSkip, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Text("나중에")
            }
        } else {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage - 1).coerceAtLeast(0)) } },
                    enabled = pager.currentPage > 0,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text("이전") }
                Button(
                    onClick = { scope.launch { pager.animateScrollToPage((pager.currentPage + 1).coerceAtMost(tutorialSlides.lastIndex)) } },
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(18.dp),
                ) { Text("계속") }
            }
        }
      }
    }
}

@Composable
private fun TutorialScene(page: Int) {
    val darkSurface = MaterialTheme.colorScheme.surface
    val edge = MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
    val accent = MaterialTheme.colorScheme.primary
    Box(
        Modifier.fillMaxWidth().height(216.dp)
            .clip(RoundedCornerShape(WatchLinkDesignTokens.GroupCornerRadius))
            .background(Brush.verticalGradient(listOf(darkSurface, MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))))
            .border(1.dp, edge, RoundedCornerShape(WatchLinkDesignTokens.GroupCornerRadius)),
    ) {
        Text("화면 예시", Modifier.align(Alignment.TopStart).padding(16.dp),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        when (page) {
            0 -> Column(
                Modifier.align(Alignment.Center).padding(horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(Modifier.size(70.dp).clip(CircleShape).background(accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                    WatchGlyph(42.dp, accent)
                }
                Text("워치 상태", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text("확인된 값만 표시", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            1 -> Row(
                Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 22.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TutorialDeviceCard(Modifier.weight(1f), "Galaxy", "WatchLink")
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Bluetooth", style = MaterialTheme.typography.labelSmall, color = accent,
                        maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Canvas(Modifier.width(34.dp).height(12.dp)) {
                        val y = size.height / 2f
                        drawLine(accent, androidx.compose.ui.geometry.Offset(0f, y),
                            androidx.compose.ui.geometry.Offset(size.width, y), strokeWidth = 2.dp.toPx())
                        drawCircle(accent, 4.dp.toPx(), androidx.compose.ui.geometry.Offset(size.width / 2f, y))
                    }
                }
                TutorialDeviceCard(Modifier.weight(1f), "Apple Watch", "WatchLink")
            }
            else -> Column(
                Modifier.align(Alignment.Center).fillMaxWidth().padding(horizontal = 16.dp)
                    .clip(RoundedCornerShape(20.dp)).background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 14.dp),
            ) {
                TutorialChoiceRow("알림", "받을 앱 선택", accent)
                HorizontalDivider(color = edge)
                TutorialChoiceRow("건강 기록", "항목별 권한", accent)
                HorizontalDivider(color = edge)
                TutorialChoiceRow("외출 네트워크", "연결 방식 확인", accent)
            }
        }
        Text(tutorialSlides[page].tag, Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun TutorialDeviceCard(modifier: Modifier, title: String, detail: String) {
    Column(
        modifier.clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f), RoundedCornerShape(18.dp))
            .padding(horizontal = 12.dp, vertical = 15.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (title == "Galaxy") PhoneGlyph(25.dp, MaterialTheme.colorScheme.primary) else WatchGlyph(27.dp, MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun PhoneGlyph(size: androidx.compose.ui.unit.Dp, color: Color) {
    Canvas(Modifier.size(size)) {
        val stroke = (this.size.width * 0.085f).coerceAtLeast(1.5f)
        val left = this.size.width * 0.22f
        val top = this.size.height * 0.06f
        val width = this.size.width * 0.56f
        val height = this.size.height * 0.88f
        drawRoundRect(color, androidx.compose.ui.geometry.Offset(left, top),
            androidx.compose.ui.geometry.Size(width, height),
            cornerRadius = androidx.compose.ui.geometry.CornerRadius(this.size.width * 0.12f),
            style = Stroke(stroke))
        drawLine(color, androidx.compose.ui.geometry.Offset(this.size.width * 0.43f, this.size.height * 0.17f),
            androidx.compose.ui.geometry.Offset(this.size.width * 0.57f, this.size.height * 0.17f), stroke, StrokeCap.Round)
        drawCircle(color, stroke * 0.62f, androidx.compose.ui.geometry.Offset(this.size.width * 0.50f, this.size.height * 0.84f))
    }
}

@Composable
private fun TutorialChoiceRow(title: String, detail: String, accent: Color) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1)
            Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Text("선택", style = MaterialTheme.typography.labelSmall, color = accent)
    }
}

@Composable
private fun SetupWizardPage(
    state: LinkState,
    galaxyInternet: GalaxyInternetSnapshot,
    bluetoothPermissionsGranted: Boolean,
    bluetoothEnabled: Boolean,
    onRequestBluetoothPermissions: () -> Unit,
    onStart: () -> Unit,
    onStop: () -> Unit,
    onConfirm: () -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onFindWatch: () -> Unit,
    onRequestHotspot: () -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onRefreshNetwork: () -> Unit,
) {
    var showOutingOptions by rememberSaveable { mutableStateOf(false) }
    val connected = state.transportPhase == GattTransportPhase.READY
    val connecting = state.advertising || state.transportPhase == GattTransportPhase.CONNECTING
    Column(verticalArrangement = Arrangement.spacedBy(WatchLinkDesignTokens.SectionGap)) {
        GroupCard(modifier = Modifier.testTag("watch-connection-setup")) {
            SectionLabel("워치 연결")
            Spacer(Modifier.height(6.dp))
            SetupStatusRow(
                "상태",
                when {
                    connected -> "연결됨"
                    state.sas != null -> "코드 확인"
                    !bluetoothPermissionsGranted -> "권한 필요"
                    !bluetoothEnabled -> "Bluetooth 꺼짐"
                    connecting -> "연결 중"
                    else -> "연결 준비됨"
                },
                positive = connected || (bluetoothPermissionsGranted && bluetoothEnabled),
            )
            if (state.sas != null && !connected) {
                Text("워치 화면의 숫자와 같을 때 승인하세요.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(state.sas, Modifier.fillMaxWidth().padding(vertical = 14.dp),
                    style = MaterialTheme.typography.headlineLarge.copy(letterSpacing = 6.sp),
                    fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                WatchLinkGlassCapsule("코드가 같아요", onConfirm, true, Modifier.fillMaxWidth())
                TextButton(onClick = onStop, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                    Text("취소")
                }
            } else if (!bluetoothPermissionsGranted) {
                Text("워치 연결에 필요한 Bluetooth 권한입니다.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                WatchLinkGlassCapsule("Bluetooth 권한 허용", onRequestBluetoothPermissions, true, Modifier.fillMaxWidth())
            } else if (!bluetoothEnabled) {
                WatchLinkGlassCapsule("Bluetooth 켜기", onOpenBluetoothSettings, true, Modifier.fillMaxWidth())
            } else if (connected) {
                WatchLinkGlassCapsule("워치 찾기", onFindWatch, true, Modifier.fillMaxWidth())
            } else if (connecting) {
                Text(GattTransportPresentationPolicy.forPhase(state.transportPhase).label,
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                TextButton(onClick = onStop, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("연결 취소") }
            } else {
                Text("워치에서 WatchLink를 열어 주세요.", style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
                WatchLinkGlassCapsule("워치 연결하기", onStart, true, Modifier.fillMaxWidth())
            }
            state.lastError?.takeIf { !connected && !connecting }?.let {
                Spacer(Modifier.height(6.dp))
                Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
            }
        }
        GroupCard {
            Row(
                Modifier.fillMaxWidth().clickable { showOutingOptions = !showOutingOptions }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("외출 연결 옵션", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
                Text(if (showOutingOptions) "⌃" else "⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            AnimatedVisibility(showOutingOptions, enter = expandVertically(tween(180)) + fadeIn(tween(160)),
                exit = shrinkVertically(tween(140)) + fadeOut(tween(120))) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SetupStatusRow("Galaxy 인터넷", if (galaxyInternet.validatedInternet) "사용 가능" else "확인 필요",
                        galaxyInternet.validatedInternet)
                    Text("핫스팟은 워치 인터넷 공유용입니다.", style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedButton(onClick = onOpenHotspotSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("핫스팟 설정")
                    }
                    OutlinedButton(onClick = onRequestHotspot, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                        Text("핫스팟 켜기 시도")
                    }
                    TextButton(onClick = onRefreshNetwork, modifier = Modifier.fillMaxWidth()) { Text("인터넷 상태 새로고침") }
                }
            }
        }
    }
}

@Composable
private fun SetupPrimaryButton(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Spacer(Modifier.height(8.dp))
    Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
        shape = RoundedCornerShape(17.dp)) { Text(label) }
}

@Composable
private fun SetupStatusRow(title: String, status: String, positive: Boolean) {
    Row(Modifier.fillMaxWidth().heightIn(min = 46.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(WatchLinkDesignTokens.ControlColumnGap))
        Text(status, Modifier.widthIn(max = 150.dp), style = MaterialTheme.typography.bodySmall,
            color = if (positive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

@Composable
private fun WatchLinkHelpPage(
    onOpenTutorial: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenTroubleshooting: () -> Unit,
    onNavigate: (MainTab) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            Text("WatchLink 사용 방법", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            Text("소개, 실제 연결 단계, 기능별 권한을 필요할 때 다시 확인할 수 있습니다.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            SetupPrimaryButton("3장 사용 안내 다시 보기", onOpenTutorial)
            OutlinedButton(onClick = onOpenSetup, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("연결 설정 열기") }
            OutlinedButton(onClick = onOpenTroubleshooting, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("문제 해결") }
        }
        HomeGroup("기능별 안내") {
            HomeActionRow("알림 설정", "앱 선택, 개인정보, 시험 알림", MainTab.Notifications, onNavigate)
            InsetDivider()
            HomeActionRow("전화 제어", "허용 범위와 연결 등록", MainTab.Calls, onNavigate)
            InsetDivider()
            HomeActionRow("건강 기록", "Health Connect와 기록 출처", MainTab.Health, onNavigate)
            InsetDivider()
            HomeActionRow("외출 네트워크", "핫스팟과 Wi‑Fi 경로", MainTab.Setup, onNavigate)
            InsetDivider()
            HomeActionRow("기능 상태", "83개 기능의 구현 현황", MainTab.Discover, onNavigate)
        }
    }
}

@Composable
private fun WatchLinkTroubleshootingPage(
    state: LinkState,
    galaxyInternet: GalaxyInternetSnapshot,
    bluetoothPermissionsGranted: Boolean,
    bluetoothEnabled: Boolean,
    notificationAccessGranted: Boolean,
    onOpenBluetoothSettings: () -> Unit,
    onOpenNotifications: () -> Unit,
    onOpenSetup: () -> Unit,
    onOpenSettings: () -> Unit,
    onRestartLink: () -> Unit,
    onRefreshNetwork: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        GroupCard {
            Text("현재 확인 결과", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
            SetupStatusRow("Bluetooth 권한", if (bluetoothPermissionsGranted) "허용됨" else "필요", bluetoothPermissionsGranted)
            SetupStatusRow("Bluetooth", if (bluetoothEnabled) "켜짐" else "꺼짐 또는 확인 불가", bluetoothEnabled)
            SetupStatusRow("WatchLink", GattTransportPresentationPolicy.forPhase(state.transportPhase).label,
                state.transportPhase == GattTransportPhase.READY)
            SetupStatusRow("Galaxy 인터넷", if (galaxyInternet.validatedInternet) "사용 가능" else "확인되지 않음", galaxyInternet.validatedInternet)
            SetupStatusRow("알림 접근", if (notificationAccessGranted) "허용됨" else "설정 필요", notificationAccessGranted)
            state.lastError?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
            state.lastResult?.takeIf(String::isNotBlank)?.let { Text(it, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        HomeGroup("시도할 수 있는 조치") {
            HomeActionRow("연결 설정 다시 열기", "권한과 연결 코드를 순서대로 확인", MainTab.Setup) { onOpenSetup() }
            InsetDivider()
            HomeActionRow("알림 접근 설정", "Galaxy 앱별 알림 전달", MainTab.Notifications) { onOpenNotifications() }
            InsetDivider()
            HomeActionRow("고급 설정과 진단", "업데이트, 개인정보, 진단 파일", MainTab.Settings) { onOpenSettings() }
        }
        SetupPrimaryButton("WatchLink 연결 다시 시작", onRestartLink)
        OutlinedButton(onClick = onOpenBluetoothSettings, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
            Text("Bluetooth 설정 열기")
        }
        TextButton(onClick = onRefreshNetwork, modifier = Modifier.fillMaxWidth()) { Text("Galaxy 인터넷 상태 다시 확인") }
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
            Text("모델 정보는 워치 연결 후 표시합니다.",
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
                Modifier.fillMaxWidth().height(270.dp).clip(RoundedCornerShape(26.dp))
                    .background(Color.Black),
                contentAlignment = Alignment.Center,
            ) {
                WatchArtwork(faceBitmap, crop, Modifier.fillMaxWidth().height(255.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text("Galaxy에 저장 · Apple 기본 페이스에는 적용되지 않아요.",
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
            Text("워치 앱이 제공한 정보만 표시합니다.",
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
            leadingGlyph = when (label) { "확대" -> "−"; else -> "↔" },
            trailingGlyph = when (label) { "확대" -> "＋"; else -> "↔" },
        )
    }
}

@Composable
private fun FacePreviewPage(
    faceBitmap: Bitmap?,
    crop: FaceCrop,
    state: LinkState,
    transferStatus: String,
    transferRunning: Boolean,
    transferProgress: Int,
    transferTotal: Int,
    onImportWatchFace: () -> Unit,
) {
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
            Spacer(Modifier.height(10.dp))
            Button(onClick = onImportWatchFace, enabled = state.paired && !transferRunning,
                modifier = Modifier.fillMaxWidth()) {
                Text(if (transferRunning) "워치로 전송 중" else "Apple 페이스 파일 가져오기")
            }
            Text(".watchface 파일만 보냅니다. 가져오기는 Apple Watch에서 승인해야 합니다.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (transferStatus.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(transferStatus, style = MaterialTheme.typography.bodySmall)
            }
            if (transferRunning && transferTotal > 0) {
                Spacer(Modifier.height(4.dp))
                LinearProgressIndicator(progress = { transferProgress.toFloat() / transferTotal }, modifier = Modifier.fillMaxWidth())
            }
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
            FeatureEntry("음악", "미디어 권한", MainTab.Music),
            FeatureEntry("기기 찾기", "연결 필요", MainTab.Find),
        ),
        "현황" to listOf(
            FeatureEntry("기능 상태", "83개 기능", MainTab.Discover),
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
private fun DiscoverPage(activity: MainActivity) {
    val inventory = remember(activity) { runCatching { FeatureInventory.load(activity) }.getOrDefault(emptyList()) }
    val appVersion = remember(activity) {
        runCatching { activity.packageManager.getPackageInfo(activity.packageName, 0).versionName }.getOrNull().orEmpty()
    }
    var query by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("전체") }
    val statusCounts = remember(inventory) { inventory.groupingBy { it.status }.eachCount() }
    val filters = listOf("전체", "구현", "부분", "미구현", "제한·조사", "미검증")
    val filtered = remember(inventory, query, selectedFilter) {
        inventory.filter { item ->
            val statusMatch = when (selectedFilter) {
                "구현" -> item.status == "IMPLEMENTED_UNVERIFIED"
                "부분" -> item.status == "PARTIAL"
                "미구현" -> item.status == "NOT_IMPLEMENTED"
                "제한·조사" -> item.status == "OS_BLOCKED" || item.status == "RESEARCH"
                "미검증" -> item.status == "NOT_TESTED"
                else -> true
            }
            statusMatch && (query.isBlank() || listOf(item.id, item.title, item.scope, item.limitation)
                .any { it.contains(query.trim(), ignoreCase = true) })
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        GroupCard(modifier = Modifier.testTag("feature-status-summary")) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("기능 상태", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold)
                Text("v$appVersion · ${inventory.size}개", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                StatusSummary(Modifier.weight(1f), "●", "구현", statusCounts["IMPLEMENTED_UNVERIFIED"] ?: 0, Color(0xFF34C759))
                StatusSummary(Modifier.weight(1f), "△", "부분", statusCounts["PARTIAL"] ?: 0, Color(0xFFFF9F0A))
                StatusSummary(Modifier.weight(1f), "×", "미구현", statusCounts["NOT_IMPLEMENTED"] ?: 0, Color(0xFFFF453A))
            }
            Spacer(Modifier.height(8.dp))
            Text("● 구현 · 실제 Galaxy/워치 미검증   △ 일부만 됨   × 미구현",
                Modifier.testTag("feature-status-legend"), style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            val otherCount = (statusCounts["OS_BLOCKED"] ?: 0) + (statusCounts["RESEARCH"] ?: 0) + (statusCounts["NOT_TESTED"] ?: 0)
            if (otherCount > 0) {
                Text("시스템 제한·조사·검증 대기 ${otherCount}개", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(17.dp),
            placeholder = { Text("기능 검색") },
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
        Text("${filtered.size}개 표시", modifier = Modifier.padding(horizontal = 4.dp),
            style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (inventory.isEmpty()) {
            GroupCard { Text("기능 목록을 불러오지 못했습니다.", color = MaterialTheme.colorScheme.error) }
        } else {
            GroupCard(modifier = Modifier.testTag("feature-status-list")) {
                filtered.forEachIndexed { index, item ->
                    if (index > 0) InsetDivider()
                    FeatureInventoryRow(item)
                }
                if (filtered.isEmpty()) Text("검색 결과가 없습니다.", Modifier.padding(vertical = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun StatusSummary(modifier: Modifier, symbol: String, label: String, count: Int, color: Color) {
    Row(modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.09f)).padding(horizontal = 8.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(symbol, color = color, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Column {
            Text(count.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
private fun FeatureInventoryRow(item: FeatureInventoryItem) {
    var expanded by remember(item.id) { mutableStateOf(false) }
    val (symbol, label, color) = when (item.status) {
        "IMPLEMENTED_UNVERIFIED" -> Triple("●", "구현 · 미검증", Color(0xFF34C759))
        "PARTIAL" -> Triple("△", "일부 구현", Color(0xFFFF9F0A))
        "NOT_IMPLEMENTED" -> Triple("×", "미구현", Color(0xFFFF453A))
        "OS_BLOCKED" -> Triple("—", "시스템 제한", Color(0xFF8E8E93))
        "RESEARCH" -> Triple("?", "조사 중", Color(0xFF5E5CE6))
        else -> Triple("○", "검증 대기", Color(0xFF8E8E93))
    }
    Column {
        Row(
            Modifier.fillMaxWidth().testTag("feature-${item.id}")
                .clickable { expanded = !expanded }.padding(vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(symbol, Modifier.width(28.dp), color = color, fontSize = 19.sp, fontWeight = FontWeight.Bold,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            Text(item.title, Modifier.weight(1f).padding(horizontal = 6.dp),
                style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(label, style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1,
                overflow = TextOverflow.Ellipsis)
            Text(if (expanded) "⌃" else "⌄", modifier = Modifier.padding(start = 8.dp),
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        AnimatedVisibility(visible = expanded, enter = expandVertically(tween(180)) + fadeIn(tween(160)),
            exit = shrinkVertically(tween(140)) + fadeOut(tween(120))) {
            Column(Modifier.padding(start = 34.dp, bottom = 13.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                InventoryDetail("ID", item.id)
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
    appNotificationsAllowed: Boolean,
    onRequestAppNotifications: () -> Unit,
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
        if (Build.VERSION.SDK_INT >= 33 && !appNotificationsAllowed) {
            Spacer(Modifier.height(7.dp))
            WatchLinkGlassCapsule("WatchLink 알림 허용", onRequestAppNotifications, true, Modifier.fillMaxWidth())
        }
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
                                if (requested) callActionStatus = if (Build.VERSION.SDK_INT >= 34)
                                    CallBridge.active?.setAudioEndpoint(endpoint.id) ?: "Telecom 통화 연결을 사용할 수 없습니다."
                                else "통화 출력 선택에는 Android 14 이상이 필요합니다."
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
    designMode: WatchLinkDesignMode,
    onDesignModeChange: (WatchLinkDesignMode) -> Unit,
    onNavigate: (MainTab) -> Unit,
    diagnosticExportStatus: String,
    onExportDiagnostics: () -> Unit,
) {
    var showAdvancedSettings by rememberSaveable { mutableStateOf(false) }
    val notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(activity).contains(activity.packageName)
    val healthAvailable = HealthConnectClient.getSdkStatus(activity) == HealthConnectClient.SDK_AVAILABLE
    var usbSnapshot by remember(activity) { mutableStateOf(UsbHostDiagnostics.inspect(activity)) }
    var freshnessNowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(60_000L)
            freshnessNowMs = System.currentTimeMillis()
        }
    }
    val lastSeen = state.lastSeen?.let {
        DateTimeFormatter.ofPattern("HH:mm").format(java.time.Instant.ofEpochMilli(it).atZone(java.time.ZoneId.systemDefault()))
    } ?: "없음"
    GroupCard {
        SectionLabel("앱 외형")
        Text("제품군 디자인", Modifier.padding(top = 4.dp),
            style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            WatchLinkDesignMode.entries.forEach { option ->
                val selected = designMode == option
                if (selected) {
                    Button(onClick = { onDesignModeChange(option) }, modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp), shape = RoundedCornerShape(17.dp)) { Text(option.title, maxLines = 1) }
                } else {
                    OutlinedButton(onClick = { onDesignModeChange(option) }, modifier = Modifier.weight(1f).heightIn(min = 46.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp), shape = RoundedCornerShape(17.dp)) { Text(option.title, maxLines = 1) }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        SectionLabel("화면 밝기")
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            listOf("system" to "기기", "light" to "라이트", "dark" to "다크").forEach { (value, label) ->
                val selected = themeMode == value
                if (selected) {
                    Button(onClick = { onThemeModeChange(value) }, modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp), shape = RoundedCornerShape(16.dp)) { Text(label, maxLines = 1) }
                } else {
                    OutlinedButton(onClick = { onThemeModeChange(value) }, modifier = Modifier.weight(1f).heightIn(min = 44.dp),
                        contentPadding = PaddingValues(horizontal = 8.dp), shape = RoundedCornerShape(16.dp)) { Text(label, maxLines = 1) }
                }
            }
        }
    }
    GroupCard {
        SectionLabel("WatchLink 기능")
        listOf(
            HomeRoute("워치 연결", "", MainTab.Setup),
            HomeRoute("외형과 페이스 미리보기", "", MainTab.Appearance),
            HomeRoute("전체 기능 목록", "", MainTab.Gallery),
            HomeRoute("기능 상태", "", MainTab.Discover),
            HomeRoute("사용 방법", "", MainTab.Help),
            HomeRoute("문제 해결", "", MainTab.Troubleshooting),
        ).forEachIndexed { index, route ->
            if (index > 0) InsetDivider()
            HomeRouteRow(route) { onNavigate(route.tab) }
        }
    }
    GroupCard {
        Row(
            Modifier.fillMaxWidth().testTag("settings-advanced-toggle")
                .clickable { showAdvancedSettings = !showAdvancedSettings }.padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(if (showAdvancedSettings) "고급 설정 숨기기" else "고급 설정", style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium)
                Text("업데이트 · 개인정보 · 진단", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(if (showAdvancedSettings) "⌃" else "⌄", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    AnimatedVisibility(showAdvancedSettings, enter = expandVertically(tween(180)) + fadeIn(tween(160)),
        exit = shrinkVertically(tween(140)) + fadeOut(tween(120))) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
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
    RelaySettingsSection(activity)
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
            tickFractions = List(25) { (it + 1) / 25f },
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
            "$it%${if (state.galaxyCharging == true) " · 충전 중" else ""}" +
                if (BatteryFreshnessPolicy.isFresh(state.galaxyBatteryUpdatedAt, freshnessNowMs)) "" else " · 오래된 정보"
        } ?: "—", "▰")
        InsetDivider()
        DetailRow("워치 배터리", state.watchBattery?.let {
            "$it%${if (state.watchCharging == true) " · 충전 중" else ""}" +
                if (BatteryFreshnessPolicy.isFresh(state.watchBatteryUpdatedAt, freshnessNowMs)) "" else " · 오래된 정보"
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
    }
}

@Composable
private fun RelaySettingsSection(activity: MainActivity) {
    val store = remember(activity) { RelayConfigStore(activity.applicationContext) }
    val saved = remember(store) { store.load() }
    var configured by remember { mutableStateOf(saved != null) }
    val liveStatus by LinkRuntime.relayStatus.collectAsState()
    var baseUrl by remember { mutableStateOf(saved?.baseUrl.orEmpty()) }
    var pairId by remember { mutableStateOf(saved?.pairId ?: "watchlink-pair") }
    var localDeviceId by remember { mutableStateOf(saved?.localDeviceId ?: "galaxy") }
    var remoteDeviceId by remember { mutableStateOf(saved?.remoteDeviceId ?: "watch") }
    var bearerToken by remember { mutableStateOf(saved?.bearerToken.orEmpty()) }
    var watchBearerToken by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(if (saved == null) "서버 자격증명을 등록하면 HTTPS relay를 사용할 수 있습니다." else "relay 설정을 기기에 저장했습니다.") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    GroupCard {
        SectionLabel("인터넷 relay")
        Text("서버 주소와 이 Galaxy 기기용 bearer token을 입력합니다. token은 Android Keystore로 암호화해 저장하며 로그나 진단 파일에 넣지 않습니다.",
            Modifier.padding(top = 5.dp), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(10.dp))
        OutlinedTextField(baseUrl, { baseUrl = it.take(220) }, modifier = Modifier.fillMaxWidth(),
            label = { Text("HTTPS relay 주소") }, singleLine = true,
            placeholder = { Text("https://relay.example") })
        OutlinedTextField(pairId, { pairId = it.take(128) }, modifier = Modifier.fillMaxWidth(),
            label = { Text("pair ID") }, singleLine = true)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(localDeviceId, { localDeviceId = it.take(128) }, modifier = Modifier.weight(1f),
                label = { Text("이 기기 ID") }, singleLine = true)
            OutlinedTextField(remoteDeviceId, { remoteDeviceId = it.take(128) }, modifier = Modifier.weight(1f),
                label = { Text("워치 ID") }, singleLine = true)
        }
        OutlinedTextField(bearerToken, { bearerToken = it.take(128) }, modifier = Modifier.fillMaxWidth(),
            label = { Text("이 기기의 bearer token") }, singleLine = true,
            visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val config = RelayAppConfig(baseUrl.trimEnd('/'), pairId, localDeviceId, remoteDeviceId, bearerToken)
                val stored = store.save(config)
                configured = stored
                status = if (stored) {
                    bearerToken = ""
                    "Galaxy용 설정을 Keystore에 암호화해 저장했습니다. Watch용 token을 아래에서 BLE로 전달할 수 있습니다."
                } else "설정 형식을 확인해 주세요. 운영 서버는 HTTPS가 필요합니다."
            }, modifier = Modifier.weight(1f)) { Text("안전하게 저장") }
            OutlinedButton(onClick = {
                val config = RelayAppConfig(baseUrl.trimEnd('/'), pairId, localDeviceId, remoteDeviceId, bearerToken)
                if (!RelayConfigPolicy.valid(config, allowLocalHttp = BuildConfig.DEBUG)) {
                    status = "먼저 유효한 relay 설정을 저장해 주세요."
                    return@OutlinedButton
                }
                busy = true
                scope.launch(Dispatchers.IO) {
                    val result = runCatching { RelayHttpClient().authenticatedProbe(config) }.getOrDefault(false)
                    withContext(Dispatchers.Main) {
                        status = if (result) "HTTPS nonce와 Galaxy token 인증 inbox 응답을 확인했습니다. Watch 경로는 별도 상태입니다."
                            else "서버 또는 Galaxy token 확인 실패 · 주소, TLS, pair 및 device token을 확인해 주세요"
                        busy = false
                    }
                }
            }, enabled = !busy, modifier = Modifier.weight(1f)) { Text(if (busy) "확인 중…" else "서버 확인") }
        }
        if (configured) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(watchBearerToken, { watchBearerToken = it.take(128) }, modifier = Modifier.fillMaxWidth(),
                label = { Text("Watch 전용 bearer token") }, singleLine = true,
                visualTransformation = androidx.compose.ui.text.input.PasswordVisualTransformation())
            OutlinedButton(onClick = {
                val config = store.load() ?: run { status = "Galaxy relay 설정을 먼저 저장해 주세요."; return@OutlinedButton }
                if (!watchBearerToken.matches(Regex("[A-Za-z0-9_-]{40,128}"))) {
                    status = "Watch용 token 형식을 확인해 주세요."
                    return@OutlinedButton
                }
                activity.sendRelaySetupToWatch(config, watchBearerToken)
                watchBearerToken = ""
                status = "Watch용 token을 앱 암호화 BLE로 전달 요청했습니다. Watch 수신 ACK와 서버 nonce 확인을 기다립니다."
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
                Text("Watch에 암호화 설정 보내기")
            }
            Text("Watch token은 Galaxy의 relay 설정에 저장하지 않습니다. 이 버튼은 신뢰된 WatchLink BLE 페어링에서만 동작합니다.",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = {
                activity.command(BleLinkService.ACTION_START)
                activity.command(BleLinkService.ACTION_RELAY_SYNC)
                status = "앱 relay 동기화를 요청했습니다. 서버 보관과 Watch 수신은 별도 상태입니다."
            }, modifier = Modifier.fillMaxWidth()) { Text("양방향 relay 동기화") }
            Text(liveStatus, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton(onClick = {
                val config = store.load() ?: run { status = "저장 설정을 읽지 못했습니다."; return@OutlinedButton }
                busy = true
                scope.launch(Dispatchers.IO) {
                    val revoked = runCatching { RelayHttpClient().revoke(config).optBoolean("revoked") }.getOrDefault(false)
                    withContext(Dispatchers.Main) {
                        if (revoked) {
                            store.clear()
                            configured = false
                            baseUrl = ""
                            pairId = "watchlink-pair"
                            localDeviceId = "galaxy"
                            remoteDeviceId = "watch"
                            bearerToken = ""
                            status = "서버 pair revoke 완료 · 이 기기의 설정을 삭제했습니다. Watch에도 새 설정이 필요합니다."
                        } else status = "서버 revoke 실패 · 설정과 자격증명은 보존했습니다. 연결을 확인하고 다시 시도해 주세요."
                        busy = false
                    }
                }
            }, enabled = !busy, modifier = Modifier.fillMaxWidth()) { Text("서버 pair 해제 및 설정 삭제") }
        }
        Text(status, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text("서버를 배포하거나 token을 발급하지 않았습니다. pair/device용 token은 로컬 provisioning 후 입력합니다.",
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
        Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 7.dp)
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
                    .testTag("primary-tab-${item.name.lowercase()}")
                    .selectable(selected = active, onClick = { onSelect(item) }, role = Role.Tab)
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
    val shape = RoundedCornerShape(WatchLinkDesignTokens.GroupCornerRadius)
    CompositionLocalProvider(LocalContentColor provides colors.onSurface) {
        Column(
            modifier.fillMaxWidth()
                .clip(shape)
                .background(colors.surface)
                .border(1.dp, colors.outline.copy(alpha = 0.07f), shape)
                .padding(
                    horizontal = WatchLinkDesignTokens.GroupHorizontalPadding,
                    vertical = WatchLinkDesignTokens.GroupVerticalPadding,
                ),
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
            MainTab.Tutorial, MainTab.Setup, MainTab.Help, MainTab.Troubleshooting -> {
                drawCircle(color, this.size.width * .40f, androidx.compose.ui.geometry.Offset(this.size.width * .5f, this.size.height * .5f), style = Stroke(line))
                drawCircle(color, this.size.width * .06f, androidx.compose.ui.geometry.Offset(this.size.width * .5f, this.size.height * .34f))
                drawLine(color, androidx.compose.ui.geometry.Offset(this.size.width * .5f, this.size.height * .48f),
                    androidx.compose.ui.geometry.Offset(this.size.width * .5f, this.size.height * .69f), line, cap = StrokeCap.Round)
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
    Row(Modifier.fillMaxWidth().heightIn(min = WatchLinkDesignTokens.GroupRowMinimumHeight), verticalAlignment = Alignment.CenterVertically) {
        Text(glyph, modifier = Modifier.width(28.dp), color = MaterialTheme.colorScheme.primary, fontSize = 18.sp)
        Text(title, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.width(WatchLinkDesignTokens.ControlColumnGap))
        Text(value, Modifier.widthIn(max = 140.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun SettingsSwitchRow(title: String, subtitle: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    WatchLinkToggle(title, subtitle, checked, onCheckedChange = onCheckedChange, insetPadding = 0.dp)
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
