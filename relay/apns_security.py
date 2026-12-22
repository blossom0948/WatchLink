"""Server-side encryption for Apple push routing tokens.

The APNs provider key and the token-storage key are distinct secrets. Neither
is stored in the repository or in the SQLite database.
"""

from __future__ import annotations

import base64
import os
from typing import Protocol


class PushTokenCipher(Protocol):
    def seal(self, plaintext: bytes, associated_data: bytes) -> bytes: ...
    def open(self, ciphertext: bytes, associated_data: bytes) -> bytes: ...


class AesGcmPushTokenCipher:
    """AES-256-GCM token encryption with a fresh 96-bit nonce per write."""

    NONCE_BYTES = 12
    KEY_BYTES = 32

    def __init__(self, key: bytes):
        if len(key) != self.KEY_BYTES:
            raise ValueError("APNs token storage key must contain exactly 32 bytes")
        try:
            from cryptography.hazmat.primitives.ciphers.aead import AESGCM
        except ImportError as error:
            raise RuntimeError("install relay/requirements-apns.txt for AES-GCM token storage") from error
        self._cipher = AESGCM(bytes(key))

    @classmethod
    def from_base64(cls, encoded: str) -> "AesGcmPushTokenCipher":
        try:
            key = base64.b64decode(encoded, validate=True)
        except (ValueError, TypeError) as error:
            raise ValueError("invalid base64 APNs token storage key") from error
        return cls(key)

    def seal(self, plaintext: bytes, associated_data: bytes) -> bytes:
        nonce = os.urandom(self.NONCE_BYTES)
        return nonce + self._cipher.encrypt(nonce, plaintext, associated_data)

    def open(self, ciphertext: bytes, associated_data: bytes) -> bytes:
        if len(ciphertext) < self.NONCE_BYTES + 16:
            raise ValueError("encrypted APNs token is truncated")
        nonce = ciphertext[:self.NONCE_BYTES]
        return self._cipher.decrypt(nonce, ciphertext[self.NONCE_BYTES:], associated_data)
