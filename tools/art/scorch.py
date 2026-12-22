"""Koko's fourth stage, k4, made from k3: the same paper girl with more tails, her paper scorched from the edges and her
ink run. Every change is a function of the place on the paper, so the face patches still meet the body without a seam.

    python tools/art/scorch.py

Reads app/src/main/assets/koko/k3, writes app/src/main/assets/koko/k4 and shots/k4.png (body, then body with stern eyes).
"""
import json
from pathlib import Path

import numpy as np
from PIL import Image
from scipy import ndimage as nd

ROOT = Path(__file__).resolve().parents[2]
SRC, OUT = ROOT / "app/src/main/assets/koko/k3", ROOT / "app/src/main/assets/koko/k4"
OUT.mkdir(parents=True, exist_ok=True)
rng = np.random.default_rng(4)

lay = json.loads((SRC / "layout.json").read_text())
body = Image.open(SRC / "body.png").convert("RGBA")
w0, H = body.size
PAD = 150
W = w0 + 2 * PAD  # the middle stays the middle, so the patches keep their places
wide = Image.new("RGBA", (W, H))
wide.paste(body, (PAD, 0))


def tails(side):
    """The tail on one side (-1 left, +1 right), cut out of the body and turned up behind it, twice."""
    a = np.asarray(wide).copy()
    x0, x1 = (0, PAD + int(w0 * 0.27)) if side < 0 else (PAD + int(w0 * 0.73), W)
    y0, y1 = int(H * 0.50), int(H * 0.86)
    keep = np.zeros((H, W), bool)
    keep[y0:y1, x0:x1] = True
    a[..., 3] = np.where(keep, a[..., 3], 0)
    # The hand and the sleeve lie over the tail's root: painted over with its fur, and the hair above them left out.
    band = np.zeros((H, W), bool)
    band[:, 280:x1] = side < 0
    if side > 0:
        band[:, x0:744] = True
    a[band & (np.arange(H)[:, None] < 566), 3] = 0
    fur = band & (np.arange(H)[:, None] >= 566) & (a[..., 3] > 0)
    a[fur, :3] = (222, 132, 84)
    part = Image.fromarray(a)
    pivot = (PAD + w0 * (0.36 if side < 0 else 0.64), H * 0.70)
    out = Image.new("RGBA", (W, H))
    for turn, scale in ((58, 0.94), (30, 1.02)):
        t = np.deg2rad(-turn * side)
        c, s = np.cos(t) / scale, np.sin(t) / scale
        px, py = pivot
        moved = part.transform((W, H), Image.AFFINE, (c, -s, px - c * px + s * py, s, c, py - s * px - c * py), Image.BICUBIC)
        out = Image.alpha_composite(out, moved)
    return out


back = Image.alpha_composite(tails(-1), tails(1))
whole = Image.alpha_composite(back, wide)
alpha = np.asarray(whole)[..., 3].astype(np.float32) / 255


def cloud(size, seed):
    n = np.random.default_rng(seed).normal(size=(H, W))
    n = sum(nd.gaussian_filter(n, size / 2 ** k) * 2.0 ** k * 1.0 for k in range(4))
    return (n - n.mean()) / n.std()


