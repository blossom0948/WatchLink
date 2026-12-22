# 기능별 capability와 근거

## V8 branch additions

- **Durable app BLE path** — SQLite/Keystore Android outbox and Keychain/file-protected watchOS outbox are compiled into both native targets. Message-ID receipt, ATT completion and typed function response are distinct. Android test coverage and generic Watch compilation passed; physical pair/reconnect is NOT_RUN.
- **Notification actions and content** — source-owned PendingIntent revalidation, semantic mark-read request, filter-first snapshot, MessagingStyle fallback and capped public notification images are implemented. The source app's final read state and real OEM PendingIntent callbacks are not verified.
- **Apple face import** — Android SAF → hash-verified encrypted BLE chunks → explicit watchOS ClockKit user import callback. Export, active-face read/change and physical Apple import are not implemented or tested.
- **Durable relay server** — loopback-only SQLite HTTP test server has per-peer opaque queues, cursor ACK, TTL, credential hashes, file permissions and fake provider coverage. There is no app-side relay client or APNs integration, and it must not be exposed outside loopback.

상태는 `EngineContracts.kt`의 enum 값과 일치합니다. `SUPPORTED`는 해당 Android public API를 현재 환경에서 쓸 수 있다는 뜻일 수 있고, Series 7 GPS end-to-end 성공을 의미하지 않습니다. 각 항목의 범위와 근거를 함께 봐야 합니다.

모든 V5 기능은 ID별로 [FEATURE_MATRIX.md](FEATURE_MATRIX.md)에 기록했습니다. 이 matrix는 83개 항목 전체에 대상, 전제, 실패 이유, 대안, 검증 범위와 현재 전송 경로를 붙입니다.

