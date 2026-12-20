import base64
import json
import threading
import unittest
from http.server import ThreadingHTTPServer
from urllib.request import Request, urlopen

from relay.server import RelayMessage, RelayStore, make_handler


class FakeClock:
    def __init__(self):
        self.value = 1_710_000_000_000

    def __call__(self):
        return self.value


class RelayStubTests(unittest.TestCase):
    def setUp(self):
        self.clock = FakeClock()
        self.store = RelayStore(self.clock)

    def test_opaque_payload_is_deduplicated_and_acknowledged(self):
        item = RelayMessage("watch-1", "m-1", self.clock() + 1000, b"ciphertext")
        self.assertTrue(self.store.enqueue(item))
        self.assertFalse(self.store.enqueue(item))
        self.assertEqual(self.store.poll("watch-1"), [item])
        self.assertTrue(self.store.acknowledge("watch-1", "m-1"))
        self.assertFalse(self.store.poll("watch-1"))

    def test_expired_and_invalid_messages_are_rejected(self):
        with self.assertRaises(ValueError):
            self.store.enqueue(RelayMessage("watch", "expired", self.clock(), b"cipher"))
        with self.assertRaises(ValueError):
            self.store.enqueue(RelayMessage("bad recipient", "m", self.clock() + 1000, b"cipher"))

    def test_local_http_round_trip(self):
        server = ThreadingHTTPServer(("127.0.0.1", 0), make_handler(self.store))
        thread = threading.Thread(target=server.serve_forever, daemon=True)
        thread.start()
        base = f"http://127.0.0.1:{server.server_port}"
        try:
            health = json.loads(urlopen(base + "/healthz").read())
            self.assertFalse(health["apns"])
            payload = {"recipient_id": "watch", "message_id": "m-http",
                       "expires_at_ms": self.clock() + 10_000,
                       "ciphertext_b64": base64.b64encode(b"opaque").decode()}
            request = Request(base + "/v1/messages", data=json.dumps(payload).encode(),
                              headers={"Content-Type": "application/json"}, method="POST")
            self.assertEqual(urlopen(request).status, 202)
            poll_body = Request(base + "/v1/poll", data=b'{"recipient_id":"watch"}',
                                headers={"Content-Type": "application/json"}, method="POST")
            result = json.loads(urlopen(poll_body).read())
            self.assertEqual(base64.b64decode(result["messages"][0]["ciphertext_b64"]), b"opaque")
            ack_body = Request(base + "/v1/ack", data=b'{"recipient_id":"watch","message_id":"m-http"}',
                               headers={"Content-Type": "application/json"}, method="POST")
            self.assertTrue(json.loads(urlopen(ack_body).read())["acknowledged"])
        finally:
            server.shutdown()
            server.server_close()


if __name__ == "__main__":
    unittest.main()
