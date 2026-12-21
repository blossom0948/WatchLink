# 구현 상태

2026-12-21 기준으로 정리했습니다. `확인됨`은 현재 Mac에서 실행한 빌드나 테스트 결과입니다. `미검증` 기능은 소스가 컴파일되더라도 실제 장치에서 성공했다고 판단하지 않습니다.

## 기능 상태

| 기능 | 구현 | 확인 수준 |
|---|---:|---|
| 앱 BLE 서비스 검색, GATT 연결, indication 수신 | 예 | Android 광고 서비스와 양쪽 코드 빌드 확인. 워치 연결 미검증 |
| 앱 버전 | 예 | v0.6.4 · versionCode 10. 공개 APK는 전체 자동 검증 뒤 게시 |
| iPhone CoreBluetooth 테스트 피어 | 예 | iPhone 13 mini 실기기에 Personal Team 서명으로 설치·실행, 내 시계/알림/진단 탭과 화면 켜짐 설정 확인. Galaxy radio test 미실행 |
| 최대 8 KiB 메시지 프레이밍, 만료, 중복 억제 | 예 | Kotlin/Swift 시험. 수신 message ID와 만료 시각을 저장해 앱 재시작 뒤에도 TTL 안의 재전송을 무시 |
| 6자리 연결 확인과 암호화 | 예 | Kotlin 및 Swift 도출 키 벡터 일치. 기기 키 저장소 동작은 미검증 |
| 워치 배터리 수신 | 예 | 워치 하드웨어 미검증 |
| 양방향 기기 찾기 | 예 | Galaxy는 워치 햅틱 요청, 워치는 Galaxy 알림음 요청. OEM·실제 워치 결과 미검증 |
| 선택 앱 알림과 삭제 전달 | 예 | 앱 검색·아이콘 표시·민감 앱 제외를 구현. Android 실알림과 워치 전달 미검증 |
| 알림 큰 이미지 전달 | 예 | Android `EXTRA_PICTURE`에서 256 px 이하 JPEG를 최대 3,000 byte로 줄여 전송하고 워치 상세에 표시. 실제 앱 알림 payload 미검증 |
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
| Apple Watch 앱 참고 Android 화면 | 예 | grouped list, 짧은 상태 문구, 유리형 탭, 페이지 전환 애니메이션. 에뮬레이터 홈 캡처 확인. 실기기 UX 미검증 |
| 개인정보 제외 진단 내보내기 | 예 | SAF 문서 저장으로 OS·권한·연결 요약을 저장. 알림 본문·연락처·건강 기록·키 제외 |
| Watch 앱 빠른 답장 | 예 | Galaxy에서 편집 가능한 최대 3개 문구. 원본 알림 RemoteInput action 필요 |
| Android 앱 안 업데이트 흐름 | 예 | 공개 `blossom0948/WatchLink` Release 검색, APK 다운로드 및 서명/version 검사, PackageInstaller handoff. Galaxy installer 화면은 미검증 |
| 외장 USB 진단 | 예 | 설정에서 USB Host 지원, vendor/product ID, interface count를 읽기 전용으로 검색. dongle firmware 및 Apple Watch 설정은 실행하지 않음 |
| 음악 세션 제어와 Galaxy 찾기 소리 | 예 | 에뮬레이터 UI 실행. Android 앱별 미디어 동작 미검증 |
| APNs 중계, 원격 서버 | 아니요 | Apple push 권한·credential과 TLS server가 없어 local stub만 존재 |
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
- HealthKit 동기화는 사용자가 버튼을 누를 때 실행되며, 유형별 최대 500개 변경을 쿼리하고 최대 8개 전송을 동시에 대기합니다. 새 기록은 최근 7일만 씁니다.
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

