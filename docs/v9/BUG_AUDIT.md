# V9 버그 감사

M0에서 다시 확인한 항목과 이후 확인이 필요한 항목을 분리합니다.

| ID | M0 판정 | 변경 또는 다음 조치 | 검증 상태 |
|---|---|---|---|
| BUG-01 | V8에 큐 포화 시 false 반환 경로가 이미 있음 | `GattQueueAdmissionPolicy`를 실제 `sendPlain()` 검사에 연결하고 경계 테스트 추가 | `UNIT_PASS` · 정책 경계 테스트 3개 · GATT 기기 `NOT_RUN` |
| BUG-02 | V8에 서비스 부재 시 `LinkRuntime.enqueue()` 경로가 있음 | `LinkSendRoutingPolicy`를 발송과 알림 브리지에서 공유하고 누락 서비스 경로 테스트 추가. 테스트는 라우팅만 검증하며 Android SQLite·Keystore 저장의 기기 런타임은 입증하지 않음 | `UNIT_PASS` · 라우팅 테스트 3개 · native durable outbox instrumentation `NOT_RUN` |
| BUG-03 | 재현 확인 | 문자열 접두사 성공 판정을 `HealthWriteOutcome` sealed type으로 교체. `deferred`, `skipped`, 권한·형식 오류를 성공 ACK로 보내지 않음 | `UNIT_PASS` · outcome 테스트 2개 · Health Connect 실기기 `NOT_RUN` |
| BUG-04 | 미수정 | 현재 각 HealthKit 수면 샘플을 개별 수면 기록으로 작성. 밤 단위 stage 병합, 삭제 재구성 테스트가 남음 | `OPEN` |
| BUG-05 | 부분 완화 | 기존 운동 경로가 있을 때 경로 없는 갱신은 유지 보류. 이제 `deferred` 결과로 회신되어 applied ACK가 되지 않음. 다른 세션 필드만 갱신하는 경로는 미구현 | `PARTIAL` |
| BUG-06 | M0에서 재검증하지 않음 | 통화 snapshot reconciliation, endpoint callback 결과, 다중 통화 테스트 확인 필요 | `NOT_RECHECKED` |
| BUG-07 | 부분 확인 | watchOS BLE phase와 UI 상태를 추가했지만, background BLE 제한은 그대로이며 APNs token callback/client/provider가 없어 fallback은 미구현 | `PARTIAL` · watchOS generic compile · physical/background `NOT_RUN` |
| BUG-08 | M0에서 재검증하지 않음 | MainActivity 분리는 기능·V7 디자인 회귀 방지 테스트를 세운 뒤 단계적으로 수행 | `NOT_RECHECKED` |
| BUG-09 | 수정 | `scripts/test.sh`에 `lintDebug`, schema JSON 문법 검사, Android UI test APK 컴파일 추가. fixture 검사는 기존 Python transport 테스트가 수행 | `UNIT_PASS` · lint 오류 0 · 경고 66개 |
| BUG-10 | M0에서 재검증하지 않음 | 사용자 지정 사진 미리보기의 파일 크기·decode bounds·저장 삭제 경로 확인 필요 | `NOT_RECHECKED` |
| BUG-11 | M0에서 재검증하지 않음 | 민감 권한 목록 및 사용 흐름 검토 필요 | `NOT_RECHECKED` |
| BUG-12 | M0에서 재검증하지 않음 | 런타임 사용 가능 여부와 개발 증거 UI 분리 필요 | `NOT_RECHECKED` |
| BUG-13 | 부분 진행 | SQLite relay에 authenticated APNs token `/v1/register`, rotation, revoke cleanup을 추가. Native clients, provider, token at-rest encryption, TLS 운영은 없음 | `PARTIAL` · Python tests 27 · real APNs `NOT_RUN` |
| BUG-14 | 미수정 | 기존 debug signing identity 유지. 정식 release key나 업그레이드 설치는 준비·검증하지 않음 | `BLOCKED_EXTERNAL` |

BUG-01과 BUG-02의 신규 unit test는 순수 정책 경계를 검사합니다. 실제 BLE queue callback, Android Keystore, SQLite 재시작은 테스트 기기에서 실행하지 않았습니다.

## M1 ACK hardening

기존 양쪽 durable outbox는 trusted peer identity와 message ID로 조회했지만, ACK를 받기 전에 실제 발송 시도가 있었는지 확인하지 않았습니다. Android는 outbox row가 없어도 ACK를 `PEER_RECEIVED` ticket으로 보고할 수 있었습니다. Android와 Swift에 시도 시각·원본 TTL 정책을 적용했고 Android는 outbox row 삭제가 성공한 경우에만 ticket을 갱신합니다. Kotlin unit과 Swift smoke가 경계 조건을 검사합니다. GATT indication과 actual Watch receipt의 순서는 기기에서 `NOT_RUN`입니다.

2026-12-22 추가 점검에서 `app_ack_v1` ACK payload status를 `received`/`duplicate`로 제한하고, 상태 밖 값은 양쪽에서 무시하도록 했습니다. capability 없는 legacy peer의 status 없는 ACK는 기존 동작을 유지합니다. Android와 watchOS에 typed transport phase를 두어 광고/검색, radio connect, service discovery, SAS, authentication 및 peer receipt가 localized status 문자열 하나로 합쳐지지 않도록 했습니다. 암호화 ping의 matching peer ACK가 있어야 `READY`가 됩니다. 테스트는 enum/status contract와 컴파일을 검증할 뿐 BLE callback 순서 자체를 실행하지 않으므로 `NOT_RUN`입니다.
