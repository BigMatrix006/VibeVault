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

gradle_tests_and_build() { ./gradlew :shared:testDebugUnitTest :shared:lintDebug :app:testDebugUnitTest :app:lintDebug :app:assembleDebug --warning-mode=fail --console=plain; }
check_warnings() {
  local log="$LOGDIR/gradle-tests-build.log"
  local lint_xml="app/build/reports/lint-results-debug.xml"
  local lint_txt=""
  local failed=0

  if grep -Eq '^[we]: ' "$log"; then
    echo "Kotlin compiler warnings/errors:"
    grep -E '^[we]: ' "$log"
    failed=1
  else
    echo "0 Kotlin compiler warnings/errors"
  fi

  if grep -Eiq '^(WARNING|Warning):|[[:space:]]warning:|Deprecated Gradle|has been deprecated|is deprecated and|deprecation' "$log"; then
    echo "Gradle warnings/deprecations:"
    grep -Ein '^(WARNING|Warning):|[[:space:]]warning:|Deprecated Gradle|has been deprecated|is deprecated and|deprecation' "$log"
    failed=1
  else
    echo "0 Gradle warnings/deprecations"
  fi

  if [[ -f app/build/intermediates/lint_intermediate_text_report/debug/lint-results-debug.txt ]]; then
    lint_txt="app/build/intermediates/lint_intermediate_text_report/debug/lint-results-debug.txt"
  elif [[ -f app/build/reports/lint-results-debug.txt ]]; then
    lint_txt="app/build/reports/lint-results-debug.txt"
  fi

  if [[ ! -f "$lint_xml" ]]; then
    echo "Android Lint report missing: $lint_xml"
    failed=1
  elif ! python3 - "$lint_xml" <<'PY'
import sys, xml.etree.ElementTree as ET
path = sys.argv[1]
try:
    root = ET.parse(path).getroot()
except Exception as exc:
    print(f"Android Lint report unreadable: {path}: {exc}")
    sys.exit(1)
bad = []
for issue in root.findall("issue"):
    severity = (issue.get("severity") or "").strip()
    if severity.lower() in {"error", "fatal", "warning"}:
        bad.append(f"{severity}: {issue.get('id')} {issue.get('message')}")
if bad:
    print("Android Lint errors/warnings:")
    print("\n".join(bad))
    sys.exit(1)
print("0 Android Lint errors/warnings")
PY
  then
    failed=1
  fi

  if [[ -n "$lint_txt" ]]; then
    if grep -Eq 'No issues found\.' "$lint_txt"; then
      echo "Android Lint text report: No issues found."
    elif grep -Eiq 'Warning:|Error:' "$lint_txt"; then
      echo "Android Lint text report contains errors/warnings:"
      grep -Ei 'Warning:|Error:' "$lint_txt"
      failed=1
    fi
  fi

  return "$failed"
}

run_step "project-integrity" bash scripts/verify_project_integrity.sh
run_step "visual-parity" python3 -W error scripts/check_visual_parity.py
run_step "visual-parity-tests" python3 -W error scripts/test_check_visual_parity.py
run_step "gradle-tests-build" gradle_tests_and_build
run_step "zero-warnings" check_warnings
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
