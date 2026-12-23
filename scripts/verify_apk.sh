#!/usr/bin/env bash
set -euo pipefail

REPO_ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
APK_PATH="${1:-$REPO_ROOT/app/build/outputs/apk/debug/app-debug.apk}"
MANIFEST_PATH="$REPO_ROOT/app/src/main/AndroidManifest.xml"
SRC_MAIN="$REPO_ROOT/app/src/main"
AAPT2="$(find "${ANDROID_HOME:-/workspace/android-sdk}/build-tools" -name aapt2 2>/dev/null | sort -V | tail -n 1 || true)"

echo "=== VibeVault QA, Pure-YouTube, Zero-Placeholder & Play Store Compliance Gate ==="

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
  echo "$BADGING" | grep -qE "(minSdkVersion|sdkVersion):'26'" || { echo "[FAIL] Expected minSdk 26"; exit 1; }
  echo "$BADGING" | grep -q "targetSdkVersion:'35'" || { echo "[FAIL] Expected targetSdk 35"; exit 1; }
  echo "[PASS] APK metadata verified (com.vibevault.app, minSdk=26, targetSdk=35)"

  for perm in READ_MEDIA_AUDIO READ_EXTERNAL_STORAGE WRITE_EXTERNAL_STORAGE MANAGE_EXTERNAL_STORAGE; do
    if echo "$BADGING" | grep -q "android.permission.$perm"; then
      echo "[FAIL] Forbidden/unused permission found in APK: $perm"
      exit 1
    fi
  done
  echo "[PASS] Zero forbidden local-storage permissions in compiled APK"

  for perm in INTERNET ACCESS_NETWORK_STATE FOREGROUND_SERVICE FOREGROUND_SERVICE_MEDIA_PLAYBACK; do
    if ! echo "$BADGING" | grep -q "android.permission.$perm"; then
      echo "[FAIL] Missing required permission in APK: $perm"
      exit 1
    fi
  done
  echo "[PASS] Required online YouTube and media-playback foreground permissions verified"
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

# 4. Pure-YouTube & Play Store compliance source scan (zero Audius, zero scraping, zero MediaStore)
if grep -RniE "audius|youtubei/v1|innertube|yt-dlp|MediaStore\.Audio" "$SRC_MAIN" "$REPO_ROOT/app/build.gradle.kts" >/dev/null 2>&1; then
  echo "[FAIL] Forbidden Audius, scraping, or MediaStore reference found!"
  grep -RniE "audius|youtubei/v1|innertube|yt-dlp|MediaStore\.Audio" "$SRC_MAIN" "$REPO_ROOT/app/build.gradle.kts"
  exit 1
fi
echo "[PASS] Source & Gradle audit clean (100% pure YouTube: zero Audius, zero scraping, zero MediaStore)"

# 5. Hard Zero-Placeholder / Dead-Button Audit
FAIL_AUDIT=0

if grep -RniE "\bTODO\b|\bFIXME\b|NotImplementedError|TODO\(" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Found TODO / FIXME / NotImplementedError in app/src/main:"
  grep -RniE "\bTODO\b|\bFIXME\b|NotImplementedError|TODO\(" "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero TODO / FIXME / NotImplementedError stubs in app/src/main"
fi

if grep -RnE "(onClick|onDismiss|onDismissRequest|onValueChange|onCheckedChange|onToggle|onAction)\s*=\s*\{\s*\}|\.clickable\s*(\([^)]*\))?\s*\{\s*\}" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Found dead/empty click or action lambda in app/src/main:"
  grep -RnE "(onClick|onDismiss|onDismissRequest|onValueChange|onCheckedChange|onToggle|onAction)\s*=\s*\{\s*\}|\.clickable\s*(\([^)]*\))?\s*\{\s*\}" "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero empty onClick / clickable / action lambdas in app/src/main"
fi

if grep -RniE "coming soon|not implemented yet|placeholder screen" "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Found placeholder UI copy in app/src/main:"
  grep -RniE "coming soon|not implemented yet|placeholder screen" "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero placeholder UI copy in app/src/main"
fi

# 6. Error 153 / YouTube IFrame Player 13.x+ compliance guard
YT_VER="$(grep -E 'youtubePlayer\s*=' "$REPO_ROOT/gradle/libs.versions.toml" | grep -oE '[0-9]+' | head -n 1 || echo 0)"
if [[ "${YT_VER:-0}" -lt 13 ]]; then
  echo "[FAIL] android-youtube-player must be >= 13.x to prevent Error 153 (found: ${YT_VER:-unknown})"
  FAIL_AUDIT=1
else
  echo "[PASS] android-youtube-player ${YT_VER}.x+ verified (Error 153 package-origin protection)"
fi

if grep -Rn 'origin("https://www.youtube.com")' "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Hardcoded youtube.com origin found (breaks app-package Referer / triggers Error 153):"
  grep -Rn 'origin("https://www.youtube.com")' "$SRC_MAIN"
  FAIL_AUDIT=1
else
  echo "[PASS] No hardcoded youtube.com IFrame origin override in app/src/main"
fi

# 7. Tracked secrets & API key hygiene guard
if git -C "$REPO_ROOT" ls-files --error-unmatch local.properties >/dev/null 2>&1; then
  echo "[FAIL] local.properties is tracked by git!"
  FAIL_AUDIT=1
else
  echo "[PASS] local.properties is untracked/gitignored"
fi

if grep -RnE 'AIzaSy[0-9A-Za-z_-]{20,}' "$SRC_MAIN" >/dev/null 2>&1; then
  echo "[FAIL] Hardcoded Google/YouTube API key detected in app/src/main!"
  FAIL_AUDIT=1
else
  echo "[PASS] Zero hardcoded Google/YouTube API keys in app/src/main"
fi

if [[ "$FAIL_AUDIT" -ne 0 ]]; then
  echo "=== HARD ZERO-PLACEHOLDER GATE FAILED ==="
  exit 1
fi

echo "=== ALL PURE-YOUTUBE, ZERO-PLACEHOLDER & COMPLIANCE GATES PASSED ==="
