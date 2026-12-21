#!/usr/bin/env bash
# Runs the desktop tests for the image-processing core and other plain-Java logic (JDK only, no Android).
# Every test exits with a non-zero status when something fails, so this script (and CI) fails too.
set -euo pipefail
cd "$(dirname "$0")/.."
OUT=build/tests; rm -rf "$OUT"; mkdir -p "$OUT"
javac -nowarn -encoding UTF-8 -d "$OUT" src/com/filmscan/core/*.java \
  src/com/filmscan/app/SavedQuery.java src/com/filmscan/app/AutoDelete.java \
  test/*.java test/com/filmscan/core/*.java test/com/filmscan/app/*.java
failed=()
run() {
  local name="${1##*.}"
  echo "== $name"
  local log; log="$(mktemp)"
  if java -cp "$OUT" "$1" > "$log" 2>&1; then tail -"${TAIL:-3}" "$log"
  else cat "$log"; failed+=("$name"); fi
  rm -f "$log"
}
for t in DetectTest SnapTest AspectTest PreviewGeometryTest RedactTest StripRenderTest LayoutGeometryTest \
         SavedQueryTest PdfTest; do run "$t"; done
for t in $(cd test && find com -name '*Test.java' | sed 's|\.java$||; s|/|.|g' | sort); do run "$t"; done
if [ ${#failed[@]} -gt 0 ]; then echo; echo "FAILED: ${failed[*]}"; exit 1; fi
echo; echo "All tests passed."
