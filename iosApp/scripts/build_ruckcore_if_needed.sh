#!/bin/bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "$0")/../.." && pwd)"
XCFRAMEWORK_DIR="$REPO_ROOT/core/build/XCFrameworks/debug/RuckCore.xcframework"
MARKER_FILE="$XCFRAMEWORK_DIR/Info.plist"

needs_build=0
if [ ! -f "$MARKER_FILE" ]; then
  needs_build=1
elif [ "${FORCE_REBUILD_RUCKCORE:-0}" = "1" ]; then
  needs_build=1
elif [ -n "$(find "$REPO_ROOT/core/src" "$REPO_ROOT/core/build.gradle.kts" -type f -newer "$MARKER_FILE" 2>/dev/null | head -n 1)" ]; then
  needs_build=1
fi

if [ "$needs_build" -eq 0 ]; then
  echo "RuckCore.xcframework is up-to-date."
  exit 0
fi

# Ensure Java is available when Xcode invokes this script with a minimal PATH
if [ -z "${JAVA_HOME:-}" ]; then
  if [ -d "/Applications/Android Studio.app/Contents/jbr/Contents/Home" ]; then
    export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
  elif command -v /usr/libexec/java_home >/dev/null 2>&1; then
    export JAVA_HOME="$(/usr/libexec/java_home 2>/dev/null || true)"
  fi
fi
if [ -n "${JAVA_HOME:-}" ]; then
  export PATH="$JAVA_HOME/bin:$PATH"
fi

echo "Building RuckCore.xcframework from :core..."
cd "$REPO_ROOT"
./gradlew :core:assembleRuckCoreDebugXCFramework
