# WatchLink

Apple Watch Series 7과 Galaxy를 직접 연결하는 Android 앱과 독립 watchOS 앱입니다. Android 화면은 V7에서 기기 중심 홈과 Apple Watch 앱의 간결한 그룹 구성을 참고해 개편했습니다. 실제 기능과 OS 권한은 WatchLink 화면에서 관리하며, iPhone test peer는 제품 기능이 아닌 BLE 개발 도구입니다.

## 현재 상태

| 항목 | 상태 |
|---|---|
| Android v0.7.9 빌드 및 전체 자동 검사 | 완료 · Android JUnit 105개 · 에뮬레이터 UI 7개 · Swift fixture 43개 · relay/transport 38개 |
| watchOS 앱 컴파일 | 완료 |
| iPhone test peer SwiftUI 빌드 | 완료 |
| Python protocol/relay local harness | 완료 |
| Galaxy 탐색 구조 | 기기 중심 내 시계 홈, 설정 기반 기능·호환성 접근 |
| V7 EchoPods-informed Android redesign | 기기 홈·스타라이트 외형·로컬 페이스 미리보기·유리 컴포넌트 적용 |
| V5 기능 추적 UI | 83개 항목 검색·상태 필터·기술 제한 상세를 원본 기능표에서 생성 |
| 건강 기록 내보내기 | Health Connect 허용 기록 중 최근 30일을 사용자가 고른 로컬 CSV 파일로 저장 |
| V7 local photo flow | Android Photo Picker, peer-scoped crop, delete, no broad media permission |
| 앱 안 업데이트 확인·다운로드·설치 흐름 | 공개 Release 연결, APK 다운로드·SHA-256 확인 통과 |
| 공개 Android Release | 0.7.9 · versionCode 20 · 이전 공개 APK와 서명 인증서 일치 |
| 릴리스 변경 사항 | [v0.7.9 notes](docs/RELEASE_NOTES_0.7.9.md) |
| V5 기능 추적 UI | 83개 기능 상태 · 초록/주황/빨강 표기 · 검색·상세 펼치기 |
| V5 local 개발 버전 | 0.7.9 · versionCode 20 |
| 새 Galaxy 화면 렌더 확인 | Android 에뮬레이터에서 홈 화면 캡처 확인 |
| iPhone 13 mini 연결 | Xcode USB 페어링 및 실기기 화면 확인 |
| iPhone 기본 Watch 앱 참고 | 실제 화면 열어 내 시계 초기 설정, 페이스 갤러리, 발견하기 확인 |
| iPhone test peer | 개발용 앱 설치·실행 확인. Galaxy 제품 사용 흐름에는 포함하지 않음 |
| iPhone peer와 실제 Galaxy BLE 연결 | 실기기 BLE/SAS/ping 검증 전 |
| Galaxy와 Series 7 GPS BLE 연결 | 실기기 장시간 연결과 재연결 확인 전 |
| HealthKit 및 Samsung Health 화면 반영 | 실기기 확인 전 |
| 실제 SIM 통화 제어 | 실기기 확인 전 |
| Apple Watch 서명 및 설치 | 실제 Watch 연결 전 |

## 들어 있는 기능

