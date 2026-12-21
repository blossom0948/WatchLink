# 설치 및 워치 도착 후 점검

## 지금 가능한 준비

1. Galaxy에 `android/app/build/outputs/apk/debug/app-debug.apk`를 설치합니다.
2. WatchLink를 열어 **연결** 화면이 표시되는지 확인합니다.
3. 알림 기능을 쓸 예정이면 Android 설정에서 알림 접근을 허용합니다. 처음에는 어떤 앱도 선택하지 말고, 필요한 앱만 **알림** 탭에서 켭니다.
4. **건강** 탭에서 Health Connect 사용 가능 여부와 빈 기록 상태를 확인합니다. 워치 데이터가 오기 전에는 기록을 만들지 않습니다.
5. **설정** 탭에서 알림 개인정보 옵션과 현재 권한 상태를 확인할 수 있습니다.

### 워치 없이 Galaxy BLE 확인

1. `apple/WatchLinkTestPeer.xcodeproj`를 Xcode에서 엽니다.
2. `WatchLinkTestPeer` target에서 Apple development team과 고유 bundle identifier를 설정합니다.
3. iPhone 13 mini에 앱을 서명·실행합니다. Generic iOS Simulator는 CoreBluetooth radio test가 아닙니다.
4. Galaxy에서 WatchLink 앱 연결을 시작하고 iPhone peer에서 **Galaxy 검색**을 누릅니다.
5. 양쪽 SAS가 같을 때만 각각 승인하고 **암호화 ping 보내기**를 눌러 ACK를 확인합니다.

이 test peer는 실제 Galaxy BLE peripheral과 WatchLink 메시지 암호화를 확인할 수 있지만 Apple Watch Central 동작을 대체하지 않습니다.

## 워치 최초 활성화와 앱 설치

WatchLink는 공장 초기 상태 워치를 설정하지 않습니다. Apple Watch는 먼저 정상적인 Apple 설정 절차로 iPhone과 페어링해야 합니다. WatchLink는 별도의 watchOS 실행 파일이므로 Galaxy APK만 설치해서는 워치 기능이 실행되지 않습니다. 현재 WatchLink Watch 앱은 App Store에 공개되지 않았기 때문에, 개발 빌드는 Xcode 서명으로 Apple Watch에 설치해야 합니다. 공개 앱은 Watch App Store나 페어링된 iPhone의 Watch 앱을 통해 설치할 수 있습니다. WatchLink watchOS target은 watch-only이고 독립 실행 속성이 켜져 있어 일상적인 BLE 기능에 별도 WatchLink iPhone 앱을 요구하지 않습니다.

Xcode 설치 방법

1. `apple/WatchLink.xcodeproj`를 엽니다.
2. `WatchLinkWatch` target에서 `dev.watchlink.watch`를 개인 계정에서 사용할 고유 bundle identifier로 바꿉니다.
3. Signing & Capabilities에서 개발 팀을 선택합니다.
4. Xcode Device Hub에서 Apple Watch를 Mac에 페어링하고 Developer Mode를 확인합니다. 현재 watchOS에서는 iPhone을 Mac에 계속 유선 연결해 둘 필요가 없습니다.
5. Apple Watch를 WatchLinkWatch scheme의 실행 대상으로 선택하고 빌드·실행합니다.
6. 워치 앱의 WatchLink를 열어 둔 채 다음 연결 단계를 진행합니다.

