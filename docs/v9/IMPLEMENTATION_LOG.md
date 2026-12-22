# V9 구현 기록

## M0 · 기준선과 회귀 보호

### 기준선

- 브랜치 `work/v8-research-implementation`
- 작업 HEAD와 `origin/main`은 `3cac43962bc1f9dee5e8f04edec604f2151b9234`
- V8 코드와 문서는 로컬 미커밋 변경으로 존재했고 모두 보존
- V8 outbox와 relay가 원격 main에 없음을 확인

### 코드 변경

- `GattQueueAdmissionPolicy.kt`를 추가해 BLE notification queue admission을 overflow-safe 정책으로 추출했습니다. 기존 `sendPlain()`이 이 정책을 직접 사용합니다.
- `LinkSendRoutingPolicy.kt`를 추가해 서비스가 없을 때 durable enqueue를 선택하는 경로를 공통화했습니다. `NotificationBridge`는 `LinkRuntime.sendTicket()` 경로를 사용합니다.
- 빠른 peer receipt가 send call 안에서 기록돼도 큐 수락을 실패로 잘못 보여주지 않도록 accepted ticket 판정을 보강했습니다.
- `HealthWriteOutcome.kt`로 Health Connect 작업 결과를 `applied`, `deleted`, `deferred`, `skipped`, `permission_denied`, `malformed`, `failed`로 분리했습니다. 운동 경로 보존 때문에 미룬 세션을 applied로 ACK하지 않습니다.
- `MainActivityUiTest.kt`에 Series 7 표시와 연결 상태 Compose semantics 검사를 추가했습니다. 테스트 태그는 시각 디자인을 변경하지 않습니다.
- `test.sh`에서 Android lint, protocol schema JSON 파싱, UI instrumentation APK compile을 실행합니다. 연결된 Android device가 없으면 UI instrumentation 실행 상태를 `NOT_RUN`으로 출력합니다.
- `unitTests.isReturnDefaultValues = true`를 제거해 mock Android framework 기본 반환값에 기대지 않도록 했습니다.
- `FEATURE_MATRIX.md`에서 H06을 `PARTIAL`로 낮추고 typed deferred ACK의 범위를 기록했습니다. Android app feature asset을 다시 생성했습니다.

### 수정 파일

- `android/app/build.gradle.kts`
- `android/app/src/main/java/dev/watchlink/app/BleLinkService.kt`
- `android/app/src/main/java/dev/watchlink/app/HealthWriter.kt`
- `android/app/src/main/java/dev/watchlink/app/MainActivity.kt`
- `android/app/src/main/java/dev/watchlink/app/NotificationBridge.kt`
- `android/app/src/main/java/dev/watchlink/app/GattQueueAdmissionPolicy.kt`
- `android/app/src/main/java/dev/watchlink/app/LinkSendRoutingPolicy.kt`
- `android/app/src/main/java/dev/watchlink/app/HealthWriteOutcome.kt`
- `android/app/src/test/java/dev/watchlink/app/GattQueueAdmissionPolicyTest.kt`
- `android/app/src/test/java/dev/watchlink/app/LinkSendRoutingPolicyTest.kt`
- `android/app/src/test/java/dev/watchlink/app/HealthWriteOutcomeTest.kt`
- `android/app/src/androidTest/java/dev/watchlink/app/MainActivityUiTest.kt`
- `android/app/src/main/assets/feature_matrix.json`
- `scripts/test.sh`
- `docs/FEATURE_MATRIX.md`
- `docs/HEALTH_MAPPING.md`

### 테스트 결과

- `./scripts/doctor.sh` · PASS · Xcode/SDK/Gradle/Android SDK 발견 · Android device 없음
- 수정 후 `./scripts/test.sh` · 첫 실행에서 UI assertion import가 compile 실패해 `assertIsDisplayed`로 고침. 후속 instrumentation target compile은 PASS
- 마지막 통합 `./scripts/test.sh` 결과는 `TEST_EVIDENCE.md`에 기록
- `:app:assembleDebugAndroidTest` · PASS · UI test APK compile
- UI instrumentation 실행은 연결된 device/emulator가 없어 `NOT_RUN`
- Galaxy와 Series 7 테스트는 `NOT_RUN`
- 릴리스, GitHub push, 서버 배포는 하지 않음

### 다음 단계

