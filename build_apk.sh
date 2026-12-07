#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
APP_DIR="$ROOT_DIR/android-app"
BUILD_DIR="$APP_DIR/build"
MANIFEST="$APP_DIR/AndroidManifest.xml"
OUT_APK="$ROOT_DIR/TVRemote-LiquidGlass.apk"

# Locate Android SDK
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [[ -z "$SDK_ROOT" ]]; then
  for cand in "$HOME/android-sdk" "$HOME/Android/Sdk" "/usr/lib/android-sdk" "/opt/android-sdk"; do
    if [[ -d "$cand" ]]; then
      SDK_ROOT="$cand"
      break
    fi
  done
fi

if [[ -z "$SDK_ROOT" || ! -d "$SDK_ROOT" ]]; then
  echo "ERROR: Android SDK not found. Set ANDROID_SDK_ROOT or ANDROID_HOME." >&2
  exit 1
fi

SDK_JAR="${SDK_JAR:-}"
if [[ -z "$SDK_JAR" ]]; then
  if [[ -f "$SDK_ROOT/platforms/android-34/android.jar" ]]; then
    SDK_JAR="$SDK_ROOT/platforms/android-34/android.jar"
  else
    SDK_JAR="$(find "$SDK_ROOT/platforms" -maxdepth 2 -name "android.jar" 2>/dev/null | sort -V | tail -n1 || true)"
  fi
fi

BUILD_TOOLS_DIR="${BUILD_TOOLS_DIR:-}"
if [[ -z "$BUILD_TOOLS_DIR" && -d "$SDK_ROOT/build-tools" ]]; then
  BUILD_TOOLS_DIR="$(find "$SDK_ROOT/build-tools" -mindepth 1 -maxdepth 1 -type d 2>/dev/null | sort -V | tail -n1 || true)"
fi

if [[ -z "$SDK_JAR" || ! -f "$SDK_JAR" ]]; then
  echo "ERROR: Missing android.jar in $SDK_ROOT/platforms" >&2
  exit 1
fi

AAPT2="$(command -v aapt2 || echo "${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/aapt2}")"
D8="$(command -v d8 || echo "${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/d8}")"
ZIPALIGN="$(command -v zipalign || echo "${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/zipalign}")"
APKSIGNER="$(command -v apksigner || echo "${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/apksigner}")"
LAMBDA_STUBS="${LAMBDA_STUBS:-${BUILD_TOOLS_DIR:+$BUILD_TOOLS_DIR/core-lambda-stubs.jar}}"

for bin in "$AAPT2" "$D8" "$ZIPALIGN" "$APKSIGNER"; do
  if [[ -z "$bin" || ! -x "$bin" ]]; then
    echo "ERROR: Missing required Android build tool: $bin" >&2
    exit 1
  fi
done

if [[ ! -f "$LAMBDA_STUBS" ]]; then
  LAMBDA_STUBS="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -name "core-lambda-stubs.jar" 2>/dev/null | sort -V | tail -n1 || true)"
fi

# Signing settings (override via env vars for CI/production releases)
KEYSTORE="${TVREMOTE_KEYSTORE:-$APP_DIR/release.jks}"
KEY_ALIAS="${TVREMOTE_KEY_ALIAS:-tvremote}"
STORE_PASS="${TVREMOTE_STORE_PASS:-tvremote-local-dev}"
KEY_PASS="${TVREMOTE_KEY_PASS:-$STORE_PASS}"

# Parse versionCode & versionName directly from AndroidManifest.xml
VERSION_CODE="$(sed -n 's/.*android:versionCode="\([0-9]*\)".*/\1/p' "$MANIFEST" | head -n1)"
VERSION_NAME="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' "$MANIFEST" | head -n1)"
VERSION_CODE="${VERSION_CODE:-1}"
VERSION_NAME="${VERSION_NAME:-1.0.0}"

rm -rf "$BUILD_DIR" "$APP_DIR/assets/web"
mkdir -p "$BUILD_DIR/res_flat" "$BUILD_DIR/gen" "$BUILD_DIR/classes" "$BUILD_DIR/dex" "$APP_DIR/assets/web"

