#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TEST_BUILD="$ROOT_DIR/tests/build"

echo "[1/3] Verifying zero WebView & pure native Liquid Glass UI..."
if grep -rn "WebView" "$ROOT_DIR/android-app/src"; then
  echo "ERROR: WebView reference found in android-app/src" >&2
  exit 1
fi
if grep -rniE "meetube|antigem" "$ROOT_DIR/android-app/src" "$ROOT_DIR/android-app/AndroidManifest.xml"; then
  echo "ERROR: Forbidden branding reference found in Android source/manifest" >&2
  exit 1
fi
test -f "$ROOT_DIR/android-app/src/com/vaipookie/tvremote/LiquidGlassEngine.java"
test -f "$ROOT_DIR/android-app/src/com/vaipookie/tvremote/LiquidViews.java"
echo "NATIVE_UI_CHECKS_PASSED"

echo "[2/3] Compiling & running Java core unit tests..."
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-$HOME/android-sdk}}"
SDK_JAR="${SDK_JAR:-$SDK_ROOT/platforms/android-34/android.jar}"
if [[ ! -f "$SDK_JAR" ]]; then
  SDK_JAR="$(find "$SDK_ROOT/platforms" -maxdepth 2 -name "android.jar" 2>/dev/null | sort -V | tail -n1 || true)"
fi
if [[ -z "$SDK_JAR" || ! -f "$SDK_JAR" ]]; then
  echo "ERROR: Missing android.jar for test compilation" >&2
  exit 1
fi

rm -rf "$TEST_BUILD"
mkdir -p "$TEST_BUILD"
javac -source 8 -target 8 -Xlint:-options -encoding UTF-8 \
  -cp "$SDK_JAR" \
  -d "$TEST_BUILD" \
  "$ROOT_DIR/android-app/src/com/vaipookie/tvremote/CertHelper.java" \
  "$ROOT_DIR/android-app/src/com/vaipookie/tvremote/ProtoWire.java" \
  "$ROOT_DIR/android-app/src/com/vaipookie/tvremote/IrBlasterManager.java" \
  "$ROOT_DIR/tests/CoreTests.java"

java -cp "$TEST_BUILD:$SDK_JAR" CoreTests

echo "[3/3] Checking AndroidManifest version & flags..."
grep -q 'android:versionCode="2"' "$ROOT_DIR/android-app/AndroidManifest.xml"
grep -q 'android:versionName="1.0.1-alpha"' "$ROOT_DIR/android-app/AndroidManifest.xml"
grep -q 'android:enableOnBackInvokedCallback="false"' "$ROOT_DIR/android-app/AndroidManifest.xml"
echo "ALL_TESTS_PASSED"
