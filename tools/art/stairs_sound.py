"""The basement stairs giving under the woman with the wet hair: stair1..3.ogg, one at random on each tread, cut from generated takes
(ComfyUI, Stable Audio 3: "Creaky old wooden stair, one slow step, squeaky timber creak, foley recording").

    python tools/art/stairs_sound.py            reads media/sfx/stairs/raw<n>.mp3, writes every sample to shots/stairs as wav
    python tools/art/stairs_sound.py B D F      and puts those in the game, in that order, as sfx3d/stair1, 2, 3 ...
"""
import subprocess, sys
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]; RAW, HEAR, OUT = ROOT / "media/sfx/stairs", ROOT / "shots/stairs", ROOT / "app/src/main/assets/sfx3d"; R = 48000
TAKES = {"A": 3, "B": 4, "C": 7, "D": 8, "E": 9, "F": 10}
MOST = 1.5
def run(args, x=None): return subprocess.run(["ffmpeg", "-v", "error", "-y", *args], input=x, capture_output=True, check=True).stdout
def cut(n):
    x = np.frombuffer(run(["-i", str(RAW / f"raw{n}.mp3"), "-af", "highpass=f=110", "-ac", "1", "-ar", str(R), "-f", "f32le", "-"]), np.float32).copy()
    k = int(0.02 * R); e = np.sqrt(np.convolve(x * x, np.ones(k) / k, "same")); on = np.where(e > 0.05 * e.max())[0]
    # The loudest stretch of at most MOST seconds: a tread takes her about 1.1 s.
    a, b = max(0, on[0] - k // 2), min(len(x), on[-1] + int(0.12 * R)); m = int(MOST * R)
    if b - a > m: c = np.cumsum(x[a:b] ** 2); a += int(np.argmax(c[m:] - c[:-m])); b = a + m
    x = x[a:b]; t = np.arange(len(x)) / R; x *= np.clip(t / 0.008, 0, 1) * np.clip((t[-1] - t) / 0.15, 0, 1)
    # Alike in loudness, whatever the take: by its loud part, and never over 0.9.
    e = np.sqrt(np.convolve(x * x, np.ones(k) / k, "same")); return x * min(0.22 / np.percentile(e, 85), 0.9 / abs(x).max())

HEAR.mkdir(parents=True, exist_ok=True); made = {}
for name, n in TAKES.items():
    x = made[name] = cut(n); print(name, f"{len(x) / R:.2f} s, peak {abs(x).max():.2f}, rms {np.sqrt((x * x).mean()):.3f}")
    run(["-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", str(HEAR / f"stair_{name}.wav")], x.astype(np.float32).tobytes())
for i, name in enumerate(sys.argv[1:], 1):
    run(["-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6", str(OUT / f"stair{i}.ogg")], made[name].astype(np.float32).tobytes()); print(f"stair{i}.ogg is {name}")
