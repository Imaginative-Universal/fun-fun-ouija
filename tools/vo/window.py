"""What the boy at the window says (playthrough 4, lesson 2), made in the ElevenLabs flow in the voice "VALF - Child"
(loY1uopAz31XyhAEhNSa, eleven_v3) in one take, and fetched from the account's history: free. The first voice was as deep
as a man's (137 Hz, and a lower copy under it); this one is a small child's, raised a little more, with nothing under it.

    python tools/vo/window.py      writes media/sfx/<name>.wav and app/src/main/assets/sfx3d/<name>.ogg
"""
import subprocess
from pathlib import Path
import el
ROOT = Path(__file__).resolve().parents[2]
R = 48000
TAKE = "hiZgmL0Q5nlGDhkpQxdx"
UP = 1.13
YOUNGER = f"asetrate={R}*{UP},aresample={R},atempo={1 / UP:.4f}"
# Through a pane: dull, with the cold air's echo. The thanks are said indoors.
PANE = "highpass=f=180,lowpass=f=3800,apad=pad_dur=1.4,aecho=0.8:0.6:70|190|310:0.35|0.25|0.15"
NEAR = "apad=pad_dur=1.0,aecho=0.8:0.4:35:0.15"
# Seconds of the take, from and to, cut in its silences.
LINES = {"letin1": (0.0, 1.9, PANE), "letin2": (3.95, 12.5, PANE), "thanks": (14.5, 15.4, NEAR)}

if __name__ == "__main__":
    raw = el.call("GET", f"/v1/history/{TAKE}/audio").content
    for name, (a, b, f) in LINES.items():
        wav = ROOT / f"media/sfx/{name}.wav"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "-", "-filter_complex", f"[0:a]atrim={a}:{b},asetpts=PTS-STARTPTS,aresample={R},{YOUNGER},{f},loudnorm=I=-17:TP=-1.5:LRA=11,aresample={R}[o]", "-map", "[o]", "-ac", "1", str(wav)], input=raw, check=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav), "-c:a", "libvorbis", "-q:a", "5", str(ROOT / f"app/src/main/assets/sfx3d/{name}.ogg")], check=True)
        print(name, subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(wav)], capture_output=True, text=True).stdout.strip())
