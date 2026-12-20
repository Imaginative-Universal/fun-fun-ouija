#!/usr/bin/env bash
# check_app.sh's PROBE for memory: what each process holds, once a minute. First MINS_IDLE minutes with the game closed (what the
# emulator does by itself), then while the game plays, until playthrough UNTIL begins, the game dies, or MINS minutes have gone.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija; UNTIL=${UNTIL:-2}; MINS=${MINS:-30}; IDLE=${MINS_IDLE:-3}
T="$OUT/mem.txt"; : > "$T"
sample() {
  { echo "@ $1 $(date +%T) $(grep -E 'story: playthrough|story: l[0-9] ' "$OUT/mem_log.txt" 2>/dev/null | tail -1 | grep -o 'story: .*' | cut -c1-50)"
    $A shell "grep -E 'MemAvailable|SwapFree' /proc/meminfo; dumpsys meminfo $PKG | grep -E 'Native Heap|Dalvik Heap|Graphics|GL mtrack|Unknown|Other dev|TOTAL PSS|TOTAL  |Views|AssetManagers'; echo '== all'; dumpsys meminfo | sed -n '/Total RSS by process/,/Total RSS by OOM/p' | head -14" | tr -d '\r'; } >> "$T" 2>&1
}
$A shell am force-stop $PKG; sleep 5
for i in $(seq 0 $IDLE); do sample idle; [ $i -lt $IDLE ] && sleep 60; done
$A logcat -c; $A logcat -s "FunFunOuija!:V" AndroidRuntime:E > "$OUT/mem_log.txt" & S=$!; trap "kill $S" EXIT
$A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
end=$((SECONDS + MINS*60)); next=$((SECONDS + 20))
while [ $SECONDS -lt $end ]; do
  sleep 4
  [ $SECONDS -ge $next ] && { sample play; next=$((next + 60)); }
  grep -q "story: playthrough $UNTIL," "$OUT/mem_log.txt" && { echo "reached playthrough $UNTIL"; break; }
  [ $SECONDS -gt $((end - MINS*60 + 30)) ] && [ -z "$($A shell pidof $PKG | tr -d '\r')" ] && { echo "the game died"; break; }
done
sample end; echo "samples: $(grep -c '^@' "$T")"
