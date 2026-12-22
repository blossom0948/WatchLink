package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GattTransportPhaseTest {
    @Test fun phaseModelContainsEveryPairingAndTransportBoundary() {
        assertEquals(
            listOf("STOPPED", "PERMISSION_REQUIRED", "RADIO_UNAVAILABLE", "SCANNING", "ADVERTISING", "CONNECTING", "RADIO_CONNECTED",
                "SERVICES_DISCOVERED", "SAS_PENDING", "AUTHENTICATED", "READY", "RETRY_WAIT"),
            GattTransportPhase.entries.map { it.name },
        )
    }

    @Test fun onlyProtocolReceiptStatusesCanAdvancePeerReceipt() {
        assertTrue(AppReceiptPolicy.isValid("received"))
        assertTrue(AppReceiptPolicy.isValid("duplicate"))
        assertFalse(AppReceiptPolicy.isValid("applied"))
        assertFalse(AppReceiptPolicy.isValid("accepted"))
        assertFalse(AppReceiptPolicy.isValid(""))
        assertFalse(AppReceiptPolicy.isValid(null))
        assertTrue(AppReceiptPolicy.isValid(null, appAckV1 = false))
        assertFalse(AppReceiptPolicy.isValid("applied", appAckV1 = false))
    }

    @Test fun readyRequiresTheMatchingPersistedPingReceipt() {
        assertTrue(TransportReadinessPolicy.shouldMarkReady("probe-1", "probe-1", true, "received"))
        assertTrue(TransportReadinessPolicy.shouldMarkReady("probe-1", "probe-1", true, "duplicate"))
        assertFalse(TransportReadinessPolicy.shouldMarkReady("probe-1", "other", true, "received"))
        assertFalse(TransportReadinessPolicy.shouldMarkReady("probe-1", "probe-1", false, "received"))
        assertFalse(TransportReadinessPolicy.shouldMarkReady("probe-1", "probe-1", true, "applied"))
        assertFalse(TransportReadinessPolicy.shouldMarkReady(null, "probe-1", true, "received"))
        assertTrue(TransportReadinessPolicy.shouldMarkReady("legacy-probe", "legacy-probe", true, null,
            appAckV1 = false))
    }

    @Test fun onlyReceiptConfirmedReadyPhaseUsesConnectedPresentation() {
        val ready = GattTransportPresentationPolicy.forPhase(GattTransportPhase.READY)
        assertEquals("Galaxy와 데이터 연결됨", ready.label)
        assertTrue(ready.isReady)

        GattTransportPhase.entries.filterNot { it == GattTransportPhase.READY }.forEach { phase ->
            assertFalse("$phase must not look connected", GattTransportPresentationPolicy.forPhase(phase).isReady)
        }
        assertEquals("보안 연결 · 통신 확인 중",
            GattTransportPresentationPolicy.forPhase(GattTransportPhase.AUTHENTICATED).label)
    }
}
