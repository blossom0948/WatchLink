# EchoPods 계열 WatchLink 화면 개편 기록

## 적용 기준

첨부된 `Echo_Watch_Twin_Design_Brief.zip`과 붙여넣은 디자인 브리프를 읽고, EchoPods의 실제 Compose 화면과 디자인 토큰을 참고해 WatchLink Android UI에 반영했다. V5 기능 표, V7 WatchLink 화면, 기존 연결 및 기능 코드는 유지했다. EchoPods 코드 파일을 그대로 가져오지 않고, 별도 프로젝트에 디자인 기준과 Compose 동작을 옮겼다.

## 반영 내용

- `WatchLinkDesignSystem.kt`에 공통 간격과 크기를 모았다. 좌우 여백 16dp, 헤더 64dp, 버튼 48dp, 그룹 모서리 26dp, 행 최소 높이 58dp를 사용한다.
- 기본 `iOS` 외형은 검정·그룹 회색·민트 색과 절제된 유리 효과를 쓴다. 설정에서 `Android` 외형과 기기·라이트·다크 밝기를 선택할 수 있다. Android 외형은 Android 12 이상에서 Material 3 동적 색을 사용한다. 선택 값은 WatchLink 내부에 저장한다.
- 화면 인셋과 640dp 최대 폭을 적용해 큰 화면에서도 폭이 과도하게 넓어지지 않게 했다. 워치 제품 이미지는 비율을 유지하며 맞춤 표시한다.
- 첫 사용 안내를 3장으로 구성했다. 초기 설정에 iPhone이 필요하다는 점, 설정 이후 Galaxy 연결, 권한별 선택을 분리해 설명한다. 안내 그림에는 예시 표기를 넣고 실제 연결 값처럼 보이지 않게 했다.
- 안내를 다시 열면 첫 장부터 시작하고, 홈으로 돌아갈 때는 홈 스크롤 위치를 보존한다.
- 탭 피드백과 페이지 전환 애니메이션을 추가하고 시스템 애니메이션 끄기 설정을 존중한다.
- 배터리처럼 확인되지 않은 값은 `—`로 표시하고, 연결되지 않은 상태를 연결 완료로 표현하지 않는다. 설치된 빌드가 공개 Release보다 새 버전이면 업데이트 상태 문구를 구분한다.

## 화면 검수 이미지

모든 캡처는 Android 16 에뮬레이터에서 만들었다. 실제 Galaxy 또는 Apple Watch 화면을 검증한 자료는 아니다.

- [홈, iOS 외형과 다크 모드](screenshots/home-ios-dark-emulator.png)
- [첫 사용 안내 1장](screenshots/onboarding-1-dark-emulator.png)
- [첫 사용 안내 2장](screenshots/onboarding-2-dark-emulator.png)
- [첫 사용 안내 3장](screenshots/onboarding-3-dark-emulator.png)
- [설정, iOS 외형과 다크 모드](screenshots/settings-ios-dark-emulator.png)
- [설정, Android 외형과 라이트 모드](screenshots/settings-android-light-emulator.png)
- [Android 라이트 외형과 글자 크기 1.25배에서의 홈 화면](screenshots/home-android-light-font125-emulator.png)

## 빌드 및 테스트

2026-12-22 로컬 실행 결과다.

- `bash scripts/test.sh` 완료
- Android debug APK 및 instrumentation APK 빌드 성공
- Android 단위 테스트 105개 통과, 실패 0개
- Android 16 에뮬레이터 UI 테스트 4개 통과
- Android lint 통과
- watchOS 앱과 iOS 테스트 피어의 시뮬레이터 대상 빌드 통과
- Swift wire smoke 및 공유 JSON fixture 43개 통과
- relay 및 전송 시뮬레이터 테스트 38개 통과

Gradle이 향후 Gradle 10과 호환되지 않을 수 있는 deprecated 기능 경고를 출력했다. 이번 빌드와 테스트는 성공했다.

