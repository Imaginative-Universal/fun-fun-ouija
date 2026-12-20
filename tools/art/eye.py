"""Draws the eye behind the wall (app/src/main/assets/breach/eye.jpg), spread by angle: the middle of the picture is the
middle of the pupil and its edge the side of the ball, as Breaches.eyeball lays it on.

    python tools/art/eye.py
"""
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

N = 1024
rng = np.random.default_rng(3)
y, x = np.mgrid[0:N, 0:N].astype(np.float32)
x, y = (x - N / 2) / (N / 2), (y - N / 2) / (N / 2)
r, a = np.hypot(x, y), np.arctan2(y, x)


def blur_noise(cells):
    return np.asarray(Image.fromarray(rng.random((cells, cells)).astype(np.float32)).resize((N, N), Image.BICUBIC))


def mix(p, q, k):
    return p + (np.asarray(q, np.float32) - p) * k[..., None]


# The white: wet, yellowed, darker and redder to the sides, veins creeping in from the edge.
img = np.ones((N, N, 3), np.float32) * [214, 198, 168]
img = mix(img, [150, 74, 56], np.clip((r - 0.45) * 1.3, 0, 0.8))
img *= (0.9 + 0.2 * blur_noise(14))[..., None]
veins = Image.new("L", (N, N), 0)
d = ImageDraw.Draw(veins)


def vein(px, py, h, w, n):
    for _ in range(n):
        qx, qy = px + np.cos(h) * 9, py + np.sin(h) * 9
        if np.hypot(qx - N / 2, qy - N / 2) < 0.36 * N / 2:
            return
        d.line([px, py, qx, qy], fill=int(90 + 34 * w), width=max(1, round(w)))
        if w > 1 and rng.random() < 0.10:
            vein(qx, qy, h + rng.choice([-1, 1]) * 0.6, w * 0.6, n // 2)
        px, py, h, w = qx, qy, h + rng.normal(0, 0.22), w * 0.985


for k in range(46):
    t = 2 * np.pi * (k + rng.random()) / 46
    vein(N / 2 + np.cos(t) * N * 0.5, N / 2 + np.sin(t) * N * 0.5, t + np.pi + rng.normal(0, 0.25), rng.uniform(1.5, 4.5), int(rng.uniform(14, 40)))
img = mix(img, [128, 14, 12], np.asarray(veins.filter(ImageFilter.GaussianBlur(1.1))).astype(np.float32) / 255 * 0.85)

# The iris: fibres running out from the pupil, gold inside, rust outside, a dark ring at the rim.
R = 0.31
fibre = np.zeros_like(r)
for f, w in ((61, 0.35), (97, 0.3), (173, 0.2), (41, 0.3)):
    fibre += w * np.sin(a * f + rng.uniform(0, 6.28) + 5 * blur_noise(9))
k = np.clip(r / R, 0, 1)
iris = mix(np.ones((N, N, 3), np.float32) * [255, 190, 48], [150, 52, 8], k ** 1.6)
iris *= (0.82 + 0.26 * fibre)[..., None]
iris = mix(iris, [18, 8, 4], np.clip((k - 0.80) / 0.2, 0, 1) ** 1.5)
img = mix(img, [40, 18, 12], np.clip(1 - np.abs(r - R) / 0.035, 0, 1) * 0.75)
inside = np.clip((R - r) / 0.012, 0, 1)
img = img + (iris - img) * inside[..., None]
# The pupil: an upright slit.
half = 0.062 * np.sqrt(np.clip(1 - (y / 0.262) ** 2, 0, 1)) ** 1.5
img = mix(img, [2, 1, 1], np.clip((half - np.abs(x)) / 0.008 + 0.3, 0, 1) * (np.abs(y) < 0.262))
# A wet light, high and to the left.
for lx, ly, s, p in ((-0.11, -0.14, 0.045, 0.95), (0.10, 0.15, 0.022, 0.35)):
    img = mix(img, [255, 250, 240], p * np.exp(-(((x - lx) / s) ** 2 + ((y - ly) / (s * 0.7)) ** 2) ** 2))
out = Path(__file__).resolve().parents[2] / "app/src/main/assets/breach/eye.jpg"
out.parent.mkdir(parents=True, exist_ok=True)
Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(out, quality=92)
