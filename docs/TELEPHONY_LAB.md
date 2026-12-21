# Telephony 제어 및 음성 연구

통화 상태·수락·거절·종료와 실제 워치 마이크/스피커는 서로 다른 기능입니다. Android `InCallService` 접근은 companion association 및 `MANAGE_ONGOING_CALLS` 권한과 연결됩니다. 앱이 권한을 확인했다는 사실만으로 Apple Watch 등록과 Telecom callback이 작동한다고 볼 수 없습니다.

## V5 안전 수정과 endpoint 지원

이전 구현은 이름 정규식 `.*`로 주변 Bluetooth 기기를 선택하고, Android에 저장된 association이 하나라도 있으면 WatchLink 워치 등록으로 취급했습니다. 사용자의 WatchLink peer는 Galaxy GATT server에 연결하는 반대쪽 중심 구조입니다. 이 검색으로 어느 기기가 실제 WatchLink peer인지 증명할 수 없고, 저장된 association 전체를 해제하던 동작은 사용자의 unrelated device 등록을 지울 수 있었습니다.

현재 코드는 넓은 검색과 전체 해제 동작을 제거했습니다. 6자리 SAS 인증 이후 현재 BLE peer MAC만 `BluetoothDeviceFilter.setAddress`에 넣어 Android 동의 화면을 요청합니다. Android `CompanionDeviceManager`가 이 주소를 발견하고 사용자가 승인한 다음에도, 저장된 주소가 현재 WatchLink BLE peer 주소와 정확히 일치해야 call action gate를 통과합니다. Apple Watch가 해당 주소를 광고하지 않거나 privacy rotation이 되면 CDM 탐색은 실패하고 통화 제어는 비활성입니다. Android의 exact-address filter는 공식 public API지만 이 WatchLink/Series 7 조합에서 검색·등록·Telecom bind는 아직 검증하지 않았습니다.

Android 14 이상에서 `InCallService`의 available endpoint callback을 받으면 실제 Telecom endpoint ID와 label을 앱·워치에 표시합니다. 사용자의 선택 ID가 현재 callback이 제공한 endpoint map 안에 있을 때만 `requestCallEndpointChange`를 호출합니다. Android API는 반환된 endpoint를 사용하라고 요구하며 임의 endpoint를 생성할 수 없습니다. endpoint 변경 성공·실패 callback과 Galaxy SIM call은 실기기에서 아직 시험하지 않았습니다.

워치 발신은 워치 확인 후 Galaxy 다이얼러를 여는 fallback입니다. `TelephonyManager.isEmergencyNumber`를 현재 locale/SIM 정보로 실행할 수 있을 때 알려진 emergency number를 거절합니다. `*`와 `#`가 포함된 USSD/MMI 문자열은 입력 단계에서 차단합니다. 지역별 emergency number 정보가 Android에서 제공되지 않거나 검사가 실패하는 경우까지 모든 통신사 코드를 완벽히 판별한다고 주장하지 않습니다. Galaxy 사용자가 화면에서 번호를 확인한 뒤 직접 통화 버튼을 눌러야 합니다.

## 구분

| 시험 | 입력/경로 | 성공 판정 | 현재 상태 |
|---|---|---|---|
| Call state | Telecom callback | 실제 Galaxy 통화 상태와 ID가 WatchLink UI에 반영 | `NOT_TESTED` |
| Call control | WatchLink secure command → Android Call API | live call의 상태가 명령 뒤 실제 바뀜 | 권한/association 조건, 실기기 미검증 |
| Audio route | Android `CallEndpoint` 또는 이전 `CallAudioState` | Galaxy endpoint 종류가 Android와 WatchLink 화면에 표시 | 코드 빌드·양쪽 UI 경로 구현. Galaxy 실통화 route 미검증 |
| HFP audio | Galaxy ↔ Watch | Watch가 Galaxy의 Bluetooth call device로 나타나고 양방향 오디오 | 공개 앱 경로 확인 전 연구 |
| Independent VoIP | Galaxy app ↔ watch app | 두 앱 간 synthetic session 양방향 audio | 별도 연구. SIM cellular과 다름 |
| Linux HFP comparison | Galaxy ↔ Linux HFP/HSP | Linux headset route에서 양방향 통화 | CallScoot reference. Apple Watch 결과가 아님 |

## 사전 작업/보안 범위

- 워치 도착 전에는 fake call state만 simulator test에 사용하며, 실제 Galaxy 통화에 자동 답변하거나 발신하지 않습니다.
- Android 일반 앱의 privileged cellular call audio capture/injection을 구현하지 않습니다.
- 자동 발신·자동응답·통화녹음·비상번호 자동화는 포함하지 않습니다.
- 외장 HFP endpoint와 VoIP 연결은 Galaxy 단독 목표와 구분하고 별도 장비 승인 전 구매하지 않습니다.
- 테스트 결과에는 API permission, device model, OS, 실제 call state, route, end-to-end 오디오를 각각 기록합니다.
- 현재 앱은 오디오 경로 종류를 표시할 뿐입니다. WatchLink BLE 메시지는 SIM call PCM/audio를 실어 나르지 않으며 화면의 `Bluetooth 장치` 라벨만으로 Apple Watch가 HFP headset으로 등록됐다고 볼 수 없습니다.
