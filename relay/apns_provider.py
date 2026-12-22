"""Best-effort APNs background wake provider for opaque relay envelopes.

APNs acceptance is not a Watch delivery or display receipt. This provider
sends no user data and no ciphertext. A Watch-side relay client must fetch the
durable envelope after an eligible background wake.
"""

from __future__ import annotations

import json
import hashlib
import os
import time
from typing import Callable, Protocol

from relay.durable_server import PushWake

SANDBOX_HOST = "https://api.sandbox.push.apple.com"
PRODUCTION_HOST = "https://api.push.apple.com"


class APNsTransport(Protocol):
    def post(self, url: str, *, headers: dict[str, str], json_body: dict[str, object]) -> tuple[int, bytes]: ...


class HttpxAPNsTransport:
    """HTTP/2 APNs transport. `httpx[http2]` is loaded only when enabled."""

    def __init__(self, timeout_seconds: float = 8.0):
        try:
            import httpx
        except ImportError as error:
            raise RuntimeError("install relay/requirements-apns.txt to enable APNs HTTP/2") from error
        self._httpx = httpx
        self._client = httpx.Client(http2=True, timeout=timeout_seconds)

    def post(self, url: str, *, headers: dict[str, str], json_body: dict[str, object]) -> tuple[int, bytes]:
        response = self._client.post(url, headers=headers, json=json_body)
        return response.status_code, response.content

    def close(self) -> None:
        self._client.close()


class APNsProviderToken:
    """ES256 provider JWT with Apple's one-hour token lifetime respected."""

    def __init__(self, team_id: str, key_id: str, private_key_pem: bytes,
                 now_seconds: Callable[[], int] | None = None):
        if not team_id or not key_id or not private_key_pem:
            raise ValueError("APNs team, key ID and private key are required")
        self._team_id = team_id
        self._key_id = key_id
        self._private_key_pem = bytes(private_key_pem)
        self._now_seconds = now_seconds or (lambda: int(time.time()))
        self._cached: str | None = None
        self._created_at: int | None = None

    def get(self) -> str:
        now = self._now_seconds()
        if self._cached is not None and self._created_at is not None and now - self._created_at < 45 * 60:
            return self._cached
        try:
            import jwt
        except ImportError as error:
            raise RuntimeError("install relay/requirements-apns.txt to sign APNs provider tokens") from error
        token = jwt.encode({"iss": self._team_id, "iat": now}, self._private_key_pem,
                           algorithm="ES256", headers={"kid": self._key_id})
        self._cached = token.decode("ascii") if isinstance(token, bytes) else token
        self._created_at = now
        return self._cached


class APNsWakeProvider:
    """Send a generic alert or content-free background wake for a queued item."""

    def __init__(self, provider_token: Callable[[], str], transport: APNsTransport,
                 now_seconds: Callable[[], int] | None = None):
        self._provider_token = provider_token
        self._transport = transport
        self._now_seconds = now_seconds or (lambda: int(time.time()))

    def close(self) -> None:
        close = getattr(self._transport, "close", None)
        if callable(close):
            close()

    @classmethod
    def from_environment(cls) -> "APNsWakeProvider":
        team_id = os.environ.get("APNS_TEAM_ID", "")
        key_id = os.environ.get("APNS_KEY_ID", "")
        private_key_path = os.environ.get("APNS_PRIVATE_KEY_PATH", "")
        if not team_id or not key_id or not private_key_path:
            raise RuntimeError("APNS_TEAM_ID, APNS_KEY_ID and APNS_PRIVATE_KEY_PATH are required")
        with open(private_key_path, "rb") as key_file:
            key = key_file.read()
        token = APNsProviderToken(team_id, key_id, key)
        return cls(token.get, HttpxAPNsTransport())

    def submit(self, wake: PushWake) -> str:
        if not wake.apns_token or not wake.topic or wake.environment not in {"sandbox", "production"}:
            return "not-registered"
        now_seconds = self._now_seconds()
        if wake.expires_at_ms is not None and wake.expires_at_ms // 1000 <= now_seconds:
            return "expired"
        host = SANDBOX_HOST if wake.environment == "sandbox" else PRODUCTION_HOST
        expiration = str(max(0, wake.expires_at_ms // 1000)) if wake.expires_at_ms is not None else "0"
        push_type = wake.push_type if wake.push_type in {"background", "alert"} else "background"
        headers = {
            "authorization": "bearer " + self._provider_token(),
            "apns-topic": wake.topic,
            "apns-push-type": push_type,
            "apns-priority": "10" if push_type == "alert" else "5",
            "apns-expiration": expiration,
            # Background wakes coalesce by recipient. Alerts retain distinct IDs
            # so the system can present independent, generic notification cards.
            "apns-collapse-id": hashlib.sha256(
                (wake.peer_id + "\0" + wake.recipient_device_id +
                 ("\0" + wake.logical_message_id if push_type == "alert" else "")).encode("utf-8")
            ).hexdigest()[:32],
        }
        # The relay never sends original app, title, body, or ciphertext in APNs.
        if push_type == "alert":
            body: dict[str, object] = {
                "aps": {
                    "alert": {"title": "WatchLink", "body": "새 알림이 도착했습니다."},
                    "sound": "default",
                    "category": "WATCHLINK_INBOX",
                    "thread-id": "WatchLink",
                },
                "watchlink_message_id": wake.logical_message_id,
            }
        else:
            body = {"aps": {"content-available": 1}}
        try:
            status, response_body = self._transport.post(
                host + "/3/device/" + wake.apns_token,
                headers=headers,
                json_body=body,
            )
        except Exception:
            return "provider-retryable"
        if status == 200:
            return "apns-accepted"
        if status == 410:
            return "token-expired"
        if status == 429:
            return "provider-rate-limited"
        if status >= 500:
            return "provider-retryable"
        if status == 403:
            return "provider-auth-failed"
        if status == 400:
            try:
                reason = json.loads(response_body.decode("utf-8")).get("reason")
            except (UnicodeDecodeError, json.JSONDecodeError, AttributeError):
                reason = None
            if reason in {"BadDeviceToken", "DeviceTokenNotForTopic"}:
                return "invalid-token"
        return "provider-rejected"
