#!/usr/bin/env bash
# Verifies the YouTube Data API v3 key configuration without ever printing the key.
# Usage: scripts/verify_api_key.sh [--offline]   (--offline skips the live API call)
set -uo pipefail

ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"
OFFLINE=0
[[ "${1:-}" == "--offline" ]] && OFFLINE=1
FAIL=0
pass() { echo "[PASS] $1"; }
fail() { echo "[FAIL] $1"; FAIL=1; }

LOCAL="local.properties"
KEY=""
if [[ -f "$LOCAL" ]]; then
  KEY="$(sed -n 's/^[[:space:]]*YOUTUBE_API_KEY[[:space:]]*=[[:space:]]*//p' "$LOCAL" | tail -n1 | tr -d '\r' | sed 's/[[:space:]]*$//')"
fi
if [[ -z "$KEY" && -n "${YOUTUBE_API_KEY:-}" ]]; then KEY="$YOUTUBE_API_KEY"; fi

if [[ -n "$KEY" ]]; then pass "YOUTUBE_API_KEY is present (value hidden)"; else fail "YOUTUBE_API_KEY is missing from local.properties"; fi

if git rev-parse --is-inside-work-tree >/dev/null 2>&1; then
  if git check-ignore -q "$LOCAL"; then pass "local.properties is gitignored"; else fail "local.properties is NOT gitignored"; fi
  if [[ -z "$(git ls-files -- "$LOCAL")" ]]; then pass "local.properties is not tracked by git"; else fail "local.properties IS tracked by git"; fi
  if [[ -n "$KEY" ]] && git grep -qF -- "$KEY" $(git rev-list --all 2>/dev/null) 2>/dev/null; then
    fail "The API key value appears in git history"
  elif [[ -n "$KEY" ]]; then
    pass "API key value does not appear in git history"
  fi
else
  echo "[SKIP] Not a git repository; skipping git checks"
fi

if grep -REq 'AIza[0-9A-Za-z_-]{30,}' app/src 2>/dev/null; then
  fail "A hardcoded Google API key literal was found in app/src"
else
  pass "Zero hardcoded API keys in app/src"
fi
if [[ -n "$KEY" ]] && grep -RqF -- "$KEY" app/src app/build.gradle.kts build.gradle.kts scripts docs 2>/dev/null; then
  fail "The configured API key value is hardcoded in project sources"
elif [[ -n "$KEY" ]]; then
  pass "Configured API key value is not hardcoded in sources, scripts, or docs"
fi

if [[ "$OFFLINE" == "1" ]]; then
  echo "[SKIP] Live YouTube Data API v3 check skipped (--offline)"
elif [[ -z "$KEY" ]]; then
  fail "Live YouTube Data API v3 check cannot run without a key"
else
  BODY="$(mktemp)"
  trap 'rm -f "$BODY"' EXIT
  # Quota-friendly probe: videos.list?chart=mostPopular costs 1 unit (search.list would cost 100 units
  # of the separate 100-searches/day bucket). Key passed via curl config on stdin so it never appears
  # in the process list or output.
  CODE="$(printf 'url = "https://www.googleapis.com/youtube/v3/videos?part=snippet&chart=mostPopular&maxResults=1"\n' | \
    curl -sS -G --max-time 20 -o "$BODY" -w '%{http_code}' -K - --data-urlencode "key=$KEY" 2>/dev/null || echo "000")"
  if [[ "$CODE" == "200" ]]; then
    COUNT="$(python3 -c 'import json,sys
try:
  d=json.load(open(sys.argv[1])); print(sum(1 for i in d.get("items",[]) if isinstance(i.get("id"), str) and i.get("id")))
except Exception: print(0)' "$BODY")"
    if [[ "$COUNT" -gt 0 ]]; then pass "Live YouTube Data API v3 videos.list (mostPopular chart, 1 quota unit) returned HTTP 200 with $COUNT video(s)"
    else fail "Live YouTube Data API v3 videos.list returned HTTP 200 but no videos"; fi
  else
    fail "Live YouTube Data API v3 videos.list failed with HTTP $CODE"
  fi
fi

if [[ "$FAIL" == "0" ]]; then echo "=== API KEY CHECKS PASSED ==="; else echo "=== API KEY CHECKS FAILED ==="; fi
exit "$FAIL"
