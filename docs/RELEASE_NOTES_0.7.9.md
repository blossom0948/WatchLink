# WatchLink 0.7.9

## Highlights

- Shortened the first connection flow and put `워치`, `기능`, and `기능 상태` on a persistent bottom bar.
- Added a searchable, filterable inventory of all 83 V5 capabilities. Each row expands to show implementation scope, required access, limitations, and evidence.
- Added a required Android nearby-device permission gate. Denying Bluetooth connection or advertising access closes the app. Optional notification, Health Connect, and call permissions remain optional.
- Kept advanced options available behind a collapsed settings section.
- Continued durable encrypted relay, BLE retry, watch-face transfer, Health Connect, notification, and call handoff work. Physical device behavior remains clearly marked unverified.
- Aligned the watchOS project marketing and build versions to 0.7.9 / 20.

## Current V5 inventory

- 21 implemented in code, pending Galaxy and Apple Watch field validation
- 38 partially implemented
- 2 not implemented
- 22 blocked by platform limits, still under research, or awaiting evidence

The two unimplemented entries need work beyond a source-only Android/watchOS release.

- `C09` requires a real app-to-app voice service, including media transport, authenticated call signalling, network traversal or a deployed relay, and Apple/Android call integration. CallKit and Android Telecom provide system call integration, but the calling service and media transport still need to exist.
- `R03` refers to Apple App Store/TestFlight and Google Play distribution. This release is an Android sideload APK on GitHub. Store distribution still requires the owner’s developer accounts, platform signing and review.

## Validation

- Android unit tests 105 passed
- Android 16 emulator UI tests 7 passed
- Android lint passed
- watchOS and iOS test-peer generic builds passed
- Swift shared protocol fixtures 43 passed
- relay and transport tests 38 passed
- Galaxy and Apple Watch Series 7 physical acceptance tests were not run

The APK is signed by the same Android debug certificate as public v0.7.6, so the existing WatchLink sideload updater can accept this build. Google Play distribution requires a separately managed release signing key.
