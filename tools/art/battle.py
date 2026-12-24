"""What the fights of the fifth playthrough are heard by, from raw sounds made in ComfyUI (media/sfx/dog_<name>.mp3).

    python tools/art/battle.py name=prompt_id ...   fetches raw sounds first (their names are in HOW)
    python tools/art/battle.py                      -> app/src/main/assets/sfx3d/dog_<name>.ogg, blaze.ogg, fireburst.ogg, and a line on each

growl1..3 and bark1..3 are the three rounds of the fight: each lower and bigger than the last. Under the dog himself lies
the same dog slowed to something the size of a room, and from the second on he is torn a little, as a throat is.
yelp is his fall, and whimper1..2 are heard while he lies there: only a dog, with nothing under him.
blaze is the sign going up as it is thrown, fireburst a spell where it lands, suck the end of the last fight.
"""
import sys
import numpy as np
from calls import OUT, R, RAW, ffmpeg, fetch as get

# the raw sound and its part (seconds); how much slower and lower the dog is; what lies under him (its rate, how loud); how
# torn; how loud (dB by the loud parts); and another of these to lie behind it, how loud.
HOW = {"growl1": ("growl_a", 0.5, 3.6, 0.92, 0.62, 0.5, 0.0, -14, None), "growl2": ("growl_b", 0, 4.0, 0.84, 0.54, 0.8, 0.25, -11.5, None),
       "growl3": ("growl_c", 0, 3.0, 0.78, 0.48, 1.0, 0.45, -9, None),
       "bark1": ("bark_a", 3.10, 4.35, 0.86, 0.60, 0.4, 0.0, -5, None), "bark2": ("bark_b", 0.0, 1.62, 0.80, 0.54, 0.7, 0.2, -4, ("growl2", 0.35)),
       "bark3": ("bark_b", 3.30, 4.75, 0.70, 0.45, 1.0, 0.4, -3, ("growl3", 0.55)),
       "yelp": ("yelp", 0, 2.4, 0.88, 0, 0, 0, -11, None), "whimper1": ("whimper_a", 0.25, 3.3, 0.86, 0, 0, 0, -12, None), "whimper2": ("whimper_b", 0, 4.0, 0.88, 0, 0, 0, -12, None),
       "blaze": ("blaze", 0.5, 3.3, 1.0, 0, 0, 0, -9, None), "fireburst": ("fireburst", 0, 2.0, 1.0, 0, 0, 0, -8, None)}


def at(raw, t0, t1, rate, more=""):
    return np.frombuffer(ffmpeg("-i", str(raw), "-af", f"atrim={t0}:{t1},asetpts=PTS-STARTPTS,aresample={R},asetrate={int(R * rate)},aresample={R}{more}", "-f", "f32le", "-ac", "1", "-"), np.float32).astype(np.float64)


def make(name):
    of, t0, t1, rate, low, much, torn, loud, behind = HOW[name]; raw = RAW / f"dog_{of}.mp3"
    # Under 80 Hz the headset plays nothing, and it would only take the room of the rest.
    x = at(raw, t0, t1, rate, ",highpass=f=80")
    if much:
        # The big one keeps time with him: slowed, then hurried again without raising it.
        y = at(raw, t0, t1, low, f",atempo={rate / low:.4f},lowpass=f=900,highpass=f=80"); n = min(len(x), len(y)); x = x[:n] + much * y[:n]
    if torn:
        t = np.arange(len(x)) / R; x = x * (1 - torn * 0.5 * (1 + np.sin(2 * np.pi * 27 * t + 3 * np.sin(2 * np.pi * 3.1 * t))))
    on = np.where(np.abs(x) > 0.03 * np.abs(x).max())[0]; x = x[on[0]:on[-1]]
    if behind: g = make(behind[0])[:len(x)]; x = x / np.abs(x).max(); x[:len(g)] += behind[1] * g / np.abs(g).max()
    if name.startswith("bark"):
        # A bark has to be heard over the music: more of what an ear, and a headset, hears best.
        f = np.fft.rfft(x); hz = np.arange(len(f)) * R / len(x); x = np.fft.irfft(f * (1 + 1.6 * np.exp(-(np.log2(np.maximum(hz, 1) / 1500) / 1.1) ** 2)), len(x))
    w = R // 10; most = max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, len(x) - w, w // 2))
    x = np.tanh((1 + torn) * x * 10 ** (loud / 20) / most) ; x *= min(1.0, 0.97 / np.abs(x).max())
    x[:240] *= np.linspace(0, 1, 240); n = R // 3; x[-n:] *= np.linspace(1, 0, n)
    return x


