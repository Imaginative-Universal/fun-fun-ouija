"""What is heard at the fogged glass (breach/Fogged.kt): a palm laid flat on it, and the skin dragged down it, sticking and
slipping. Writes app/src/main/assets/sfx3d/palm.ogg and squeak.ogg.

    python tools/art/cold.py      reads media/sfx/press.mp3 and media/sfx/grease539.mp3
"""
import subprocess
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]; RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"; R = 48000
rnd = np.random.default_rng(7)
def read(p): return np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-ac", "1", "-ar", str(R), "-f", "f32le", "-"], capture_output=True, check=True).stdout, np.float32)
def band(x, lo, hi):
    f = np.fft.rfft(x); w = np.fft.rfftfreq(len(x), 1 / R)
    return np.fft.irfft(f / np.sqrt(1 + (lo / np.maximum(w, 1)) ** 4) / np.sqrt(1 + (w / hi) ** 4), len(x))
def wander(t, rate, seed): 
    k = np.random.default_rng(seed).uniform(-1, 1, int(t[-1] * rate) + 3); return np.interp(t * rate, np.arange(len(k)), k)
def write(x, name): 
    x = x * 0.92 / abs(x).max(); x[-960:] *= np.linspace(1, 0, 960)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6", str(OUT / f"{name}.ogg")], input=x.astype(np.float32).tobytes(), check=True)

# The palm: a soft slap, the pane's low hum under it.
t = np.arange(int(0.9 * R)) / R
slap = band(rnd.normal(size=len(t)), 180, 2600) * np.exp(-t / 0.018); slap /= abs(slap).max()
pane = sum(a * np.sin(2 * np.pi * f * t) * np.exp(-t / d) for f, a, d in [(74, 1, .16), (131, .55, .12), (212, .25, .08)])
p = read(RAW / "press.mp3")[:len(t)]; p = np.pad(p / max(abs(p).max(), 1e-6), (0, len(t) - len(p)))
write(0.8 * slap + 0.7 * pane * np.clip(t / 0.003, 0, 1) + 0.25 * p, "palm")

# The drag: each hold of the skin builds and lets go, so the pitch creeps up and falls back; wet hiss under it.
t = np.arange(int(2.4 * R)) / R
pitch = 520 + 190 * wander(t, 5, 3) + 60 * wander(t, 23, 4) - 90 * t
ph = 2 * np.pi * np.cumsum(pitch) / R
tone = sum(np.sin(k * ph + 0.3 * k) / k ** 1.25 for k in range(1, 9))
grip = np.clip(0.35 + 0.9 * wander(t, 9, 5), 0, 1) * (0.7 + 0.3 * np.sign(np.sin(2 * np.pi * np.cumsum(46 + 18 * wander(t, 6, 8)) / R)))
wet = band(rnd.normal(size=len(t)), 900, 5200); wet /= abs(wet).max()
g = read(RAW / "grease539.mp3"); g = np.resize(g / abs(g).max(), len(t))
env = np.clip(t / 0.12, 0, 1) * np.clip((2.35 - t) / 0.35, 0, 1)
write(band(0.42 * tone * grip + 0.30 * wet * (0.4 + 0.6 * grip) + 0.35 * g, 260, 5200) * env, "squeak")
