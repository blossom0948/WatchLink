# V10 구현 로그

기준 문서 `WatchLink_V10_Galaxy_Only_Execution.md`의 작업 단계를 기존 V9 미커밋 작업 트리에 이어 적용했다. V7 Compose 디자인과 기존 기능을 초기화하지 않았다.

## M1 · Galaxy 인터넷과 워치 probe

- Android에 Galaxy 네트워크 검증 상태를 추가하고, 사용자가 직접 누르는 Wi‑Fi 핫스팟 시작 시도를 API 36 `TetheringManager`로 연결했다.
- OEM/권한/통신사에서 API 시작이 거절되면 공개 Wi‑Fi/무선 설정으로 넘어가도록 했다.
- WatchLink 워치 앱에서 사용자가 지정한 HTTPS 서버로 nonce probe를 요청한다. 리디렉션·다른 origin·nonce 불일치는 실패 처리한다.
- Android 상태와 워치가 직접 받은 HTTPS 응답을 별도로 표시한다. 이는 Watch가 Galaxy hotspot에 붙었음을 의미하지 않는다.

## M2 · relay 클라이언트와 E2EE

- Android와 watchOS에 인증 HTTPS `/healthz`, `/v1/envelopes`, `/v1/inbox`, `/v1/acks`, `/v1/revoke` 클라이언트를 앱 서비스/router에 연결했다.
- Android native client에는 두 가지 JVM 검증을 추가했다. `HttpURLConnection` loopback contract test와 실제 `relay/durable_server.py`를 별도 process로 띄우는 cross-language round trip이 nonce health, bearer inbox, synthetic opaque ciphertext envelope, ACK, revoke를 검사한다. 실제 공개 relay, Android Keystore on-device, paired Watch native client 또는 실기기 전송 결과를 뜻하지 않는다.
- 저장된 paired P‑256 identity에서 domain-separated relay key를 유도하고, pair/device/message/expiry를 AAD로 묶은 AES‑GCM 봉투를 사용한다.
- retry마다 새 ciphertext가 생겨 동일 message ID의 서버 idempotency 검사가 거절되는 문제를 막기 위해, 양 앱의 durable outbox ID에 대해 만든 암호문을 재사용하도록 구현했다. peer ACK 또는 revoke에서 로컬 cache를 정리한다.
- Android bearer token은 Android Keystore로 봉인한다. Watch bearer token은 Keychain에 저장한다. relay pair ID와 두 device ID는 수동 설정한다.
- BLE ready 상태에서는 기존 BLE outbox를 사용하고, BLE unavailable 시 relay upload/poll/ACK 경로를 연결했다. Android foreground service와 Watch 앱에서의 polling은 OS background budget에 따라 best effort다.

## M2 · Watch 직접 APNs alert

- 사용자 알림 동의 뒤 WatchKit 직접 APNs 등록을 요청하고, 등록 callback의 가변 길이 token을 Watch용 relay credential로 `/v1/register`에 보낸다. token을 앱 로컬에 보관하지 않는다.
- notification envelope은 서버가 SQLite에 commit한 뒤 일반 alert push를 요청한다. APNs payload에는 고정 WatchLink 문구와 opaque message ID만 있고 원본 앱/본문/암호문은 없다.
- Watch notification callback이 inbox fetch/decrypt를 시작한다. 일반 envelope ACK와 APNs provider acceptance를 별도 상태로 유지한다.
- Debug entitlement은 development, Release entitlement은 production 환경으로 구성했다. 실제 서명 entitlement과 APNs는 Apple Developer 자격 증명이 없어 검증되지 않았다.

## Relay 서버와 프로토콜

- durable relay의 `wake_jobs`에 background/alert push type 저장을 추가했고 기존 DB migration을 넣었다.
- `/v1/envelopes`에서 선택적 `notification_mode`를 받고, relay는 허용된 값만 저장한다. notification event 외 메시지는 background wake로 처리한다.
- APNs alert 테스트는 payload에 사용자 콘텐츠가 없고 4 KiB 한도 이내인지 확인한다.
- `docs/FEATURE_MATRIX.md`의 LINK06/07/08/09 및 N10/11과 앱 생성 자산을 갱신했다.

## 보존 및 배포 경계

기존 프로젝트와 V9 변경을 보존했다. 공개 relay 배포, 실제 APNs 전송, 개인 signing identity 사용, GitHub publish/push는 하지 않았다. pair token은 `scripts/provision-relay-pair.py`의 out-of-band provisioning 후 두 앱에 각각 입력해야 한다. BLE SAS pair와 relay credential을 자동 연결하는 enrollment protocol은 아직 구현되지 않았다.
