# 빌드 기록

## 2026-12-22 · WatchLink 0.8.1

| 검사 | 결과 | 범위 |
|---|---|---|
| `bash scripts/test.sh` | PASS | Android build, unit/UI tests, lint, watchOS/iOS generic build, Swift smoke, Python relay tests |
| Android JUnit / UI | PASS | 105 unit tests · 7 Android 16 emulator tests |
| Swift / Python | PASS | 43 shared fixtures · 38 relay/transport tests |
| APK identity | PASS | `dev.watchlink.app` v0.8.1 · versionCode 22 · debug build |
| APK size / SHA-256 | PASS | 45,986,266 bytes · `e5f6c0562d024a5ad82dd0c7b086ac9cc307c3c63d3657bf156641f1d6ae57db` |
| APK signer | PASS | Matches public v0.7.6 release signer `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Public GitHub Release asset | PASS | Anonymous APK download matches the tested local APK byte-for-byte · SHA-256 verified |
| In-app update | PASS · install approval NOT_RUN | Android 16 emulator v0.8.0 found v0.8.1, downloaded it, verified package/signature, and opened PackageInstaller. Install confirmation was not accepted. |
| Galaxy / Apple Watch | NOT_RUN | No physical device acceptance test |

## 2026-12-22 · WatchLink 0.8.0

| 검사 | 결과 | 범위 |
|---|---|---|
| `bash scripts/test.sh` | PASS | Android build, unit/UI tests, lint, watchOS/iOS generic build, Swift smoke, Python relay tests |
| Android JUnit / UI | PASS | 105 unit tests · 7 Android 16 emulator tests |
| Swift / Python | PASS | 43 shared fixtures · 38 relay/transport tests |
| APK identity | PASS | `dev.watchlink.app` v0.8.0 · versionCode 21 · debug build |
| APK size / SHA-256 | PASS | 45,986,158 bytes · `0a68899c904cd4c5c5835184fabbbac61c7b7fa4e477f9eae65129c3f4ddcfe2` |
| Public Release asset | PASS | `WatchLink-android.apk` is byte-for-byte identical to the locally tested APK |
| In-app update | PASS · user confirmation pending | v0.7.6 on Android 16 found v0.8.0, downloaded and verified APK, then opened PackageInstaller. Play Protect requested an external scan, so final install confirmation was not approved. |
| APK signer | PASS | Matches public v0.7.6 release signer `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Galaxy / Apple Watch | NOT_RUN | No physical device acceptance test |

The in-app updater now downloads the canonical GitHub asset URL without adding a query parameter. GitHub returned HTTP 404 for the previous `?download=1` URL, while the canonical asset URL returned the expected APK and digest. The new release is the latest stable app update.

## 2026-12-22 · WatchLink 0.7.9

