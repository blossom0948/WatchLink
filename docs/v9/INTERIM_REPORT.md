# WatchLink 중간 구현 보고서

**기준일** 2026-12-22
**기준선** `work/v8-research-implementation` 브랜치, HEAD `3cac43962bc1f9dee5e8f04edec604f2151b9234`
**범위** V9 M0–M3 중 일부와 V5 기능 ID 83개 현황

## 요약

기존 V8 기능과 V7 디자인을 유지한 작업 트리에서 BLE 전달 안정성, 연결 준비 확인, APNs relay 서버 일부, HealthKit 버전 전달을 보강했습니다. APNs provider는 서버 코드와 mock/crypto 테스트만 있습니다. Android·watchOS 앱이 relay에 연결되지 않아 Galaxy 알림의 원거리 전달은 아직 사용할 수 없습니다. Galaxy와 Apple Watch Series 7 실기기 테스트도 실행되지 않았습니다.

## V9 구현 기록

### M0 기준선과 회귀 보호

- V8 작업 트리가 `origin/main`에 없던 변경을 포함하는지 확인하고 기존 변경을 보존했습니다.
- BLE queue admission과 연결 서비스 부재 시 durable outbox 경로를 테스트 가능한 정책으로 분리했습니다.
- Health Connect 처리 결과를 `applied`, `deleted`, `deferred`, `skipped`, 권한 오류, malformed, 실패로 나눴습니다. 운동 경로 보존 때문에 보류된 기록을 성공 ACK로 취급하지 않습니다.
- 83개 V5 기능 행과 Android asset 일치 검사를 전체 테스트에 포함했습니다.

### M1 BLE ACK와 상태 표시

- Android와 watchOS에서 matching encrypted ping의 앱 ACK를 받은 뒤에만 연결을 `READY`로 표시합니다.
- outbox ACK는 실제 전송 시도와 만료 여부를 검사합니다. 지원하는 ACK 상태만 수락합니다.
- MTU 23·185, fragment timeout, 배터리 freshness를 자동 검사합니다. 실제 RF·callback 경쟁·재연결은 미검증입니다.

### M2 APNs relay 서버 일부

- per-device APNs 등록과 토큰 교체, pair revoke 정리를 추가했습니다.
- APNs token은 AES-256-GCM으로 암호화해 저장합니다. 별도 32-byte 저장 키가 필요하며, 이전 평문 DB는 키가 없으면 변환을 중단하고 보존합니다.
- HTTP/2, ES256 provider JWT, content-free background wake, SQLite retry queue와 capped exponential backoff를 구현했습니다.
- 만료 토큰 제거, token rotation 경쟁 조건, no-registration recovery, variable-length APNs token 처리를 테스트합니다.
- 같은 워치의 background wake는 collapse ID로 합쳐질 수 있도록 처리합니다. durable inbox에는 메시지 내용이 남아 있어야 하지만, 워치가 fetch하는 앱 경로는 아직 없습니다.
- APNs 200은 `apns-accepted`로만 기록합니다. 워치 수신·표시 완료로 해석하지 않습니다.

