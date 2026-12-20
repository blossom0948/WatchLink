# 다음 실행 순서

## 워치 도착 전

1. 프로젝트 루트에서 `./scripts/test.sh`를 실행해 Android, watchOS, iOS peer, Swift protocol 및 Python relay/transport test를 모두 통과시킵니다.
2. Android debug APK를 Galaxy에 설치합니다. 실제 알림/전화/건강 데이터 권한은 테스트할 때 필요한 것만 직접 허용합니다.
3. Apple 개발 팀으로 iPhone app signing을 설정한 뒤 `WatchLinkTestPeer.xcodeproj`를 iPhone 13 mini에 실행합니다.
4. iPhone peer에서 Galaxy 검색을 누르고 Android app이 광고 중인지 확인합니다.
5. 양쪽 6자리 SAS가 같을 때만 각 기기에서 승인합니다. iPhone peer의 ping ACK가 돌아오는지 확인합니다.
6. 한 개의 비민감 테스트 앱 알림을 발생시켜 peer에 표시되는지 확인합니다. 실사용 KakaoTalk/SMS 전에 테스트 앱을 사용합니다.

USB 경로 조사에서는 현재 Apple Watch Companion의 public `NO_ROOT_USB.md`가 unrooted Samsung `SM-S931B`와 외장 RTL8761B/BU dongle에서 Watch discovery를 보고한다는 점을 확인했습니다. 이는 하나의 upstream discovery claim입니다. full Series 7 GPS setup과 사용자의 Galaxy 모델은 확인되지 않았고 WatchLink는 dongle protocol을 구현하지 않았습니다. 호환성이 확인되기 전에 USB adapter를 구매하지 마세요.

이 경로는 Galaxy와 iPhone BLE + WatchLink protocol 확인입니다. Series 7 GPS 실기기 또는 Apple Watch 초기 설정의 대체가 아닙니다.

## 워치 도착 후

1. Series 7의 모델 식별자, GPS/Cellular, watchOS build, 배터리를 확인합니다.
2. 소유자의 Apple Account로 Apple Watch 공식 설정을 먼저 완료하고 정상 activation/lock 상태를 유지합니다.
3. Xcode에서 `WatchLinkWatch`를 선택하고 개인 bundle identifier와 Apple development team을 설정합니다.
4. Series 7에 설치한 뒤 WatchLink에서 BLE 광고를 하는 Galaxy와 연결하고 SAS를 양쪽에서 직접 비교합니다.
5. 통화/건강/알림을 각각 별도 테스트합니다. 전화 제어 성공을 통화 음성 성공으로 기록하지 않습니다.
6. iPhone 전원 끄기/일상 분리 테스트는 기본 BLE 앱 경로와 relay 경로를 분리해 관찰합니다.

## 필요 조건

- 실제 iPhone과 Galaxy는 직접 페어링 또는 네트워크로 같은 공간에 있어야 합니다.
- iPhone peer의 물리 기기 설치에는 Apple signing 팀/서명 구성이 필요할 수 있습니다.
- APNs에는 relay 운영 환경, push entitlement, 앱 ID/App Group 및 Apple 계정 조건이 필요합니다. 현재 local stub은 이를 대체하지 않습니다.
- Apple Watch Companion upstream과 AWACTIWOW는 연구 참고 자료이며 코드 통합 대상이 아닙니다.
