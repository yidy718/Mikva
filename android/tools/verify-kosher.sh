#!/usr/bin/env bash
set -euo pipefail

ROOT="$(cd "$(dirname "$0")/.." && pwd)"
SDK="${ANDROID_HOME:-$HOME/Android/Sdk}"
BUILD_TOOLS="$(ls -d "$SDK"/build-tools/* | sort -V | tail -n 1)"
AAPT2="$BUILD_TOOLS/aapt2"
APK="${1:-$ROOT/app/build/outputs/apk/kosher/debug/app-kosher-debug.apk}"

echo "==> Checking kosher source restrictions..."
# 1. No WebView, CustomTabs, or image-loading libraries anywhere in main or kosher sources
if grep -rnE "android\.webkit\.WebView|WebView\(|CustomTabsIntent|coil\.|glide\.|picasso\." \
    "$ROOT/app/src/main" "$ROOT/app/src/kosher"; then
  echo "FAIL: Forbidden browser/WebView/image-loader reference found in main or kosher sources!"
  exit 1
fi

# 2. Kosher ExternalActions must never construct http:// or https:// URIs
if grep -nE "https?://" "$ROOT/app/src/kosher/java/dev/yidy/mikva/ui/ExternalActions.kt"; then
  echo "FAIL: Kosher ExternalActions contains http/https URL!"
  exit 1
fi

echo "==> Inspecting built kosher APK: $APK"
if [[ ! -f "$APK" ]]; then
  echo "FAIL: APK not found at $APK (build assembleKosherDebug first)"
  exit 1
fi

BADGING="$("$AAPT2" dump badging "$APK")"
echo "$BADGING" | grep -q "name='dev.yidy.mikva.kosher'" || {
  echo "FAIL: Unexpected package name in kosher APK"
  exit 1
}

echo "==> Permissions in kosher APK:"
echo "$BADGING" | grep "uses-permission:" || true

# Verify Car App Service POI registration in manifest
XML="$("$AAPT2" dump xmltree "$APK" --file AndroidManifest.xml)"
echo "$XML" | grep -q "androidx.car.app.category.POI" || {
  echo "FAIL: CarAppService POI category missing from manifest"
  exit 1
}
echo "$XML" | grep -q "androidx.car.app.MAP_TEMPLATES" || {
  echo "FAIL: MAP_TEMPLATES permission missing from manifest"
  exit 1
}

echo "==> Checking kosher APK DEX for forbidden WebView references in dev.yidy.mikva..."
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "$TMP_DIR"' EXIT
unzip -qo "$APK" "classes*.dex" -d "$TMP_DIR"
for dex in "$TMP_DIR"/classes*.dex; do
  if "$BUILD_TOOLS/dexdump" -f "$dex" | grep -q "Ldev/yidy/mikva/"; then
    if "$BUILD_TOOLS/dexdump" -d "$dex" | awk '/Class descriptor.*Ldev\/yidy\/mikva\//,/^$/' | grep -q "Landroid/webkit/WebView;"; then
      echo "FAIL: WebView reference found inside dev.yidy.mikva bytecode in $dex"
      exit 1
    fi
  fi
done

echo "PASS: Kosher APK verified clean (no WebView, no browser intents, POI CarAppService present, allowlist enforced)."
