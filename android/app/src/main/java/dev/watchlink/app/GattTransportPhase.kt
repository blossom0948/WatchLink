package dev.watchlink.app

/** Internal GATT lifecycle phase, separate from localized UI status text. */
enum class GattTransportPhase {
    STOPPED,
    PERMISSION_REQUIRED,
    RADIO_UNAVAILABLE,
    SCANNING,
    ADVERTISING,
    CONNECTING,
    RADIO_CONNECTED,
    SERVICES_DISCOVERED,
    SAS_PENDING,
    AUTHENTICATED,
    READY,
    RETRY_WAIT,
}

data class GattTransportPresentation(val label: String, val isReady: Boolean)

object GattTransportPresentationPolicy {
    fun forPhase(phase: GattTransportPhase): GattTransportPresentation = when (phase) {
        GattTransportPhase.READY -> GattTransportPresentation("Galaxy와 데이터 연결됨", true)
        GattTransportPhase.PERMISSION_REQUIRED -> GattTransportPresentation("Bluetooth 권한 필요", false)
        GattTransportPhase.RADIO_UNAVAILABLE -> GattTransportPresentation("Bluetooth 사용 불가", false)
        GattTransportPhase.SCANNING -> GattTransportPresentation("워치 검색 중", false)
        GattTransportPhase.ADVERTISING -> GattTransportPresentation("워치 연결 대기 중", false)
        GattTransportPhase.CONNECTING -> GattTransportPresentation("워치 연결 중", false)
        GattTransportPhase.RADIO_CONNECTED -> GattTransportPresentation("Bluetooth 연결 · 서비스 확인 중", false)
        GattTransportPhase.SERVICES_DISCOVERED -> GattTransportPresentation("서비스 확인 · 보안 연결 대기", false)
        GattTransportPhase.SAS_PENDING -> GattTransportPresentation("보안 코드 승인 대기", false)
        GattTransportPhase.AUTHENTICATED -> GattTransportPresentation("보안 연결 · 통신 확인 중", false)
        GattTransportPhase.RETRY_WAIT -> GattTransportPresentation("연결 재시도 대기", false)
        GattTransportPhase.STOPPED -> GattTransportPresentation("연결되지 않음", false)
    }
}

object AppReceiptPolicy {
    private val acceptedStatuses = setOf("received", "duplicate")

    fun isValid(status: String?, appAckV1: Boolean = true): Boolean =
        status in acceptedStatuses || (!appAckV1 && status == null)
}

object TransportReadinessPolicy {
    fun shouldMarkReady(
        pendingProbeID: String?,
        acknowledgedID: String?,
        outboxItemRemoved: Boolean,
        status: String?,
        appAckV1: Boolean = true,
    ): Boolean = !pendingProbeID.isNullOrBlank() && pendingProbeID == acknowledgedID &&
        outboxItemRemoved && AppReceiptPolicy.isValid(status, appAckV1)
}
