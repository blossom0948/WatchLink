package dev.watchlink.app

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.hardware.usb.UsbManager
import android.os.Build
import android.telecom.TelecomManager
import androidx.core.app.NotificationManagerCompat
import androidx.health.connect.client.HealthConnectClient
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal data class DiagnosticSnapshot(
    val createdAtMs: Long,
    val appVersion: String,
    val appVersionCode: Long,
    val androidRelease: String,
    val apiLevel: Int,
    val manufacturer: String,
    val model: String,
    val bleSupported: Boolean,
    val bluetoothEnabled: Boolean?,
    val connectPermission: Boolean,
    val advertisePermission: Boolean,
    val notificationAccess: Boolean,
    val allowedNotificationAppCount: Int,
    val healthConnectAvailable: Boolean,
    val telecomPermission: Boolean,
    val watchLinkStatus: String,
    val watchBatteryPercent: Int?,
    val lastSeenAtMs: Long?,
    val usbHostSupported: Boolean,
    val usbDeviceCount: Int,
)

internal object DiagnosticReport {
    fun collect(context: Context, link: LinkState, nowMs: Long = System.currentTimeMillis()): DiagnosticSnapshot {
        val connectPermission = hasPermission(context, Manifest.permission.BLUETOOTH_CONNECT)
        val advertisePermission = hasPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE)
        val adapter = runCatching { context.getSystemService(BluetoothManager::class.java)?.adapter }.getOrNull()
        val bluetoothEnabled = if (connectPermission) runCatching { adapter?.isEnabled }.getOrNull() else null
        val manager = context.getSystemService(UsbManager::class.java)
        val usbCount = runCatching { manager?.deviceList?.size ?: 0 }.getOrDefault(0)
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val prefs = context.getSharedPreferences("watchlink_settings", Context.MODE_PRIVATE)
        val telecomPermission = runCatching {
            context.getSystemService(TelecomManager::class.java).hasManageOngoingCallsPermission()
        }.getOrDefault(false)

        return DiagnosticSnapshot(
            createdAtMs = nowMs,
            appVersion = packageInfo.versionName.orEmpty(),
            appVersionCode = packageInfo.longVersionCode,
            androidRelease = Build.VERSION.RELEASE,
            apiLevel = Build.VERSION.SDK_INT,
            manufacturer = Build.MANUFACTURER,
            model = Build.MODEL,
            bleSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE),
            bluetoothEnabled = bluetoothEnabled,
            connectPermission = connectPermission,
            advertisePermission = advertisePermission,
            notificationAccess = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName),
            allowedNotificationAppCount = prefs.getStringSet("allowed_packages", emptySet()).orEmpty().size,
            healthConnectAvailable = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE,
            telecomPermission = telecomPermission,
            watchLinkStatus = when {
                link.paired -> "연결됨"
                link.advertising -> "연결 대기"
                else -> "연결 안 됨"
            },
            watchBatteryPercent = link.watchBattery?.takeIf { it in 0..100 },
            lastSeenAtMs = link.lastSeen,
            usbHostSupported = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST),
            usbDeviceCount = usbCount,
        )
    }

    fun format(snapshot: DiagnosticSnapshot): String = buildString {
        appendLine("WatchLink 진단")
        appendLine("생성 시각 · ${formatTime(snapshot.createdAtMs)}")
        appendLine("앱 · v${snapshot.appVersion} (${snapshot.appVersionCode})")
        appendLine("Android · ${snapshot.androidRelease} / API ${snapshot.apiLevel}")
        appendLine("기기 · ${snapshot.manufacturer} ${snapshot.model}".trim())
        appendLine()
        appendLine("연결")
        appendLine("WatchLink BLE · ${snapshot.watchLinkStatus}")
        appendLine("BLE 지원 · ${yesNo(snapshot.bleSupported)}")
        appendLine("Bluetooth · ${snapshot.bluetoothEnabled?.let(::yesNo) ?: "확인 불가"}")
        appendLine("연결 권한 · ${yesNo(snapshot.connectPermission)}")
        appendLine("광고 권한 · ${yesNo(snapshot.advertisePermission)}")
        appendLine("워치 배터리 · ${snapshot.watchBatteryPercent?.let { "$it%" } ?: "수신 전"}")
        appendLine("마지막 통신 · ${snapshot.lastSeenAtMs?.let(::formatTime) ?: "없음"}")
        appendLine()
        appendLine("기능 권한")
        appendLine("알림 접근 · ${yesNo(snapshot.notificationAccess)}")
        appendLine("허용 앱 수 · ${snapshot.allowedNotificationAppCount}")
        appendLine("Health Connect · ${yesNo(snapshot.healthConnectAvailable)}")
        appendLine("Telecom 통화 권한 · ${yesNo(snapshot.telecomPermission)}")
        appendLine()
        appendLine("USB 진단")
        appendLine("USB Host · ${yesNo(snapshot.usbHostSupported)}")
        appendLine("연결된 USB 장치 수 · ${snapshot.usbDeviceCount}")
        appendLine()
        append("개인 알림 내용, 연락처, 전화번호, 건강 기록, 페어링 키 및 기기 식별자는 포함하지 않았습니다.")
    }

    private fun hasPermission(context: Context, permission: String): Boolean =
        Build.VERSION.SDK_INT < 31 || context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    private fun yesNo(value: Boolean): String = if (value) "사용 가능" else "사용 안 함"

    private fun formatTime(timestamp: Long): String = runCatching {
        DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault()).format(Instant.ofEpochMilli(timestamp))
    }.getOrDefault("확인 불가")
}
