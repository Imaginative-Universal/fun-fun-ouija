"""The gardener's shears, for sfx3d/shears.ogg: three snips, evenly spaced, and nothing between them.

    python tools/art/shears_sound.py

One snip, a recording (ElevenLabs sound effects, media/gen/shears/o1.mp3), three times. A squeal of the bolt and a scrape of
the blades opening were tried before it and both sounded wrong. The blades meet at MEET of every TURN: acts/Frights.kt.
"""
import subprocess
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]; SRC = ROOT / "media/gen/shears"
R, TURN, MEET, LONG = 48000, 1.5, 1.2, 4.7


def load(p):
    return np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-f", "f32le", "-ar", str(R), "-ac", "1", "-"], capture_output=True, check=True).stdout, np.float32).astype(float)


def loudest(x, before, after):
    k = np.convolve(np.abs(x), np.ones(480) / 480, "same").argmax()
    y = x[max(0, k - int(before * R)):k + int(after * R)].copy()
    n = 480; y[:n] *= np.linspace(0, 1, n); y[-n * 6:] *= np.linspace(1, 0, n * 6)
    return y / np.abs(y).max(), min(k, int(before * R))


def main():
    out = np.zeros(int(LONG * R))
    def put(x, at, k): a = max(0, int(at * R)); x = x[:len(out) - a]; out[a:a + len(x)] += x * k
    snip, lead = loudest(load(SRC / "o1.mp3"), 0.22, 0.45)
    for i in range(3): put(snip, i * TURN + MEET - lead / R, 1.0)
    raw = ROOT / "media/sfx/shears.wav"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", str(raw)], input=(out / np.abs(out).max() * 0.89).astype(np.float32).tobytes(), check=True)
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", str(raw), "-c:a", "libvorbis", "-q:a", "5", str(ROOT / "app/src/main/assets/sfx3d/shears.ogg")], check=True)
    e = [np.sqrt((c ** 2).mean()) for c in np.array_split(out, 47)]; print("".join(" .:-=+*#%@"[min(9, int((v / max(e)) ** 0.5 * 9.9))] for v in e))


if __name__ == "__main__":
    main()
