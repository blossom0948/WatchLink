# V9 제한과 외부 준비

## `NEEDS_PHYSICAL_TEST`

- Galaxy와 Apple Watch Series 7 GPS 41 mm Starlight가 이 환경에 연결되지 않았습니다.
- `doctor.sh`의 Android device 목록과 simulator devices가 비어 있었습니다.
- BLE advertisement, SAS, GATT fragmentation, 재연결, 알림 표시와 답장, HealthKit·Health Connect, Samsung Health, Telecom, ClockKit import의 실기기 성공을 입증할 수 없습니다.
- Compose UI instrumentation APK는 컴파일됐지만 실행은 `NOT_RUN`입니다.

## `BLOCKED_EXTERNAL`

- APNs 운영 테스트에는 Apple 개발자 team, 서명된 watchOS target, Push entitlement, APNs `.p8` server secret, 앱에서 relay로 연결되는 token 등록 경로 및 HTTPS endpoint가 필요합니다. Relay의 HTTP/2 provider, ES256 JWT, encrypted token storage와 재시도 코드는 추가했지만, native watch token callback/client와 운영 endpoint는 연결되지 않았습니다. 이 환경에는 APNs credentials가 없어 실제 Apple 전송은 `NOT_RUN`입니다.
- 공식 Apple 문서 기준 watchOS 앱은 `WKApplication.registerForRemoteNotifications()`로 직접 APNs token을 등록합니다. token은 바뀔 수 있어 앱 시작마다 다시 등록해야 하고, visible alert에는 사용자 알림 허용이 필요합니다. [`WKApplication` APNs registration](https://developer.apple.com/documentation/watchkit/wkapplication/registerforremotenotifications%28%29), [watchOS notification setup](https://developer.apple.com/documentation/watchos-apps/enabling-and-receiving-notifications).
- Apple의 최신 앱 확장 지원 표에는 Notification Service Extension이 watchOS에서 지원되는 것으로 나옵니다. Apple 문서의 notification service extension은 alert + `mutable-content: 1`일 때 표시 전 내용을 변형하며 약 30초 안에 반환해야 합니다. 따라서 watchOS payload decrypt extension은 OS-level blocked가 아닙니다. 이 저장소에는 아직 target, entitlement, extension shared key storage 및 signed device proof가 없습니다. [App extension platform support](https://developer.apple.com/documentation/technologyoverviews/app-extensions), [notification modification requirements](https://developer.apple.com/documentation/usernotifications/modifying-content-in-newly-delivered-notifications).
- 외부 TLS relay를 운영하려면 배포 환경, TLS, 모니터링, secret store와 운영 비용이 필요합니다. 배포·비용 집행은 하지 않았습니다.
- Local relay는 APNs 토큰을 AES-256-GCM으로 저장하며, 별도 32-byte key 없이는 등록과 기존 plaintext DB migration을 거부합니다. APNs provider와 persistent retry queue는 mock/crypto 테스트만 통과했습니다. WatchKit callback, Android/watchOS relay client, public TLS deployment와 실제 APNs 전송은 없습니다.
- 정식 앱 서명, Apple Watch 실물 설치와 스토어 제출은 준비하거나 수행하지 않았습니다.

## `BLOCKED_OS`

- Galaxy SIM 음성을 일반 BLE GATT로 Apple Watch 마이크·스피커에 직접 연결할 수 없습니다.
- Series 7 GPS 모델에 LTE 모뎀을 추가할 수 없습니다.
- Android force-stop 뒤 앱의 무조건 자동 재실행을 보장할 수 없습니다.
- Apple 순정 Watch face 목록·현재 face 조작, Wallet, Find My, OS 업데이트, 시스템 Focus와 밝기 설정은 일반 앱 공개 API 범위가 아닙니다.
- Apple Activation Lock 또는 타 계정 인증 우회는 수행하지 않습니다.

## 검증 원칙

`UNIT_PASS`는 로컬 정책·통합 테스트만 의미합니다. `DEVICE_PASS`는 기기 모델, OS, 설치된 양쪽 앱, 재현 단계와 측정 증거가 있어야 부여합니다. 현재 Galaxy·Watch 항목은 `NOT_RUN`입니다.
