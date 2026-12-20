#!/usr/bin/env bash
# Makes shots/<app>/<app>.mp4 (1080 square, 30 fps) and sheet.png from shots/<app>/raw.mp4. Paths go to ffmpeg as
# Windows paths: the check script turns off Git Bash's path conversion for adb.
set -u
cd "$(dirname "$0")/../.."
O=$(cygpath -w "$PWD/shots/$1")
ffmpeg -hide_banner -loglevel error -y -i "$O\\raw.mp4" -vf "crop=1800:1800:180:300,scale=1080:1080:flags=lanczos,fps=30" -c:v libx264 -crf 22 -preset medium -pix_fmt yuv420p -an -movflags +faststart "$O\\$1.mp4"
D=$(ffprobe -v error -show_entries format=duration -of csv=p=0 "$O\\raw.mp4")
ffmpeg -hide_banner -loglevel error -y -i "$O\\$1.mp4" -vf "fps=5/$D,scale=360:-1,tile=5x1" -frames:v 1 -update 1 "$O\\sheet.png"
echo "clip: $O\\$1.mp4"
