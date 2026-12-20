"""Waits for ComfyUI jobs and turns their output into game assets.

    python tools/art/fetch.py <prompt_id>=<target> ...

Targets, under app/src/main/assets: unseen/x.png@768 (cut off its green ground, that many pixels high), breach/x.jpg@768,
audio/x.ogg (music, made to loop), sfx/x.ogg (one shot), sfx/x.ogg@loop.
"""
import json
import subprocess
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
HOST = "http://127.0.0.1:8188"
SRC = ROOT / "media/gen"


def ff(*a):
    subprocess.run(["ffmpeg", "-hide_banner", "-loglevel", "error", "-y", *map(str, a)], check=True)


def seconds(p):
    return float(subprocess.run(["ffprobe", "-v", "error", "-show_entries", "format=duration", "-of", "csv=p=0", str(p)], capture_output=True, text=True, check=True).stdout)


def get(pid, limit=540):
    end = time.time() + limit
    while time.time() < end:
        h = json.load(urllib.request.urlopen(f"{HOST}/history/{pid}", timeout=15)).get(pid)
        if h:
            if h["status"]["status_str"] != "success":
                sys.exit(f"{pid}: {h['status']['status_str']}")
            for out in h["outputs"].values():
                for k in ("images", "audio"):
                    for f in out.get(k, []):
                        if f["type"] == "output":
                            q = urllib.parse.urlencode({x: f[x] for x in ("filename", "subfolder", "type")})
                            return Path(f["filename"]).suffix, urllib.request.urlopen(f"{HOST}/view?{q}", timeout=60).read()
            sys.exit(f"{pid}: no output")
        time.sleep(1)
    sys.exit(f"{pid}: not finished")


SRC.mkdir(parents=True, exist_ok=True)
for a in sys.argv[1:]:
    pid, target = a.split("=")
    target, _, opt = target.partition("@")
    out = ROOT / "app/src/main/assets" / target
    out.parent.mkdir(parents=True, exist_ok=True)
    ext, data = get(pid)
    src = SRC / (out.stem + ext)
    src.write_bytes(data)
    if out.suffix == ".png":
        subprocess.run([sys.executable, str(ROOT / "tools/art/cutout.py"), str(src), str(out), opt], check=True)
        out.with_suffix(".box.json").unlink(missing_ok=True)
    elif out.suffix == ".jpg":
        ff("-i", src, "-vf", f"scale=-2:{opt}", "-q:v", 3, out)
    elif target.startswith("audio/") or opt == "loop":
        # The end is faded into the piece's own beginning, so the loop closes on itself.
        d, cut = (3, 5) if target.startswith("audio/") else (1, 0.3)
        end = seconds(src) - cut
        ff("-i", src, "-filter_complex",
           f"[0:a]asplit[x][y];[x]atrim={d}:{end},asetpts=PTS-STARTPTS[a];[y]atrim=0:{d},asetpts=PTS-STARTPTS[b];"
           f"[a][b]acrossfade=d={d}:c1=qsin:c2=qsin,loudnorm=I=-20:TP=-2,aresample=44100[o]",
           "-map", "[o]", "-ac", 2 if target.startswith("audio/") else 1, "-c:a", "libvorbis", "-q:a", 4, out)
    else:
        ff("-i", src, "-af", "silenceremove=start_periods=1:start_threshold=-45dB,loudnorm=I=-18:TP=-1.5,aresample=44100", "-ac", 1, "-c:a", "libvorbis", "-q:a", 4, out)
    print(target, out.stat().st_size // 1024, "KB", flush=True)
