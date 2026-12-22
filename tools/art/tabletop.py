"""The top of our own table: old varnished planks, drawn here (a picture model only ever drew a table, never its flat top).

    python tools/art/tabletop.py      writes app/src/main/assets/board/table.jpg
"""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy import ndimage as nd
W, H = 1408, 1024
OUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/board/table.jpg"
rng = np.random.default_rng(11)


def noise(h, w, sy, sx):
    n = nd.gaussian_filter(rng.normal(size=(h, w)), (sy, sx), mode="wrap")
    return n / n.std()


rows = np.array([0, 188, 395, 560, 790, H]); pic = np.zeros((H, W, 3), np.float32)
for y0, y1 in zip(rows[:-1], rows[1:]):
    h = y1 - y0; y, x = np.mgrid[0:h, 0:W].astype(np.float32)
    # Rings of the trunk, cut along: long arches about a line that wanders, squeezed round a knot or two.
    mid = h * rng.uniform(0.25, 0.75) + 14 * noise(h, W, 40, 260)
    d = np.abs(y - mid) + ((x - rng.uniform(0, W)) / 34) ** 2 * 0.10 + 7 * noise(h, W, 9, 120)
    for _ in range(rng.integers(0, 3)):
        kx, ky = rng.uniform(80, W - 80), rng.uniform(0.25, 0.75) * h
        d += 34 * np.exp(-(((x - kx) / 60) ** 2 + ((y - ky) / 20) ** 2))
    ring = 0.5 + 0.5 * np.sin(d / rng.uniform(4.4, 6.2) + 1.2 * noise(h, W, 3, 60))
    pores = np.clip(noise(h, W, 0.7, 16) - 0.9, 0, 2)
    v = 0.56 + 0.26 * ring ** 1.6 - 0.16 * pores + 0.05 * noise(h, W, 1.0, 40) + 0.06 * noise(h, W, 30, 200) + rng.uniform(-0.07, 0.07)
    edge = np.minimum(y, h - 1 - y)
    v *= 1 - 0.75 * np.exp(-(edge / 2.2) ** 2) - 0.16 * np.exp(-edge / 12)
    hue = np.array([0.40, 0.225, 0.120]) * (1 + rng.uniform(-0.06, 0.06, 3))
    pic[y0:y1] = v[..., None] * hue * 1.25
y, x = np.mgrid[0:H, 0:W].astype(np.float32)
# What has stood on it: rings of cups, a scorch, scratches.
for cx, cy, r in ((1130, 300, 62), (1192, 352, 60), (240, 820, 70)):
    q = np.hypot(x - cx, y - cy) + 2 * noise(H, W, 14, 14)
    pic *= (1 - 0.26 * np.exp(-((q - r) / 3.2) ** 2) * np.clip(0.6 + 0.4 * noise(H, W, 30, 30), 0, 1))[..., None]
pic *= (1 - 0.7 * np.exp(-((np.hypot((x - 1010) / 1.5, y - 760) / 17) ** 3)))[..., None]
for _ in range(26):
    cx, cy, a, l = rng.uniform(0, W), rng.uniform(0, H), rng.normal(0, 0.5), rng.uniform(30, 170)
    u, w = (x - cx) * np.cos(a) + (y - cy) * np.sin(a), -(x - cx) * np.sin(a) + (y - cy) * np.cos(a) + 3 * np.sin((x - cx) / 60)
    pic += (0.05 * np.exp(-(w / 0.9) ** 2) * (np.abs(u) < l))[..., None] * np.array([1, 0.8, 0.6])
# Darker toward the edges, where the varnish was never worn off by hands.
worn = np.clip(1.12 - 0.42 * (np.abs(x / W - 0.5) * 2) ** 3 - 0.34 * (np.abs(y / H - 0.5) * 2) ** 3, 0, 1.2)
Image.fromarray((np.clip(pic * worn[..., None], 0, 1) * 255).astype(np.uint8)).filter(__import__("PIL.ImageFilter", fromlist=["x"]).GaussianBlur(0.6)).save(OUT, quality=90)
print(OUT, OUT.stat().st_size // 1024, "KB")
