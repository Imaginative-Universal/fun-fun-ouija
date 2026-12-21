"""The woman with the wet hair when she is all but upon the player: a face sunk in the black under the hair of tall.png.

    python tools/art/near.py <edit.png>     tall.png redrawn by Qwen-Image-Edit with a face -> media/ghost/near.png
"""
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter
D = Path(__file__).resolve().parents[2] / "media/ghost"
o = Image.open(D / "tall.png").convert("RGB")
O = np.asarray(o) / 255.
E = np.asarray(Image.open(sys.argv[1]).convert("RGB").resize(o.size, Image.LANCZOS)) / 255.
H, W = O.shape[:2]
black = lambda a: (a.max(-1) < .16)[int(H * .03):int(H * .4)]
# The edit is never quite in register: laid where the black of the hair agrees best.
_, dy, dx = max(((black(O) & np.roll(black(E), (y, x), (0, 1))).sum(), y, x) for y in range(-20, 90, 3) for x in range(-24, 25, 3))
E = np.roll(E, (dy, dx), (0, 1))
lum = np.where((E[..., 0] > E[..., 1] * 1.25), E[..., 0] * .55, (E * [.3, .55, .15]).sum(-1))
up = np.clip((lum - .45) / .45, 0, 1); up = up * up * (3 - 2 * up)
F = (lum * (.42 + .42 * up))[..., None] * [.93, 1.0, 1.04]
m = black(O)
ys, xs = np.where(m)
cx, top = np.median(xs[ys < H * .12]), np.where(m.any(1))[0][0] + int(H * .03)
Y, X = np.mgrid[0:H, 0:W]
k = 1 - np.clip((np.hypot((X - cx) / (W * .075), (Y - top - H * .085) / (H * .062)) - .8) / .35, 0, 1)
k = k * np.clip((.30 - O.max(-1)) / .12, 0, 1)
k = np.asarray(Image.fromarray((k * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(2)))[..., None] / 255.
Image.fromarray(((O * (1 - k) + np.maximum(F, O) * k) * 255).clip(0, 255).astype(np.uint8)).save(D / "near.png")
