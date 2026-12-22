package dev.watchlink.app

import com.sun.net.httpserver.HttpServer
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.net.URLDecoder
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.util.Base64
import java.util.concurrent.CopyOnWriteArrayList

class RelayHttpClientTest {
    private data class CapturedRequest(val path: String, val authorization: String?, val body: String)

    @Test fun nativeClientCompletesAuthenticatedLoopbackHttpContract() {
        val captured = CopyOnWriteArrayList<CapturedRequest>()
        val token = "Wl_test_token_" + "7".repeat(40)
        val cipher = ByteArray(48) { (it * 7).toByte() }
        val encodedCipher = Base64.getEncoder().encodeToString(cipher)
        val now = System.currentTimeMillis()
        val server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/") { exchange ->
            val requestBody = exchange.requestBody.use { it.readBytes().toString(StandardCharsets.UTF_8) }
            val request = CapturedRequest(exchange.requestURI.toString(), exchange.requestHeaders.getFirst("Authorization"), requestBody)
            captured += request
            val response = when {
                exchange.requestURI.path == "/healthz" -> {
                    val nonce = exchange.requestURI.rawQuery.orEmpty().split("&")
                        .firstOrNull { it.startsWith("nonce=") }?.substringAfter('=')
                        ?.let { URLDecoder.decode(it, StandardCharsets.UTF_8) }.orEmpty()
                    JSONObject().put("ok", true).put("nonce", nonce)
                }
                exchange.requestURI.path == "/v1/envelopes" -> JSONObject()
                    .put("persisted", true).put("duplicate", false).put("sequence", 12)
                exchange.requestURI.path == "/v1/inbox" -> JSONObject().put("messages", org.json.JSONArray().put(
                    JSONObject().put("sequence", 12).put("logical_message_id", "message-1")
                        .put("sender_device_id", "watch").put("created_at_ms", now)
                        .put("expires_at_ms", now + 120_000).put("ciphertext_b64", encodedCipher)))
                exchange.requestURI.path == "/v1/acks" -> JSONObject().put("ok", true)
                exchange.requestURI.path == "/v1/revoke" -> JSONObject().put("revoked", true)
                else -> null
            }
            if (response == null) {
                exchange.sendResponseHeaders(404, -1)
                exchange.close()
                return@createContext
            }
            val bytes = response.toString().toByteArray(StandardCharsets.UTF_8)
            exchange.responseHeaders.set("Content-Type", "application/json")
            exchange.sendResponseHeaders(200, bytes.size.toLong())
            exchange.responseBody.use { it.write(bytes) }
        }
        server.start()
        try {
            val config = RelayAppConfig(
                "http://127.0.0.1:${server.address.port}", "pair-local", "galaxy", "watch", token,
            )
            assertTrue(RelayConfigPolicy.valid(config, allowLocalHttp = true))
            val client = RelayHttpClient()
            assertTrue(client.authenticatedProbe(config))

            val message = Protocol.message("notification", JSONObject().put("text", "private test text"))
                .put("id", "message-1").put("ttlMs", 120_000)
            val enqueue = client.enqueueCiphertext(config, message, cipher)
            assertEquals(12, enqueue.optInt("sequence"))
            val inbox = client.inbox(config, after = 11, limit = 10)
            assertEquals(1, inbox.size)
            assertEquals("message-1", inbox.single().logicalMessageId)
            assertTrue(inbox.single().ciphertext.contentEquals(cipher))
            client.acknowledge(config, inbox.single(), applied = true)
            assertTrue(client.revoke(config).optBoolean("revoked"))

            val envelopeRequest = captured.single { it.path == "/v1/envelopes" }
            assertEquals("Bearer $token", envelopeRequest.authorization)
            val envelope = JSONObject(envelopeRequest.body)
            assertEquals("watch", envelope.getString("recipient_device_id"))
            assertEquals("message-1", envelope.getString("logical_message_id"))
            assertEquals("alert", envelope.getString("notification_mode"))
            assertEquals(encodedCipher, envelope.getString("ciphertext_b64"))
            assertFalse(envelopeRequest.body.contains("private test text"))
            assertTrue(captured.filter { it.path.startsWith("/v1/") }
                .all { it.authorization == "Bearer $token" })
            assertTrue(captured.any { it.path.startsWith("/v1/acks") })
            assertTrue(captured.any { it.path == "/v1/revoke" })
        } finally {
            server.stop(0)
        }
    }

    @Test fun nativeClientRoundTripsActualPythonDurableRelay() {
        val root = repositoryRoot()
        val temp = Files.createTempDirectory("watchlink-native-relay-test").toFile()
        val database = File(temp, "relay.sqlite3")
        val python = """
            import json, sys
            from relay.durable_server import DurableRelayStore, create_server
            store = DurableRelayStore(sys.argv[1])
            tokens = store.provision_pair("native-contract-test", ["galaxy", "watch"])
            server = create_server(store, host="127.0.0.1", port=0)
            print(json.dumps({"port": server.server_address[1], "tokens": tokens}), flush=True)
            server.serve_forever()
        """.trimIndent()
        val process = ProcessBuilder("python3", "-c", python, database.absolutePath)
            .directory(root)
            .redirectErrorStream(true)
            .apply { environment()["PYTHONPATH"] = root.absolutePath }
            .start()
        try {
            val reader = BufferedReader(InputStreamReader(process.inputStream, StandardCharsets.UTF_8))
            val handshake = reader.readLine() ?: error("relay process failed: ${reader.readText()}")
            val startup = JSONObject(handshake)
            val baseUrl = "http://127.0.0.1:${startup.getInt("port")}"
            val tokens = startup.getJSONObject("tokens")
            val sender = RelayAppConfig(baseUrl, "native-contract-test", "galaxy", "watch",
                tokens.getString("galaxy"))
            val recipient = RelayAppConfig(baseUrl, "native-contract-test", "watch", "galaxy",
                tokens.getString("watch"))
            val client = RelayHttpClient()
            assertTrue(client.healthProbe(sender))
            assertTrue(client.authenticatedProbe(recipient))

            val cipher = ByteArray(64) { (it * 11 + 3).toByte() }
            val message = Protocol.message("notification", JSONObject()
                .put("title", "Synthetic test title").put("body", "synthetic private body"))
                .put("id", "native-relay-message").put("ttlMs", 120_000)
            val accepted = client.enqueueCiphertext(sender, message, cipher)
            assertTrue(accepted.optBoolean("persisted"))
            assertFalse(accepted.optBoolean("duplicate"))
            val inbox = client.inbox(recipient, limit = 10)
            assertEquals(1, inbox.size)
            assertEquals("native-relay-message", inbox.single().logicalMessageId)
            assertEquals("galaxy", inbox.single().senderDeviceId)
            assertTrue(inbox.single().ciphertext.contentEquals(cipher))
            assertTrue(client.acknowledge(recipient, inbox.single(), applied = true).optBoolean("acknowledged"))
            assertTrue(client.inbox(recipient, after = inbox.single().sequence, limit = 10).isEmpty())
            assertTrue(client.revoke(sender).optBoolean("revoked"))
        } finally {
            process.destroy()
            if (!process.waitFor(2, java.util.concurrent.TimeUnit.SECONDS)) process.destroyForcibly()
            temp.deleteRecursively()
        }
    }

    private fun repositoryRoot(): File {
        var current: File? = File(System.getProperty("user.dir") ?: ".").absoluteFile
        while (current != null) {
            if (File(current, "relay/durable_server.py").isFile) return current
            current = current.parentFile
        }
        error("Cannot locate the local WatchLink relay server")
    }
}
