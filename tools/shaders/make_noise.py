"""The tiling noise every magic graph samples (one texture fetch instead of a per-pixel noise node, which cost ~8 ms over a
room on the headset). 512 x 512, seamless. Linear value 0..1 after the sRGB decode the sampler does:
  R  soft cloud (5 octaves), spread evenly over 0..1
  G  veins: ridged noise, 1 on the lines, narrow
  B  cells: worley distance, 0 at the cell centres
"""
import numpy as np
from PIL import Image


def perlin(n, period, rng):
    ang = rng.random((period, period)) * 2 * np.pi
    gx, gy = np.cos(ang), np.sin(ang)
    t = np.arange(n) * period / n
    x, y = np.meshgrid(t, t)
    x0, y0 = x.astype(int), y.astype(int)
    fx, fy = x - x0, y - y0
    s = lambda a: a * a * a * (a * (a * 6 - 15) + 10)
    def d(ix, iy):
        a, b = (x0 + ix) % period, (y0 + iy) % period
        return gx[b, a] * (fx - ix) + gy[b, a] * (fy - iy)
    u, v = s(fx), s(fy)
    return (d(0, 0) * (1 - u) + d(1, 0) * u) * (1 - v) + (d(0, 1) * (1 - u) + d(1, 1) * u) * v


def flat(a):
    """Evens the histogram, so a threshold of k covers about k of the area."""
    r = np.empty(a.size); r[np.argsort(a, axis=None)] = np.linspace(0, 1, a.size)
    return r.reshape(a.shape)


def make(path, n=512):
    rng = np.random.default_rng(7)
    cloud = sum(perlin(n, 4 * 2 ** o, rng) * 0.55 ** o for o in range(5))
    ridge = sum((1 - np.abs(perlin(n, 5 * 2 ** o, rng)) * 2.6).clip(0, 1) ** 5 * 0.5 ** o for o in range(3))
    pts = rng.random((40, 2)) * n
    yy, xx = np.mgrid[0:n, 0:n]
    best = np.full((n, n), 1e9)
    for px, py in pts:
        dx = np.abs(xx - px); dy = np.abs(yy - py)
        best = np.minimum(best, np.hypot(np.minimum(dx, n - dx), np.minimum(dy, n - dy)))
    rgb = np.stack([flat(cloud), (ridge / ridge.max()).clip(0, 1), (best / best.max()) ** 0.8], -1)
    srgb = np.where(rgb <= 0.0031308, rgb * 12.92, 1.055 * rgb ** (1 / 2.4) - 0.055)
    Image.fromarray((srgb * 255 + 0.5).astype(np.uint8)).save(path)


if __name__ == "__main__":
    import sys
    make(sys.argv[1])
