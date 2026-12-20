# 보안과 개인정보

## 연결 키

- Android의 P-256 ECDH 개인 키는 Android Keystore에 저장합니다.
- 워치의 P-256 ECDH 개인 키는 watchOS Keychain에 저장합니다.
- 첫 연결에서 양쪽이 공개키와 난수를 교환하고 같은 6자리 확인 코드를 표시합니다.
- 사용자는 양쪽 화면을 직접 비교하고 각 기기에서 승인합니다.
- 세션 암호화에는 AES-GCM 256비트 키와 메시지마다 새 96비트 nonce를 사용합니다.
- AES-GCM 추가 인증 데이터는 프로토콜 버전 문자열입니다.
- 페어링 정보 삭제는 현재 기기에만 적용됩니다. 서로 저장한 공개키를 모두 지우려면 양쪽에서 각각 삭제합니다.

## 알림과 전화 정보

- 알림 접근 권한은 사용자가 Android 설정에서 직접 켭니다.
- 전달 허용 앱 목록은 비어 있는 상태로 시작합니다.
- 은행, 월렛, 인증, OTP, 결제, 보안 패키지는 전송 대상 목록에서 제외합니다.
- 알림 답장은 원본 앱이 제공한 RemoteInput만 사용합니다.
- 알림 미루기는 사용자가 워치에서 누른 요청만 보냅니다.
- 전화 번호는 마지막 네 자리만 표시합니다. Telecom이 제공한 발신자 이름은 워치로 전송됩니다.
- 전화 응답 요청은 현재 통화 ID와 현재 통화 상태를 확인합니다.
- 통화 오디오는 전송하지 않습니다.

## 건강 데이터

- 워치에서 사용자가 허용한 걸음 수, 심박, 이동 거리, 활동 칼로리, 혈중 산소, 수면 단계, 운동 기록을 읽습니다. 신규 upsert는 최근 7일 범위만 전송합니다.
- Android Health Connect에는 일곱 유형의 항목별 읽기·쓰기 권한을 선언합니다.
- Android 앱은 사용자가 허용한 오늘 기록을 앱 내부에 표시합니다.
- 이 앱에는 네트워크 전송 구현이 없습니다. 기록은 WatchLink BLE를 거쳐 이 Galaxy의 Health Connect에 기록됩니다.
- Health Connect 기록에는 원본 HealthKit UUID 기반 `clientRecordId`를 넣습니다. 성공 ACK를 받은 뒤에만 HealthKit anchor를 저장합니다. 연결 중단이나 프로세스 재시작 뒤 사용자가 다시 동기화하면 동일 원본 ID를 사용해 재전송합니다.

## 보안 범위

이 코드는 새 앱 링크의 내용을 암호화하지만 Apple Watch의 시스템 초기 페어링을 대체하지 않습니다. 공개키 교환은 근거리 BLE에서 진행하며, 첫 연결에서는 화면의 6자리 코드를 사용자가 직접 대조해야 합니다.

Android debug APK는 개발용 서명으로 생성됩니다. 배포 전 Android 릴리스 키 관리, Xcode의 실제 서명과 entitlement 검토, 권한 안내와 개인정보 처리 방침 검토가 필요합니다.

## Test peer와 relay 실험 범위

- iPhone test peer는 BLE GATT를 사용하는 독립 개발 앱입니다. 실제 iPhone 설치에는 사용자가 설정한 Xcode 서명이 필요합니다.
- Python relay stub은 `127.0.0.1:8765` loopback에만 연결할 수 있고 메모리에서 opaque ciphertext test payload를 처리합니다.
- Stub에는 인증과 TLS가 없고 APNs를 호출하지 않습니다. 다른 host 또는 LAN에 바인딩하면 안 됩니다.
- 수신 메시지 중복 방지 정보는 본문을 제외한 message ID와 만료 시각만 저장하며 앱 프로세스 재시작 뒤에도 유지됩니다. 만료된 ID는 정리하고 최대 16,384개까지 보관합니다. 저장 공간이 차거나 저장에 실패하면 새 명령은 실행하지 않습니다. ID를 명령 실행 전에 기록하므로 중복 실행을 줄이는 대신, 기록 직후 앱이 종료되면 해당 명령을 놓칠 수 있습니다. 정확히 한 번 실행을 보장하지 않습니다. 이는 BLE 재전송 중복을 막는 범위이며, 실제 APNs/relay와 BLE 간 경로 전환은 아직 통합되지 않았습니다.
- Synthetic health/call fixture의 `SIMULATED` 문자열은 실제 개인 데이터로 오인되지 않도록 합니다. Test peer는 통화·건강 샘플을 Android에 보내지 않습니다.

## Research boundaries

Apple Watch Companion과 AWACTIWOW 등 upstream 코드는 복사하거나 실행하지 않았습니다. WatchWitch의 published flow는 root/jailbreak 기반이므로 이 프로젝트에서 실행하지 않습니다. License가 확인되지 않은 Cross/Apple Watch Companion 소스와 제한된 OpiConnect/AWACTIWOW 소스도 통합하지 않습니다. 상세한 commit, evidence scope, license 상태는 [UPSTREAM_AUDIT.md](UPSTREAM_AUDIT.md)에 있습니다.

