# WatchLink v1 protocol assets

- `schema/watchlink-v1.schema.json` describes the current JSON envelope.
- `fixtures/v1/` contains privacy-safe envelope examples for the current message families, including settings and call commands. Values are synthetic. The `hello.json` public-key bytes are not an elliptic-curve public key for handshake use.
- Android `ProtocolTest`, Swift `wire-smoke.swift`, and Python `simulator/transport_lab.py` read these same JSON fixture files.
- The current folder has 17 fixtures spanning handshake, secure envelope, ACK, notification changes, replies, health, battery, calls, settings envelopes, and local controls. Fixtures verify the shared envelope and recognized type. They do not prove every operation is implemented.
- The shared HKDF/SAS vector is separate from the JSON fixture set and is exercised by Kotlin and Swift tests.

These checks establish envelope shape, known v1 message types, size bounds, and a deterministic key-derivation output. Settings fixtures verify envelope compatibility only and do not imply those settings operations are implemented. They do not establish a physical ECDH BLE handshake, authenticated GATT link bonding, persisted cross-path delivery, APNs behavior, or v2 interoperability.

Current production messages use `version: 1` and the existing UUIDs described in [`docs/PROTOCOL.md`](../docs/PROTOCOL.md). `schema_version: 2` examples found in Cross are a separate wire format.
