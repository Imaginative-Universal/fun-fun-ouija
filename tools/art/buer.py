"""Buer's two pictures out of ghosts.py's stills: media/ghost/buer_face.png, buer_leg.png -> app/src/main/assets/buer/.
The face is put in the middle of a square; the leg keeps only the thigh and down, fading out at the hip, under the mane.

    python tools/art/buer.py
"""
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter
sys.path.insert(0, str(Path(__file__).parent))
from atlas import key
from ghosts import OUT, ROOT
DST = ROOT / "app/src/main/assets/buer"
DST.mkdir(parents=True, exist_ok=True)
step = lambda x, a, b: np.clip((x - a) / (b - a), 0, 1)


def cut(name):
    rgb, a = key(Image.open(OUT / f"{name}.png").convert("RGB"))
    ys, xs = np.where(a > .3)
    s = np.s_[ys.min():ys.max() + 1, xs.min():xs.max() + 1]
    rgb, a = rgb[s], a[s]
    # Open sores and green light in the fur: neither is ours.
    r, g, b = rgb[..., 0], rgb[..., 1], rgb[..., 2]
    grey = rgb.mean(-1, keepdims=True)
    sore = step(r - 1.9 * np.maximum(g, b), 0, .06)[..., None]
    rgb = rgb * (1 - sore) + grey * np.array([.75, .62, .5]) * sore
    cold = step(np.minimum(g, b) - r, .01, .06)[..., None]
    rgb = rgb * (1 - cold) + grey * np.array([.8, .7, .6]) * cold
    v, u = np.mgrid[0:a.shape[0], 0:a.shape[1]] / np.array([a.shape[0], a.shape[1]])[:, None, None]
    return rgb, a, u, v


def save(name, rgb, a, size):
    solid = (a > .9).astype(np.float32)
    blur = lambda q: np.asarray(Image.fromarray((np.clip(q, 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(8))).astype(np.float32) / 255
    fill = blur(rgb * solid[..., None]) / np.maximum(blur(solid), .02)[..., None]
    c = np.where(a[..., None] > .9, rgb, np.clip(fill, 0, 1))
    im = Image.fromarray((np.dstack([c, a]) * 255).clip(0, 255).astype(np.uint8)).resize(size, Image.LANCZOS)
    im.save(DST / f"{name}.png")
    print(name, im.size, f"aspect {im.width / im.height:.3f}")


rgb, a, u, v = cut("buer_face")
a = a * (1 - step(np.hypot((u - .48) / .50, (v - .47) / .48), .93, 1.0))
n = max(a.shape)
pad = [((n - k) // 2, n - k - (n - k) // 2) for k in a.shape]
save("face", np.pad(rgb, pad + [(0, 0)]), np.pad(a, pad), (768, 768))

rgb, a, u, v = cut("buer_leg")
# The thigh alone: the rump to the left of it and the tail to the right are let go.
left = .22 + .16 * step(v, .30, .50)
a = a * step(u, left, left + .10) * (1 - step(u, .78, .84) * (v < .30)) * step(v, .02, .20)
x = slice(int(.20 * a.shape[1]), int(.92 * a.shape[1]))
h = 1024
save("leg", rgb[:, x], a[:, x], (round(h * (x.stop - x.start) / a.shape[0]), h))