def suck():
    """All that Koko took going back into the hands: the air of the room pulled in, lower and louder until it stops dead."""
    a = at(RAW / "dog_suck_a.mp3", 0.5, 8.6, 1.0, ",highpass=f=80"); low = at(RAW / "dog_suck_a.mp3", 0.5, 8.6, 0.5, ",atempo=2.0,lowpass=f=700,highpass=f=80"); b = at(RAW / "dog_suck_b.mp3", 3.2, 7.0, 0.9, ",highpass=f=80")
    n = int(8.2 * R); x = np.zeros(n)
    for s, k, t0 in ((a, 0.6, 0), (low, 1.2, 0), (b, 0.9, 3.9)):
        i = int(t0 * R); s = s[:n - i] / np.abs(s).max(); x[i:i + len(s)] += k * s
    # Whatever the wind did by itself, it only ever grows.
    e = np.sqrt(np.convolve(np.pad(x ** 2, R // 4, "edge"), np.ones(R // 2) / (R // 2), "same")[R // 4:R // 4 + n]); x /= np.maximum(e, 0.15 * e.max())
    t = np.arange(n) / n; x *= 0.10 + 0.90 * t ** 1.8; x *= np.clip((1 - t) * 14, 0, 1)
    w = R // 10; most = max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, n - w, w))
    x = np.tanh(x * 10 ** (-7 / 20) / most); x[:4800] *= np.linspace(0, 1, 4800)
    return x


# The long hiss of the ring being poured (sfx3d/salt.ogg) is over six seconds: a handful taken or thrown is a moment of it.
PINCH = {"salt_take": (4.15, 0.42, 0.05, 0.24, 0.85, -17), "salt_throw": (4.35, 0.80, 0.02, 0.20, 1.12, -12)}


def pinch(name):
    """Where in the hiss, how long, how fast it comes and goes (seconds), its rate, how loud."""
    t0, n, up, down, rate, loud = PINCH[name]
    x = at(OUT / "salt.ogg", t0, t0 + n * rate, rate, ",highpass=f=200"); t = np.arange(len(x)) / R
    x *= np.clip(t / up, 0, 1) * np.exp(-np.maximum(0, t - up) / down) * np.clip((t[-1] - t) / 0.05, 0, 1)
    w = R // 20; most = max(np.sqrt((x[i:i + w] ** 2).mean()) for i in range(0, len(x) - w, w // 2))
    return np.tanh(x * 10 ** (loud / 20) / most)


if __name__ == "__main__":
    for a in sys.argv[1:]: n, pid = a.split("=", 1); get(n, pid); (RAW / f"call_{n}.mp3").replace(RAW / f"dog_{n}.mp3")
    for name in [*HOW, "suck", *PINCH]:
        x = suck() if name == "suck" else pinch(name) if name in PINCH else make(name)
        ffmpeg("-f", "f32le", "-ar", str(R), "-ac", "1", "-i", "-", "-c:a", "libvorbis", "-q:a", "5", str(OUT / f"{'' if name in ('blaze', 'fireburst', 'suck', *PINCH) else 'dog_'}{name}.ogg"), data=x.astype(np.float32).tobytes())
        f = np.abs(np.fft.rfft(x)) ** 2; mid = np.searchsorted(np.cumsum(f), f.sum() / 2) * R / len(x)
        print(f"{name:9} {len(x) / R:4.2f} s, middle {mid:5.0f} Hz, rms {20 * np.log10(np.sqrt((x ** 2).mean())):5.1f}  " + "".join(" .:-=+*#%@"[min(9, int(np.sqrt((c ** 2).mean()) * 14))] for c in np.array_split(x, 34)))
