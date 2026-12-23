"""What the many-armed thing in the attic sounds like when it moves: joint1..3.ogg, old joints giving as an arm unfolds, cut
from generated recordings, and tips.ogg, four fingertips set down on boards 0.2 s apart, as crouched_arms.py sets them down.

    python tools/art/joints.py      reads media/sfx/joint_raw1..3.* and media/sfx/rap_table.mp3
"""
import subprocess
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]; RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"; R = 48000
def read(p, low=90): return np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-af", f"highpass=f={low}", "-ac", "1", "-ar", str(R), "-f", "f32le", "-"], capture_output=True, check=True).stdout, np.float32).copy()
def write(name, x): subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6", str(OUT / f"{name}.ogg")], input=x.astype(np.float32).tobytes(), check=True); print(name, round(len(x) / R, 2), "s")
def level(x, peak=0.9): return x * peak / abs(x).max()

table = read(RAW / "rap_table.mp3", 220)
tips = np.zeros(int(1.0 * R))
for i, (at, k, slow) in enumerate([(1.42, 1.0, 1.0), (4.76, 0.62, 1.14), (7.89, 0.8, 0.92), (1.42, 0.45, 1.24)]):
    s = int(at * R); w = table[s - 1200:s + 2400]; s += int(np.argmax(abs(w) > 0.12 * abs(w).max())) - 1260
    w = level(table[s:s + int(0.12 * R)]); w = np.interp(np.arange(0, len(w) - 1, slow), np.arange(len(w)), w)
    t = np.arange(len(w)) / R; w = w * np.exp(-t / 0.028) * np.clip(t / 0.001, 0, 1)
    a = int((0.01 + 0.2 * i) * R); tips[a:a + len(w)] += k * w
write("tips", level(tips))

for i in (1, 2, 3):
    f = next(RAW.glob(f"joint_raw{i}.*"), None)
    if not f:
        print("no recording", i); continue
    x = np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(f), "-af", "highpass=f=90,lowpass=f=4200,lowpass=f=6500", "-ac", "1", "-ar", str(R), "-f", "f32le", "-"], capture_output=True, check=True).stdout, np.float32).copy(); n = int(0.05 * R); e = np.sqrt(np.convolve(x * x, np.ones(n) / n, "same"))
    # The recordings pop like a clock. The five loudest pops are taken out and set down again unevenly, the way a joint gives.
    pops, left = [], e.copy()
    while len(pops) < 5 and left.max() > 0.12 * e.max():
        c = int(left.argmax()); a = max(0, c - int(0.05 * R)); w = x[a:a + int(0.20 * R)].copy(); t = np.arange(len(w)) / R
        pops.append(w * np.clip(t / 0.004, 0, 1) * np.clip((t[-1] - t) / 0.08, 0, 1)); left[max(0, c - R // 5):c + R // 5] = 0
    y, rnd = np.zeros(int(2.2 * R)), np.random.default_rng(i)
    for j, w in enumerate(pops[k] for k in rnd.permutation(len(pops))):
        a = int(([0.02, 0.17, 0.78, 1.02, 1.74][j] + rnd.uniform(0, 0.12)) * R); y[a:a + len(w)] += level(w, [0.7, 0.45, 1, 0.5, 0.35][j])
    write(f"joint{i}", level(y))
