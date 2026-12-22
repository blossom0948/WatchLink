#!/usr/bin/env bash
set -eu

WATCHLINK_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
WATCHLINK_SMOKE_BIN="$(mktemp -t watchlink-wire-smoke)"
trap 'rm -f "$WATCHLINK_SMOKE_BIN"' EXIT

if [ -z "${ANDROID_HOME:-}" ] && [ -d "${HOME:-}/Library/Android/sdk" ]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi
if [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -n "${ANDROID_HOME:-}" ]; then
  export ANDROID_SDK_ROOT="$ANDROID_HOME"
fi
if [ -z "${JAVA_HOME:-}" ] && [ -x '/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java' ]; then
  export JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home'
fi

printf '%s\n' 'Building Android and running unit tests'
(cd "$WATCHLINK_ROOT" && python3 scripts/generate_feature_inventory.py --check)
(cd "$WATCHLINK_ROOT" && python3 -m json.tool protocol/schema/watchlink-v1.schema.json >/dev/null)
(cd "$WATCHLINK_ROOT/android" && ./gradlew --no-daemon :app:assembleDebug :app:assembleDebugAndroidTest :app:testDebugUnitTest :app:lintDebug --console=plain)

ANDROID_ADB="${ANDROID_HOME:-}/platform-tools/adb"
if [ -x "$ANDROID_ADB" ] && "$ANDROID_ADB" devices | awk 'NR > 1 && $2 == "device" { found = 1 } END { exit !found }'; then
  (cd "$WATCHLINK_ROOT/android" && ./gradlew --no-daemon :app:connectedDebugAndroidTest --console=plain)
else
  printf '%s\n' 'Android UI instrumentation: NOT_RUN (no authorized Android device or emulator attached)'
fi

printf '%s\n' 'Building watchOS app'
xcodebuild -project "$WATCHLINK_ROOT/apple/WatchLink.xcodeproj" \
  -scheme WatchLinkWatch \
  -configuration Debug \
  -destination 'generic/platform=watchOS Simulator' \
  CODE_SIGNING_ALLOWED=NO build -quiet

printf '%s\n' 'Building iOS physical-device test peer'
xcodebuild -project "$WATCHLINK_ROOT/apple/WatchLinkTestPeer.xcodeproj" \
  -scheme WatchLinkTestPeer \
  -configuration Debug \
  -destination 'generic/platform=iOS Simulator' \
  CODE_SIGNING_ALLOWED=NO build -quiet

printf '%s\n' 'Running Swift wire and pairing tests'
xcrun swiftc -parse-as-library -o "$WATCHLINK_SMOKE_BIN" \
  "$WATCHLINK_ROOT/apple/WatchLinkShared/Wire.swift" \
  "$WATCHLINK_ROOT/apple/WatchLinkShared/SecurePairing.swift" \
  "$WATCHLINK_ROOT/apple/WatchLinkShared/HealthRecordVersionPolicy.swift" \
  "$WATCHLINK_ROOT/scripts/wire-smoke.swift"
"$WATCHLINK_SMOKE_BIN"

printf '%s\n' 'Running deterministic transport and local relay tests'
(cd "$WATCHLINK_ROOT" && python3 -m unittest discover -s simulator/tests -v)

printf 'Android APK: %s\n' "$WATCHLINK_ROOT/android/app/build/outputs/apk/debug/app-debug.apk"
printf '%s\n' 'Automated checks passed. Physical Watch and Galaxy verification is still required.'
