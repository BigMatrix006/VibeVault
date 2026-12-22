#!/usr/bin/env bash
# Master VibeVault verification suite.
# Usage: scripts/verify_all.sh [--offline]   (--offline skips the live YouTube API call)
# Step 5 (api-key -> scripts/verify_api_key.sh) probes videos.list?part=snippet&chart=mostPopular&maxResults=1
# (1 quota unit) instead of the 100-unit search.list, so builds never consume the 100-searches/day bucket.
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
export JAVA_HOME="${JAVA_HOME:-/workspace/jdk17/jdk-17.0.21.1+2}"
export ANDROID_HOME="${ANDROID_HOME:-/workspace/android-sdk}"
OFFLINE_ARG=""
[[ "${1:-}" == "--offline" ]] && OFFLINE_ARG="--offline"
LOGDIR="$(mktemp -d)"
trap 'rm -rf "$LOGDIR"' EXIT

NAMES=(); RESULTS=()
run_step() {
  local name="$1"; shift
  echo; echo ">>> $name"
  if "$@" >"$LOGDIR/$name.log" 2>&1; then RESULTS+=("PASS"); else RESULTS+=("FAIL"); fi
  NAMES+=("$name")
  tail -n 12 "$LOGDIR/$name.log"
}

gradle_tests_and_build() { ./gradlew :app:testDebugUnitTest :app:assembleDebug --console=plain; }
check_warnings() {
  if grep -Eq '^w: ' "$LOGDIR/gradle-tests-build.log"; then grep -E '^w: ' "$LOGDIR/gradle-tests-build.log"; return 1; fi
  echo "0 Kotlin compiler warnings"
}

run_step "project-integrity" bash scripts/verify_project_integrity.sh
run_step "gradle-tests-build" gradle_tests_and_build
run_step "zero-compiler-warnings" check_warnings
run_step "apk-compliance" bash scripts/verify_apk.sh
run_step "api-key" bash scripts/verify_api_key.sh $OFFLINE_ARG

sum_attr() { grep -ho "$1=\"[0-9]*\"" app/build/test-results/testDebugUnitTest/*.xml 2>/dev/null | grep -o '[0-9]*' | awk '{s+=$1} END {print s+0}'; }
TOTAL=$(sum_attr tests); FAILED=$(sum_attr failures); ERRORS=$(sum_attr errors)

echo; echo "================ VibeVault Verification Summary ================"
printf '%-26s %s\n' "STEP" "RESULT"
EXIT=0
for i in "${!NAMES[@]}"; do
  printf '%-26s %s\n' "${NAMES[$i]}" "${RESULTS[$i]}"
  [[ "${RESULTS[$i]}" == "FAIL" ]] && EXIT=1
done
printf '%-26s %s\n' "unit tests" "$TOTAL total, $FAILED failed, $ERRORS errors"
echo "================================================================"
[[ "$EXIT" == "0" ]] && echo "ALL VERIFICATION STEPS PASSED" || echo "VERIFICATION FAILED"
exit "$EXIT"
