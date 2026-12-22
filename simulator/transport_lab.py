"""Dependency-free transport and delivery test harness. It does not emulate BLE radio behavior."""

from __future__ import annotations

import base64
import json
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

MAX_MESSAGE_BYTES = 8192
KNOWN_V1_TYPES = {
    "hello", "secure", "ping", "ack", "result", "error", "unpair",
    "notification", "notification_remove", "notification_snapshot_begin", "notification_snapshot_end", "notification_refresh", "reply", "snooze", "notification_dismiss", "notification_mark_read", "watch_face_import_begin", "watch_face_import_chunk", "watch_face_import_finish", "watch_face_import_cancel", "workout_live", "call_state",
    "call_command", "health", "health_ack", "battery", "music_command", "find_phone", "find_watch",
    "settings_patch", "settings_result", "calendar_snapshot", "weather_snapshot", "contacts_snapshot", "camera_command", "message_compose", "call_history_snapshot", "timer_request", "phone_battery", "relay_config",
}
MAX_IN_FLIGHT = 8
MAX_CHUNKS = MAX_MESSAGE_BYTES


class InvalidFrame(ValueError):
    pass


@dataclass
class PendingFrame:
    created_ms: int
    total: int
    parts: dict[int, bytes]


class Reassembler:
    """Mirrors the documented 8-byte WatchLink frame header, with injected time."""

    def __init__(self, now_ms: Callable[[], int], timeout_ms: int = 15_000):
        self.now_ms = now_ms
        self.timeout_ms = timeout_ms
        self.pending: dict[int, PendingFrame] = {}

    def accept(self, packet: bytes) -> bytes | None:
        if len(packet) < 9:
            raise InvalidFrame("frame is shorter than header plus one body byte")
        self.pending = {
            key: frame for key, frame in self.pending.items()
            if self.now_ms() - frame.created_ms < self.timeout_ms
        }
        frame_id = int.from_bytes(packet[0:4], "big")
        index = int.from_bytes(packet[4:6], "big")
        total = int.from_bytes(packet[6:8], "big")
        body = packet[8:]
        if total < 1 or total > MAX_CHUNKS or index >= total:
            raise InvalidFrame("invalid chunk index/count")
        if frame_id not in self.pending and len(self.pending) >= MAX_IN_FLIGHT:
            raise InvalidFrame("too many incomplete messages")
        frame = self.pending.setdefault(frame_id, PendingFrame(self.now_ms(), total, {}))
        if frame.total != total:
            raise InvalidFrame("chunk count changed during message")
        prior = frame.parts.get(index)
        if prior is not None and prior != body:
            raise InvalidFrame("conflicting duplicate chunk")
        frame.parts[index] = body
        if sum(map(len, frame.parts.values())) > MAX_MESSAGE_BYTES:
            self.pending.pop(frame_id, None)
            raise InvalidFrame("message exceeds byte limit")
        if len(frame.parts) != total:
            return None
        result = b"".join(frame.parts[i] for i in range(total))
        self.pending.pop(frame_id, None)
        if len(result) > MAX_MESSAGE_BYTES:
            raise InvalidFrame("message exceeds byte limit")
        return result


def fragment(data: bytes, packet_size: int, frame_id: int = 1) -> list[bytes]:
    if packet_size < 9 or not data or len(data) > MAX_MESSAGE_BYTES:
        raise InvalidFrame("invalid message or packet size")
    body_size = packet_size - 8
    count = (len(data) + body_size - 1) // body_size
    if count > 65_535:
        raise InvalidFrame("too many chunks")
    return [
        frame_id.to_bytes(4, "big") + index.to_bytes(2, "big") + count.to_bytes(2, "big")
        + data[index * body_size:(index + 1) * body_size]
        for index in range(count)
    ]


def validate_v1_message(message: object) -> None:
    if not isinstance(message, dict):
        raise ValueError("envelope must be a JSON object")
    if message.get("version") != 1 or isinstance(message.get("version"), bool):
        raise ValueError("unsupported schema version")
    message_id = message.get("id")
    kind = message.get("type")
    timestamp = message.get("timestamp")
    payload = message.get("payload")
    if not isinstance(message_id, str) or not message_id.strip() or len(message_id.encode()) > 128:
        raise ValueError("invalid id")
    if not isinstance(kind, str) or kind not in KNOWN_V1_TYPES:
        raise ValueError("invalid type")
    if not isinstance(timestamp, int) or isinstance(timestamp, bool) or timestamp <= 0:
        raise ValueError("invalid timestamp")
    if not isinstance(payload, dict):
        raise ValueError("payload must be an object")
    ttl = message.get("ttlMs", 300_000)
    if not isinstance(ttl, int) or isinstance(ttl, bool) or not 1 <= ttl <= 604_800_000:
        raise ValueError("invalid ttlMs")
    encoded = json.dumps(message, separators=(",", ":")).encode()
    if len(encoded) > MAX_MESSAGE_BYTES:
        raise ValueError("envelope exceeds byte limit")


@dataclass(frozen=True)
class LabMessage:
    message_id: str
    opaque_payload: bytes
    expires_at_ms: int


class DeliveryCoordinator:
    """Test model for BLE -> relay fallback and one-effect delivery semantics."""

    def __init__(self, now_ms: Callable[[], int]):
        self.now_ms = now_ms
        self.pending: dict[str, LabMessage] = {}
        self.delivered: set[str] = set()
        self.acknowledged: set[str] = set()
        self.attempts: dict[str, list[str]] = {}

    def enqueue(self, message: LabMessage) -> bool:
        if not message.message_id or message.expires_at_ms <= self.now_ms():
            return False
        if message.message_id in self.pending or message.message_id in self.acknowledged:
            return False
        self.pending[message.message_id] = message
        return True

    def send(self, message_id: str, path: str, send_payload: Callable[[bytes], bool]) -> bool:
        message = self.pending.get(message_id)
        if message is None or message.expires_at_ms <= self.now_ms():
            self.pending.pop(message_id, None)
            return False
        self.attempts.setdefault(message_id, []).append(path)
        return send_payload(message.opaque_payload)

    def receive_once(self, message: LabMessage) -> bool:
        if message.expires_at_ms <= self.now_ms() or message.message_id in self.delivered:
            return False
        self.delivered.add(message.message_id)
        return True

    def acknowledge(self, message_id: str) -> bool:
        if message_id not in self.pending:
            return False
        self.pending.pop(message_id)
        self.acknowledged.add(message_id)
        return True


def load_v1_fixtures(root: Path) -> list[tuple[str, dict]]:
    fixture_dir = root / "protocol" / "fixtures" / "v1"
    loaded = []
    for path in sorted(fixture_dir.glob("*.json")):
        message = json.loads(path.read_text(encoding="utf-8"))
        validate_v1_message(message)
        loaded.append((path.name, message))
    return loaded


def opaque_payload(encoded: str) -> bytes:
    return base64.b64decode(encoded, validate=True)