Apple은 APNs device token 길이를 고정하지 말라고 안내합니다. [WatchKit APNs token callback](https://developer.apple.com/documentation/watchkit/wkapplicationdelegate/didregisterforremotenotifications%28withdevicetoken%3A%29?changes=l_1&language=objc). Background 알림은 저우선순위이며 전달이 보장되지 않습니다. [Apple background push 안내](https://developer.apple.com/documentation/usernotifications/pushing-background-updates-to-your-app?changes=latest_major&language=_8).

### M3 건강 기록 버전 전달 일부

- HealthKit sample이 `HKMetadataKeySyncVersion`을 제공하면 payload에 전달하고 Health Connect `clientRecordVersion`에서 사용합니다.
- 원본이 버전 metadata를 제공하지 않을 때는 안정된 `1`을 사용합니다. 같은 UUID를 유지한 채 버전 metadata 없이 변경한 기록의 순서는 판별하지 못합니다.
- 수면 기록은 여전히 HealthKit category sample마다 한 stage로 저장됩니다. 밤 단위 병합, stage overlap·DST 처리, source member mapping과 삭제 후 재계산은 완료되지 않았습니다.
- Samsung Health에 실제 반영됐는지 실기기 확인은 하지 않았습니다.

## V5 기능 83개 상태

| 상태 | 개수 | 의미 |
|---|---:|---|
| `IMPLEMENTED_UNVERIFIED` | 21 | 관련 코드가 있고 자동 빌드가 가능하지만 실기기 성공은 확인하지 않음 |
| `PARTIAL` | 35 | 일부 경로만 이어지거나 제약·통합·검증이 남음 |
| `NOT_IMPLEMENTED` | 5 | 기능 코드 또는 제품 경로가 없음 |
| `NOT_TESTED` | 1 | 코드 상태보다 최종 표시 결과 검증이 남음 |
| `OS_BLOCKED` | 14 | 일반 앱의 공개 API, 하드웨어 또는 플랫폼 정책으로 지원 불가 |
| `RESEARCH` | 7 | 지원 가능한 구현 경로를 확정하지 못함 |

### 코드 경로가 있으나 미검증인 21개

`LINK01`, `LINK02`, `N01`, `N02`, `N04`, `N05`, `N07`, `N08`, `H01`, `H02`, `H03`, `H04`, `H07`, `H14`, `D01`, `D03`, `D04`, `D06`, `S01`, `P01`, `R05`.

### 부분 구현 35개

`LINK03`, `LINK04`, `LINK05`, `LINK07`, `LINK09`, `N03`, `N06`, `N09`, `N10`, `C01`, `C02`, `C03`, `C04`, `C05`, `C06`, `C07`, `H05`, `H06`, `H08`, `H09`, `H10`, `H11`, `D02`, `D05`, `D07`, `D09`, `D10`, `D11`, `D12`, `D13`, `S02`, `P02`, `P04`, `R01`, `R04`.

이 그룹에는 BLE 자동 전환, 원격 전화 제어, 건강 동기화, 워치페이스 가져오기, 원격 카메라, APK 업데이트 등이 있습니다. 코드가 있는 항목도 실제 워치·Galaxy 결과나 사용자 경험 전체 경로가 확인되지 않았습니다.

### 완전 미구현 5개

| ID | 기능 | 현재 상태 |
|---|---|---|
| `LINK06` | 원거리 인터넷 연동 | 서버 component는 있지만 앱 relay client와 end-to-end 경로가 없음 |
| `LINK08` | GPS 워치 인터넷 공유 | GPS 모델에 LTE가 없음. Wi-Fi 연결 가능 여부에 의존 |
| `N11` | 하루 종일 즉시 알림 | APNs와 watchOS 수신 경로가 앱에 연결되지 않음. Silent push도 전달 보장 불가 |
| `C09` | 두 앱 사이 실제 인터넷 통화 | VoIP session 구현 없음 |
| `R03` | App Store·TestFlight·Google Play 배포 | 서명, 심사, 배포 미완료 |

`H12` 삼성 헬스 최종 반영은 `NOT_TESTED`입니다. Health Connect 기록이 삼성 헬스 화면에 표시되는지는 Galaxy 실기기로 확인해야 합니다.

### OS 제한 14개

`LINK10`, `C08`, `C11`, `C12`, `D08`, `S04`, `S06`, `S07`, `S08`, `S09`, `S10`, `P07`, `P08`, `R02`.

Force-stop 후 무조건 재실행, SIM 음성 오디오를 일반 BLE로 Watch에 연결, GPS 모델에 LTE 추가, Apple 순정 Wallet·Find My·워치 설정 조작, Activation Lock 우회, 무료 Personal Team 장기 설치 등이 포함됩니다. Galaxy root나 Knox 변경은 하지 않습니다.

### 조사 단계 7개

`C10`, `H13`, `S03`, `S05`, `P03`, `P05`, `P06`.

외장 HFP bridge, Samsung Health SDK, 시스템 페이스 제어, 독립 활성화와 App Store 설치 가능성 등을 포함합니다. 제품 지원으로 주장할 근거가 아직 없습니다.

ID별 상세 제한과 근거는 [83개 기능표](../FEATURE_MATRIX.md)에서 확인할 수 있습니다.

## 자동 검증과 산출물

- `./scripts/test.sh` · PASS · Android JUnit 98개, Python 36개, Swift fixture 42개, watchOS·iOS generic build, lint 오류 0개·경고 66개
- `./scripts/test-relay-apns.sh` · PASS · AES-GCM, migration, ES256 JWT 관련 4개 테스트
- Android UI instrumentation · `NOT_RUN` · 실행 가능한 승인된 Android 기기·에뮬레이터 없음
- Galaxy와 Apple Watch Series 7 · `NOT_RUN`
- 실제 APNs 요청 · `NOT_RUN` · Apple push key, 서명된 Watch target, 앱 relay client와 HTTPS endpoint 없음
- APK · v0.7.6 debug, versionCode 17, 47,035,739 bytes
- SHA-256 · `a8ff5b71c111e76118212c81601e07c089282eff665cdac216418925421397f7`

이번 작업 트리는 미커밋 상태입니다. GitHub push, 공개 배포, 외부 서버 생성과 자격증명 사용은 하지 않았습니다. 디버그 APK에 APNs 앱 경로가 들어 있다고 볼 수 없습니다.

## 참고 문서

- [V9 구현 기록](IMPLEMENTATION_LOG.md)
- [테스트 증거](TEST_EVIDENCE.md)
- [relay 배포 및 제한](../RELAY_DEPLOYMENT.md)
- [전체 구현 상태](../STATE.md)
