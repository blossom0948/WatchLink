package dev.watchlink.app

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import android.telecom.VideoProfile
import android.os.OutcomeReceiver
import android.telecom.CallEndpointException
import android.companion.CompanionDeviceManager
import android.telecom.TelecomManager
import android.os.Build
import androidx.annotation.RequiresApi
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/** Telecom binds this only when Android grants the companion wearable call role. */
class CallBridge : InCallService() {
    companion object { @Volatile var active: CallBridge? = null }
    private val calls = ConcurrentHashMap<String, Call>()
    private val callbacks = ConcurrentHashMap<String, Call.Callback>()
    private val availableEndpoints = ConcurrentHashMap<String, CallEndpoint>()

    override fun onCreate() { super.onCreate(); active = this }
    override fun onDestroy() {
        active = null
        LinkRuntime.activeCalls.value = emptyList()
        LinkRuntime.callEndpoints.value = emptyList()
        super.onDestroy()
    }

    override fun onCallAdded(call: Call) {
        super.onCallAdded(call)
        val id = UUID.randomUUID().toString()
        calls[id] = call
        val callback = object : Call.Callback() {
            override fun onStateChanged(call: Call, state: Int) { sendState(id, call) }
            override fun onDetailsChanged(call: Call, details: Call.Details) { sendState(id, call) }
        }
        callbacks[id] = callback
        call.registerCallback(callback)
        sendState(id, call)
    }

    override fun onCallRemoved(call: Call) {
        val id = calls.entries.firstOrNull { it.value === call }?.key
        if (id != null) {
            callbacks.remove(id)?.let(call::unregisterCallback)
            calls.remove(id)
            LinkRuntime.activeCalls.value = LinkRuntime.activeCalls.value.filterNot { it.id == id }
            if (calls.isEmpty()) {
                availableEndpoints.clear()
                LinkRuntime.callEndpoints.value = emptyList()
            }
            if (hasCurrentPeerCallAuthority())
                LinkRuntime.send("call_state", JSONObject().put("callId", id).put("state", "DISCONNECTED"), 30_000)
        }
        super.onCallRemoved(call)
    }

    @Suppress("DEPRECATION")
    override fun onCallAudioStateChanged(audioState: CallAudioState) {
        super.onCallAudioStateChanged(audioState)
        calls.forEach { (id, call) -> sendState(id, call) }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onCallEndpointChanged(callEndpoint: CallEndpoint) {
        super.onCallEndpointChanged(callEndpoint)
        publishEndpoints()
        calls.forEach { (id, call) -> sendState(id, call) }
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    override fun onAvailableCallEndpointsChanged(endpoints: MutableList<CallEndpoint>) {
        super.onAvailableCallEndpointsChanged(endpoints)
        availableEndpoints.clear()
        endpoints.forEach { endpoint -> availableEndpoints[endpoint.identifier.toString()] = endpoint }
        publishEndpoints()
        calls.forEach { (id, call) -> sendState(id, call) }
    }

    private fun sendState(id: String, call: Call) {
        val state = when (call.state) {
            Call.STATE_RINGING -> "RINGING"
            Call.STATE_DIALING -> "DIALING"
            Call.STATE_ACTIVE -> "ACTIVE"
            Call.STATE_HOLDING -> "HOLDING"
            Call.STATE_DISCONNECTED -> "DISCONNECTED"
            else -> "UNKNOWN"
        }
        val number = call.details.handle?.schemeSpecificPart.orEmpty()
        val masked = if (number.length > 4) "••••${number.takeLast(4)}" else "비공개 번호"
        val snapshot = ActiveCallSnapshot(
            id = id,
            state = state,
            displayName = call.details.callerDisplayName?.toString()?.take(60).orEmpty(),
            maskedNumber = masked,
            audioRoute = currentAudioRoute(),
        )
        LinkRuntime.activeCalls.value = LinkRuntime.activeCalls.value
            .filterNot { it.id == id } + snapshot
        val endpointValues = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) endpointSnapshots() else emptyList()
        val endpointArray = org.json.JSONArray(endpointValues.map { endpoint ->
            JSONObject()
                .put("id", endpoint.id)
                .put("label", endpoint.label)
                .put("type", endpoint.type)
                .put("current", endpoint.current)
        })
        if (hasCurrentPeerCallAuthority()) {
            LinkRuntime.send("call_state", JSONObject()
                .put("callId", id).put("state", state)
                .put("name", snapshot.displayName)
                .put("maskedNumber", masked)
                .put("audioRoute", snapshot.audioRoute)
                .put("endpoints", endpointArray), 30_000)
        }
    }

    private fun publishEndpoints() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            LinkRuntime.callEndpoints.value = emptyList()
            return
        }
        LinkRuntime.callEndpoints.value = endpointSnapshots()
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    private fun endpointSnapshots(): List<CallEndpointSnapshot> {
        val current = runCatching { currentCallEndpoint.identifier.toString() }.getOrNull()
        return availableEndpoints.map { (id, endpoint) ->
            CallEndpointSnapshot(
                id = id,
                label = endpoint.endpointName.toString().take(60),
                type = endpointTypeLabel(endpoint.endpointType),
                current = id == current,
            )
        }.sortedWith(compareByDescending<CallEndpointSnapshot> { it.current }.thenBy { it.label })
    }

