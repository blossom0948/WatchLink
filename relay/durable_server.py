"""Local durable relay prototype for opaque WatchLink E2EE envelopes.

The optional APNs integration sends content-free background wakes after
envelopes are stored. APNs acceptance is not a device-delivery receipt. Pair
provisioning remains an out-of-band operation after trusted WatchLink pairing.
"""

from __future__ import annotations

import base64
import argparse
import hashlib
import hmac
import ipaddress
import json
import os
import re
import secrets
import sqlite3
import ssl
import threading
import time
from contextlib import contextmanager
from dataclasses import dataclass, field
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Callable, Iterator, Protocol
from urllib.parse import parse_qs, urlsplit
from relay.apns_security import PushTokenCipher
from relay.apns_security import AesGcmPushTokenCipher

MAX_REQUEST_BYTES = 12_288
MAX_CIPHERTEXT_BYTES = 8_192
MAX_TTL_MS = 7 * 24 * 60 * 60 * 1000
MAX_INBOX_PAGE = 100
MAX_IDENTIFIER_BYTES = 128
IDENTIFIER_PATTERN = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")
TOKEN_PATTERN = re.compile(r"^[A-Za-z0-9_-]{40,128}$")
# APNs tokens are opaque and their byte length may change. Require complete
# hexadecimal bytes, while keeping only an upper bound for request safety.
APNS_TOKEN_PATTERN = re.compile(r"^(?:[A-Fa-f0-9]{2}){1,256}$")
APNS_TOPIC_PATTERN = re.compile(r"^[A-Za-z0-9-]+(?:\.[A-Za-z0-9-]+)+$")


class RelayError(Exception):
    """Safe error suitable for a small API response."""

    status = 400
    code = "invalid_request"


class AuthenticationError(RelayError):
    status = 401
    code = "unauthorized"


class NotFoundError(RelayError):
    status = 404
    code = "not_found"


class ConflictError(RelayError):
    status = 409
    code = "conflict"


class CapacityError(RelayError):
    status = 429
    code = "queue_capacity"


class PayloadTooLargeError(RelayError):
    status = 413
    code = "payload_too_large"


class StorageUnavailableError(RelayError):
    status = 503
    code = "storage_unavailable"


def _valid_identifier(value: object, label: str) -> str:
    if not isinstance(value, str) or not IDENTIFIER_PATTERN.fullmatch(value):
        raise RelayError(f"invalid_{label}")
    if len(value.encode("utf-8")) > MAX_IDENTIFIER_BYTES:
        raise RelayError(f"invalid_{label}")
    return value


def _valid_integer(value: object, label: str, minimum: int = 0, maximum: int | None = None) -> int:
    if not isinstance(value, int) or isinstance(value, bool) or value < minimum:
        raise RelayError(f"invalid_{label}")
    if maximum is not None and value > maximum:
        raise RelayError(f"invalid_{label}")
    return value


def _reject_duplicate_json_keys(pairs: list[tuple[str, object]]) -> dict[str, object]:
    result: dict[str, object] = {}
    for key, value in pairs:
        if key in result:
            raise RelayError("duplicate_json_key")
        result[key] = value
    return result


@dataclass(frozen=True)
class Envelope:
    sequence: int
    logical_message_id: str
    sender_device_id: str
    created_at_ms: int
    expires_at_ms: int
    ciphertext: bytes


@dataclass(frozen=True)
class Principal:
    peer_id: str
    device_id: str


@dataclass(frozen=True)
class EnqueueResult:
    accepted: bool
    sequence: int
    expires_at_ms: int


@dataclass(frozen=True)
class AckResult:
    acknowledged: bool
    cursor: int


@dataclass(frozen=True)
class PushWake:
    """Generic wake metadata only. Never contains message content or ciphertext."""

    peer_id: str
    recipient_device_id: str
    logical_message_id: str
    apns_token: str | None = field(default=None, repr=False)
    topic: str | None = None
    environment: str | None = None
    expires_at_ms: int | None = None
    sequence: int | None = None
    registration_ciphertext: bytes | None = field(default=None, repr=False)
    push_type: str = "background"


@dataclass(frozen=True)
class PushRegistration:
    """APNs routing data. The token is intentionally omitted from repr output."""

    peer_id: str
    device_id: str
    apns_token: str = field(repr=False)
    topic: str
    environment: str
    updated_at_ms: int


@dataclass(frozen=True)
class WakeJob:
    wake: PushWake
    attempts: int


class WakeProvider(Protocol):
    def submit(self, wake: PushWake) -> str:
        """Return provider submission state, never a delivery/read receipt."""


