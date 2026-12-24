#!/usr/bin/env bash
# Builds a few plots in every biome and prints what a player finds there. Usage: tools/survey.sh [plots per biome] [seed]
cd "$(dirname "$0")/.." || exit 1
python3 tools/gen_worldgen.py || exit 1
rm -rf run-worldtest/out run-worldtest/gametestworld run-worldtest/world
LOG=run-worldtest/survey.log; mkdir -p run-worldtest; touch run-worldtest/server.properties
timeout 600 ./gradlew --offline runWorldTest -Psurvey="${1:-3}" -Pviews="$VIEWS" -Pseed="${2:-4242}" > "$LOG" 2>&1
grep -nE "WORLDTEST|ERROR|Exception|error:|far chunk|cycle|Caused" "$LOG" | cut -c1-900 | head -150
[ -f run-worldtest/out/names.csv ] && python3 tools/survey.py
