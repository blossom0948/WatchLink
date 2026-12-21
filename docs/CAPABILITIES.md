# 기능별 capability와 근거

상태는 `EngineContracts.kt`의 enum 값과 일치합니다. `SUPPORTED`는 해당 Android public API를 현재 환경에서 쓸 수 있다는 뜻일 수 있고, Series 7 GPS end-to-end 성공을 의미하지 않습니다. 각 항목의 범위와 근거를 함께 봐야 합니다.

| 기능 | 현재 상태 | 증거 수준 | 성공 범위 / 미확인 사항 |
|---|---|---|---|
| Android BLE advertiser/GATT API | 기기 API 검사에 따라 사용 가능 / 권한 필요 / unsupported | PUBLIC_API | WatchLink 앱 peer는 아직 실제 iPhone peer와 측정하지 않음 |
| Galaxy ↔ iPhone test peer BLE | NOT_TESTED | NOT_TESTED | peer target은 추가. 개발자 서명 및 두 물리 기기 실행이 남음 |
| Android USB Host API | 지원 여부·장착 기기 수 진단 | PUBLIC_API | 설정 화면에서 USB vendor/product ID와 인터페이스 수를 다시 검색. 외장 dongle interface는 열지 않음. native watch protocol 실행 없음 |
| Galaxy ↔ Apple Watch Series 7 GPS BLE | NOT_TESTED | NOT_TESTED | Series 7 GPS와 사용자 Galaxy의 실기기 장시간 연결 시험 필요 |
| Apple 최초 설정/재설정 | REQUIRES_IPHONE | PUBLIC_API | Apple 공식 iPhone 경로 유지. 독립 초기화 성공 미주장 |
| Apple Watch 시스템 설정 제어 | BLOCKED | BLOCKED | 공개 앱 API로 밝기·집중 모드·Wi-Fi·페어링·초기화 변경 불가. WatchLink 자체 설정만 변경 |
| Android notification listener/RemoteInput | 권한 및 원본 action 필요 | PUBLIC_API | 선택 앱에 대해 실제 기기 확인 필요. 모든 앱의 답장 보장 불가 |
| 알림 이미지 전달 | 알림 picture extra와 개인정보 허용 조건 | PUBLIC_API | 최대 256 px, JPEG 3,000 byte 이하로만 보냄. 실기기 알림 표시는 미검증 |
| Watch 빠른 답장 편집 | WatchLink settings protocol | REPOSITORY_SAMPLE | Galaxy에서 최대 3개, 각각 최대 24자로 편집해 워치에 동기화. RemoteInput action 필요하며 실기기 미검증 |
| 통화 수락·거절·종료 | `MANAGE_ONGOING_CALLS` 및 association 조건 | PUBLIC_API | API 권한 상태만으로 실제 Watch 제어를 보장하지 않음 |
| Galaxy 통화 상태 앱 화면 | CallBridge가 전달한 상태 | PUBLIC_API | 현재 통화의 이름 또는 마스킹 번호와 수락·거절·종료 요청을 표시. 실기기 통화 검증 전 |
| 통화 오디오 endpoint 표시 | Android `InCallService` endpoint/audio state | PUBLIC_API | Galaxy의 endpoint 유형을 앱과 워치에 표시. 오디오 전달은 하지 않으며 실제 SIM call 미검증 |
| 워치 배터리 충전 상태 및 저전력 알림 | Watch battery API와 Galaxy local notification | PUBLIC_API | 충전 상태 전달과 15% 이하 단발 알림을 구현. 알림 권한과 실기기 이벤트는 미검증 |
| Watch 발신 요청 | Android 알림·dial intent 필요 | PUBLIC_API | Galaxy에서 알림을 누르고 사용자가 번호/SIM을 확인해야 함. 앱이 자동 발신하지 않음 |
| Watch에서 Galaxy SIM 양방향 오디오 | BLOCKED | BLOCKED | 현재 GATT 프로토콜에는 HFP 오디오가 없고 watchOS 앱으로 Galaxy SIM audio route를 만드는 공개 경로가 없음 |
| Health Connect 걸음·심박·거리·활동 칼로리·SpO₂·수면·운동·안정 시 심박·VO₂ max 읽기/쓰기 | provider와 항목별 권한 필요 | PUBLIC_API | Android 오늘 화면에서 아홉 record class를 권한별 읽음. Samsung Health UI 반영 미확인 |
| HealthKit 증분·삭제 동기화 | Watch 앱 권한 필요 | PUBLIC_API | 사용자가 버튼을 눌러 최근 7일의 10개 항목(걷기·달리기 거리와 자전거 거리는 별도 source)을 9개 Health Connect record class로 동기화. 유형별 최대 500개 change, 최대 8개 BLE 메시지 in-flight, ACK 뒤에만 anchor 저장 |
| 안정 시 심박 및 VO₂ max | HealthKit과 Health Connect 1.1.0 권한 필요 | PUBLIC_API | 안정 시 심박은 BPM, VO₂ max는 ml/kg/min. 실제 샘플과 Samsung Health 반영은 미검증 |
| Android Calendar Provider 일정 조회 | `READ_CALENDAR`를 사용자가 승인해야 함 | PUBLIC_API | 다음 7일에서 최대 8개 제목/시각을 워치로 보냄. 실기기 데이터 확인 전 |
| Open-Meteo 도시 검색 및 현재 날씨 | 도시 검색 API 사용 | PUBLIC_API | 수동 도시 선택과 새로고침, 위치 권한 없음. 네트워크/지역 응답은 실기기 확인 전 |
| Android 연락처 선택기 | 사용자가 ACTION_PICK에서 전화번호를 선택 | PUBLIC_API | 전체 주소록 권한 없이 최대 20개 공유. 워치 발신은 Galaxy 확인 알림으로 요청 |
| WatchLink Galaxy CameraX 원격 셔터 | `CAMERA` 권한과 WatchLink 카메라 화면 foreground 필요 | PUBLIC_API | Watch 셔터 요청, MediaStore 저장, BLE response 구현. 실제 Galaxy 카메라 테스트 전. Samsung Camera 앱은 제어하지 않음 |
| Android → Watch 햅틱 찾기 | 앱 BLE 연결 필요 | PUBLIC_API | 워치에서 notification haptic 요청 후 결과 회신. 손목에서 감지되는지는 미검증 |
| WatchLink 알림 개인정보 설정 | 양쪽 앱 페어링 시 동기화 | PUBLIC_API | 앱 내부 숨김 설정만 적용. Apple Watch 시스템 설정은 변경하지 않음 |
| HealthKit 실기기 수집 | NOT_TESTED | NOT_TESTED | Series 7 GPS 실기기 및 HealthKit consent 필요 |
| watchOS 백그라운드 BLE alert | 구현·기기 미검증 | PUBLIC_API | SwiftUI bluetoothAlert task 등록. Apple은 background scan/timely alert 합산 최대 5회/rolling 24h 제한을 문서화 |
| Samsung Health 최종 데이터 반영 | NOT_TESTED | NOT_TESTED | Health Connect write ACK로 판정하지 않음 |
| APNs relay delivery | BLOCKED | BLOCKED | Local stub은 APNs를 보내지 않음. Apple push entitlement, APNs credential, TLS endpoint, app integration 필요 |
| 앱 재시작 뒤 BLE 재전송 중복 억제 | 양 앱에 지속형 ID ledger 구현 | REPOSITORY_SAMPLE | 최대 16,384개 message ID와 만료만 저장. Android/Swift 시험은 포함되며 실기기 강제 종료·재부팅은 미검증 |
| BLE와 relay 경로 전환 및 cross-path dedup | Python deterministic harness 재현 | REPRODUCED_LAB | 11개 Python test 중 fake BLE 실패→relay→ACK case가 통과. 실제 APNs·relay가 없어 Android/watchOS 앱에 연결되지 않음 |
| Health incremental anchor/deletion | implemented | NOT_TESTED | Health Connect ACK 성공 뒤 anchor commit. 실기기 sensor, 권한, 삭제 동작은 미검증 |

## 제품이 가지는 근거 상태

- `PUBLIC_API`는 SDK/API에 정식 경로가 있다는 뜻입니다.
- `UPSTREAM_REPORTED`는 외부 repo가 기기/기능 결과를 보고한 사실입니다.
- `REPOSITORY_SAMPLE`은 코드가 존재한다는 뜻이며 동작 증명이 아닙니다.
- `REPRODUCED_LAB`은 이 프로젝트에서 로컬 테스트를 재현하고 조건을 고정한 뒤에만 사용합니다.
- `REPRODUCED_WATCH_GALAXY`는 Series 7 GPS와 Galaxy에서 end-to-end 기록을 남긴 뒤에만 사용합니다.
- `BLOCKED`는 특정 권한/기술/권리 제약이 확인된 경우 원인을 같이 기록합니다.
- `NOT_TESTED`에는 장비, 인증서, 계정, 권한 등 남은 의존성을 씁니다.
