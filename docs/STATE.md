# 구현 상태

## V9 M0–M3 부분 진행

2026-12-22에 `origin/main`과 V8 작업 트리를 비교했습니다. 작업 HEAD는 원격 main `3cac43962bc1f9dee5e8f04edec604f2151b9234`와 같고 V8 코드는 로컬 미커밋 변경으로 남아 있어 그대로 보존했습니다.

- M0에서 BLE queue admission, 서비스 부재 시 durable outbox dispatch, Health Connect typed outcome을 unit test 대상으로 만들었습니다. Health Connect 문구 접두사에 기대던 ACK 성공 판정을 제거했습니다.
- M1 transport hardening에서 Android와 watchOS 모두 실제 전송 시도 뒤이며 TTL 안에 있는 해당 peer의 outbox item만 ACK로 제거하도록 했습니다. Android는 무효 ACK를 delivery ticket에 반영하지 않습니다.
- M1 phase model과 encrypted ping receipt를 추가했습니다. matching `received`/`duplicate` ACK가 도착하기 전에는 `READY`로 보이지 않으며, Android·watchOS의 BLE callback 통합은 실기기에서 아직 검증되지 않았습니다.
- 앱 양쪽에서 연결 phase별 문구를 표시하고, Android에서 matching ACK 뒤 `READY`인 경우만 데이터 연결됨으로 보입니다. 배터리 샘플은 15분 freshness 정책을 적용합니다.
- 최신 전체 자동 검사는 Android unit 98개, Python 36개, Swift wire smoke 및 Android/Apple generic build PASS입니다. APNs AES-GCM/JWT 보조 suite 4개도 별도 실행해 통과했습니다. Compose UI test는 APK compile만 됐고 runtime은 `NOT_RUN`입니다.
- Android lint와 protocol fixture/schema check를 `scripts/test.sh`에 포함하고 Compose 홈 UI instrumentation test APK를 컴파일합니다. UI 테스트 실행, Galaxy/Series 7 BLE 및 센서 테스트는 `NOT_RUN`입니다.
- V7 grouped glass·Watch artwork 디자인은 유지했습니다. `WatchLinkVisualSystem.kt`의 battery ring에는 stale sample 처리만 추가했고 연결 문구 변경은 기존 컴포넌트 안에서 처리했습니다.

## V9 M2 상태 · 로컬 push-token 등록 조각

relay에 인증된 per-device APNs token 등록·교체와 pair revoke 삭제를 추가했습니다. AES-256-GCM at-rest encryption, APNs HTTP/2 + ES256 provider, content-free background wake, durable retry/backoff, invalid token 정리와 등록 뒤 대기 envelope wake 재개를 구현했습니다. variable-length opaque APNs token도 허용합니다. Python unit 36개와 AES/JWT/migration 보조 test 4개가 통과했습니다.

watch token callback, Android/watchOS relay client, pair enrollment UX와 HTTPS 운영 서버는 없습니다. 실제 APNs 자격증명과 endpoint가 없어 Apple에 네트워크 전송하지 않았습니다. Silent background push는 OS가 지연 또는 생략할 수 있고 APNs accepted 상태는 Watch fetch/display 증거가 아닙니다. 따라서 이 구현으로 Galaxy 알림이 Watch에 전달된다고 볼 수 없습니다.

최신 빌드와 검사 근거는 [TEST_RESULTS.md](TEST_RESULTS.md), V9 구현 로그는 [docs/v9/IMPLEMENTATION_LOG.md](v9/IMPLEMENTATION_LOG.md)에 있습니다. M1은 아직 실기기 수용 기준을 통과하지 않았습니다.

## V9 M3 · 안정적인 건강 버전 일부

HealthKit source metadata에 `HKMetadataKeySyncVersion`이 있으면 BLE payload와 Health Connect `clientRecordVersion`에 그대로 전달합니다. 재시도 때문에 버전이 새로 올라가는 일을 막고 metadata가 없는 레코드는 안정적으로 1을 사용합니다. 같은 UUID가 metadata 없이 수정된 경우 그 수정 순서는 구분하지 못합니다. 수면은 아직 샘플 하나당 stage 하나인 기록이며 밤 단위 session 병합과 원본 member mapping은 남아 있습니다. Swift smoke와 generic watchOS build는 PASS, 실기기 HealthKit·Health Connect·Samsung Health 결과는 `NOT_RUN`입니다.

