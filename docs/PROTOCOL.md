# WatchLink 프로토콜 v1

## BLE 역할

- Galaxy 앱은 BLE Peripheral와 GATT Server입니다.
- Watch 앱은 BLE Central입니다.
- 공용 서비스 UUID `8b376f92-38d0-4ff8-99eb-6f6b7e604a51`
- Watch에서 Galaxy로 쓰기 UUID `78e620f6-b202-4a90-b79b-9f7e40fa8cb0`
- Galaxy에서 Watch로 indication UUID `a79ad52a-bec8-4e45-b36b-030c9df37a80`

## 메시지 바깥 형식

UTF-8 JSON envelope에는 `version`, UUID `id`, `type`, Unix epoch millisecond `timestamp`, object `payload`가 있습니다. `ttlMs`는 선택 값이며 기본 수명은 5분입니다. 미래 시각은 현재 시간보다 최대 60초까지만 허용합니다.

현재 v1 형식의 JSON Schema는 `protocol/schema/watchlink-v1.schema.json`에 있습니다. Synthetic message fixtures는 `protocol/fixtures/v1/`에 두며 `./scripts/test.sh`에서 검증합니다. 이 schema는 payload 안의 각 type 필드 의미와 암호 인증을 완전히 검증하지 않습니다.

## Fragment

각 GATT 패킷은 8-byte big-endian header와 1개 이상의 body byte로 구성됩니다.

| 바이트 | 의미 |
|---:|---|
| 0–3 | unsigned 32-bit 메시지 ID |
| 4–5 | unsigned 16-bit fragment index, 0부터 시작 |
| 6–7 | unsigned 16-bit fragment count |
| 8– | body |

메시지 최대 크기는 8192 byte, 동시 재조립 상태는 기기마다 8개, 오래된 조각 수명은 15초입니다. 순서가 바뀐 조각과 내용이 같은 중복 조각을 허용합니다. 내용이 다른 중복 조각은 거부합니다.

## 최초 링크

1. 양쪽이 P-256 공개키와 16-byte random nonce를 `hello`로 교환합니다.
2. P-256 ECDH shared secret을 얻습니다.
3. 정렬된 공개키 및 nonce와 `WatchLink-v1` 문자열로 SHA-256 salt를 만듭니다.
4. HKDF-SHA256으로 32-byte traffic key와 6자리 SAS를 도출합니다.
5. SAS가 같은지 사용자가 각 기기에서 승인합니다.
6. 승인 후 `secure` envelope에서 AES-256-GCM을 사용합니다.

## secure envelope

`payload`에는 Base64 nonce와 ciphertext가 있습니다. GCM tag는 ciphertext의 마지막 16 byte입니다. AAD는 UTF-8 `WatchLink-v1`입니다. 메시지 ID 중복 여부와 timestamp 수명을 복호화 후 검사합니다.

수신 중복 ID ledger는 Android SharedPreferences와 watchOS UserDefaults에 저장합니다. 본문은 보관하지 않고 최대 16,384개 ID와 만료 시각만 둡니다. BLE 재전송은 프로세스 재시작 뒤에도 TTL 안에서 거부합니다. V8 outbound envelopes는 Android SQLite/Keystore와 watchOS Keychain/file-protection으로 at-rest encryption 후 저장하고 per-peer row/byte limit과 TTL을 적용합니다. 앱 프로세스 재시작 뒤 BLE가 다시 준비되면 priority order로 재전송합니다.

`app_ack_v1`을 광고한 암호화 peer의 `ack`는 status가 `received` 또는 `duplicate`이고 해당 peer의 pending outbox item이 있으며 실제 전송 시도 기록이 있고 원본 envelope TTL이 끝나지 않은 경우에만 outbox를 제거합니다. capability가 없는 구형 peer는 기존 `for`만 있는 ACK를 보낼 수 있습니다. 양쪽 경로 모두 unknown status/ID, 아직 전송을 시도하지 않은 항목, 만료된 항목의 ACK는 delivery ticket을 전진시키지 않습니다. BLE indication callback, peer app receipt, 실제 작업 결과는 별도 단계입니다. 최초 암호화 `ping`은 앱 ACK capability가 있는 경우 제한된 status를, 레거시에서는 status 없는 기존 ACK를 matching message ID로 확인한 뒤 `READY`로 표시합니다.

V1 `hello.payload.capabilities`는 선택 필드입니다. 이전 피어가 이를 보내지 않으면 기존 BLE/ATT 경로만 사용합니다. V8 피어는 `durable_outbox_v1`, `app_ack_v1`, `notification_mark_read_v1`, `watch_face_import_v1`을 광고합니다. `app_ack_v1` 수신은 peer 앱이 message ID를 durable replay ledger에 기록했음을 의미하며, 동작이 실제 적용됐다는 의미가 아닙니다. 실제 reply/dismiss/settings/health result는 typed response로 확인합니다. V10에서 두 앱의 relay client와 BLE unavailable fallback을 연결했으나 relay 자동 enrollment, hosted HTTPS endpoint 및 실제 cross-path radio 검증은 남아 있습니다.