    @RequiresApi(Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
    fun setAudioEndpoint(endpointId: String): String {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return "Android 14 이상에서 출력 기기 변경을 지원합니다."
        if (!hasCurrentPeerCallAuthority()) return "현재 연결된 WatchLink peer에 Telecom 권한이 없습니다."
        if (calls.isEmpty()) return "진행 중인 통화가 없습니다."
        if (!CallEndpointPolicy.canRequest(calls.size, endpointId, availableEndpoints.keys))
            return "현재 통화에서 사용할 수 없는 출력 기기입니다."
        val endpoint = availableEndpoints[endpointId] ?: return "출력 기기가 연결 해제되었습니다."
        requestCallEndpointChange(endpoint, mainExecutor, object : OutcomeReceiver<Void, CallEndpointException> {
            override fun onResult(result: Void?) {
                calls.forEach { (id, call) -> sendState(id, call) }
            }
            override fun onError(error: CallEndpointException) {
                calls.forEach { (id, call) -> sendState(id, call) }
            }
        })
        return "${endpoint.endpointName} 출력 경로 변경 요청을 보냈습니다."
    }

    private fun endpointTypeLabel(type: Int): String = when (type) {
        CallEndpoint.TYPE_EARPIECE -> "수화부"
        CallEndpoint.TYPE_BLUETOOTH -> "Bluetooth"
        CallEndpoint.TYPE_WIRED_HEADSET -> "유선"
        CallEndpoint.TYPE_SPEAKER -> "스피커"
        CallEndpoint.TYPE_STREAMING -> "스트리밍"
        else -> "기타"
    }

    @Suppress("DEPRECATION")
    private fun currentAudioRoute(): String = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val endpoint = currentCallEndpoint
            when (endpoint.endpointType) {
                CallEndpoint.TYPE_EARPIECE -> "휴대전화 수화부"
                CallEndpoint.TYPE_BLUETOOTH -> "Bluetooth 장치"
                CallEndpoint.TYPE_WIRED_HEADSET -> "유선 이어폰"
                CallEndpoint.TYPE_SPEAKER -> "스피커"
                CallEndpoint.TYPE_STREAMING -> "오디오 스트리밍"
                else -> "확인 중"
            }
        } else {
            when (callAudioState.route) {
                CallAudioState.ROUTE_EARPIECE -> "휴대전화 수화부"
                CallAudioState.ROUTE_BLUETOOTH -> "Bluetooth 장치"
                CallAudioState.ROUTE_WIRED_HEADSET -> "유선 이어폰"
                CallAudioState.ROUTE_SPEAKER -> "스피커"
                else -> "확인 중"
            }
        }
    }.getOrDefault("확인 중")

    fun execute(id: String, action: String): String {
        if (!hasCurrentPeerCallAuthority()) return "현재 연결된 WatchLink peer에 Telecom 권한이 없습니다."
        val call = calls[id] ?: return "통화 종료 또는 식별자 오류"
        return when (action) {
            "answer" -> if (call.state == Call.STATE_RINGING) {
                call.answer(VideoProfile.STATE_AUDIO_ONLY); "수락 요청됨"
            } else "현재 수락 불가"
            "reject" -> if (call.state == Call.STATE_RINGING) {
                call.reject(false, null); "거절 요청됨"
            } else "현재 거절 불가"
            "hangup" -> if (call.state == Call.STATE_ACTIVE || call.state == Call.STATE_DIALING || call.state == Call.STATE_HOLDING) {
                call.disconnect(); "종료 요청됨"
            } else "현재 종료 불가"
            else -> "알 수 없는 전화 동작"
        }
    }

    private fun hasCurrentPeerCallAuthority(): Boolean {
        if (!LinkRuntime.state.value.paired) return false
        val peerAddress = LinkRuntime.activePeerAddress ?: return false
        val manager = getSystemService(CompanionDeviceManager::class.java) ?: return false
        if (!CompanionBindingPolicy.isActivePeerAssociated(manager, peerAddress)) return false
        return runCatching { getSystemService(TelecomManager::class.java)?.hasManageOngoingCallsPermission() == true }
            .getOrDefault(false)
    }
}