## 산출물과 확인 한계

- APK 버전 `0.7.9`, version code `20`
- [debug APK](../../android/app/build/outputs/apk/debug/app-debug.apk)
- SHA-256 `90584b38f7ae093975680a510d6d6def62f72da25e19f087c9dc2a7e8a42878e`
- 실물 Galaxy, Apple Watch, 알림 전달, BLE 연결 및 watchOS 현장 동작은 이번 검수 범위에서 확인하지 않았다. 에뮬레이터 캡처나 자동 테스트를 실기기 검증으로 간주하지 않는다.

## 간결한 홈과 기능 상태 탭

2026-12-22 후속 변경이다. 기존 기능은 삭제하지 않고 홈에는 워치 연결 상태와 자주 쓰는 항목을 먼저 두었다. 나머지 기능은 `기능` 탭과 접힌 `고급 설정`에서 계속 접근할 수 있다.

- 하단 탭을 `워치`, `기능`, `기능 상태`로 고정했다. 설정의 세부 설명은 줄이고 고급 설정은 접힌 상태로 유지한다.
- 첫 안내를 마치면 Android 시스템 Bluetooth 권한 창을 띄운다. 연결에 필요한 `BLUETOOTH_CONNECT`와 `BLUETOOTH_ADVERTISE`를 거절하면 앱 Activity를 닫는다. 에뮬레이터에서 실제 거절 후 런처로 돌아가는 것을 확인했다.
- 알림 표시, 알림 접근, 건강 기록, 전화 등은 선택 기능 권한으로 둔다. `알림 접근`은 Android가 제공하는 특수 접근 설정 화면에서 켜야 하므로 일반 런타임 권한 팝업으로 처리할 수 없다.
- `기능 상태` 탭에서 V5 기능표 83개를 검색·필터링한다. 초록 `●` 구현(실기기 미검증 포함), 주황 `△` 부분 구현, 빨강 `×` 미구현으로 표시하며, 운영체제 제한·조사·검증 대기 항목도 별도 필터로 볼 수 있다. 상세 행을 펼치면 범위·권한·제한·근거를 확인할 수 있다.
- 기능 현황은 `docs/FEATURE_MATRIX.md`에서 생성한 앱 내 `feature_matrix.json`을 표시한다. 기능표를 바꿀 때 `python3 scripts/generate_feature_inventory.py`로 앱 데이터를 갱신한다. `scripts/test.sh`가 원본과 앱 데이터의 불일치를 검사한다. 이 화면은 서버에서 현황을 실시간으로 가져오지 않으며 앱 버전과 함께 배포된다.
- EchoPods 기준의 글라스 슬라이더는 공통 Compose 컴포넌트로 구현했고, 드래그와 스프링 복귀 및 구간 햅틱을 연결했다. 모양과 터치 감각은 독립 구현이며 EchoPods와 픽셀 단위로 동일하거나 원본 코드와 동일하다고 주장하지 않는다.

최신 에뮬레이터 캡처:

- [연결 준비 홈과 하단 탭](screenshots/home-setup-ready-tabs-emulator.png)
- [83개 기능 상태 탭](screenshots/feature-status-83-emulator.png)

이 변경 후 `bash scripts/test.sh`를 다시 실행했다. Android 단위 테스트 105개, Android 16 에뮬레이터 UI 테스트 7개, Swift 공유 wire fixture 43개, relay·transport 테스트 38개가 통과했다. Android debug APK와 instrumentation APK, watchOS 및 iOS 테스트 피어의 시뮬레이터 대상 빌드도 성공했다. Gradle 10 호환성 관련 deprecated 기능 경고는 남아 있다.

새 debug APK의 SHA-256은 `90584b38f7ae093975680a510d6d6def62f72da25e19f087c9dc2a7e8a42878e`다. Galaxy와 Apple Watch 실기기 연결, 알림 전달, 센서 데이터 동기화는 여전히 실기기 검증이 필요하다.
