# V9 테스트 증거

## M0/M1/M2 최신 결과 · 2026-12-22

- `./scripts/doctor.sh` · PASS · Android device 없음, simulator devices 없음
- 최신 `./scripts/test.sh` · PASS · exit 0
- Android JUnit · 98 tests, 0 failures, 0 errors, 0 skipped
- Android debug APK 및 instrumentation APK assemble · PASS
- Android `lintDebug` · PASS · 오류 0개, 경고 66개
- Compose UI test source compile · PASS · Android runtime 없음으로 실행은 `NOT_RUN`
- watchOS generic Simulator compile, iOS test-peer generic compile · PASS · simulator를 시작하지 않음
- Swift wire/pairing smoke · PASS · 42 shared JSON fixture, ACK attempt/expiry/status 및 transport-phase assertion
- Python transport/relay · PASS · 36 tests, including APNs provider result classification, durable retry/backoff, retry after store restart, token-rotation race, variable-length token registration, revoke and no-registration queue behavior. APNs itself is not contacted.
- `./scripts/test-relay-apns.sh` · PASS · 4 tests for AES-256-GCM storage, legacy plaintext migration, associated-data binding and ES256 provider-token signing/refresh using locally generated keys.
- protocol schema JSON parse 및 app feature inventory 83-row match · PASS
- Galaxy, Apple Watch Series 7, APNs real-device tests · `NOT_RUN` 또는 `BLOCKED_EXTERNAL`
- APK · v0.7.6 debug, 47,035,739 bytes, SHA-256 `a8ff5b71c111e76118212c81601e07c089282eff665cdac216418925421397f7`

M1에는 Android 및 watchOS의 명시적 BLE phase 모델과 사용자 상태 표시, Bluetooth 권한·전원 상태 분기, pairing 완료 뒤 암호화 ping의 앱 ACK를 기다리는 `AUTHENTICATED → READY` 경계, ACK status와 legacy compatibility 검사, MTU 23/185 fragment 및 15초 reassembler timeout 테스트가 포함됩니다. 배터리 샘플은 15분 신선도 정책으로 표시하고 미래 시각·오래된 값을 stale로 분류합니다. M2에는 token encryption, optional HTTP/2/ES256 APNs provider, content-free background wake, SQLite retry jobs와 stale-token handling이 추가됐습니다. APNs provider와 cryptography tests는 mocks/local generated keys만 사용했습니다. GATT callback 순서, 실제 BLE 연결, RF 재연결, UI instrumentation, APNs device delivery는 `NOT_RUN`입니다.

M3에는 `HKMetadataKeySyncVersion`이 있는 경우 같은 source object의 retry마다 `clientRecordVersion`이 변하지 않도록 Swift 공용 policy를 추가했습니다. metadata가 없는 source는 1로 고정되며 같은 UUID를 version metadata 없이 수정했을 때는 변경 순서를 구분하지 못합니다. 수면은 여전히 sample별 단일 stage session으로 기록됩니다.

watchOS outbox는 연결된 foreground runtime에서 1초 주기로 due item을 확인합니다. watchOS가 앱을 suspend한 동안 timer 실행이나 BLE 전송이 보장된다는 뜻은 아닙니다.

Android lint 보고서는 `android/app/build/reports/lint-results-debug.xml`에 있습니다. 첫 단독 Gradle 실행은 셸에 Java 경로가 없어 실패했습니다. 프로젝트 `scripts/test.sh`는 Android Studio JBR을 선택해 전체 테스트를 통과했습니다.
