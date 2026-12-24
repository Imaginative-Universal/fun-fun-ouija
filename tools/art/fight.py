"""The owner's own tracks, made to go round: the music of the two fights of the fifth playthrough (acts/Battle.kt), and Buer's song.

    fight_dog    the Inugami
    fight_koko   Koko
    song_buer    from when the paper door opens (acts/Beyond.kt); it dies away and begins again as it is

    python tools/art/fight.py    media/gen/fight_dog.mp3, fight_koko.mp3 and song_buer.mp3 -> app/src/main/assets/audio

Each is played from its first note; near its end a fight goes back there on a beat, before it dies away.
"""
import subprocess
from pathlib import Path
import numpy as np
from scipy.signal import stft

ROOT = Path(__file__).resolve().parents[2]
R, HOP, LOUD = 44100, 512, -16  # a little over the lessons' own music, which is at -20 to -19
LAST = (150, 157.5)  # seconds: where it may turn back


def ffmpeg(*a, data=None): return subprocess.run(["ffmpeg", "-hide_banner", "-nostats", "-y", *map(str, a)], input=data, capture_output=True, check=True)


for n in ("fight_dog", "fight_koko", "song_buer"):
    x = np.frombuffer(ffmpeg("-i", ROOT / f"media/gen/{n}.mp3", "-f", "f32le", "-ac", 2, "-ar", R, "-").stdout, np.float32).reshape(-1, 2)
    p = int(np.argmax(np.abs(x).max(1) > 0.02))
    _, _, z = stft(x.mean(1), R, nperseg=2048, noverlap=2048 - HOP); s = np.log1p(200 * np.abs(z))
    bands = np.stack([s[a:b].mean(0) for a, b in zip((1, 4, 8, 16, 32, 64, 128, 256), (4, 8, 16, 32, 64, 128, 256, 700))]); bands = bands - bands.mean(1, keepdims=True)
    on = np.maximum(np.diff(s, axis=1, prepend=s[:, :1]), 0).sum(0); at = lambda t: int(t * R / HOP); W = at(3); a = p // HOP
    i = np.arange(at(LAST[0]), at(LAST[1])); beats = i[(on[i] > on[i - 1]) & (on[i] >= on[i + 1]) & (on[i] > np.quantile(on, 0.90))]
    # The beat that goes on most like the beginning: there it can start again and nobody hears it.
    def like(b): u = bands[:, a:a + W]; v = bands[:, b:b + W]; k = min(u.shape[1], v.shape[1]); u, v = u[:, :k].ravel(), v[:, :k].ravel(); return float(u @ v / np.sqrt((u @ u) * (v @ v)))
    b = max(beats, key=like); q = b * HOP
    if n.startswith("song"): q = len(x) - int(np.argmax(np.abs(x[::-1]).max(1) > 0.004))
    f = int(0.012 * R); y = x[p:q].copy(); y[-f:] *= np.cos(np.linspace(0, np.pi / 2, f))[:, None]
    raw = y.astype(np.float32).tobytes()
    said = ffmpeg("-f", "f32le", "-ar", R, "-ac", 2, "-i", "-", "-af", "ebur128=framelog=quiet", "-f", "null", "-", data=raw).stderr.decode()
    up = LOUD - float(said.split("I:")[-1].split()[0])
    out = ROOT / f"app/src/main/assets/audio/{n}.ogg"
    ffmpeg("-f", "f32le", "-ar", R, "-ac", 2, "-i", "-", "-af", f"volume={up:.2f}dB", "-c:a", "libvorbis", "-q:a", 5, out, data=raw)
    print(f"{n}: {p / R:.2f} to {q / R:.2f} s, {like(b):.2f} alike, {up:+.1f} dB, {out.stat().st_size // 1024} KB")