| 기능 | 현재 상태 | 증거 수준 | 성공 범위 / 미확인 사항 |
|---|---|---|---|
| Android BLE advertiser/GATT API | 기기 API 검사에 따라 사용 가능 / 권한 필요 / unsupported | PUBLIC_API | WatchLink 앱 peer는 아직 실제 iPhone peer와 측정하지 않음 |
| Galaxy ↔ iPhone test peer BLE | NOT_TESTED | NOT_TESTED | peer target은 추가. 개발자 서명 및 두 물리 기기 실행이 남음 |
| Android USB Host API | 지원 여부·장착 기기 수 진단 | PUBLIC_API | 설정 화면에서 USB vendor/product ID와 인터페이스 수를 다시 검색. 외장 dongle interface는 열지 않음. native watch protocol 실행 없음 |
| Galaxy ↔ Apple Watch Series 7 GPS BLE | NOT_TESTED | NOT_TESTED | Series 7 GPS와 사용자 Galaxy의 실기기 장시간 연결 시험 필요 |
| Apple 최초 설정/재설정 | REQUIRES_IPHONE | PUBLIC_API | Apple 공식 iPhone 경로 유지. 독립 초기화 성공 미주장 |
| Apple Watch 시스템 설정 제어 | BLOCKED | BLOCKED | 공개 앱 API로 밝기·집중 모드·Wi-Fi·페어링·초기화 변경 불가. WatchLink 자체 설정만 변경 |
| Android notification listener/RemoteInput | 권한 및 원본 action 필요 | PUBLIC_API | 선택 앱에 대해 실제 기기 확인 필요. 모든 앱의 답장 보장 불가 |
| 알림 사진/아이콘과 MessagingStyle | Android public picture Icon/Bitmap, large Icon and `EXTRA_MESSAGES` | PUBLIC_API | 최근 3개 text, 1,000자, 256 px 및 JPEG 3,000 byte 이하. Arbitrary attachment URI는 제외. 실기기 알림 표시 미검증 |
| Watch 빠른 답장 편집 | WatchLink settings protocol | REPOSITORY_SAMPLE | Galaxy에서 최대 3개, 각각 최대 24자로 편집해 워치에 동기화. RemoteInput action 필요하며 실기기 미검증 |
| 통화 수락·거절·종료 | `MANAGE_ONGOING_CALLS` 및 association 조건 | PUBLIC_API | API 권한 상태만으로 실제 Watch 제어를 보장하지 않음 |
| Galaxy 통화 상태 앱 화면 | CallBridge가 전달한 상태 | PUBLIC_API | 현재 통화의 이름 또는 마스킹 번호와 수락·거절·종료 요청을 표시. 실기기 통화 검증 전 |
| 통화 오디오 endpoint 표시 | Android `InCallService` endpoint/audio state | PUBLIC_API | Galaxy의 endpoint 유형을 앱과 워치에 표시. 오디오 전달은 하지 않으며 실제 SIM call 미검증 |
| Android 14+ 통화 endpoint 변경 | `onAvailableCallEndpointsChanged`와 `requestCallEndpointChange` | PUBLIC_API | Telecom이 현재 call에서 제시한 endpoint ID만 선택 가능. 실제 Galaxy 통화에서 목록 표시와 변경 결과는 미검증 |
| 통화용 Companion Device binding | `CompanionDeviceManager`와 현재 authenticated BLE peer 주소 | REPOSITORY_SAMPLE | 과거의 임의 `.*` 이름 필터와 전체 association 판정을 제거. 현재 BLE peer MAC을 정확히 지정하는 사용자 동의 흐름을 구현. Watch discovery/association 및 Telecom 동작은 실기기 미검증. exact address가 등록되지 않으면 UI call controls 비활성 |
| 워치 확인 발신 handoff | Galaxy `ACTION_DIAL` 및 Telecom 긴급 번호 판정 | PUBLIC_API | 워치에서 확인 후 Galaxy 다이얼러 화면을 열고 최종 확인은 Galaxy 사용자가 수행. service code/알려진 emergency number는 거절. 자동 CALL_PHONE 미사용 |
| CameraX 렌즈와 타이머 | Android CameraX foreground API · BLE 명령 allowlist | PUBLIC_API | 0·3·10초, 전면·후면 렌즈를 구현. foreground와 존재하는 렌즈 필요. 실기기 미검증 |
| 미디어 상태와 볼륨 | Android MediaSessionManager · AudioManager | PUBLIC_API | 제목·아티스트·앨범·재생 상태·96px 이하 JPEG·음악 스트림 volume을 표시. 알림 접근과 활성 세션 필요 |
| WatchLink 독립 타이머 | watchOS UserNotifications | PUBLIC_API | WatchLink 자체 타이머만 제공. native Clock alarm integration 아님 |
| 워치 배터리 충전 상태 및 저전력 알림 | Watch battery API와 Galaxy local notification | PUBLIC_API | 충전 상태 전달과 15% 이하 단발 알림을 구현. 알림 권한과 실기기 이벤트는 미검증 |
| Galaxy 홈 화면 워치 배터리 위젯 | Android AppWidget · BLE battery telemetry | REPOSITORY_SAMPLE | 최신 15분 이내 보고만 숫자로 표시. 알림 없이도 신규 telemetry 직후 갱신. Launcher에서 실제 외형은 미검증 |
| Galaxy 배터리 공유/저전력 알림 | Android `ACTION_BATTERY_CHANGED` → encrypted BLE `phone_battery` → WatchLink | PUBLIC_API | charge level/state forwarded; WatchLink low/full notices require notification permission. Configurable thresholds and physical transition verification remain |
| V5 83개 기능 호환성 UI | 원본 Markdown → checked-in JSON asset → Compose 검색/필터 | REPOSITORY_SAMPLE | 각 ID의 상태, 요구 권한, 구현 경로, 제한, 증거를 앱에서 볼 수 있음. 기능 성공과 실기기 검증 여부를 구분 |
| Health Connect 최근 30일 CSV | 사용자 선택 SAF 파일 + 9 record class 읽기 권한 | PUBLIC_API | 허용 항목만 내보냄. 파일은 로컬 저장이며 원격 전송 없음. 30일보다 오래된 기록은 이 내보내기에 미포함 |
| Watch → Galaxy Clock 타이머 | Android `AlarmClock.ACTION_SET_TIMER` + Galaxy notification tap | PUBLIC_API | Watch duration is carried over authenticated BLE. Galaxy Clock starts only after the user taps the notification. No alarm permission bypass or auto-launch |
| Watch model/OS information | WatchKit `WKInterfaceDevice` → encrypted `device_info` → Galaxy UI | PUBLIC_API | Public name/model/system/screen values are sent after pairing. Hardware identifiers and finish are not inferred. Physical values remain unverified |
| Watch 발신 요청 | Android 알림·dial intent 필요 | PUBLIC_API | Galaxy에서 알림을 누르고 사용자가 번호/SIM을 확인해야 함. 앱이 자동 발신하지 않음 |
| Watch에서 Galaxy SIM 양방향 오디오 | BLOCKED | BLOCKED | 현재 GATT 프로토콜에는 HFP 오디오가 없고 watchOS 앱으로 Galaxy SIM audio route를 만드는 공개 경로가 없음 |
| Health Connect 걸음·심박·거리·활동 칼로리·SpO₂·수면·운동·안정 시 심박·VO₂ max 읽기/쓰기 | provider와 항목별 권한 필요 | PUBLIC_API | Android 오늘 화면에서 아홉 record class를 권한별 읽음. Samsung Health UI 반영 미확인 |
| HealthKit 증분·삭제 동기화 | Watch 앱 권한 필요 | PUBLIC_API | 기본 7일, 사용자가 선택하면 최대 30일을 10개 항목(걷기·달리기 거리와 자전거 거리는 별도 source)과 9개 Health Connect record class로 동기화. 7일/30일 별도 anchor, 경로는 선택 동기화에서 최대 64개 지점. 유형별 최대 500개 change, 최대 8개 BLE 메시지 in-flight, ACK 뒤에만 anchor 저장 |
| HRV SDNN 및 ECG 분류 | Watch HealthKit 읽기 동의 | PUBLIC_API | Watch 화면에서 사용자가 직접 읽기 요청. SDNN 밀리초와 마지막 ECG 분류를 Apple HealthKit 값 그대로 표시하며 Galaxy Health Connect에는 전송하지 않음 |
| Watch 실제 운동 세션과 Galaxy 실시간 심박 | Watch HealthKit 운동 저장 동의 · workout-processing · 연결된 BLE | PUBLIC_API | 워치에서 시작/정지하는 HealthKit 운동 세션을 저장하고 현재 BPM을 최대 5초 간격으로 Galaxy Health 화면에 전달. Health Connect나 서버에 실시간 샘플은 저장하지 않음 |
| 자동 건강 동기화 | Watch HealthKit background-delivery entitlement · 사용자 opt-in | PUBLIC_API | 시간 단위 observer와 연결 시 anchored sync. OS가 깨우는 시각·횟수를 제한하며 실기기 결과 미검증 |
| 안정 시 심박 및 VO₂ max | HealthKit과 Health Connect 1.1.0 권한 필요 | PUBLIC_API | 안정 시 심박은 BPM, VO₂ max는 ml/kg/min. 실제 샘플과 Samsung Health 반영은 미검증 |
| Android Calendar Provider 일정 조회 | `READ_CALENDAR`를 사용자가 승인해야 함 | PUBLIC_API | 다음 7일에서 최대 8개 제목/시각을 워치로 보냄. 실기기 데이터 확인 전 |
| Open-Meteo 도시 검색 및 현재 날씨 | 도시 검색 API 사용 | PUBLIC_API | 수동 도시 선택과 새로고침, 위치 권한 없음. 네트워크/지역 응답은 실기기 확인 전 |
| Android 연락처 선택기 | 사용자가 ACTION_PICK에서 전화번호를 선택 | PUBLIC_API | 전체 주소록 권한 없이 최대 20개 공유. 워치 발신은 Galaxy 확인 알림으로 요청 |
| 새 문자 작성 handoff | Android `ACTION_SENDTO` · 사용자 확인 | PUBLIC_API | 워치에서 작성해 Galaxy SMS composer로 전달. WatchLink는 SEND_SMS 권한을 요청하지 않으며 메시지는 자동 전송하지 않음 |
| Galaxy 최근 통화 공유 | `READ_CALL_LOG` · 별도 공유 버튼 | PUBLIC_API | 최근 7일 최대 10건을 local read, 사용자가 눌렀을 때만 워치로 전송. Google Play permission policy may apply |
| Galaxy SIM 계정 선택 | `READ_PHONE_STATE` · Telecom `PhoneAccountHandle` | PUBLIC_API | 사용자가 한 call-capable account를 선택하고 ACTION_DIAL extra로 전달. OEM dialer can ignore the hint |
| WatchLink Galaxy CameraX 원격 셔터 | `CAMERA` 권한과 WatchLink 카메라 화면 foreground 필요 | PUBLIC_API | Watch 셔터 요청, MediaStore 저장, BLE response 구현. 실제 Galaxy 카메라 테스트 전. Samsung Camera 앱은 제어하지 않음 |
| Android → Watch 햅틱 찾기 | 앱 BLE 연결 필요 | PUBLIC_API | 워치에서 notification haptic 요청 후 결과 회신. 손목에서 감지되는지는 미검증 |
| WatchLink 알림 개인정보 설정 | 양쪽 앱 페어링 시 동기화 | PUBLIC_API | 앱 내부 숨김 설정만 적용. Apple Watch 시스템 설정은 변경하지 않음 |
| Galaxy 로컬 데이터 삭제 | 앱 설정에서 확인 후 실행 | PUBLIC_API | 앱 연결 키와 로컬 설정·미리보기를 삭제. Android 시스템 권한과 Watch 앱 데이터는 각 시스템/워치에서 별도 관리 |
| 워치 저전력 알림 임계값 | Galaxy 앱 설정 5–30% | PUBLIC_API | 충전 중은 알림을 억제하고, 충전 또는 임계값+7% 회복 시 다음 경고를 준비 |
| HealthKit 실기기 수집 | NOT_TESTED | NOT_TESTED | Series 7 GPS 실기기 및 HealthKit consent 필요 |
| watchOS 백그라운드 BLE alert | 구현·기기 미검증 | PUBLIC_API | SwiftUI bluetoothAlert task 등록. Apple은 background scan/timely alert 합산 최대 5회/rolling 24h 제한을 문서화 |
| Samsung Health 최종 데이터 반영 | NOT_TESTED | NOT_TESTED | Health Connect write ACK로 판정하지 않음 |
| APNs relay delivery | BLOCKED | BLOCKED | Local stub은 APNs를 보내지 않음. Apple push entitlement, APNs credential, TLS endpoint, app integration 필요 |
| 앱 재시작 뒤 BLE 재전송 중복 억제 | 양 앱에 지속형 ID ledger 구현 | REPOSITORY_SAMPLE | 최대 16,384개 message ID와 만료만 저장. Android/Swift 시험은 포함되며 실기기 강제 종료·재부팅은 미검증 |
| BLE와 relay 경로 전환 및 cross-path dedup | Python deterministic harness 재현 | REPRODUCED_LAB | 11개 Python test 중 fake BLE 실패→relay→ACK case가 통과. 실제 APNs·relay가 없어 Android/watchOS 앱에 연결되지 않음 |
| Health incremental anchor/deletion | implemented | NOT_TESTED | Health Connect ACK 성공 뒤 anchor commit. 실기기 sensor, 권한, 삭제 동작은 미검증 |

