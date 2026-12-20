"""The streak texture of the `Wheel` graph, 1024 x 1024, seamless: sparks as fine dashes running along v (up the picture).
  R  many fine short ones    G  fewer, longer, brighter    B  a soft glow round both
"""
import numpy as np
from PIL import Image


def dashes(n, count, lengths, widths, rng):
    a = np.zeros((n, n))
    v = np.arange(n)
    for _ in range(count):
        x, y = rng.random() * n, rng.random() * n
        ln = rng.uniform(*lengths) * n; w = rng.uniform(*widths)
        k = rng.uniform(0.35, 1.0) ** 1.5
        d = ((v - y) % n) / ln                     # 0 at the tail .. 1 at the head
        along = np.where(d < 1, d ** 1.6 * np.clip((1 - d) * 14, 0, 1), 0)
        for ix in range(int(x - 3 * w) - 1, int(x + 3 * w) + 2):
            a[:, ix % n] = np.maximum(a[:, ix % n], k * along * np.exp(-((ix - x) / w) ** 2))
    return a


def blur(a, s):
    f = np.fft.fftfreq(a.shape[0]); g = np.exp(-2 * (np.pi * s) ** 2 * (f[:, None] ** 2 + f[None, :] ** 2))
    return np.fft.ifft2(np.fft.fft2(a) * g).real


def make(path, n=1024):
    rng = np.random.default_rng(11)
    fine = dashes(n, 1500, (0.03, 0.16), (0.7, 1.3), rng)
    long = dashes(n, 260, (0.12, 0.42), (1.0, 2.2), rng)
    soft = blur(np.maximum(fine, long), 7); soft /= soft.max()
    rgb = np.stack([fine, long, soft.clip(0, 1)], -1)
    srgb = np.where(rgb <= 0.0031308, rgb * 12.92, 1.055 * np.maximum(rgb, 1e-9) ** (1 / 2.4) - 0.055)
    Image.fromarray((srgb.clip(0, 1) * 255 + 0.5).astype(np.uint8)).save(path)


if __name__ == "__main__":
    import sys
    make(sys.argv[1])
