# 개발 환경 기록

확인일은 2026-12-20입니다. 이 파일은 현재 Codex Mac 환경을 기록합니다. 다른 사용자의 컴퓨터나 Galaxy/Apple Watch의 OS 버전을 뜻하지 않습니다.

| 항목 | 관측값 | 비고 |
|---|---|---|
| 호스트 | macOS 27.3.0, arm64 | MacBookAir 계열 Apple Silicon |
| Xcode | 27.3, build 27C47 | iOS 27.3, watchOS 27.3 SDK |
| watchOS simulator SDK | 27.3 | 실제 Series 7 GPS 호환성 및 화면 실행을 아직 확인하지 않음 |
| iOS simulator SDK / runtime | SDK 27.3 / runtime 27.2 | iPhone 17 Simulator에서 peer UI launch 확인. BLE radio는 테스트하지 않음 |
| Android SDK | compileSdk 36 / targetSdk 36 설정 | Android Studio JBR와 SDK 경로는 `scripts/test.sh`가 로컬 기본 경로를 찾음 |
| Java / adb 셸 PATH | 기본 셸에서 직접 실행 시 찾지 못함 | Android Studio JBR가 설치된 경우 스크립트가 `JAVA_HOME`, `ANDROID_HOME`을 지정 |
| Apple 개발 팀 | 미설정 | 실제 iPhone/Watch 설치 서명은 실행하지 않음 |
| 물리 Apple Watch | 없음 | Series 7 GPS 실기기 검증 불가 |
| 물리 Galaxy | 이번 빌드 세션에서 연결 확인 안 함 | BLE 장치 간 실험은 미실행 |

## 재현 명령

프로젝트 루트에서 `./scripts/doctor.sh`를 실행하면 현재 Xcode, Android SDK, 기기 및 저장소 상태를 다시 기록할 수 있습니다. Android용 Java/adb 확인은 Android Studio JBR와 SDK를 대상으로 하고, 전역 셸 PATH를 수정하지 않습니다.

## 해석 주의

- Generic watchOS Simulator build는 Swift compile 성공만 뜻합니다.
- iOS Simulator build는 iPhone CoreBluetooth radio 경로를 시험하지 않습니다.
- Android API availability check는 Galaxy OEM BLE 동작을 증명하지 않습니다.
- Series 7 GPS의 현재 watchOS와 Xcode 설치 대상 호환성은 실기기에서 확인해야 합니다.
