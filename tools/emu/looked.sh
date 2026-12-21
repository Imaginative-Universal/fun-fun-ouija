#!/usr/bin/env bash
# check_app.sh's PROBE: turns to look at each figure or shade as it comes, and says whether it was gone when looked at.
# SHOTS: how many (default 5). Prints the game's own lines about them at the end.
OUT="$1"; A="adb -s emulator-5554"
$A logcat -s "FunFunOuija!:V" > "$OUT/stream.txt" & S=$!; trap "kill $S" EXIT
seen=0; at=0
for i in $(seq 1 360); do
  line=$(grep -E "unseen: [a-z]+ -?[0-9]+ deg aside" "$OUT/stream.txt" | sed -n "$((seen + 1))p")
  if [ -n "$line" ]; then
    seen=$((seen + 1)); deg=$(sed -E 's/.* (-?[0-9]+) deg aside.*/\1/' <<<"$line")
    # The game's degrees are from where the head points, to the left; the camera's are from the start, to the right.
    at=$(( ((at - deg) % 360 + 540) % 360 - 180 ))
    sleep 2
    printf '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":%s,"verticalDegrees":0,"durationMs":400}]}' "$at" > "$OUT/look$seen.json"
    pico-cli capture screenshot --intent-json "@$(cygpath -w "$OUT/look$seen.json")" --device emulator-5554 --out "$(cygpath -w "$OUT/look$seen.png")" --format json > "$OUT/look$seen.out" 2>&1 || echo "look$seen failed"
    [ $seen -ge ${SHOTS:-5} ] && break
  fi
  sleep 0.5
done
sleep 2
grep -E "unseen:" "$OUT/stream.txt" | cut -c1-150
