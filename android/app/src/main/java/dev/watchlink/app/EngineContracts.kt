package dev.watchlink.app

import android.content.Context
import android.content.pm.PackageManager
import android.bluetooth.BluetoothManager
import android.os.Build
import android.telecom.TelecomManager
import android.hardware.usb.UsbManager
import androidx.health.connect.client.HealthConnectClient
import org.json.JSONObject

/**
 * Small engine boundaries used by the app. Platform work stays in the app module
 * until the interfaces have more than one real implementation.
 */
interface TransportEngine {
    val transportName: String
    fun isReady(): Boolean
    fun send(message: JSONObject): Boolean
}

interface OnboardingProvider {
    fun currentState(): OnboardingState
}

enum class OnboardingState {
    APP_NOT_PAIRED,
    APP_PAIRING,
    APP_READY,
    OFFICIAL_SETUP_REQUIRES_IPHONE,
    OWNER_AUTHORIZATION_UNKNOWN,
}

interface SettingsProvider {
    fun capabilities(): List<Capability>
}

interface CallController {
    fun available(): Boolean
    fun execute(callId: String, action: String): String
}

interface HealthProvider {
    fun providerAvailable(): Boolean
    fun supportedWriteTypes(): Set<String>
}

enum class DeliveryPath { BLE, RELAY }

/** Delivery is intentionally an interface. The Android app currently has only
 * the BLE path. Cross-path deduplication is exercised by simulator/transport_lab.py. */
interface DeliveryCoordinator {
    fun preferredPath(): DeliveryPath?
    fun canQueue(message: JSONObject): Boolean
}

enum class CapabilityStatus {
    SUPPORTED,
    REQUIRES_PERMISSION,
    REQUIRES_IPHONE,
    REQUIRES_ACCESSORY,
    RESEARCH,
    BLOCKED,
    UNSUPPORTED,
    NOT_TESTED,
}

enum class EvidenceLevel {
    PUBLIC_API,
    UPSTREAM_REPORTED,
    REPOSITORY_SAMPLE,
    REPRODUCED_LAB,
    REPRODUCED_WATCH_GALAXY,
    BLOCKED,
    NOT_TESTED,
}

data class Capability(
    val id: String,
    val title: String,
    val status: CapabilityStatus,
    val evidence: EvidenceLevel,
    val scope: String,
    val detail: String,
    val source: String? = null,
)

