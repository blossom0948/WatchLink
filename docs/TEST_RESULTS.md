# 빌드 및 자동 검증 결과

전체 검사 `./scripts/test.sh`는 2026-12-21 01:01 Asia/Seoul에 exit code 0으로 끝났습니다. Android 앱과 단위 테스트, watchOS/iOS 컴파일, 공유 프로토콜 벡터, Python transport/relay 검사를 포함합니다. 연결 복구 개선을 포함한 0.5.0 빌드입니다.

## 환경

- macOS 27.3.0, arm64
- Xcode 27.3, iOS SDK 27.3, watchOS SDK 27.3
- 연결된 iPhone 13 mini, iOS 27.4, USB/Xcode Device Hub
- iOS Simulator runtime 27.2 있음
- watchOS Simulator runtime 없음
- Android Gradle Plugin 9.2.1, Gradle Wrapper 9.7.1, Kotlin Compose Plugin 2.3.21
- compileSdk 36, targetSdk 36, minSdk 31
- Android Studio JBR 25를 `scripts/test.sh`가 선택

## 통과

| 검사 | 결과 |
|---|---|
| Android `:app:assembleDebug` | PASS |
| Android `:app:testDebugUnitTest` | PASS, 16 tests, 0 failures |
| watchOS generic Simulator build | PASS, compile only |
| iOS WatchLink test peer generic Simulator build | PASS, compile only |
| Swift protocol smoke | PASS, framing + HKDF/SAS vector + 22 shared JSON fixtures |
| Python transport/relay harness | PASS, 11 tests |
| Complete `./scripts/test.sh` | PASS, exit code 0 |
| Android Watch-style navigation build | PASS, 내 시계·기능·발견하기, 캘린더·날씨·연락처·CameraX screen compile |
| GitHub Release updater parsing | PASS, 4 tests for numeric versions, APK asset selection, checksum, host validation |
| Android PackageInstaller update handoff | PASS, compile. Galaxy install confirmation not run |
| Android BLE recovery implementation | PASS, GATT registration before advertise, Bluetooth-on recovery, sticky service, boot restore opt-in compile |
| GitHub latest Release + anonymous APK download | PASS, v0.5.0, 44,074,467 bytes, SHA-256 matches Release API digest |
| Downloaded APK identity/signature | PASS, `dev.watchlink.app` v0.5.0, signer digest matches the v0.4.0 APK |
| iPhone 13 mini Apple Watch app inspection | PASS, physical built-in app opened. No paired watch, so My Watch settings unavailable |
| iPhone 13 mini test peer install and launch | PASS, developer tool only |

Debug APK is `android/app/build/outputs/apk/debug/app-debug.apk`, approximately 35 MB. App version is 0.5.0 with versionCode 5. Android unit tests are split across three report files with 4, 8, and 4 passing tests.

## 화면 확인

iPhone 13 mini에서 기본 Apple Watch 앱을 직접 열었습니다. **내 시계**는 워치 최초 페어링 안내 상태였고, **페이스 갤러리**와 **발견하기** 화면을 확인했습니다. 워치가 페어링되어 있지 않아 실제 My Watch 설정 목록은 확인할 수 없습니다.

새 Android 탐색 구조는 빌드와 단위 테스트를 통과했습니다. 렌더 확인을 위해 연 medium_phone emulator가 Google system services와 System UI ANR 상태를 보여 화면 확인을 중단했습니다. 현재 구조의 실기기 시각 검증은 Galaxy가 연결된 뒤 필요합니다.

업데이트 확인과 Release APK 파싱·버전 비교는 단위 테스트했습니다. 공개 최신 Release API 조회, APK 익명 다운로드와 SHA-256을 직접 대조했고 package ID, 버전, signer digest도 확인했습니다. ADB에는 Android 기기가 연결되어 있지 않아 Galaxy PackageInstaller UX는 미검증입니다.

## 빌드 알림

- Gradle reports deprecated build features that may stop working in Gradle 10. Current build passes with Gradle 9.7.1.
- Xcode reported that generic destinations lack operating-system version metadata. The targets built successfully.
- No watchOS Simulator runtime is installed, so no watchOS UI or CoreBluetooth session was launched.
- AVD `medium_phone` showed System UI and Google service ANRs during screenshot capture. This is recorded as emulator instability, not an app crash result.
- The Android emulator does not validate a Samsung Galaxy BLE controller, notifications, Telecom behavior, or Health Connect provider ingestion.
- Health Connect permissions, sample writes, HealthKit values, watch haptics, and Samsung Health rendering still require real devices.

## 미실행·미검증

- iPhone 13 mini ↔ physical Galaxy BLE, SAS, ping/ACK, notifications
- Apple Watch Series 7 GPS installation, HealthKit, BLE, background processing, haptics, battery
- Galaxy call control, watch-side call response, and watch audio route
- CameraX preview, shutter, and gallery save on a physical Galaxy
- Real Health Connect record insertion and Samsung Health UI ingestion
- APNs/FCM remote push, TLS deployment, server authentication
- iPhone-free initial setup and reset
- USB Bluetooth dongle compatibility or Apple Watch native protocol
- Calendar, contacts, and weather live data on Galaxy/Apple Watch hardware
- Samsung Camera app remote shutter integration

## 재실행

프로젝트 루트에서 다음을 실행합니다.

```sh
./scripts/doctor.sh
./scripts/test.sh
```
