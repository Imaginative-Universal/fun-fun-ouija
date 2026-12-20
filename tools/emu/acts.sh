#!/usr/bin/env bash
# check_app.sh's PROBE: every playthrough's own scenes are there when its lessons want them. Each is started at a lesson
# that uses them and left as soon as the log shows it. The last finishes playthrough 1 and goes on into 2.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija; D=/sdcard/Android/data/$PKG/files
# ONLY=1: just that playthrough.
while IFS='|' read -r run lesson text secs; do
  [ -z "${ONLY:-}" ] || [ "$ONLY" = "$run" ] || continue
  $A shell "am force-stop $PKG; rm -f $D/lesson* $D/run* $D/new; touch $D/autoplay $D/run$run $D/lesson$lesson" </dev/null; $A logcat -c </dev/null
  $A shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1 </dev/null
  end=$((SECONDS + secs)); r=never; f="$OUT/act_r${run}_l$lesson.txt"
  while [ $SECONDS -lt $end ]; do $A logcat -d -v time -s "FunFunOuija!:V" AndroidRuntime:E > "$f" </dev/null
    grep -q "FATAL EXCEPTION" "$f" && { r=crashed; break; }; grep -qE "$text" "$f" && { r=reached; break; }; sleep 1; done
  echo "playthrough $run, lesson $lesson: $r '$text'"
  grep -E "opening after|built in|held for|acts:|nothing does|no such rite|frame failed|build failed|FATAL" "$f" | cut -c7-150
done <<'L'
3|5|glass: burst|240
4|6|beyond: plain|240
2|5|souls_up|240
5|4|arms: .* cast|200
1|8|acts: playthrough 2 |540
L
