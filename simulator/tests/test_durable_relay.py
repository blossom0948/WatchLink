from __future__ import annotations

import base64
import json
import os
import stat
import tempfile
import threading
import unittest
import urllib.error
import urllib.request
from pathlib import Path

from relay.durable_server import (
    AuthenticationError,
    CapacityError,
    ConflictError,
    DurableRelayStore,
    NotFoundError,
    PushWake,
    RelayError,
    create_server,
)


class TestPushTokenCipher:
    """Non-cryptographic test adapter. Production uses AesGcmPushTokenCipher."""

    def seal(self, plaintext: bytes, associated_data: bytes) -> bytes:
        return base64.urlsafe_b64encode(__import__("hashlib").sha256(associated_data).digest() + plaintext)

    def open(self, ciphertext: bytes, associated_data: bytes) -> bytes:
        decoded = base64.urlsafe_b64decode(ciphertext)
        digest, plaintext = decoded[:32], decoded[32:]
        if digest != __import__("hashlib").sha256(associated_data).digest():
            raise ValueError("test associated data mismatch")
        return plaintext


class FakeWakeProvider:
    """Test double only. It does not call APNs or assert device delivery."""

    def __init__(self) -> None:
        self.wakes: list[PushWake] = []

    def submit(self, wake: PushWake) -> str:
        self.wakes.append(wake)
        return "apns-accepted"


class DurableRelayStoreTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.database = Path(self.temp.name) / "relay.sqlite3"
        self.now = [1_800_000_000_000]
        self.store = DurableRelayStore(self.database, now_ms=lambda: self.now[0],
                                       push_token_cipher=TestPushTokenCipher())
        self.tokens = self.store.provision_pair("peer-a", ["galaxy", "watch"])

    def tearDown(self) -> None:
        self.temp.cleanup()

    def test_restart_recovers_ciphertext_and_only_hashes_tokens_are_stored(self) -> None:
        token = self.tokens["galaxy"]
        watch_token = self.tokens["watch"]
        ciphertext = bytes(range(64))
        result = self.store.enqueue(token, "watch", "logical-1", self.now[0], 60_000, ciphertext)
        self.assertTrue(result.accepted)
        hashes = self.store.stored_token_hashes()
        self.assertIn(__import__("hashlib").sha256(token.encode("ascii")).digest(), hashes)

        reopened = DurableRelayStore(self.database, now_ms=lambda: self.now[0])
        cursor, messages = reopened.inbox(watch_token)
        self.assertEqual(cursor, 0)
        self.assertEqual(len(messages), 1)
        self.assertEqual(messages[0].ciphertext, ciphertext)
        stored = self.database.read_bytes()
        self.assertNotIn(token.encode("ascii"), stored)
        self.assertNotIn(watch_token.encode("ascii"), stored)

    @unittest.skipUnless(os.name == "posix", "POSIX file mode check")
    def test_relay_database_and_parent_directory_are_private(self) -> None:
        database_mode = stat.S_IMODE(self.database.stat().st_mode)
        parent_mode = stat.S_IMODE(self.database.parent.stat().st_mode)
        self.assertEqual(database_mode & 0o077, 0)
        self.assertEqual(parent_mode & 0o077, 0)

    def test_duplicate_logical_message_is_idempotent_and_conflicts_are_rejected(self) -> None:
        first = self.store.enqueue(self.tokens["galaxy"], "watch", "logical-2", self.now[0], 60_000, b"opaque")
        duplicate = self.store.enqueue(self.tokens["galaxy"], "watch", "logical-2", self.now[0], 60_000, b"opaque")
        self.assertTrue(first.accepted)
        self.assertFalse(duplicate.accepted)
        self.assertEqual(first.sequence, duplicate.sequence)
        with self.assertRaises(ConflictError):
            self.store.enqueue(self.tokens["galaxy"], "watch", "logical-2", self.now[0], 60_000, b"changed")

    def test_ttl_expires_pending_rows_and_advances_device_cursor(self) -> None:
        self.store.enqueue(self.tokens["galaxy"], "watch", "logical-exp", self.now[0], 1000, b"opaque")
        self.now[0] += 1000
        cursor, messages = self.store.inbox(self.tokens["watch"])
        self.assertEqual((cursor, messages), (1, []))
        result = self.store.enqueue(self.tokens["galaxy"], "watch", "logical-next", self.now[0], 60_000, b"next")
        self.assertEqual(result.sequence, 2)
        cursor, messages = self.store.inbox(self.tokens["watch"], after=1)
        self.assertEqual(cursor, 1)
        self.assertEqual([item.sequence for item in messages], [2])

    def test_expired_message_behind_pending_item_does_not_break_cursor(self) -> None:
        sender = self.tokens["galaxy"]
        receiver = self.tokens["watch"]
        first = self.store.enqueue(sender, "watch", "still-live", self.now[0], 10_000, b"first")
        self.now[0] += 500
        self.store.enqueue(sender, "watch", "short-lived", self.now[0], 100, b"second")
        self.now[0] += 100
        cursor, messages = self.store.inbox(receiver)
        self.assertEqual(cursor, 0)
        self.assertEqual([item.logical_message_id for item in messages], ["still-live"])
        self.store.acknowledge(receiver, first.sequence, "still-live", "applied")
        cursor, messages = self.store.inbox(receiver)
        self.assertEqual(cursor, 2)
        self.assertEqual(messages, [])
        next_item = self.store.enqueue(sender, "watch", "after-expiry", self.now[0], 10_000, b"third")
        self.assertEqual(next_item.sequence, 3)
        self.assertEqual([item.sequence for item in self.store.inbox(receiver)[1]], [3])

    def test_pending_row_and_byte_limits_apply_per_peer(self) -> None:
        limited = DurableRelayStore(
            self.database,
            now_ms=lambda: self.now[0],
            max_pending_per_peer=2,
            max_pending_bytes_per_peer=5,
            max_pending_total=1,
            max_pending_bytes_total=6,
        )
        tokens = limited.provision_pair("peer-limits", ["phone", "watch"])
        limited.enqueue(tokens["phone"], "watch", "one", self.now[0], 60_000, b"1234")
        with self.assertRaises(CapacityError):
            limited.enqueue(tokens["phone"], "watch", "two", self.now[0], 60_000, b"xy")
        self.assertEqual(limited.pending_counts(tokens["phone"]), (1, 4))
        other = limited.provision_pair("peer-global-limit", ["phone-2", "watch-2"])
        with self.assertRaises(CapacityError):
            limited.enqueue(other["phone-2"], "watch-2", "three", self.now[0], 60_000, b"z")

    def test_acknowledgements_are_ordered_durable_and_idempotent(self) -> None:
        sender = self.tokens["galaxy"]
        receiver = self.tokens["watch"]
        one = self.store.enqueue(sender, "watch", "one", self.now[0], 60_000, b"one")
        two = self.store.enqueue(sender, "watch", "two", self.now[0], 60_000, b"two")
        with self.assertRaises(ConflictError):
            self.store.acknowledge(receiver, two.sequence, "two", "applied")
        acknowledged = self.store.acknowledge(receiver, one.sequence, "one", "applied")
        self.assertEqual(acknowledged.cursor, one.sequence)
        duplicate = self.store.acknowledge(receiver, one.sequence, "one", "applied")
        self.assertFalse(duplicate.acknowledged)
        self.assertEqual(duplicate.cursor, one.sequence)
        cursor, messages = self.store.inbox(receiver)
        self.assertEqual(cursor, one.sequence)
        self.assertEqual([item.logical_message_id for item in messages], ["two"])
        final = self.store.acknowledge(receiver, two.sequence, "two", "rejected")
        self.assertEqual(final.cursor, two.sequence)
        self.assertEqual(self.store.pending_counts(sender), (0, 0))

    def test_tokens_cannot_cross_peer_or_device_boundaries(self) -> None:
        other = self.store.provision_pair("peer-b", ["phone-b", "watch-b"])
        with self.assertRaises(NotFoundError):
            self.store.enqueue(self.tokens["galaxy"], "watch-b", "cross", self.now[0], 60_000, b"opaque")
        self.store.enqueue(self.tokens["galaxy"], "watch", "private", self.now[0], 60_000, b"opaque")
        self.assertEqual(self.store.inbox(other["watch-b"])[1], [])
        with self.assertRaises(NotFoundError):
            self.store.acknowledge(other["watch-b"], 1, "private", "applied")

    def test_revoke_wipes_pair_tokens_and_pending_ciphertext(self) -> None:
        sender = self.tokens["galaxy"]
        receiver = self.tokens["watch"]
        self.store.enqueue(sender, "watch", "private", self.now[0], 60_000, b"opaque")
        self.store.revoke_pair(receiver)
        with self.assertRaises(AuthenticationError):
            self.store.inbox(sender)
        with self.assertRaises(AuthenticationError):
            self.store.inbox(receiver)
        with self.assertRaises(ConflictError):
            self.store.provision_pair("peer-a", ["galaxy", "watch"])

    def test_wake_jobs_retry_with_backoff_and_survive_store_reopen(self) -> None:
        self.store.register_push_token(self.tokens["watch"], "ab" * 32, "dev.watchlink.watch", "sandbox")
        queued = self.store.enqueue(self.tokens["galaxy"], "watch", "wake-retry", self.now[0], 60_000, b"opaque")
        first = self.store.claim_due_wake_jobs()
        self.assertEqual(len(first), 1)
        self.assertEqual(first[0].attempts, 1)
        self.assertEqual(first[0].wake.sequence, queued.sequence)
        self.assertEqual(first[0].wake.push_type, "background")
        self.assertEqual(self.store.finish_wake_attempt(first[0].wake, "provider-retryable", first[0].attempts),
                         "provider-retryable")
        self.assertEqual(self.store.wake_job_state("peer-a", "watch", queued.sequence), "retry-scheduled")
        self.assertEqual(self.store.claim_due_wake_jobs(), [])

        self.now[0] += 5_000
        reopened = DurableRelayStore(self.database, now_ms=lambda: self.now[0],
                                     push_token_cipher=TestPushTokenCipher())
        second = reopened.claim_due_wake_jobs()
        self.assertEqual(len(second), 1)
        self.assertEqual(second[0].attempts, 2)
        reopened.finish_wake_attempt(second[0].wake, "apns-accepted", second[0].attempts)
        self.assertEqual(reopened.wake_job_state("peer-a", "watch", queued.sequence), "apns-accepted")

    def test_registration_requeues_pending_envelopes_after_missing_token(self) -> None:
        queued = self.store.enqueue(self.tokens["galaxy"], "watch", "wait-for-registration", self.now[0],
                                    60_000, b"opaque")
        self.assertEqual(self.store.claim_due_wake_jobs(), [])
        self.assertEqual(self.store.wake_job_state("peer-a", "watch", queued.sequence), "not-registered")
        self.store.register_push_token(self.tokens["watch"], "cd" * 32, "dev.watchlink.watch", "sandbox")
        retried = self.store.claim_due_wake_jobs()
        self.assertEqual(len(retried), 1)
        self.assertEqual(retried[0].wake.apns_token, "cd" * 32)

    def test_expired_apns_token_removes_registration_and_stops_retry(self) -> None:
        self.store.register_push_token(self.tokens["watch"], "ef" * 32, "dev.watchlink.watch", "sandbox")
        queued = self.store.enqueue(self.tokens["galaxy"], "watch", "expired-token", self.now[0], 60_000, b"opaque")
        job = self.store.claim_due_wake_jobs()[0]
        self.assertEqual(self.store.finish_wake_attempt(job.wake, "token-expired", job.attempts),
                         "reenrollment-required")
        self.assertIsNone(self.store.push_registration_for_recipient(self.tokens["galaxy"], "watch"))
        self.assertEqual(self.store.wake_job_state("peer-a", "watch", queued.sequence), "token-expired")

    def test_stale_provider_error_does_not_delete_a_rotated_token(self) -> None:
        self.store.register_push_token(self.tokens["watch"], "12" * 32, "dev.watchlink.watch", "sandbox")
        queued = self.store.enqueue(self.tokens["galaxy"], "watch", "rotate-race", self.now[0], 60_000, b"opaque")
        claimed = self.store.claim_due_wake_jobs()[0]
        self.store.register_push_token(self.tokens["watch"], "34" * 32, "dev.watchlink.watch", "sandbox")
        self.store.finish_wake_attempt(claimed.wake, "token-expired", claimed.attempts)
        current = self.store.push_registration_for_recipient(self.tokens["galaxy"], "watch")
        self.assertEqual(current.apns_token, "34" * 32)
        retried = self.store.claim_due_wake_jobs()
        self.assertEqual(len(retried), 1)
        self.assertEqual(retried[0].wake.apns_token, "34" * 32)
        self.assertEqual(retried[0].wake.sequence, queued.sequence)

    def test_invalid_input_and_self_delivery_are_rejected(self) -> None:
        with self.assertRaises(RelayError):
            self.store.enqueue(self.tokens["galaxy"], "watch", "bad", self.now[0], 0, b"x")
        with self.assertRaises(RelayError):
            self.store.enqueue(self.tokens["galaxy"], "watch", "bad", self.now[0], 60_000, b"")
        with self.assertRaises(RelayError):
            self.store.enqueue(self.tokens["galaxy"], "galaxy", "self", self.now[0], 60_000, b"x")
        with self.assertRaises(AuthenticationError):
            self.store.inbox("incorrect-token-value")