| 검사 | 결과 | 범위 |
|---|---|---|
| `bash scripts/test.sh` | PASS | Android build, unit/UI tests, lint, watchOS/iOS generic build, Swift smoke, Python relay tests |
| Android JUnit / UI | PASS | 105 unit tests · 7 Android 16 emulator tests |
| Swift / Python | PASS | 43 shared fixtures · 38 relay/transport tests |
| APK identity | PASS | `dev.watchlink.app` v0.7.9 · versionCode 20 · debug build |
| APK signer | PASS | Matches public v0.7.6 release signer `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Galaxy / Apple Watch | NOT_RUN | No physical device acceptance test |

The v0.7.9 release contains the compact setup and tabbed feature-status UI, durable relay and health improvements, protocol updates and tests. Android release signing is the same debug identity used by the public v0.7.6 APK. watchOS build version is aligned to 0.7.9, but Apple signing and distribution have not been completed.

## 2026-12-21 · WatchLink 0.7.6 local development build

| Command / check | Result | Scope |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 66 unit tests, generic watchOS/iOS compile, Swift 36 fixtures, Python 11 tests |
| V5 inventory asset check | PASS | All 83 IDs match the checked-in Android feature inventory |
| Android APK | PASS | `dev.watchlink.app` v0.7.6 · versionCode 17 · 46,877,520 bytes |
| APK SHA-256 | PASS | `a5e946b9c54ccf4e12971d503004cf80797b27b37fcaf5dd00c939a21ad47079` |
| APK signer | PASS | `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` · matches public v0.7.6 |
| WatchLink watchOS / iOS test peer | PASS · generic compile only | No physical Apple Watch, Android phone, or currently available iPhone was connected |
| Physical Galaxy + Series 7 GPS | NOT_RUN | BLE, HealthKit sensor, route permission, Health Connect provider and Samsung Health display need hardware |
| Public release | PASS | v0.7.6 APK and source ZIP published; public APK download SHA-256 matches local tested APK |

Added user-started HealthKit workout sessions with crash recovery and live heart-rate sharing to Galaxy, manual location-route transfer capped at 64 points with separate Health Connect permission, route-preserving updates for WatchLink-authored records, and source-notification dismissal from Watch. Live heart-rate messages are encrypted BLE and transient. They are not saved to Health Connect or sent to a server.

Added a HealthKit window selector with a seven-day default and a 30-day option, separate stable query anchors for each window, boundary validation, and a manual Galaxy active-notification refresh. The earlier build items remain in the history below. The APK is a debug build and is available in the public v0.7.6 Release.

## Previous local build · WatchLink 0.7.5

| Command / check | Result | Scope |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 56 unit tests, watchOS/iOS generic compile, Swift 31 fixtures, Python 11 tests |
| V5 inventory asset check | PASS | All 83 unique IDs match `docs/FEATURE_MATRIX.md` |
| Android APK | PASS | `dev.watchlink.app` v0.7.5 · versionCode 16 · 46,742,520 bytes |
| WatchLink watchOS target | PASS · generic compile only | `dev.watchlink.watch` v0.7.5 · build 16 · watch-only, independent of an iOS companion app |
| WatchLink watchOS device target | PASS · compile only | watchOS device-target `.app` builds with `bluetooth-central`, `WKWatchOnly`, and `WKRunsIndependentlyOfCompanionApp`; unsigned, no physical Watch available |
| APK SHA-256 | PASS | `d90b2dbeaae06697325252bb9df1826f30b18ddc4d9bd9fb97bd9152b43dd57d` |
| APK signer | PASS | `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Physical Galaxy / Watch | NOT_RUN | No Android device or Apple Watch attached; iPhone 13 mini is unavailable |

Added SMS composer handoff, user-selected recent-call sharing and SIM account hints, Watch-local SDNN/ECG reads, hourly opt-in HealthKit observer path, a fresh-only Galaxy battery widget, an in-app searchable 83-row compatibility inventory, user-selected local CSV export for granted Health Connect records from the last 30 days, Watch-to-Galaxy Clock timer handoff, opaque notification group tokens with grouped Watch UI, public Watch model/OS reporting, Galaxy battery sharing with low/full Watch alerts, guarded Android BLE advertisement recovery with transient-error retry backoff, and post-trust-only Watch peripheral pinning. No public Release was created.

## Previous local build · WatchLink 0.7.1

# 빌드 기록

## 2026-12-21 · 09:45 KST · WatchLink 0.6.4

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 32 tests, watchOS/iOS compile, Swift 27 fixtures, Python 11 tests |
| APK identity | PASS | `dev.watchlink.app` v0.6.4 · versionCode 10 · 44,400,943 bytes |
| APK SHA-256 | PASS | `c12f37d0273782dbbc954f1b3a8c1a6d3c872fa57bf1d4d5117e661e1815a4ed` |
| APK signer | PASS | matches public v0.6.3 certificate `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Galaxy / Apple Watch | NOT_RUN | 현재 Mac에서 Android 실기기와 iPhone 13 mini를 찾지 못함. Watch 미도착 |

답장 템플릿, 알림 이미지, 통화 경로 표시, 충전 상태와 배터리 경고를 추가했습니다. 통화 route는 위치 label만 보여 주며 Galaxy SIM 오디오는 보내지 않습니다.

## 2026-12-21 · 09:15 KST · WatchLink 0.6.3

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `cd android && ./gradlew --no-daemon :app:assembleDebug --console=plain` | PASS · exit 0 | Android v0.6.3 compile 및 debug APK 생성 |
| `xcodebuild -project apple/WatchLink.xcodeproj -scheme WatchLinkWatch -configuration Debug -destination 'generic/platform=watchOS Simulator' CODE_SIGNING_ALLOWED=NO build -quiet` | PASS · exit 0 | Watch app compile only |
| APK identity | PASS | `dev.watchlink.app` v0.6.3 · versionCode 9 · 44,346,187 bytes |
| APK SHA-256 | PASS | `417348aef8b82ab2a7d7e885580844930909b12a3c335e4f0680edc5d55bca76` |
| APK signer | PASS | matches previous certificate `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Android unit tests | NOT_RUN | 이번 작업에서 test suite 실행 안 함 |
| Galaxy ↔ Series 7 GPS, SIM 통화, USB dongle | NOT_RUN | 실제 기기 동작 미검증 |

