# WatchLink V8 개발 현황 통합 문서

기준일은 2026-12-21입니다. 이 문서는 V8 작업 요약, V5의 83개 기능 추적표, 최신 빌드·테스트 결과, 중계 서버의 현재 상태를 한 파일에 모았습니다.

## 전체 요약

83개 기능의 현재 분류는 다음과 같습니다.

| 상태 | 개수 | 현재 의미 |
|---|---:|---|
| `IMPLEMENTED_UNVERIFIED` | 22 | 코드가 있으나 Galaxy와 Apple Watch 실기기 조합에서 검증하지 않음 |
| `PARTIAL` | 34 | 기능의 일부 경로가 구현됐고 완료 조건이나 연동이 남음 |
| `NOT_IMPLEMENTED` | 5 | 제품 기능 코드가 없음 |
| `OS_BLOCKED` | 14 | 공개 API, 하드웨어 또는 서명·배포 조건에서 요청한 동작을 지원하지 않음 |
| `RESEARCH` | 7 | 조사와 대체 경로 검토 단계 |
| `NOT_TESTED` | 1 | 구현 상태를 포함해 최종 대상 동작을 검증하지 않음 |
| **합계** | **83** | V5 기능 ID 전부 유지 |

Galaxy와 Apple Watch Series 7을 연결해 끝까지 확인한 기능은 아직 없습니다. 자동 검사에서 통과한 것은 소스 코드와 로컬 테스트 범위입니다. 워치 및 갤럭시 실기기가 연결되지 않아 BLE 전송, 배경 실행, 센서, 전화, 알림 표시와 워치페이스 가져오기는 실기기에서 확인하지 않았습니다.

## 이 작업에서 추가하거나 보강한 코드

