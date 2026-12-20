# Research overview

## Project target

WatchLink's target is a locally controlled Galaxy + Apple Watch Series 7 GPS setup with no daily iPhone dependency. On this build, the Apple Watch system activation path remains research. The supported everyday track starts after the owner has configured the watch through Apple's official setup flow. WatchLink's Android peripheral and watchOS central establish an app-level link separately.

## Current independent setup evidence

The current Apple Watch Companion repository is the strongest newly checked external lead. Its upstream README and release evidence report several Apple Watch/host combinations. Its no-root Android mode uses an external USB Bluetooth controller through Android's public USB Host path. The no-root document reports watch discovery on one unrooted Samsung `SM-S931B` with an RTL8761B/BU adapter. The same repository says stock, unpatched Android's built-in HCI route is blocked. This is not a WatchLink test, not proof for this user's Galaxy model, and not proof that a Series 7 GPS has completed owner authorization or account setup. Its repository license is not declared.

AWACTIWOW independently reports pairing, activation, reconnect and notification behavior for one Pi Zero 2 W plus one Series 11 GPS/watchOS 26.2 combination. Its stated personal, non-commercial license forbids code reuse in this project absent permission. Cross projects suggest useful BLE/HealthKit ideas, while CrossWatch explicitly says its notification route is dormant. OpiConnect demonstrates a BLE foreground + APNs background design, but its PolyForm Shield license is a reason to keep only architecture-level observations.

See [UPSTREAM_AUDIT.md](UPSTREAM_AUDIT.md) for commit, source paths, evidence scope, and license findings.

## Tracks being implemented

1. Official setup path plus encrypted BLE app link.
2. iPhone CoreBluetooth test peer for pre-watch Galaxy radio validation.
3. Shared v1 protocol schema and fixtures for Kotlin, Swift, and Python parsing tests.
4. Deterministic transport harness for out-of-order chunks, TTL, ACK, idempotency, and BLE-to-relay route simulation.
5. Loopback in-memory relay stub that stores opaque test ciphertext only. APNs/FCM and public network deployment remain separate work.
6. Read-only Android USB Host enumeration. It reports whether USB Host is available and how many devices are attached. It does not open or control a dongle.

## Tracks not claimed as complete

- iPhone-free system activation or reset.
- Private Apple stack interoperability or account setup.
- Series 7 GPS BLE/background behavior.
- Galaxy call audio on Watch.
- Samsung Health UI ingestion.
- APNs remote delivery and durable cross-path data delivery.