class DurableRelayHttpTests(unittest.TestCase):
    def setUp(self) -> None:
        self.temp = tempfile.TemporaryDirectory()
        self.now = [1_800_000_000_000]
        self.database = Path(self.temp.name) / "http.sqlite3"
        self.cipher = TestPushTokenCipher()
        self.store = DurableRelayStore(self.database, now_ms=lambda: self.now[0],
                                       push_token_cipher=self.cipher)
        self.tokens = self.store.provision_pair("http-peer", ["galaxy", "watch"])
        self.provider = FakeWakeProvider()
        self.server = create_server(self.store, wake_provider=self.provider)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.base_url = f"http://127.0.0.1:{self.server.server_address[1]}"

    def tearDown(self) -> None:
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=2)
        self.temp.cleanup()

    def _request(self, method: str, path: str, body: bytes | None = None, token: str | None = None,
                 content_type: str = "application/json") -> tuple[int, dict[str, object]]:
        headers = {"Content-Type": content_type} if body is not None else {}
        if token is not None:
            headers["Authorization"] = f"Bearer {token}"
        request = urllib.request.Request(self.base_url + path, data=body, method=method, headers=headers)
        try:
            response = urllib.request.urlopen(request, timeout=3)
        except urllib.error.HTTPError as error:
            response = error
        return response.status, json.loads(response.read().decode("utf-8"))

    @staticmethod
    def _json(value: dict[str, object]) -> bytes:
        return json.dumps(value, separators=(",", ":")).encode("utf-8")

    def test_authenticated_envelope_inbox_ack_and_fake_wake_flow(self) -> None:
        apns_token = "ab" * 32
        registration = {
            "apns_token": apns_token,
            "topic": "dev.watchlink.watch",
            "environment": "sandbox",
        }
        status, registered = self._request("POST", "/v1/register", self._json(registration), self.tokens["watch"])
        self.assertEqual(status, 201)
        self.assertEqual(registered["registered"], True)
        self.assertEqual(registered["environment"], "sandbox")
        stored_files = [Path(str(self.database) + suffix) for suffix in ("", "-wal", "-shm")]
        stored_bytes = b"".join(path.read_bytes() for path in stored_files if path.exists())
        self.assertNotIn(apns_token.encode("ascii"), stored_bytes)

        ciphertext = b"opaque-ciphertext"
        body = {
            "recipient_device_id": "watch",
            "logical_message_id": "http-1",
            "created_at_ms": self.now[0],
            "ttl_ms": 60_000,
            "ciphertext_b64": base64.b64encode(ciphertext).decode("ascii"),
            "notification_mode": "alert",
        }
        status, accepted = self._request("POST", "/v1/envelopes", self._json(body), self.tokens["galaxy"])
        self.assertEqual(status, 202)
        self.assertTrue(accepted["persisted"])
        self.assertEqual(accepted["wake_provider_state"], "apns-accepted")
        self.assertNotIn("delivered", accepted)
        self.assertNotIn("displayed", accepted)
        self.assertEqual(len(self.provider.wakes), 1)
        self.assertNotIn("ciphertext", self.provider.wakes[0].__dict__)
        wake = self.provider.wakes[0]
        self.assertEqual(wake.apns_token, apns_token)
        self.assertEqual(wake.topic, "dev.watchlink.watch")
        self.assertEqual(wake.environment, "sandbox")
        self.assertEqual(wake.push_type, "alert")
        self.assertNotIn(apns_token, repr(wake))

        status, duplicate = self._request("POST", "/v1/envelopes", self._json(body), self.tokens["galaxy"])
        self.assertEqual(status, 200)
        self.assertTrue(duplicate["duplicate"])
        self.assertEqual(len(self.provider.wakes), 1)

        status, inbox = self._request("GET", "/v1/inbox?after=0", token=self.tokens["watch"])
        self.assertEqual(status, 200)
        self.assertEqual(inbox["cursor"], 0)
        item = inbox["messages"][0]
        self.assertEqual(base64.b64decode(item["ciphertext_b64"]), ciphertext)
        ack = {"sequence": item["sequence"], "logical_message_id": "http-1", "result": "applied"}
        status, result = self._request("POST", "/v1/acks", self._json(ack), self.tokens["watch"])
        self.assertEqual(status, 200)
        self.assertEqual(result["cursor"], 1)
        status, empty = self._request("GET", "/v1/inbox", token=self.tokens["watch"])
        self.assertEqual(status, 200)
        self.assertEqual(empty["messages"], [])

    def test_push_registration_rotates_per_device_and_pair_revoke_removes_it(self) -> None:
        first = {"apns_token": "11" * 32, "topic": "dev.watchlink.watch", "environment": "sandbox"}
        second = {"apns_token": "22" * 32, "topic": "dev.watchlink.watch", "environment": "production"}
        self.assertEqual(self._request("POST", "/v1/register", self._json(first), self.tokens["watch"])[0], 201)
        self.assertEqual(self._request("POST", "/v1/register", self._json(second), self.tokens["watch"])[0], 201)
        reopened = DurableRelayStore(self.database, now_ms=lambda: self.now[0], push_token_cipher=self.cipher)
        registration = reopened.push_registration_for_recipient(self.tokens["galaxy"], "watch")
        self.assertIsNotNone(registration)
        self.assertEqual(registration.apns_token, second["apns_token"])
        self.assertEqual(registration.environment, "production")
        with reopened._connect() as connection:
            encoded = connection.execute(
                "SELECT apns_token_ciphertext FROM push_registrations WHERE peer_id=? AND device_id=?",
                ("http-peer", "watch"),
            ).fetchone()[0]
        self.assertNotIn(second["apns_token"].encode("ascii"), bytes(encoded))

        status, revoked = self._request("POST", "/v1/revoke", self._json({}), self.tokens["galaxy"])
        self.assertEqual(status, 200)
        self.assertTrue(revoked["revoked"])
        with self.store._connect() as connection:
            remaining = connection.execute(
                "SELECT 1 FROM push_registrations WHERE peer_id=? AND device_id=?", ("peer-a", "watch")
            ).fetchone()
        self.assertIsNone(remaining)

    def test_envelope_is_durable_when_recipient_has_no_push_registration(self) -> None:
        value = {
            "recipient_device_id": "watch",
            "logical_message_id": "without-push-token",
            "created_at_ms": self.now[0],
            "ttl_ms": 60_000,
            "ciphertext_b64": base64.b64encode(b"opaque").decode("ascii"),
        }
        status, accepted = self._request("POST", "/v1/envelopes", self._json(value), self.tokens["galaxy"])
        self.assertEqual(status, 202)
        self.assertTrue(accepted["persisted"])
        self.assertEqual(accepted["wake_provider_state"], "not-registered")
        self.assertEqual(self.provider.wakes, [])
        self.assertEqual(len(self.store.inbox(self.tokens["watch"])[1]), 1)

    def test_push_registration_rejects_invalid_token_topic_and_environment(self) -> None:
        cases = [
            {"apns_token": "short", "topic": "dev.watchlink.watch", "environment": "sandbox"},
            {"apns_token": "33" * 32, "topic": "bad topic", "environment": "sandbox"},
            {"apns_token": "44" * 32, "topic": "dev.watchlink.watch", "environment": "local"},
        ]
        for value in cases:
            status, result = self._request("POST", "/v1/register", self._json(value), self.tokens["watch"])
            self.assertEqual(status, 400)
            self.assertIn("error", result)

    def test_apns_token_length_is_opaque_and_not_fixed_to_32_bytes(self) -> None:
        short_token = "a1b2c3d4"
        registration = {
            "apns_token": short_token,
            "topic": "dev.watchlink.watch",
            "environment": "sandbox",
        }
        status, response = self._request("POST", "/v1/register", self._json(registration), self.tokens["watch"])
        self.assertEqual(status, 201)
        self.assertTrue(response["registered"])
        stored = self.store.push_registration_for_recipient(self.tokens["galaxy"], "watch")
        self.assertEqual(stored.apns_token, short_token)

    def test_http_auth_json_base64_size_and_token_revocation(self) -> None:
        status, _ = self._request("GET", "/v1/inbox")
        self.assertEqual(status, 401)
        status, _ = self._request("POST", "/v1/envelopes", b"{", self.tokens["galaxy"])
        self.assertEqual(status, 400)
        status, _ = self._request("POST", "/v1/envelopes", b'{"x":1,"x":2}', self.tokens["galaxy"])
        self.assertEqual(status, 400)
        status, _ = self._request("POST", "/v1/envelopes", b"{}", self.tokens["galaxy"], content_type="text/plain")
        self.assertEqual(status, 400)
        invalid_base64 = {
            "recipient_device_id": "watch", "logical_message_id": "bad-b64",
            "created_at_ms": self.now[0], "ttl_ms": 60_000, "ciphertext_b64": "%%%!",
        }
        status, _ = self._request("POST", "/v1/envelopes", self._json(invalid_base64), self.tokens["galaxy"])
        self.assertEqual(status, 400)
        self.assertEqual(self.store.pending_counts(self.tokens["galaxy"]), (0, 0))

        status, revoked = self._request("POST", "/v1/revoke", self._json({}), self.tokens["watch"])
        self.assertEqual(status, 200)
        self.assertTrue(revoked["revoked"])
        status, _ = self._request("GET", "/v1/inbox", token=self.tokens["galaxy"])
        self.assertEqual(status, 401)

    def test_public_bind_is_rejected_without_explicit_tls_test_config(self) -> None:
        with self.assertRaises(ValueError):
            create_server(self.store, host="0.0.0.0")

    def test_health_probe_echoes_only_a_bounded_nonce(self) -> None:
        status, health = self._request("GET", "/healthz?nonce=0123456789abcdef-01234567")
        self.assertEqual(status, 200)
        self.assertEqual(health["nonce"], "0123456789abcdef-01234567")
        status, invalid = self._request("GET", "/healthz?nonce=short")
        self.assertEqual(status, 400)
        self.assertEqual(invalid["error"], "invalid_nonce")
        with self.assertRaises(ValueError):
            create_server(self.store, host="192.0.2.10", allow_non_loopback_for_tests=True)


if __name__ == "__main__":
    unittest.main()
