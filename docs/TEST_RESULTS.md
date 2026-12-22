# 빌드 및 자동 검증 결과

## WatchLink 0.8.1 · 2026-12-22

| 검사 | 결과 |
|---|---|
| `bash scripts/test.sh` | PASS · exit 0 |
| Android JUnit / UI | PASS · 105 unit tests, 7 Android 16 emulator tests |
| Android lint | PASS |
| watchOS / iOS TestPeer generic build | PASS · compile only |
| Swift / Python | PASS · 43 fixtures, 38 relay/transport tests |
| V5 inventory | PASS · all 83 rows generate the in-app asset |
| APK identity / SHA-256 | v0.8.1 · versionCode 22 · `e5f6c0562d024a5ad82dd0c7b086ac9cc307c3c63d3657bf156641f1d6ae57db` |
| Public release asset | PASS · anonymous download byte-for-byte matches local APK |
| In-app update path | PASS · v0.8.0 emulator downloaded v0.8.1 and opened PackageInstaller · final installation not approved |
| Physical Galaxy / Apple Watch | NOT_RUN |

R01 is still marked partial. Earlier evidence on the Android 16 emulator verified Release lookup, download, SHA-256 and signer checks, and PackageInstaller launch. Play Protect requested a Google scan before final installation. That prompt was not accepted. This is not physical Galaxy acceptance evidence. The v0.8.1 APK asset was anonymously downloaded and matched byte-for-byte. The feature matrix embedded in v0.8.1 is a release-time snapshot, so this post-release v0.8.0 → v0.8.1 test is recorded here for the next matrix refresh.

## WatchLink 0.8.0 update validation · 2026-12-22

| 검사 | 결과 |
|---|---|
| `bash scripts/test.sh` | PASS · exit 0 |
| Android JUnit / UI | PASS · 105 unit tests, 7 Android 16 emulator tests |
| Android lint | PASS |
| watchOS / iOS TestPeer generic build | PASS · compile only |
| Swift / Python | PASS · 43 fixtures, 38 relay/transport tests |
| GitHub Release APK URL | PASS · canonical `browser_download_url` returns APK; no query cache-buster |
| APK identity / signer | v0.8.0 · versionCode 21 · signer matches public v0.7.6 |
| Galaxy / Apple Watch field validation | NOT_RUN |

The update manager regression test rejects query-modified release asset URLs. A public anonymous download of the final v0.8.0 asset was compared byte-for-byte with the locally built APK. Android 16 emulator update from v0.7.6 found v0.8.0, downloaded and verified it, and opened PackageInstaller. Google Play Protect then asked to submit the APK for scanning. That external submission and final install approval were not accepted in the app-updater flow. The same v0.8.0 APK was then installed separately with ADB, and the app launched as version 0.8.0.

## V11 / WatchLink 0.7.9 · 2026-12-22

| 검사 | 결과 |
|---|---|
| `bash scripts/test.sh` | PASS · exit 0 |
| Android JUnit | PASS · 105 tests, 0 failures, 0 errors, 0 skipped |
| Android 16 emulator UI | PASS · 7 tests, 0 failures |
| Android build and lint | PASS |
| watchOS / iOS TestPeer generic builds | PASS · compile only |
| Swift wire/pairing smoke | PASS · 43 shared fixtures |
| Python relay/transport | PASS · 38 tests |
| Android APK | `dev.watchlink.app` · v0.7.9 · versionCode 20 · debug signer |
| Apple Watch / Galaxy physical acceptance | NOT_RUN |

UI coverage includes the simplified setup page, primary tabs, music route, and the 83-row feature-status list with expandable per-feature details. Required Bluetooth permission denial was separately exercised on Android 16 and closed the app activity. No Apple Watch or Galaxy hardware was used for this result.

## V10 M1/M2 확장 · 2026-12-22