class DurableRelayStore:
    """SQLite-backed, per-pair encrypted-payload queue.

    Access tokens are random 256-bit values. The database stores only SHA-256
    hashes of those tokens. Ciphertext is treated as opaque bytes and is never
    parsed, logged, or returned in plaintext form.
    """

    def __init__(
        self,
        database_path: str | os.PathLike[str],
        now_ms: Callable[[], int] | None = None,
        *,
        max_pending_per_peer: int = 500,
        max_pending_bytes_per_peer: int = 2 * 1024 * 1024,
        max_pending_total: int = 5_000,
        max_pending_bytes_total: int = 16 * 1024 * 1024,
        max_dedup_rows_per_peer: int = 10_000,
        push_token_cipher: PushTokenCipher | None = None,
    ) -> None:
        self.database_path = os.fspath(database_path)
        if self.database_path == ":memory:":
            raise ValueError("a file-backed database is required for restart-safe storage")
        self.now_ms = now_ms or (lambda: int(time.time() * 1000))
        self.max_pending_per_peer = max_pending_per_peer
        self.max_pending_bytes_per_peer = max_pending_bytes_per_peer
        self.max_pending_total = max_pending_total
        self.max_pending_bytes_total = max_pending_bytes_total
        self.max_dedup_rows_per_peer = max_dedup_rows_per_peer
        self.push_token_cipher = push_token_cipher
        self._lock = threading.RLock()
        parent = os.path.dirname(os.path.abspath(self.database_path))
        os.makedirs(parent, mode=0o700, exist_ok=True)
        try:
            os.chmod(parent, 0o700)
        except OSError:
            pass
        if not os.path.exists(self.database_path):
            descriptor = os.open(self.database_path, os.O_CREAT | os.O_EXCL | os.O_WRONLY, 0o600)
            os.close(descriptor)
        try:
            os.chmod(self.database_path, 0o600)
        except OSError:
            pass
        self._initialize()
        for suffix in ("-wal", "-shm"):
            try:
                os.chmod(self.database_path + suffix, 0o600)
            except OSError:
                pass

    @contextmanager
    def _connect(self) -> Iterator[sqlite3.Connection]:
        connection = sqlite3.connect(self.database_path, timeout=5.0, isolation_level=None)
        connection.row_factory = sqlite3.Row
        connection.execute("PRAGMA foreign_keys=ON")
        connection.execute("PRAGMA busy_timeout=5000")
        connection.execute("PRAGMA synchronous=FULL")
        connection.execute("PRAGMA secure_delete=ON")
        try:
            yield connection
        finally:
            connection.close()
            for path in (self.database_path, self.database_path + "-wal", self.database_path + "-shm"):
                try:
                    os.chmod(path, 0o600)
                except OSError:
                    pass

    def _initialize(self) -> None:
        with self._lock, self._connect() as connection:
            connection.execute("PRAGMA journal_mode=WAL")
            connection.executescript(
                """
                CREATE TABLE IF NOT EXISTS peers (
                    peer_id TEXT PRIMARY KEY,
                    revoked INTEGER NOT NULL DEFAULT 0 CHECK (revoked IN (0, 1)),
                    created_at_ms INTEGER NOT NULL
                );
                CREATE TABLE IF NOT EXISTS credentials (
                    token_hash BLOB PRIMARY KEY,
                    peer_id TEXT NOT NULL REFERENCES peers(peer_id) ON DELETE CASCADE,
                    device_id TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    UNIQUE(peer_id, device_id)
                );
                CREATE TABLE IF NOT EXISTS push_registrations (
                    peer_id TEXT NOT NULL,
                    device_id TEXT NOT NULL,
                    apns_token_ciphertext BLOB NOT NULL,
                    topic TEXT NOT NULL,
                    environment TEXT NOT NULL CHECK (environment IN ('sandbox', 'production')),
                    updated_at_ms INTEGER NOT NULL,
                    PRIMARY KEY(peer_id, device_id),
                    FOREIGN KEY(peer_id, device_id) REFERENCES credentials(peer_id, device_id)
                        ON DELETE CASCADE
                );
                CREATE TABLE IF NOT EXISTS device_cursors (
                    peer_id TEXT NOT NULL REFERENCES peers(peer_id) ON DELETE CASCADE,
                    device_id TEXT NOT NULL,
                    next_sequence INTEGER NOT NULL DEFAULT 1,
                    acknowledged_cursor INTEGER NOT NULL DEFAULT 0,
                    PRIMARY KEY(peer_id, device_id)
                );
                CREATE TABLE IF NOT EXISTS delivery_keys (
                    peer_id TEXT NOT NULL REFERENCES peers(peer_id) ON DELETE CASCADE,
                    sender_device_id TEXT NOT NULL,
                    recipient_device_id TEXT NOT NULL,
                    logical_message_id TEXT NOT NULL,
                    ciphertext_sha256 BLOB NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    expires_at_ms INTEGER NOT NULL,
                    sequence INTEGER NOT NULL,
                    final_state TEXT,
                    PRIMARY KEY(peer_id, sender_device_id, recipient_device_id, logical_message_id),
                    UNIQUE(peer_id, recipient_device_id, sequence)
                );
                CREATE TABLE IF NOT EXISTS envelopes (
                    peer_id TEXT NOT NULL,
                    recipient_device_id TEXT NOT NULL,
                    sequence INTEGER NOT NULL,
                    sender_device_id TEXT NOT NULL,
                    logical_message_id TEXT NOT NULL,
                    created_at_ms INTEGER NOT NULL,
                    expires_at_ms INTEGER NOT NULL,
                    ciphertext BLOB,
                    state TEXT NOT NULL CHECK (state IN ('queued', 'applied', 'rejected', 'expired')),
                    PRIMARY KEY(peer_id, recipient_device_id, sequence),
                    FOREIGN KEY(peer_id, sender_device_id, recipient_device_id, logical_message_id)
                        REFERENCES delivery_keys(peer_id, sender_device_id, recipient_device_id, logical_message_id)
                        ON DELETE CASCADE
                );
                CREATE INDEX IF NOT EXISTS envelopes_pending
                    ON envelopes(peer_id, recipient_device_id, state, sequence);
                CREATE INDEX IF NOT EXISTS envelopes_expiry
                    ON envelopes(expires_at_ms);
                CREATE INDEX IF NOT EXISTS delivery_keys_expiry
                    ON delivery_keys(expires_at_ms);
                CREATE TABLE IF NOT EXISTS wake_jobs (
                    peer_id TEXT NOT NULL,
                    recipient_device_id TEXT NOT NULL,
                    sequence INTEGER NOT NULL,
                    logical_message_id TEXT NOT NULL,
                    expires_at_ms INTEGER NOT NULL,
                    attempt_count INTEGER NOT NULL DEFAULT 0,
                    next_attempt_at_ms INTEGER NOT NULL,
                    lease_until_ms INTEGER,
                    state TEXT NOT NULL DEFAULT 'pending' CHECK (state IN (
                        'pending', 'inflight', 'submitted', 'no-registration',
                        'reenrollment-required', 'failed', 'expired')),
                    last_result TEXT,
                    updated_at_ms INTEGER NOT NULL,
                    PRIMARY KEY(peer_id, recipient_device_id, sequence),
                    FOREIGN KEY(peer_id) REFERENCES peers(peer_id) ON DELETE CASCADE
                );
                CREATE INDEX IF NOT EXISTS wake_jobs_due
                    ON wake_jobs(state, next_attempt_at_ms, lease_until_ms);
                """
            )
            self._migrate_plain_push_registrations(connection)
            wake_columns = {row[1] for row in connection.execute("PRAGMA table_info(wake_jobs)")}
            if "push_type" not in wake_columns:
                connection.execute(
                    "ALTER TABLE wake_jobs ADD COLUMN push_type TEXT NOT NULL DEFAULT 'background'"
                )

    @staticmethod
    def _push_token_aad(peer_id: str, device_id: str, topic: str, environment: str) -> bytes:
        return "\0".join(("WatchLink APNs token v1", peer_id, device_id, topic, environment)).encode("utf-8")

    def _migrate_plain_push_registrations(self, connection: sqlite3.Connection) -> None:
        columns = {row[1] for row in connection.execute("PRAGMA table_info(push_registrations)")}
        if "apns_token" not in columns or "apns_token_ciphertext" in columns:
            return
        if self.push_token_cipher is None:
            raise RuntimeError("encrypted APNs token migration needs WATCHLINK_APNS_TOKEN_KEY_BASE64")
        rows = connection.execute(
            "SELECT peer_id, device_id, apns_token, topic, environment, updated_at_ms FROM push_registrations"
        ).fetchall()
        connection.execute("BEGIN IMMEDIATE")
        try:
            connection.execute("ALTER TABLE push_registrations RENAME TO push_registrations_plain_legacy")
            connection.execute(
                "CREATE TABLE push_registrations (peer_id TEXT NOT NULL, device_id TEXT NOT NULL, "
                "apns_token_ciphertext BLOB NOT NULL, topic TEXT NOT NULL, "
                "environment TEXT NOT NULL CHECK (environment IN ('sandbox', 'production')), updated_at_ms INTEGER NOT NULL, "
                "PRIMARY KEY(peer_id, device_id), "
                "FOREIGN KEY(peer_id, device_id) REFERENCES credentials(peer_id, device_id) ON DELETE CASCADE)"
            )
            for row in rows:
                aad = self._push_token_aad(row["peer_id"], row["device_id"], row["topic"], row["environment"])
                sealed = self.push_token_cipher.seal(row["apns_token"].encode("ascii"), aad)
                connection.execute(
                    "INSERT INTO push_registrations(peer_id, device_id, apns_token_ciphertext, topic, environment, updated_at_ms) "
                    "VALUES (?, ?, ?, ?, ?, ?)",
                    (row["peer_id"], row["device_id"], sqlite3.Binary(sealed), row["topic"], row["environment"],
                     row["updated_at_ms"]),
                )
            connection.execute("DROP TABLE push_registrations_plain_legacy")
            connection.commit()
        except Exception:
            connection.rollback()
            raise

    def provision_pair(self, peer_id: str, device_ids: list[str] | tuple[str, ...]) -> dict[str, str]:
        """Provision credentials out-of-band after SAS/ECDH has authenticated a pair."""
        peer_id = _valid_identifier(peer_id, "peer_id")
        normalized = [_valid_identifier(value, "device_id") for value in device_ids]
        if len(normalized) < 2 or len(normalized) > 8 or len(set(normalized)) != len(normalized):
            raise ValueError("pair requires 2–8 distinct devices")
        tokens = {device_id: secrets.token_urlsafe(32) for device_id in normalized}
        now = self.now_ms()
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                existing = connection.execute("SELECT revoked FROM peers WHERE peer_id=?", (peer_id,)).fetchone()
                if existing is not None:
                    raise ConflictError("peer_id_already_exists")
                connection.execute("INSERT INTO peers(peer_id, revoked, created_at_ms) VALUES (?, 0, ?)",
                                   (peer_id, now))
                for device_id, token in tokens.items():
                    connection.execute(
                        "INSERT INTO credentials(token_hash, peer_id, device_id, created_at_ms) VALUES (?, ?, ?, ?)",
                        (hashlib.sha256(token.encode("ascii")).digest(), peer_id, device_id, now),
                    )
                    connection.execute(
                        "INSERT INTO device_cursors(peer_id, device_id) VALUES (?, ?)", (peer_id, device_id)
                    )
                connection.commit()
            except Exception:
                connection.rollback()
                raise
        return tokens

    def _principal(self, connection: sqlite3.Connection, token: str) -> Principal:
        if not isinstance(token, str) or not TOKEN_PATTERN.fullmatch(token):
            raise AuthenticationError("invalid_credentials")
        digest = hashlib.sha256(token.encode("ascii")).digest()
        row = connection.execute(
            "SELECT c.token_hash, c.peer_id, c.device_id, p.revoked FROM credentials c "
            "JOIN peers p ON p.peer_id=c.peer_id WHERE c.token_hash=?", (digest,),
        ).fetchone()
        if row is None or row["revoked"] or not hmac.compare_digest(digest, bytes(row["token_hash"])):
            raise AuthenticationError("invalid_credentials")
        return Principal(row["peer_id"], row["device_id"])

    def principal_for_token(self, token: str) -> Principal:
        """Return authenticated pair/device routing identity without payload data."""
        with self._lock, self._connect() as connection:
            return self._principal(connection, token)

    def _prune(self, connection: sqlite3.Connection, now: int) -> None:
        connection.execute(
            "UPDATE wake_jobs SET state='expired', last_result='expired', lease_until_ms=NULL, updated_at_ms=? "
            "WHERE expires_at_ms<=? AND state IN ('pending', 'inflight')", (now, now),
        )
        connection.execute(
            "DELETE FROM wake_jobs WHERE state IN ('submitted', 'no-registration', 'reenrollment-required', 'failed', 'expired') "
            "AND updated_at_ms<=?", (now - 7 * 24 * 60 * 60 * 1000,),
        )
        connection.execute(
            "UPDATE envelopes SET state='expired', ciphertext=NULL "
            "WHERE state='queued' AND expires_at_ms<=?", (now,),
        )
        cursors = connection.execute("SELECT peer_id, device_id, acknowledged_cursor FROM device_cursors").fetchall()
        for item in cursors:
            cursor = int(item["acknowledged_cursor"])
            while True:
                next_row = connection.execute(
                    "SELECT state FROM envelopes WHERE peer_id=? AND recipient_device_id=? AND sequence=?",
                    (item["peer_id"], item["device_id"], cursor + 1),
                ).fetchone()
                if next_row is None or next_row["state"] == "queued":
                    break
                cursor += 1
            if cursor != int(item["acknowledged_cursor"]):
                connection.execute(
                    "UPDATE device_cursors SET acknowledged_cursor=? WHERE peer_id=? AND device_id=?",
                    (cursor, item["peer_id"], item["device_id"]),
                )
                connection.execute(
                    "DELETE FROM envelopes WHERE peer_id=? AND recipient_device_id=? AND sequence<=? "
                    "AND state IN ('applied','rejected','expired')",
                    (item["peer_id"], item["device_id"], cursor),
                )
        connection.execute(
            "DELETE FROM delivery_keys WHERE expires_at_ms<=? AND sequence <= COALESCE(("
            "SELECT acknowledged_cursor FROM device_cursors WHERE device_cursors.peer_id=delivery_keys.peer_id "
            "AND device_cursors.device_id=delivery_keys.recipient_device_id), 0)",
            (now,),
        )

    def enqueue(
        self,
        token: str,
        recipient_device_id: str,
        logical_message_id: str,
        created_at_ms: int,
        ttl_ms: int,
        ciphertext: bytes,
        notification_mode: str = "background",
    ) -> EnqueueResult:
        recipient_device_id = _valid_identifier(recipient_device_id, "recipient_device_id")
        logical_message_id = _valid_identifier(logical_message_id, "logical_message_id")
        created_at_ms = _valid_integer(created_at_ms, "created_at_ms", minimum=1)
        ttl_ms = _valid_integer(ttl_ms, "ttl_ms", minimum=1, maximum=MAX_TTL_MS)
        if notification_mode not in {"background", "alert"}:
            raise RelayError("invalid_notification_mode")
        if not isinstance(ciphertext, bytes) or not 1 <= len(ciphertext) <= MAX_CIPHERTEXT_BYTES:
            raise RelayError("invalid_ciphertext_size")
        now = self.now_ms()
        expires_at_ms = created_at_ms + ttl_ms
        if created_at_ms > now + 60_000 or expires_at_ms <= now or expires_at_ms > now + MAX_TTL_MS + 60_000:
            raise RelayError("invalid_expiry")
        digest = hashlib.sha256(ciphertext).digest()
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                self._prune(connection, now)
                principal = self._principal(connection, token)
                recipient = connection.execute(
                    "SELECT 1 FROM credentials WHERE peer_id=? AND device_id=?",
                    (principal.peer_id, recipient_device_id),
                ).fetchone()
                if recipient is None:
                    raise NotFoundError("recipient_not_registered")
                if recipient_device_id == principal.device_id:
                    raise RelayError("self_delivery_not_supported")
                duplicate = connection.execute(
                    "SELECT ciphertext_sha256, expires_at_ms, sequence FROM delivery_keys "
                    "WHERE peer_id=? AND sender_device_id=? AND recipient_device_id=? AND logical_message_id=?",
                    (principal.peer_id, principal.device_id, recipient_device_id, logical_message_id),
                ).fetchone()
                if duplicate is not None:
                    if hmac.compare_digest(bytes(duplicate["ciphertext_sha256"]), digest) and int(duplicate["expires_at_ms"]) == expires_at_ms:
                        result = EnqueueResult(False, int(duplicate["sequence"]), expires_at_ms)
                        connection.commit()
                        return result
                    raise ConflictError("logical_id_payload_conflict")
                peer_usage = connection.execute(
                    "SELECT COUNT(*) AS rows, COALESCE(SUM(length(ciphertext)), 0) AS bytes "
                    "FROM envelopes WHERE peer_id=? AND state='queued'", (principal.peer_id,),
                ).fetchone()
                total_usage = connection.execute(
                    "SELECT COUNT(*) AS rows, COALESCE(SUM(length(ciphertext)), 0) AS bytes "
                    "FROM envelopes WHERE state='queued'"
                ).fetchone()
                dedup_rows = connection.execute(
                    "SELECT COUNT(*) FROM delivery_keys WHERE peer_id=?", (principal.peer_id,)
                ).fetchone()[0]
                if (int(peer_usage["rows"]) >= self.max_pending_per_peer or
                        int(peer_usage["bytes"]) + len(ciphertext) > self.max_pending_bytes_per_peer or
                        int(total_usage["rows"]) >= self.max_pending_total or
                        int(total_usage["bytes"]) + len(ciphertext) > self.max_pending_bytes_total or
                        int(dedup_rows) >= self.max_dedup_rows_per_peer):
                    raise CapacityError("queue_limit_reached")
                cursor = connection.execute(
                    "SELECT next_sequence FROM device_cursors WHERE peer_id=? AND device_id=?",
                    (principal.peer_id, recipient_device_id),
                ).fetchone()
                if cursor is None:
                    raise NotFoundError("recipient_not_registered")
                sequence = int(cursor["next_sequence"])
                connection.execute(
                    "INSERT INTO delivery_keys(peer_id, sender_device_id, recipient_device_id, logical_message_id, "
                    "ciphertext_sha256, created_at_ms, expires_at_ms, sequence) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    (principal.peer_id, principal.device_id, recipient_device_id, logical_message_id,
                     digest, created_at_ms, expires_at_ms, sequence),
                )
                connection.execute(
                    "INSERT INTO envelopes(peer_id, recipient_device_id, sequence, sender_device_id, logical_message_id, "
                    "created_at_ms, expires_at_ms, ciphertext, state) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 'queued')",
                    (principal.peer_id, recipient_device_id, sequence, principal.device_id, logical_message_id,
                     created_at_ms, expires_at_ms, sqlite3.Binary(ciphertext)),
                )
                connection.execute(
                    "UPDATE device_cursors SET next_sequence=? WHERE peer_id=? AND device_id=?",
                    (sequence + 1, principal.peer_id, recipient_device_id),
                )
                connection.execute(
                    "INSERT INTO wake_jobs(peer_id, recipient_device_id, sequence, logical_message_id, "
                    "expires_at_ms, next_attempt_at_ms, updated_at_ms, push_type) "
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    (principal.peer_id, recipient_device_id, sequence, logical_message_id,
                     expires_at_ms, now, now, notification_mode),
                )
                connection.commit()
                return EnqueueResult(True, sequence, expires_at_ms)
            except Exception:
                connection.rollback()
                raise

    def inbox(self, token: str, *, after: int | None = None, limit: int = 50) -> tuple[int, list[Envelope]]:
        limit = _valid_integer(limit, "limit", minimum=1, maximum=MAX_INBOX_PAGE)
        if after is not None:
            after = _valid_integer(after, "cursor", minimum=0)
        now = self.now_ms()
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                self._prune(connection, now)
                principal = self._principal(connection, token)
                state = connection.execute(
                    "SELECT acknowledged_cursor FROM device_cursors WHERE peer_id=? AND device_id=?",
                    (principal.peer_id, principal.device_id),
                ).fetchone()
                if state is None:
                    raise AuthenticationError("invalid_credentials")
                cursor = int(state["acknowledged_cursor"])
                if after is not None and after > cursor:
                    raise ConflictError("cursor_ahead_of_server")
                effective_cursor = max(cursor, after or 0)
                rows = connection.execute(
                    "SELECT sequence, logical_message_id, sender_device_id, created_at_ms, expires_at_ms, ciphertext "
                    "FROM envelopes WHERE peer_id=? AND recipient_device_id=? AND state='queued' AND sequence>? "
                    "ORDER BY sequence LIMIT ?",
                    (principal.peer_id, principal.device_id, effective_cursor, limit),
                ).fetchall()
                result = [Envelope(int(row["sequence"]), row["logical_message_id"], row["sender_device_id"],
                                   int(row["created_at_ms"]), int(row["expires_at_ms"]), bytes(row["ciphertext"]))
                          for row in rows]
                connection.commit()
                return cursor, result
            except Exception:
                connection.rollback()
                raise

    def acknowledge(self, token: str, sequence: int, logical_message_id: str, result: str) -> AckResult:
        sequence = _valid_integer(sequence, "sequence", minimum=1)
        logical_message_id = _valid_identifier(logical_message_id, "logical_message_id")
        if not isinstance(result, str) or result not in {"applied", "rejected"}:
            raise RelayError("invalid_ack_result")
        now = self.now_ms()
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                self._prune(connection, now)
                principal = self._principal(connection, token)
                cursor_row = connection.execute(
                    "SELECT acknowledged_cursor FROM device_cursors WHERE peer_id=? AND device_id=?",
                    (principal.peer_id, principal.device_id),
                ).fetchone()
                if cursor_row is None:
                    raise AuthenticationError("invalid_credentials")
                cursor = int(cursor_row["acknowledged_cursor"])
                if sequence <= cursor:
                    duplicate = connection.execute(
                        "SELECT final_state FROM delivery_keys WHERE peer_id=? AND recipient_device_id=? "
                        "AND sequence=? AND logical_message_id=?",
                        (principal.peer_id, principal.device_id, sequence, logical_message_id),
                    ).fetchone()
                    connection.commit()
                    if duplicate is not None and duplicate["final_state"] == result:
                        return AckResult(False, cursor)
                    raise NotFoundError("envelope_not_found")
                if sequence != cursor + 1:
                    raise ConflictError("ack_out_of_order")
                changed = connection.execute(
                    "UPDATE envelopes SET state=?, ciphertext=NULL WHERE peer_id=? AND recipient_device_id=? "
                    "AND sequence=? AND logical_message_id=? AND state='queued'",
                    (result, principal.peer_id, principal.device_id, sequence, logical_message_id),
                ).rowcount
                if changed != 1:
                    raise NotFoundError("envelope_not_found")
                connection.execute(
                    "UPDATE delivery_keys SET final_state=? WHERE peer_id=? AND recipient_device_id=? "
                    "AND sequence=? AND logical_message_id=?",
                    (result, principal.peer_id, principal.device_id, sequence, logical_message_id),
                )
                connection.execute(
                    "DELETE FROM wake_jobs WHERE peer_id=? AND recipient_device_id=? AND sequence=?",
                    (principal.peer_id, principal.device_id, sequence),
                )
                self._prune(connection, now)
                cursor_row = connection.execute(
                    "SELECT acknowledged_cursor FROM device_cursors WHERE peer_id=? AND device_id=?",
                    (principal.peer_id, principal.device_id),
                ).fetchone()
                cursor = int(cursor_row["acknowledged_cursor"])
                connection.commit()
                return AckResult(True, cursor)
            except Exception:
                connection.rollback()
                raise

    def revoke_pair(self, token: str) -> None:
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                principal = self._principal(connection, token)
                connection.execute("UPDATE peers SET revoked=1 WHERE peer_id=?", (principal.peer_id,))
                connection.execute("DELETE FROM envelopes WHERE peer_id=?", (principal.peer_id,))
                connection.execute("DELETE FROM push_registrations WHERE peer_id=?", (principal.peer_id,))
                connection.execute("DELETE FROM delivery_keys WHERE peer_id=?", (principal.peer_id,))
                connection.execute("DELETE FROM wake_jobs WHERE peer_id=?", (principal.peer_id,))
                connection.execute("DELETE FROM credentials WHERE peer_id=?", (principal.peer_id,))
                connection.execute("DELETE FROM device_cursors WHERE peer_id=?", (principal.peer_id,))
                connection.commit()
            except Exception:
                connection.rollback()
                raise

    def register_push_token(self, token: str, apns_token: str, topic: str, environment: str) -> PushRegistration:
        """Register or rotate a device APNs token without logging its value."""
        if not isinstance(apns_token, str) or not APNS_TOKEN_PATTERN.fullmatch(apns_token):
            raise RelayError("invalid_apns_token")
        if not isinstance(topic, str) or len(topic) > 255 or not APNS_TOPIC_PATTERN.fullmatch(topic):
            raise RelayError("invalid_apns_topic")
        if environment not in {"sandbox", "production"}:
            raise RelayError("invalid_apns_environment")
        if self.push_token_cipher is None:
            raise StorageUnavailableError("push_token_encryption_not_configured")
        now = self.now_ms()
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                principal = self._principal(connection, token)
                aad = self._push_token_aad(principal.peer_id, principal.device_id, topic, environment)
                try:
                    sealed_token = self.push_token_cipher.seal(apns_token.encode("ascii"), aad)
                except Exception:
                    raise StorageUnavailableError("push_token_encryption_failed") from None
                connection.execute(
                    "INSERT INTO push_registrations(peer_id, device_id, apns_token_ciphertext, topic, environment, updated_at_ms) "
                    "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT(peer_id, device_id) DO UPDATE SET "
                    "apns_token_ciphertext=excluded.apns_token_ciphertext, topic=excluded.topic, environment=excluded.environment, "
                    "updated_at_ms=excluded.updated_at_ms",
                    (principal.peer_id, principal.device_id, sqlite3.Binary(sealed_token), topic, environment, now),
                )
                connection.execute(
                    "INSERT INTO wake_jobs(peer_id, recipient_device_id, sequence, logical_message_id, "
                    "expires_at_ms, next_attempt_at_ms, updated_at_ms) "
                    "SELECT e.peer_id, e.recipient_device_id, e.sequence, e.logical_message_id, "
                    "e.expires_at_ms, ?, ? FROM envelopes e WHERE e.peer_id=? AND e.recipient_device_id=? "
                    "AND e.state='queued' ON CONFLICT(peer_id, recipient_device_id, sequence) DO UPDATE SET "
                    "state='pending', attempt_count=0, next_attempt_at_ms=excluded.next_attempt_at_ms, "
                    "lease_until_ms=NULL, last_result=NULL, updated_at_ms=excluded.updated_at_ms "
                    "WHERE wake_jobs.state='no-registration'",
                    (now, now, principal.peer_id, principal.device_id),
                )
                connection.commit()
                return PushRegistration(principal.peer_id, principal.device_id, apns_token, topic, environment, now)
            except Exception:
                connection.rollback()
                raise

    def push_registration_for_recipient(self, token: str, recipient_device_id: str) -> PushRegistration | None:
        """Return a same-pair registration only to a currently authenticated peer."""
        recipient_device_id = _valid_identifier(recipient_device_id, "recipient_device_id")
        with self._lock, self._connect() as connection:
            principal = self._principal(connection, token)
            row = connection.execute(
                "SELECT device_id, apns_token_ciphertext, topic, environment, updated_at_ms FROM push_registrations "
                "WHERE peer_id=? AND device_id=?", (principal.peer_id, recipient_device_id),
            ).fetchone()
            if row is None:
                return None
            if self.push_token_cipher is None:
                raise StorageUnavailableError("push_token_encryption_not_configured")
            aad = self._push_token_aad(principal.peer_id, row["device_id"], row["topic"], row["environment"])
            try:
                apns_token = self.push_token_cipher.open(bytes(row["apns_token_ciphertext"]), aad).decode("ascii")
            except Exception:
                raise StorageUnavailableError("push_token_decryption_failed") from None
            return PushRegistration(principal.peer_id, row["device_id"], apns_token, row["topic"],
                                    row["environment"], int(row["updated_at_ms"]))

    def unregister_push_token(self, token: str, recipient_device_id: str) -> bool:
        """Remove a stale APNs token for a recipient in the authenticated pair."""
        recipient_device_id = _valid_identifier(recipient_device_id, "recipient_device_id")
        with self._lock, self._connect() as connection:
            principal = self._principal(connection, token)
            changed = connection.execute(
                "DELETE FROM push_registrations WHERE peer_id=? AND device_id=?",
                (principal.peer_id, recipient_device_id),
            ).rowcount
            return changed == 1

    def pending_counts(self, token: str) -> tuple[int, int]:
        """Return queue count/bytes for diagnostics without exposing message data."""
        with self._lock, self._connect() as connection:
            principal = self._principal(connection, token)
            row = connection.execute(
                "SELECT COUNT(*) AS rows, COALESCE(SUM(length(ciphertext)), 0) AS bytes "
                "FROM envelopes WHERE peer_id=? AND state='queued'", (principal.peer_id,),
            ).fetchone()
            return int(row["rows"]), int(row["bytes"])

    def claim_due_wake_jobs(self, *, limit: int = 20, lease_ms: int = 60_000) -> list[WakeJob]:
        """Lease due wakes and decrypt only their APNs tokens in process memory."""
        limit = _valid_integer(limit, "limit", minimum=1, maximum=100)
        lease_ms = _valid_integer(lease_ms, "lease_ms", minimum=1_000, maximum=300_000)
        now = self.now_ms()
        jobs: list[WakeJob] = []
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                due = connection.execute(
                    "SELECT j.peer_id, j.recipient_device_id, j.sequence, j.logical_message_id, "
                    "j.expires_at_ms, j.attempt_count, j.push_type, r.apns_token_ciphertext, r.topic, r.environment "
                    "FROM wake_jobs j LEFT JOIN push_registrations r ON r.peer_id=j.peer_id "
                    "AND r.device_id=j.recipient_device_id WHERE "
                    "(j.state='pending' AND j.next_attempt_at_ms<=?) OR "
                    "(j.state='inflight' AND COALESCE(j.lease_until_ms, 0)<=?) "
                    "ORDER BY j.next_attempt_at_ms, j.updated_at_ms LIMIT ?",
                    (now, now, limit),
                ).fetchall()
                for row in due:
                    peer_id = row["peer_id"]
                    device_id = row["recipient_device_id"]
                    sequence = int(row["sequence"])
                    if int(row["expires_at_ms"]) <= now:
                        connection.execute(
                            "UPDATE wake_jobs SET state='expired', last_result='expired', updated_at_ms=? "
                            "WHERE peer_id=? AND recipient_device_id=? AND sequence=?",
                            (now, peer_id, device_id, sequence),
                        )
                        continue
                    if row["apns_token_ciphertext"] is None:
                        connection.execute(
                            "UPDATE wake_jobs SET state='no-registration', last_result='not-registered', "
                            "lease_until_ms=NULL, updated_at_ms=? WHERE peer_id=? AND recipient_device_id=? AND sequence=?",
                            (now, peer_id, device_id, sequence),
                        )
                        continue
                    if self.push_token_cipher is None:
                        raise StorageUnavailableError("push_token_encryption_not_configured")
                    aad = self._push_token_aad(peer_id, device_id, row["topic"], row["environment"])
                    try:
                        apns_token = self.push_token_cipher.open(bytes(row["apns_token_ciphertext"]), aad).decode("ascii")
                    except Exception:
                        raise StorageUnavailableError("push_token_decryption_failed") from None
                    attempts = int(row["attempt_count"]) + 1
                    connection.execute(
                        "UPDATE wake_jobs SET state='inflight', attempt_count=?, lease_until_ms=?, "
                        "updated_at_ms=? WHERE peer_id=? AND recipient_device_id=? AND sequence=?",
                        (attempts, now + lease_ms, now, peer_id, device_id, sequence),
                    )
                    jobs.append(WakeJob(PushWake(peer_id, device_id, row["logical_message_id"], apns_token,
                                                 row["topic"], row["environment"], int(row["expires_at_ms"]),
                                                 sequence, bytes(row["apns_token_ciphertext"]), row["push_type"]),
                                        attempts))
                connection.commit()
                return jobs
            except Exception:
                connection.rollback()
                raise

    def finish_wake_attempt(self, wake: PushWake, result: str, attempts: int) -> str:
        """Persist provider submission state and bounded retry scheduling."""
        safe_states = {"apns-accepted", "token-expired", "invalid-token", "provider-rate-limited",
                       "provider-retryable", "provider-auth-failed", "provider-rejected", "not-registered", "expired"}
        if result not in safe_states:
            result = "provider-rejected"
        now = self.now_ms()
        state = "submitted"
        next_attempt = now
        persisted_result = result
        if result in {"provider-retryable", "provider-rate-limited"} and wake.expires_at_ms is not None and wake.expires_at_ms > now:
            state = "pending"
            delay = min(15 * 60_000, 5_000 * (2 ** min(max(attempts - 1, 0), 8)))
            next_attempt = min(now + delay, wake.expires_at_ms)
        elif result in {"token-expired", "invalid-token"}:
            state = "reenrollment-required"
        elif result == "not-registered":
            state = "no-registration"
        elif result == "expired" or (wake.expires_at_ms is not None and wake.expires_at_ms <= now):
            state = "expired"
        elif result != "apns-accepted":
            state = "failed"
        with self._lock, self._connect() as connection:
            connection.execute("BEGIN IMMEDIATE")
            try:
                if state == "reenrollment-required":
                    removed = connection.execute(
                        "DELETE FROM push_registrations WHERE peer_id=? AND device_id=? AND apns_token_ciphertext=?",
                        (wake.peer_id, wake.recipient_device_id,
                         sqlite3.Binary(wake.registration_ciphertext or b"")),
                    ).rowcount
                    if removed != 1:
                        # A token rotation raced with this response. Keep the newer registration.
                        state = "pending"
                        next_attempt = now
                        persisted_result = "registration-rotated"
                connection.execute(
                    "UPDATE wake_jobs SET state=?, next_attempt_at_ms=?, lease_until_ms=NULL, last_result=?, "
                    "updated_at_ms=? WHERE peer_id=? AND recipient_device_id=? AND sequence=? "
                    "AND state='inflight'",
                    (state, next_attempt, persisted_result, now, wake.peer_id, wake.recipient_device_id,
                     wake.sequence),
                )
                connection.commit()
            except Exception:
                connection.rollback()
                raise
        return "reenrollment-required" if state == "reenrollment-required" else result

    def wake_job_state(self, peer_id: str, recipient_device_id: str, sequence: int) -> str | None:
        with self._lock, self._connect() as connection:
            row = connection.execute(
                "SELECT state, last_result FROM wake_jobs WHERE peer_id=? AND recipient_device_id=? AND sequence=?",
                (peer_id, recipient_device_id, sequence),
            ).fetchone()
            if row is None:
                return None
            if row["state"] == "pending":
                return "retry-scheduled"
            if row["state"] == "inflight":
                return "submitting"
            if row["state"] == "submitted":
                return "apns-accepted"
            if row["state"] == "no-registration":
                return "not-registered"
            return row["last_result"] or row["state"]

    def stored_token_hashes(self) -> list[bytes]:
        """Test/diagnostic helper. Only credential digests are returned."""
        with self._lock, self._connect() as connection:
            return [bytes(row[0]) for row in connection.execute("SELECT token_hash FROM credentials")]


