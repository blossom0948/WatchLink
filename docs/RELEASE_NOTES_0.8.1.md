# WatchLink 0.8.1

## 변경 사항

- 83개 V5 기능 상태표의 R01 evidence를 v0.8.0 Release 조회·APK 다운로드·서명 검사·PackageInstaller 진입 결과로 갱신했습니다. v0.8.1 Release 자체의 익명 APK 다운로드와 업데이트 경로 검증은 이 릴리스의 테스트 기록에 별도로 남겼습니다.
- APK updater는 canonical GitHub asset URL만 사용합니다. Unsupported query/fragment가 붙은 주소는 거부합니다.
- Android와 watchOS 버전을 0.8.1 / versionCode 22로 맞췄습니다.
- v0.8.0의 durable relay, pairing, health, notifications, watch-face transfer, and simplified UI work를 유지합니다.

## 남은 미구현 항목

- `C09` Galaxy와 WatchLink 워치 앱 사이의 인터넷 음성통화에는 실제 오디오 경로, 인증된 call signalling, 네트워크 traversal/배포 relay, 플랫폼 call integration이 필요합니다.
- `R03` App Store/TestFlight 및 Google Play 배포에는 Apple·Google 개발자 계정, 배포 서명, 스토어 심사와 정책 준비가 필요합니다. 현재 Android APK는 기존 public sideload signer를 유지합니다.

## 검증

- Android JUnit 105개와 Android 16 emulator UI 테스트 7개 통과
- Android lint 통과
- watchOS 및 iOS test peer generic compile 통과
- Swift shared fixtures 43개와 relay/transport tests 38개 통과
- GitHub release APK anonymous download matches local build
- Galaxy와 Apple Watch Series 7 physical acceptance testing not run