Apple 개발 계정, Apple Watch UDID 등록 및 Background Delivery entitlement가 현재 provisioning profile에 포함되어야 실제 설치가 됩니다. 이 저장소의 generic watchOS 빌드는 서명된 설치용 앱이 아닙니다. Apple App Store에서 앱을 내려받는 설치와 로컬 개발 빌드는 서로 다른 경로입니다. [Apple Xcode 실기기 실행 안내](https://developer.apple.com/documentation/xcode/running-your-app-on-simulated-or-physical-devices)

## BLE 페어링

1. Galaxy에서 WatchLink를 열고 **워치 연결 시작**을 누릅니다.
2. Bluetooth 연결과 주변 기기 권한을 허용합니다.
3. 워치 앱을 전면에 열고 `Galaxy 검색 중` 상태를 기다립니다.
4. 두 앱의 6자리 코드가 정확히 같은지 확인합니다.
5. Galaxy에서 **코드가 같습니다 · 연결 승인**을 누르고, 워치에서도 같은 코드임을 확인합니다.
6. 양쪽에 앱 연결됨 상태와 마지막 통신 시간을 확인합니다.

연결이 안 되면 두 앱을 전면에 열고 Bluetooth를 켠 상태에서 다시 시도합니다. 중복 연결을 정리하려면 먼저 Galaxy 연결을 중지한 뒤 워치 앱을 다시 엽니다.

## 알림

1. Galaxy의 **알림 접근 설정 열기**를 누릅니다.
2. Android 설정에서 WatchLink 알림 접근을 허용합니다.
3. 필요한 앱만 선택합니다.
4. 테스트 메시지를 해당 앱에서 보냅니다.
5. 워치의 **알림 · 답장**에서 알림을 확인합니다.
6. 원본 알림에 답장 입력이 있을 때만 답장 버튼이 나타납니다. 인증을 요구하는 앱은 Galaxy 잠금 상태에서 답장을 막습니다.

## 전화 제어

1. 전화 탭에서 실제 주변 기기 선택을 시작합니다.
2. 목록에 Apple Watch가 보이면 워치를 선택합니다.
3. WatchLink가 Android Companion Device로 등록되었고 Telecom 권한이 허용됐는지 확인합니다.
4. 실제 통화가 없을 때는 서비스 상태가 대기 중일 수 있습니다.
5. 실제 SIM 통화로 수락, 거절, 종료를 각각 검증합니다.
6. **SIM 선택**을 누르고 권한을 허용하면 전화 가능 계정 목록에서 발신 SIM을 지정할 수 있습니다. 제조사 다이얼러가 선택 hint를 무시할 수 있습니다.
7. 워치에서 번호를 입력해 발신을 요청하면 Galaxy에 확인 알림이 옵니다. 알림을 누른 뒤 Galaxy 전화 앱에서 번호와 SIM을 확인하고 직접 발신합니다. 비상번호는 이 요청 경로에서 거부합니다.
8. 최근 통화 공유는 `READ_CALL_LOG` 권한을 별도로 선택한 뒤 **최근 통화를 워치로 공유**를 눌러야 최대 10건이 전송됩니다.
9. 연락처 상세에서 문자를 작성하면 Galaxy 알림이 옵니다. 알림을 직접 눌러 SMS 앱의 작성 화면에서 다시 확인하고 보냅니다.

시스템 선택 화면에 Watch가 나타나지 않으면 이 화면에서 해결되지 않은 상태입니다. 통화 수락·거절·종료 제어는 사용하지 못할 수 있지만 BLE 알림, 음악, 사용자가 확인하는 dial 화면 요청은 별도 경로로 계속 시험할 수 있습니다.

## 건강 데이터

1. Galaxy에서 Health Connect 지원 상태를 확인합니다.
2. WatchLink의 **건강 항목 권한 관리**를 눌러 걸음·심박·거리·활동 칼로리·혈중 산소·수면·운동의 읽기·쓰기 권한을 선택합니다.
3. 워치에서 **건강 동기화**를 열고 HealthKit 읽기 권한을 허용합니다.
4. **지난 7일 동기화**를 누릅니다. Health Connect가 완료 ACK를 보내지 못했으면 다시 누르세요.
5. Galaxy Health Connect에서 WatchLink 출처의 허용된 기록을 확인합니다. 앱의 **건강** 화면은 오늘 기록을 항목별로 표시합니다.
6. Galaxy 건강 화면의 **최근 30일 기록 CSV 내보내기**를 누르고 저장 위치를 직접 고릅니다. 허용한 Health Connect 항목만 들어가며 파일은 서버로 전송되지 않습니다.
7. 워치에서 자동 동기화를 켜면 HealthKit observer가 시간 단위 빈도로 백그라운드 전달을 요청합니다. watchOS가 시각과 빈도를 정하므로 즉시 동작을 보장하지 않습니다.
8. 워치에서 **HRV · SDNN 확인**과 **ECG 결과 확인**은 별도 HealthKit 읽기 권한을 요청합니다. SDNN은 워치 화면에만 표시하고 Health Connect RMSSD로 바꾸지 않습니다.
9. Samsung Health에도 가져오려면 해당 앱에서 Health Connect 연동과 데이터 공유를 설정한 뒤 표시를 확인합니다.

워치 **빠른 제어 → Galaxy Clock에서 시작**을 누르면 Galaxy에 타이머 알림이 도착합니다. Galaxy에서 그 알림을 눌러야 Clock 타이머가 시작됩니다. 워치 자체 타이머와 Galaxy Clock 타이머는 각각 동작합니다.

워치 빠른 제어의 **Galaxy Clock에서 시작**을 누르면 Galaxy에 타이머 알림이 도착합니다. Galaxy에서 그 알림을 눌러야 Clock 타이머가 시작됩니다. WatchLink 자체 워치 타이머와 Galaxy Clock 타이머는 각각 동작합니다.

## Galaxy 홈 화면 배터리 위젯

1. Galaxy 홈 화면의 빈 곳을 길게 누르고 **위젯**을 엽니다.
2. **WatchLink**에서 배터리 위젯을 선택해 홈 화면에 추가합니다.
3. WatchLink가 워치 배터리 샘플을 받은 뒤 숫자를 표시합니다. 15분보다 오래된 값은 숨겨지며, 실제 Galaxy launcher 모양은 기기에서 확인해야 합니다.

## 연결 초기화

**설정** 탭의 **이 Galaxy의 연결 키 삭제**와 워치 앱의 **이 워치의 연결 정보 삭제**는 각각 누른 기기의 신뢰 키만 지웁니다. 완전히 다시 페어링하려면 양쪽에서 삭제한 다음 6자리 코드를 다시 확인합니다.

