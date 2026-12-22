from __future__ import annotations

import json
import unittest

from relay.apns_provider import APNsWakeProvider, PRODUCTION_HOST, SANDBOX_HOST
from relay.durable_server import PushWake


class FakeAPNsTransport:
    def __init__(self, status: int = 200, body: bytes = b"", raises: bool = False) -> None:
        self.status = status
        self.body = body
        self.raises = raises
        self.calls: list[tuple[str, dict[str, str], dict[str, object]]] = []

    def post(self, url: str, *, headers: dict[str, str], json_body: dict[str, object]) -> tuple[int, bytes]:
        if self.raises:
            raise TimeoutError("test timeout")
        self.calls.append((url, headers, json_body))
        return self.status, self.body


def wake(environment: str = "sandbox", expires_at_ms: int = 2_000_000) -> PushWake:
    return PushWake("pair-1", "watch", "message-1", "ab" * 32,
                    "dev.watchlink.watch", environment, expires_at_ms)


class APNsWakeProviderTests(unittest.TestCase):
    def test_sends_content_free_background_push_with_topic_and_expiry(self) -> None:
        transport = FakeAPNsTransport(200)
        provider = APNsWakeProvider(lambda: "provider-test-jwt", transport, now_seconds=lambda: 1_000)
        self.assertEqual(provider.submit(wake()), "apns-accepted")
        url, headers, body = transport.calls[0]
        self.assertEqual(url, SANDBOX_HOST + "/3/device/" + "ab" * 32)
        self.assertEqual(headers["authorization"], "bearer provider-test-jwt")
        self.assertEqual(headers["apns-topic"], "dev.watchlink.watch")
        self.assertEqual(headers["apns-push-type"], "background")
        self.assertEqual(headers["apns-priority"], "5")
        self.assertEqual(headers["apns-expiration"], "2000")
        self.assertEqual(len(headers["apns-collapse-id"]), 32)
        self.assertEqual(body, {"aps": {"content-available": 1}})
        self.assertNotIn("ciphertext", json.dumps(body))
        self.assertLess(len(json.dumps(body, separators=(",", ":")).encode("utf-8")), 4_096)

    def test_environment_and_provider_responses_are_classified(self) -> None:
        production = FakeAPNsTransport(200)
        self.assertEqual(APNsWakeProvider(lambda: "jwt", production, lambda: 1).submit(
            wake("production")), "apns-accepted")
        self.assertTrue(production.calls[0][0].startswith(PRODUCTION_HOST))
        cases = [
            (410, b"{}", "token-expired"),
            (429, b"{}", "provider-rate-limited"),
            (503, b"{}", "provider-retryable"),
            (403, b"{}", "provider-auth-failed"),
            (400, b'{"reason":"BadDeviceToken"}', "invalid-token"),
            (400, b'{"reason":"DeviceTokenNotForTopic"}', "invalid-token"),
            (400, b'{"reason":"PayloadTooLarge"}', "provider-rejected"),
        ]
        for status, body, expected in cases:
            with self.subTest(status=status, body=body):
                transport = FakeAPNsTransport(status, body)
                provider = APNsWakeProvider(lambda: "jwt", transport, lambda: 1)
                self.assertEqual(provider.submit(wake()), expected)

    def test_alert_push_is_generic_and_carries_only_opaque_message_id(self) -> None:
        transport = FakeAPNsTransport(200)
        provider = APNsWakeProvider(lambda: "jwt", transport, now_seconds=lambda: 1_000)
        alert = PushWake("pair-1", "watch", "opaque-id-1", "ab" * 32,
                         "dev.watchlink.watch", "sandbox", 2_000_000, push_type="alert")
        self.assertEqual(provider.submit(alert), "apns-accepted")
        _, headers, body = transport.calls[0]
        self.assertEqual(headers["apns-push-type"], "alert")
        self.assertEqual(headers["apns-priority"], "10")
        self.assertEqual(body["aps"]["alert"], {"title": "WatchLink", "body": "새 알림이 도착했습니다."})
        self.assertEqual(body["watchlink_message_id"], "opaque-id-1")
        encoded = json.dumps(body, ensure_ascii=False)
        self.assertNotIn("private-app-name", encoded)
        self.assertNotIn("sensitive-notification-body", encoded)
        self.assertLess(len(encoded.encode("utf-8")), 4_096)

    def test_expired_or_unregistered_wake_is_not_sent(self) -> None:
        expired_transport = FakeAPNsTransport()
        expired_provider = APNsWakeProvider(lambda: "jwt", expired_transport, lambda: 2_000)
        self.assertEqual(expired_provider.submit(wake(expires_at_ms=1_999_000)), "expired")
        self.assertEqual(expired_transport.calls, [])

        missing = PushWake("pair-1", "watch", "message-2")
        self.assertEqual(expired_provider.submit(missing), "not-registered")
        self.assertEqual(expired_transport.calls, [])

    def test_transport_failure_is_retryable_and_does_not_expose_token_in_repr(self) -> None:
        provider = APNsWakeProvider(lambda: "jwt", FakeAPNsTransport(raises=True), lambda: 1)
        item = wake()
        self.assertEqual(provider.submit(item), "provider-retryable")
        self.assertNotIn(item.apns_token, repr(item))


if __name__ == "__main__":
    unittest.main()
