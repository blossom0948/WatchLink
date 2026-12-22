# Galaxy and Apple Watch acceptance plan

No Galaxy phone or Apple Watch was connected during V8 builds. The procedures below are the next physical tests. Do not reset the owner’s Watch to attempt a test.

## Capture before testing

- Galaxy model, Android/One UI build, Bluetooth permission state, NotificationListener state, battery policy and Health Connect version.
- Watch model/size/case, GPS or cellular variant, watchOS build, WatchLink installation/signing source and Apple account setup state.
- WatchLink commit, APK version/code/signer, test date, connection mode and anonymized result logs. Exclude identifiers, notification bodies, phone numbers, tokens and health samples.

## Direct BLE and recovery

1. Complete Apple’s normal iPhone setup first. Keep Apple activation/ownership and WatchLink pairing separate.
2. Start WatchLink on both devices, grant only requested permissions, compare the SAS on each screen and confirm on each side.
3. With iPhone and internet off, keep Galaxy and Watch near each other. Verify two-way device info/battery, BLE ATT completion, application receipt, and typed result as separate observations.
4. In a test app, enable notification mirroring explicitly. Send a test notification with a text reply action and, if available, semantic mark-read action. Check Galaxy-origin callback and response. Repeat after source cancellation, allowlist removal and duplicate request.
5. Queue a non-sensitive test message, move out of range, then return. Record delay and duplicates. Repeat Bluetooth off/on, app background, phone lock and restart without force-stop guarantees.
6. Record the watchOS background Bluetooth alert count and whether the OS defers work. Do not use synthetic workouts or timer loops to bypass platform budgets.

## Face import

1. Select a user-owned `.watchface` export in Android SAF. Exercise 1-byte, 3,000-byte boundary, 3,001-byte boundary, maximum-size and malformed files.
2. Confirm Android reports transfer and peer result, and Watch rejects bad order/length/hash without opening Apple's importer.
3. On Watch, tap the explicit Apple import action and record Apple's callback result. Verify separately whether the imported face appears in Apple's gallery. Do not infer active-face change.

## Conditional feature checks

- HealthKit read/write with test records and Health Connect readback, then independently inspect Samsung Health. A Health Connect ACK does not prove Samsung Health display.
- CameraX foreground preview/shutter with a harmless scene. Do not trigger Samsung Camera through undocumented controls.
- Telecom commands only during a consented non-emergency test call. Verify audio routing separately from call-state/control.
- Wi-Fi/hotspot and APNs remain unavailable until their own documented app/server integration is built and signed.

For each test use `DEVICE_PASS`, `DEVICE_FAIL` or `NOT_RUN` plus exact build/model/OS and observed result. A simulator or fake provider never substitutes for physical evidence.
