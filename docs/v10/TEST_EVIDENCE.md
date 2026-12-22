# V10 테스트 증거

실행일은 2026-12-22다. 이 문서는 실행된 자동 검사와 실행하지 않은 현장 검사를 구분한다. 테스트 통과는 기능 행 전체의 실기기 완료를 의미하지 않는다.

## 자동 검사

### `./scripts/test.sh`

- 결과는 **PASS**다.
- V5 기능 인벤토리 83개와 Android asset의 일치 검사를 통과했다.
- JSON protocol schema parse에 성공했다.
- Android `assembleDebug`, `assembleDebugAndroidTest`, `testDebugUnitTest`, `lintDebug`가 성공했다.
- Android JVM unit test는 **104 passed, 0 failed, 0 skipped, 42 suites**다. 여기에는 RelayHttpClient loopback contract test와 실제 local Python relay round trip이 포함된다.
- Android lint는 error 없이 성공했다. 경고 74개는 보고서에 남아 있다.
- watchOS Simulator generic target과 iOS TestPeer generic Simulator target이 unsigned build를 통과했다.
- Swift wire/pairing smoke는 공유 JSON fixture **43개**를 검증했다.
- Python transport/relay/APNs provider test는 **38 passed**다.
- Android UI instrumentation은 **NOT_RUN**이다. 연결된 authorized Android device 또는 emulator가 없었다.

### `./scripts/test-relay-apns.sh`

- 결과는 **PASS**다.
- APNs provider token, APNs token 암호화, 구버전 암호화 migration, AAD device/topic 분리 검사를 포함해 **4 passed**다.
- 테스트 provider를 사용했다. 실제 Apple APNs에 접속하지 않았다.

### 정적 확인

- `git diff --check`는 통과했다.
- `python3 scripts/generate_feature_inventory.py --check`는 통과했다.

## 네이티브 relay loopback contract test의 범위

`RelayHttpClientTest`는 JVM 내 HTTP contract test와 별도 Python process에서 띄운 실제 local `relay/durable_server.py` 왕복 test를 수행한다. nonce health, bearer authentication, inbox, synthetic opaque ciphertext upload, ACK, revoke가 검사 범위다. Android production `SecurePairing`/Keystore encryption output과 watchOS native client가 교환한 암호문은 검증 범위에 없다. HTTPS hosted server, physical Galaxy/Watch radio 경로도 미검증이다.

## APK 증거

- 파일은 [`app-debug.apk`](../../android/app/build/outputs/apk/debug/app-debug.apk)다.
- Android `versionName`은 `0.7.7`, `versionCode`는 `18`이다.
- 파일 크기는 약 45 MB다.
- SHA-256은 `3b533f250b52eb3fe355e4383dbe39130112a6a2df8bb34eed3c60fc8fcf9802`다.
- 서명은 Android Debug certificate이며 인증서 SHA-256은 `669674a2114fb59d85c56bba774b89fec9ce7f7ee79825769826130362a091c9`다. Release signing key로 서명하지 않았다.

## 실행하지 않은 실기기·외부 서비스 검사

- Galaxy에서 WatchLink APK 설치 후 notification permission 및 NotificationListener 동작 확인은 **NOT_RUN**이다.
- Apple Watch Series 7에 서명된 WatchLink 설치는 **NOT_RUN**이다. watchOS 검사는 generic unsigned compile이다.
- Galaxy 핫스팟 요청 성공 및 Apple Watch가 그 Wi‑Fi에 붙는지 여부는 **NOT_RUN**이다.
- Galaxy BLE ↔ hosted TLS relay ↔ Watch relay의 양방향 교차 경로, reconnect, dedup 및 실제 revoke는 **NOT_RUN**이다.
- Watch APNs token registration, Apple provider acceptance, Watch 잠금/백그라운드 알림 표시는 **NOT_RUN**이다.
- HealthKit record와 Health Connect/Samsung Health 반영, Telecom 통화 동작 및 OS 권한 상태는 **NOT_RUN**이다.
- hosted relay, 공개 DNS/TLS, Apple Developer signing credential, APNs `.p8`를 사용하지 않았다.

현장 A01–A18 절차와 기대 결과는 [`GALAXY_ONLY_FIELD_TEST.md`](GALAXY_ONLY_FIELD_TEST.md)에 있다. 83개 전체 기능 상태는 [`FEATURE_MATRIX.md`](../FEATURE_MATRIX.md), V10 미완료·대기 사유는 [`REMAINING_BLOCKERS.md`](REMAINING_BLOCKERS.md)에 유지한다.
