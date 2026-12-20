#!/usr/bin/env bash
set -eu

WATCHLINK_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"

printf '%s\n' 'WatchLink environment check'

if command -v xcodebuild >/dev/null 2>&1; then
  xcodebuild -version
  xcodebuild -showsdks | rg 'watchOS' || true
  printf '%s\n' 'Project targets'
  xcodebuild -list -project "$WATCHLINK_ROOT/apple/WatchLink.xcodeproj" | sed -n '/Targets:/,/Build Configurations:/p'
  xcodebuild -list -project "$WATCHLINK_ROOT/apple/WatchLinkTestPeer.xcodeproj" | sed -n '/Targets:/,/Build Configurations:/p'
  xcrun simctl list runtimes | sed -n '1,30p'
  printf '%s\n' 'Available simulator devices'
  xcrun simctl list devices available | rg -i 'watch|== Devices ==' || true
else
  printf '%s\n' 'Xcode command line tools not found'
fi

python3 --version 2>&1 || true

if [ -z "${ANDROID_HOME:-}" ] && [ -d "${HOME:-}/Library/Android/sdk" ]; then
  export ANDROID_HOME="$HOME/Library/Android/sdk"
fi
if [ -z "${ANDROID_SDK_ROOT:-}" ] && [ -n "${ANDROID_HOME:-}" ]; then
  export ANDROID_SDK_ROOT="$ANDROID_HOME"
fi
if [ -z "${JAVA_HOME:-}" ] && [ -x '/Applications/Android Studio.app/Contents/jbr/Contents/Home/bin/java' ]; then
  export JAVA_HOME='/Applications/Android Studio.app/Contents/jbr/Contents/Home'
fi

if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
  "$JAVA_HOME/bin/java" -version
elif command -v java >/dev/null 2>&1; then
  java -version
else
  printf '%s\n' 'Java not found'
fi

if [ -x "$WATCHLINK_ROOT/android/gradlew" ]; then
  (cd "$WATCHLINK_ROOT/android" && ./gradlew --version | sed -n '1,14p')
fi

if [ -n "${ANDROID_HOME:-}" ]; then
  printf 'Android SDK %s\n' "$ANDROID_HOME"
  if [ -x "$ANDROID_HOME/platform-tools/adb" ]; then
    "$ANDROID_HOME/platform-tools/adb" devices -l
  else
    printf '%s\n' 'Android SDK platform-tools not found'
  fi
else
  printf '%s\n' 'Set ANDROID_HOME or ANDROID_SDK_ROOT to the installed Android SDK'
fi
