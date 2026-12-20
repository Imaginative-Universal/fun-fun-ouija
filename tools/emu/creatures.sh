#!/usr/bin/env bash
# check_app.sh's PROBE (with FLAG=still): waits for each skitter or reach the game logs, turns to its heading and looks
# down at it a few seconds later. SHOTS: how many to take (default 4).
OUT="$1"; A="adb -s emulator-5554"
$A logcat -s "FunFunOuija!:V" > "$OUT/stream.txt" & S=$!; trap "kill $S" EXIT
seen=0; n=0
for i in $(seq 1 480); do
  line=$(grep -E "unseen: [0-9]+ (skitter|reach) -?[0-9]+ deg" "$OUT/stream.txt" | sed -n "$((seen + 1))p")
  if [ -n "$line" ]; then
    seen=$((seen + 1))
    kind=$(sed -E 's/.*unseen: [0-9]+ (skitter|reach) .*/\1/' <<<"$line"); deg=$(sed -E 's/.* (-?[0-9]+) deg.*/\1/' <<<"$line")
    # The game's yaw turns left; the camera's horizontal degrees turn right. Its own yaw at the start is about 0.
    right=$(( (-deg % 360 + 540) % 360 - 180 ))
    sleep $([ "$kind" = reach ] && echo 6 || echo 2)
    name="${kind}_$seen"
    printf '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":%s,"verticalDegrees":-55,"durationMs":300}]}' "$right" > "$OUT/$name.json"
    pico-cli capture screenshot --intent-json "@$(cygpath -w "$OUT/$name.json")" --device emulator-5554 --out "$(cygpath -w "$OUT/$name.png")" --format json > "$OUT/$name.out" 2>&1 || echo "$name failed"
    echo "$name at $deg deg, turned $right"
    n=$((n + 1)); [ $n -ge ${SHOTS:-4} ] && break
  fi
  sleep 0.5
done
