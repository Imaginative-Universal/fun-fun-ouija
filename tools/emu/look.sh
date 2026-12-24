#!/usr/bin/env bash
# Stills in chosen directions at chosen moments, for check_app.sh's PROBE. LOOKS: "<log text>|<seconds after>|<right deg>|<up deg>|<name>;..."
# <right deg> "rec": <up> seconds of film straight ahead; "rec:<right>:<up>": that way.
# WAIT: how many half seconds to wait for each. The game's own log is kept whole in stream.txt, however long the run.
OUT="$1"; A="adb -s emulator-5554"
$A logcat -s "FunFunOuija!:V" AndroidRuntime:E DEBUG:F libc:F > "$OUT/stream.txt" & S=$!; trap "kill $S" EXIT
IFS=';' read -ra L <<<"$LOOKS"
for l in "${L[@]}"; do
  IFS='|' read -r text after right up name <<<"$l"
  for i in $(seq 1 ${WAIT:-400}); do grep -qF "$text" "$OUT/stream.txt" && break; sleep 0.5; done
  [ $i -lt ${WAIT:-400} ] || { echo "never came: $text"; continue; }
  sleep "$after"
  if [ "$right" = rec ]; then
    pico-cli capture record -d emulator-5554 -o "$(cygpath -w "$OUT/$name.mp4")" --replace -t "$up" > "$OUT/$name.out" 2>&1 || { echo "$name failed"; tail -c 400 "$OUT/$name.out"; }
    continue
  fi
  if [ "${right#rec:}" != "$right" ]; then
    IFS=: read -r _ h v <<<"$right"
    printf '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":%s,"verticalDegrees":%s,"durationMs":500}]}' "$h" "$v" > "$OUT/$name.json"
    pico-cli capture record -d emulator-5554 --intent-json "@$(cygpath -w "$OUT/$name.json")" -o "$(cygpath -w "$OUT/$name.mp4")" --replace -t "$up" > "$OUT/$name.out" 2>&1 || { echo "$name failed"; tail -c 400 "$OUT/$name.out"; }
    continue
  fi
  printf '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":%s,"verticalDegrees":%s,"durationMs":300}]}' "$right" "$up" > "$OUT/$name.json"
  rm -f "$OUT/$name.png"
  pico-cli capture screenshot --intent-json "@$(cygpath -w "$OUT/$name.json")" --device emulator-5554 --out "$(cygpath -w "$OUT/$name.png")" --format json > "$OUT/$name.out" 2>&1 || { echo "$name failed"; head -c 600 "$OUT/$name.out"; }
done