M1의 물리 GATT callback 테스트 seam, MTU/fragment timeout/fault injection은 남아 있습니다. 테스트 기기가 연결되기 전까지 device 상태는 `NOT_RUN`입니다.

## M1 · ACK 및 outbox 확인 강화

### 코드 변경

- Android `DurableMessageOutbox.acknowledge()`와 watchOS `WatchOutbox.acknowledge()`는 실제 attempt 기록이 있고 원본 TTL 안에 있는 outbox item만 제거합니다.
- Android의 `ack` handler는 실제 outbox 제거가 성공한 경우에만 `PEER_RECEIVED` delivery event를 기록합니다. 알 수 없는 ID, 미전송 ID와 만료 ID는 수신 완료로 표시되지 않습니다.
- Kotlin unit test와 Swift wire smoke에 attempted/expired 경계를 추가했습니다. protocol 문서와 feature matrix의 LINK03, H06, H11 증거를 갱신했습니다.
- `GattTransportPhase`와 `WatchTransportPhase`를 Android·watchOS 양쪽에 추가하고 `STOPPED`, `PERMISSION_REQUIRED`, `RADIO_UNAVAILABLE`, `SCANNING`, `ADVERTISING`, `CONNECTING`, `RADIO_CONNECTED`, `SERVICES_DISCOVERED`, `SAS_PENDING`, `AUTHENTICATED`, `READY`, `RETRY_WAIT`를 연결 상태 문자열과 별도로 보관합니다. 실제 callback 위치에서 단계가 갱신됩니다.
- watchOS CoreBluetooth 상태를 전부 Bluetooth 허용, 비허용, 꺼짐, 재설정, 미지원으로 분기합니다. Android의 Bluetooth permission revoke/꺼짐 및 advertising 실패 경로는 permission/radio/retry phase에 반영합니다.
- 암호화된 최초 `ping`의 앱-level ACK가 오기 전에는 양쪽 모두 `AUTHENTICATED`로 남고, 해당 메시지 ID가 실제 outbox에서 제거됐을 때 `READY`로 전환합니다. BLE write completion과 peer 앱 receipt를 분리합니다.
- `app_ack_v1` ACK는 `received` 또는 `duplicate` status만 receipt로 인정합니다. legacy capability peer는 기존 status 없는 `for` ACK를 계속 사용할 수 있고 임의 status는 양쪽에서 거부합니다.
- watchOS foreground runtime은 1초 outbox retry timer로 due item을 다시 확인합니다. OS가 앱을 suspend한 동안 timer나 BLE 전송이 계속된다고 보장하지 않습니다.

### 테스트 결과

- Android Kotlin과 Swift wire tests는 MTU 23/185 packet limit, 최대 크기 및 15초 partial-message expiry를 확인합니다. `app_ack_v1` status contract는 legacy status-less ACK를 깨뜨리지 않습니다.
- `./scripts/test.sh` · PASS · Android JUnit 96개, Python 24개, Swift 42 fixtures, lint 오류 0개/경고 66개
- Android debug APK · 47,026,495 bytes · SHA-256 `8bdcdf917137467213ea5d02381f36d1724c892aa2cf2d728fc7872bccf2bd2d`
- Android UI instrumentation APK compile · PASS · 실행은 `NOT_RUN`
- Galaxy와 Series 7 BLE ACK race · `NOT_RUN`

### 남은 M1 검증

- stale/duplicate/out-of-order/peer-mismatch 실제 envelope 테스트와 disconnect-before-ACK 재전송 검증이 남아 있습니다.
- callback sequence, ATT indication 완료와 앱 ACK 경쟁, MTU 23/185, oversize reassembler, 권한 철회, 재부팅 복구는 전부 실기기 또는 별도 fault-injection test가 필요합니다.
- `./scripts/test.sh`는 위 변경을 포함해 PASS했지만 UI instrumentation과 Galaxy + Series 7은 `NOT_RUN`입니다. 따라서 M1은 부분 구현 상태이며 실기기 수용 완료가 아닙니다.

### M1 · 화면 상태와 오래된 배터리값 표시

