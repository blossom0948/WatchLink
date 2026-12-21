# Telephony 제어 및 음성 연구

통화 상태·수락·거절·종료와 실제 워치 마이크/스피커는 서로 다른 기능입니다. Android `InCallService` 접근은 companion association 및 `MANAGE_ONGOING_CALLS` 권한과 연결됩니다. 앱이 권한을 확인했다는 사실만으로 Apple Watch 등록과 Telecom callback이 작동한다고 볼 수 없습니다.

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
