"""The basement's deep sounds, out of generated ones (media/sfx, ComfyUI sfx_from_text_medium_base) worked over:

    throb       one double beat of the seal: a buried heart, driven until the small speakers of a headset can carry it
    maw1..3     the mouth in the ceiling: a throat slowed to half and less, at the bottom of a cave
    pound       a blow on the barred door: a body, the planks, the old knock, pressed together so that it is LOUD
    drool1..2   her mouth, close behind the ear

    python tools/art/deep.py      -> app/src/main/assets/sfx3d/<name>.ogg, and a line on each
"""
import subprocess
from pathlib import Path
import numpy as np
from scipy.signal import butter, fftconvolve, sosfilt
ROOT = Path(__file__).resolve().parents[2]
RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"
R = 48000
rnd = np.random.default_rng(7)


def read(p, rate=1.0):
    """Mono; [rate] under 1 is slower and lower."""
    x = np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-af", f"aresample={R},asetrate={int(R * rate)},aresample={R}", "-f", "f32le", "-ac", "1", "-"], capture_output=True, check=True).stdout, np.float32)
    on = np.where(np.abs(x) > 0.02 * np.abs(x).max())[0]
    return x[on[0]:on[-1]].astype(np.float64)


def band(x, lo=None, hi=None, n=2):
    if lo: x = sosfilt(butter(n, lo, "high", fs=R, output="sos"), x)
    if hi: x = sosfilt(butter(n, hi, "low", fs=R, output="sos"), x)
    return x


def fade(x, a, b):
    x = x.copy(); i, j = int(a * R), int(b * R)
    x[:i] *= np.linspace(0, 1, i) ** 2; x[-j:] *= np.linspace(1, 0, j) ** 1.5
    return x


def unit(x): return x / np.abs(x).max()


def mix(*parts):
    """(sound, seconds in, how loud)"""
    out = np.zeros(max(int(t * R) + len(x) for x, t, _ in parts))
    for x, t, v in parts: out[int(t * R):int(t * R) + len(x)] += x * v
    return out


def cave(x, seconds, wet, hi=2600):
    n = int(seconds * R); t = np.arange(n) / R
    ir = band(rnd.standard_normal(n) * np.exp(-6.9 * t / seconds), 70, hi) * np.clip(t / 0.05, 0, 1)
    ir /= np.sqrt((ir ** 2).sum())
    w = fftconvolve(x, ir)
    return mix((x, 0, 1 - wet), (w / np.sqrt((w ** 2).mean()) * np.sqrt((x ** 2).mean()), 0, wet))


def save(name, x, drive=1.0, peak=0.95):
    x = np.tanh(unit(x) * drive); x = unit(x) * peak
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{name}.ogg")], input=x.astype(np.float32).tobytes(), check=True)
    P = np.abs(np.fft.rfft(x)) ** 2; f = np.fft.rfftfreq(len(x), 1 / R)
    env = [np.sqrt((c ** 2).mean()) for c in np.array_split(x, 40)]
    print(f"{name:7} {len(x) / R:4.1f} s  rms {20 * np.log10(np.sqrt((x ** 2).mean())):5.1f} dB  under 100 Hz {P[f < 100].sum() / P.sum():.0%}, 100-800 {P[(f >= 100) & (f < 800)].sum() / P.sum():.0%}  |{''.join(' .:-=+*#%@'[min(9, int(v / max(env) * 9.9))] for v in env)}|")


# A beat: the first of the generated heart, and a falling tone under it, driven so that it grows overtones.
heart = read(RAW / "b554.mp3")
beat = unit(fade(heart[:int(0.50 * R)], 0.002, 0.25))
t = np.arange(int(0.45 * R)) / R
tone = np.sin(2 * np.pi * (58 * t + 40 * 0.05 * (1 - np.exp(-t / 0.05)))) * np.exp(-t / 0.13) * np.clip(t / 0.004, 0, 1)
flesh = band(np.tanh(4 * mix((beat, 0, 0.7), (tone, 0, 0.8))), 45, 620)
stone = band(rnd.standard_normal(int(0.9 * R)), 60, 240) * np.exp(-np.arange(int(0.9 * R)) / R / 0.28)
lub = mix((unit(flesh), 0, 0.55), (unit(band(np.tanh(9 * unit(flesh)), 115, 520, 3)), 0, 0.85), (unit(stone), 0.02, 0.16))
save("throb", fade(mix((lub, 0, 1.0), (lub, 0.27, 0.62)), 0.002, 0.3), 1.6)

old, dead, slow = read(RAW / "b561.mp3", 0.52), read(RAW / "b562.mp3", 0.46), read(RAW / "b555.mp3", 0.8)
for n, x, y in ((1, old, dead), (2, dead, old), (3, read(RAW / "b562.mp3", 0.60), slow)):
    x = unit(x)[:int(8 * R)]; y = unit(y)[:int(8 * R)]
    m = mix((band(x, 55, 1900), 0, 1.0), (band(y, 50, 900), 0.6, 0.45), (band(read(RAW / "b561.mp3", 0.34)[:int(8 * R)], 40, 700), 0.2, 0.35))
    save(f"maw{n}", fade(cave(fade(m, 0.3, 1.0), 3.6, 0.55)[:int(10.5 * R)], 0.15, 2.2), 1.8)

