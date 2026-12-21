# 빌드 및 자동 검증 결과

v0.6.4에서 전체 자동 검증을 다시 실행했습니다. Galaxy와 Apple Watch Series 7 GPS 실기기 연결 검사는 현재 장치가 Mac에 연결되지 않아 수행할 수 없었습니다.

## v0.6.4 전체 자동 검사

| 검사 | 결과 |
|---|---|
| 전체 `./scripts/test.sh` | PASS · exit 0 |
| Android `:app:assembleDebug` | PASS |
| Android unit tests | PASS · 32 tests, 0 failures |
| watchOS generic Simulator build | PASS · compile only |
| iOS WatchLink test peer generic build | PASS · compile only |
| Swift protocol smoke | PASS · framing, pairing, restart-safe ID ledger, 27 shared fixtures |
| Python transport/relay harness | PASS · 11 tests |
| APK identity | `dev.watchlink.app` · v0.6.4 · versionCode 10 |
| APK size / SHA-256 | 44,400,943 bytes · `c12f37d0273782dbbc954f1b3a8c1a6d3c872fa57bf1d4d5117e661e1815a4ed` |
| APK signer | `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` · matches public v0.6.3 APK |
| Galaxy/Watch physical test | NOT_RUN · Android 및 실제 iPhone/Watch를 현재 찾지 못함 |

Android 빌드에서 향후 Gradle 10에서 제거 예정인 deprecated-feature warning이 나왔습니다. Xcode generic destination은 OS version metadata warning을 출력했지만 두 compile은 성공했습니다. 에뮬레이터는 실행하지 않았습니다.

## v0.6.3 빌드 확인

| 검사 | 결과 |
|---|---|
| Android `:app:assembleDebug` | PASS |
| watchOS generic Simulator build | PASS · compile only |
| Android unit tests | NOT_RUN |
| iOS test peer build | NOT_RUN |
| APK identity | `dev.watchlink.app` · v0.6.3 · versionCode 9 |
| APK size / SHA-256 | 44,346,187 bytes · `417348aef8b82ab2a7d7e885580844930909b12a3c335e4f0680edc5d55bca76` |
| APK signer | `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` · matches previous APK |

Android printed Gradle deprecated-feature warnings. The generic watchOS destination printed an OS-version metadata warning. Both build commands returned exit code 0.

## v0.6.2 마지막 전체 자동 검사

## 환경

- macOS 27.3.0, arm64
- Xcode 27.3, iOS SDK 27.3, watchOS SDK 27.3
- Android Gradle Plugin 9.2.1, Gradle 9.7.1, Android Studio JBR 25
- compileSdk 36, targetSdk 36, minSdk 31

## 통과

| 검사 | 결과 |
|---|---|
| Android `:app:assembleDebug` | PASS |
| Android `:app:testDebugUnitTest` | PASS, 26 tests, 0 failures |
| watchOS generic Simulator build | PASS, compile only |
| iOS WatchLink test peer generic build | PASS, compile only |
| Swift protocol smoke | PASS, framing, pairing vector, restart-safe message-ID ledger, 27 shared fixtures |
| Python transport/relay harness | PASS, 11 tests |
| 전체 `./scripts/test.sh` | PASS, exit 0 |
| Android 홈 화면 및 발견하기 렌더 | PASS, `echo_verify` emulator, 1080 × 2400 캡처 |
| APK metadata | PASS, `dev.watchlink.app` v0.6.2, versionCode 8 |
| APK signer | PASS, matches v0.6.1 signer `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| APK local SHA-256 | `1900e1401376c1d4df2449fbf77f89a032dd2d28a6e768adfa3cfa7bdeb83218` |
| APK size | 44,243,711 bytes |

## 실기기에서 미실행

- Galaxy와 Apple Watch Series 7 GPS의 BLE pairing, 재연결, 알림 전달, 실제 앱 RemoteInput 답장
- HealthKit 권한과 실제 센서 sample, Health Connect insert/delete 및 Samsung Health 화면 반영
- Galaxy Telecom 통화 제어, WatchLink CameraX hardware shutter, PackageInstaller 승인 화면
- watchOS 백그라운드 BLE 실행 횟수와 장시간 전달률
- APNs와 운영 TLS relay, iPhone 없이 Apple 최초 설정
- 앱 프로세스 종료 및 기기 재부팅 뒤의 BLE 복구

에뮬레이터 캡처는 Compose 레이아웃 렌더만 확인합니다. Android/Galaxy BLE radio나 Apple Watch 동작을 증명하지 않습니다. Generic Xcode destination에서 OS version metadata 경고가 나왔지만 두 타깃 빌드는 성공했습니다. Gradle은 향후 Gradle 10에서 제거 예정인 deprecated 기능 경고를 표시했습니다.

## 재실행

```sh
./scripts/doctor.sh
./scripts/test.sh
```
