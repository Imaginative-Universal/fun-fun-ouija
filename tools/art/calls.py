"""What each figure at the edge of sight is heard by: one sound of its own, made for its picture, in two takes.

    python tools/art/calls.py name=prompt_id ...   fetches the raw sounds from ComfyUI to media/sfx/call_<name>.mp3
    python tools/art/calls.py                      -> app/src/main/assets/sfx3d/call_<name>1.ogg and 2, and a line on each

The second take is the first a little slower and lower, so that nothing is heard twice running. The names are core's Haunt.CALLS.
"""
import json, subprocess, sys, time, urllib.parse, urllib.request
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]
RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"
HOST, R, LONGEST = "http://127.0.0.1:8188", 48000, 3.4


def fetch(name, pid):
    end = time.time() + 60
    while pid not in (h := json.load(urllib.request.urlopen(f"{HOST}/history/{pid}"))) or not h[pid]["status"]["completed"]:
        if time.time() > end: sys.exit(f"{name}: not finished")
        time.sleep(0.5)
    f = next(q for o in h[pid]["outputs"].values() for q in o.get("audio", []))
    (RAW / f"call_{name}.mp3").write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: f[k] for k in ("filename", "subfolder", "type")})).read())


def ffmpeg(*a, data=None): return subprocess.run(["ffmpeg", "-v", "error", "-y", *a], input=data, capture_output=True, check=True).stdout


def take(raw, rate):
    x = np.frombuffer(ffmpeg("-i", str(raw), "-af", f"aresample={R},asetrate={int(R * rate)},aresample={R}", "-f", "f32le", "-ac", "1", "-"), np.float32).astype(np.float64)
    on = np.where(np.abs(x) > 0.02 * np.abs(x).max())[0]
    x = x[on[0]:on[-1]][:int(LONGEST * R)]
    # As loud as one another by their loud parts, and no peak over the top.
    w = R // 10; loud = max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, len(x) - w, w // 2))
    x = np.tanh(x * 10 ** (-13 / 20) / loud); x *= min(1.0, 0.95 / np.abs(x).max())
    x[:480] *= np.linspace(0, 1, 480); n = R // 4; x[-n:] *= np.linspace(1, 0, n)
    return x


if __name__ == "__main__":
    for a in sys.argv[1:]: fetch(*a.split("=", 1))
    for raw in sorted(RAW.glob("call_*.mp3")):
        for i, rate in enumerate((1.0, 0.92), 1):
            x = take(raw, rate)
            ffmpeg("-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{raw.stem}{i}.ogg"), data=x.astype(np.float32).tobytes())
            f = np.abs(np.fft.rfft(x)) ** 2; mid = np.searchsorted(np.cumsum(f), f.sum() / 2) * R / len(x)
            print(f"{raw.stem + str(i):15} {len(x) / R:4.2f} s, middle {mid:5.0f} Hz  " + "".join(" .:-=+*#%@"[min(9, int(np.sqrt((c ** 2).mean()) * 36))] for c in np.array_split(x, 28)))