| 검사 | 결과 |
|---|---|
| `./scripts/test.sh` | PASS · exit 0 |
| Android JUnit | PASS · 104 tests, 0 failures, 0 errors, 0 skipped |
| Android debug APK / AndroidTest APK assemble | PASS |
| Android lint | PASS · 0 errors, 74 warnings |
| Android native relay HTTP | PASS · loopback contract plus actual local Python durable relay round trip with synthetic ciphertext, inbox, ACK, revoke |
| watchOS / iOS TestPeer generic target | PASS · unsigned compile only, no simulator/device launch |
| Swift wire/pairing smoke | PASS · 43 shared fixtures |
| Python transport/relay/APNs provider | PASS · 38 tests |
| `./scripts/test-relay-apns.sh` | PASS · 4 local crypto/JWT tests, no Apple provider request |
| Android UI instrumentation | `NOT_RUN` · no authorized Android device or emulator attached |
| Galaxy / Apple Watch Series 7 / actual APNs | `NOT_RUN` · no physical/hardware or Apple push evidence |
| APK | `dev.watchlink.app` · v0.7.7 · versionCode 18 · Android Debug signer |
| APK SHA-256 | `3b533f250b52eb3fe355e4383dbe39130112a6a2df8bb34eed3c60fc8fcf9802` |

Native HTTP tests use an in-process contract server and the Python durable server on loopback with synthetic opaque ciphertext. They validate app-client/server HTTP interoperability, not paired Android Keystore encryption output, watchOS native-client interoperability, hosted TLS, or physical radio behavior. The 83-row feature status and remaining blockers are recorded in `docs/FEATURE_MATRIX.md` and `docs/v10/REMAINING_BLOCKERS.md`.

## V9 M0/M1/M2 · 2026-12-22

현재 `work/v8-research-implementation` 작업 트리 기준입니다. V8 변경은 미커밋 상태로 보존했고 원격 `main`은 같은 `3cac43962bc1f9dee5e8f04edec604f2151b9234` HEAD입니다. 원격 Release 또는 서버 배포는 하지 않았습니다.

| 검사 | 결과 |
|---|---|
| `./scripts/doctor.sh` | PASS · Xcode 27.3, watchOS SDK 27.3, iOS Simulator SDK 27.2, Gradle 9.7.1, Android SDK 발견 |
| `./scripts/test.sh` | PASS · exit 0 |
| Android JUnit | PASS · 98 tests, 0 failures, 0 errors, 0 skipped |
| Android `:app:assembleDebug` | PASS |
| Android `:app:assembleDebugAndroidTest` | PASS · Compose home UI test APK compiled |
| Android `:app:lintDebug` | PASS · 0 errors, 66 warnings |
| Protocol schema and app inventory | PASS · schema JSON parses and 83 feature rows match generated asset |
| watchOS generic Simulator destination | PASS · compile only, simulator not launched |
| iOS test-peer generic destination | PASS · compile only |
| Swift wire/pairing smoke | PASS · 42 shared fixtures, ACK attempt/expiry/status and transport-phase assertions |
| Python transport and relay | PASS · 36 tests, including durable APNs retry and token lifecycle mock paths |
| `./scripts/test-relay-apns.sh` | PASS · 4 local AES-GCM / ES256 JWT and safe-migration tests with generated keys |
| Android UI instrumentation | `NOT_RUN` · no authorized Android device or emulator attached |
| Galaxy and Apple Watch Series 7 | `NOT_RUN` · no physical devices attached |
| APNs real-device test | `BLOCKED_EXTERNAL` · no provider key, signed Watch target/token callback, native clients, or deployed TLS endpoint. No Apple request was made |
| APK | `dev.watchlink.app` · v0.7.6 · versionCode 18 · debug build |
| APK size / SHA-256 | 47,035,739 bytes · `a8ff5b71c111e76118212c81601e07c089282eff665cdac216418925421397f7` |

Android/watchOS는 BLE phase를 별도 상태로 유지하고 encrypted ping의 peer 앱 ACK 뒤 `READY`로 전환하도록 수정했습니다. 앱 양쪽 UI에 단계별 연결 문구를 표시합니다. ACK status allowlist와 배터리 freshness 경계는 unit/smoke로 확인했습니다. Relay에는 AES-GCM 저장, optional HTTP/2 APNs provider와 persistent retry queue가 있지만 mock/local crypto tests만 통과했습니다. HealthKit metadata version 전달 policy도 smoke-tested됐습니다. Native clients와 실제 APNs 호출은 아직 없고 실제 callback 경쟁과 무선 연결은 `NOT_RUN`입니다.

