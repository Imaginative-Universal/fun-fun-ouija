"""Collects the generated sounds, trims them, makes them mono and puts them in the game's assets.

    python tools/art/sfx_fetch.py name=prompt_id ...      waits for each; writes app/src/main/assets/sfx3d/<name>.ogg
    python tools/art/sfx_fetch.py name=https://...       a download URL from the ComfyUI connector, as is
    A name ending in ! is levelled louder (a slam is meant to make the player jump).
"""
import json, subprocess, sys, time, urllib.parse, urllib.request
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]
RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"
RAW.mkdir(parents=True, exist_ok=True); OUT.mkdir(parents=True, exist_ok=True)
HOST = "http://127.0.0.1:8188"
TRIM = "silenceremove=start_periods=1:start_threshold=-48dB"
def level(name, raw):
    loud = name.endswith("!"); name = name.rstrip("!")
    # Mono, for a place in the room; the ends faded so that nothing clicks.
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw), "-af", f"pan=mono|c0=0.5*c0+0.5*c1,{TRIM},areverse,{TRIM},afade=d=0.06,areverse,afade=d=0.01,loudnorm=I={-13 if loud else -20}:TP=-1:LRA=14,aresample=48000", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{name}.ogg")], check=True)
    x = np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(OUT / f"{name}.ogg"), "-f", "s16le", "-ac", "1", "-ar", "48000", "-"], capture_output=True).stdout, np.int16) / 32768
    env = [np.sqrt((c ** 2).mean()) for c in np.array_split(x, 24)]
    print(f"{name:9} {len(x) / 48000:4.1f} s  " + "".join(" .:-=+*#%@"[min(9, int(v * 40))] for v in env), flush=True)

for a in sys.argv[1:]:
    name, pid = a.split("=", 1)
    if pid.startswith("http"):
        raw = RAW / f"{name.rstrip('!')}.mp3"
        raw.write_bytes(urllib.request.urlopen(pid).read())
        level(name, raw)
        continue
    end = time.time() + 300
    while True:
        h = json.load(urllib.request.urlopen(f"{HOST}/history/{pid}")).get(pid)
        if h and h["status"]["completed"]:
            break
        if h and h["status"]["status_str"] == "error" or time.time() > end:
            sys.exit(f"{name}: failed or not finished")
        time.sleep(0.5)
    f = next(q for o in h["outputs"].values() for q in o.get("audio", []))
    raw = RAW / f"{name.rstrip('!')}.mp3"
    raw.write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: f[k] for k in ("filename", "subfolder", "type")})).read())
    level(name, raw)