# The sticker's pale border goes first: burnt in places it was only crumbs of white round her.
TRIM = 15
body = nd.binary_fill_holes(alpha > 0.5)
inside = nd.distance_transform_edt(body) - TRIM
rough = inside + 9 * cloud(26, 1)
# Burnt away at the rim in places, brown further in; never across the face.
yy, xx = np.mgrid[0:H, 0:W]
ex, ey, ew, eh = lay["eyes"]
fx, fy = W / 2 + ex * H, H / 2 - (ey - 0.04) * H
face = np.clip(np.hypot((xx - fx) / (ew * H * 0.95), (yy - fy) / (H * 0.135)) - 0.75, 0, 1)
bites = inside + 7 * cloud(34, 2) - 3
left = nd.gaussian_filter((((bites > 0) | (face < 0.5)) & (inside > 0)).astype(np.float32), 1.6) > 0.5
n, count = nd.label(left)
left = n == 1 + np.argmax(nd.sum(left, n, range(1, count + 1)))
keep = np.clip(nd.gaussian_filter(left.astype(np.float32), 0.8) * 1.6 - 0.3, 0, 1)
# Black where it burnt, all the way round.
charred = np.clip(1 - (nd.distance_transform_edt(left) - 1.5) / (5 + 3 * np.clip(cloud(20, 5), -1, 1)), 0, 1)
brown = np.clip((46 - rough) / 42, 0, 1) * (0.55 + 0.45 * np.clip(cloud(70, 3), -1, 1)) * face
# Ink that has run: stains pulled downward from the hair and the sash.
# A few runs of it, each from a point downward, thinning as it goes.
drip = np.zeros((H, W), np.float32)
for _ in range(46):
    x, y, l, r = rng.uniform(PAD, W - PAD), rng.uniform(H * 0.16, H * 0.82), rng.uniform(40, 210), rng.uniform(1.6, 4.2)
    t = np.clip((yy - y) / l, 0, 1)
    wide_at = r * (1 - 0.6 * t) + 2.2 * r * np.exp(-((yy - y - l) / (2.2 * r)) ** 2)
    drip = np.maximum(drip, (np.abs(xx - x - 2.5 * np.sin(yy / 23 + x)) < wide_at) * (yy >= y) * (yy <= y + l + 2 * r))
drip = nd.gaussian_filter(drip, 0.9) * face
stain = np.clip(1 - 0.75 * brown - 0.62 * drip - 0.9 * charred, 0.06, 1)


def treat(rgb, sl):
    a = rgb.astype(np.float32)
    grey = a.mean(2, keepdims=True)
    a = grey + (a - grey) * 0.62
    a *= np.array([0.90, 0.84, 0.80])
    b = brown[sl][..., None]
    a = a * (1 - 0.35 * b) + np.array([70, 34, 14]) * 0.35 * b
    return (a * stain[sl][..., None]).clip(0, 255).astype(np.uint8)


full = (slice(None), slice(None))
im = np.asarray(whole)
out = np.dstack([treat(im[..., :3], full), (np.where(body, 255, np.asarray(whole)[..., 3]) * keep).astype(np.uint8)])
Image.fromarray(out).save(OUT / "body.png")

for part in ("eyes", "mouth"):
    x, y, pw, ph = lay[part]
    for f in SRC.glob(f"{part}_*.png"):
        p = Image.open(f).convert("RGBA")
        a = np.asarray(p)
        # The patch's own pixels, looked up in the maps.
        cx, cy = W / 2 + x * H, H / 2 - y * H
        gx = np.clip((cx - pw * H / 2 + (np.arange(p.width) + 0.5) * pw * H / p.width), 0, W - 1).astype(int)
        gy = np.clip((cy - ph * H / 2 + (np.arange(p.height) + 0.5) * ph * H / p.height), 0, H - 1).astype(int)
        Image.fromarray(np.dstack([treat(a[..., :3], np.ix_(gy, gx)), a[..., 3]])).save(OUT / f.name)
lay["aspect"] = round(W / H, 5)
(OUT / "layout.json").write_text(json.dumps(lay))

sheet = Image.new("RGB", (2 * W, H), (60, 48, 40))
for i, eyes in enumerate(("open", "stern")):
    c = Image.open(OUT / "body.png")
    for part, which in (("eyes", eyes), ("mouth", "closed")):
        x, y, pw, ph = lay[part]
        p = Image.open(OUT / f"{part}_{which}.png").resize((round(pw * H), round(ph * H)))
        l = Image.new("RGBA", c.size)
        l.paste(p, (round(W / 2 + x * H - p.width / 2), round(H / 2 - y * H - p.height / 2)))
        c = Image.alpha_composite(c, l)
    sheet.paste(c, (i * W, 0), c)
sheet.save(ROOT / "shots/k4.png")
print("k4", (W, H))