- Android 홈 연결표시는 `GattTransportPhase`를 사용합니다. `AUTHENTICATED`는 “보안 연결 · 통신 확인 중”으로, matching peer receipt 확인 뒤의 `READY`만 “Galaxy와 데이터 연결됨”으로 표시합니다.
- watchOS 앱에도 같은 단계별 라벨을 표시하고 녹색 ready 표시는 `READY`에만 사용합니다. 기존 V7 Android 시각 컴포넌트의 형태와 배치는 유지했습니다.
- 배터리 freshness는 `BatteryFreshnessPolicy`에서 15분, 미래 시각, 누락 시각을 판정합니다. 오래된 샘플은 워치 ring에서 수치가 빠지고 진단 화면에는 “오래된 정보”가 붙습니다.
- 신규 Android 단위 테스트는 READY 화면만 연결됨으로 보이는지와 배터리 freshness 경계를 확인합니다. Swift wire smoke는 watchOS 상태 라벨과 ready 의미를 확인합니다.
- 수정 파일은 `GattTransportPhase.kt`, `MainActivity.kt`, `BatteryFreshnessPolicy.kt`, `WatchLinkVisualSystem.kt`, `GattTransportPhaseTest.kt`, `BatteryFreshnessPolicyTest.kt`, `SecurePairing.swift`, `WatchLinkWatchApp.swift`, `scripts/wire-smoke.swift`입니다.
- `./scripts/test.sh` · PASS · Android JUnit 98개, Python 24개, Swift 42 fixture, lint 오류 0개/경고 66개. UI instrumentation 실행과 BLE 실기기 검증은 `NOT_RUN`입니다.
- APK · 47,033,507 bytes · SHA-256 `4fc358ce57f0f51b971b63f6f0da13015967bfe6717620dcca3d4e52b9aa1abd`.

## M2 · APNs provider and durable wake retry

- `relay/durable_server.py` accepts authenticated `POST /v1/register` with APNs token, exact topic and environment. Registration is peer/device scoped, rotatable, removed on pair revocation and encrypted at rest with external-key AES-256-GCM. AAD binds the token to peer, device, topic and environment. Existing plaintext registration data is migrated only when the encryption key is provided. Startup stops without altering that data when the key is absent.
- `relay/apns_provider.py` adds HTTP/2 APNs transport and ES256 provider JWT caching. It sends only a content-free `content-available` wake at background priority. APNs acceptance is never reported as Watch delivery.
- Wake jobs are committed alongside newly accepted envelopes. The server leases jobs, retries transient failures with capped exponential backoff, expires jobs with their envelope, removes invalid/expired registrations and requeues still-pending messages when a device registers. Pair revoke and recipient ACK delete their jobs.
- Python coverage includes provider header/payload/status classification, retry delay, retry after database reopen, token rotation and stale-provider-response race, variable-length APNs token registration, no-registration recovery and invalid-token cleanup. `python3 -m unittest discover -s simulator/tests -v` · PASS · 36 tests.
- `./scripts/test-relay-apns.sh` · PASS · 4 tests using locally generated keys for AES-GCM storage/AAD, safe legacy migration and ES256 JWT signature/refresh. No Apple APNs network request or account key was used.
- Remaining relay work includes WatchKit token callback, Android/watchOS HTTP clients, secure pair enrollment, TLS deployment and end-to-end APNs sandbox verification. Background pushes are best effort. Provider acceptance does not prove fetch or notification display.
- Full `./scripts/test.sh` · PASS · Android JUnit 98, Python 36, Swift 42 fixtures, generic watchOS/iOS builds, lint 0 errors/66 warnings. Android UI runtime and physical Galaxy/Watch remain `NOT_RUN`.
- Debug APK is 47,035,739 bytes · SHA-256 `a8ff5b71c111e76118212c81601e07c089282eff665cdac216418925421397f7`.

## M3 · Stable HealthKit client-record version slice

- Added `HealthRecordVersionPolicy` to pass a source object's `HKMetadataKeySyncVersion` through to Android's Health Connect `clientRecordVersion`. This keeps replayed messages for a versioned HealthKit object from inventing a newer version on every retry.
- Records without source sync-version metadata use stable version `1`. That preserves retry identity, but cannot distinguish an in-place source mutation that reuses the same UUID and omits a version. No mutation guarantee is claimed for that case.
- Quantity, sleep-category, workout and workout-route payloads use the same policy. Swift smoke tests cover absent, valid, zero, negative and non-integral versions. Generic watchOS build and smoke tests pass.
- Sleep samples are still sent individually and written as one-stage `SleepSessionRecord`s. Night grouping, per-member durable mapping, DST/overlap/deletion recomputation, HealthKit authorization and Samsung Health display are still incomplete or physically unverified.
