#!/usr/bin/env bash
# check_app.sh's PROBE: how the game starts. Use with FRESH=1. The first launch, then one with a saved game (both left
# alone, so the times are true), then Restart, with a still of the opening while the rest is being made.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija; D=/sdcard/Android/data/$PKG/files
log() { $A logcat -d -v time -s "FunFunOuija!:V" AndroidRuntime:E; }
until_log() { # text, how many times, seconds at most
  local end=$((SECONDS + $3)); while [ $SECONDS -lt $end ]; do local l; l=$(log)
    grep -q "FATAL EXCEPTION" <<<"$l" && { echo "crashed"; return 1; }
    [ "$(grep -cE "$1" <<<"$l")" -ge "$2" ] && return 0; sleep 0.5; done; echo "never came: $1"; return 1; }
still() { rm -f "$OUT/$1.png"; pico-cli capture screenshot --intent-json '{"version":1,"steps":[{"kind":"in-place","horizontalDegrees":0,"verticalDegrees":0,"durationMs":50}]}' --device emulator-5554 --out "$(cygpath -w "$OUT/$1.png")" --format json > "$OUT/$1.out" 2>&1 || { echo "still $1 failed"; head -c 300 "$OUT/$1.out"; }; }
times() { echo "--- $1"; log > "$OUT/$2.txt"
  grep -E "panels:|opening after|built in|held for|acts:|autoplay: (step|no table)|story: playthrough|table: |story: l[0-9]/0 |frames:|failed|FATAL EX|did not load|opening:|title:" "$OUT/$2.txt" | cut -c7-190 | head -40; }
until_log "story: l[0-9]/1 " 1 120; times "first launch" first
$A shell "am force-stop $PKG; rm -f $D/lesson* $D/run* $D/new"; $A logcat -c
$A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
until_log "story: l[0-9]/1 " 1 120; times "saved game" saved
$A logcat -c; $A shell touch $D/restart
if until_log "opening after" 1 60; then
  for n in open1 open2 open3; do still $n; log | grep -c "built in" | sed "s/^/built by $n: /"; done
  # The request to look down, a moment after Play.
  until_log "autoplay: step 0" 1 60 && { sleep 2.5; still look1; still look2; }
  until_log "story: l[0-9]/1 " 1 120
fi
times "after Restart" restart
