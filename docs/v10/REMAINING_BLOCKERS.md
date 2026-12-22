# V10 남은 blocker와 부분 구현

83개 상태의 단일 기준은 [`../FEATURE_MATRIX.md`](../FEATURE_MATRIX.md)이며, 전체 분류는 `IMPLEMENTATION_UNVERIFIED` 21개, `PARTIAL` 38개, `OS_BLOCKED` 14개, `RESEARCH` 7개, `NOT_IMPLEMENTED` 2개, `NOT_TESTED` 1개다. 상태는 코드 존재와 실제 기기 증명을 합산하지 않는다.

## 1. 코딩 또는 통합이 남은 항목

- **C09 별도 앱 간 VoIP** — 독립적인 양방향 미디어 호출은 아직 구현하지 않았다. 임시 오디오나 fake 성공은 넣지 않았다. CallKit/Telecom lifecycle, 실제 Watch mic/speaker 권한, 지원되는 watchOS media transport와 secure media 구현이 한 경로로 연결되어야 한다.
- **N03 원거리 알림 첨부** — NotificationListener에서 안전하게 얻을 수 있는 이미지의 BLE 축소 전송은 있다. 원거리 relay용 별도 첨부 fetch, 512 px/64 KiB 한도, TTL·캐시 삭제 경로는 구현되지 않았다.
- **LINK06/07 실제 서버 통합 범위** — Android JVM `RelayHttpClient`는 loopback에서 실제 `relay/durable_server.py`와 HTTP round trip, inbox, ACK, revoke까지 통과했다. ciphertext는 synthetic opaque bytes이므로 paired `SecurePairing`/Android Keystore 암복호화와 watchOS native client의 cross-language test는 아니다. Hosted TLS와 실제 radio 전환은 없다.
- **N06 dictation, D07 camera preview, D12 Watch complication** — 코드 일부와 앱 자체 동작이 있으나 V10의 실제 제품 완료 기준을 충족하지 않는다. 키보드/받아쓰기는 watchOS 조건부이고, D07의 원격 미리보기와 WatchKit complication은 완성되지 않았다.
- **나머지 PARTIAL 항목** — LINK03–05, LINK08–09, N09–11, C01–07, H05–06/H08–11, D02/D05/D09–13, S02, P02, R01/R04 등은 matrix 각 행에 빠진 코드 경로 또는 확인 조건을 적었다. 실기기 동작을 단위 테스트로 대신하지 않았다.
- **R03 공식 배포 준비** — 스토어용 signing/archive, privacy 검토, Play/App Store 제출 package는 준비되지 않았다. Debug APK 빌드는 배포 산출물이 아니다.

## 2. 자격 증명·배포·실물 대기

- **Relay credential 발급과 server trust onboarding** — Galaxy에서 Watch로 URL, pair/device ID, Watch용 bearer token을 SAS 승인 암호화 BLE로 넘기는 기능은 있다. token 생성은 `scripts/provision-relay-pair.py`의 운영자 로컬 작업이다. 정식 server trust/credential enrollment endpoint는 만들지 않았다.
- **Public relay** — Python durable relay는 테스트/loopback 용도다. domain, valid CA TLS, secret injection, backup/restore, rate controls, retention, monitoring이 필요한 공개 운영은 하지 않았다.
- **실제 APNs** — Watch Push entitlement가 든 signing profile, Team/Key/Topic과 `.p8` server secret, Apple APNs 응답이 없다. 실기기 token callback·APNs acceptance·잠금 상태 알림은 `NOT_RUN`이다.
- **Galaxy + Series 7 현장 검증** — 실물 앱 설치 상태에서 hotspot, Watch Wi‑Fi 가입, BLE ↔ relay 전환, APNs, 알림 액션, HealthKit/Health Connect 및 Samsung Health 결과를 함께 시험하지 않았다. Android UI instrumentation은 authorized Android target이 없어 실행되지 않았다.
- **서명 및 배포** — 개인 signing identity, 앱스토어 계정 절차, public GitHub release 및 relay deployment는 실행하지 않았다. 사용자 signing secrets와 외부 서비스 생성은 하지 않았다.

## 3. OS 또는 하드웨어 경계

- **즉시·종일 백그라운드 전달** — Android force-stop, watchOS suspension, 저전력 상태와 APNs 정책을 일반 앱이 우회할 수 없다. relay 저장은 durable하지만 polling/push latency·100% 전달은 보장하지 않는다.
- **GPS Series 7 cellular** — GPS 모델에는 LTE 모뎀이 없다. Galaxy의 mobile data를 hotspot으로 공유하고 Watch가 Wi‑Fi에 가입하면 인터넷 경로가 생길 수 있다. Galaxy SIM 통화를 Watch 오디오로 가져오는 기능과는 별개다.
- **Galaxy SIM 통화 오디오** — 공개 일반 앱의 BLE GATT로 셀룰러 통화 audio를 Watch mic/speaker에 연결하는 지원 경로는 없다. C08은 제한으로 남고, WatchLink 자체 VoIP(C09)는 별도 미구현 기능이다.
- **원본 앱 알림 identity** — WatchLink는 자체 앱 identity로만 generic Watch notification을 표시할 수 있다. Galaxy 원본 앱의 Apple Notification Center mirroring identity/아이콘을 위조하지 않는다.
- **Apple 시스템 소유 기능** — watchOS의 일반 앱 권한에서 system face/brightness/AOD/Focus/Wi‑Fi/Wallet/Find My/OS update, 앱 강제 설치를 대신 제어하지 않는다. 해당 ID는 matrix에 Apple 공식 경로 또는 OS 제한으로 남아 있다.

## 4. 추가 연구가 필요한 항목

- **C10 외장 HFP bridge** — Galaxy와 외장 Bluetooth HFP 역할 및 Watch와의 왕복 오디오를 실제 장치로 증명해야 한다. 장치명이나 광고만으로 기능으로 승격하지 않는다.
- **H13 Samsung Health Data SDK** — 공식 partner 승인, 현행 쓰기 지원 타입과 정책을 확인해야 한다. 승인 전 공개 Health Connect 경로를 유지하고 제한 우회는 하지 않는다.
- **P03/P05/P06 Watch 초기 활성화** — Series 7 및 owner-authenticated 상태에서 PC/Galaxy 단독 활성화, App Store·재부팅까지 재현된 공식 지원 경로가 없다. USB enumeration은 활성화 증거가 아니다.
- **S03/S05 시스템 설정 및 face 제어** — 외부 upstream 주장만으로 공개 API를 추정하지 않는다. 모델·watchOS별 공식 문서와 read/write readback이 확인되기 전 `RESEARCH`다.
- **근거** — V10의 공식 API·하드웨어 주장은 V10 문서 §13과 각 feature row에 적힌 출처/제약을 따른다. 조사 결과만으로 `IMPLEMENTED` 상태를 부여하지 않는다.