- BLE 연결 상태, 마지막 통신 시간, Galaxy/워치 배터리 및 충전 상태 표시
- iPhone companion 없이 실행하는 watchOS 앱과 Galaxy 직접 BLE 연결, 끊김 뒤 재광고·재연결 경로
- 직접 선택한 Android 앱의 알림 미러링
- 원본 알림이 실제 자유 입력 RemoteInput을 제공할 때의 답장과 Android 알림 미루기
- Galaxy에서 편집하는 워치 빠른 답장 문구와 작은 알림 이미지 전달
- SAS로 인증한 현재 peer 주소만 Android Companion Device 시스템 등록에 넘기며 등록 주소와 Telecom 권한이 모두 확인될 때 통화 상태·제어를 활성화
- 워치에서 확인한 발신 요청을 Galaxy 다이얼러 화면으로 넘김. 자동 발신이나 비상번호 원격 발신은 하지 않음
- Android 14+에서 Telecom이 제공한 통화 오디오 endpoint를 표시하고 선택 요청
- Galaxy WatchLink CameraX foreground 화면의 원격 셔터, 3초·10초 타이머, 전·후면 렌즈
- 현재 MediaSession의 제목·아티스트·앨범 이미지·재생 상태와 Galaxy 음악 음량
- WatchLink 자체 워치 타이머와 사용자 확인형 Galaxy Clock 타이머 handoff
- Galaxy와 워치 배터리·충전 상태 공유, 워치 저전력 및 Galaxy 완충 알림
- HealthKit의 걸음·심박·걷기·달리기 거리·자전거 거리·활동 칼로리·혈중 산소·수면·운동·안정 시 심박·VO₂ max를 Health Connect로 증분 동기화
- HealthKit 변경·삭제를 Health Connect ACK 뒤에 반영하고 원본 ID를 유지해 재전송 중복을 줄임
- Watch HealthKit 화면에서 SDNN과 Apple ECG 분류를 직접 확인하며, user opt-in hourly observer 기반 자동 동기화
- 워치에서 사용자가 직접 시작하는 실제 HealthKit 걷기·달리기·자전거 운동 세션, 종료 후 건강 앱 저장, 연결 시 최대 5초 간격의 Galaxy 실시간 심박 표시
- 운동 경로 별도 선택과 수동 전송, 세션 시간대의 유효 위치를 최대 64개로 줄여 Health Connect에 저장. 자동 동기화에는 위치를 포함하지 않음
- HealthKit 운동·건강 기록의 7일 기본 또는 최대 30일 수동 동기화와 로컬 CSV 내보내기
- 워치 알림 화면에서 Galaxy 원본 알림을 미루거나 Galaxy에서도 지우기
- Health Connect에서 허용된 오늘 걸음·심박·거리·활동 칼로리·혈중 산소·수면·운동·안정 시 심박과 최근 VO₂ max 조회
- 다음 7일 Android 캘린더 일정 제목과 시간 공유
- 도시 검색으로 Open-Meteo 현재 날씨를 조회하고 워치에 공유, 위치 권한은 요청하지 않음
- 주소록에서 사용자가 고른 연락처 최대 20명을 공유하고 Galaxy 발신 확인 요청 및 SMS 작성 handoff
- 선택 권한 기반 최근 통화 최대 10건 공유와 Galaxy Telecom SIM 선택 hint
- WatchLink CameraX 미리보기와 워치 원격 셔터, Pictures/WatchLink에 사진 저장
- Android 미디어 세션의 재생, 일시정지, 이전 곡, 다음 곡 제어
- 버튼을 눌렀을 때 Galaxy 알림 소리를 최대 5초 재생
- 앱 이름 검색과 아이콘이 있는 알림 허용 목록, WatchLink RemoteInput 테스트 알림
- 개인 메시지·연락처·건강 기록·페어링 키를 제외한 진단 텍스트 내보내기
- Health Connect 사용 권한을 고른 경우 최근 30일 건강 기록 CSV 내보내기
- 두 앱 사이의 ECDH 키 합의, 6자리 사용자 확인 코드, AES-GCM 암호화
- Galaxy에서 워치 햅틱 찾기, WatchLink 앱 개인정보 설정 동기화, Android 연결 진단
- GitHub Release 버전 확인과 APK SHA-256·앱 ID·서명 검증, Android PackageInstaller 설치 요청
- 설정에서 Android USB Host와 연결된 USB 장치를 읽기 전용으로 검색. 인터페이스 열기나 firmware upload는 하지 않음

## 꼭 알아둘 점

