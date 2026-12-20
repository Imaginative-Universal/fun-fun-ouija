#!/usr/bin/env bash
# check_app.sh's PROBE: two names in Koko's book, each with its own progress. MAY is put at playthrough 2; then somebody
# new starts; then the game is opened again, and once more with MAY chosen. Prints the book after each.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija; D=/sdcard/Android/data/$PKG/files
book() { echo "--- $1"; $A shell "run-as $PKG sh -c 'cat shared_prefs/*.xml'" | python -c "
import sys,re,html,json
t=sys.stdin.read(); m=re.search(r'name=\"book\">(.*?)</string>',t,re.S)
b=json.loads(html.unescape(m[1])) if m else {}
for n,f in b.items(): print('  ',n,{k:f.get(k) for k in ('plays','lesson','beat','promise','ended')})
if not b: print('   empty')"; }
go() { # flags, text to wait for, half seconds at most
  $A shell "am force-stop $PKG; rm -f $D/lesson* $D/run* $D/new; touch $D/autoplay $1"; $A logcat -c
  $A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1
  for i in $(seq 1 $3); do $A logcat -d -s "FunFunOuija!:V" | grep -qE "$2" && break; sleep 0.5; done
  [ $i -lt $3 ] || echo "never came: $2"
  $A logcat -d -s "FunFunOuija!:V" | grep -E "story: playthrough|FATAL" | cut -c1-120
}
go "$D/run2 $D/lesson3" "story: l3/6 " 240; book "MAY, playthrough 2, lesson 3"
go "$D/new" "story: l2/2 " 900; book "somebody new, as far as lesson 2"
go "" "story: l[0-9]/" 240; book "opened again: the last to play goes on"
go "$D/restart" "story: playthrough 1, lesson 1" 240; book "Restart pressed"
$A shell "rm -f $D/restart"
