# V9 기준선 비교

확인 시점은 2026-12-22입니다. 현재 작업 브랜치와 원격 main의 커밋 포인터 및 작업 트리 변경을 분리해 기록합니다.

## Git 기준선

| 항목 | 값 |
|---|---|
| 작업 브랜치 | `work/v8-research-implementation` |
| 작업 HEAD | `3cac43962bc1f9dee5e8f04edec604f2151b9234` |
| fetch 후 `origin/main` | `3cac43962bc1f9dee5e8f04edec604f2151b9234` |
| 로컬 `main` | `9e6f30f7c7f105938a2124e31b94fbfc907a4441` · origin/main보다 두 커밋 뒤 |
| V8 HEAD와 원격 main 간 커밋 차이 | 없음 |
| V8 작업 트리와 원격 main 간 차이 | V8 구현은 미커밋 파일 변경으로 존재 |

작업 시작 때 `git diff origin/main`은 추적 파일 28개, 1,459 insertions, 136 deletions를 보였습니다. 추가 파일은 20개였습니다. `git diff main...HEAD`는 로컬 `main`이 과거 커밋을 가리켜 103개 파일, 6,324 insertions, 482 deletions를 보였습니다. 이 차이는 V8 전용 커밋 차이가 아니라 로컬 main 포인터가 두 커밋 뒤에 있던 결과입니다.

원격 `main`에는 `android/app/src/main/java/dev/watchlink/app/DurableMessageOutbox.kt`와 `relay/durable_server.py`가 없습니다. 현재 작업 트리에는 두 파일이 있고, V8 저장소와 앱 경로에서 참조됩니다. 이 작업은 기존 V8 브랜치와 사용자 미커밋 수정을 유지합니다. 원격 push, merge, Release, 서버 배포는 하지 않았습니다.

## 주요 파일 해시

SHA-256은 시작 시점의 로컬 작업 파일과 fetch된 `origin/main` 파일을 비교한 값입니다.

| 파일 | 작업 트리 | origin/main |
|---|---|---|
| `BleLinkService.kt` | `d19d4a068b4e2b2e51bc843cc72a6e83f8e340f849467609bbcead95cd0c839a` | `5a74c69267a6fcc74025d21d7468cf0b21c60ed010b4967ff3f9415560bed429` |
| `HealthWriter.kt` | `31ca9ef85a0d276f3f3c1c3ec91afade4824826d74d7c4e39d0574e557ab87d0` | `0127686c0af02536da2807856f44f57d17d77ed816bad34a676fddff7051fe69` |
| `NotificationBridge.kt` | `5a5b7f322c1ec5928dac5cdf06f3e96b82c206d932901e3640c8438d233ef18b` | `6517fa1dd5cac1412f0f6296eaf308f094a812acccab153ebd1e3f8de593ee37` |
| `DurableMessageOutbox.kt` | `e0c21ed0bf6d1cd986183a196e07eda4bf05e6b533433dfa3f7942393d7825f6` | absent |
| `relay/durable_server.py` | `e25f3d11acdd010d06d2ce3c939ac3a021a6b866ea6d5d817f78ecd5c3945077` | absent |
| `MainActivity.kt` | `d737a70db243606cfd4c5779c15247ada3fc5bd5c6d9c9e0fe18a3dc2fa54629` | `ca7bd73b7cce6f6a33457271a9fb55ae4748d821a011a74c1e96921051fe16b3` |
| `WatchLinkManager.swift` | `8655b7e4500d5eca4d94586a48b2271608f0534e068d05216c8ac5a3c462aedb` | `8199f648f0d83942f0702bcc62315dbff529d4fded0a5cacb8e019e05f2c52bc` |
| `WatchLinkVisualSystem.kt` | `ee0d35dafe5f09a171e782e7926b2cc922ce5943c0e28b87feacc464c6ce7e7a` | same |

## 수정 전 테스트 기준선

`./scripts/doctor.sh`는 Xcode 27.3, watchOS SDK 27.3, iOS Simulator SDK 27.2, Gradle 9.7.1과 Android SDK를 찾았습니다. Android 디바이스는 없고 사용 가능한 simulator device 목록도 비어 있었습니다.

수정 전 `./scripts/test.sh`는 성공했습니다. Android JUnit은 82개 통과, Swift smoke는 42개 공용 fixture 통과, Python transport·relay는 24개 통과했습니다. Android lint는 script에 포함되지 않았습니다. Galaxy와 Apple Watch 실기기 테스트는 `NOT_RUN`이었습니다.
