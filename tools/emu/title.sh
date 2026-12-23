#!/usr/bin/env bash
# check_app.sh's PROBE: the opening filmed, then the title with two players saved: who is it, go on or start over, sure?;
# and "Erase all saves" asked and answered. Prints Koko's book after each. Overwrites the emulator's save.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija; D=/sdcard/Android/data/$PKG/files; export MSYS_NO_PATHCONV=1
book() { echo "--- $1"; $A shell "run-as $PKG cat shared_prefs/save.xml" | python -c "
import sys,re,html,json
m=re.search(r'name=\"book\">(.*?)</string>',sys.stdin.read(),re.S); b=json.loads(html.unescape(m[1])) if m else {}
for n,f in b.items(): print('  ',repr(n),{k:f.get(k) for k in ('plays','lesson','beat')})
if not b: print('   empty')"; }
open_() { $A shell "am force-stop $PKG; rm -f $D/lesson* $D/run* $D/new $D/over $D/restart; touch $D/autoplay $1"; $A logcat -c; }
start() { $A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; }
open_ "$D/over"
python - <<'P' | $A shell "run-as $PKG sh -c 'cat > shared_prefs/save.xml'"
import json,html
b={'MAY':{'name':'MAY','known':'1','plays':'1','lesson':'5','beat':'3','stamps':'5','last':'200'},'TOM':{'name':'TOM','lesson':'2','beat':'4','stamps':'2','last':'100'}}
print("<?xml version='1.0' encoding='utf-8' standalone='yes' ?>\n<map>\n    <string name=\"book\">"+html.escape(json.dumps(b))+"</string>\n</map>")
P
book "two players"; start
LOOKS="opening after|0|rec|16|opening;title: |1|0|0|title;start over, played|1|0|0|who;start over, named|1|0|0|back;start over, asked|1|0|0|sure;story: l1/1 |0|0|0|begun" bash tools/emu/look.sh "$OUT"; mv "$OUT/stream.txt" "$OUT/stream1.txt"
book "MAY started over"
open_ "$D/restart"; start
LOOKS="erase, asked|2|0|0|erase;erase, done|8|0|0|after" bash tools/emu/look.sh "$OUT"
book "erased"
