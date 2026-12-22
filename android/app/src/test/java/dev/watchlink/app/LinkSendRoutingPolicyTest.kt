package dev.watchlink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LinkSendRoutingPolicyTest {
    @Test fun missingServiceStoresMessageInDurableOutboxPath() {
        var serviceCalls = 0
        val durableMessages = mutableListOf<String>()

        val accepted = LinkSendRoutingPolicy.dispatch(
            serviceAvailable = false,
            sendThroughService = { serviceCalls++; false },
            enqueueDurably = { durableMessages += "notification"; true },
        )

        assertTrue(accepted)
        assertEquals(0, serviceCalls)
        assertEquals(listOf("notification"), durableMessages)
    }

    @Test fun activeServiceFailureDoesNotDuplicateMessageIntoFallbackQueue() {
        var serviceCalls = 0
        var durableCalls = 0
        val accepted = LinkSendRoutingPolicy.dispatch(
            serviceAvailable = true,
            sendThroughService = { serviceCalls++; false },
            enqueueDurably = { durableCalls++; true },
        )

        assertFalse(accepted)
        assertEquals(1, serviceCalls)
        assertEquals(0, durableCalls)
    }

    @Test fun fastPeerReceiptStillMeansTheMessageWasAccepted() {
        assertTrue(LinkSendRoutingPolicy.wasAccepted(SendTicketStage.PEER_RECEIVED))
        assertTrue(LinkSendRoutingPolicy.wasAccepted(SendTicketStage.REMOTE_RESULT))
        assertFalse(LinkSendRoutingPolicy.wasAccepted(SendTicketStage.REJECTED))
        assertFalse(LinkSendRoutingPolicy.wasAccepted(SendTicketStage.EXPIRED))
    }
}
