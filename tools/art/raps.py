"""Knocks on wood, cut one by one out of two generated recordings: a door's body, and a little of the click of knuckles on
a table top. Writes app/src/main/assets/sfx3d/rap1.ogg .. rap3.ogg.

    python tools/art/raps.py      reads media/sfx/rap_door.mp3 and media/sfx/rap_table.mp3
"""
import subprocess
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]; RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"; R = 48000
def read(p): return np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-af", "highpass=f=55", "-ac", "1", "-ar", str(R), "-f", "f32le", "-"], capture_output=True, check=True).stdout, np.float32)
def cut(x, at, long=0.34):
    """One knock from [at] seconds, from where it starts to rise; it is let die away, and nothing after it is heard."""
    s = int(at * R); w = x[s - 1200:s + 2400]; s += int(np.argmax(abs(w) > 0.12 * abs(w).max())) - 1200 - 60
    w = x[s:s + int(long * R)].copy(); w /= abs(w).max()
    t = np.arange(len(w)) / R
    w *= np.clip(t / 0.001, 0, 1) * np.where(t < 0.09, 1, np.exp(-(t - 0.09) / 0.045)); w[-480:] *= np.linspace(1, 0, 480)
    return w
door, table = read(RAW / "rap_door.mp3"), read(RAW / "rap_table.mp3")
for i, (d, k) in enumerate([(0.10, 1.42), (6.74, 4.76), (8.09, 7.89)], 1):
    x = cut(door, d) + 0.28 * cut(table, k); x *= 0.92 / abs(x).max()
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6", str(OUT / f"rap{i}.ogg")], input=x.astype(np.float32).tobytes(), check=True)
