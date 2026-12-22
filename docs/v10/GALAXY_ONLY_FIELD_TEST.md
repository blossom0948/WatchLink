# Galaxy + Apple Watch Series 7 현장 시험

상태는 모두 `NOT_RUN`이다. 빌드와 fake relay/APNs 테스트는 실기기 결과로 계산하지 않는다.

## 장비 준비

- Galaxy와 Apple Watch Series 7 GPS, WatchLink Android APK, 서명된 WatchLink Watch 앱이 필요하다.
- Galaxy에서 Bluetooth, Notification access 및 필요한 앱별 허용을 확인한다.
- Watch에서 WatchLink 알림을 허용한다. Watch 앱은 Wi‑Fi에 직접 연결할 수 있어야 한다.
- Galaxy에서 두 device token을 보호된 local provisioning 파일로 확인한 뒤 Galaxy token을 Android에 입력하고 Watch token은 “Watch에 암호화 설정 보내기”로 전달한다. 같은 pair ID와 서로 다른 device ID를 사용한다.
- 외부 시험 시 공개 CA TLS 인증서가 있는 WatchLink relay와 Apple APNs Team ID/key ID/topic, server-only `.p8` 및 token-encryption key가 필요하다. 비밀을 앱/소스에 넣지 않는다.

## A02 · Galaxy hotspot → Watch internet

1. Galaxy 모바일 데이터가 작동하고 WatchLink가 연결 유효 상태로 표시되는지 확인한다.
2. Android Link 화면에서 hotspot을 사용자가 직접 시작하고 시스템 승인/실패를 기록한다.
3. Watch의 Wi‑Fi 설정에서 해당 Galaxy hotspot을 선택하고 연결을 확인한다.
4. WatchLink에서 TLS nonce probe를 눌러 성공 nonce와 시각을 확인한다.
5. hotspot 종료, Watch Wi‑Fi 해제, Galaxy mobile-data 끄기, captive portal 및 재연결을 각각 시험한다.

앱의 hotspot API 성공만으로 3–5단계를 통과 처리하지 않는다. 직접 Watch HTTPS 응답이 있어야 Watch internet probe 성공으로 기록한다.

## A04 · relay 및 BLE 전환

1. WatchLink pairing을 SAS 코드로 완료하고 양쪽 device ID/token 값을 확인한다.
2. BLE ready 상태에서 text, battery, notification, reply 등 대표 메시지의 app ACK를 확인한다.
3. BLE 범위를 벗기고 relay 연결/queue sequence를 확인한다. 같은 logical ID의 여러 retry가 한 envelope로만 저장되는지 확인한다.
4. Watch inbox fetch/decrypt/app side-effect/ACK 및 Galaxy outbox 제거를 확인한다.
5. Wi‑Fi/HTTPS offline, server restart, expired message, duplicate inbox, revoke, token rotation에서 실패 메시지와 pending 상태를 기록한다.
6. BLE 복구 후 중복 side-effect와 stale command 실행이 발생하는지 확인한다.

## APNs 알림

1. Watch 알림 허용 뒤 signed app에서 APNs token 등록 성공을 확인한다. DB에는 token ciphertext만 남는지 확인한다.
2. Galaxy에서 허용 앱의 일반 알림을 게시한다. APNs 요청의 provider acceptance, Watch alert 실제 표시, alert 탭 후 fetch/decrypt, 앱 ACK를 서로 다른 timestamp로 기록한다.
3. 같은 알림 BLE와 APNs가 경합할 때 표시 중복, 삭제/수정, 잠금화면, 앱 foreground/suspended, 권한 철회, stale token을 기록한다.
4. APNs 200을 실제 표시나 전달로 계산하지 않는다. 관측 가능한 device/UI 결과만 `displayed`로 표시한다.

## 합격 기준

각 시나리오에서 시도 수, 수신/ACK/표시/중복/누락 수, p50/p95/max latency, 권한과 OS/app 상태, relay version을 기록한다. 100건 시험 전에는 delivery rate를 주장하지 않는다. 호출은 사용자가 직접 승인하며 SIM 통화 오디오를 WatchLink GATT 기능으로 설명하지 않는다.
