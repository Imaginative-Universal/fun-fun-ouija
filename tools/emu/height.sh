#!/usr/bin/env bash
# check_app.sh's PROBE, with FRESH=1 FLAG=height: the Table height button, every way it can be used, with stills.
OUT="$1"; A="adb -s emulator-5554"; log() { $A logcat -d -v time -s "FunFunOuija!:V" AndroidRuntime:E; }
still() { rm -f "$OUT/$1.png"; pico-cli capture screenshot --intent-json '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":0,"verticalDegrees":0,"durationMs":50}]}' --device emulator-5554 --out "$(cygpath -w "$OUT/$1.png")" --format json > "$OUT/$1.out" 2>&1 || echo "still $1 failed"; }
until_log() { local end=$((SECONDS + $2)); while [ $SECONDS -lt $end ]; do local l; l=$(log); grep -q "FATAL EXCEPTION" <<<"$l" && { echo crashed; return 1; }; grep -qE "$1" <<<"$l" && return 0; sleep 0.3; done; echo "never came: $1"; return 1; }
until_log "autoplay: step 0" 60 && still look
until_log "height: open" 120 && still height
until_log "height: the hand lies" 60 && still measured
until_log "table: shown by hand" 60 && still shown
until_log "height: looking again" 60 && still again
until_log "autoplay: no table" 1 ; sleep 1
n=$(log | grep -cE "story: l1/"); end=$((SECONDS + 60)); while [ $SECONDS -lt $end ] && [ "$(log | grep -cE 'story: l1/')" -le "$n" ]; do sleep 0.5; done
[ "$(log | grep -cE 'story: l1/')" -gt "$n" ] && echo "the lesson goes on" || echo "THE LESSON STOPPED"
log | grep -E "height:|table: (set|stand|table|shown)|walls: |autoplay: no|frame failed|FATAL|story: l1/" | cut -c7-150