## V7 visual and local preview behavior

| Surface | Current behavior | Boundary |
|---|---|---|
| Watch product hero | Generated Series 7 41 mm Starlight aluminum render and WatchLink face layer | User-selected appearance; not Apple product photography and not a hardware/finish detector |
| Watch battery ring | Fresh telemetry only, green/low-battery color, unknown state when sample is missing or older than 15 minutes | Physical Series 7 telemetry was not available in this build session |
| Watch identity fields | Name, model, localized model, watchOS version, screen bounds, and scale from public `WKInterfaceDevice` fields | Values are surfaced as reported and screen size is not used to infer generation, finish, GPS, or cellular |
| Apple face preview | WatchLink-native digital preview or last user-selected screenshot | Does not read or change the active Apple Watch system face |
| Photo selection and crop | Photo Picker, local re-encoding, crop controls, delete action, internal app storage scoped by trusted pairing identity | No broad photo-library permission and no upload path |
| Media volume slider | Accessibility-range slider connected to Android `AudioManager` music stream | Device policy or fixed-volume hardware may reject a volume change |
| Glass controls | Android Backdrop blur/lens treatment on small controls with solid content surfaces | Android rendering is not Apple's SwiftUI Liquid Glass API |

Apple documents public [WKInterfaceDevice properties](https://developer.apple.com/documentation/watchkit/wkinterfacedevice) and the [CLKWatchFaceLibrary importer](https://developer.apple.com/documentation/clockkit/clkwatchfacelibrary). The latter imports `.watchface` files and does not expose the active system face.

## 제품이 가지는 근거 상태

- `PUBLIC_API`는 SDK/API에 정식 경로가 있다는 뜻입니다.
- `UPSTREAM_REPORTED`는 외부 repo가 기기/기능 결과를 보고한 사실입니다.
- `REPOSITORY_SAMPLE`은 코드가 존재한다는 뜻이며 동작 증명이 아닙니다.
- `REPRODUCED_LAB`은 이 프로젝트에서 로컬 테스트를 재현하고 조건을 고정한 뒤에만 사용합니다.
- `REPRODUCED_WATCH_GALAXY`는 Series 7 GPS와 Galaxy에서 end-to-end 기록을 남긴 뒤에만 사용합니다.
- `BLOCKED`는 특정 권한/기술/권리 제약이 확인된 경우 원인을 같이 기록합니다.
- `NOT_TESTED`에는 장비, 인증서, 계정, 권한 등 남은 의존성을 씁니다.
