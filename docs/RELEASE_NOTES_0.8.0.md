# WatchLink 0.8.0

## 변경 사항

- 수정된 GitHub APK asset URL을 그대로 사용합니다. `?download=1`을 붙이지 않고 no-cache 요청 헤더를 보내며, APK 앱 ID·증가한 versionCode·SHA-256·기존 설치본 서명을 계속 검사합니다.
- Android와 watchOS 버전을 0.8.0 / versionCode 21로 맞췄습니다.
- v0.7.9의 83개 기능 상태 화면, 단순한 권한 흐름, BLE·relay 내구성, Health Connect 및 watchOS 변경을 유지합니다.

## 검증 상태

- Android JUnit 105개, Android 16 에뮬레이터 UI 7개 통과
- Android lint 통과
- watchOS와 iOS test peer generic 빌드 통과
- Swift 공유 fixture 43개, relay/transport 38개 통과
- Galaxy와 Apple Watch Series 7 실기기 테스트는 실행하지 않았습니다.

## 아직 미구현인 V5 항목

- `C09` Galaxy와 WatchLink 워치 앱 사이의 실제 인터넷 음성통화에는 양쪽 앱의 실제 오디오 경로, 인증 시그널링, NAT 경로와 배포 서버, 플랫폼 통화 통합이 더 필요합니다.
- `R03` Apple App Store/TestFlight 및 Google Play 배포는 개발자 계정·배포 서명·스토어 심사 절차가 필요합니다. 이 Release는 기존 APK와 서명이 같은 Android sideload APK입니다.
