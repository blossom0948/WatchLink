from __future__ import annotations

import tempfile
import unittest
import sqlite3
from pathlib import Path

import jwt
from cryptography.exceptions import InvalidTag
from cryptography.hazmat.primitives import serialization
from cryptography.hazmat.primitives.asymmetric import ec

from relay.apns_provider import APNsProviderToken
from relay.apns_security import AesGcmPushTokenCipher
from relay.durable_server import DurableRelayStore


class APNsCryptoTests(unittest.TestCase):
    def test_push_token_is_aes_gcm_sealed_and_survives_store_restart(self) -> None:
        key = bytes(range(32))
        cipher = AesGcmPushTokenCipher(key)
        apns_token = "ab" * 32
        with tempfile.TemporaryDirectory() as directory:
            database = Path(directory) / "relay.sqlite3"
            store = DurableRelayStore(database, push_token_cipher=cipher)
            pair_tokens = store.provision_pair("crypto-peer", ["galaxy", "watch"])
            store.register_push_token(pair_tokens["watch"], apns_token, "dev.watchlink.watch", "sandbox")
            stored = b"".join(Path(str(database) + suffix).read_bytes()
                              for suffix in ("", "-wal", "-shm") if Path(str(database) + suffix).exists())
            self.assertNotIn(apns_token.encode("ascii"), stored)
            restarted = DurableRelayStore(database, push_token_cipher=AesGcmPushTokenCipher(key))
            registration = restarted.push_registration_for_recipient(pair_tokens["galaxy"], "watch")
            self.assertEqual(registration.apns_token, apns_token)

    def test_aad_prevents_moving_a_token_between_topics_or_devices(self) -> None:
        cipher = AesGcmPushTokenCipher(bytes(range(32)))
        token = b"ab" * 32
        sealed = cipher.seal(token, b"pair-a/watch/topic-a")
        self.assertEqual(cipher.open(sealed, b"pair-a/watch/topic-a"), token)
        with self.assertRaises(InvalidTag):
            cipher.open(sealed, b"pair-b/watch/topic-a")

    def test_plaintext_legacy_registration_migrates_only_with_key(self) -> None:
        key = bytes(range(32))
        apns_token = "ef" * 32
        with tempfile.TemporaryDirectory() as directory:
            database = Path(directory) / "legacy.sqlite3"
            initial = DurableRelayStore(database)
            pair_tokens = initial.provision_pair("legacy-peer", ["galaxy", "watch"])
            with sqlite3.connect(database) as connection:
                connection.execute("PRAGMA foreign_keys=OFF")
                connection.execute("DROP TABLE push_registrations")
                connection.execute(
                    "CREATE TABLE push_registrations (peer_id TEXT NOT NULL, device_id TEXT NOT NULL, "
                    "apns_token TEXT NOT NULL, topic TEXT NOT NULL, environment TEXT NOT NULL, "
                    "updated_at_ms INTEGER NOT NULL, PRIMARY KEY(peer_id, device_id))"
                )
                connection.execute(
                    "INSERT INTO push_registrations VALUES (?, ?, ?, ?, ?, ?)",
                    ("legacy-peer", "watch", apns_token, "dev.watchlink.watch", "sandbox", 1_800_000_000_000),
                )

            with self.assertRaisesRegex(RuntimeError, "encrypted APNs token migration needs"):
                DurableRelayStore(database)
            with sqlite3.connect(database) as connection:
                self.assertIn("apns_token", {row[1] for row in connection.execute(
                    "PRAGMA table_info(push_registrations)")})

            migrated = DurableRelayStore(database, push_token_cipher=AesGcmPushTokenCipher(key))
            registration = migrated.push_registration_for_recipient(pair_tokens["galaxy"], "watch")
            self.assertEqual(registration.apns_token, apns_token)
            with migrated._connect() as connection:
                columns = {row[1] for row in connection.execute("PRAGMA table_info(push_registrations)")}
                connection.execute("PRAGMA wal_checkpoint(TRUNCATE)")
            self.assertIn("apns_token_ciphertext", columns)
            self.assertNotIn("apns_token", columns)
            stored = b"".join(Path(str(database) + suffix).read_bytes()
                              for suffix in ("", "-wal", "-shm") if Path(str(database) + suffix).exists())
            self.assertNotIn(apns_token.encode("ascii"), stored)

    def test_provider_token_is_es256_signed_and_refreshed_before_one_hour(self) -> None:
        private_key = ec.generate_private_key(ec.SECP256R1())
        pem = private_key.private_bytes(
            encoding=serialization.Encoding.PEM,
            format=serialization.PrivateFormat.PKCS8,
            encryption_algorithm=serialization.NoEncryption(),
        )
        now = [1_800_000_000]
        provider = APNsProviderToken("TEAMID1234", "KEYID1234", pem, now_seconds=lambda: now[0])
        first = provider.get()
        self.assertEqual(provider.get(), first)
        claims = jwt.decode(first, private_key.public_key(), algorithms=["ES256"], options={"verify_iat": False})
        headers = jwt.get_unverified_header(first)
        self.assertEqual(claims["iss"], "TEAMID1234")
        self.assertEqual(claims["iat"], now[0])
        self.assertEqual(headers["kid"], "KEYID1234")
        self.assertEqual(headers["alg"], "ES256")

        now[0] += 46 * 60
        second = provider.get()
        self.assertNotEqual(second, first)
        refreshed = jwt.decode(second, private_key.public_key(), algorithms=["ES256"], options={"verify_iat": False})
        self.assertEqual(refreshed["iat"], now[0])


if __name__ == "__main__":
    unittest.main(verbosity=2)
