"""The pictures behind the fogged glass (breach/Fogged.kt): the palm laid on it, and the eye, open and shut.

    python tools/art/fogged.py      reads media/breach/palm.png, stare.png, stare_shut.png; writes app/src/main/assets/breach/
"""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy import ndimage as nd
ROOT = Path(__file__).resolve().parents[2]; RAW, OUT = ROOT / "media/breach", ROOT / "app/src/main/assets/breach"
def read(n): return np.asarray(Image.open(RAW / n).convert("RGB").resize((1024, 1024), 3), np.float32) / 255
def write(rgb, a, n, size): Image.fromarray((np.dstack([rgb, a]).clip(0, 1) * 255).astype(np.uint8)).resize((size, size), 3).save(OUT / n, optimize=True)

p = read("palm.png"); lum = nd.gaussian_filter(p.max(2), 1.5)
m = nd.binary_opening(lum > 0.20, iterations=5)             # the pane's own bright edges are too thin to stay
lab, n = nd.label(m); m = lab == 1 + np.argmax(nd.sum(m, lab, range(1, n + 1)))
m = nd.binary_fill_holes(nd.binary_closing(m, iterations=6))
a = nd.gaussian_filter(nd.binary_erosion(m, iterations=1).astype(np.float32), 1.6)
y = np.mgrid[0:1024, 0:1024][0] / 1024
a *= np.clip((0.90 - y) / 0.12, 0, 1)                       # the wrist goes into the dark
g = p.mean(2, keepdims=True); write((g + 0.35 * (p - g)) * [0.66, 0.72, 0.76], a, "palm.png", 512)

o, s = read("stare.png"), np.roll(read("stare_shut.png"), 26, 1)     # the edit had moved her a little
yy, xx = np.mgrid[0:1024, 0:1024] / 1024
CX, CY = 0.500, 0.460                                       # the pupil
r = np.hypot((xx - CX) / 0.44, (yy - CY) / 0.36); fade = np.clip((1 - r) / 0.45, 0, 1); fade = fade * fade * (3 - 2 * fade)
d = abs(o - s).mean(2); out = r > 0.9; print("open against shut, outside the eye: %.3f" % d[out].mean())
# Shut differs from open only about the eye, so the blink moves nothing else.
k = np.clip((1 - np.hypot((xx - CX) / 0.30, (yy - CY) / 0.20)) / 0.3, 0, 1)[..., None]; s = o * (1 - k) + s * k
for x, n in ((o, "stare.png"), (s, "stare_shut.png")):
    g = x.mean(2, keepdims=True); write((g + 0.55 * (x - g)) * [0.66, 0.74, 0.78], fade, n, 640)
