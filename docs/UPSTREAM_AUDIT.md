# 참고 프로젝트 감사

확인일 2026-12-20. GitHub 저장소의 `main` HEAD를 `git ls-remote`로 읽어 SHA를 기록했습니다. README와 공개 문서를 읽은 결과는 upstream 주장으로 분류하며, WatchLink에서 재현한 결과로 취급하지 않습니다. 실행 파일·설치 스크립트는 실행하지 않았습니다.

## 핵심 후보

| 프로젝트 | 확인한 HEAD | 라이선스 파일 / 실제 조건 | 확인한 내용 | WatchLink에 쓸 점 | 제한 및 결정 |
|---|---|---|---|---|---|
| [Apple Watch Companion](https://github.com/LordixDemon/apple_watch_connector) | `68059a4a473a2ffafaf1ca6d14122b36214cb667` | GitHub API상 `license: null`, root `LICENSE` 없음 | 최신 `docs/BUILD_AND_RELEASE.md`는 Ultra 2, Watch8, SE 3, Series 6 및 SE 1 legacy의 특정 OS 조합에 관한 Android/Linux/Windows 실기기 결과를 보고합니다. Android 전체 setup/reconnect 표의 예시는 OnePlus 13과 OnePlus 6T입니다. 별도 `docs/NO_ROOT_USB.md`는 Android 13+, USB-OTG 및 외장 Bluetooth dongle 경로를 설명하고 unrooted Samsung SM-S931B에서 RTL8761B/BU firmware load와 Watch discovery를 hardware-verified라고 적습니다. | 기종/OS/host/controller/전송 경로를 분리. Root HAL와 public USB Host dongle을 다른 경로로 판단. discovery 성공과 full setup/activation을 따로 기록. | 이 자료의 강한 research lead입니다. 단, SM-S931B discovery를 우리 Galaxy 또는 SE 2 full activation 성공으로 일반화할 수 없습니다. stock Android built-in Bluetooth path는 upstream README가 blocked로 적습니다. license가 확인되지 않아 코드는 가져오지 않습니다. |
| [AWACTIWOW](https://github.com/gantzzz/awactiwow) | `ea0d6aa610ffa303c529e0068b5c303762b72ffc` | `LICENSE` · All Rights Reserved, personal non-commercial only | README와 `docs/PROVENANCE.md`는 Raspberry Pi Zero 2 W와 Series 11 GPS (`Watch7,18`), watchOS 26.2 조합에서 BLE pairing/activation/reconnect/account sync/notification을 보고합니다. README는 Activation Lock 우회를 하지 않는다고 명시합니다. | provenance를 한정해 적고 notification·reconnect를 별도 성공 조건으로 두는 방식. | Linux raw-HCI 경로이며 Galaxy 순정 Android 또는 SE 2 근거가 아닙니다. 개인 비상업 조건 때문에 코드/파생 배포는 permission 없이 하지 않습니다. |
| [Cross Android](https://github.com/haroldxie2308/cross-android) | `234f98e37514a4224eae1e230004ad5ea12ed7b1` | root `LICENSE` 없음 · GitHub API `license: null` | Android peripheral/GATT와 watch central 모델, 단일 사용자 로컬 연결, v2 request envelope 및 BLE chunk JSON을 설명합니다. `CrossBleServer.kt`를 읽어 queue cap, encrypted/MITM GATT permissions, bonded peer binding, HELLO gating을 확인했습니다. `HealthConnectRepository.kt`는 write/deletion plan, clientRecordId/version, mutex와 permission preflight를 포함합니다. | BLE queue bounds, peer binding, message ACK, 건강 write/delete lifecycle을 독립적으로 비교. | 라이선스 미확인으로 코드 재사용 불가. README SDK 설정값을 우리 SDK 요구조건으로 가져오지 않습니다. Cross v2 UUID/wire format과 WatchLink v1은 호환되지 않습니다. |
| [Cross watchOS](https://github.com/haroldxie2308/cross-watchos) | `bd7f7c953e76f6de52e30bb4db2c2b565cfbd409` | root `LICENSE` 없음 · GitHub API `license: null` | WatchOS 10+ SwiftUI, CoreBluetooth, HealthKit, media control, phone finding, portable protocol tests. README는 notification protocol을 dormant groundwork라고 밝힙니다. 현재 tree에 `CrossWatch/Protocol/Framing.swift`, `HealthSyncStore.swift`, `Tests/CrossWatchProtocolTests/CrossWatchProtocolTests.swift`가 있습니다. | bounded frame handling, ACK-gated health anchor/outbox tests, deletion reconciliation을 설계 검토합니다. | 알림 구현 완료로 인용하지 않습니다. 코드 재사용은 하지 않습니다. |
| [OpiConnect](https://github.com/zw87652015/OpiConnect) | `9bd476f8b9220b23945d0f3f001c541ff27eb247` | `LICENSE` · PolyForm Shield 1.0.0. README says commits before `cde6865` were GPL-3.0 | README는 watch app foreground일 때 BLE, 그 외에는 Android NLS → opaque ciphertext relay → APNs → Notification Service Extension 복호화 경로와 reply/dismiss를 설명합니다. `docs/PROTOCOL.md`와 `server/README.md`는 payload cap, APNs token registration, key ownership, rate limits, deployment environment를 명시합니다. | 동일 logical ID 및 path fallback, opaque ciphertext relay, APNs 미보유 시 제한 UX. | current license 조건과 bundle/Team/App Group requirement를 분리합니다. WatchLink는 코드를 통합하지 않고 Python localhost stub만 독립 작성했습니다. |
| [WatchWitch](https://github.com/seemoo-lab/watchwitch) | `b597026a75c1990c95f4002e0c10acd0dfbe8412` | `LICENSE.md` · GPL-3.0 | README는 구형 iPhone jailbreak와 Android root 설치를 요구하며, 검증 조합은 iPhone 8/iOS 14.8 및 Series 5/watchOS 7.3.3이라고 적습니다. 자체 simulator는 TCP traffic parsing을 소개합니다. | 연구와 시뮬레이션 결과를 분리하고 local test harness를 만드는 방향. | 실행/설치 지시를 따르지 않습니다. root/jailbreak 및 extracted key 사용은 범위 밖입니다. |
| [CallScoot](https://github.com/efekurucay/callscoot) | `f887e3b79da9369ff19bad29489c87b57f8cadb2` | `LICENSE` · MIT | `docs/WHAT-THIS-REPO-DOES-TODAY.md`는 Linux PipeWire/BlueZ HFP/HSP route 양방향 audio bridge를 설명합니다. `docs/API.md`는 local call control API이며 `docs/SIP.md`는 별도 SIP audio backend입니다. README 기능에는 자동응답/AI agent도 있으나 WatchLink가 사용할 범위는 아닙니다. | SIM telephony와 HFP audio route, 별도 SIP audio를 나누는 기준. | Apple Watch 연결 사례가 아니며 Linux host가 추가로 필요합니다. AI·자동응답 등 범위 밖 기능은 사용하지 않습니다. |

## 추가 확인

- Cross v2와 WatchLink v1의 envelope·UUID·chunk framing은 다릅니다. v2의 `request_id`, `schema_version`, JSON chunk를 일부만 섞지 않습니다. 추후 migration은 별도 versioned protocol과 compatibility test가 있어야 합니다.
- Apple Watch Companion이 공개한 광범위한 기기 표는 upstream report입니다. 이 프로젝트가 빌드·통신·소유권 절차를 재현한 결과가 아닙니다. 특히 그 저장소에 license가 없으므로 명시 허가 없이 코드를 통합하지 않습니다.
- AWACTIWOW는 README에서 범위를 한 대의 Pi와 한 모델/OS로 제한합니다. 다른 repo에서 얻은 넓은 watchOS 지원 주장과 합쳐 일반화하지 않습니다.
- OpiConnect의 `README.md`에서 현재 license 이름과 통신 흐름을 확인했습니다. 예전 커밋의 license 또는 과거 구조를 현재 코드 권리로 간주하지 않습니다.

## 조사 URL

- [Apple Watch Companion build/release evidence](https://github.com/LordixDemon/apple_watch_connector/blob/main/docs/BUILD_AND_RELEASE.md)
- [Apple Watch Companion no-root USB mode](https://github.com/LordixDemon/apple_watch_connector/blob/main/docs/NO_ROOT_USB.md)
- [AWACTIWOW README](https://github.com/gantzzz/awactiwow)
- [Cross Android README](https://github.com/haroldxie2308/cross-android)
- [Cross watchOS README](https://github.com/haroldxie2308/cross-watchos)
- [OpiConnect README and license](https://github.com/zw87652015/OpiConnect)
- [WatchWitch README](https://github.com/seemoo-lab/watchwitch)
- [CallScoot README](https://github.com/efekurucay/callscoot)

## 원본 경로 및 빌드 조건 확인

| 저장소 | 읽은 위치/의존성 표면 |
|---|---|
| Apple Watch Companion | `README.md`, `docs/BUILD_AND_RELEASE.md`, `docs/NO_ROOT_USB.md`. release candidate 문서는 Flutter 3.47/Dart 3.13, Rust 1.98, Android Gradle Plugin 9.1.1/Gradle 9.3.1/SDK 37 조합을 나열합니다. WatchLink SDK와 동일시하지 않습니다. |
| AWACTIWOW | `README.md`, `docs/PROVENANCE.md`, `LICENSE`. C++20/CMake/OpenSSL 3.5+와 Linux BlueZ/DBus surface, single Pi/Watch hardware result. |
| Cross Android | `README.md`, `app/src/main/java/com/cross/app/ble/CrossBleServer.kt`, `app/src/main/java/com/cross/app/health/HealthConnectRepository.kt`. |
| Cross watchOS | `README.md`, `CrossWatch/Protocol/Framing.swift`, `CrossWatch/Protocol/HealthSyncStore.swift`, `Tests/CrossWatchProtocolTests/CrossWatchProtocolTests.swift`, `Package.swift`. |
| OpiConnect | `README.md`, `LICENSE`, `docs/PROTOCOL.md`, `docs/test-vectors.json`, `server/README.md`. Node 22 built-ins, watch notification extension and APNs/App Group requirements. |
| WatchWitch | `README.md`, `LICENSE.md`. Public README describes API 33 app plus root/jailbreak setup and its older hardware/OS evidence. |
| CallScoot | `README.md`, `LICENSE`, `docs/WHAT-THIS-REPO-DOES-TODAY.md`, `docs/API.md`, `docs/SIP.md`. Linux/BlueZ/PipeWire, optional PJSUA2 SIP. |

## V5 공식 API 재확인

2026-12-21에 Android와 Apple의 공식 API 문서를 다시 확인했습니다. 외부 프로젝트의 코드는 통합하지 않았습니다.

- Android Companion Device pairing은 `AssociationRequest`의 Bluetooth filter와 사용자 선택/consent를 사용합니다. `BluetoothDeviceFilter.Builder.setAddress`가 MAC 주소 exact filter로 동작하는 것을 확인하고 현재 WatchLink peer 주소만 대상으로 등록 요청을 구현했습니다. 기존 전체 이름 정규식은 제거했습니다. Apple Watch가 연결 주소로 discoverable인지와 random address가 유지되는지는 아직 이 기기에서 확인하지 않았습니다.
- Android `InCallService`는 API 34부터 실제 available `CallEndpoint` 목록과 `requestCallEndpointChange`를 제공합니다. 요청 시 API가 반환한 endpoint만 사용합니다. WatchLink는 그 목록 ID만 허용합니다. Galaxy call test는 남아 있습니다.
- Android `TelephonyManager.isEmergencyNumber`는 현 locale, SIM, Android database, modem, network 또는 defaults에 따라 known emergency number를 식별합니다. 사용 가능한 정보가 없거나 API 호출이 실패하는 경우를 완벽히 판정한다고 주장하지 않습니다. WatchLink는 추가로 `*`/`#`를 막고 Galaxy 다이얼러에서 사용자가 직접 발신하도록 둡니다.
- Android `RemoteInput.isDataOnly` 및 `getAllowFreeFormInput`을 확인했습니다. 일반 텍스트 답장에는 자유 입력을 허용하는 text input만 사용합니다.
- Apple HealthKit background delivery에는 `com.apple.developer.healthkit.background-delivery` entitlement와 `HKObserverQuery` 설정이 필요합니다. WatchLink target은 사용자 opt-in, 시간 단위 observer와 재연결 시 anchor 재조회 경로를 추가했습니다. signing profile의 entitlement, watchOS 전달 시각, Galaxy Health Connect 결과는 실기기에서 확인해야 하므로 V5 H10은 부분 구현입니다.

공식 참고 자료

- [Android Companion device pairing](https://developer.android.com/develop/connectivity/bluetooth/companion-device-pairing)
- [Android Bluetooth LE background guidance](https://developer.android.com/develop/connectivity/bluetooth/ble/background)
- [Android InCallService](https://developer.android.com/reference/android/telecom/InCallService)
- [Android TelephonyManager emergency number API](https://developer.android.com/reference/android/telephony/TelephonyManager#isEmergencyNumber(java.lang.String))
- [Android RemoteInput](https://developer.android.com/reference/android/app/RemoteInput)
- [Apple HealthKit background-delivery entitlement](https://developer.apple.com/documentation/bundleresources/entitlements/com.apple.developer.healthkit.background-delivery)
- [Apple HealthKit access and observer setup](https://developer.apple.com/documentation/xcode/configuring-healthkit-access)

## V8 official API and relay research

- Apple documents direct APNs notifications to an independent watchOS app from watchOS 6 onward, with a Watch-specific device token. That API does not create a provider credential, hosted endpoint or network path for WatchLink. This branch does not contain an APNs key or client integration.
- `CLKWatchFaceLibrary` is the public face-import API. Its callback can report import errors, but it does not enumerate or select the active system face. Apple notes that face/complication availability varies, and complications need a valid App Store or TestFlight app ID. The V8 Watch flow therefore reports only the import callback and leaves activation separate.
- Android's public `Notification.MessagingStyle.Message.getMessagesFromBundleArray` reads notification-provided messages from `Notification.EXTRA_MESSAGES`; `EXTRA_PICTURE_ICON` and `Notification.getLargeIcon()` are used only as notification payload values. WatchLink bounds text, pixel dimensions and encoded bytes, and does not open arbitrary attachment URIs.
- [WatchBridge](https://github.com/spirosrap/watchbridge) is currently MIT-licensed and demonstrates a watchOS APNs token registration with direct Android-to-APNs HTTP/2. Its own README describes an early single-user project and requires importing the `.p8` key into the Android app. WatchLink does not copy its code or expose an Apple signing key in an APK. The server-side APNs model remains a separate implementation task.
- [Apple watchOS notification registration](https://developer.apple.com/documentation/watchos-apps/enabling-and-receiving-notifications) · [ClockKit face import](https://developer.apple.com/documentation/clockkit/clkwatchfacelibrary) · [Android MessagingStyle messages](https://developer.android.com/reference/android/app/Notification.MessagingStyle.Message) · [WatchBridge repository and license](https://github.com/spirosrap/watchbridge)

Cross Android `CrossBleServer.kt` has additional bonded-peer and per-install identity checks that WatchLink v1 does not yet implement at the Android BLE-link layer. WatchLink has app-layer ECDH/SAS/AES-GCM and single connection handling, but its trusted key and dedup records are not a durable cross-path delivery database. Treat this as a security and resilience gap for the next implementation iteration.
