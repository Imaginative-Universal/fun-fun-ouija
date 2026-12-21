"""The grease pencil on the table, a loop without a seam: the squeaking middle of a generated take.

    python tools/art/grease.py media/sfx/grease540.mp3 2.45 4.55      -> app/src/main/assets/sfx/grease.ogg
"""
import subprocess, sys
from pathlib import Path
import numpy as np
OUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/sfx/grease.ogg"
R, X = 48000, 0.14
raw = subprocess.run(["ffmpeg", "-v", "error", "-i", sys.argv[1], "-af", "highpass=f=160,lowpass=f=8500", "-f", "f32le", "-ac", "1", "-ar", str(R), "-"], capture_output=True, check=True).stdout
a, b, n = int(float(sys.argv[2]) * R), int(float(sys.argv[3]) * R), int(X * R)
x = np.frombuffer(raw, np.float32)[a:b].copy()
k = np.linspace(0, np.pi / 2, n)
# The end runs into the beginning; what is louder than the rest is held down, so that no stroke jumps out.
x[:n] = x[:n] * np.sin(k) + x[-n:] * np.cos(k); x = x[:-n]
e = np.sqrt(np.convolve(np.concatenate([x[-1200:], x, x[:1200]]) ** 2, np.ones(2400) / 2400, "same"))[1200:-1200]
x = x / np.maximum(e, np.median(e) * 0.6) ** 0.6
x *= 0.6 / np.percentile(np.abs(x), 99.8)
subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ac", "1", "-ar", str(R), "-i", "-", "-c:a", "libvorbis", "-q:a", "5", str(OUT)], input=np.clip(x, -0.95, 0.95).astype(np.float32).tobytes(), check=True)
print(f"{len(x) / R:.2f} s, seam {abs(x[0] - x[-1]):.3f}, rms {np.sqrt((x ** 2).mean()):.3f}")
