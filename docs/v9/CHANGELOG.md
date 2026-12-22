# V9 변경 기록

## 2026-12-22 · M0

- V8 작업 트리와 fetch된 GitHub main을 비교했습니다. 브랜치 HEAD는 origin/main과 같고 V8 구현은 uncommitted 상태임을 기록했습니다.
- BLE queue capacity 조건과 서비스 부재의 durable send route에 단위 테스트를 추가했습니다.
- Health Connect 결과를 typed outcome으로 바꾸어 route preservation deferral이 applied ACK가 되지 않도록 했습니다.
- Android lint와 protocol fixture 검사, Compose home UI instrumentation compile을 `scripts/test.sh`에 넣었습니다.
- V7 visual system 코드는 수정하지 않았고 실기기 동작은 검증하지 않았습니다.

## 2026-12-22 · M1

- Android와 watchOS outbox ACK는 시도된 비만료 메시지에만 적용됩니다.
- Android가 알 수 없는 ACK ID를 peer-received ticket으로 보고하지 않도록 변경했습니다.
- Kotlin과 Swift 테스트에 attempt 및 expiry 경계 검사를 추가했습니다.
- ACK status를 `received`/`duplicate`로 제한하고, matching encrypted ping receipt 뒤 `READY`가 되도록 양쪽 연결 코드를 보강했습니다.
- Android와 watchOS transport phase 및 Bluetooth permission/radio/retry 상태를 추가했습니다. BLE 실기기 수용은 `NOT_RUN`입니다.
- Android/Swift wire checks에 MTU 23/185, partial fragment timeout, legacy status-less ACK, and matching readiness receipt tests를 추가했습니다.
- 전체 자동 검사는 Android JUnit 96개, Swift wire smoke, Python 24개, lint 0 errors로 통과했습니다.
- Android와 watchOS 화면이 BLE phase별 상태를 나타내고, `READY`는 matching 앱 ACK 이후에만 데이터 연결로 보입니다.
- 배터리 UI가 15분 이상 된 샘플과 미래 시각을 최신 상태처럼 표시하지 않도록 freshness policy와 테스트를 추가했습니다.
- 후속 전체 자동 검사에서 Android JUnit 98개, Swift wire smoke, Python 24개, lint 오류 0개로 통과했습니다. 갤럭시와 Series 7 실기기 수용은 계속 `NOT_RUN`입니다.

## 2026-12-22 · M2 relay registration slice

- Local relay에 authenticated `POST /v1/register`를 추가해 per-device APNs token 등록과 교체를 지원합니다. pair revoke에서 token row도 지웁니다.
- APNs token은 외부 32-byte key를 사용해 AES-256-GCM으로 봉인하며, AAD가 pair/device/topic/environment에 바인딩됩니다. key가 없으면 저장과 plaintext DB migration을 거부합니다.
- HTTP/2 APNs provider와 ES256 provider JWT signing, content-free background wake, invalid token cleanup을 추가했습니다. transient failure는 SQLite job으로 보존되고 capped exponential backoff를 적용합니다. token 등록 뒤 기존 queued envelopes의 wake도 재예약합니다.
- Python unit suite 36개와 generated key 기반 AES-GCM/ES256/migration test 4개가 통과했습니다. APNs endpoint에는 실제 요청을 보내지 않았습니다.
- APNs 토큰 길이 검증은 특정 byte 수를 가정하지 않고 hex byte 형식과 request-safe upper bound만 적용합니다.
- 전체 `./scripts/test.sh`도 PASS했습니다. Android 98개, Python 36개, Swift 42 fixture, generic watchOS/iOS build가 통과했고 lint 오류는 0개입니다. Galaxy/Watch와 실제 APNs 수신은 `NOT_RUN`입니다.
