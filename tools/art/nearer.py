"""What is heard of a ghost that comes nearer. The scrape of bronze (drag.ogg) is Pazuzu's and nobody else's; these have no metal in them.

    tread1, 2    bare wet feet and one that drags: the one who walks across the room (acts/Frights.kt, "walker")
    sleeve1, 2   damp cloth over the table: the hands beside the player's own at the seance (acts/Sitters.kt)
    rush1..3     cloth and a breath, short: the veiled one, each time the light finds her nearer (acts/Frights.kt, "dims")
    robe1, 2     a hem and feathers over the floor: Lilith, a step nearer in the mirror (acts/Behind.kt)

    python tools/art/nearer.py name=prompt_id ...   fetches the raw sounds from ComfyUI to media/sfx/near_<name>.mp3
    python tools/art/nearer.py                      -> app/src/main/assets/sfx3d/<name>1.ogg and so on, and a line on each
"""
import sys
import numpy as np
from scipy.signal import butter, sosfilt
from calls import OUT, R, RAW, fetch, ffmpeg, take
TAKES = {"tread": (4.2, (1.0, 0.90)), "sleeve": (3.0, (1.0, 0.90)), "rush": (0.95, (0.88, 1.0, 1.12)), "robe": (3.2, (1.0, 0.90))}

if __name__ == "__main__":
    for a in sys.argv[1:]:
        n, pid = a.split("=", 1); fetch(n, pid); (RAW / f"call_{n}.mp3").replace(RAW / f"near_{n}.mp3")
    for n, (longest, rates) in TAKES.items():
        for i, rate in enumerate(rates, 1):
            x = take(RAW / f"near_{n}.mp3", rate)
            if n == "sleeve":
                # It begins with a bump: only the slide after it, as loud as the others.
                x = x[int(0.95 * R / rate):].copy(); w = R // 10
                x = np.tanh(x * 0.22 / max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, len(x) - w, w // 2))); x[:4800] *= np.linspace(0, 1, 4800)
            # Nothing under what a headset's speakers can say.
            x = sosfilt(butter(2, 110, "high", fs=R, output="sos"), x)
            if len(x) > longest * R:
                # The loudest part of it, whole.
                e = np.convolve(x ** 2, np.ones(int(longest * R)), "valid") if n == "rush" else np.zeros(1)
                a = int(e.argmax()); x = x[a:a + int(longest * R)].copy()
                x[:960] *= np.linspace(0, 1, 960); k = R // 4; x[-k:] *= np.linspace(1, 0, k)
            ffmpeg("-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{n}{i}.ogg"), data=x.astype(np.float32).tobytes())
            f = np.abs(np.fft.rfft(x)) ** 2; mid = np.searchsorted(np.cumsum(f), f.sum() / 2) * R / len(x)
            # How much of it is in its strongest narrow lines: struck or scraped metal rings, cloth and skin do not.
            hz = np.add.reduceat(f, np.arange(0, len(f), max(1, len(x) * 20 // R))); hz = hz[15:]; ring = np.sort(hz)[-5:].sum() / hz.sum()
            print(f"{n + str(i):8} {len(x) / R:4.2f} s, middle {mid:5.0f} Hz, in five lines over 300 Hz {ring:4.0%}  " + "".join(" .:-=+*#%@"[min(9, int(np.sqrt((c ** 2).mean()) * 36))] for c in np.array_split(x, 28)))
