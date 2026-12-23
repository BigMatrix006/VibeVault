#!/usr/bin/env bash
# VibeVault UI audit: hardcoded Color(0x...) outside ui/theme/, @Preview count, oversized UI files.
# Reports findings and exits 0 so it can run as a non-blocking quality snapshot.
set -uo pipefail
ROOT="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
cd "$ROOT"

UI_ROOT="app/src/main/java/com/vibevault/app/ui"
THEME_DIR="$UI_ROOT/theme"

echo "=== VibeVault UI audit ==="

echo
echo "-- Hardcoded Color(0x...) outside ui/theme/ --"
COLOR_HITS=0
if [[ -d "$UI_ROOT" ]]; then
  while IFS= read -r hit; do
    echo "$hit"
    COLOR_HITS=$((COLOR_HITS + 1))
  done < <(grep -Rn --include='*.kt' 'Color(0x' "$UI_ROOT" | grep -v "^${THEME_DIR}/" || true)
fi
echo "Hardcoded Color(0x...) hits outside ui/theme/: $COLOR_HITS"

echo
echo "-- @Preview composables --"
PREVIEW_COUNT=0
if [[ -d "app/src/main" ]]; then
  PREVIEW_COUNT=$(grep -R --include='*.kt' -c '@Preview' app/src/main | awk -F: '{s+=$2} END {print s+0}')
fi
echo "@Preview count: $PREVIEW_COUNT"

echo
echo "-- Oversized UI files (>1000 lines) --"
OVERSIZED=0
if [[ -d "$UI_ROOT" ]]; then
  while IFS= read -r file; do
    lines=$(wc -l < "$file" | tr -d ' ')
    if [[ "$lines" -gt 1000 ]]; then
      echo "$file: $lines lines"
      OVERSIZED=$((OVERSIZED + 1))
    fi
  done < <(find "$UI_ROOT" -name '*.kt' | sort)
fi
echo "Oversized UI files: $OVERSIZED"

echo
echo "=== UI audit complete ==="
exit 0
