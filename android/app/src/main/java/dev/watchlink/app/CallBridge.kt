package dev.watchlink.app

import android.telecom.Call
import android.telecom.CallAudioState
import android.telecom.CallEndpoint
import android.telecom.InCallService
import android.telecom.VideoProfile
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

    override fun onCreate() { super.onCreate(); active = this }
    override fun onDestroy() {
        active = null
        LinkRuntime.activeCalls.value = emptyList()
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
        LinkRuntime.send("call_state", JSONObject()
            .put("callId", id).put("state", state)
            .put("name", snapshot.displayName)
            .put("maskedNumber", masked)
            .put("audioRoute", snapshot.audioRoute), 30_000)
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
}