**매일 iPhone을 들고 다닐 필요는 없습니다.** 첫 활성화와 개발 앱 설치는 iPhone/Xcode로 진행합니다. 이후 WatchLink 워치 앱은 Galaxy의 BLE 서비스에 직접 연결하며 iPhone을 통신 중계기로 쓰지 않습니다. WatchLink 이외의 Apple 시스템 전화·메시지 연동은 Galaxy SIM에 연결되지 않습니다. 자세한 사용 순서와 한계는 [Series 7 GPS Galaxy 전용 사용 안내](docs/GALAXY_ONLY_SERIES7.md)에 있습니다. [Apple Watch 공식 설정 안내](https://support.apple.com/ko-kr/109015)

watchOS 앱은 독립 실행형으로 설정했습니다. 실제 설치에는 Apple 서명이 필요하며, 무료 Personal Team profile은 7일 뒤 만료되어 다시 설치해야 합니다. 상시 사용하는 배포 경로는 Apple Developer Program 서명이 필요합니다. Android APK는 디버그 서명으로 만들어졌으며 Play Store용 릴리스가 아닙니다.

iPhone 13 mini에서 Apple 기본 Watch 앱을 직접 열었습니다. 실제 Apple Watch가 페어링되어 있지 않아 **내 시계**의 최초 페어링 안내만 확인할 수 있었고, **페이스 갤러리**와 **발견하기**는 열렸습니다. 별도로 설치한 WatchLink Test Peer는 개발용 BLE 보조 도구입니다. 제가 제품 앱으로 오해해 iPhone에 설치한 것은 잘못된 해석이었습니다. Galaxy 사용자가 이 peer를 사용할 필요는 없습니다.

시계 앱은 백그라운드 BLE 연결 복원 모드를 포함합니다. Apple은 watchOS 백그라운드 Bluetooth 작업에 실행 횟수와 시간 제한을 둡니다. 앱을 화면에 열어 둔 상황과 하루 종일 알림을 받는 상황은 다를 수 있고, APNs 중계 서버도 없어 지속적인 백그라운드 전달을 보장하지 않습니다. [Apple Watch 백그라운드 작업 안내](https://developer.apple.com/documentation/watchkit/using-background-tasks)와 [Apple의 BLE 백그라운드 발표](https://developer.apple.com/videos/play/wwdc2022/10135/)를 참고하세요.

워치 마이크와 스피커로 Galaxy SIM 통화를 전달하지 않습니다. 전화 탭은 Galaxy 통화의 수락, 거절, 종료를 요청합니다. Android가 실제 근처 워치를 Companion Device로 등록하고 전화 제어 권한을 부여해야 합니다. 기기 선택 화면에 Apple Watch가 보이지 않으면 통화 기능은 사용할 수 없습니다. BLE 알림과 음악 기능은 이 권한과 별도로 시험합니다.

현재 Android가 제공하는 BLE API 확인과 실제 WatchLink peer 연결을 구분합니다. **건강** 화면의 기능 목록에는 각 기능의 상태와 근거 범위를 표시합니다. 통화 음성은 GATT 연결로 전달되지 않으며, Apple 순정 Watch 설정은 WatchLink 앱에서 바꾸지 않습니다. Companion Device 권한을 얻어도 실제 Watch와의 통화 제어 성공을 뜻하지 않습니다.

Apple Watch Companion, AWACTIWOW, Cross, OpiConnect 등 비슷한 upstream 저장소를 확인했습니다. 저장소별 기기 보고를 Series 7 GPS/Galaxy 실험 결과로 간주하지 않았고 라이선스 조건도 확인했습니다. 프로젝트 코드를 복사하지 않고, 참고 범위와 검증 차이를 [upstream 감사](docs/UPSTREAM_AUDIT.md)에 남겼습니다.

Samsung Health가 Health Connect 기록을 읽어 표시하는지는 앱 권한 및 기기별 설정에 따라 달라집니다. 현재 상태 메시지는 Health Connect 저장 결과를 나타냅니다.

캘린더 공유는 사용자가 권한을 승인한 뒤 다음 7일의 최대 8개 일정 제목과 시간을 전송합니다. 날씨 화면은 도시 이름과 선택 좌표를 Open-Meteo에 요청하고, 연락처 화면은 Android 선택기에서 고른 번호만 WatchLink 연결로 보냅니다. 카메라 셔터는 Galaxy에서 WatchLink 카메라 화면을 열어 둔 동안 사용할 수 있고 사진은 Pictures/WatchLink에 저장됩니다. 이 기능들은 Galaxy와 Series 7 GPS 실기기에서 아직 확인하지 않았습니다. Samsung Camera 앱 제어, 운영 APNs relay, Galaxy SIM 통화 오디오 전달은 지원되지 않습니다. 건강 기록 수동 동기화는 7일 기본 및 30일까지 선택 가능하고 수면 단계마다 별도 Health Connect session을 씁니다.

## 바로 빌드하기

### Android

macOS에 Android Studio와 Android SDK가 설치되어 있어야 합니다.

프로젝트 루트에서 `./scripts/test.sh`를 실행하면 Android APK를 포함한 전체 자동 검사가 실행됩니다. 이 스크립트는 Android Studio JBR 경로를 확인해 Gradle을 실행합니다. Android Studio에서 `android/`를 열어 Build/Run을 눌러도 됩니다.

APK는 `android/app/build/outputs/apk/debug/app-debug.apk`에 생성됩니다. USB 디버깅을 켠 Galaxy에 설치하려면 다음을 실행합니다.

ADB를 직접 사용할 경우 `./scripts/doctor.sh`가 출력하는 Android SDK 경로 아래 `platform-tools/adb install -r <APK 경로>`를 실행합니다. 기본 셸에서 `adb` 또는 Java를 찾지 못하면 전체 검사 스크립트에서 APK를 먼저 만들고 Android Studio 설치 경로를 확인하세요.

ADB 연결을 쓰지 않으면 APK를 Galaxy로 옮겨 직접 설치할 수 있습니다. Android가 요청할 때 해당 파일 관리자에 앱 설치 권한을 허용해야 합니다.

### 앱 안에서 업데이트하기

Galaxy 앱의 **내 시계 → 설정 → 앱 업데이트**에서 새 버전을 직접 확인할 수 있고, 앱을 열 때 12시간 간격으로 확인합니다. 새 APK는 앱 안에서 내려받아 package ID, versionCode, 현재 설치본과의 서명 일치 여부를 검사한 뒤 Android `PackageInstaller`로 넘깁니다. 설치 승인과 최초의 **이 앱에서 설치 허용** 설정은 Android 시스템 화면에서 사용자가 직접 해야 합니다.

업데이트 저장소는 [blossom0948/WatchLink](https://github.com/blossom0948/WatchLink)이며 최신 [v0.7.9 Release](https://github.com/blossom0948/WatchLink/releases/tag/v0.7.9)에 APK를 게시했습니다. 새 APK는 최초 설치에 사용한 것과 같은 서명 키로 빌드되어야 합니다. 키가 다르면 앱이 업데이트를 중단합니다. 자세한 배포 형식과 제한은 [앱 업데이트 안내](docs/APP_UPDATES.md)에 있습니다.

### watchOS

```sh
cd apple
xcodebuild -project WatchLink.xcodeproj \
  -scheme WatchLinkWatch \
  -configuration Debug \
  -destination 'generic/platform=watchOS Simulator' \
  CODE_SIGNING_ALLOWED=NO build
```

이 명령은 Apple 서명 없이 컴파일만 합니다. 실제 워치에 설치할 때는 Xcode 프로젝트의 `PRODUCT_BUNDLE_IDENTIFIER`를 본인에게 고유한 값으로 바꾸고 Signing & Capabilities에서 Apple 개발 팀을 선택해야 합니다. Xcode에서 페어링된 워치를 대상으로 실행해 설치하고, 해당 워치에서 WatchLink를 엽니다.

현재 개발 Mac에는 watchOS Simulator 런타임이 없습니다. 따라서 워치 화면과 실기기 CoreBluetooth 동작은 아직 실행 검증되지 않았습니다.

### 워치 도착 전 iPhone BLE peer

`apple/WatchLinkTestPeer.xcodeproj`는 워치 도착 전 Galaxy BLE 서버를 확인하는 선택 개발 도구입니다. Galaxy 제품을 설치하거나 평소 사용하는 데 필요하지 않습니다. Android 화면의 새 구조는 전체 빌드와 단위 테스트를 통과했고 홈 화면을 에뮬레이터에서 캡처했습니다. 에뮬레이터 화면은 BLE 또는 Galaxy·Apple Watch 연결을 검증하지 않습니다.

1. Galaxy에 APK를 설치하고 WatchLink 앱에서 **워치 연결 시작**을 누릅니다.
2. iPhone에서 `WatchLinkTestPeer`를 실행하고 **Galaxy 검색**을 누릅니다.
3. 두 앱이 같은 6자리 SAS를 표시하면 각 화면에서 별도로 승인합니다.
4. **암호화 ping 보내기**를 누르고 iPhone 진단 기록에서 Android ACK를 확인합니다.
5. 알림을 확인하려면 Galaxy에서 알림 접근을 허용하고 테스트할 앱 하나만 선택합니다.

이 peer는 `battery`, 통화, 건강 데이터를 위조해 보내지 않습니다. 실제 Galaxy app-level BLE와 암호화 ping/ACK만 확인합니다. Series 7 GPS 연결, Apple 초기 설정, watchOS background behavior를 증명하지 않습니다.

## 첫 연결 순서

1. Apple 공식 절차로 워치를 활성화하고 iPhone에 페어링합니다.
2. 위의 Xcode 안내에 따라 WatchLink를 워치에 설치합니다.
3. Galaxy에 Android APK를 설치하고 WatchLink를 엽니다.
4. **내 시계**에서 BLE 권한을 허용하고 **워치 연결 시작**을 누릅니다.
5. 워치에서 WatchLink를 열어 Galaxy를 검색하게 둡니다.
6. 양쪽에 나타난 6자리 코드가 같은지 눈으로 확인하고 두 기기에서 승인합니다.
7. **내 시계**에서 **알림** 설정을 열고 알림 접근과 전달할 앱을 선택합니다.
8. 건강 기록을 사용할 때는 **내 시계 → 건강**에서 Health Connect 9개 항목의 권한을 선택합니다. 워치의 **건강 동기화** 화면에서도 HealthKit 읽기 권한을 허용하고 7일 기본 또는 30일 기간을 골라 동기화합니다.
9. 전화 제어가 필요하면 **내 시계 → 전화**에서 권한과 동반 기기 지원 상태를 확인합니다.

연결 정보를 지우면 삭제는 누른 기기에만 적용됩니다. 양쪽 모두에서 정보를 삭제하면 다음 연결에서 양쪽 확인을 다시 해야 합니다.

## 검증 스크립트

```sh
./scripts/doctor.sh
./scripts/test.sh
```

`test.sh`는 Android 빌드/단위 테스트, watchOS 및 iOS Simulator compile, Swift와 Kotlin이 공유하는 pairing vector, Python message/fragment/dedup/TTL/local relay tests를 실행합니다. iOS Simulator와 local relay는 실제 BLE radio/APNs를 시험하지 않습니다.

로컬 relay stub만 확인하려면 프로젝트 루트 기준으로 `python3 -m relay.server`를 실행합니다. stub은 `127.0.0.1:8765`에만 바인딩되고 메모리에 암호문 fixture만 보관합니다. APNs를 보내지 않으며 Android/iPhone 앱에서 사용하는 production relay도 아닙니다. TLS나 인증을 포함하지 않아 외부 네트워크에 공개하면 안 됩니다.

## 문서

- [현재 구현 범위와 미검증 사항](docs/STATE.md)
- [V5 전체 83개 기능 추적표](docs/FEATURE_MATRIX.md)
- [설치 및 워치 도착 후 점검 순서](docs/SETUP.md)
- [환경 기록](docs/ENVIRONMENT.md), [참고 프로젝트 감사](docs/UPSTREAM_AUDIT.md)
- [기능별 근거](docs/CAPABILITIES.md), [테스트 매트릭스](docs/TEST_MATRIX.md)
- [iPhone 없는 설정 연구](docs/IPHONE_FREE_RESEARCH.md), [Telephony 연구](docs/TELEPHONY_LAB.md)
- [건강 데이터 mapping](docs/HEALTH_MAPPING.md), [다음 단계](docs/NEXT_STEPS.md)
- [보안과 개인정보 처리](docs/SECURITY.md)
- [EchoPods 방향을 참고해 독립적으로 구현한 WatchLink 디자인 시스템](docs/DESIGN.md)
- [Android 앱 업데이트 배포 형식과 서명 제한](docs/APP_UPDATES.md)
- [빌드 및 자동 검증 기록](docs/TEST_RESULTS.md)
- [와이어 프로토콜](docs/PROTOCOL.md)

