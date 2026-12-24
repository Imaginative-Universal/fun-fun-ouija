"""What is heard of Buer: a lion's throat, and his feet coming down on the dirt.

    lion1..3     two growls and a snarl (acts/Buer.kt)
    lion_roar    and 2, 3: when he has come before the player, and at each step nearer
    hoof1..4     one foot each, by turns

    python tools/art/lion.py    media/sfx/buer_*.mp3 (Stable Audio 3, ComfyUI) -> app/src/main/assets/sfx3d, and a line on each
"""
import numpy as np
from scipy.signal import butter, sosfilt
from calls import OUT, R, RAW, ffmpeg


def raw(n): return np.frombuffer(ffmpeg("-i", str(RAW / f"buer_{n}.mp3"), "-f", "f32le", "-ac", "1", "-ar", str(R), "-"), np.float32).astype(np.float64)
def band(x, lo, hi): return sosfilt(butter(2, (lo, hi), "band", fs=R, output="sos"), x)
def loud(x): w = R // 20; return max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, len(x) - w, w // 2))


def ends(x, a, z):
    a, z = int(a * R), int(z * R); x[:a] *= np.linspace(0, 1, a); x[-z:] *= np.linspace(1, 0, z); return x


def save(n, x):
    ffmpeg("-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{n}.ogg"), data=x.astype(np.float32).tobytes())
    f = np.abs(np.fft.rfft(x)) ** 2; hz = np.arange(len(f)) * R / len(x)
    print(f"{n:9} {len(x) / R:4.2f} s, peak {np.abs(x).max():.2f}, over 110 Hz {f[hz > 110].sum() / f.sum():4.0%}, over 400 {f[hz > 400].sum() / f.sum():4.0%}  " + "".join(" .:-=+*#%@"[min(9, int(np.sqrt((c ** 2).mean()) * 24))] for c in np.array_split(x, 28)))


def throat(n, src, a, b, level=0.30):
    x = raw(src)[int(a * R):int(b * R)]
    # A headset's speakers say nothing under a hundred: the rattle is brought up into what they can.
    x = sosfilt(butter(4, 110, "high", fs=R, output="sos"), x); x = x / loud(x); y = band(x, 300, 2500); x = x + 0.6 * y / loud(y)
    save(n, ends(0.95 * np.tanh(x * level / loud(x) * 1.2), 0.04, 0.35))


if __name__ == "__main__":
    throat("lion1", "growlA", 0.05, 2.45); throat("lion2", "growlA", 2.75, 4.55); throat("lion3", "snarlA", 0.2, 2.35); throat("lion_roar", "roarA", 0.65, 3.6, 0.42)
    throat("lion_roar2", "roarB", 0.2, 3.1, 0.42); throat("lion_roar3", "roarC", 1.1, 4.3, 0.42)
    x = raw("hoofA"); e = np.sqrt(np.convolve(x ** 2, np.ones(960) / 960, "same")); hits = []
    for i in np.argsort(-e):
        if e[i] < 0.12 * e.max() or len(hits) == 4: break
        if all(abs(i - h) > 0.4 * R for h in hits) and i < len(x) - 0.6 * R: hits.append(i)
    rnd = np.random.default_rng(5)
    for k, h in enumerate(sorted(hits), 1):
        a = max(0, h - int(0.03 * R)); y = x[a:a + int(0.55 * R)].copy(); t = np.arange(len(y)) / R
        y = y / loud(y); y = sosfilt(butter(4, 85, "high", fs=R, output="sos"), y); y = y / loud(y); m = band(y, 140, 900); y = 0.7 * y + 0.8 * m / loud(m)
        # The dirt under it: grains, thick at first and then a few.
        grit = band(rnd.normal(size=len(y)) * (rnd.random(len(y)) < 0.02 + 0.10 * np.exp(-t / 0.05)), 700, 4200) * np.exp(-t / 0.11) * (t > 0.02)
        y = y + 0.30 * loud(y) * grit / loud(grit)
        save(f"hoof{k}", ends(0.95 * np.tanh(0.42 * y / loud(y)), 0.004, 0.2))
