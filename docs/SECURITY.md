# 보안과 개인정보

## 연결 키

- Android의 P-256 ECDH 개인 키는 Android Keystore에 저장합니다.
- 워치의 P-256 ECDH 개인 키는 watchOS Keychain에 저장합니다.
- 첫 연결에서 양쪽이 공개키와 난수를 교환하고 같은 6자리 확인 코드를 표시합니다.
- 사용자는 양쪽 화면을 직접 비교하고 각 기기에서 승인합니다.
- 세션 암호화에는 AES-GCM 256비트 키와 메시지마다 새 96비트 nonce를 사용합니다.
- AES-GCM 추가 인증 데이터는 프로토콜 버전 문자열입니다.
- 페어링 정보 삭제는 현재 기기에만 적용됩니다. 서로 저장한 공개키를 모두 지우려면 양쪽에서 각각 삭제합니다.
- Watch는 6자리 코드 승인 또는 이미 신뢰된 공개키 검증 뒤에만 Galaxy의 CoreBluetooth peripheral identifier를 재연결용으로 저장합니다. Bluetooth identifier는 자체적으로 신뢰 인증으로 취급하지 않습니다.

## 알림과 전화 정보

- 알림 접근 권한은 사용자가 Android 설정에서 직접 켭니다.
- 전달 허용 앱 목록은 비어 있는 상태로 시작합니다.
- 은행, 월렛, 인증, OTP, 결제, 보안 패키지는 전송 대상 목록에서 제외합니다.
- 알림 답장은 원본 앱이 제공한 RemoteInput만 사용합니다.
- 알림 미루기는 사용자가 워치에서 누른 요청만 보냅니다.
- 전화 번호는 마지막 네 자리만 표시합니다. Telecom이 제공한 발신자 이름은 워치로 전송됩니다.
- 전화 응답 요청은 현재 통화 ID와 현재 통화 상태를 확인합니다.
- 통화 오디오는 전송하지 않습니다.
- Recent call history is read only after Android runtime `READ_CALL_LOG` consent. WatchLink reads at most 10 records from the last 7 days and shares them only after a separate explicit tap. Play-distributed apps may be subject to call-log permission restrictions.
- New SMS requests use encrypted paired BLE and open the Galaxy SMS composer from a private notification. WatchLink does not request `SEND_SMS` and does not send the message. The SMS body is not shown in the notification.
- `READ_PHONE_STATE` is requested only when a user opens SIM selection. The selected call-capable phone account remains on the Galaxy and is forwarded as an `ACTION_DIAL` hint after the user requests a call.
- Android companion association은 현재 연결된 인증 BLE peer 주소와 일치하는 항목만 인정합니다. 예전에 사용하던 broad `.*` nearby selection과 전체 association 해제는 제거했습니다.
- 워치 발신 입력은 `*`와 `#`가 들어간 USSD/MMI service code를 거절하고 숫자 7자리 미만인 short code를 거절합니다. Android가 현재 지역/SIM 기반으로 emergency number를 알려주면 해당 번호도 거절합니다. WatchLink는 `ACTION_CALL`을 사용하지 않고 Galaxy 다이얼러로 넘기며 사용자가 Galaxy에서 다시 확인해야 합니다.
- 통화 오디오 변경은 현재 Telecom이 제공한 available endpoint ID만 허용합니다. 워치 앱이 임의 endpoint를 만들거나 Galaxy SIM audio를 BLE로 전달하지 않습니다.
- 미디어 artwork는 96px 이하 JPEG 약 1,400 byte로 압축해 기존 8KiB protocol 안에 전송합니다. 이미지가 제한을 넘으면 제목·아티스트만 보냅니다.
- 워치 별칭과 사용자가 고른 페이스 미리보기는 trusted pairing 공개키의 SHA-256 기반 로컬 식별자로 분리합니다. BLE 주소는 식별에 사용하지 않습니다.
- Photo Picker에서 선택한 사진만 읽어 크기를 제한하고 app-private 파일로 JPEG 재인코딩합니다. 사진 메타데이터를 보존하지 않으며 WatchLink 서버 업로드 경로는 없습니다.
- WatchLink 페이스 미리보기는 Android 앱 UI에서만 쓰입니다. 활성 Apple Watch 페이스나 Apple 시스템 설정을 읽거나 수정하지 않습니다.

## 건강 데이터