로컬 durable relay HTTP API의 `POST /v1/register`는 인증된 pair device의 APNs token, signed topic 및 sandbox/production environment를 등록하거나 교체합니다. `POST /v1/envelopes`는 opaque payload를 먼저 durable queue에 기록하고 `notification_mode=alert|background`를 선택적으로 받습니다. alert는 generic WatchLink 문구와 opaque message ID만 사용합니다. APNs token은 server key로 AES-GCM 봉인합니다. Android/Watch native client가 inbox fetch/decrypt/ACK를 수행하지만 public endpoint와 actual APNs delivery는 검증하지 않았습니다.

## 주요 메시지 유형

- `notification`, `notification_remove`, `notification_snapshot_begin`, `notification_snapshot_end`, `notification_refresh`, `reply`, `snooze`, `notification_dismiss`, `notification_mark_read`, `watch_face_import_begin`, `watch_face_import_chunk`, `watch_face_import_finish`, `watch_face_import_cancel`, `workout_live`
- `call_state`, `call_command`
- `health`, `health_ack`, `battery`
- `music_command`, `find_phone`, `find_watch`
- `calendar_snapshot`, `weather_snapshot`, `contacts_snapshot`
- `camera_command` with `action: shutter`
- `message_compose` with a selected phone number and user-entered text. Android posts a private notification whose tap opens an `ACTION_SENDTO` SMS composer. WatchLink never sends the message itself.
- `call_history_snapshot` with up to 10 user-selected recent call records. Galaxy reads them only after `READ_CALL_LOG` consent, and transmits only after the user taps Share. WatchLink never initiates a call from this snapshot.
- `timer_request` with a duration in seconds. Galaxy posts a local notification; tapping it invokes Android `ACTION_SET_TIMER`. The Galaxy-side timer starts only after the user taps the notification.
- `phone_battery` carries the Galaxy battery percentage, charging/full state and observation time over the authenticated BLE session. WatchLink can show this snapshot and schedule low/full battery alerts when its notification permission is enabled.
- `relay_config`는 Galaxy에서 사용자가 명시적으로 보낸 relay URL, pair/device IDs 및 Watch 전용 bearer token을 담습니다. SAS로 승인된 encrypted BLE envelope와 2분 TTL을 사용하고 Watch는 설정을 검증한 뒤 token을 Keychain에 저장합니다. relay endpoint로 token을 전달하는 데 사용하지 않습니다.
- `ping`, `ack`, `result`

`health.payload.operation`은 `upsert` 또는 `delete`입니다. `kind`는 `steps`, `heartRate`, `distance`, `cyclingDistance`, `activeCalories`, `restingHeartRate`, `vo2Max`, `oxygenSaturation`, `sleepSession`, `workout` 중 하나이며 `sourceId`는 HealthKit 원본 UUID입니다. 수치, 시간 구간, 시간대 offset, source/device 정보는 각 레코드에 포함됩니다. `syncWindowDays`는 7 또는 30이며 수동 동기화에서 선택한 최대 기록 기간을 식별합니다. 산소포화도는 HealthKit의 0.0–1.0 percent 단위를 Health Connect 0–100 단위로 바꿔 보냅니다. 수면은 현재 HealthKit category sample 한 건당 stage 하나를 포함하는 레코드로 전송합니다. 사용자가 워치의 수동 동기화 화면에서 운동 경로를 켠 경우 `workout` payload에 `routePoints` 배열을 포함할 수 있습니다. 배열 원소는 `[epochMilliseconds, latitude, longitude, altitudeMetersOrNull]`이고 시간 순으로 정렬한 최대 64개 좌표입니다. 자동 건강 동기화는 위치 좌표를 보내지 않습니다.

Galaxy는 Health Connect insert/delete 결과 뒤 `health_ack`를 보냅니다. `payload.for`가 원래 `health` envelope ID이고 `status`는 `applied`, `deleted`, `deferred`, `skipped`, `permission_denied`, `malformed`, `failed` 중 하나입니다. 워치의 HealthKit anchor는 각 유형의 모든 메시지가 `applied` 또는 `deleted`를 받을 때만 저장합니다. 7일과 30일 동기화는 별도 anchor를 사용합니다. ACK 실패 또는 연결 끊김 뒤에는 사용자가 다시 동기화해 재조회합니다. 수동 동기화에서 7일이 기본이고 사용자가 최대 30일까지 고를 수 있습니다.

`settings_patch`는 보낸 쪽 `origin`, 증가하는 `revision`과 `values` object를 보냅니다. 수신 측은 발신 기기별 마지막 revision보다 오래된 변경을 거부하고 `settings_result`로 결과를 회신합니다. 워치에 오프라인 변경이 대기 중이면 워치 로컬 값이 먼저 Galaxy로 전달됩니다. 지원 항목은 알림 본문 숨김과 빠른 답장 문구입니다. 이 메시지는 Apple Watch 시스템 설정을 변경하지 않습니다.

