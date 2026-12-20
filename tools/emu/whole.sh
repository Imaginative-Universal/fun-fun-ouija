#!/usr/bin/env bash
# check_app.sh's PROBE for the whole game: one name from playthrough 1 to the end of 5, by fake hands (about two hours). FRESH=1.
# STOP_AT=4 stops as playthrough 4 begins; run again without FRESH to go on from there. The emulator's own render process
# gains some 45 MB a minute and ends the game after about an hour, so the five have to be played in two or three sittings.
# Stops when the name has been struck and somebody new begins, or when the story has not moved for five minutes.
OUT="$1"; A="adb -s emulator-5554"; PKG=com.jamesashley.ouija
$A logcat -s "FunFunOuija!:V" AndroidRuntime:E DEBUG:F libc:F > "$OUT/whole.txt" & S=$!; trap "kill $S" EXIT
still=0; last=0
while :; do
  sleep 10
  grep -q "FATAL EXCEPTION" "$OUT/whole.txt" && { echo "crashed"; break; }
  [ -n "${STOP_AT:-}" ] && grep -q "story: playthrough $STOP_AT," "$OUT/whole.txt" && { echo "reached playthrough $STOP_AT"; sleep 3; break; }
  if sed -n '/story: playthrough 5/,$p' "$OUT/whole.txt" | grep -q "story: playthrough 1,"; then echo "played to the end"; break; fi
  if [ -s "$OUT/whole.txt" ] && grep -q "story:" "$OUT/whole.txt" && [ -z "$($A shell pidof $PKG | tr -d '\r')" ]; then echo "the game died:"; $A logcat -d | grep -aiE "Kill self|low memory|signal [0-9]+ " | tail -4 | cut -c1-160; grep "story:" "$OUT/whole.txt" | tail -1 | cut -c1-160; break; fi
  n=$(grep -c "story:" "$OUT/whole.txt"); if [ "$n" = "$last" ]; then still=$((still+1)); else still=0; last=$n; fi
  [ $still -ge 30 ] && { echo "stuck:"; grep "story:" "$OUT/whole.txt" | tail -2 | cut -c1-160; pico-cli capture screenshot --device emulator-5554 --out "$(cygpath -w "$OUT/stuck.png")" --format json >/dev/null 2>&1; break; }
done
grep -E "story: playthrough|FATAL| E FunFun" "$OUT/whole.txt" | cut -c1-150
echo "book after:"; $A shell "run-as $PKG sh -c 'cat shared_prefs/*.xml'" | grep -o 'name="book">[^<]*' | cut -c1-300
echo "who was seen at the edge of sight, by playthrough:"
awk '/story: playthrough/{p=$0; sub(/.*playthrough /,"",p); sub(/,.*/,"",p)} /unseen: (pazuzu|lilith|buer)|he rolls by/{w=$0; sub(/.*Ouija!: /,"",w); sub(/ -?[0-9]+ deg.*/,"",w); c[p" "w]++} END{for(k in c) print "  playthrough",k,c[k]}' "$OUT/whole.txt" | sort
echo "ten-second spans by worst gap:"; grep -o "worst gap [0-9]* ms" "$OUT/whole.txt" | awk '{n++; if($3>50)a++; if($3>100)b++; if($3>500)c++} END{print "  of",n,"spans, over 50 ms:",a+0,"over 100 ms:",b+0,"over 500 ms:",c+0}'