def make_handler(store: DurableRelayStore, wake_provider: WakeProvider | None = None):
    class Handler(BaseHTTPRequestHandler):
        server_version = "WatchLinkRelayLocal/0.3"

        def log_message(self, format: str, *args: object) -> None:
            # Default HTTP logs include paths and can leak user-generated IDs.
            return

        def _write(self, status: int, body: dict[str, object]) -> None:
            encoded = json.dumps(body, separators=(",", ":"), ensure_ascii=True).encode("ascii")
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Cache-Control", "no-store")
            self.send_header("Content-Length", str(len(encoded)))
            self.end_headers()
            self.wfile.write(encoded)

        def _bearer(self) -> str:
            value = self.headers.get("Authorization", "")
            prefix = "Bearer "
            if not value.startswith(prefix):
                raise AuthenticationError("invalid_credentials")
            token = value[len(prefix):]
            if not TOKEN_PATTERN.fullmatch(token):
                raise AuthenticationError("invalid_credentials")
            return token

        def _body(self) -> dict[str, object]:
            if self.headers.get("Transfer-Encoding"):
                raise RelayError("transfer_encoding_not_supported")
            length_header = self.headers.get("Content-Length")
            if length_header is None or not length_header.isascii() or not length_header.isdecimal():
                raise RelayError("invalid_content_length")
            length = int(length_header)
            if length > MAX_REQUEST_BYTES:
                raise PayloadTooLargeError("request_too_large")
            if length <= 0:
                raise RelayError("empty_request")
            if self.headers.get_content_type() != "application/json":
                raise RelayError("application_json_required")
            data = self.rfile.read(length)
            if len(data) != length:
                raise RelayError("truncated_request")
            try:
                value = json.loads(data.decode("utf-8"), object_pairs_hook=_reject_duplicate_json_keys)
            except (UnicodeDecodeError, json.JSONDecodeError, RecursionError):
                raise RelayError("invalid_json") from None
            if not isinstance(value, dict):
                raise RelayError("json_object_required")
            return value

        def _error(self, error: RelayError) -> None:
            self._write(error.status, {"error": error.code, "detail": str(error)})

        def do_GET(self) -> None:
            parsed = urlsplit(self.path)
            if parsed.path == "/healthz":
                query = parse_qs(parsed.query, keep_blank_values=True, strict_parsing=bool(parsed.query))
                if set(query) - {"nonce"} or any(len(values) != 1 for values in query.values()):
                    self._write(400, {"error": "invalid_query"})
                    return
                body: dict[str, object] = {
                    "ok": True,
                    "mode": "local-durable",
                    "wake_provider": "configured" if wake_provider is not None else "not-configured",
                }
                if "nonce" in query:
                    nonce = query["nonce"][0]
                    if not re.fullmatch(r"[A-Za-z0-9-]{16,64}", nonce):
                        self._write(400, {"error": "invalid_nonce"})
                        return
                    body["nonce"] = nonce
                self._write(200, body)
                return
            if parsed.path != "/v1/inbox":
                self._write(404, {"error": "not_found"})
                return
            try:
                query = parse_qs(parsed.query, keep_blank_values=True, strict_parsing=bool(parsed.query))
                if any(len(values) != 1 for values in query.values()) or set(query) - {"after", "limit"}:
                    raise RelayError("invalid_query")
                after = int(query["after"][0]) if "after" in query else None
                limit = int(query["limit"][0]) if "limit" in query else 50
                cursor, envelopes = store.inbox(self._bearer(), after=after, limit=limit)
                self._write(200, {"cursor": cursor, "messages": [
                    {"sequence": item.sequence, "logical_message_id": item.logical_message_id,
                     "sender_device_id": item.sender_device_id, "created_at_ms": item.created_at_ms,
                     "expires_at_ms": item.expires_at_ms,
                     "ciphertext_b64": base64.b64encode(item.ciphertext).decode("ascii")}
                    for item in envelopes
                ]})
            except (ValueError, RelayError) as error:
                self._error(error if isinstance(error, RelayError) else RelayError("invalid_query"))
            except sqlite3.Error:
                self._error(StorageUnavailableError("temporary_storage_failure"))

        def do_POST(self) -> None:
            path = urlsplit(self.path).path
            if path not in {"/v1/register", "/v1/envelopes", "/v1/acks", "/v1/revoke"}:
                self._write(404, {"error": "not_found"})
                return
            try:
                body = self._body()
                token = self._bearer()
                if path == "/v1/register":
                    if set(body) != {"apns_token", "topic", "environment"}:
                        raise RelayError("invalid_registration_fields")
                    registration = store.register_push_token(
                        token,
                        body["apns_token"],  # type: ignore[arg-type]
                        body["topic"],  # type: ignore[arg-type]
                        body["environment"],  # type: ignore[arg-type]
                    )
                    self._write(201, {"registered": True, "device_id": registration.device_id,
                                      "topic": registration.topic, "environment": registration.environment,
                                      "updated_at_ms": registration.updated_at_ms})
                elif path == "/v1/envelopes":
                    required = {"recipient_device_id", "logical_message_id", "created_at_ms", "ttl_ms", "ciphertext_b64"}
                    if not required.issubset(body) or set(body) - required - {"notification_mode"}:
                        raise RelayError("invalid_envelope_fields")
                    encoded = body["ciphertext_b64"]
                    if not isinstance(encoded, str) or len(encoded) > ((MAX_CIPHERTEXT_BYTES + 2) // 3) * 4:
                        raise PayloadTooLargeError("ciphertext_too_large")
                    try:
                        ciphertext = base64.b64decode(encoded, validate=True)
                    except (ValueError, TypeError):
                        raise RelayError("invalid_ciphertext_encoding") from None
                    result = store.enqueue(
                        token,
                        body["recipient_device_id"],  # type: ignore[arg-type]
                        body["logical_message_id"],  # type: ignore[arg-type]
                        body["created_at_ms"],  # type: ignore[arg-type]
                        body["ttl_ms"],  # type: ignore[arg-type]
                        ciphertext,
                        body.get("notification_mode", "background"),  # type: ignore[arg-type]
                    )
                    wake_state = "not-configured"
                    if wake_provider is not None:
                        try:
                            dispatch_due_wake_jobs(store, wake_provider)
                            principal = store.principal_for_token(token)
                            wake_state = store.wake_job_state(
                                principal.peer_id, body["recipient_device_id"], result.sequence,
                            ) or "not-registered"
                        except Exception:
                            wake_state = "provider-error"
                    self._write(202 if result.accepted else 200, {
                        "persisted": True,
                        "duplicate": not result.accepted,
                        "sequence": result.sequence,
                        "expires_at_ms": result.expires_at_ms,
                        "wake_provider_state": wake_state,
                    })
                elif path == "/v1/acks":
                    if set(body) != {"sequence", "logical_message_id", "result"}:
                        raise RelayError("invalid_ack_fields")
                    result = store.acknowledge(
                        token,
                        body["sequence"],  # type: ignore[arg-type]
                        body["logical_message_id"],  # type: ignore[arg-type]
                        body["result"],  # type: ignore[arg-type]
                    )
                    self._write(200, {"acknowledged": result.acknowledged, "cursor": result.cursor})
                else:
                    if body:
                        raise RelayError("invalid_revoke_fields")
                    store.revoke_pair(token)
                    self._write(200, {"revoked": True})
            except RelayError as error:
                self._error(error)
            except sqlite3.Error:
                self._error(StorageUnavailableError("temporary_storage_failure"))
            except (TypeError, ValueError, OverflowError):
                self._error(RelayError("invalid_request"))

    return Handler


def dispatch_due_wake_jobs(store: DurableRelayStore, provider: WakeProvider, *, limit: int = 20) -> int:
    """Submit leased wake jobs. Results report APNs submission, never delivery."""
    jobs = store.claim_due_wake_jobs(limit=limit)
    for job in jobs:
        try:
            result = provider.submit(job.wake)
        except Exception:
            result = "provider-retryable"
        store.finish_wake_attempt(job.wake, result, job.attempts)
    return len(jobs)


class WakeRetryWorker:
    """Small in-process poller for persisted transient APNs failures."""

    def __init__(self, store: DurableRelayStore, provider: WakeProvider, *, interval_seconds: float = 2.0):
        self._store = store
        self._provider = provider
        self._interval_seconds = max(0.25, interval_seconds)
        self._stop = threading.Event()
        self._thread: threading.Thread | None = None

    def dispatch_due(self) -> int:
        return dispatch_due_wake_jobs(self._store, self._provider)

    def start(self) -> None:
        if self._thread is not None and self._thread.is_alive():
            return

        def run() -> None:
            while not self._stop.wait(self._interval_seconds):
                try:
                    self.dispatch_due()
                except Exception:
                    # Jobs retain their leases and become claimable after timeout.
                    continue

        self._stop.clear()
        self._thread = threading.Thread(target=run, name="watchlink-apns-wake-retry", daemon=True)
        self._thread.start()

    def stop(self, timeout_seconds: float = 2.0) -> None:
        self._stop.set()
        if self._thread is not None:
            self._thread.join(timeout_seconds)


def create_server(
    store: DurableRelayStore,
    *,
    host: str = "127.0.0.1",
    port: int = 0,
    wake_provider: WakeProvider | None = None,
    ssl_context: ssl.SSLContext | None = None,
    allow_non_loopback_for_tests: bool = False,
) -> ThreadingHTTPServer:
    """Create a server that binds to loopback unless explicitly test-enabled.

    Non-loopback binding always requires TLS. `allow_non_loopback_for_tests`
    exists only for deployment/configuration tests and must not be used to
    publish this prototype.
    """
    if host == "localhost":
        loopback = True
    else:
        try:
            loopback = ipaddress.ip_address(host).is_loopback
        except ValueError:
            loopback = False
    if not loopback and not allow_non_loopback_for_tests:
        raise ValueError("non-loopback binding is disabled")
    if not loopback and ssl_context is None:
        raise ValueError("TLS is required for non-loopback binding")
    server = ThreadingHTTPServer((host, port), make_handler(store, wake_provider))
    server.daemon_threads = True
    if ssl_context is not None:
        server.socket = ssl_context.wrap_socket(server.socket, server_side=True)
    return server


def main() -> int:
    """Run a development instance on loopback. This is not a production deploy tool."""
    parser = argparse.ArgumentParser(description="Run the local-only WatchLink durable relay prototype")
    parser.add_argument("--host", default="127.0.0.1", help="loopback only unless an explicit TLS test server is supplied")
    parser.add_argument("--port", type=int, default=8766)
    parser.add_argument(
        "--database",
        default=os.path.expanduser("~/.local/share/watchlink/durable-relay.sqlite3"),
    )
    arguments = parser.parse_args()
    storage_key = os.environ.get("WATCHLINK_APNS_TOKEN_KEY_BASE64")
    token_cipher = AesGcmPushTokenCipher.from_base64(storage_key) if storage_key else None
    provider: WakeProvider | None = None
    apns_values = (os.environ.get("APNS_TEAM_ID"), os.environ.get("APNS_KEY_ID"),
                   os.environ.get("APNS_PRIVATE_KEY_PATH"))
    if any(apns_values):
        if not all(apns_values):
            raise SystemExit("APNS_TEAM_ID, APNS_KEY_ID and APNS_PRIVATE_KEY_PATH must be set together")
        from relay.apns_provider import APNsWakeProvider
        provider = APNsWakeProvider.from_environment()
    store = DurableRelayStore(arguments.database, push_token_cipher=token_cipher)
    retry_worker = WakeRetryWorker(store, provider) if provider is not None else None
    server = create_server(store, host=arguments.host, port=arguments.port, wake_provider=provider)
    print("WatchLink durable relay development server on {}:{} (APNs provider {})".format(
        *server.server_address[:2], "configured" if provider is not None else "not configured"))
    try:
        if retry_worker is not None:
            retry_worker.start()
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        if retry_worker is not None:
            retry_worker.stop()
        server.server_close()
        close_provider = getattr(provider, "close", None)
        if callable(close_provider):
            close_provider()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