`notification`은 선택된 Android 알림의 제목, 본문, 원본 RemoteInput 지원 여부를 보냅니다. 알림의 `EXTRA_PICTURE`가 있고 개인정보 숨김이 꺼져 있으면 `imageJpeg`에 최대 256 px, JPEG 3,000-byte 이하의 Base64 이미지를 선택적으로 담습니다. 이미지가 없거나 크기 한도를 넘으면 텍스트만 보냅니다.

`notification_dismiss`는 워치에서 사용자가 선택한 활성 알림 key만 Galaxy NotificationListenerService에 전달해 지우도록 요청합니다. 성공 결과는 Galaxy OS가 알림을 취소한 뒤 `notification_remove`로 돌아올 때 워치 목록에서 반영됩니다. 알림 key가 만료됐거나 접근 권한이 없으면 실패 결과를 보냅니다.

`notification_refresh`는 워치 화면에서 사용자가 누른 경우 Galaxy가 현재 활성 Android 알림 snapshot을 최대 40개까지 다시 보냅니다. 스냅샷 시작·완료 ID를 대조해 오래된 WatchLink 목록만 정리하고, 알림 접근 권한이나 BLE가 없으면 결과 상태를 표시합니다.

`workout_live`는 워치에서 시작한 HealthKit workout session 상태와 유효 심박수를 최대 5초 간격으로 암호화 BLE에 보냅니다. Galaxy는 현재 화면에서만 값을 표시하며 이 메시지를 Health Connect에 기록하거나 서버로 전송하지 않습니다. 메시지 TTL은 30초입니다.

BLE 인증 세션이 준비되면 Galaxy가 최대 40개 활성 알림을 snapshot ID로 묶어 전송합니다. 워치는 일치하는 begin/end를 모두 받고 나서 목록을 정리하므로 중간에 링크가 끊긴 snapshot은 기존 알림을 지우지 않습니다. 전송 중 새로 도착한 알림도 유지합니다. 이 정리는 WatchLink 내부 목록과 로컬 알림에만 적용되며 Apple 시스템 알림 센터의 기록은 제어하지 않습니다.

`call_state`에는 Android가 제공하는 `audioRoute` 라벨이 포함됩니다. 이 필드는 관측한 현재 Galaxy 통화 오디오 endpoint를 설명하며 오디오 자체를 워치로 전송하지 않습니다.

`battery`는 워치 배터리 `level`과 선택적 `charging` boolean을 보냅니다. Galaxy 앱은 충전 중이 아닌 워치가 15% 이하일 때 로컬 알림을 한 번 표시하고, 충전이 시작되거나 배터리가 22% 이상으로 오르면 다음 알림을 위해 다시 준비합니다.

`settings_patch`의 `values` object에는 `hideNotificationContent`와 `replyTemplates`를 포함할 수 있습니다. `hideNotificationContent`는 알림 본문·이미지 표시를 제어합니다. `replyTemplates`는 워치 알림 상세에서 사용하는 최대 3개 빠른 답장 문구이며 각 문구는 공백을 정리한 뒤 최대 24자로 제한합니다. 연결 시 Galaxy 저장값을 워치에 전달하고, 워치에서 개인정보 설정을 오프라인 중 변경했다면 다음 링크에서 재전달합니다. 이 메시지는 Apple Watch 시스템 설정을 변경하지 않습니다.

`find_phone`은 Galaxy의 알림음 재생 요청이고 `find_watch`는 워치 앱의 notification haptic 요청입니다. 양쪽 모두 API 호출 요청 결과를 표시합니다. 실제 소리·햅틱이 사용자에게 전달됐는지는 기기 설정과 실기기 상태에 따라 별도 확인이 필요합니다.

`camera_command`는 Galaxy에서 WatchLink CameraX 화면이 전경에 있을 때에만 shutter 요청을 실행합니다. 촬영 성공 시 `camera_saved`, 화면이 닫혔을 때 `camera_not_open`, 촬영 실패 시 `camera_failed` 결과를 회신합니다. Samsung Camera 앱은 제어하지 않습니다.

v1 schema는 알려진 메시지 type을 열거하고 Android/Swift/Python validator는 알 수 없는 type을 거부합니다. 공통 fixtures는 envelope validation을 확인합니다. payload 내부의 Health Connect 저장 결과와 설정의 실기기 반영은 별도의 권한 및 기기 검증이 필요합니다.

## 교차 플랫폼 벡터

고정 테스트 입력의 traffic key는 `cb7dde7fa15c24c561f7a7b5d9afd15ddc6220ea8b48cac3b2e029c7d7880a56`이고 SAS는 `548913`입니다. 양쪽 구현 테스트에서 결과가 일치해야 합니다.

Cross Android/WatchOS가 설명하는 `schema_version` v2와 JSON chunk framing은 WatchLink v1과 다른 protocol입니다. 프로젝트 간 direct wire compatibility를 주장하지 않습니다.