`unitTests.isReturnDefaultValues = true` was removed. Local unit tests no longer rely on default return values from unimplemented Android framework stubs. The new Compose test compiled but its assertions did not run without an Android runtime.

## V8 local branch · 2026-12-21

`work/v8-research-implementation`에서 WatchLink v0.7.6 프로젝트를 유지하며 실행한 결과입니다. 공개 GitHub Release나 서버 배포는 하지 않았습니다.

| 검사 | 결과 |
|---|---|
| `./scripts/test.sh` | PASS · exit 0 |
| Android debug assemble | PASS |
| Android JUnit | PASS · 82 tests, 0 failures, 0 skipped |
| Android `:app:lintDebug` | PASS · 0 errors, 66 warnings |
| watchOS generic Simulator destination | PASS · compile only |
| iOS test-peer generic Simulator destination | PASS · compile only |
| Swift wire/pairing smoke | PASS · 42 shared fixtures |
| Python transport and relay | PASS · 24 tests including SQLite restart, credential isolation, revocation, private file mode, expiry and fake wake provider |
| V5 feature inventory | PASS · 83 rows, generated app asset matches |
| APK path | `android/app/build/outputs/apk/debug/app-debug.apk` |
| APK identity | `dev.watchlink.app` · v0.7.6 · versionCode 18 · debug build |
| APK size / SHA-256 | 47,006,772 bytes · `df9864306ebfc026b7482334c0d7c4903e8bbddedc87a1bf936590d974c4f012` |
| Android signer | Existing debug certificate SHA-256 `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` · matches the prior v0.7.6 signer |
| Galaxy / Series 7 physical tests | NOT_RUN · no Android device or Apple Watch attached |
| APNs real-device test | BLOCKED · no Apple push credentials, notification extension, deployed TLS endpoint, or client integration |

Build evidence does not prove the radio, Samsung Telecom/Health Connect UI, HealthKit permissions, ClockKit import on Series 7, or watchOS background behavior. Local relay tests use opaque synthetic ciphertext and a fake wake provider. They are not APNs delivery evidence.

## V5 기능 유지 + V7 Android 디자인 · local v0.7.6

`./scripts/test.sh`를 실제 운동 세션·실시간 심박, opt-in 운동 경로 동기화, 경로 보존, Galaxy 원본 알림 새로고침·삭제, 7일/30일 동기화 기간 선택을 반영한 뒤 실행했습니다.

| 검사 | 결과 |
|---|---|
| 전체 `./scripts/test.sh` | PASS · exit 0 |
| Android `:app:assembleDebug` | PASS |
| Android unit tests | PASS · 66 tests, 0 failures |
| watchOS generic Simulator build | PASS · compile only; simulator was not launched |
| iOS test-peer generic build | PASS · compile only |
| Swift wire/pairing smoke | PASS · framing, pairing, restart-safe deduplication, health sample policy, 36 shared fixtures |
| Python transport/relay harness | PASS · 11 tests |
| V5 inventory asset check | PASS · 83 unique IDs |
| Debug APK identity | `dev.watchlink.app` · v0.7.6 · versionCode 18 · compileSdk 37 · targetSdk 36 |
| APK size / SHA-256 | 46,877,520 bytes · `a5e946b9c54ccf4e12971d503004cf80797b27b37fcaf5dd00c939a21ad47079` |
| APK signer | `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` · matches the public v0.7.6 APK |
| Public v0.7.6 Release | PASS · [`WatchLink-android.apk`](https://github.com/blossom0948/WatchLink/releases/download/v0.7.6/WatchLink-android.apk) and source ZIP published; anonymous APK download matches local SHA-256 |
| `git diff --check` | PASS |
| Physical Galaxy / Apple Watch | NOT_RUN · no Android device or Apple Watch connected. iPhone 13 mini is currently unavailable |
| Sensor / OS-level runtime features | NOT_RUN · HealthKit workouts and routes, BLE background reconnect, Health Connect and Samsung Health need physical devices |

The APK is at [app-debug.apk](../android/app/build/outputs/apk/debug/app-debug.apk). The generic Xcode builds do not establish watchOS installation or sensor behavior. Gradle reported future Gradle 10 deprecation warnings and Xcode printed a generic destination metadata warning.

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
