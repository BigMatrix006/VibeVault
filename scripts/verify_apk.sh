#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK_PATH="${1:-$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk}"
MANIFEST_PATH="$REPO_ROOT/app/src/main/AndroidManifest.xml"
SRC_MAIN="$REPO_ROOT/app/src/main"
AAPT2="$(find "${ANDROID_HOME:-/workspace/android-sdk}/build-tools" -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"

echo "=== VibeVault QA, Hard Zero-Placeholder & Play Store Compliance Gate ==="

# 1. Check APK exists and is non-empty
if [[ ! -f "$APK_PATH" ]]; then
  echo "[FAIL] Debug APK not found at: $APK_PATH"
  exit 1
fi
APK_SIZE=$(stat -c%s "$APK_PATH")
if [[ "$APK_SIZE" -lt 1000000 ]]; then
  echo "[FAIL] APK size suspiciously small ($APK_SIZE bytes)"
  exit 1
fi
echo "[PASS] APK present: $APK_PATH ($((APK_SIZE / 1024 / 1024)) MB)"

# 2. Validate APK metadata with aapt2 if available
if [[ -n "$AAPT2" ]]; then
  BADGING="$("$AAPT2" dump badging "$APK_PATH")"
  echo "$BADGING" | grep -q "package: name='com.vibevault.app'" || { echo "[FAIL] Wrong package name"; exit 1; }
  echo "$BADGING" | grep -q "sdkVersion:'26'" || { echo "[FAIL] Expected minSdk 26"; exit 1; }
  echo "$BADGING" | grep -q "targetSdkVersion:'34'" || { echo "[FAIL] Expected targetSdk 34"; exit 1; }
  echo "[PASS] APK metadata verified (com.vibevault.app, minSdk=26, targetSdk=34)"

  for perm in READ_MEDIA_AUDIO READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE MANAGE_EXTERNAL_STORAGE; do
    if echo "$BADGING" | grep -q "android.permission.$perm"; then
      echo "[FAIL] Forbidden local-file permission found in APK: $perm"
      exit 1
    fi
  done
  echo "[PASS] Zero forbidden local-storage permissions in compiled APK"

  for perm in INTERNET FOREGROUND_SERVICE_MEDIA_PLAYBACK; do
    if ! echo "$BADGING" | grep -q "android.permission.$perm"; then
      echo "[FAIL] Missing required permission in APK: $perm"
      exit 1
    fi
  done
  echo "[PASS] Required online + Media3 playback permissions verified"
else
  echo "[WARN] aapt2 not found; falling back to zip integrity check"
  unzip -tq "$APK_PATH"
fi

# 3. Manifest security check
if ! grep -q 'android:usesCleartextTraffic="false"' "$MANIFEST_PATH"; then
  echo "[FAIL] AndroidManifest.xml must enforce usesCleartextTraffic=false"
  exit 1
fi
echo "[PASS] HTTPS-only traffic enforced in AndroidManifest.xml"

# 4. Play Store compliance source scan (no scraping / InnerTube / MediaStore)
if grep -RniE "youtubei/v1|innertube|yt-dlp|MediaStore\.Audio" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Forbidden scraping or MediaStore reference found in app/src/main!"
  grep -RniE "youtubei/v1|innertube|yt-dlp|MediaStore\.Audio" "$SRC_MAIN"
  exit 1
fi
echo "[PASS] Source compliance audit clean (no scraping, no InnerTube, no MediaStore)"

# 5. Hard Zero-Placeholder / Dead-Button Audit
FAIL_AUDIT=0

# 5a. TODO / FIXME / NotImplementedError / TODO()
if grep -RniE "\bTODO\b|\bFIXME\b|NotImplementedError|TODO\(" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Found TODO / FIXME / NotImplementedError in app/src/main:"
  grep -RniE "\bTODO\b|\bFIXME\b|NotImplementedError|TODO\(" "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero TODO / FIXME / NotImplementedError stubs in app/src/main"
fi

# 5b. Empty click/action lambdas: onClick = {}, clickable {}, onValueChange = {}, onDismiss = {}
if grep -RnE "(onClick|onDismiss|onDismissRequest|onValueChange|onCheckedChange|onToggle|onAction)\s*=\s*\{\s*\}|\.clickable\s*(\([^)]*\))?\s*\{\s*\}" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Found dead/empty click or action lambda in app/src/main:"
  grep -RnE "(onClick|onDismiss|onDismissRequest|onValueChange|onCheckedChange|onToggle|onAction)\s*=\s*\{\s*\}|\.clickable\s*(\([^)]*\))?\s*\{\s*\}" "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero empty onClick / clickable / action lambdas in app/src/main"
fi

# 5c. Placeholder UI copy ("coming soon", "not implemented", "placeholder")
if grep -RniE "coming soon|not implemented yet|placeholder screen" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Found placeholder UI copy in app/src/main:"
  grep -RniE "coming soon|not implemented yet|placeholder screen" "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero placeholder UI copy in app/src/main"
fi

if [[ "$FAIL_AUDIT" -ne 0 ]]; then
  echo "=== HARD ZERO-PLACEHOLDER GATE FAILED ==="
  exit 1
fi

echo "=== ALL QA, ZERO-PLACEHOLDER & COMPLIANCE GATES PASSED ==="
