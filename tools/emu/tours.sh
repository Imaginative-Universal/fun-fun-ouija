#!/usr/bin/env bash
# check_app.sh's PROBE for several playthroughs in one run of the emulator: TOURS="<run>:<tour file> <run>:<tour file> ...", each file as
# tour.sh reads it. The stills and streams of each go to a folder of its own, r<run>.
for p in $TOURS; do
  r="${p%%:*}"; mkdir -p "$1/r$r"; echo "playthrough $r"
  RUN=$([ "$r" = 1 ] || echo "$r") TOUR="${p#*:}" bash tools/emu/tour.sh "$1/r$r"
done
