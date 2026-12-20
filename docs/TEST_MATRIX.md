# 배송 전·배송 후 테스트 매트릭스

`PASS`는 해당 열의 device/scope에서만 유효합니다. simulator 결과를 Apple Watch Series 7 GPS에 승격하지 않습니다.

| 영역 | 배송 전 실행 | 배송 후 실행 | 보고할 증거 |
|---|---|---|---|
| Android build | Gradle debug APK + Kotlin unit tests | 순정 Galaxy 설치/런치 | SDK/모델/빌드 로그 |
| watchOS build | generic watchOS Simulator target | Series 7 GPS signed install | Xcode scheme, watchOS build, app launch |
| iOS BLE peer | generic iOS Simulator compile | iPhone test peer ↔ Galaxy 실제 GATT | RSSI, subscribe, SAS, ping ACK, timestamps |
| Watch BLE | protocol unit tests only | Galaxy ↔ Series 7 GPS, app open / background | ACK, disconnect/reconnect, loss counters |
| notification | fake fixture and local protocol | opted-in app test notification and RemoteInput | action capability, reply result; do not log content |
| call control | fake call state/API permission checks | user-approved ordinary call test | Call ID state and endpoint, no auto-call |
| Health Connect | 7-type permission screen and empty state | steps, heart rate, distance, active calories, oxygen saturation, sleep, workout. Samsung Health UI separately | origin, record ID, data type, observed UI |
| relay | loopback HTTP stub, TTL/dedup/ACK | separately approved APNs sandbox test | APNs response and watch visible alert |
| iPhone-free setup | state machine and upstream audit | only separately approved, recoverable research | exact watch/build/host/transport/owner state |
| long-running | fake clock, queue and stale command | screen-off, range-loss, 1/8/24-hour run | retry count, battery, duplicate and loss metrics |

## Current checked tests

- `./scripts/test.sh` now runs Android unit tests, watchOS compile, iOS test-peer compile, Swift protocol smoke, and Python transport/relay tests.
- Python BLE framing is a deterministic unit model. It does not produce radio packets and is not a BLE simulator.
- iOS simulator cannot pair over BLE to an Android emulator. Real peer validation requires an iPhone and a physical Galaxy.
- No physical Apple Watch Series 7 GPS test is possible in the current environment.