was = subprocess.run(["git", "show", "7090a7b:app/src/main/assets/sfx3d/pound.ogg"], capture_output=True, cwd=ROOT, check=True).stdout
(RAW / "pound_old.ogg").write_bytes(was)
body, plank, knock = unit(read(RAW / "b558.mp3")), unit(read(RAW / "b557.mp3")), unit(read(RAW / "pound_old.ogg"))
thud = np.sin(2 * np.pi * (62 * np.arange(int(0.5 * R)) / R)) * np.exp(-np.arange(int(0.5 * R)) / R / 0.11)
save("pound", fade(cave(mix((body[:int(1.0 * R)], 0, 1.0), (band(plank[:int(0.9 * R)], 200), 0, 0.5), (knock, 0, 0.6), (thud, 0, 0.9)), 1.3, 0.22, 4000)[:int(1.6 * R)], 0.001, 0.9), 3.2, 0.98)

save("drool1", fade(unit(read(RAW / "b560.mp3"))[:int(3.6 * R)], 0.05, 0.6), 1.2)
drip = unit(band(read(RAW / "b559.mp3"), 140, 7000))
save("drool2", fade(mix((drip[:int(4.2 * R)], 0, 1.0), (unit(read(RAW / "b560.mp3", 0.8))[:int(2.4 * R)], 1.6, 0.35)), 0.05, 0.6), 2.2)

# ---- the shock at the end of the basement: five different ones, all beginning on the same instant, one for each side ----
def hit(x, n=2.4): return fade(np.pad(x, (0, max(0, int(n * R) - len(x))))[:int(n * R)], 0.0005, 1.1)


bow, iron, many = (unit(read(RAW / f"b{n}.mp3")) for n in (563, 564, 565))
cry = unit(read(RAW / "scream.mp3"))
sub = np.sin(2 * np.pi * (46 * np.arange(int(1.2 * R)) / R + 1.6 * (1 - np.exp(-np.arange(int(1.2 * R)) / R / 0.05)))) * np.exp(-np.arange(int(1.2 * R)) / R / 0.35)
at = lambda n, k: unit(read(RAW / n, k))
save("shock1", hit(mix((sub, 0, 1.0), (body[:R], 0, 0.8), (bow, 0, 0.7))), 3.0, 0.98)
save("shock2", hit(mix((band(at("b563.mp3", 1.06), 300), 0, 1.0), (band(many, 200, 6500), 0, 0.45))), 2.8)
save("shock3", hit(mix((band(at("b563.mp3", 1.19), 300), 0, 1.0), (band(at("b565.mp3", 0.71), 150, 6000), 0, 0.5))), 2.8)
save("shock4", hit(mix((at("scream.mp3", 0.74), 0, 1.0), (iron, 0, 0.5), (sub, 0, 0.5))), 2.6)
save("shock5", hit(mix((at("b564.mp3", 1.12), 0, 0.9), (band(at("b565.mp3", 0.55), 120, 5000), 0, 0.8))), 2.6)
# What leads up to it is the thing itself, backwards, cut off at its loudest; what is left of it goes round and dies.
up = cave(mix((at("b563.mp3", 0.8), 0, 1.0), (at("scream.mp3", 0.6), 0, 0.6)), 2.0, 0.6, 5000)[:int(1.8 * R)][::-1]
save("riser", fade(up * np.linspace(0.05, 1, len(up)) ** 1.6, 0.2, 0.006), 1.6, 0.9)
save("whirl", fade(cave(mix((at("scream.mp3", 0.62), 0, 1.0), (band(at("b565.mp3", 0.5), 200, 4000), 0, 0.5)), 2.2, 0.75, 4000)[:int(2.6 * R)], 0.02, 1.6), 1.6, 0.8)

# ---- somebody goes by behind: bare feet, the hem of a dress, and in the middle, at the back of the head, a breath ----
feet = read(RAW / "b566.mp3"); i = int(np.argmax(np.abs(feet))); foot = fade(feet[max(0, i - int(0.03 * R)):i + int(0.35 * R)], 0.01, 0.2); foot = unit(foot)
n = int(4.4 * R); t = np.arange(n) / R; stride = 0.82
hem = unit(band(rnd.standard_normal(n), 700, 5200)) * (0.15 + 0.85 * np.clip(np.sin(np.pi * ((t / stride + 0.55) % 1)), 0, 1) ** 2)
hem *= 1 + 0.5 * unit(band(rnd.standard_normal(n), None, 18))
ex = read(RAW / "b568.mp3"); e = np.sqrt(np.convolve(ex ** 2, np.ones(R // 10) / (R // 10), "same")); j = int(np.argmax(e)); ex = unit(fade(ex[max(0, j - int(0.9 * R)):j + int(0.9 * R)], 0.4, 0.5))
air = unit(band(rnd.standard_normal(len(ex)), 500, 3800)) * np.hanning(len(ex))
go = mix(*[(foot * (0.8 + 0.2 * (k % 2)), 0.12 + stride * k, 0.75) for k in range(5)], (hem, 0, 0.55), (ex, 1.35, 0.42), (air, 1.35, 0.30))[:n]
save("pass", fade(go, 0.35, 0.5), 1.8)
fast = read(RAW / "b567.mp3"); fast = unit(fast[-int(1.3 * R):])
save("run", fade(mix((fast[:int(1.05 * R)], 0, 1.0), (fast, 0.98, 0.95))[:int(2.0 * R)], 0.05, 0.25), 1.8)
