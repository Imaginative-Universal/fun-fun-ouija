#!/usr/bin/env bash
# check_app.sh's PROBE for several lessons in one run of the emulator: PROBE=tools/emu/tour.sh TOUR=<file>.
# Each line of the file: "<lesson> <beat>|<seconds after>|<right deg>|<up deg>|<name>"; a beat is its kind and what, as
# "rite:light" or "do:ceiling", or "log:<text>". Lines of one lesson stand together; "#" starts a comment.
# "9.say:x" is a beat of a later lesson that the game goes on to by itself. A lesson written "8+keep" runs with that flag
# (keep, goodbye, refuse: no name is given, limp: nor a hand, over: the card is started over from the title, jq: the player is JACQUES, desk: as if the scan had found a table, witch: every unseen thing is the one above). RUN=2 to 5: in that playthrough, with its own script. <right> "rec" records <up> seconds straight ahead in place of a still.
# As soon as a lesson's last still is taken the next lesson starts.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija; D=/sdcard/Android/data/$PKG/files
for n in $(grep -v '^#' "$TOUR" | cut -d' ' -f1 | uniq); do
  LOOKS=$(python - "$TOUR" "$n" <<'P'
import json, os, sys
n = sys.argv[2]
out = []
for l in open(sys.argv[1], encoding="utf-8"):
    if not l.startswith(n + " "): continue
    beat, rest = l.strip().split(" ", 1)[1].split("|", 1)
    m = n.split("+")[0]
    if beat[0].isdigit(): m, beat = beat.split(".", 1)
    p = f"app/src/main/assets/script/r{os.environ.get('RUN') or '1'}/lesson_{m}.json"
    if not os.path.exists(p): p = f"app/src/main/assets/script/lesson_{m}.json"
    beats = json.load(open(p, encoding="utf-8"))["beats"]
    kind, what = beat.split(":", 1)
    if kind == "log": text = what
    else:
        i = next(i for i, b in enumerate(beats) if str(b.get(kind)) == what or kind == "shape" and b.get("shape") == what)
        text = f"story: l{m}/{i} "
    out.append(f"{text}|{rest}")
print(";".join(out), end="")
P
)
  echo "lesson $n"
  $A shell "am force-stop $PKG; rm -f $D/lesson* $D/beat* $D/keep $D/goodbye $D/refuse $D/limp $D/slow $D/over $D/jq $D/desk $D/run*; touch $D/lesson${n%%+*} ${RUN:+$D/run$RUN} $([ "${n#*+}" != "$n" ] && for x in $(echo "${n#*+}" | tr + " "); do printf " %s" "$D/$x"; done)"; $A logcat -c
  $A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  LOOKS="$LOOKS" WAIT=${WAIT:-420} bash tools/emu/look.sh "$OUT"
  mv "$OUT/stream.txt" "$OUT/stream$n.txt"
done