## V8 로컬 구현 진행

2026-12-21, `work/v8-research-implementation` 브랜치에서 V5 83개 항목과 V7 UI를 보존한 채 추가 구현했습니다. 이 내용은 공개 `v0.7.6` 배포를 변경하지 않습니다.

- Android와 watchOS에 암호화된 bounded durable outbox, retry/backoff, peer receipt 단계, 앱-level delivery event를 연결했습니다. BLE ATT write, 상대 앱 ID receipt, 원본 기능 결과는 별도 상태입니다. 레거시 피어 capability가 없으면 새 타입을 보내지 않습니다.
- Android 알림은 allowlist/민감/ongoing/service 필터 적용 뒤 최신 40개를 선택하고, 불투명 mirror ID로만 제거합니다. reply/snooze/dismiss/read-request는 원본 알림·허용 목록·PendingIntent 소유를 다시 확인합니다. `MARK_AS_READ` 의미 액션만 요청 가능하며 원본 앱의 실제 읽음 상태는 확인하지 않습니다.
- 알림 payload는 `EXTRA_PICTURE`, picture `Icon`, 큰 아이콘을 256px / 3 KB JPEG 이내로 변환하고, 텍스트가 비어 있을 때 MessagingStyle 최근 3개 항목을 합칩니다. 사용자가 고르지 않은 알림 앱, 임의 URI, 원본 앱 저장소는 접근하지 않습니다.
- Galaxy Android SAF에서 고른 `.watchface` 파일(최대 10 MB)을 SHA-256으로 검증하고, 3 KB 순차 조각으로 암호화 BLE 전송합니다. Watch가 정확한 크기와 해시를 확인한 뒤 사용자 확인을 받아 ClockKit import API를 호출합니다. 성공은 Apple callback으로만 보고하며 활성 페이스 변경·목록 API를 주장하지 않습니다.
- `relay/durable_server.py`는 loopback-only SQLite opaque queue, TTL/capacity, token hash, peer-scoped cursor/ack/revoke와 fake wake provider 테스트를 제공합니다. **Android/watchOS HTTP client, APNs provider, public TLS deployment은 아직 통합하지 않았습니다.** Apple credentials와 사용 승인도 없습니다.
- 최신 자동 검증은 `./scripts/test.sh`입니다. Android unit tests와 APK, generic watchOS build, iOS test-peer build, Swift pairing/wire smoke(42 fixtures), Python transport/relay tests가 통과했습니다. 실제 Galaxy/Series 7은 붙어 있지 않아 전 항목 DEVICE_PASS는 없습니다.

2026-12-21 기준으로 정리했습니다. `확인됨`은 현재 Mac에서 실행한 빌드나 테스트 결과입니다. `미검증` 기능은 소스가 컴파일되더라도 실제 장치에서 성공했다고 판단하지 않습니다.

## V5 마스터 구현 작업

