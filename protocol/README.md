# WatchLink v1 protocol assets

- `schema/watchlink-v1.schema.json` describes the current JSON envelope.
- `fixtures/v1/` contains privacy-safe envelope examples for the current message families, including settings and call commands. Values are synthetic. The `hello.json` public-key bytes are not an elliptic-curve public key for handshake use.
- Android `ProtocolTest`, Swift `wire-smoke.swift`, and Python `simulator/transport_lab.py` read these same JSON fixture files.
- The current folder has 42 fixtures spanning legacy and capability-bearing hello messages, secure envelope, ACK, notification changes and read requests, face-import transfer envelopes, replies, health, battery, calls, settings envelopes, and local controls. Fixtures verify the shared envelope and recognized type. They do not prove every operation is implemented.
- The shared HKDF/SAS vector is separate from the JSON fixture set and is exercised by Kotlin and Swift tests.

These checks establish envelope shape, known v1 message types, size bounds, and a deterministic key-derivation output. Settings fixtures verify envelope compatibility only and do not imply those settings operations are implemented. They do not establish a physical ECDH BLE handshake, authenticated GATT link bonding, persisted cross-path delivery, APNs behavior, or v2 interoperability.

## V8 optional capabilities and receipts

Version 1 `hello.payload.capabilities` is optional. Older peers omit it and continue using the BLE/ATT completion path. V8 peers advertise `durable_outbox_v1`, `app_ack_v1`, `notification_mark_read_v1`, and `watch_face_import_v1`. Receivers ignore unknown capability strings and must not send a new message type unless the remote peer advertised support.

For peers advertising `app_ack_v1`, an encrypted `ack` with payload `for` and status `received` or `duplicate` means the peer app persisted the message ID in its replay ledger. It does not mean a side effect was applied. Existing typed `result`, `settings_result`, and `health_ack` messages remain the application-result channel. BLE indication/ATT write completion is tracked separately. Legacy peers without this capability do not receive generic receipts, and the sender retires an envelope after the corresponding BLE frame sequence completes.

`notification_mark_read` is permitted only when `notification_mark_read_v1` is advertised. Its platform operation remains a user-initiated request through the source app's semantic mark-as-read PendingIntent. The response says a request was issued, not that the source app confirmed read state.

`watch_face_import_begin`, `watch_face_import_chunk`, `watch_face_import_finish`, and `watch_face_import_cancel` require `watch_face_import_v1`. A transfer is one active file per Watch, limited to 10,000,000 bytes and sequential 3,000-byte chunks. The Watch verifies exact length and SHA-256 before offering an explicit ClockKit import action. A `pending_user_confirmation` response indicates validation only. `apple_import_completed` is sent after Apple's import callback succeeds. It does not report or change the active face.

Current production messages use `version: 1` and the existing UUIDs described in [`docs/PROTOCOL.md`](../docs/PROTOCOL.md). `schema_version: 2` examples found in Cross are a separate wire format.
