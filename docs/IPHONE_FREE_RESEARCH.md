# iPhone 없이 설정하는 경로 연구

## 결론

현재 WatchLink의 정상 설정 절차는 iPhone을 요구합니다. Apple 공식 안내는 Apple Watch 설정에서 iPhone과 Watch를 페어링하도록 설명합니다. WatchLink가 QR UI를 보여주는 것만으로 시스템 온보딩·Apple Account·App Store·계정 인증이 완료된 것은 아닙니다.

Apple Watch Companion은 최신 public docs에서 여러 Apple Watch 기기와 Android/Linux/Windows 조합의 실기기 결과를 보고합니다. `BUILD_AND_RELEASE.md`는 Watch8, SE 3, Series 6, SE 1 legacy 외에 Ultra 2/Watch8 Android 사례로 OnePlus 13과 OnePlus 6T를 열거합니다. 별도 `NO_ROOT_USB.md`는 USB-OTG 외부 dongle path를 설명하고 RTL8761B/BU와 unrooted Samsung SM-S931B에서 Watch discovery를 hardware-verified라고 보고합니다. README는 stock, unpatched non-root Android의 내장 Bluetooth HCI 경로를 막힌 경로로 설명합니다.

이 결과는 중요한 연구 리드입니다. 보고된 Galaxy model/device discovery는 현재 WatchLink에서 사용자의 Galaxy로 실행한 실험이 아닙니다. SM-S931B의 dongle discovery 결과를 SE 2 full setup/activation, 내장 radio, 통화·HealthKit·background 기능으로 확장하지 않습니다. USB Host API를 통해 장치가 열거되는 것과 proprietary session/setup이 되는 것도 구분합니다. upstream 저장소에 license metadata가 없어 코드·바이너리를 이 프로젝트에 통합하지 않습니다.

AWACTIWOW README는 Pi Zero 2 W와 Series 11 GPS 한 조합에서 결과를 보고합니다. macOS는 passive discovery로 한정되며 Linux host의 raw-HCI path를 사용합니다. 소유권 보호는 우회하지 않는다고 README가 명시하지만, 다른 모델과 SE 2 동작은 확인되지 않았고 source는 개인 비상업 라이선스입니다.

## 경로 비교

| 경로 | 기대 결과 | 장비/조건 | 지금의 결정 |
|---|---|---|---|
| A. Apple 공식 설정 | 초기화/정상 페어링 및 복구 | 소유자의 호환 iPhone, 정상 Apple Account | 지원 가능한 기본 경로 |
| B. Android interop upstream 조사 | 특정 조합에서의 기기 discovery/setup/reconnect 가능성 평가 | watch model/OS와 host, upstream별 조건 | 문서 read-only 조사. 우리 기기 재현 전에는 `UPSTREAM_REPORTED` |
| C. Galaxy + 외장 USB Bluetooth accessory | Android public USB Host 범위에서 accessory 열거 후 호환 경로를 별도 평가 | USB-OTG 지원, external dongle, phone hardware/OS, watch model. Upstream reports discovery on unrooted SM-S931B with RTL8761B/BU | 별도 선택 연구. Galaxy 내장 radio 단독으로 취급하지 않음. 현재 WatchLink에서는 USB Host device count만 진단 |
| D. PC/Linux host | 특정 프로젝트 지원이 주장한 transport 재현성 조사 | OS/컨트롤러/드라이버/Watch 모델 | Galaxy-only 목표의 proof가 아님 |
| E. WatchWitch | 구형 연구 환경에서의 proprietary stack demonstration | rooted Android, jailbroken iPhone, old OS | 설치·실행하지 않음. 제약 설명에만 사용 |

## 연구 성공 조건

상태 전이는 관측 가능한 사용자 소유권/공식 계정 결과로만 인정합니다.

`DISCOVERED → TRANSPORT_AVAILABLE → OWNER_AUTHORIZED → SETUP_IN_PROGRESS → SYSTEM_READY → ACCOUNT_SIGNIN_CONFIRMED → APP_STORE_READY → APP_INSTALLED → WATCHLINK_READY → REBOOT_VERIFIED`

기기 검색이나 앱 BLE 연결만 성공하면 첫 단계들 중 실제로 도달한 단계까지만 기록합니다. Apple Account 암호 또는 2FA 코드는 Apple UI에서 사용자가 직접 입력합니다. activation/owner/signature 검증이 불명확하거나 우회가 필요한 순간 연구를 멈춥니다.

## 워치 도착 후에도 복구 안전을 우선

먼저 Watch 모델 식별자, GPS/Cellular, watchOS 빌드, 현재 활성화 및 Activation Lock 상태를 확인합니다. 기능 테스트는 정상 공식 페어링을 유지한 상태에서 진행합니다. Apple Watch 지우기, 기존 페어링 해제, 부트로더·펌웨어·OS 변경은 자동화하지 않습니다. 독립 setup 시험을 원한다면 공식 복구 방법을 확보하고 별도 사용자 승인 후에만 진행합니다.