/** Evidence is scoped. An Android API check never counts as a watch test. */
class AndroidCapabilityRegistry(private val context: Context) : SettingsProvider {
    override fun capabilities(): List<Capability> {
        val bluetooth = context.getSystemService(BluetoothManager::class.java)?.adapter
        val hasBtConnect = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED
        val hasBtAdvertise = Build.VERSION.SDK_INT < 31 ||
            context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED
        val hasCallPermission = runCatching {
            context.getSystemService(TelecomManager::class.java).hasManageOngoingCallsPermission()
        }.getOrDefault(false)
        val healthAvailable = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE
        val usbHostAvailable = context.packageManager.hasSystemFeature(PackageManager.FEATURE_USB_HOST)
        val usbDeviceCount = runCatching { context.getSystemService(UsbManager::class.java)?.deviceList?.size ?: 0 }.getOrDefault(0)

        val bleStatus = when {
            bluetooth == null -> CapabilityStatus.UNSUPPORTED
            !hasBtConnect || !hasBtAdvertise -> CapabilityStatus.REQUIRES_PERMISSION
            bluetooth.bluetoothLeAdvertiser == null -> CapabilityStatus.UNSUPPORTED
            else -> CapabilityStatus.SUPPORTED
        }
        val bleDetail = when (bleStatus) {
            CapabilityStatus.UNSUPPORTED -> "이 Android 환경에서 BLE 광고/GATT 서버를 사용할 수 없습니다."
            CapabilityStatus.REQUIRES_PERMISSION -> "근처 기기 권한을 허용해야 앱 수준 BLE 연결을 시작할 수 있습니다."
            else -> "이 기기에서 Android BLE 광고/GATT 서버 API를 사용할 수 있습니다. iPhone 테스트 피어와 실기기 확인은 아직 하지 않았습니다."
        }

        return listOf(
            Capability("watchlink_ble", "WatchLink 앱 BLE 연결", bleStatus,
                EvidenceLevel.PUBLIC_API, "현재 Android 기기 API", bleDetail),
            Capability("apple_initial_setup", "Apple Watch 최초 설정·재설정", CapabilityStatus.REQUIRES_IPHONE,
                EvidenceLevel.PUBLIC_API, "Apple 공식 온보딩", "초기 설정은 Apple Watch 앱이 있는 iPhone 경로를 사용합니다. 독립 설정은 별도 연구이며 성공으로 표시하지 않습니다.",
                "https://support.apple.com/ko-kr/109015"),
            Capability("call_control", "일반 전화 제어", if (hasCallPermission) CapabilityStatus.NOT_TESTED else CapabilityStatus.REQUIRES_PERMISSION,
                if (hasCallPermission) EvidenceLevel.NOT_TESTED else EvidenceLevel.PUBLIC_API,
                "Android Telecom", if (hasCallPermission) "시스템 권한은 있으나 실제 WatchLink 장치와 통화 상태를 검증하지 않았습니다." else "물리 companion association과 MANAGE_ONGOING_CALLS 권한이 필요합니다. 이 화면의 권한 상태만으로 Watch 수락 동작을 보장하지 않습니다.",
                "https://developer.android.com/reference/kotlin/android/telecom/TelecomManager"),
            Capability("call_audio", "Galaxy 셀룰러 통화 음성의 Watch 출력", CapabilityStatus.BLOCKED,
                EvidenceLevel.BLOCKED, "현재 앱 BLE 경로와 watchOS 공개 API", "앱 프로토콜은 BLE GATT 데이터만 처리합니다. 이 구현은 Galaxy SIM 통화의 HFP 오디오 장치가 아니며 Watch 오디오로 연결하는 공개 API 경로를 제공하지 않습니다."),
            Capability("health_connect", "Health Connect 쓰기", if (healthAvailable) CapabilityStatus.REQUIRES_PERMISSION else CapabilityStatus.UNSUPPORTED,
                if (healthAvailable) EvidenceLevel.PUBLIC_API else EvidenceLevel.NOT_TESTED,
                "9개 Health Connect record class · 안정 시 심박 · VO₂ max", if (healthAvailable) "Health Connect를 사용할 수 있습니다. 항목별 사용자 권한이 필요하며 Samsung Health 표시 여부는 별도 확인 대상입니다." else "Health Connect provider를 사용할 수 없습니다.",
                "https://developer.android.com/health-and-fitness/health-connect/write-data"),
            Capability("samsung_health_ingestion", "Samsung Health 최종 반영", CapabilityStatus.NOT_TESTED,
                EvidenceLevel.NOT_TESTED, "Health Connect → Samsung Health", "Health Connect 기록 성공을 Samsung Health UI 반영 성공으로 간주하지 않습니다."),
            Capability("watch_healthkit", "Watch HealthKit 읽기·동기화", CapabilityStatus.NOT_TESTED,
                EvidenceLevel.NOT_TESTED, "10개 HealthKit 항목을 9개 Health Connect record class로 전송, 실물 Series 7 GPS 필요", "증분 변경·삭제와 ACK 처리를 구현했습니다. 같은 원본 ID의 변경은 높은 clientRecordVersion으로 갱신합니다. 센서 데이터 유무, 권한, Samsung Health 반영은 실기기에서 확인해야 합니다."),
            Capability("background_ble", "Watch 백그라운드 BLE 알림", CapabilityStatus.NOT_TESTED,
                EvidenceLevel.PUBLIC_API, "watchOS Bluetooth alert 및 GATT indication", "백그라운드 수신 경로가 설정돼 있으나 watchOS가 기회와 시간을 제한합니다. 상시 또는 즉시 전달은 보장하지 않습니다.",
                "https://developer.apple.com/documentation/watchkit/using-background-tasks"),
            Capability("usb_host_diagnostic", "외장 USB Bluetooth 장치 진단",
                when { !usbHostAvailable -> CapabilityStatus.UNSUPPORTED; usbDeviceCount == 0 -> CapabilityStatus.REQUIRES_ACCESSORY; else -> CapabilityStatus.RESEARCH },
                if (usbHostAvailable) EvidenceLevel.PUBLIC_API else EvidenceLevel.NOT_TESTED,
                "Android USB Host 열거만 수행", when {
                    !usbHostAvailable -> "이 Android 기기에서 USB Host API를 사용할 수 없습니다."
                    usbDeviceCount == 0 -> "USB Host API는 있습니다. 현재 USB 장치가 연결되어 있지 않습니다."
                    else -> "USB Host API에서 ${usbDeviceCount}개의 USB 장치를 열거할 수 있습니다. 장치 인터페이스를 열거나 Apple Watch protocol을 실행하지 않았습니다."
                }, "https://developer.android.com/develop/connectivity/usb/host"),
            Capability("push_relay", "APNs 원거리 알림 전달", CapabilityStatus.BLOCKED,
                EvidenceLevel.BLOCKED, "APNs entitlement·Watch push token·TLS relay 운영 필요", "현재 저장소에는 local test stub만 있습니다. Apple signing team, APNs credential, 공개 TLS endpoint 및 앱 연동이 없어 원격 push는 동작하지 않습니다."),
            Capability("system_settings", "Apple Watch 순정 시스템 설정 변경", CapabilityStatus.BLOCKED,
                EvidenceLevel.BLOCKED, "Apple Watch system settings", "WatchLink는 자체 앱 설정만 변경합니다. 밝기·집중 모드·Wi-Fi·페어링·초기화 같은 순정 설정을 변경하는 공개 API 경로가 없습니다."),
        )
    }
}

fun CapabilityStatus.label(): String = when (this) {
    CapabilityStatus.SUPPORTED -> "API 사용 가능"
    CapabilityStatus.REQUIRES_PERMISSION -> "권한 필요"
    CapabilityStatus.REQUIRES_IPHONE -> "iPhone 필요"
    CapabilityStatus.REQUIRES_ACCESSORY -> "추가 장치 필요"
    CapabilityStatus.RESEARCH -> "연구 중"
    CapabilityStatus.BLOCKED -> "차단됨"
    CapabilityStatus.UNSUPPORTED -> "사용 불가"
    CapabilityStatus.NOT_TESTED -> "미검증"
}

fun EvidenceLevel.label(): String = when (this) {
    EvidenceLevel.PUBLIC_API -> "공식 API 근거"
    EvidenceLevel.UPSTREAM_REPORTED -> "외부 프로젝트 주장"
    EvidenceLevel.REPOSITORY_SAMPLE -> "저장소 샘플"
    EvidenceLevel.REPRODUCED_LAB -> "로컬 재현"
    EvidenceLevel.REPRODUCED_WATCH_GALAXY -> "Series 7 GPS와 Galaxy 실기기 재현"
    EvidenceLevel.BLOCKED -> "차단됨"
    EvidenceLevel.NOT_TESTED -> "미검증"
}
