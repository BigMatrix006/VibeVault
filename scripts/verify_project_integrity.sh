#!/usr/bin/env bash
# VibeVault project integrity verification (no build required).
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
FAIL=0
pass() { echo "[PASS] $1"; }
fail() { echo "[FAIL] $1"; FAIL=1; }

# 1. Gradle wrapper
if [[ -x gradlew && -f gradlew.bat && -f gradle/wrapper/gradle-wrapper.properties ]] && \
   python3 -c 'import zipfile,sys; sys.exit(0 if "org/gradle/wrapper/GradleWrapperMain.class" in zipfile.ZipFile("gradle/wrapper/gradle-wrapper.jar").namelist() else 1)' 2>/dev/null && \
   grep -q '^distributionUrl=https\\://services.gradle.org/distributions/gradle-' gradle/wrapper/gradle-wrapper.properties; then
  pass "Gradle wrapper scripts, properties, and jar are present and valid"
else fail "Gradle wrapper files missing or invalid"; fi

# 2. Version catalog & settings
if [[ -f gradle/libs.versions.toml ]] && grep -q 'youtube-player-core' gradle/libs.versions.toml && \
   grep -q 'rootProject.name = "VibeVault"' settings.gradle.kts && grep -q 'include(":app")' settings.gradle.kts; then
  pass "libs.versions.toml and settings.gradle.kts verified"
else fail "libs.versions.toml or settings.gradle.kts invalid"; fi

# 3. XML well-formedness (manifest + res)
XML_BAD=0
while IFS= read -r f; do
  python3 -c 'import sys,xml.dom.minidom; xml.dom.minidom.parse(sys.argv[1])' "$f" 2>/dev/null || { echo "  malformed: $f"; XML_BAD=1; }
done < <(find app/src/main -name '*.xml')
if [[ "$XML_BAD" == "0" ]] && grep -q 'android:name=".VibeVaultApplication"' app/src/main/AndroidManifest.xml && \
   grep -q 'android.permission.INTERNET' app/src/main/AndroidManifest.xml; then
  pass "AndroidManifest.xml and res/ XML are well-formed with required declarations"
else fail "Manifest or resource XML problem"; fi

# 4. Room schema parity
if python3 - <<'PY'
import json, sys
d = "app/schemas/com.vibevault.app.core.data.local.VibeVaultDatabase/"
a = json.load(open(d + "1.json"))["database"]; b = json.load(open(d + "2.json"))["database"]
tables = {"tracks", "tracks_fts", "playlists", "playlist_tracks", "playback_history", "queue_items"}
ok = a["version"] == 1 and b["version"] == 2 and a["identityHash"] == b["identityHash"]
ok = ok and {e["tableName"] for e in a["entities"]} == tables == {e["tableName"] for e in b["entities"]}
ok = ok and not any(s in json.dumps(x).lower() for x in (a, b) for s in ("audius", "streamurl", "dsp_presets", "mediastore"))
sys.exit(0 if ok else 1)
PY
then pass "Room schemas 1.json and 2.json are valid, in parity, and free of legacy tables"
else fail "Room schema parity check failed"; fi

# 5. ProGuard
if grep -q 'com.pierfrancescosoffritti.androidyoutubeplayer' app/proguard-rules.pro; then pass "proguard-rules.pro keeps the YouTube IFrame player"
else fail "proguard-rules.pro missing YouTube player keep rule"; fi

# 6. docs
if [[ -f docs/README.md ]]; then pass "docs/ present"; else fail "docs/README.md missing"; fi

# 6b. Android/iOS visual parity
if python3 -W error scripts/check_visual_parity.py >/dev/null; then
  pass "Android Compose and iOS SwiftUI visual contracts match"
else
  fail "Android/iOS visual parity drift detected"
  python3 -W error scripts/check_visual_parity.py || true
fi

# 7. Secrets
if grep -REq 'AIza[0-9A-Za-z_-]{30,}' app/src app/build.gradle.kts build.gradle.kts docs 2>/dev/null; then fail "Hardcoded Google API key found"
else pass "Zero hardcoded secrets"; fi
if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  if git check-ignore -q local.properties && [[ -z "$(git ls-files -- local.properties)" ]]; then pass "local.properties is gitignored and untracked"
  else fail "local.properties is not protected by gitignore"; fi
fi

# 8. Stubs / dead buttons
if grep -RniE '\bTODO\b|\bFIXME\b|NotImplementedError' app/src/main >/dev/null; then fail "TODO/FIXME/NotImplementedError found in app/src/main"
else pass "Zero TODO / FIXME / NotImplementedError stubs"; fi
if grep -RnE '(onClick|onDismiss|onDismissRequest|onValueChange|onCheckedChange)\s*=\s*\{\s*\}|\.clickable\s*(\([^)]*\))?\s*\{\s*\}' app/src/main >/dev/null; then fail "Empty onClick/clickable found"
else pass "Zero empty onClick / clickable lambdas"; fi

# 9. Legacy leftovers
if grep -RniE 'audius|exoplayer|MediaStore\.Audio' app/src/main app/build.gradle.kts gradle/libs.versions.toml >/dev/null; then fail "Audius/ExoPlayer/MediaStore leftovers found"
else pass "Zero Audius / ExoPlayer / MediaStore leftovers"; fi
if grep -q 'androidx.media3:media3-common:1.5.1\|media3-common' gradle/libs.versions.toml && \
   grep -q 'media3-session' gradle/libs.versions.toml && \
   grep -q 'libs.androidx.media3.common' app/build.gradle.kts && \
   grep -q 'libs.androidx.media3.session' app/build.gradle.kts && \
   grep -q 'VibePlaybackService' app/src/main/AndroidManifest.xml && \
   grep -q 'FOREGROUND_SERVICE_MEDIA_PLAYBACK' app/src/main/AndroidManifest.xml; then
  pass "Media3 1.5.1 session playback service is declared"
else fail "Media3 playback service wiring missing"; fi

if [[ "$FAIL" == "0" ]]; then echo "=== PROJECT INTEGRITY CHECKS PASSED ==="; else echo "=== PROJECT INTEGRITY CHECKS FAILED ==="; fi
exit "$FAIL"
