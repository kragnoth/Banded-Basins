#!/usr/bin/env bash
# Regenerate the JSON, build a world headlessly, and draw it. Usage: tools/worldtest.sh [chunks] [x,z|auto] [seed]
# Set NO_OVERVIEW=1 to skip the wide map, which saves about 20 seconds.
cd "$(dirname "$0")/.." || exit 1
python3 tools/gen_worldgen.py || exit 1
rm -rf run-worldtest/out run-worldtest/gametestworld run-worldtest/world
# Online there is nothing downloaded yet to work from.
[ -z "$CI" ] && OFFLINE=--offline
LOG=run-worldtest/last.log; mkdir -p run-worldtest; touch run-worldtest/server.properties
timeout 400 ./gradlew $OFFLINE runWorldTest -Pchunks="${1:-20}" -Pat="${2:-auto}" -Pseed="${3:-4242}" > "$LOG" 2>&1
grep -nE "WORLDTEST|ERROR|Exception|error:|far chunk|cycle|Caused" "$LOG" | cut -c1-600 | head -150
[ -d run-worldtest/out ] && python3 tools/render.py
