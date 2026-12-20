"""Koko's face parts. Lines each expression edit up with the reference picture, then cuts the eyes and the mouth out of it
as patches that sit on her body picture, and checks that each patch meets the body cleanly at its border.

    python tools/art/faces.py <stage folder under media/koko, e.g. k0>

The folder holds ref.png and any of: closed, open, small (mouths); blink, joy, stern (eyes). The reference gives the open
eyes, and the open mouth, or the closed one if there is an open.png. boxes.json gives the two boxes in the reference's pixels: {"eyes": [x0,y0,x1,y1], "mouth": [...]}.
Writes app/src/main/assets/koko/<stage>/body.png, eyes_*.png, mouth_*.png and layout.json (patch places in body units).
"""
import json
import subprocess
import sys
from pathlib import Path

import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
stage = sys.argv[1]
SRC = ROOT / "media/koko" / stage
OUT = ROOT / "app/src/main/assets/koko" / stage
OUT.mkdir(parents=True, exist_ok=True)
PARTS = {"closed": "mouth", "open": "mouth", "small": "mouth", "blink": "eyes", "joy": "eyes", "stern": "eyes"}
FEATHER = 10

ref = Image.open(SRC / "ref.png").convert("RGB")
R = np.asarray(ref).astype(np.float32)
boxes = json.loads((SRC / "boxes.json").read_text())
# What an edit may change, left out of the matching.
keep = np.ones(R.shape[:2], bool)
for b in boxes.values():
    keep[b[1] - 20:b[3] + 20, b[0] - 20:b[2] + 20] = False
g = R.mean(2)


def warp(im, s, dx, dy, q=1, size=None):
    """The edit drawn at scale s about the centre, shifted by (dx, dy) pixels of the reference."""
    w, h = ref.size
    kx, ky = im.width / w, im.height / h
    cx, cy = w / 2, h / 2
    return im.transform(size or (w, h), Image.AFFINE, (q * kx / s, 0, kx * (cx - (cx + dx) / s), 0, q * ky / s, ky * (cy - (cy + dy) / s)), Image.BICUBIC)


def align(im):
    grey = Image.fromarray(np.asarray(im).astype(np.float32).mean(2).round().astype(np.uint8))
    g3, k3 = g[1::3, 1::3], keep[1::3, 1::3]
    size = (g3.shape[1], g3.shape[0])
    best = (1e9, 1.0, 0.0, 0.0)
    span, step = (0.016, 10.0), (0.004, 2.5)
    for _ in range(5):
        _, s0, x0, y0 = best
        for s in np.arange(s0 - span[0], s0 + span[0] + 1e-6, step[0]):
            for dx in np.arange(x0 - span[1], x0 + span[1] + 1e-6, step[1]):
                for dy in np.arange(y0 - span[1], y0 + span[1] + 1e-6, step[1]):
                    e = np.abs(np.asarray(warp(grey, s, dx, dy, 3, size)).astype(np.float32) - g3)[k3].mean()
                    if e < best[0]:
                        best = (e, s, dx, dy)
        span, step = (step[0], step[1]), (step[0] / 2.5, step[1] / 2.5)
    return best


# The body, cut out at 1024 high; the patches use the same crop.
subprocess.run([sys.executable, str(ROOT / "tools/art/cutout.py"), str(SRC / "ref.png"), str(OUT / "body.png"), "1024"], check=True)
box = json.loads((OUT / "body.box.json").read_text())
(OUT / "body.box.json").unlink()
bw, bh = box[2] - box[0], box[3] - box[1]
layout = {"aspect": round(bw / bh, 5)}
for part, b in boxes.items():
    # Centre (from the body's centre, up positive) and size, in body heights.
    layout[part] = [round(((b[0] + b[2]) / 2 - (box[0] + box[2]) / 2) / bh, 5), round(((box[1] + box[3]) / 2 - (b[1] + b[3]) / 2) / bh, 5),
                    round((b[2] - b[0]) / bh, 5), round((b[3] - b[1]) / bh, 5)]


def patch(im, part, name):
    b = boxes[part]
    c = np.asarray(im.crop(b)).astype(np.float32)
    h, w = c.shape[:2]
    yy, xx = np.mgrid[0:h, 0:w]
    d = np.minimum(np.minimum(xx, w - 1 - xx), np.minimum(yy, h - 1 - yy))
    a = np.clip(d / FEATHER, 0, 1)
    ring = (d >= FEATHER // 2) & (d < FEATHER)
    off = np.abs(c - R[b[1]:b[3], b[0]:b[2]]).max(2)[ring]
    k = 1024 / bh
    out = Image.fromarray(np.dstack([c, a * 255]).round().clip(0, 255).astype(np.uint8)).resize((round(w * k), round(h * k)), Image.LANCZOS)
    out.save(OUT / f"{part}_{name}.png")
    return float(np.mean(off > 40))


patch(ref, "eyes", "open")
patch(ref, "mouth", "closed" if (SRC / "open.png").exists() else "open")
bad = []
for name, part in PARTS.items():
    f = SRC / f"{name}.png"
    if not f.exists():
        continue
    im = Image.open(f).convert("RGB")
    e, s, dx, dy = align(im)
    seam = patch(warp(im, s, dx, dy), part, name)
    print(f"{name:7} error {e:.2f} scale {s:.4f} shift {dx:+.1f},{dy:+.1f} border that does not match {seam:.1%}")
    # Brows that moved count too: up to about a tenth was clean to the eye (stern, 19 December).
    if seam > 0.12:
        bad.append(name)
(OUT / "layout.json").write_text(json.dumps(layout))
print("layout", layout)
if bad:
    sys.exit(f"visible seams: {bad}")