- 워치에서 사용자가 허용한 걸음 수, 심박, 이동 거리, 활동 칼로리, 혈중 산소, 수면 단계, 운동 기록을 읽습니다. 신규 upsert는 최근 7일 범위만 전송합니다.
- Android Health Connect에는 일곱 유형의 항목별 읽기·쓰기 권한을 선언합니다.
- Android 앱은 사용자가 허용한 오늘 기록을 앱 내부에 표시합니다.
- 워치 화면의 HRV SDNN과 ECG 요약은 사용자가 HealthKit 읽기를 선택했을 때만 Watch 화면에 표시합니다. SDNN은 RMSSD로 변환하지 않고, ECG 분류는 진단으로 안내하지 않습니다.
- 자동 건강 동기화는 워치에서 별도로 켜며 HealthKit Background Delivery entitlement를 사용합니다. HealthKit과 watchOS가 백그라운드 전달 시기를 조정합니다.
- 이 앱에는 네트워크 전송 구현이 없습니다. 기록은 WatchLink BLE를 거쳐 이 Galaxy의 Health Connect에 기록됩니다.
- Health Connect 기록에는 원본 HealthKit UUID 기반 `clientRecordId`를 넣습니다. 성공 ACK를 받은 뒤에만 HealthKit anchor를 저장합니다. 연결 중단이나 프로세스 재시작 뒤 사용자가 다시 동기화하면 동일 원본 ID를 사용해 재전송합니다.
- 운동 경로는 집·직장 위치를 드러낼 수 있습니다. 워치에서 경로 포함을 켜고 수동 동기화를 눌러야 좌표를 보내며, 세션 시간 범위의 유효 위치를 최대 64개로 줄입니다. 좌표는 WatchLink 서버로 보내지 않고 BLE로 Galaxy에 전달합니다. Galaxy의 별도 `WRITE_EXERCISE_ROUTE` 권한이 필요합니다. WatchLink가 경로를 쓴 운동 ID만 로컬에 기록해 이후 경로 없는 update가 해당 경로를 지우지 않게 합니다. 로컬 데이터 삭제는 이 ID 기록도 제거합니다.
- 실시간 운동은 워치에서 명시적으로 시작한 세션만 센서와 HealthKit builder를 사용합니다. 심박 전송은 연결이 있을 때만 암호화 BLE로 최대 5초 간격이며 TTL 30초입니다. Galaxy Health Connect나 WatchLink 서버에는 실시간 심박을 보관하지 않습니다. workout/session 종료 후 저장되는 표준 HealthKit workout은 사용자가 건강 동기화 버튼을 눌러야 Galaxy에 전달됩니다.

## 보안 범위

이 코드는 새 앱 링크의 내용을 암호화하지만 Apple Watch의 시스템 초기 페어링을 대체하지 않습니다. 공개키 교환은 근거리 BLE에서 진행하며, 첫 연결에서는 화면의 6자리 코드를 사용자가 직접 대조해야 합니다.

Android debug APK는 개발용 서명으로 생성됩니다. 배포 전 Android 릴리스 키 관리, Xcode의 실제 서명과 entitlement 검토, 권한 안내와 개인정보 처리 방침 검토가 필요합니다.

설정의 **WatchLink 로컬 데이터 삭제**는 앱별 SharedPreferences, Android Keystore의 WatchLink ECDH 키, 앱 전용 미리보기 파일, 캐시와 WatchLink 알림을 삭제합니다. Android가 허용한 BLE·알림 접근 같은 시스템 권한은 앱이 스스로 회수할 수 없어 Android 앱 정보에서 별도로 변경해야 합니다. Apple Watch의 WatchLink 저장값과 사용자가 고른 내보내기 파일도 Android에서 삭제할 수 없습니다.

## Test peer와 relay 실험 범위

