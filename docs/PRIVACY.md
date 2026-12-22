# WatchLink data handling summary

## Direct paired BLE

- Notification mirroring starts with an empty allowlist. Sensitive and selected system notification classes are excluded. Users choose which packages may mirror.
- Notification text and optional thumbnail travel through the authenticated app-level ECDH/AES-GCM BLE session. The Android durable outbox stores an AES-GCM envelope with Android Keystore key material. Watch durable messages are sealed with a Keychain key before file-protected storage.
- The Watch can request an original app action only while the source notification is active and still eligible. A semantic mark-read result means a request was issued. WatchLink cannot inspect whether the source app later marked it read.
- Notifications do not enter the relay prototype. No remote app relay client is connected.

## Face files

Android reads only the document the user selects. WatchLink accepts `.watchface` files up to 10 MB, checks SHA-256, sends encrypted BLE chunks and deletes the temporary Watch copy after Apple's import callback or user cancellation. The imported Apple face may remain in Apple's own library after WatchLink removes its temporary copy. WatchLink cannot enumerate, read or switch the active system face.

## Relay prototype

The SQLite relay stores opaque ciphertext and routing/TTL metadata locally. Credential token hashes are stored instead of bearer tokens. Authenticated APNs device tokens are encrypted with AES-256-GCM when a separately provided 32-byte key is configured. POSIX database and parent directory modes are restricted. An optional APNs provider sends only content-free background wakes and stores transient retries durably. The server is bound to loopback and has no Android/watchOS relay client, WatchKit token-registration callback, secure pair-enrollment flow, or production TLS deployment. APNs credentials and device delivery are unverified. Do not use it for real notifications or health data.

## Deletion limits

Android’s local erase removes Android trust/outbox/cache and app-private appearance state. Watch data, health records already written to Health Connect, Apple HealthKit records, exported files and any future server data need separate user-directed deletion. There is currently no live server credential to revoke from either app.
