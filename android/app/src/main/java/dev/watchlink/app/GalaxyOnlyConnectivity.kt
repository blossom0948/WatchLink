package dev.watchlink.app

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.TetheringManager
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi

data class GalaxyInternetSnapshot(
    val validatedInternet: Boolean,
    val observedAtMs: Long,
    val hotspotRequestStatus: String,
)

enum class HotspotRequestResult { STARTED, FAILED, NOT_AVAILABLE }

/**
 * Reports Galaxy's own validated upstream separately from Apple Watch Wi-Fi.
 * The app never reads or changes the hotspot password.
 */
object GalaxyOnlyConnectivity {
    fun snapshot(context: Context, requestStatus: String = "설정에서 확인 필요"): GalaxyInternetSnapshot {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = runCatching { manager?.activeNetwork }.getOrNull()
        val capabilities = network?.let { runCatching { manager?.getNetworkCapabilities(it) }.getOrNull() }
        val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true &&
            capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) &&
            !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL)
        return GalaxyInternetSnapshot(validated, System.currentTimeMillis(), requestStatus)
    }

    fun openHotspotSettings(context: Context): Boolean {
        val actions = listOf(
            Settings.ACTION_WIRELESS_SETTINGS,
            Settings.ACTION_WIFI_SETTINGS,
            Settings.ACTION_SETTINGS,
        )
        for (action in actions) {
            val intent = Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (runCatching { context.packageManager.resolveActivity(intent, 0) != null }.getOrDefault(false)) {
                return runCatching { context.startActivity(intent); true }.getOrDefault(false)
            }
        }
        return false
    }

    /** API 36+ user-triggered system request. OEM/carrier policy may reject it. */
    fun requestWifiHotspot(context: Context, callback: (HotspotRequestResult, String) -> Unit) {
        if (Build.VERSION.SDK_INT < 36) {
            callback(HotspotRequestResult.NOT_AVAILABLE, "이 Android 버전은 앱에서 핫스팟 요청을 지원하지 않아 설정을 엽니다.")
            return
        }
        runCatching { requestApi36(context, callback) }.onFailure { error ->
            callback(HotspotRequestResult.FAILED,
                if (error is SecurityException) "Android가 앱의 핫스팟 요청을 허용하지 않았습니다. 설정에서 직접 켜 주세요."
                else "핫스팟 요청 실패 · 설정에서 직접 켜 주세요.")
        }
    }

    @RequiresApi(36)
    private fun requestApi36(context: Context, callback: (HotspotRequestResult, String) -> Unit) {
        val manager = context.getSystemService(TetheringManager::class.java)
            ?: return callback(HotspotRequestResult.NOT_AVAILABLE, "이 기기에서 핫스팟 API를 사용할 수 없습니다.")
        val request = TetheringManager.TetheringRequest.Builder(TetheringManager.TETHERING_WIFI).build()
        manager.startTethering(request, context.mainExecutor, object : TetheringManager.StartTetheringCallback {
            override fun onTetheringStarted() {
                callback(HotspotRequestResult.STARTED,
                    "Android가 Wi-Fi 핫스팟 시작을 승인했습니다. 워치의 Wi-Fi 연결과 인터넷은 별도로 확인해야 합니다.")
            }

            override fun onTetheringFailed(error: Int) {
                callback(HotspotRequestResult.FAILED,
                    "Android 핫스팟 요청 거절($error) · 설정에서 직접 켜 주세요.")
            }
        })
    }
}