- iPhone test peer는 BLE GATT를 사용하는 독립 개발 앱입니다. 실제 iPhone 설치에는 사용자가 설정한 Xcode 서명이 필요합니다.
- Python relay stub은 `127.0.0.1:8765` loopback에만 연결할 수 있고 메모리에서 opaque ciphertext test payload를 처리합니다.
- `relay/durable_server.py`는 별도 loopback-only SQLite prototype입니다. access token hash, per-peer queue, opaque payload, TTL, ack, revoke와 APNs 토큰 등록/교체를 지원합니다. 설정된 외부 키로 APNs 토큰을 AES-256-GCM으로 봉인하고, optional APNs provider와 persistent retry queue를 제공합니다. 실제 APNs/FCM과 앱 client는 통합되지 않았습니다. 두 relay를 합치거나 공용 주소에 배포하지 않았습니다.
- Android outbox는 SQLite metadata와 Android Keystore AES-GCM ciphertext만 저장합니다. watchOS outbox는 Keychain AES key로 각 envelope를 AES-GCM 봉인하고 file-protected Application Support에 기록합니다. TTL/capacity와 peer hash를 적용하고, unpair 시 해당 peer queue를 지웁니다.
- 새 피어는 hello에서 capabilities를 협상합니다. `app_ack_v1`는 ID ledger에 저장됐다는 수신 확인만 뜻합니다. 기존 typed result/health/settings ACK가 실제 application result를 나타내며, ATT 완료는 별도입니다. 구형 피어는 ACK 협상 없이 BLE frame sequence 완료까지만 기록합니다.
- Stub에는 인증과 TLS가 없고 APNs를 호출하지 않습니다. 다른 host 또는 LAN에 바인딩하면 안 됩니다.
- 수신 메시지 중복 방지 정보는 본문을 제외한 message ID와 만료 시각만 저장하며 앱 프로세스 재시작 뒤에도 유지됩니다. 만료된 ID는 정리하고 최대 16,384개까지 보관합니다. 저장 공간이 차거나 저장에 실패하면 새 명령은 실행하지 않습니다. ID를 명령 실행 전에 기록하므로 중복 실행을 줄이는 대신, 기록 직후 앱이 종료되면 해당 명령을 놓칠 수 있습니다. 정확히 한 번 실행을 보장하지 않습니다. Android/watchOS durable outbox와 peer receipt는 앱 간 BLE에 연결됐습니다. 실제 APNs/relay와 BLE 자동 경로 전환은 앱에 통합되지 않았습니다.
- Synthetic health/call fixture의 `SIMULATED` 문자열은 실제 개인 데이터로 오인되지 않도록 합니다. Test peer는 통화·건강 샘플을 Android에 보내지 않습니다.

## Research boundaries

Apple Watch Companion과 AWACTIWOW 등 upstream 코드는 복사하거나 실행하지 않았습니다. WatchWitch의 published flow는 root/jailbreak 기반이므로 이 프로젝트에서 실행하지 않습니다. License가 확인되지 않은 Cross/Apple Watch Companion 소스와 제한된 OpiConnect/AWACTIWOW 소스도 통합하지 않습니다. 상세한 commit, evidence scope, license 상태는 [UPSTREAM_AUDIT.md](UPSTREAM_AUDIT.md)에 있습니다.

## Durable relay and transfer boundaries

- `relay/durable_server.py` accepts opaque ciphertext only. It is loopback-only, uses per-pair/device bearer scope, stores SHA-256 bearer token hashes, limits rows/bytes/TTL, and restricts its SQLite directory/database/WAL modes on POSIX. Its authenticated push-registration API encrypts APNs device tokens at rest with an externally supplied AES-256-GCM key. The optional APNs provider uses ES256 provider tokens and durable retry jobs, but has only mock and local crypto evidence. No TLS deployment or app client is wired and no real APNs request has been made.
- The `.p8` APNs key must remain on an operator-controlled server secret store. It is absent from the repository and app binaries. APNs credentials, TLS domain, App ID/topic, notification service extension, and production entitlements are not configured.
- Android face import reads only the user-selected SAF file. It accepts `.watchface` packages at most 10 MB, transfers sequential 3 KB encrypted chunks, and verifies exact length and SHA-256 on Watch before showing Apple's own import action. The WatchLink status does not claim the face became active.
- Notification picture/icon output is re-encoded to at most 256 px and 3 KB. MessagingStyle fallback includes at most three text messages and 1,000 characters. Arbitrary content URIs, original app databases, accessibility scraping and sensitive apps are excluded.


- Recent call history is read only after Android runtime `READ_CALL_LOG` consent. WatchLink reads at most 10 records from the last 7 days and shares them only after a second explicit tap. The permission may be restricted for Play-distributed apps.
- New SMS requests use encrypted paired BLE and open the Galaxy SMS composer from a notification. WatchLink does not request `SEND_SMS` and does not send the message. The SMS body is not shown in the notification.
- `READ_PHONE_STATE` is requested only when a user opens SIM selection. The selected call-capable phone account remains on the Galaxy and is forwarded as an `ACTION_DIAL` hint after the user has requested a call.
