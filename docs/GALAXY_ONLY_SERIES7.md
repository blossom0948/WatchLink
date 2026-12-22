# Apple Watch Series 7 GPS와 Galaxy만 휴대하는 사용

## 결론

**매일 iPhone을 들고 다닐 필요는 없습니다.** Series 7 GPS에는 Bluetooth 5.0과 Wi-Fi가 있고 LTE는 GPS + Cellular 모델에만 있습니다. WatchLink 앱은 Apple의 시스템 워치 연결을 Galaxy가 대신하는 방식이 아니라, 워치 앱이 Galaxy의 WatchLink BLE 서비스를 직접 찾아 연결합니다. Apple의 제품 사양은 Series 7의 통신 사양과 LTE 모델 구분을 명시합니다. [Series 7 기술 사양](https://support.apple.com/en-us/111909)

현재 프로젝트가 이미 설정한 경로는 다음과 같습니다.

- WatchLink 워치 앱은 `WKWatchOnly`와 `WKRunsIndependentlyOfCompanionApp`를 켜 둔 독립 watchOS 앱입니다.
- 워치가 CoreBluetooth central로 Galaxy의 WatchLink GATT 서비스에 연결합니다.
- Galaxy 앱은 foreground service에서 GATT 서비스를 광고합니다.
- 앱 간 SAS 승인은 한 번 저장합니다. 다음 세션은 저장한 상대 키를 확인하고 다시 암호화 연결합니다.
- 메시지 내용은 iPhone을 거치지 않고 Galaxy와 워치 사이에서 직접 오갑니다.

이것은 Apple Watch 초기 활성화나 Apple 시스템 연결을 Android로 바꾸지 않습니다. 소유자 Apple 계정으로 하는 최초 설정과 개발용 앱 설치에는 호환 iPhone과 Xcode 절차가 남습니다. Apple도 Series 7을 iPhone 6s 이상과 호환되는 모델로 안내합니다. [Apple Watch 호환성](https://support.apple.com/en-us/118490)

## 한 번 설정한 뒤 Galaxy만 가지고 나가기

1. iPhone Watch 앱으로 Apple Watch를 공식 활성화하고 소유자 계정 설정을 완료합니다.
2. Xcode에서 독립형 WatchLink watchOS 앱을 Series 7에 설치하고 한 번 실행합니다.
3. Galaxy에서 WatchLink를 열고 Bluetooth 권한을 허용한 뒤 **워치 연결 시작**을 누릅니다.
4. 워치 앱에서 Galaxy를 검색합니다. 양쪽의 6자리 코드를 확인하고 두 기기에서 승인합니다.
5. Galaxy에 연결 서비스 알림이 떠 있는지 확인합니다. WatchLink를 **절전 예외 앱**에 추가하고 앱 배터리 설정을 **제한 없음**으로 지정합니다. 메뉴 이름은 One UI 버전에 따라 조금 다를 수 있습니다. Samsung 안내의 `배터리 → 백그라운드 사용 제한 → 절전 예외 앱` 경로를 참고하세요. [Samsung 절전 예외 앱 안내](https://www.samsung.com/us/support/answer/ANS10002534/)
6. `워치 연결 시작`을 누르면 이 설정을 저장하고 Galaxy 재시작 뒤 연결 서비스 복구를 요청합니다. 앱의 `연결 중지`를 누르면 이 복구 설정도 해제됩니다.
7. 이후 iPhone을 집에 두고 Galaxy와 Watch만 가지고 나가도 WatchLink의 BLE 경로는 직접 연결을 시도합니다. WatchLink 통신에 Galaxy hotspot이나 인터넷은 필요하지 않습니다.

GPS 모델이어도 가까운 Galaxy와 앱 간 BLE 연결을 하는 데 LTE가 필요하지 않습니다. Apple Watch 자체 인터넷 기능은 별도입니다. iPhone 없이 Wi-Fi를 쓰려면 Watch가 이전에 알고 있는 네트워크에 접속해야 합니다. [Apple Watch를 iPhone 없이 사용하기](https://support.apple.com/en-euro/guide/watch/apd0443fb403/27/watchos/27)

V8에서 추가된 WatchLink 기능도 현재는 BLE 직접 경로만 사용합니다. Apple Watch가 Wi‑Fi에 붙어 있어도 WatchLink의 원거리 알림 전달이 생기지는 않습니다. APNs 및 relay 앱 client는 아직 없으므로, Wi‑Fi 네트워크가 Galaxy Bluetooth 연결을 대신하지 않습니다. Apple은 iPhone이 가까이 없을 때 Watch가 Wi‑Fi를 쓸 수 있다고 설명하지만, 원격 앱 알림에는 별도 APNs provider가 필요합니다. [Apple Watch 네트워크 연결](https://support.apple.com/en-euro/108300) · [watchOS APNs 알림](https://developer.apple.com/documentation/watchos-apps/enabling-and-receiving-notifications)

## 연결이 제공하는 범위

- WatchLink 알림, 앱 자체 전화 제어, 건강 데이터, 캘린더·날씨·연락처, CameraX 셔터는 WatchLink 앱의 Galaxy 직접 BLE 세션을 사용합니다.
- 알림 미러링과 앱 UI는 WatchLink 기능입니다. Apple Watch의 기본 알림 센터, Messages, Apple Watch 전화 앱이 Galaxy SIM의 native iPhone 연동으로 바뀌지는 않습니다.
- GPS 모델은 LTE에 직접 접속하지 않습니다. Galaxy의 Bluetooth 범위와 앱 연결이 끊기면 WatchLink 실시간 통신도 끊깁니다.
- watchOS는 BLE background mode와 state restoration을 지원하지만, 백그라운드 실행과 재연결 시점은 시스템이 조절합니다. 항상 즉시 재연결되는 절대 보장은 Apple이 제공하지 않습니다. 이 프로젝트에는 `bluetooth-central`와 CoreBluetooth restoration이 설정되어 있습니다. [watchOS background Bluetooth](https://developer.apple.com/documentation/WatchKit/using-background-tasks)
- Android는 연결 서비스를 foreground service로 실행하고 프로세스가 회수되면 재시작을 요청합니다. 사용자가 연결을 켜 두었을 때는 Galaxy 재부팅 뒤 서비스 복구도 요청합니다. 사용자가 Android 설정에서 앱을 강제 종료한 경우, Bluetooth 권한을 회수한 경우, 제조사 절전 정책이나 OS가 실행을 막은 경우에는 앱을 다시 열어야 합니다. Android도 force-stop 상태에서 앱이 스스로 실행되지 않게 제한합니다. [Android stopped-app 동작](https://developer.android.com/about/versions/15/behavior-changes-all)
- Samsung의 절전 예외 앱은 백그라운드 절전 제한을 줄여 주며, 배터리 사용량이 늘 수 있습니다. 설정을 바꿔도 Apple의 watchOS 재연결 지연까지 없애지는 않습니다. [Samsung 배터리 설정](https://www.samsung.com/us/support/answer/ANS10002534/)
- 개발을 무료 Personal Team으로 계속 서명하면 앱 설치 provisioning profile이 7일 후 만료됩니다. 만료 뒤에는 Xcode로 다시 설치해야 합니다. Apple은 장기 배포에 유료 Apple Developer Program 멤버십이 필요한 기능을 구분합니다. [Apple Developer 계정 및 Personal Team](https://developer.apple.com/help/account/basics/about-your-developer-account/)

## 확인 상태

코드에는 Galaxy와 워치 간 직접 BLE, 워치의 마지막 Galaxy 식별자 저장 및 재연결 시도, Android GATT 등록 뒤 광고 시작, Bluetooth 재활성화 감지, sticky foreground service, Galaxy 재부팅 후 opt-in 복구, 백그라운드 BLE 설정, 독립 watchOS 앱 플래그가 있습니다. Android/watchOS/iOS 빌드는 통과했습니다. Series 7 GPS와 사용자의 실제 Galaxy 간 장시간 연결, 화면 꺼짐 중 전달률, Samsung 절전 설정과 재부팅 뒤 연결을 측정한 실기기 결과는 아직 없습니다. 이 부분은 워치와 Galaxy를 함께 시험해야 완료로 판정할 수 있습니다.