V5의 원문 83개 ID를 [FEATURE_MATRIX.md](FEATURE_MATRIX.md)에 모두 기록했습니다. 완료한 코드와 문서는 공개 `main`의 `68f92fc` 커밋에 반영했고 Android APK와 source ZIP을 [v0.7.6 Release](https://github.com/blossom0948/WatchLink/releases/tag/v0.7.6)에 게시했습니다.

- 통화 동반 기기 판정은 아무 association이나 인정하던 코드에서 현재 BLE peer 주소가 등록 주소와 일치해야 하는 방식으로 바꿨습니다. 전체 association을 한 번에 삭제하던 버튼도 제거했습니다. 6자리 SAS로 인증된 현재 BLE peer 주소만 Android Companion Device filter에 넣어 시스템 동의 화면을 엽니다. Apple Watch가 해당 주소로 discovery될지 실기기 재현은 남아 있으며 등록 주소가 정확히 일치하지 않으면 통화 조작은 비활성입니다.
- 워치 발신은 워치 확인 대화상자와 Android 긴급 번호 확인을 거쳐 `ACTION_DIAL`로 넘깁니다. WatchLink가 자동 발신하지 않습니다. 전화번호 문자열의 `*`/`#` 서비스 코드는 차단합니다.
- Android 14 이상에서 Telecom이 제공한 현재 오디오 endpoint를 앱과 워치에 표시하고, 제공된 endpoint ID에 한해서 변경 요청을 보냅니다.
- 원본 알림의 자유 입력 텍스트 `RemoteInput`이 확인된 경우만 일반 텍스트 답장을 표시합니다. 데이터 전용 입력은 답장 가능으로 표시하지 않습니다.
- CameraX에 워치 원격 0/3/10초 셔터 타이머와 전면·후면 선택을 추가했습니다. 카메라 화면이 foreground에 없거나 렌즈가 없으면 실패 응답을 보냅니다.
- 미디어 제목·아티스트·앨범·재생 상태·제한된 크기의 앨범 이미지·음악 볼륨을 WatchLink 화면에 연결했습니다. Android 활성 미디어 세션과 알림 접근 권한에 의존합니다.
- WatchLink 자체 워치 타이머를 추가했습니다. 권한이 허용되면 UserNotifications 알림으로 완료를 알립니다. Apple 기본 Clock과 Galaxy 기본 알람은 변경하지 않고, 별도 사용자 확인형 Galaxy Clock 타이머 handoff를 제공합니다.
- Android system battery broadcast에서 Galaxy 배터리와 완충 상태를 수집해 암호화 BLE로 Watch에 공유합니다. WatchLink 알림 권한이 있으면 Galaxy 저전력과 완충 알림을 예약하며, 임계값 설정과 실기기 동작 확인은 남아 있습니다.
- Watch-only 앱 bundle 설정, watchOS `bluetooth-central` background mode, CoreBluetooth state restoration 및 재연결 경로를 확인했고 실제 watchOS 기기 대상으로 컴파일했습니다. Watch UDID가 없어 서명·설치·Galaxy와의 실기기 연결은 못 했습니다.
- Android GATT 연결이 끊길 때 광고가 멈춘 채 남을 수 있는 경로를 보강했습니다. Galaxy service는 stale recovery를 막고 BLE 광고를 다시 시작하며, 일시 실패에는 대기 시간을 늘려 제한 재시도합니다. Watch는 신뢰 확인 뒤 저장한 peripheral과 CoreBluetooth restoration으로 재연결을 시도합니다.

H03 실제 workout session, H06 경로 opt-in, N07 Galaxy 원본 알림 지우기, N04 수동 알림 새로고침을 추가했습니다. HealthKit 운동은 사용자가 워치에서 시작·종료하고, 실시간 심박은 활성 BLE가 있을 때 최대 5초 간격으로만 Galaxy 화면에 표시합니다. H06 경로는 선택한 7일 또는 30일 수동 동기화에서 최대 64개 점을 보냅니다. Health Connect `WRITE_EXERCISE_ROUTE` 권한은 별도이며 자동 동기화에는 경로를 넣지 않습니다. H14는 7일 기본·최대 30일 수동 기록 동기화, 기간별 HealthKit anchor와 30일 로컬 CSV 내보내기를 제공합니다. Android 로컬 데이터 삭제에 route-preservation ID 기록도 포함합니다.

`./scripts/test.sh` 결과와 기기 부재는 [TEST_RESULTS.md](TEST_RESULTS.md)에 있습니다. 현재 로컬 APK와 Watch target은 v0.7.6 · versionCode/build 17이며 최신 공개 APK도 v0.7.6입니다. 전화 발신 또는 기기 reset은 하지 않았습니다. watchOS 결과는 generic simulator compile뿐이며 운동 센서 및 BLE 런타임은 미검증입니다.

## V7 Android 디자인 반영

V5의 83개 기능 ID와 구현 기준은 그대로 두고 Android 앱의 기존 V6 시각 계획만 V7 기준으로 교체했습니다. 홈을 기기 중심으로 재구성했고, 41 mm Series 7 스타라이트 외형과 WatchLink 자체 디지털 페이스 미리보기, 연결 상태, 최근 워치 배터리 ring, 실제 feature routes를 연결했습니다. 설정에는 시스템/라이트/다크 선택을 추가했습니다.

- EchoPods의 실제 Compose 동작을 참고하되 GPL-3.0-or-later 소스는 복사하지 않았습니다. WatchLink 고유 Compose 컴포넌트와 Apache-2.0 Backdrop 2.0.1을 사용합니다.
- 사용자가 고른 내부 이름과 사진 미리보기는 trusted pairing public key에서 만든 로컬 해시로 기기별 격리합니다. Android Photo Picker에서 사용자가 선택한 사진만 app-private에 re-encode해 저장하고 crop/삭제할 수 있습니다.
- `WKInterfaceDevice` public fields는 실제 워치 텔레메트리로 분리했습니다. 41 mm 크기에서 세대나 마감을 추정하지 않습니다. Series 7/41 mm/Starlight는 미리보기 선택값이며 GPS/cellular 값은 화면 크기로 판단하지 않습니다.
- Apple 기본 페이스의 활성 사진/설정을 읽거나 교체하지 않습니다. 앱 화면에는 WatchLink 자체 preview 또는 마지막으로 직접 선택한 사진만 보입니다.
- compileSdk는 Backdrop 2.0.1이 요구하는 37로 올렸고 targetSdk 36과 minSdk 31은 유지했습니다. 현재 APK는 0.7.6 · versionCode 17이며 public release asset과 일치합니다.
- 에뮬레이터 화면은 layout 확인에만 사용했습니다. Galaxy와 Series 7 실기기는 연결되지 않아 BLE, 표시 비율, 절전 성능을 검증하지 않았습니다. 시각 검토와 남은 항목은 [DESIGN.md](DESIGN.md), [UI_REVIEW.md](UI_REVIEW.md)에 있습니다.

## 기능 상태

| 기능 | 구현 | 확인 수준 |
|---|---:|---|
| 앱 BLE 서비스 검색, GATT 연결, indication 수신 | 예 | Android 광고 서비스와 양쪽 코드 빌드 확인. 워치 연결 미검증 |
| 공개 앱 버전 | 예 | v0.7.6 · versionCode 17 |
| V5 개발 앱 버전 | 예 | v0.7.6 · versionCode 17 · 공개 APK는 같은 debug 서명으로 게시 |
| iPhone CoreBluetooth 테스트 피어 | 예 | iPhone 13 mini 실기기에 Personal Team 서명으로 설치·실행, 내 시계/알림/진단 탭과 화면 켜짐 설정 확인. Galaxy radio test 미실행 |
| 최대 8 KiB 메시지 프레이밍, 만료, 중복 억제 | 예 | Kotlin/Swift 시험. 수신 message ID와 만료 시각을 저장해 앱 재시작 뒤에도 TTL 안의 재전송을 무시 |
| 6자리 연결 확인과 암호화 | 예 | Kotlin 및 Swift 도출 키 벡터 일치. 기기 키 저장소 동작은 미검증 |
| 워치 배터리 수신 | 예 | 워치 하드웨어 미검증 |
| 양방향 기기 찾기 | 예 | Galaxy는 워치 햅틱 요청, 워치는 Galaxy 알림음 요청. OEM·실제 워치 결과 미검증 |
| 선택 앱 알림과 삭제 전달 | 예 | 앱 검색·아이콘 표시·민감 앱 제외를 구현. Android 실알림과 워치 전달 미검증 |
| 알림 이미지 및 메시지 미리보기 | 예 | Public picture Bitmap/Icon, large icon, and bounded MessagingStyle fallback are encoded at ≤256 px and ≤3,000 JPEG bytes. Physical notification payloads remain unverified. |
| RemoteInput 답장, 알림 미루기 | 예 | 원본 action 실행 및 알림 미루기 구현. WatchLink 자체 RemoteInput 테스트 알림 추가. 실기기 답장 미검증 |
| 빠른 답장 문구 편집 | 예 | Galaxy에서 최대 3개 문구(각 24자)를 편집해 저장하고 워치와 동기화. 사용자 편집 실기기 확인 전 |
| Android 통화 상태와 버튼 요청 | 예 | Galaxy에 현재 통화 상태와 앱 내 수락·거절·종료 버튼 추가. Companion 권한과 실제 SIM 통화 미검증 |
| Galaxy 통화 오디오 경로 표시 | 예 | Android Telecom endpoint 또는 구형 audio state를 앱과 워치에 전달. 경로 라벨만 표시하며 음성은 전달하지 않음. 실제 통화 route 미검증 |
| 워치 충전 상태와 배터리 부족 알림 | 예 | 충전 중이면 상태를 표시하고 15% 이하에서 Galaxy 로컬 알림. 22% 이상 또는 충전 시 다시 알림 가능. 실기기 배터리 이벤트 미검증 |
| HealthKit 증분 변경·삭제와 Health Connect ACK 기반 저장 | 예 | 양쪽 앱 빌드. 실제 HealthKit 기록과 Samsung Health UI는 미검증 |
| HealthKit 걸음·심박·걷기·달리기 거리·자전거 거리·활동 칼로리·SpO₂·수면·운동·안정 시 심박·VO₂ max 전송 | 예 | 10개 HealthKit 항목을 9개 Health Connect record class로 전송. 변경 시 `clientRecordVersion` 증가 코드 작성. 실제 센서 데이터와 권한은 미검증 |
| Health Connect 오늘 기록과 최근 30일 VO₂ max 읽기 | 예 | 9종류 권한별 조회 코드 작성. provider 데이터는 미검증 |
| 다음 7일 캘린더 제목·시간 공유 | 예 | Android 권한 요청, 일정 조회, BLE snapshot, 워치 목록 및 ACK 코드 빌드. 실기기 미검증 |
| 도시 검색과 현재 날씨 공유 | 예 | Open-Meteo 요청, 저장 도시 갱신, BLE snapshot, 워치 화면 및 ACK 빌드. 네트워크 실기기 미검증 |
| 직접 고른 연락처 공유와 Galaxy 발신 확인 | 예 | Android 선택기, 최대 20명 로컬 저장, BLE 목록, 워치 발신 요청 빌드. 실기기 미검증 |
| WatchLink CameraX 원격 셔터 | 예 | CAMERA 권한, foreground preview, MediaStore 저장, foreground 전용 암호화 워치 명령 및 응답 빌드. Galaxy 카메라 하드웨어 미검증 |
| 알림 내용 가리기 설정 동기화 | 예 | protocol fixture와 양쪽 빌드. 실제 기기 ACK 미검증 |
| V7 Android 기기 중심 화면 | 예 | EchoPods-informed grouped rows, Backdrop glass controls, WatchLink media slider, theme and face preview. 에뮬레이터 홈 캡처 확인. 실기기 UX 미검증 |
| 개인정보 제외 진단 내보내기 | 예 | SAF 문서 저장으로 OS·권한·연결 요약을 저장. 알림 본문·연락처·건강 기록·키 제외 |
| Watch 앱 빠른 답장 | 예 | Galaxy에서 편집 가능한 최대 3개 문구. 원본 알림 RemoteInput action 필요 |
| Android 앱 안 업데이트 흐름 | 예 | 공개 `blossom0948/WatchLink` Release 검색, APK 다운로드 및 서명/version 검사, PackageInstaller handoff. Galaxy installer 화면은 미검증 |
| 외장 USB 진단 | 예 | 설정에서 USB Host 지원, vendor/product ID, interface count를 읽기 전용으로 검색. dongle firmware 및 Apple Watch 설정은 실행하지 않음 |
| 음악 세션 제어와 Galaxy 찾기 소리 | 예 | 에뮬레이터 UI 실행. Android 앱별 미디어 동작 미검증 |
| APNs provider와 durable retry | 부분 | server 코드와 mock/crypto tests가 있음. native token callback/client, credential, TLS deployment 및 real device path는 미연결 |
| BLE/relay 전달 전환 | 아니요 | real relay는 APNs 자격 증명과 공개 TLS 서버가 없어 앱에 연결하지 않음. 테스트 전송기만 존재 |
| 앱 재시작을 넘는 BLE 명령 중복 억제 | 예 | Android SharedPreferences와 watchOS UserDefaults에 ID/만료 시각만 저장. 16,384개 상한. 실기기 강제 종료·재부팅 동작은 미검증 |
| iPhone 없이 워치 최초 활성화 | 아니요 | WatchLink가 초기 설정을 처리하지 않음 |
| Samsung Camera 앱 원격 셔터 | 아니요 | 워치 셔터는 WatchLink CameraX 화면에 연결됨. Samsung Camera 앱 연동은 미구현 |
| 통화 음성의 워치 마이크·스피커 라우팅 | 아니요 | WatchLink GATT가 Galaxy SIM HFP 오디오 장치가 아니며 지원되는 연결 경로가 없음 |

## 백그라운드 BLE

watchOS 앱은 `UIBackgroundModes`의 `bluetooth-central`, CoreBluetooth 상태 복원, SwiftUI `bluetoothAlert` background task를 사용합니다. Apple 문서상 background scan과 timely Bluetooth alert가 rolling 24시간 예산을 공유하며 합산 5회까지만 사용할 수 있습니다. 실행 시점도 watchOS가 제한하므로 전체 알림을 실시간으로 계속 전달한다고 보장할 수 없습니다. 장시간 전달률과 앱 종료 후 복원은 실제 워치와 Galaxy에서 확인해야 합니다.

Android는 `connectedDevice` 타입의 foreground service를 표시합니다. 사용자가 시스템 설정에서 앱을 강제 종료하거나 Bluetooth를 끄거나 Samsung 절전 정책이 실행되면 연결이 중단될 수 있습니다.

## 알려진 제약

- 신규 워치의 공식 설정은 Apple iPhone을 요구합니다.
- 워치와 Android의 실제 기기 연결은 아직 단 한 번도 실행되지 않았습니다.
- 새 iPhone test peer는 실제 Galaxy peripheral과 WatchLink app protocol을 확인하기 위한 선택 개발 도구입니다. Galaxy 제품 사용에는 필요하지 않습니다. iPhone 13 mini의 기본 Apple Watch 앱은 직접 확인했지만 워치가 페어링되지 않아 최초 설정 화면만 볼 수 있었습니다.
- `relay/server.py`는 loopback 전용 in-memory test stub입니다. APNs/FCM, TLS, authentication, Android/iPhone production integration이 없습니다.
- `simulator/transport_lab.py`는 deterministic fake time과 packet model을 쓰는 unit harness입니다. RF, Android process lifecycle, watchOS scheduling을 재현하지 않습니다.
- 공개 저장소 조사와 license 상태는 `docs/UPSTREAM_AUDIT.md`에 기록했습니다. upstream 코드는 복사하지 않았습니다.
- HealthKit 증분 동기화는 기본 수동이며 사용자가 켜면 observer background delivery도 요청합니다. 사용자는 7일 기본 또는 30일 기록 범위를 고를 수 있고 기간마다 HealthKit anchor가 분리됩니다. 유형별 최대 500개 변경과 최대 8개 BLE 메시지를 처리하고, ACK가 없으면 anchor를 보존합니다.
- Health Connect 대시보드는 오늘 걸음·심박·거리·활동 칼로리·혈중 산소·수면·운동을 권한별로 표시합니다.
- 수면 category sample 하나가 Health Connect session/stage 하나로 저장됩니다. 밤 단위 수면 세션 병합은 아직 하지 않습니다. 운동 경로도 전송하지 않습니다.
- HealthKit HRV SDNN은 Health Connect RMSSD와 같은 지표로 취급하지 않아 전송하지 않습니다. ECG waveform은 Health Connect 대응 record가 없어 보내지 않습니다.
- 앱을 다시 연결했을 때 기존 알림은 최신 40개까지만 다시 보냅니다.
- 알림 이미지는 Android 알림이 picture extra를 제공하고 개인정보 가리기가 꺼져 있을 때만 선택적으로 보냅니다. 긴 변 길이를 최대 256 px로 낮추고 압축 결과가 3,000 byte를 넘으면 이미지를 생략합니다.
- 충전 중이 아니면서 배터리가 15% 이하일 때 Galaxy의 로컬 배터리 알림을 표시합니다. 반복 알림은 충전 또는 22% 이상 충전 뒤 다시 활성화됩니다. Android 알림 권한이 꺼져 있으면 표시할 수 없습니다.
- Android 통화 오디오 경로 표시는 Galaxy endpoint 종류를 관측하는 용도입니다. WatchLink GATT는 SIM 통화 음성을 전달하지 않습니다.
- 쓰기 권한을 허용해도 Samsung Health 화면에 표시되는 것은 별도 확인이 필요합니다.
- 통화 제어는 Companion Device 등록과 Android 권한에 따라 사용할 수 없을 수 있습니다.
- Galaxy 통화 음성은 Galaxy의 현재 오디오 출력으로 유지합니다.
- 알림은 기본적으로 한 앱도 허용하지 않습니다. 사용자가 선택한 앱만 전달합니다.
- 은행, 월렛, 인증, OTP, 결제, 보안 문자열이 패키지명에 포함된 앱은 목록에서도 제외합니다.
- 음악 제어는 활성 미디어 세션과 해당 앱의 지원 여부에 따라 결과가 다릅니다.
- 기기 찾기는 Galaxy의 알림 소리 재생 요청입니다. 무음 모드, 방해 금지, 볼륨, 제조사 설정의 결과를 강제로 덮어쓰지 않습니다.
- Galaxy에서 워치 찾기는 watchOS 앱이 notification 햅틱을 요청합니다. 실제 햅틱 전달, 손목 착용, 무음 상태는 워치에서 확인해야 합니다.
- 로그 수집 서버는 없습니다. 날씨 검색과 조회 때 입력 도시명과 선택 좌표를 Open-Meteo API로 요청합니다.
- 앱 업데이트 저장소는 공개 `blossom0948/WatchLink`입니다. 후속 Release APK는 현재 설치본과 같은 signing certificate를 써야 하며, Android 설치 확인도 사용자가 승인해야 합니다.


## 0.7.1 추가 기능

- 전화 페이지에서 사용자가 `READ_CALL_LOG` 권한을 승인하면 Galaxy 최근 7일 통화 최대 10건을 확인할 수 있습니다. 별도의 공유 버튼을 눌렀을 때만 암호화 BLE로 워치에 전송합니다.
- WatchLink 연락처에서 새 문자 내용을 입력하고 확인하면 Galaxy가 비공개 알림을 띄웁니다. 알림을 눌러 기본 SMS 앱의 작성 화면을 열며, SMS 앱에서 사용자가 직접 전송해야 합니다.
- 선택 SIM 기능은 사용자가 `READ_PHONE_STATE` 권한을 승인한 경우 Telecom의 통화 가능 계정을 보여줍니다. 워치 발신 handoff의 ACTION_DIAL에 계정 hint를 포함하지만, 제조사 다이얼러가 이를 무시할 수 있습니다.
- Galaxy 홈 화면의 WatchLink 위젯은 15분 이내 워치 배터리 값을 표시하고, 오래된 값은 감춥니다. Apple Watch 위젯/complication은 아직 없습니다.
- watchOS Health 화면에 사용자가 누르는 SDNN과 ECG HealthKit 조회를 넣었습니다. SDNN은 RMSSD로 바꾸지 않고 Galaxy로 보내지 않습니다. ECG 분류는 진단 정보가 아닙니다. Series 7의 손목 온도 센서는 없습니다.
- Android 호환성 화면에서 원본 V5 표의 83개 ID를 검색·분류하고 전제·기술 제한·검증 근거를 펼쳐 볼 수 있게 했습니다. JSON 자산은 Markdown 기능표에서 생성되며 `scripts/test.sh`에서 일치 여부를 검사합니다.
- Health Connect에서 권한을 허용한 기록을 최근 30일 CSV로 사용자가 고른 로컬 파일에 저장할 수 있습니다. 파일은 WatchLink 서버로 업로드하지 않습니다. 전체 과거 기록과 실기기 provider 결과는 아직 검증되지 않았습니다.
- 워치에서 선택한 시간으로 Galaxy Clock 타이머 시작 요청을 보낼 수 있습니다. Galaxy 알림을 사용자가 눌렀을 때 Android 공개 `ACTION_SET_TIMER` 흐름이 열립니다. 워치 자체 타이머와 Galaxy 타이머는 각각 관리됩니다.
- 자동 건강 동기화는 HealthKit background delivery entitlement와 observer query를 구현했지만, Apple Watch 프로비저닝 및 실제 백그라운드 깨우기/Health Connect 쓰기는 미검증입니다.