# Sync latest web UI assets into APK assets
cp -f "$ROOT_DIR/web/index.html" "$APP_DIR/assets/web/"
cp -f "$ROOT_DIR/web/styles.css" "$APP_DIR/assets/web/"
cp -f "$ROOT_DIR/web/app.js" "$APP_DIR/assets/web/"
cp -f "$ROOT_DIR/web/manifest.json" "$APP_DIR/assets/web/"

echo "[1/6] Compiling Android resources (v$VERSION_NAME / code $VERSION_CODE) with aapt2..."
"$AAPT2" compile --dir "$APP_DIR/res" -o "$BUILD_DIR/res.zip"
"$AAPT2" link \
  -I "$SDK_JAR" \
  --manifest "$MANIFEST" \
  -A "$APP_DIR/assets" \
  --java "$BUILD_DIR/gen" \
  --min-sdk-version 26 \
  --target-sdk-version 34 \
  --version-code "$VERSION_CODE" \
  --version-name "$VERSION_NAME" \
  -o "$BUILD_DIR/unaligned.apk" \
  "$BUILD_DIR/res.zip"

echo "[2/6] Compiling Java sources with javac (-source 8 -target 8)..."
mapfile -t JAVA_FILES < <(find "$APP_DIR/src" "$BUILD_DIR/gen" -name "*.java" | sort)
BOOT_CP="$SDK_JAR"
if [[ -n "$LAMBDA_STUBS" && -f "$LAMBDA_STUBS" ]]; then
  BOOT_CP="$SDK_JAR:$LAMBDA_STUBS"
fi
javac -source 8 -target 8 -Xlint:-options \
  -encoding UTF-8 \
  -bootclasspath "$BOOT_CP" \
  -classpath "$SDK_JAR" \
  -d "$BUILD_DIR/classes" \
  "${JAVA_FILES[@]}"

echo "[3/6] Compiling optimized DEX bytecode with d8 (--release)..."
mapfile -t CLASS_FILES < <(find "$BUILD_DIR/classes" -name "*.class" | sort)
"$D8" --release --min-api 26 --lib "$SDK_JAR" --output "$BUILD_DIR/dex" "${CLASS_FILES[@]}"

echo "[4/6] Packaging classes.dex into APK..."
cp -f "$BUILD_DIR/unaligned.apk" "$BUILD_DIR/packaged.apk"
(
  cd "$BUILD_DIR/dex"
  python3 -c '
import zipfile, sys
with zipfile.ZipFile(sys.argv[1], "a", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
    zf.write("classes.dex", "classes.dex")
' "$BUILD_DIR/packaged.apk"
)

echo "[5/6] Aligning APK with zipalign..."
"$ZIPALIGN" -p -f 4 "$BUILD_DIR/packaged.apk" "$BUILD_DIR/aligned.apk"

if [[ ! -f "$KEYSTORE" ]]; then
  echo "[*] Generating persistent local PKCS12 signing keystore ($KEYSTORE)..."
  keytool -genkeypair \
    -keystore "$KEYSTORE" \
    -storetype PKCS12 \
    -storepass "$STORE_PASS" \
    -keypass "$KEY_PASS" \
    -alias "$KEY_ALIAS" \
    -keyalg RSA \
    -keysize 2048 \
    -validity 10000 \
    -dname "CN=TV Remote Liquid Glass, O=vaipookie, L=Dhaka, C=BD"
fi

echo "[6/6] Signing & verifying final APK..."
"$APKSIGNER" sign \
  --ks "$KEYSTORE" \
  --ks-type PKCS12 \
  --ks-pass "pass:$STORE_PASS" \
  --key-pass "pass:$KEY_PASS" \
  --ks-key-alias "$KEY_ALIAS" \
  --min-sdk-version 26 \
  --v1-signing-enabled true \
  --v2-signing-enabled true \
  --v3-signing-enabled true \
  --out "$OUT_APK" \
  "$BUILD_DIR/aligned.apk"

rm -f "$OUT_APK.idsig"
chmod 644 "$OUT_APK"
"$APKSIGNER" verify --verbose --print-certs "$OUT_APK"
ls -lh "$OUT_APK"
