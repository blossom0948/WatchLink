# 다음 실행 순서

## 현재 로컬 빌드

- V5 83개 기능과 V7 Compose 디자인을 유지했습니다. 호환성 화면도 83개 항목을 표시합니다.
- `./scripts/test.sh`가 Android 66개 테스트, watchOS/iOS generic compile, Swift 36 fixtures, Python 11개 테스트를 통과했습니다.
- 워치에서 실제 HealthKit 운동 세션을 사용자가 시작·종료하고, 심박을 연결된 Galaxy에 최대 5초 간격으로 보냅니다. 운동은 HealthKit에 저장됩니다.
- 운동 경로는 별도 선택과 Galaxy Health Connect 권한 뒤 수동 전송합니다. 선택 기간의 유효 좌표를 최대 64개로 제한하고 자동 동기화에서는 좌표를 보내지 않습니다.
- 과거 건강 기록 수동 동기화는 7일 기본값과 30일 선택 범위를 제공합니다. 7일과 30일 HealthKit 증분 anchor를 분리했습니다. 실제 데이터 provider에서의 결과는 실기기에서 확인해야 합니다.
- 워치에서 Galaxy 원본 알림을 미루거나 지울 수 있습니다.
- 실제 Galaxy와 Apple Watch Series 7이 없어 센서, BLE background 동작, Health Connect 권한, 경로 반영 및 Samsung Health 표시는 아직 검증하지 않았습니다.

## WatchLink를 실제 Galaxy+Series 7에서 시험

1. 공개 [WatchLink Android APK](https://github.com/blossom0948/WatchLink/releases/download/v0.7.6/WatchLink-android.apk)를 Galaxy에 설치하고 필요한 알림 권한을 직접 선택합니다.
2. Apple Watch를 소유자의 iPhone으로 정상 설정합니다. WatchLink는 이 첫 Apple 설정을 대체하지 않습니다.
3. Mac Xcode에서 `WatchLinkWatch` target의 개발 팀·bundle identifier·entitlements를 점검하고 Apple Watch를 실기기 대상으로 서명·설치합니다. 현재 WatchLink watchOS 앱은 App Store에 배포되어 있지 않습니다.
4. Apple Watch 앱에서 WatchLink를 열고 Galaxy 앱의 연결 서비스를 시작합니다. 양쪽 6자리 SAS가 같을 때만 각각 승인합니다.
5. 먼저 워치 실제 운동의 시작·일시정지·종료 및 HealthKit 저장을 시험합니다. 이후 경로 포함 수동 동기화, Galaxy Health Connect 권한, Apple Watch route와 Samsung Health 표시를 각각 확인합니다. 알림 지우기, call-log/SIM 동의, SMS compose, Clock handoff, CSV, 배터리 알림과 위젯도 확인합니다. SIM 통화 음성 전송이나 Apple Watch 기본 페이스 변경은 이 기능에 포함되지 않습니다.
6. iPhone `WatchLinkTestPeer`는 선택 개발 도구입니다. Galaxy GATT protocol만 별도로 확인할 때 쓰며 Apple Watch 시험을 대체하지 않습니다.

## 참고할 경계

- Apple Watch Companion의 공개 USB 문서에는 특정 Samsung SM-S931B와 RTL8761B/BU dongle discovery 사례가 있습니다. Series 7 GPS 전체 설정을 입증하지 않았고 WatchLink에는 해당 protocol 경로가 구현되어 있지 않습니다. 장치 조합이 확인되기 전 USB dongle을 구매할 근거로 쓰지 않습니다.
- APNs 원거리 전달은 서버와 Apple Push credential이 없어 연결되지 않았습니다. 읽음 확인은 Android 알림 API가 원본 메시지 읽음 상태를 제공하지 않아 구현하지 않았습니다.
- Apple Watch 기본 face 설치·공유는 일반 watchOS 앱이 다른 앱의 face artifact를 임의 설치할 공개 API가 없습니다. WatchLink 내부 preview만 편집합니다.
- 수면 단계는 HealthKit category sample별로 보존하며, 겹침/삭제를 처리하는 밤 단위 합치기는 아직 없습니다.
- C09 앱 간 인터넷 통화에는 네트워크 중계, 인증, signaling 및 두 플랫폼 음성 스택이 필요합니다. C10 SIM HFP route는 일반 watchOS 앱의 공개 통신 경로가 없습니다.
- 공개 v0.7.6 Release와 현재 로컬 APK는 같은 Android debug signer를 사용합니다. Play Store 배포에는 별도의 적합한 release signing key가 필요합니다.
- 통화 오디오(HFP)와 Galaxy SIM의 Watch 자체 audio path는 BLE GATT 구현으로 제공되지 않습니다.
