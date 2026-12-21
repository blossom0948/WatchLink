package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CompanionBindingPolicyTest {
    @Test fun unrelatedOrStaleAssociationsCannotAuthorizeWatchCallControl() {
        assertFalse(CompanionBindingPolicy.matchesActivePeer(null, listOf("AA:BB:CC:DD:EE:FF")))
        assertFalse(CompanionBindingPolicy.matchesActivePeer("11:22:33:44:55:66", listOf("AA:BB:CC:DD:EE:FF")))
        assertFalse(CompanionBindingPolicy.matchesActivePeer(" ", listOf("AA:BB:CC:DD:EE:FF")))
    }

    @Test fun onlyCurrentAuthenticatedPeerAddressMatchesAssociation() {
        assertTrue(CompanionBindingPolicy.matchesActivePeer(
            "aa:bb:cc:dd:ee:ff",
            listOf("11:22:33:44:55:66", "AA:BB:CC:DD:EE:FF"),
        ))
    }
}
