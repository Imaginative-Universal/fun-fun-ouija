"""What the boy at the window says (playthrough 4, lesson 2), made in the ElevenLabs flow in the voice "Austin Boy" (shared
library, Xb3zeLrTi6F4ziIcXdwk, eleven_multilingual_v2, speed 0.8) and fetched from the account's history: free.

    python tools/vo/window.py      writes media/sfx/<name>.wav and app/src/main/assets/sfx3d/<name>.ogg
"""
import subprocess
from pathlib import Path
import el
ROOT = Path(__file__).resolve().parents[2]
R = 48000
# Through a pane: dull, with the cold air's echo, and the same words a fifth lower underneath. The thanks are said indoors.
UNDER = "asplit[a][b];[b]asetrate={r}*0.67,aresample={r},atempo=1.4925,volume={v}[c];[a][c]amix=2:normalize=0"
PANE = UNDER.format(r=R, v=0.45) + ",highpass=f=180,lowpass=f=3400,apad=pad_dur=1.4,aecho=0.8:0.6:70|190|310:0.35|0.25|0.15"
NEAR = UNDER.format(r=R, v=0.7) + ",apad=pad_dur=1.0,aecho=0.8:0.4:35:0.15"
LINES = {"letin1": ("Gm5NwpsqT6BFltWvkkU9", PANE), "letin2": ("5VOF1hkaVnxMqG58O5YQ", PANE), "thanks": ("r3RGgWZElmOCqggQkKgS", NEAR)}

if __name__ == "__main__":
    for name, (item, f) in LINES.items():
        raw = el.call("GET", f"/v1/history/{item}/audio").content
        wav = ROOT / f"media/sfx/{name}.wav"
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", "-", "-filter_complex", f"[0:a]aresample={R},{f},loudnorm=I=-17:TP=-1.5:LRA=11,aresample={R}[o]", "-map", "[o]", "-ac", "1", str(wav)], input=raw, check=True)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(wav), "-c:a", "libvorbis", "-q:a", "5", str(ROOT / f"app/src/main/assets/sfx3d/{name}.ogg")], check=True)
        print(name, subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(wav)], capture_output=True, text=True).stdout.strip())
