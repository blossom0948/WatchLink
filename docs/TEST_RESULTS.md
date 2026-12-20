# 빌드 및 자동 검증 결과

2026-12-21 전체 검사 `./scripts/test.sh`가 exit code 0으로 끝났습니다. APK는 `dev.watchlink.app`, versionCode 7로 생성됐고 v0.5.0과 Android debug signer digest가 같습니다. Galaxy 또는 Apple Watch 실기기 연결 검사는 수행하지 않았습니다.

## 환경

- macOS 27.3.0, arm64
- Xcode 27.3, iOS SDK 27.3, watchOS SDK 27.3
- Android Gradle Plugin 9.2.1, Gradle 9.7.1, Kotlin Compose Plugin 2.3.21
- compileSdk 36, targetSdk 36, minSdk 31
- Android Studio JBR 25와 설치된 Android SDK

## 통과

| 검사 | 결과 |
|---|---|
| Android `:app:assembleDebug` | PASS |
| Android `:app:testDebugUnitTest` | PASS, 23 tests, 0 failures |
| watchOS generic Simulator build | PASS, compile only |
| iOS WatchLink test peer generic Simulator build | PASS, compile only |
| Swift protocol smoke | PASS, framing, pairing vector, restart-safe message-ID ledger, 27 shared fixtures |
| Python transport/relay harness | PASS, 11 tests |
| 전체 `./scripts/test.sh` | PASS, exit 0 |
| APK metadata | PASS, `dev.watchlink.app` v0.6.1, versionCode 7 |
| APK signer | PASS, matches v0.5.0 signer `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| APK local SHA-256 | `786ff9d89e52bed4bedf69e44530616f0cdc92a16a24fdf45555a3dd32354c43` |
| APK size | 44,153,223 bytes |

## 실기기에서 미실행

- Galaxy와 Apple Watch Series 7 GPS의 BLE 페어링, 재연결, notification delivery
- HealthKit consent, 실제 센서 sample, Health Connect insert/delete, Samsung Health UI 반영
- Galaxy Telecom 통화 제어, camera preview/shutter, PackageInstaller 확인 화면
- watchOS 백그라운드 BLE 실행 횟수와 전달률
- APNs, TLS relay 운영, iPhone 없는 Apple 초기 설정
- 앱 프로세스 강제 종료 및 기기 재부팅을 포함한 ledger의 실제 기기 복구

시뮬레이터 컴파일과 API 매핑 검사는 실제 센서·BLE radio·Galaxy Health Connect provider의 성공을 증명하지 않습니다. SDK/OS에 따라 기록 유형, 사용자 권한 또는 제조사 정책의 결과가 달라질 수 있습니다. Apple과 Android 앱의 ledger는 중복 테스트에서 재생성 뒤 기존 ID를 거부했으며, 실제 SharedPreferences/UserDefaults를 사용한 장치 재부팅 검증은 아직 하지 않았습니다.

## 재실행

```sh
./scripts/doctor.sh
./scripts/test.sh
```
