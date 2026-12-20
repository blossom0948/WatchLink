"""Loopback-only, in-memory encrypted-payload relay stub. Not a production APNs server."""

from __future__ import annotations

import base64
import json
import re
import threading
import time
from dataclasses import dataclass
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from typing import Callable
from urllib.parse import urlparse

MAX_REQUEST_BYTES = 16_384
MAX_CIPHERTEXT_BYTES = 8192
MAX_TTL_MS = 24 * 60 * 60 * 1000
ID_PATTERN = re.compile(r"^[A-Za-z0-9._:-]{1,128}$")


@dataclass(frozen=True)
class RelayMessage:
    recipient_id: str
    message_id: str
    expires_at_ms: int
    ciphertext: bytes


class RelayStore:
    def __init__(self, now_ms: Callable[[], int] | None = None):
        self.now_ms = now_ms or (lambda: int(time.time() * 1000))
        self.messages: dict[tuple[str, str], RelayMessage] = {}
        self.lock = threading.RLock()

    def enqueue(self, item: RelayMessage) -> bool:
        if not isinstance(item.recipient_id, str) or not isinstance(item.message_id, str):
            raise ValueError("invalid identifier")
        if not isinstance(item.expires_at_ms, int) or isinstance(item.expires_at_ms, bool):
            raise ValueError("expiry must be an integer")
        if not isinstance(item.ciphertext, bytes) or not item.ciphertext or len(item.ciphertext) > MAX_CIPHERTEXT_BYTES:
            raise ValueError("ciphertext size outside allowed range")
        with self.lock:
            now = self.now_ms()
            if item.expires_at_ms <= now or item.expires_at_ms > now + MAX_TTL_MS:
                raise ValueError("expiry outside allowed window")
            if not ID_PATTERN.fullmatch(item.recipient_id) or not ID_PATTERN.fullmatch(item.message_id):
                raise ValueError("invalid identifier")
            self.expire()
            key = (item.recipient_id, item.message_id)
            if key in self.messages:
                return False
            self.messages[key] = item
            return True

    def poll(self, recipient_id: str, limit: int = 50) -> list[RelayMessage]:
        if not isinstance(recipient_id, str) or not ID_PATTERN.fullmatch(recipient_id):
            raise ValueError("invalid recipient")
        with self.lock:
            self.expire()
            return [item for item in self.messages.values() if item.recipient_id == recipient_id][:limit]

    def acknowledge(self, recipient_id: str, message_id: str) -> bool:
        if not isinstance(recipient_id, str) or not isinstance(message_id, str):
            raise ValueError("invalid identifiers")
        with self.lock:
            self.expire()
            return self.messages.pop((recipient_id, message_id), None) is not None

    def expire(self) -> None:
        with self.lock:
            now = self.now_ms()
            self.messages = {key: item for key, item in self.messages.items() if item.expires_at_ms > now}


def make_handler(store: RelayStore):
    class Handler(BaseHTTPRequestHandler):
        server_version = "WatchLinkRelayStub/0.1"

        def log_message(self, format, *args):
            # Do not log opaque payloads, identifiers, or request bodies.
            return

        def _write(self, status: int, body: dict) -> None:
            encoded = json.dumps(body, separators=(",", ":")).encode()
            self.send_response(status)
            self.send_header("Content-Type", "application/json")
            self.send_header("Content-Length", str(len(encoded)))
            self.end_headers()
            self.wfile.write(encoded)

        def _body(self) -> dict:
            length = int(self.headers.get("Content-Length", "0"))
            if not 0 < length <= MAX_REQUEST_BYTES:
                raise ValueError("invalid request size")
            if self.headers.get_content_type() != "application/json":
                raise ValueError("application/json required")
            value = json.loads(self.rfile.read(length))
            if not isinstance(value, dict):
                raise ValueError("object required")
            return value

        def do_GET(self):
            if urlparse(self.path).path == "/healthz":
                self._write(200, {"ok": True, "mode": "local-stub", "apns": False})
            else:
                self._write(404, {"error": "not found"})

        def do_POST(self):
            path = urlparse(self.path).path
            try:
                body = self._body()
                if path == "/v1/messages":
                    recipient = body.get("recipient_id")
                    message_id = body.get("message_id")
                    expiry = body.get("expires_at_ms")
                    encoded = body.get("ciphertext_b64")
                    if not isinstance(expiry, int) or isinstance(expiry, bool) or not isinstance(encoded, str):
                        raise ValueError("invalid envelope")
                    ciphertext = base64.b64decode(encoded, validate=True)
                    created = store.enqueue(RelayMessage(recipient, message_id, expiry, ciphertext))
                    self._write(202 if created else 200, {"accepted": created, "duplicate": not created})
                elif path == "/v1/poll":
                    recipient = body.get("recipient_id")
                    items = store.poll(recipient)
                    self._write(200, {"messages": [
                        {"message_id": item.message_id, "expires_at_ms": item.expires_at_ms,
                         "ciphertext_b64": base64.b64encode(item.ciphertext).decode("ascii")}
                        for item in items
                    ]})
                elif path == "/v1/ack":
                    recipient, message_id = body.get("recipient_id"), body.get("message_id")
                    if not isinstance(recipient, str) or not isinstance(message_id, str):
                        raise ValueError("invalid identifiers")
                    removed = store.acknowledge(recipient, message_id)
                    self._write(200, {"acknowledged": removed})
                else:
                    self._write(404, {"error": "not found"})
            except (ValueError, TypeError, json.JSONDecodeError) as error:
                self._write(400, {"error": str(error)})

    return Handler


def main() -> None:
    server = ThreadingHTTPServer(("127.0.0.1", 8765), make_handler(RelayStore()))
    print("WatchLink local relay stub listening on http://127.0.0.1:8765 (APNs disabled)")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
