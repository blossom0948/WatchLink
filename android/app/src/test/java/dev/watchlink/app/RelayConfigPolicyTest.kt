package dev.watchlink.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class RelayConfigPolicyTest {
    private fun config(
        baseUrl: String = "https://relay.example.test",
        pairId: String = "pair-1",
        localDeviceId: String = "galaxy",
        remoteDeviceId: String = "watch",
        bearerToken: String = "A".repeat(43),
    ) = RelayAppConfig(baseUrl, pairId, localDeviceId, remoteDeviceId, bearerToken)

    @Test fun acceptsTlsAndDebugLoopbackOnly() {
        assertTrue(RelayConfigPolicy.valid(config()))
        assertFalse(RelayConfigPolicy.valid(config("http://localhost:8766")))
        assertTrue(RelayConfigPolicy.valid(config("http://localhost:8766"), allowLocalHttp = true))
        assertTrue(RelayConfigPolicy.valid(config("http://10.0.2.2:8766"), allowLocalHttp = true))
        assertFalse(RelayConfigPolicy.valid(config("http://relay.example.test"), allowLocalHttp = true))
    }

    @Test fun rejectsCredentialUrlAndInvalidIdentity() {
        assertFalse(RelayConfigPolicy.valid(config("https://user:pass@relay.example.test")))
        assertFalse(RelayConfigPolicy.valid(config("https://relay.example.test?token=secret")))
        assertFalse(RelayConfigPolicy.valid(config(localDeviceId = "same", remoteDeviceId = "same")))
        assertFalse(RelayConfigPolicy.valid(config(bearerToken = "short")))
        assertFalse(RelayConfigPolicy.valid(config(pairId = "../pair")))
    }
}
