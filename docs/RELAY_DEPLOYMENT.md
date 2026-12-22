# WatchLink relay and APNs status

## Native app path

Android and watchOS now have native authenticated HTTPS clients for the durable relay v1 routes. Both use their existing persistent paired ECDH identity to derive a domain-separated relay key, encrypt the complete WatchLink message with AES-GCM, bind the pair ID, sender, recipient, message ID and expiry as AAD, and validate the same fields after decryption. The Android bearer token is sealed with Android Keystore. The Watch bearer token is stored in Keychain. Encrypted relay bytes are cached against the durable local outbox message ID so transport retries do not create different ciphertext for an already accepted idempotency key.

When BLE is ready, the current app router uses the BLE outbox. When BLE is unavailable, it submits queued messages to HTTPS and polls the inbox. The Galaxy service polls while its foreground service is running. The Watch checks at launch, while visible, and through a best-effort timer. These schedules do not guarantee all-day background execution. The app screens include relay setup, nonce health check, sync and authenticated revoke.

The relay pair credentials are still provisioned out of band. `scripts/provision-relay-pair.py` creates one token per device and writes the tokens once to a new mode-0600 file. The Galaxy token is entered in Android. A user-triggered `relay_config` message can then send the Watch token and matching pair/device IDs over the SAS-authenticated, app-encrypted BLE link to the Watch Keychain. The server itself does not mint or approve credentials over this BLE message. Never put token files, APNs keys or relay encryption keys into Git or APK assets.

## Local durable relay

`relay/durable_server.py` is a loopback-only SQLite prototype. It provides per-device bearer authentication, durable ciphertext inboxes, ordered app ACKs, deduplication, TTL and queue limits, per-pair revoke, encrypted APNs token registration and retry jobs. The database key is a 32-byte secret supplied through `WATCHLINK_APNS_TOKEN_KEY_BASE64`. APNs provider settings are `APNS_TEAM_ID`, `APNS_KEY_ID` and `APNS_PRIVATE_KEY_PATH`.

`POST /v1/envelopes` accepts an optional `notification_mode` of `background` or `alert`. Notification messages from Android request the alert form. The relay commits the envelope before dispatching a push. An alert contains only the fixed text “WatchLink · 새 알림이 도착했습니다.” and the opaque WatchLink message ID. It does not include the source app name, source title/body, ciphertext or reply data. Other message types use a content-free background wake. The Watch fetches, decrypts, deduplicates and ACKs the envelope over HTTPS. Provider acceptance is tracked separately from app receipt and display.

`GET /healthz`, `POST /v1/register`, `POST /v1/envelopes`, `GET /v1/inbox`, `POST /v1/acks` and `POST /v1/revoke` are implemented. Pair credentials can be created only through the local provisioning helper/store, not through a public endpoint. Do not bind this prototype to a LAN or public interface. Public deployment requires a separately reviewed HTTPS service, backup/restore, secret management, abuse controls, retention policy and operator monitoring.

## Watch APNs registration

After the user grants WatchLink notification permission, the watchOS target asks WatchKit to register directly with APNs on app launch and after permission approval. The token callback posts the variable-length token, bundle topic and development/production environment to `/v1/register` using the Watch device bearer token. The token is not persisted by the app. The relay encrypts it at rest when configured with its server-side key. The target entitlements select development for Debug and production for Release.

No Apple signing or entitlement bypass is used. A signed Watch target with the Push capability, a matching provisioning profile, a valid Apple Developer account and a server-side APNs provider key are required for actual registration and sending. Those credentials were not provided, no public relay was deployed, and no APNs request was sent to Apple during this work. APNs acceptance is not proof of Watch delivery. Alert and background delivery can be delayed or omitted by the operating system.

## Tests

```sh
python3 -m unittest discover -s simulator/tests -v
./scripts/test-relay-apns.sh
./scripts/test.sh
```

The deterministic Python suite exercises authenticated registration, envelope persistence, notification mode, generic APNs request construction, token rotation/revocation and retries using fake provider responses. Android and watchOS generic builds verify code compilation. These checks do not test the native clients against a deployed server or prove delivery to a physical Watch. UI instrumentation is not run unless an authorized Android device or emulator is attached.

## References

- [Apple WatchKit direct APNs registration](https://developer.apple.com/documentation/watchkit/wkapplication/registerforremotenotifications())
- [Apple watchOS notification handling](https://developer.apple.com/documentation/watchos-apps/enabling-and-receiving-notifications)
- [Apple low-level networking on watchOS](https://developer.apple.com/documentation/technotes/tn3135-low-level-networking-on-watchos)
