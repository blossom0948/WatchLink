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

WatchLink는 공장 초기 상태 워치를 설정하지 않습니다. Apple의 공식 설정을 완료한 다음 WatchLink 앱을 워치에 설치합니다. 이 과정에는 iPhone과 소유자의 정상 Apple 계정 흐름이 필요합니다.

Xcode 설치 방법

1. `apple/WatchLink.xcodeproj`를 엽니다.
2. `WatchLinkWatch` target에서 `dev.watchlink.watch`를 개인 계정에서 사용할 고유 bundle identifier로 바꿉니다.
3. Signing & Capabilities에서 개발 팀을 선택합니다.
4. Apple Watch가 정상 설정된 iPhone을 Mac과 연결하고 Xcode가 해당 워치를 인식하는지 확인합니다.
5. WatchLinkWatch scheme으로 실제 워치에 빌드하고 실행합니다.
6. 워치 앱의 WatchLink를 열어 둔 채 다음 연결 단계를 진행합니다.

Apple 계정 또는 서명 유형에 따라 Xcode가 요구하는 설치 방식이 달라질 수 있습니다. 현재 빌드는 서명 설정을 포함하지 않습니다.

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
6. 워치에서 번호를 입력해 발신을 요청하면 Galaxy에 확인 알림이 옵니다. 알림을 누른 뒤 Galaxy 전화 앱에서 번호와 SIM을 확인하고 직접 발신합니다. 비상번호는 이 요청 경로에서 거부합니다.

시스템 선택 화면에 Watch가 나타나지 않으면 이 화면에서 해결되지 않은 상태입니다. 통화 수락·거절·종료 제어는 사용하지 못할 수 있지만 BLE 알림, 음악, 사용자가 확인하는 dial 화면 요청은 별도 경로로 계속 시험할 수 있습니다.

## 건강 데이터

1. Galaxy에서 Health Connect 지원 상태를 확인합니다.
2. WatchLink의 **건강 항목 권한 관리**를 눌러 걸음·심박·거리·활동 칼로리·혈중 산소·수면·운동의 읽기·쓰기 권한을 선택합니다.
3. 워치에서 **건강 동기화**를 열고 HealthKit 읽기 권한을 허용합니다.
4. **지난 7일 동기화**를 누릅니다. Health Connect가 완료 ACK를 보내지 못했으면 다시 누르세요.
5. Galaxy Health Connect에서 WatchLink 출처의 허용된 기록을 확인합니다. 앱의 **건강** 화면은 오늘 기록을 항목별로 표시합니다.
6. Samsung Health에도 가져오려면 해당 앱에서 Health Connect 연동과 데이터 공유를 설정한 뒤 표시를 확인합니다.

## 연결 초기화

**설정** 탭의 **이 Galaxy의 연결 키 삭제**와 워치 앱의 **이 워치의 연결 정보 삭제**는 각각 누른 기기의 신뢰 키만 지웁니다. 완전히 다시 페어링하려면 양쪽에서 삭제한 다음 6자리 코드를 다시 확인합니다.

