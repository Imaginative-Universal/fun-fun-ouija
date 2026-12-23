"""Hide and clap (playthrough 2, lesson 2): three sets of two claps, each a little different, out of media/sfx/claps_dry.ogg.
A clap is all snap: at full volume it was still quiet. The body behind the snap is brought up until the pair is loud.

    python tools/art/claps.py      -> app/src/main/assets/sfx3d/claps1..3.ogg, and a line on each
"""
import subprocess
from pathlib import Path
import numpy as np
ROOT = Path(__file__).resolve().parents[2]
RAW, OUT = ROOT / "media/sfx", ROOT / "app/src/main/assets/sfx3d"
R = 48000

DRIVE = 4.5


def read(p, rate=1.0):
    """Mono; [rate] under 1 is slower and lower."""
    x = np.frombuffer(subprocess.run(["ffmpeg", "-v", "error", "-i", str(p), "-af", f"aresample={R},asetrate={int(R * rate)},aresample={R}", "-f", "f32le", "-ac", "1", "-"], capture_output=True, check=True).stdout, np.float32)
    on = np.where(np.abs(x) > 0.02 * np.abs(x).max())[0]
    return x[on[0]:on[-1]].astype(np.float64)


def loudest(x, w=int(0.1 * R)):
    return 20 * np.log10(max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, len(x) - w, w // 4)))


if __name__ == "__main__":
    dry = read(RAW / "claps_dry.ogg"); print("dry: loudest tenth of a second %.1f dB" % loudest(dry))
    for i, rate in enumerate((1.0, 0.94, 1.05), 1):
        x = read(RAW / "claps_dry.ogg", rate)
        # Driven hard only where it is quiet: the snap is held, the body and the room after it come up; its own hiss does not.
        env = np.sqrt(np.convolve(x ** 2, np.ones(480) / 480, "same")); gate = np.clip(env / 0.012, 0, 1)
        y = np.tanh(DRIVE * x) * gate
        y *= 0.95 / np.abs(y).max(); y[-960:] *= np.linspace(1, 0, 960)
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "6", str(OUT / f"claps{i}.ogg")], input=y.astype(np.float32).tobytes(), check=True)
        print("claps%d: %.2f s, loudest tenth of a second %.1f dB" % (i, len(y) / R, loudest(y)))