- Android와 watchOS의 로컬 전송 대기열에 암호화, 만료, 용량 제한, 우선순위, 병합, 재시도와 지수 백오프를 추가했습니다. Android는 SQLite 메타데이터와 Android Keystore AES-GCM을 사용하고, watchOS는 Keychain 키와 앱 보호 파일을 사용합니다.
- 전송 결과를 BLE 전송, 상대 앱 수신 확인, 앱 작업 결과로 구분했습니다. 기능 협상 capability가 확인되지 않은 구형 peer에는 새 메시지 유형을 보내지 않는 호환 경로를 넣었습니다.
- Android 알림 전달에서 최근 항목 선택, 알림 작업의 출처·대상 재검증, 중복 및 오래된 작업 거부를 보강했습니다. 원본 알림이 실제 `MARK_AS_READ` 작업을 제공할 때만 읽음 요청을 보냅니다. 이 요청이 원본 앱에서 실제 읽음 처리가 됐다는 증거는 별도입니다.
- 큰 아이콘·이미지와 MessagingStyle 일부 미리보기, 앱별 필터, 빠른 답장 경로를 추가했습니다. 알림의 자유 입력과 음성 답장 및 알림 센터 장기 전달은 기기·권한·앱 상태에 따라 확인이 필요합니다.
- `.watchface` 파일을 Android에서 선택하고 BLE 조각으로 옮긴 뒤, watchOS에서 크기와 SHA-256을 검증하고 사용자가 가져오기를 확인하는 흐름을 작성했습니다. Apple의 `CLKWatchFaceLibrary`는 워치페이스 가져오기를 지원하지만 실제 Series 7 가져오기와 시스템 승인 결과는 테스트하지 않았습니다. [Apple 워치페이스 가져오기 API](https://developer.apple.com/documentation/clockkit/clkwatchfacelibrary/addwatchface%28at%3Acompletionhandler%3A%29) · [Apple 워치페이스 공유 지침](https://developer.apple.com/documentation/clockkit/sharing-an-apple-watch-face)
- loopback 전용 Python SQLite 중계 서버 시제품을 작성했습니다. 토큰 해시, 기기별 큐, 만료, 커서, ACK, 자격증명 철회와 가짜 wake provider 테스트가 있습니다. 공개 TLS 서비스나 APNs 발송은 연결하지 않았습니다.
- Android 권한 철회와 버전별 API 사용을 보강했습니다. 갤럭시 루팅이나 Knox 변경은 하지 않았습니다.

## 미구현 및 제한이 남는 이유

- 원거리 중계에는 공개 TLS 서버, 운영 자격증명, Android·watchOS 중계 클라이언트, 페어링 등록·철회 절차, 키 수명 관리와 APNs 연동이 더 필요합니다. 현재 로컬 relay 테스트는 실제 푸시 전달을 증명하지 않습니다.
- Apple Watch GPS 모델에는 LTE 모뎀이 없습니다. Series 7 GPS가 저장된 Wi-Fi에 연결되는 경우는 있지만 WatchLink는 Wi-Fi relay client와 운영 서버를 제공하지 않으므로 Galaxy와 멀리 떨어진 상태의 앱 데이터 전달을 보장하지 못합니다. [Apple의 iPhone이 가까이 없을 때 Apple Watch 사용 안내](https://support.apple.com/en-gb/108300)
- Apple 시스템의 순정 앱·설정은 일반 앱이 변경할 수 없는 범위가 있습니다. 워치페이스 API는 사용자 동작으로 파일을 가져오는 용도입니다. 시스템 워치페이스 목록과 현재 face를 임의로 읽고 바꾸는 기능은 확인되지 않았습니다. 순정 Find My, Wallet, OS 업데이트, 시스템 Focus·밝기 제어, Activation Lock 우회도 대상 범위에서 구현할 수 없습니다.
- Android와 watchOS의 백그라운드 정책은 앱을 강제 종료한 뒤 무조건 재실행하거나 상시 BLE·네트워크 작업을 지속하는 것을 보장하지 않습니다.
- 통화, 건강 데이터와 Samsung Health 표시 여부는 양쪽 시스템의 권한·기기 지원·계정·프로비저닝에 달려 있습니다. 컴파일이나 단위 테스트는 실제 통화·센서·Samsung Health 반영을 입증하지 않습니다.
- 워치 앱 타깃은 소스에 있고 일반 watchOS 대상 컴파일은 통과했습니다. 실제 워치 설치·서명·배포와 App Store/TestFlight 제출은 완료하지 않았습니다.

## 주요 자동 검사 결과

`./scripts/test.sh`가 종료 코드 0으로 통과했습니다. Android JUnit 82개, Swift wire/pairing smoke 42개, Python transport·relay 테스트 24개가 통과했습니다. Android debug assemble, watchOS 일반 시뮬레이터 대상 컴파일, iOS test-peer 일반 시뮬레이터 대상 컴파일도 성공했습니다. Android lint는 오류 0개와 경고 66개를 보고했습니다.

생성된 APK는 `android/app/build/outputs/apk/debug/app-debug.apk`입니다. 패키지 `dev.watchlink.app`, v0.7.6, versionCode 17인 debug APK입니다. 크기는 47,006,772 bytes이며 SHA-256은 `df9864306ebfc026b7482334c0d7c4903e8bbddedc87a1bf936590d974c4f012`입니다. 이 APK는 공개 Release가 아니며 실기기에 설치해 동작을 확인한 결과도 아닙니다.

## 문서 구성

아래에는 기존 기능표와 테스트 기록을 포함했습니다. 중계 서버 상세 runbook도 함께 보존했습니다.

---

## 부록 A · V5의 83개 기능 추적표

### V5 기능 추적표

V5 문서의 83개 ID를 원래 순서로 보존했습니다. 상태는 코드와 검증 범위를 분리합니다. `IMPLEMENTED_UNVERIFIED`는 코드가 있으나 대상 실기기에서 입증하지 않았다는 뜻입니다. `PARTIAL`은 완료 기준 일부가 빠졌습니다. `NOT_IMPLEMENTED`는 제품 기능이 없습니다. `RESEARCH`는 조사만 진행 중입니다. `OS_BLOCKED`는 일반 공개 API의 경로가 확인되지 않았습니다.

| ID | 기능 · V5 범위 | 상태 · 근거 | 구현 경로 · 대상 | 전제 조건 | 기술적 제한 · 대체 경로 | 최근 검증 · 증거 · 전송 |
|---|---|---|---|---|---|---|
| LINK01 | 앱 페어링·자동 검색 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE GATT |
| LINK02 | 블루투스 재연결 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | Android GATT disconnect schedules a guarded advertisement restart and transient advertiser errors use bounded backoff; unsupported/oversized advertising stops with an error. Watch CoreBluetooth state restoration and known-peer reconnect are enabled. Automated policy tests cover stale restart guards and retry timing. OEM radio and physical reconnect timing remain unverified. | 2026-12-21 · `./scripts/test.sh` + generic watchOS device compile · Series 7/Galaxy physical `NOT_RUN` · BLE GATT |
| LINK03 | 연결 방식 선택·상태 진단 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · android/app/src/main/java/dev/watchlink/app/DurableMessageOutbox.kt · apple/WatchLinkWatch/WatchLinkManager.swift · apple/WatchLinkShared/SecurePairing.swift | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | 앱 상태에 BLE 경로, 암호화 outbox 개수/bytes와 최근 앱-level receipt RTT를 표시합니다. SendTicket Flow는 queued, transport dispatched, peer received, remote result 단계만 구분합니다. 현재 런타임 경로는 BLE뿐이며 MTU와 실기기 연결 지표는 기록되지 않습니다. | 2026-12-21 · Android/Xcode compile + local tests · Series 7/Galaxy physical `NOT_RUN` · BLE GATT |
| LINK04 | 블루투스-only 오프라인 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE GATT |
| LINK05 | 자동 백그라운드 연결 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | Force-stop and watchOS scheduler restrictions cannot be overridden by an ordinary app. Foreground-service status and best-effort Apple background tasks. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE GATT |
| LINK06 | 원거리 인터넷 연동 | `NOT_IMPLEMENTED` · `NOT_TESTED` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | 현재 실제 앱 경로와 별도 통신망 기능의 구현 수준이 다릅니다. BLE에서 가능한 기능만 사용하고 네트워크 미구현 상태를 표시합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 미구현 · HTTPS/APNs 연구 |
| LINK07 | BLE↔인터넷 자동 전환 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DurableMessageOutbox.kt · apple/WatchLinkShared/SecurePairing.swift · apple/WatchLinkWatch/WatchLinkManager.swift · relay/durable_server.py | paired peer · BLE · server credential and HTTPS endpoint needed for relay integration | Android와 watchOS에 bounded, encrypted local outbox, TTL/backoff/priority, replay ledger와 negotiated app-level receipt를 연결했습니다. 별도 Python SQLite relay는 loopback prototype이며 앱 client, TLS endpoint, APNs/FCM provider와 자동 path switch는 없습니다. 구형 peer는 BLE ATT 완료까지만 구분합니다. | 2026-12-21 · Android/Xcode compile + relay 13 tests · physical peer and relay integration `NOT_RUN` · BLE only |
| LINK08 | GPS 워치 인터넷 연결 공유 | `NOT_IMPLEMENTED` · `NOT_TESTED` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | GPS Apple Watch has no LTE modem. Hotspot behavior is an internet/network path, not a BLE feature. Use a nearby phone hotspot if supported. No guarantee from the watch alone. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 미구현 · HTTPS/APNs 연구 |
| LINK09 | 기기 등록 해제·재등록 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · android/app/src/main/java/dev/watchlink/app/DurableMessageOutbox.kt · apple/WatchLinkWatch/WatchLinkManager.swift · apple/WatchLinkShared/SecurePairing.swift · relay/durable_server.py | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | Local unpair purges each app outbox for the trusted peer and Android local-data erase clears its outbox key. Relay revoke endpoint is implemented in the local prototype only. No live app credential/relay revocation or identity epoch rotation is connected. Apple official system pairing remains untouched. | 2026-12-21 · local unit/relay tests · physical peer `NOT_RUN` · BLE and local SQLite |
| LINK10 | Force-stop 이후 무조건 실행 | `OS_BLOCKED` · `BLOCKED` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · apple/WatchLinkWatch/WatchLinkManager.swift · shared protocol | Android BLE permissions · foreground service · user SAS confirmation · watchOS Bluetooth authorization | Android force-stop deliberately suppresses app background work. User opens WatchLink again. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 미구현 · HTTPS/APNs 연구 |
| N01 | 앱별 알림 선택/검색 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Android notification-listener access · per-app opt-in · WatchLink BLE session | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → BLE · APNs 미구현 |
| N02 | 알림 제목·본문·앱 아이콘 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | `NotificationBridge.kt` · `WatchLinkManager.swift` · `NotificationReplyPolicy.kt` | Android notification-listener access · per-app opt-in · WatchLink BLE session | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → BLE · APNs 미구현 |
| N03 | 사진 알림·첨부 미리보기 | `PARTIAL` · `PUBLIC_API` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · NotificationContentPolicy.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Android notification-listener access · per-app opt-in · WatchLink BLE session | Big-picture Bitmap/Icon and notification large icon are decoded through the public notification payload, capped at 256 px and 3 KB JPEG. MessagingStyle falls back to the last three text messages, capped at 1,000 characters. Arbitrary attachment/content URIs and original app storage are not read. Physical app payloads remain untested. | 2026-12-21 · Android unit tests + generic watchOS build · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → encrypted BLE · APNs 미구현 |
| N04 | 알림 새로고침·취소·그룹화 | `IMPLEMENTED_UNVERIFIED` · `PUBLIC_API` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · android/app/src/main/java/dev/watchlink/app/NotificationActionPolicy.kt · apple/WatchLinkWatch/WatchLinkManager.swift · NotificationSnapshotReconciler | Android notification-listener access · per-app opt-in · authenticated BLE | Allowlist/sensitive/ongoing/service filters run before latest-40 selection. Mirror IDs are opaque and process-local, removals are sent only for mapped sources, and a matching completed snapshot reconciles the WatchLink list. Source notifications are revalidated before actions. Apple system notification center remains unavailable. | 2026-12-21 · Android action policy tests + Xcode compile · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → grouped WatchLink UI |
| N05 | 빠른 답장 편집 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Android notification-listener access · per-app opt-in · WatchLink BLE session | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → BLE · APNs 미구현 |
| N06 | 자유 입력/음성 받아쓰기 답장 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Android notification-listener access · per-app opt-in · WatchLink BLE session | Watch text entry exists. Dictation availability depends on watchOS language, keyboard and device settings. Use on-watch text input or quick replies. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → BLE · APNs 미구현 |
| N07 | 알림 미루기·지우기 | `IMPLEMENTED_UNVERIFIED` · `PUBLIC_API` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · android/app/src/main/java/dev/watchlink/app/NotificationActionPolicy.kt · apple/WatchLinkWatch/WatchLinkManager.swift · notification_dismiss · snooze | Android notification-listener access · app allowlist · authenticated BLE | Reply, snooze, dismiss and read-request paths revalidate active opaque mirror ID, package, current allowlist and original action ownership where applicable. Action ledger blocks duplicate dispatch; stale or replaced sources fail closed. Removal callback mirrors OS cancellation. Actual Samsung/original-app callbacks require device tests. | 2026-12-21 · Android action policy tests + Xcode compile · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → BLE |
| N08 | 메시지 읽음 처리 요청 | `IMPLEMENTED_UNVERIFIED` · `PUBLIC_API` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · android/app/src/main/java/dev/watchlink/app/NotificationActionPolicy.kt · apple/WatchLinkWatch/WatchLinkManager.swift · notification_mark_read | NotificationListener access · source action must use semantic MARK_AS_READ · V8 peer capability | Watch UI shows “읽음 처리 요청” only when the source notification exposes a trusted semantic mark-as-read PendingIntent. Android invokes that original action after revalidating source and lock policy. Result is a request-issued message only. Generic readback or source-app confirmation is unavailable. | 2026-12-21 · Android policy tests + protocol fixture · physical app PendingIntent `NOT_RUN` · notification listener → encrypted BLE |
| N09 | 새 메시지 작성/수신자 선택 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/MessageRequestNotifier.kt · apple/WatchLinkWatch/WatchLinkWatchApp.swift · WatchLinkManager.swift | Shared contact · paired BLE · Galaxy notification permission · installed SMS app | Watch text entry and explicit confirmation open Android `ACTION_SENDTO` with recipient/body from a privacy-minimized notification. User must tap the Galaxy notification and send in the SMS app. Third-party app integration and carrier delivery receipt are not available. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · encrypted BLE → Android notification → SMS compose |
| N10 | 순정 워치 알림 센터 표시 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Android notification-listener access · per-app opt-in · WatchLink BLE session | WatchLink-owned UserNotifications are separate from Apple’s native system notification mirroring. Show mirrored items inside WatchLink. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · NotificationListener → BLE · APNs 미구현 |
| N11 | 하루 종일 즉시 알림 | `NOT_IMPLEMENTED` · `NOT_TESTED` | android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Android notification-listener access · per-app opt-in · WatchLink BLE session | APNs credentials, production relay and delivery measurements are not present. Use BLE while connected and mark remote delivery unavailable. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 미구현 · APNs + BLE |
| C01 | 수신 전화 상태·발신자 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | The broad selector and global disassociation were removed. After SAS authentication, a user-consented CDM request filters on the current BLE peer MAC only. Existing associations count only on exact address match. Keep call controls disabled until a valid device association and Telecom binding exist. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C02 | 워치 수락/거절/종료 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | Answer/reject/end code exists but the wearable association and actual Galaxy SIM call path have not been reproduced. Use the Galaxy native dialer and call screen. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C03 | 워치 직접 번호 입력 발신 | `PARTIAL` · `REPOSITORY_SAMPLE` | `DialRequestNotifier.kt` · `ProtocolTest.kt` · `WatchLinkWatchApp.swift` | Android Telecom role/association and permission · an active cellular call · authenticated BLE | Watch now asks for confirmation. Galaxy opens a dialer handoff, and Android rejects service codes and recognized emergency numbers. No automatic CALL_PHONE path is enabled. Galaxy ACTION_DIAL requires a second confirmation before the user places the call. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C04 | 연락처 선택/즐겨찾기 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | Contacts are user-selected and limited to 20. Watch-side request now has a confirmation dialog. Open the Galaxy phone app for contact selection and final call. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C05 | 최근 통화·통화 중 대기 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/CallHistoryFeature.kt · MainActivity.kt · apple/WatchLinkWatch/WatchLinkManager.swift · WatchLinkWatchApp.swift | User-granted `READ_CALL_LOG` · paired BLE to share · active Galaxy call for Telecom state | Galaxy-only recent-call lookup covers at most 10 entries from the last 7 days after a user request. Sharing is a separate tap and watch callbacks still use the existing Galaxy dialer confirmation. Android distribution policies may restrict call-log permission; this direct APK build has no Play approval. Call waiting state remains bounded by Telecom/OEM behavior and is unverified. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · call log provider + encrypted BLE |
| C06 | 듀얼 SIM/계정 선택 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/PhoneAccountSelection.kt · MainActivity.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | User-granted `READ_PHONE_STATE` · available Telecom phone accounts · Galaxy dialer | User can choose one call-capable account. Watch dial requests include the chosen `EXTRA_PHONE_ACCOUNT_HANDLE` in `ACTION_DIAL`; dialer/OEM may ignore the hint and show its own SIM prompt. No call is placed automatically. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → ACTION_DIAL |
| C07 | 통화 출력 기기 표시/변경 | `PARTIAL` · `REPOSITORY_SAMPLE` | `CallBridge.kt` · `CallEndpointPolicy.kt` · `MainActivity.kt` · `WatchLinkManager.swift` · `WatchLinkWatchApp.swift` | Android Telecom role/association and permission · an active cellular call · authenticated BLE | Android 14+ exposes currently available endpoints. WatchLink now requests a switch using an endpoint supplied by Telecom. Physical route results are untested. Use the Galaxy in-call screen. Older Android shows current route only. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C08 | 워치 마이크·스피커 SIM 통화(직접) | `OS_BLOCKED` · `BLOCKED` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | A BLE GATT link is not a cellular HFP audio endpoint. Android app audio capture is restricted. Use Galaxy speaker, earpiece or an ordinary supported Bluetooth headset. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C09 | 두 앱 사이 실제 인터넷 통화 | `NOT_IMPLEMENTED` · `NOT_TESTED` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | No VoIP session or CallKit/AVAudioSession implementation exists. Use a separately supported VoIP app on both devices. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C10 | 기존 SIM 음성 외장 HFP bridge | `RESEARCH` · `UPSTREAM_REPORTED` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | External HFP hardware and Linux bridge are research only and outside the current no-equipment build. Use a standard Bluetooth headset connected to Galaxy. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C11 | 셀룰러 워치 독립통화 | `OS_BLOCKED` · `BLOCKED` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | The target Series 7 GPS model has no cellular modem. Use Galaxy cellular service or a supported Cellular watch model with carrier plan. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| C12 | 순정 워치 Phone·Messages 앱을 Galaxy와 동일 계정/번호로 동기화 | `OS_BLOCKED` · `BLOCKED` | android/app/src/main/java/dev/watchlink/app/CallBridge.kt · DialRequestNotifier.kt · WatchLinkWatchApp.swift | Android Telecom role/association and permission · an active cellular call · authenticated BLE | Third-party apps cannot write arbitrary data into Apple native Phone or Messages databases. WatchLink’s own call and notification views. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · BLE → Android Telecom · 통화 오디오 미전송 |
| H01 | 걸음 수/거리 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | HealthKit/Health Connect 구현이 있어도 사용자의 기록, 권한, 데이터 제공자별 실기기 결과는 별도입니다. 권한이 허용된 현재 샘플만 수동 동기화하고 출처와 유형을 유지합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H02 | 심박수·안정 시 심박 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | HealthKit/Health Connect 구현이 있어도 사용자의 기록, 권한, 데이터 제공자별 실기기 결과는 별도입니다. 권한이 허용된 현재 샘플만 수동 동기화하고 출처와 유형을 유지합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H03 | 실시간 심박/운동 | `IMPLEMENTED_UNVERIFIED` · `PUBLIC_API` | apple/WatchLinkWatch/HealthSync.swift · WatchLinkManager.swift · android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · WatchWorkoutLivePolicy.kt | User-started HealthKit workout session · workout-processing background mode · HealthKit share permission · active authenticated BLE for live Galaxy display | User chooses walking, running, cycling or other, then explicitly starts/stops a real Apple Watch workout. HealthKit saves the finished session. Live BPM is range checked, TTL limited and sent at most every 5 seconds. It is not persisted in Health Connect. No fake sensor/session data. Sensor and OEM display remain unverified. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HKWorkoutSession → BLE |
| H04 | 활동 칼로리·VO2 max | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | HealthKit/Health Connect 구현이 있어도 사용자의 기록, 권한, 데이터 제공자별 실기기 결과는 별도입니다. 권한이 허용된 현재 샘플만 수동 동기화하고 출처와 유형을 유지합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H05 | 수면 시간·단계 | `PARTIAL` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | Sleep samples are stored per HealthKit category sample, not merged into a night session. Show per-sample records until overlap and stage merging is tested. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H06 | 운동 종류·시간·경로 | `IMPLEMENTED_UNVERIFIED` · `PUBLIC_API` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · ExerciseRoutePolicy.kt | HealthKit workout/route read access · Health Connect exercise-session and separate route-write permissions · user-initiated sync · authenticated BLE | Route transfer is a separate opt-in on the Watch. Valid in-session locations are sorted and downsampled to 64 points. Route-less updates skip a session when WatchLink has recorded writing its route. External Health Connect route preservation and Samsung Health presentation need physical testing. Automatic sync omits location. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit route query → BLE → Health Connect ExerciseRoute |
| H07 | SpO2 기록 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | Source samples depend on the actual watch model and health authorization. Report unsupported or unavailable rather than synthesizing SpO2. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H08 | ECG·손목 온도 | `PARTIAL` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · WatchLinkWatchApp.swift | HealthKit read permission · ECG support in model and region | WatchLink can show Apple HealthKit’s latest ECG classification for 30 days on the Watch. It does not diagnose or transfer the waveform. Series 7 has no wrist-temperature sensor. Real permissions and ECG presence need physical testing. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit local display |
| H09 | HRV | `PARTIAL` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · WatchLinkWatchApp.swift | HealthKit read permission · available SDNN samples | WatchLink reads the latest 30-day HealthKit SDNN sample on the Watch and shows its timestamp in milliseconds. It does not convert to Health Connect RMSSD or send it to Galaxy. Permission and sample availability require physical verification. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit local display |
| H10 | 자동 건강 동기화 | `PARTIAL` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · WatchLinkManager.swift · WatchLink.entitlements | User opt-in · HealthKit Background Delivery entitlement · BLE pair · Galaxy Health Connect permissions | User-controlled `HKObserverQuery` background delivery requests hourly notifications and runs the existing ACK-gated sync when paired. Reconnect retries from the last committed anchor. watchOS can defer or throttle wakeups; entitlement provisioning and device behavior remain unverified. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit observer → BLE → Health Connect |
| H11 | 건강 증분·삭제·중복 방지 | `PARTIAL` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | Per-type HealthKit anchors advance only after all Health Connect ACKs. After connection loss the in-memory batch is dropped while the anchor remains unchanged, so an automatic sync on reconnect re-queries it. Sleep samples remain individual stage records rather than a merged night. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H12 | 삼성 헬스 최종 반영 | `NOT_TESTED` · `NOT_TESTED` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | A Health Connect write acknowledgement is not proof of Samsung Health display. No physical Samsung Health check was run. Keep a WatchLink dashboard and report Health Connect as destination only. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H13 | 삼성 Health Data SDK 직접 쓰기 | `RESEARCH` · `UPSTREAM_REPORTED` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthRecordMapping.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | Samsung Health Data SDK partner access and approved type coverage are not verified. Use public Health Connect APIs. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect |
| H14 | 과거 기록 동기화/내보내기 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/HealthSync.swift · android/app/src/main/java/dev/watchlink/app/HealthWriter.kt · HealthSyncWindowPolicy.kt · HealthRecordExporter.kt | HealthKit and Health Connect permissions · provider available · authenticated BLE for transfer | Watch offers an explicit 7-day default or 30-day manual sync, with separate HealthKit anchors, plus user-selected local CSV export for up to 30 days. Export includes only granted types. Older history, provider behavior and Samsung Health presentation remain bounded or physically unverified. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HealthKit → BLE → Health Connect / local CSV |
| D01 | 워치 배터리/충전 상태 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D02 | Galaxy/Watch 저전력·충전 완료 안내 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · WatchBatteryAlert.kt · apple/WatchLinkWatch/WatchLinkManager.swift · WatchLinkWatchApp.swift | Android battery-change broadcast · authenticated BLE · WatchLink notification permission | Galaxy charge percentage, charging and full status are forwarded to WatchLink. Watch low/full notices are scheduled once per cycle. Galaxy's Watch low-battery threshold can be set from 5–30% with a 7-point recovery band. Real charge transitions and notifications need physical validation. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · encrypted BLE `phone_battery` + `battery` |
| D03 | 워치·휴대폰 찾기 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D04 | 음악 재생·정지·이전/다음 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D05 | 미디어 제목·앨범 이미지·볼륨 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | Active MediaSession metadata, playback state, bounded artwork and AudioManager music volume are sent to WatchLink. MediaSession access and real player results remain unverified. Use the Galaxy media notification when access is denied. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D06 | 워치 카메라 셔터 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D07 | 원격 카메라 미리보기/타이머/렌즈 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | CameraX foreground preview and 0/3/10-second shutter timer plus front/back lens selection exist. Remote Watch viewing is absent. Keep Galaxy camera in foreground and use WatchLink shutter. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D08 | 기본 Samsung Camera 직접 원격 셔터 | `OS_BLOCKED` · `BLOCKED` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | Samsung Camera remote shutter has no public generic third-party trigger. Use WatchLink CameraX. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D09 | 캘린더 공유 및 일정 알림 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D10 | 날씨·위치/도시 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | 코드 경로가 있습니다. 현재 자동 테스트는 실제 Galaxy·Series 7 전송이나 OEM 동작을 입증하지 않습니다. 권한과 기기에서 항목별 상태를 표시하고 실제 ACK가 있을 때만 완료로 취급합니다. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| D11 | 알람·타이머·할 일 | `PARTIAL` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · WatchLinkManager.swift · android/app/src/main/java/dev/watchlink/app/TimerHandoff.kt · BleLinkService.kt | Authenticated BLE · Galaxy notification permission · installed timer handler | Watch timer runs locally. A WatchLink request posts a Galaxy notification. Tapping it invokes Android `ACTION_SET_TIMER` with the selected duration. Tasks and native Apple Clock alarm editing remain absent; Galaxy timer delivery needs physical validation. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · encrypted BLE → user-tapped Galaxy notification → AlarmClock intent |
| D12 | 배터리 위젯/complication | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/WatchBatteryWidgetProvider.kt · WatchBatteryWidgetPolicy.kt · apple/WatchLinkWatch/WatchLinkManager.swift | Authenticated BLE battery report · Android AppWidget host | Android home-screen widget shows recent WatchLink battery and charging status. It hides values older than 15 minutes. Apple Watch WidgetKit/ClockKit complication target is not implemented. Android widget policy tests pass; real launcher layouts need device review. | 2026-12-21 · `./scripts/test.sh` · Galaxy/Series 7 physical `NOT_RUN` · BLE battery → Android widget |
| D13 | 내 앱 설정 동기화 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/DailyControls.kt · DailyFeatures.kt · apple/WatchLinkWatch/WatchLinkManager.swift | OS permission or app foreground state as specified · authenticated BLE for remote action | Hide-content and reply template patches exist, but not all preferences have revisioned readback. Use the supported app-specific settings only. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · Galaxy 로컬 API ↔ BLE |
| S01 | 워치 모델·OS·기기 정보 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | apple/WatchLinkWatch/WatchLinkManager.swift · android/app/src/main/java/dev/watchlink/app/BleLinkService.kt · MainActivity.kt | Authenticated BLE device-info report · public `WKInterfaceDevice` fields | Reports Watch name, model/localized model, watchOS version, screen bounds and scale to Galaxy. UI shows only reported values and does not infer GPS/cellular or case finish. Physical Series 7 values remain unverified. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · encrypted BLE device_info |
| S02 | 워치페이스 추가/공유 | `PARTIAL` · `PUBLIC_API` | android/app/src/main/java/dev/watchlink/app/WatchFaceTransfer.kt · apple/WatchLinkWatch/WatchLinkManager.swift · CLKWatchFaceLibrary.addWatchFace(at:) | user-selected `.watchface` file · paired V8 peer · encrypted BLE · watchOS 7+ import API · Apple confirmation | Galaxy SAF selects a package up to 10 MB, hashes it, transfers ordered 3 KB chunks with per-message peer result, and the Watch verifies size/SHA-256 before presenting an explicit Apple import action. The Apple callback is reported separately. Watch face export/share, active-face readback/change, third-party package provenance validation, and physical Series 7 confirmation remain unavailable. | 2026-12-21 · Android/watchOS generic builds + transfer policy tests · physical Watch `NOT_RUN` · Galaxy SAF → encrypted BLE → user-approved ClockKit import |
| S03 | 시스템 워치페이스 목록/변경/사진 face | `RESEARCH` · `UPSTREAM_REPORTED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | No public system face enumeration/change API is implemented. Upstream settings writes require separate license and device validation. Use Apple Watch face gallery. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S04 | 시스템 밝기·AOD·햅틱 강도·소리 | `OS_BLOCKED` · `BLOCKED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | Ordinary watchOS app APIs do not expose system brightness, AOD, haptic intensity or system sound setters. Use Watch Settings. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S05 | 손목·방향·24시간제 | `RESEARCH` · `UPSTREAM_REPORTED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | External reports of selected settings do not establish a supported WatchLink API. Use Watch Settings and retain research-only status. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S06 | 방해금지·집중·Wi-Fi 시스템 설정 | `OS_BLOCKED` · `BLOCKED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | System Focus, DND and Wi-Fi settings are not controlled by WatchLink. Use Apple Watch Settings. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S07 | 워치 앱 설치/삭제 | `OS_BLOCKED` · `BLOCKED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | Watch app install and removal are managed through Apple’s normal app installation flow. Install from the watch or paired iPhone using an approved signature. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S08 | OS 업데이트 | `OS_BLOCKED` · `BLOCKED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | watchOS update is managed by Apple’s system updater. Use the official Watch app or watchOS Settings. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S09 | Wallet/Apple Pay/삼성월렛 카드 이전 | `OS_BLOCKED` · `BLOCKED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | Wallet and Apple Pay use Apple account, issuer and secure-element controls. Use supported native wallet provisioning. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| S10 | 순정 Find My | `OS_BLOCKED` · `BLOCKED` | apple/WatchLinkWatch/WatchLinkWatchApp.swift · Android app settings | official Apple setup and app-specific public API · account/entitlement where required | Find My depends on Apple Account and Apple services. Use Apple Find My or WatchLink’s nearby haptic request. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · watchOS 로컬 API / Apple 시스템 |
| P01 | iPhone 공식 최초 활성화 및 설치 | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | Official initial activation remains an iPhone-owned system flow. Personal Team signing is time-limited. Use the owner’s compatible iPhone and Apple account. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P02 | 초기 설정 뒤 Galaxy만 일상 휴대 | `PARTIAL` · `REPOSITORY_SAMPLE` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | Daily Galaxy-only carry is a design target. The Series 7 GPS end-to-end link is not tested. Keep the iPhone available for official setup and recovery. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P03 | PC 보조 독립 활성화 | `RESEARCH` · `UPSTREAM_REPORTED` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | Upstream PC reports use other models, operating systems or controllers and are not reproduced here. Research only with a verified restore path and owner authentication. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P04 | 순정 Galaxy USB-OTG 활성화 | `PARTIAL` · `REPOSITORY_SAMPLE` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | Current app enumerates USB Host devices only. It does not run the upstream controller or watch setup protocol. Use USB diagnostics only. No activation claim. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P05 | Galaxy 단독 내장 BT 최초 설정/재설정 | `RESEARCH` · `UPSTREAM_REPORTED` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | Stock Android public APIs do not expose the required raw Bluetooth controller/setup path in this project. Official iPhone activation or a separately validated research host. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P06 | 독립 활성화 후 App Store/앱 설치/재부팅 | `RESEARCH` · `UPSTREAM_REPORTED` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | App Store installation and account authentication after independent setup are not verified on Series 7. Use official App Store flow on the activated watch. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P07 | 이전 소유자 Activation Lock/계정 인증 우회 | `OS_BLOCKED` · `BLOCKED` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | Activation Lock bypass is prohibited and excluded. Previous owner removes it or Apple Support resolves ownership. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| P08 | GPS 모델 단독 LTE/없는 센서 추가 | `OS_BLOCKED` · `BLOCKED` | docs/IPHONE_FREE_RESEARCH.md · docs/GALAXY_ONLY_SERIES7.md · scripts/doctor.sh | model and OS-specific official setup · normal owner authentication · actual host/controller for research | GPS hardware has no LTE modem. Software cannot add sensors. Use the Galaxy for network connectivity or buy an appropriately supported model. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · 공식 설정 / 제한적 USB 진단 |
| R01 | APK 자동 업데이트 및 release sign | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/AppUpdateManager.kt · DiagnosticReport.kt · capability registry | same signing identity for upgrades · user install approval · store or account requirements | Downloader verifies release metadata and signer continuity. Debug builds are not release artifacts and installation is user-approved. Manual install of a correctly signed APK. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HTTPS Release API / 로컬 진단 |
| R02 | 무료 Personal Team 장기 설치 | `OS_BLOCKED` · `BLOCKED` | android/app/src/main/java/dev/watchlink/app/AppUpdateManager.kt · DiagnosticReport.kt · capability registry | same signing identity for upgrades · user install approval · store or account requirements | Personal Team profiles expire and are not permanent distribution credentials. Use an appropriate paid account or supported store route. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HTTPS Release API / 로컬 진단 |
| R03 | 워치 App Store/TestFlight·Google Play | `NOT_IMPLEMENTED` · `NOT_TESTED` | android/app/src/main/java/dev/watchlink/app/AppUpdateManager.kt · DiagnosticReport.kt · capability registry | same signing identity for upgrades · user install approval · store or account requirements | Store signing, health policy and app review work are not completed. Local test installation until all platform review requirements are met. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · HTTPS Release API / 로컬 진단 |
| R04 | 테스트/진단/개인정보 내보내기 | `PARTIAL` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/LocalDataEraser.kt · android/app/src/main/java/dev/watchlink/app/DurableMessageOutbox.kt · AppUpdateManager.kt · DiagnosticReport.kt | same signing identity for upgrades · user install approval · system permission revocation in Android settings | In-app deletion now clears Android durable outbox rows and its AES Keystore key as well as WatchLink preferences, pairing trust, IDs, appearance files and widget cache. Python relay pair revoke deletes relay credentials/queue. No live relay credential, Apple Watch remote cache or export-destination deletion is wired. | 2026-12-21 · Android compile/unit tests + relay tests · physical privacy review `NOT_RUN` · local data clear |
| R05 | 기기별 기능 호환성 UI | `IMPLEMENTED_UNVERIFIED` · `REPOSITORY_SAMPLE` | android/app/src/main/java/dev/watchlink/app/FeatureInventory.kt · MainActivity.kt · scripts/generate_feature_inventory.py | Feature inventory asset generated from this matrix · device-specific claims still require runtime evidence | The app now shows all 83 IDs with search, status filters, requirements, implementation paths, limitations and verification evidence. BLE/HealthKit/device status is not promoted to tested without physical evidence. | 2026-12-21 · `./scripts/test.sh` · Series 7/Galaxy physical `NOT_RUN` · app inventory asset |

## 이 작업에서 수정 중인 항목

- `C01/C02`는 임의의 Bluetooth 동반 기기 등록을 제거하고 현재 BLE peer 주소가 Android Companion Device 등록과 정확히 일치할 때만 통화 조작을 활성화합니다. Apple Watch 연결 역할상 기존의 `.*` 주변 기기 검색을 안전한 등록 방법으로 취급하지 않습니다.
- `C03`은 워치에서 한 번 더 확인하고 Galaxy `ACTION_DIAL` handoff를 사용합니다. 별도 Galaxy 확인을 거쳐야 실제 발신할 수 있습니다. `*`, `#`, 짧은 서비스 코드를 거부하고 Android Telephony가 현재 지역/SIM에 따라 인식하는 긴급 번호를 거부합니다.
- `C07`은 Android 14 이상에서 Telecom이 제공한 endpoint 목록만 보여주고 해당 ID를 Android의 endpoint 변경 요청에 다시 사용합니다. 현재 Galaxy 통화에서 endpoint가 나타나는지 실기기 검증은 남아 있습니다.
- `N02/N06`은 원본 알림의 실제 자유 입력 텍스트 `RemoteInput`이 있는 경우에만 입력 답장을 표시하고 실행합니다. 데이터 전용 입력은 일반 텍스트 답장으로 취급하지 않습니다.
- 건강 화면은 사용자가 저장 위치를 고른 경우 허용된 Health Connect 9개 record class에서 최대 30일 CSV를 내보냅니다. CSV 수식 주입 문자는 따옴표·접두 문자로 무해화하고 원격 전송하지 않습니다.
- 호환성 화면은 이 표에서 생성한 83개 항목 자산을 검색·필터링합니다. 표와 앱 자산이 어긋나면 `scripts/test.sh`가 실패합니다.
- `D11`에는 Watch-to-Galaxy timer handoff가 추가됐습니다. Clock intent 실행은 Galaxy 알림을 사용자가 누를 때만 일어나며 Apple 기본 알람/할 일은 제어하지 않습니다.
- `N04`의 Android group summary는 건너뛰고 원본 group key의 짧은 SHA-256 token만 보내 WatchLink에서 묶어 보여 줍니다. WatchLink 내부 묶음은 Apple Notification Center grouping 상태와 별도입니다.
- `S01`은 pairing 뒤 Watch public device/system/screen 정보가 암호화 BLE로 Galaxy에 보고됩니다. GPS/cellular 여부나 케이스 마감은 추정하지 않습니다.
- `D02`는 Android의 system battery broadcast로 Galaxy 배터리를 읽어 워치에 전달하고 WatchLink 알림 권한이 있으면 저전력 알림을 예약합니다. 실기기 알림/충전 전환은 아직 확인하지 않았습니다.
- `LINK02`는 Watch가 신뢰된 Galaxy peripheral을 복구하고 Galaxy GATT server가 끊김 뒤 다시 광고하도록 보강했습니다. 일시 광고 실패에는 대기 시간을 늘려 제한 재시도하고 지원 불가 오류는 명확히 중단합니다. 재연결 policy 테스트는 통과했지만 실기기 radio 동작은 아직 확인하지 않았습니다.

## 공통 검증 경계

- 프로젝트의 baseline script는 Android unit test와 APK 빌드, watchOS/iOS generic compile, Swift wire smoke, Python deterministic transport tests를 수행합니다. 이 결과는 실제 Galaxy·Apple Watch end-to-end evidence가 아닙니다.
- 모든 행의 현재 transport는 코드상 경로입니다. `미구현` 또는 fallback 문구는 성공 상태로 집계하지 않습니다.
- 원문 V5 조건에 따라 새 public Release, 서버 공개 배포, OS/device reset, Knox/root/firmware 변경은 이 작업의 범위에 포함하지 않습니다.

---

## 부록 B · 빌드 및 테스트 결과

### 빌드 및 자동 검증 결과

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
| APK identity | `dev.watchlink.app` · v0.7.6 · versionCode 17 · debug build |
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
| Debug APK identity | `dev.watchlink.app` · v0.7.6 · versionCode 17 · compileSdk 37 · targetSdk 36 |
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

---

## 부록 C · 중계 서버 배포 상태와 요구 사항

### WatchLink relay status and local test

## Current state

**V9 addendum, 2026-12-22.** The local prototype now also supports authenticated `POST /v1/register` for per-device APNs token registration/rotation. Pair revoke removes those rows. The push token remains plaintext at rest in the owner-only SQLite database.

`relay/durable_server.py` is a local-only SQLite HTTP prototype. It stores opaque client ciphertext plus routing, expiration and delivery metadata. It supports a per-device bearer token, inbox cursor, enqueue, ordered acknowledgement, pair revoke and APNs registration metadata. Its wake-provider interface is tested with a fake provider only.

Android and watchOS do not have an HTTP relay client or a WatchKit token callback connected to registration. The native apps use their direct BLE durable outboxes. The server has no APNs provider, no user-facing pair credential enrollment, and no deployment/TLS configuration. Do not treat `202` or fake-provider acceptance as Watch delivery. Do not bind this prototype to a LAN or public interface.

## Local smoke server

```sh
python3 relay/durable_server.py --host 127.0.0.1 --port 8766 \
  --database "$HOME/.local/share/watchlink/durable-relay.sqlite3"
```

`GET /healthz` reports local mode and wake-provider configuration. Authenticated API routes are `POST /v1/register`, `POST /v1/envelopes`, `GET /v1/inbox`, `POST /v1/acks`, and `POST /v1/revoke`. Pair/device credentials can currently be created through `DurableRelayStore.provision_pair` by a local test harness only. There is no production enrollment handshake. Never commit or paste returned bearer tokens into logs or source.

Tests run with:

```sh
python3 -m unittest discover -s simulator/tests -v
```

The fake provider test verifies generic wake routing with a registered APNs token. It does not contact APNs, establish device delivery or verify notification display.

## Requirements before a real service

1. Implement and review an authenticated native client plus persistent end-to-end relay key/envelope protocol, key rotation, local secure token storage and cross-path deduplication.
2. Add TLS deployment, operational monitoring, backup/restore, abuse controls, data retention and a secure per-pair provisioning/revocation workflow.
3. Add APNs provider token signing and encrypted device-token storage on the server. Keep the `.p8` exclusively in the server secret store. Configure watchOS Push capability, topic, extension/App Group and signed provisioning.
4. Validate payload sizes, provider error handling, 410 token removal, retries, offline fetch and peer isolation through mock-provider integration.
5. Obtain explicit approval before public deployment, spending or release. Then test APNs sandbox on the owner’s Watch and label accepted, delivered, displayed and read states separately.
