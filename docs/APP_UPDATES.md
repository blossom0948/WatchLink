# Android 앱 업데이트 배포

## 사용자 동작

- 앱을 열 때 12시간 간격으로 공개 GitHub의 최신 정식 Release를 조회합니다.
- **내 시계 → 설정 → 앱 업데이트**에서 언제든 수동으로 확인할 수 있습니다.
- 새 버전이 있으면 앱 안에서 APK를 내려받습니다. GitHub 웹페이지를 열 필요가 없습니다.
- GitHub Release API의 `browser_download_url`을 그대로 사용하고 no-cache request headers를 보냅니다. `?download=1`은 GitHub에서 404를 낼 수 있어 붙이지 않습니다.
- 설치 전 다운로드 크기와 SHA-256(Release API에 제공된 경우)을 검사하고, APK의 앱 ID, 증가한 versionCode, 현재 설치본과 같은 서명 인증서를 검사합니다.
- 검증을 통과한 APK만 Android `PackageInstaller` 세션에 전달합니다.
- Android가 요구하는 알 수 없는 앱 설치 허용과 설치 확인은 사용자가 시스템 화면에서 승인해야 합니다. 일반 앱은 Android 승인을 건너뛸 수 없습니다.

## Release 형식

1. `android/app/build.gradle.kts`에서 `versionName`과 `versionCode`를 모두 증가시킵니다.
2. tag를 `v0.6.5`처럼 안정 버전으로 만듭니다. 사전 공개 버전은 latest Release 조회에서 사용하지 않습니다.
3. APK asset 이름을 정확히 `WatchLink-android.apk`로 지정해 공개 GitHub Release에 첨부합니다.
4. Release API의 `browser_download_url`, `size`, `digest`를 앱이 확인합니다.
5. APK는 최초 설치본과 동일한 서명 인증서로 빌드합니다. 다른 서명은 설치 전에 거부합니다.

공개 원격 저장소는 [`blossom0948/WatchLink`](https://github.com/blossom0948/WatchLink)입니다. 최신 [v0.8.0 Release](https://github.com/blossom0948/WatchLink/releases/tag/v0.8.0)에 `WatchLink-android.apk`와 source ZIP을 게시했습니다. v0.8.0 APK signer는 공개 v0.7.6 APK와 같습니다. GitHub API와 공개 asset을 확인했고, 익명 다운로드가 로컬 검증 APK와 byte-for-byte 일치했습니다. Android 16 에뮬레이터에서 v0.7.6 앱이 v0.8.0을 찾고 내려받아 서명 검증한 뒤 PackageInstaller를 여는 것까지 확인했습니다. 이어 Google Play Protect가 앱을 Google로 보내 검사할지 묻는 화면을 표시해 그 단계와 설치 승인은 진행하지 않았습니다. 같은 APK를 ADB로 설치해 WatchLink 0.8.0 실행은 확인했습니다. Galaxy 실기기의 설치 화면은 미검증입니다.

현재 생성된 APK는 Android debug keystore 서명입니다. 이 Mac에서 후속 APK를 계속 만들면 기본 debug keystore가 유지되는 한 같은 서명으로 업데이트할 수 있습니다. 다른 Mac이나 GitHub Actions에서 빌드할 때 기본 debug keystore는 달라집니다. 그 경로를 쓰려면 별도 release keystore를 안전하게 보관하고 빌드 시스템에 비밀값으로 제공해야 합니다. 서명 키를 저장소나 APK와 함께 공개하면 안 됩니다.

## 배포 경계

- APK는 GitHub에서 자동 확인·다운로드되지만, GitHub Release에 새 APK를 올리는 배포 작업은 필요합니다.
- 이 구현은 GitHub에서 직접 설치하는 개발·사이드로드 흐름입니다. Google Play 배포 앱은 Play의 업데이트 경로를 사용해야 합니다.
- Android는 설치를 무인으로 완료하지 않습니다. PackageInstaller가 보여주는 확인 화면에서 사용자가 승인합니다.
- v0.8.0 전체 자동 검사에서 Android build/lint, Android JUnit 105개, 에뮬레이터 UI 7개, watchOS/iOS compile, Swift protocol fixture 43개, Python relay/transport tests 38개가 통과했습니다. GitHub Release APK 다운로드와 SHA-256도 확인했습니다. Galaxy·Series 7 실기기 기능 확인은 남아 있습니다.

## 공식 문서

- [GitHub REST API의 최신 Release 조회](https://docs.github.com/en/rest/releases/releases#get-the-latest-release)
- [Android PackageInstaller](https://developer.android.com/reference/android/content/pm/PackageInstaller)
- [Android 설치 출처 권한 확인](https://developer.android.com/reference/android/content/pm/PackageManager#canRequestPackageInstalls())
