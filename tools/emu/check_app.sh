#!/usr/bin/env bash
# Emulator check of one app: takes the shared lock, starts a fresh eyrie_62, installs, launches with autoplay,
# saves screenshots and a clip under shots/<app>/, then stops the emulator and empties the lock.
#   bash tools/emu/check_app.sh <name for shots/> [record seconds, default 30] [lesson to start at, 1-9]
set -u
export MSYS_NO_PATHCONV=1
APP=$1; SECS=${2:-30}; LESSON=${3:-}
cd "$(dirname "$0")/../.."
ROOT=$PWD; OUT=$ROOT/shots/$APP; mkdir -p "$OUT"; WOUT=$(cygpath -w "$OUT")
PKG=com.jamesashley.ouija
# APK_FILE: check a kept copy, so that a build meanwhile cannot change what is being checked.
APK=${APK_FILE:-$ROOT/app/build/outputs/apk/debug/app-debug.apk}
L=/d/Source/Repos/.emu-lock
TAG="fun-fun-ouiji: check $(date '+%F %H:%M')"
until [ -z "$(cat $L)" ]; do echo "lock held: $(cat $L)"; sleep 20; done
printf '%s\n' "$TAG" > $L; sleep 1
[ "$(cat $L)" = "$TAG" ] || { echo "lost the lock race"; exit 1; }
release() { adb -s emulator-5554 shell am force-stop $PKG >/dev/null 2>&1; [ -n "${CLEAN:-}" ] && adb -s emulator-5554 uninstall $PKG >/dev/null 2>&1; pico-cli emulator stop >/dev/null 2>&1; [ "$(cat $L)" = "$TAG" ] && : > $L; echo "released"; }
trap release EXIT
A="adb -s emulator-5554"
pico-cli emulator stop >/dev/null 2>&1; sleep 3
(timeout 280 pico-cli emulator start --avd eyrie_62 --yes > "$OUT/emu_start.log" 2>&1 &)
for i in $(seq 1 150); do [ "$($A shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = "1" ] && break; sleep 2; done
# Ready when a window has the focus and the package manager answers, twice running.
ok=0; for i in $(seq 1 45); do
  if $A shell dumpsys window 2>/dev/null | grep -q "mCurrentFocus=Window" && $A shell pm path android 2>/dev/null | grep -q package; then ok=$((ok+1)); else ok=0; fi
  [ $ok -ge 2 ] && break; sleep 1
done
[ $ok -ge 2 ] || echo "warning: the emulator never looked ready"
# FLAG=slow: a player who dawdles at every rite, until she hurries them. RUN=2 to 5: in that playthrough. FRESH=1: as on the first launch, with nothing remembered.
[ -n "${FRESH:-}" ] && $A shell pm clear $PKG >/dev/null 2>&1
# CLEAN=1: for a build signed with another key (a release): our app is taken off the emulator before and after.
[ -n "${CLEAN:-}" ] && $A uninstall $PKG >/dev/null 2>&1
$A install -r -g "$(cygpath -w "$APK")" | tail -1
$A shell mkdir -p /sdcard/Android/data/$PKG/files
$A logcat -G 16M   # a long run overran the default buffer and lost the start
$A shell "cd /sdcard/Android/data/$PKG/files && rm -f lesson* beat* run* goodbye keep new height nearhole still slow witch over jq; touch /sdcard/Android/data/$PKG/files/autoplay ${LESSON:+/sdcard/Android/data/$PKG/files/lesson$LESSON} ${RUN:+/sdcard/Android/data/$PKG/files/run$RUN} ${FLAG:+/sdcard/Android/data/$PKG/files/$FLAG}"
# Launch, then wait for the app's own "built" line. The home screen can still be arriving and push the Stage into the
# background (it did on 19 December): then start the app again.
up=0
for try in 1 2 3 4; do
  $A shell am force-stop $PKG; $A logcat -c
  $A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  for i in $(seq 1 60); do $A logcat -d 2>/dev/null | grep -qE ": built in [0-9]+ ms|FATAL EXCEPTION" && break; sleep 0.5; done
  LOG=$($A logcat -d 2>/dev/null)
  grep -q "FATAL EXCEPTION" <<<"$LOG" && { echo "crashed at start"; break; }
  if grep -q ": built in" <<<"$LOG" && ! grep -qE "dispatch container background.*pkg=$PKG" <<<"$LOG"; then up=1; break; fi
  echo "try $try: the Stage was not in front, starting again"
done
[ $up = 1 ] || echo "warning: the Stage never came to the front"
# PROBE=<script> runs that in place of a recording (it gets the output folder), to turn the view and take stills.
if [ -n "${PROBE:-}" ]; then bash "$PROBE" "$OUT"; $A logcat -d > "$OUT/logcat.txt"; exit; fi
pico-cli capture record -d emulator-5554 -o "$(cygpath -w "$OUT/raw.mp4")" --replace -t $SECS 2>&1 | tail -3
[ -f "$OUT/raw.mp4" ] || { sleep 3; pico-cli capture record -d emulator-5554 -o "$(cygpath -w "$OUT/raw.mp4")" --replace -t $SECS 2>&1 | tail -3; }
$A logcat -d > "$OUT/logcat.txt"
PID=$($A shell pidof $PKG | tr -d '\r')
grep -E "^[0-9-]+ [0-9:.]+ +${PID:-x} +${PID:-x} I " "$OUT/logcat.txt" | grep -E "built|frames|autoplay: step [0-9]+$|did not|failed" | cut -c1-160 | head -30
grep -E "FATAL EXCEPTION|AndroidRuntime: (java|Caused|	at com.jamesashley)" "$OUT/logcat.txt" | head -20
bash tools/emu/clip.sh "$APP"
echo "clip: $OUT/$APP.mp4"