통화 화면, HealthKit cycling distance와 변경 version, USB read-only diagnosis를 추가했습니다. Gradle deprecation과 watchOS generic destination metadata warning은 나왔지만 빌드는 통과했습니다.

## 2026-12-21 · 00:40 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 16 tests, watchOS/iOS compile, Swift 22 fixtures, Python 11 tests |
| CameraX shutter path | PASS · compile/test | Android preview/save path, foreground-only BLE shutter request, watchOS command/ACK UI |
| Android APK metadata | PASS | `dev.watchlink.app` v0.4.0, versionCode 4 |
| v0.3.0 signing certificate comparison | PASS | Both APK signer SHA-256: `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| GitHub v0.4.0 Release | PASS | `main` source commit `989f521`, `WatchLink-android.apk` public asset |
| Anonymous APK download | PASS | 43,349,736 bytes, local SHA-256 matches release digest |
| Release app identity and signer | PASS | `dev.watchlink.app` v0.4.0, signer matches v0.3.0 |
| Galaxy / Apple Watch camera | NOT_RUN | Physical camera and watch unavailable for end-to-end test |

## 2026-12-21 · 00:33 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 15 tests, watchOS/iOS compile, Swift 21 fixtures, Python 11 tests |
| 캘린더·날씨·연락처 | PASS · compile/test | Galaxy UI, BLE payload, Watch screen/ACK; 실기기 데이터는 미검증 |
| APK signing certificate | PASS | v0.2.0 공개 APK와 v0.3.0 APK SHA-256 signer digest 일치 |
| GitHub v0.3.0 Release | PASS | `main` source commit `b6dc534`, `WatchLink-android.apk` public asset |
| Anonymous APK download | PASS | 35,662,154 bytes, uploaded SHA-256 matches local APK |
| Release app identity and signer | PASS | `dev.watchlink.app` v0.3.0, signer matches v0.2.0 |
| Galaxy / Apple Watch 실기기 | NOT_RUN | 연결된 테스트 기기 없음 |

## 2026-12-21 · 00:13 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| GitHub main push | PASS | `blossom0948/WatchLink`, commit `cbd8ac0` |
| GitHub Release v0.2.0 | PASS | `WatchLink-android.apk` 공개 업로드 |
| latest Release API | PASS | 안정 v0.2.0 및 APK asset 조회 |
| 익명 Release APK download | PASS | 35,393,722 bytes, GitHub SHA-256 digest 일치 |
| PackageInstaller Galaxy UI | NOT_RUN | Android 실기기 ADB 연결 없음 |

## 2026-12-21 · 00:11 KST

## 2026-12-21 · 00:11 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| 공개 GitHub 저장소 생성 | PASS | `blossom0948/WatchLink`, HTTPS remote 연결 |
| 앱 업데이트 저장소 주소 | PASS | Release client에 owner/repository 설정 |
| `./scripts/test.sh` | PASS · exit 0 | Android 12 Kotlin tests, watchOS/iOS generic builds, Swift 18 fixtures, Python 11 tests |
| 첫 Release APK 게시 | PENDING | v0.2.0 APK를 main push 뒤 업로드 예정 |

## 2026-12-20 · 23:45 KST

## 2026-12-20 · 23:45 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 12 Kotlin tests, watchOS/iOS generic builds, Swift 18 fixtures, Python 11 tests |
| 앱 업데이트 코드 | PASS | GitHub Release check, APK download progress, digest/package/version/signature checks, PackageInstaller session compile |
| updater GitHub release integration | PENDING | owner/repository 미설정, public Release 없음 |
| Galaxy update installer | NOT_RUN | 현재 Android 기기가 ADB에 연결되어 있지 않음 |

Android versionName을 `0.2.0`, versionCode를 `2`로 올렸습니다. 앱은 실행 시 12시간 간격으로 GitHub 최신 정식 Release를 확인하고, 설정에서 수동 확인도 지원합니다. APK는 동일 서명 인증서인지 검사한 뒤 PackageInstaller로 넘깁니다. Android 시스템 설치 승인은 필요합니다. 현재 공개 저장소가 연결되지 않아 원격 기능은 아직 활성화할 수 없습니다.

이번 APK의 Settings 화면에는 버전, 확인 상태, 다운로드 진행률과 설치 동작을 묶은 업데이트 카드를 넣었습니다. 자동 검사와 서명 검사 단위 테스트는 통과했으며 Galaxy 화면은 여전히 실기기 미검증입니다.

## 2026-12-20 · 23:18 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | 3개 Galaxy 탭 구조, Android APK + 8 Kotlin tests, watchOS/iOS generic builds, Swift 18 fixtures, Python 11 tests |
| iPhone 13 mini 기본 Watch 앱 관찰 | PASS | 내 시계 최초 페어링, 페이스 갤러리, 발견하기 확인. 연결된 Apple Watch가 없어 실제 설정 목록은 NOT_AVAILABLE |
| Android AVD 새 화면 캡처 | BLOCKED | medium_phone에서 Android System UI 및 Google 서비스 ANR |

Galaxy 앱에는 **내 시계·기능·발견하기** 세 탭을 두었습니다. Apple Watch 페이스를 Galaxy에서 설정할 수 있다고 오해시키지 않도록 기능 카드에는 WatchLink가 실제 제공하는 연결 기능을 넣었습니다. Android Compose 탭은 반투명 그라데이션과 테두리로 유리 느낌을 구성하며 SwiftUI의 native Liquid Glass API와 구분합니다.

## 2026-12-20 · 23:01 KST

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android APK + 8 Kotlin tests, watchOS/iOS generic builds, Swift smoke over 18 shared fixtures, Python 11 tests |
| iPhone 13 mini peer install/launch | PASS | Personal Team signing, certificate trust, USB/Xcode physical-device launch |
| iPhone 13 mini UI inspection | PASS | 내 시계·알림·진단, 화면 켜짐 유지 스위치, native SwiftUI glass treatment |
| iPhone 13 mini ↔ physical Galaxy | NOT_RUN | Galaxy peripheral은 연결하지 않음. 실제 BLE/SAS/ping/ACK는 미검증 |
| physical SE 2 ↔ Galaxy | NOT_RUN | 워치 미도착 |
| Samsung Health UI ingestion | NOT_RUN | Health Connect 기록과 Samsung Health 표시는 실기기 확인 필요 |

이 캡처는 Galaxy 제품 앱이 아니라 워치 배송 전 BLE 검사용 iPhone 개발 피어입니다. [개발 피어 캡처](../WatchLink-testpeer-iphone13mini-preview.png) 이 Android 홈 캡처는 3탭 수정 전 화면이라 현재 디자인 미리보기로 사용하지 않습니다. [이전 Android 홈 캡처](../WatchLink-home-preview-before-3tabs.png)

## 2026-12-20 · 22:06 KST

환경과 upstream 기록은 [ENVIRONMENT.md](ENVIRONMENT.md)와 [UPSTREAM_AUDIT.md](UPSTREAM_AUDIT.md)에 있습니다.

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android APK + 8 Kotlin tests, watchOS generic build, iOS peer device build, Swift smoke over 18 shared fixtures, Python 11 tests |
| Android emulator install/launch | PASS | 최신 APK 설치, 홈·건강·설정 화면 표시, `AndroidRuntime:E` 없음 |
| Android light/dark UI inspection | PASS | 둥근 그룹 카드와 5개 탭 translucent capsule. UI 실행만 확인 |
| physical iPhone ↔ Galaxy | NOT_RUN | 사용자 개발 팀 서명과 실제 기기 실행 필요 |
| physical SE 2 ↔ Galaxy | NOT_RUN | 워치 미도착 |
| Samsung Health UI ingestion | NOT_RUN | Health Connect write/read만 코드 구현. 실제 Samsung Health 표시 확인 필요 |
| APNs deployment | NOT_RUN | entitlement/server credentials 없음 |
| USB dongle/native watch setup | NOT_RUN | USB 장치 연결 없음. 앱에는 읽기 전용 USB Host inventory만 있음 |

## 이번 구현에서 추가한 항목

- HealthKit과 Health Connect에 걸음, 심박, 이동 거리, 활동 칼로리 권한과 레코드 mapping을 추가했습니다.
- Health Connect 오늘 대시보드에서 걸음·거리·활동 칼로리 aggregate와 최근 심박을 읽도록 했습니다.
- Galaxy 홈에서 Watch notification haptic을 요청하는 `find_watch` 메시지를 추가하고 공통 fixture를 18개로 확장했습니다.
- 알림 내용 가리기 설정을 별도 설정 화면에 정리하고 워치 설정 ACK 상태를 표시합니다.
- Android tab bar, grouped surfaces, light/dark tokens와 SwiftUI 네이티브 화면의 UI 방향을 `DESIGN.md`에 문서화했습니다.
- watchOS 26 이상에서는 pairing/battery control에 네이티브 SwiftUI `glassEffect`를 적용하고 watchOS 11~25에서는 시스템 버튼으로 fallback하는 조건부 modifier를 빌드 확인했습니다.
- 워치 번호 입력 요청은 Galaxy 알림에서 전화 앱 dial 화면으로 이어지며, 자동 발신 없이 사용자가 확인하도록 유지했습니다.
- WatchLink 설정은 Galaxy 값을 새 연결의 초기 snapshot으로 전달하고 워치의 오프라인 변경은 다음 연결에서 ACK까지 동기화합니다.
- HealthKit sample의 start/end timezone offset을 Health Connect record에 보존했습니다.

## 검사 중 수정한 점

- 첫 전체 검사에서 `find_watch`를 Python validator 목록에 추가하지 않아 fixture 검사가 실패했습니다. validator를 맞춘 뒤 전체 검사를 다시 실행해 통과했습니다.
- Android, Swift, Python v1 envelope validation을 맞추고 18개 shared fixture를 세 구현에서 검사합니다.
- Gradle은 Gradle 10에서 정리 대상인 deprecated 기능 경고를 표시하지만 현재 Gradle 9.7.1 빌드는 통과했습니다.
- Xcode generic destination에 OS 버전 메타데이터가 없다는 경고가 있었지만 watchOS와 iOS peer 타깃은 빌드됐습니다.

세부 결과와 검증 범위는 [TEST_RESULTS.md](TEST_RESULTS.md)에 기록했습니다.

## 2026-12-21 · 01:01 KST · WatchLink 0.5.0

Series 7 GPS를 현재 제품 목표로 명시하고 Galaxy만 휴대하는 WatchLink app-to-app BLE 경로를 보강했습니다. 상세 조건은 [GALAXY_ONLY_SERIES7.md](GALAXY_ONLY_SERIES7.md)에 정리했습니다.

| 명령/검사 | 결과 | 범위 |
|---|---|---|
| `./scripts/test.sh` | PASS · exit 0 | Android 16 tests, watchOS/iOS compile, 22 shared protocol fixtures, Python 11 tests |
| Android GATT advertising order | PASS · compile | Advertising begins after successful GATT service registration |
| Bluetooth adapter recovery | PASS · compile | Dynamic adapter-state receiver retries GATT startup after Bluetooth is enabled |
| Android service recovery | PASS · compile | Sticky restart and opt-in boot/package-update restore receiver |
| watchOS peer recovery | PASS · compile | Stored Galaxy peripheral identifier is retrieved and reconnected |
| GitHub v0.5.0 Release asset | PASS | Anonymous 44,074,467-byte APK download matches GitHub SHA-256 digest and v0.4.0 signing certificate |
| Galaxy ↔ Series 7 GPS real-hardware run | NOT_RUN | physical watch and Galaxy pairing session not available |
| background/reboot delivery timing | NOT_RUN | requires a physical watch and the user's Galaxy |

The independent watchOS app and Android foreground service still rely on Apple/Android scheduling, Bluetooth permissions, and OEM battery policy. The app-level BLE route avoids using iPhone as a daily relay after setup. It does not convert Apple's native phone or message service to the Galaxy SIM.

## 2026-12-21 · 01:48 KST · WatchLink 0.6.0

Health transfer now uses HealthKit anchored queries for seven record types. It carries deletions, converts Apple blood oxygen from fractional percent to 0–100 percent, and commits each type's anchor only after Galaxy Health Connect acknowledges all writes/deletes. The Galaxy app displays today's granted health records and handles oxygen saturation, sleep stages, and exercise sessions. Source IDs are retained for retry deduplication. Sleep currently stores one HealthKit stage sample per Health Connect session, and workout routes are not transferred.

Incoming Galaxy notifications now request watchOS local alerts when the WatchLink app is backgrounded and play a Watch haptic while it is foregrounded. The watchOS `bluetoothAlert` task is registered for GATT background alert delivery. Apple documents a shared budget of up to five background scans/timely alerts per rolling 24 hours, so this cannot guarantee unlimited or uninterrupted notification delivery.

| 검사 | 결과 |
|---|---|
| `./scripts/test.sh` | PASS · exit 0 |
| Android unit tests | PASS · 18 tests |
| watchOS and iOS test-peer generic builds | PASS · compile only |
| Swift wire fixtures | PASS · 27 JSON fixtures |
| Python transport/relay tests | PASS · 11 tests |
| APK identity | `dev.watchlink.app` · v0.6.0 · versionCode 6 |
| APK size / SHA-256 | 43,382,768 bytes · `b9f9ab52b057acf86de2745babcbee29077550c772132488afa309da135f97fd` |
| APK signer | PASS · matches v0.5.0 digest |
| Galaxy ↔ Series 7 GPS hardware test | NOT_RUN · requires both physical devices |

Apple Watch native system settings, Apple initial activation without an iPhone, Galaxy SIM HFP audio routing, and APNs relay remain blocked by platform/API and signing/server requirements. Samsung Health UI ingestion still needs a physical Galaxy check.

## 2026-12-21 · 02:00 KST · WatchLink 0.6.1

앱 내 업데이트 요청에 GitHub Release CDN 캐시 우회 쿼리를 추가했습니다. 수신 BLE 메시지 중복 방지는 Android SharedPreferences와 watchOS UserDefaults에 ID와 TTL 만료만 저장하도록 바꿨습니다. 앱 재시작 뒤에도 만료 전 명령을 거부하며 저장 실패 또는 ledger 상한 도달 시 명령을 실행하지 않습니다.

| 검사 | 결과 |
|---|---|
| `./scripts/test.sh` | PASS · exit 0 |
| Android unit tests | PASS · 23 tests, 0 failures |
| watchOS and iOS test-peer generic builds | PASS · compile only |
| Swift wire fixtures and ledger smoke | PASS · 27 JSON fixtures |
| Python transport/relay tests | PASS · 11 tests |
| APK identity | `dev.watchlink.app` · v0.6.1 · versionCode 7 |
| APK size / SHA-256 | 44,153,223 bytes · `786ff9d89e52bed4bedf69e44530616f0cdc92a16a24fdf45555a3dd32354c43` |
| APK signer | PASS · matches v0.5.0 digest |
| Galaxy ↔ Series 7 GPS hardware test | NOT_RUN · requires both physical devices |

real APNs fallback and BLE/relay path transition remain unintegrated because there is no APNs signing credential or deployed TLS relay. New ledger behavior is covered by code and local tests, but app termination/reboot behavior on a physical watch/Galaxy still needs verification.

## 2026-12-21 · 02:37 KST · WatchLink 0.6.2

The Galaxy app now presents the My Watch, Features, and Discover surfaces as compact grouped lists with animated status and tab transitions. The notification page has searchable app labels/icons and a WatchLink RemoteInput test notification. Settings exports a diagnostics summary that omits alert content, contacts, health records, pairing keys, and identifiers. Discover explains the app-level BLE route and separates implemented WatchLink features from unavailable Apple system features. This Android app-level list is implementation status, not Series 7 GPS hardware evidence.

| 검사 | 결과 |
|---|---|
| `./scripts/test.sh` | PASS · exit 0 |
| Android unit tests | PASS · 26 tests, 0 failures |
| watchOS and iOS test-peer generic builds | PASS · compile only |
| Swift protocol fixtures | PASS · 27 shared JSON fixtures |
| Python transport/relay tests | PASS · 11 tests |
| Android home and Discover rendering | PASS · `echo_verify` emulator, 1080 × 2400 |
| APK identity | `dev.watchlink.app` · v0.6.2 · versionCode 8 |
| APK size / SHA-256 | 44,243,711 bytes · `1900e1401376c1d4df2449fbf77f89a032dd2d28a6e768adfa3cfa7bdeb83218` |
| APK signer | PASS · matches v0.6.1 certificate `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9` |
| Galaxy ↔ Series 7 GPS hardware test | NOT_RUN · requires both physical devices |

The rendered emulator screens confirm Compose layout only. They do not test physical Galaxy BLE, Apple Watch delivery, or the test alert's round-trip reply. APNs delivery, native Apple notifications/settings, and Galaxy SIM call audio remain unavailable through the current implementation.
## Previous local build · WatchLink 0.7.5
