#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
TEST_BUILD="$ROOT_DIR/tests/build"

echo "[1/3] Checking Web JS syntax & CSS/JS regressions..."
node --check "$ROOT_DIR/web/app.js"
node - <<'NODE' "$ROOT_DIR"
const fs = require("fs");
const path = require("path");
const root = process.argv[2];
const appJs = fs.readFileSync(path.join(root, "web/app.js"), "utf8");
const stylesCss = fs.readFileSync(path.join(root, "web/styles.css"), "utf8");
const indexHtml = fs.readFileSync(path.join(root, "web/index.html"), "utf8");

if (/body\.mt-style-(glassy|jelly)\s*\{[^}]*--frost-blur/.test(stylesCss)) {
  throw new Error("styles.css must not hardcode --frost-blur inside mt-style overrides");
}
if (!appJs.includes("compositionend") || !appJs.includes("isComposing")) {
  throw new Error("web/app.js missing IME composition handling for live typing");
}
if (!appJs.includes("pairEpoch")) {
  throw new Error("web/app.js missing modal-close pairing cancellation guard");
}
if (!appJs.includes('e.type === "pointercancel"')) {
  throw new Error("web/app.js missing pointercancel tabbar guard");
}
if (!indexHtml.includes('data-key="TV_INPUT_HDMI_1"')) {
  throw new Error("web/index.html missing expected TV input controls");
}
console.log("WEB_CHECKS_PASSED");
NODE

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
