"""The women of the Sight, put right after ghosts.py drew them (media/gen/women holds what it drew, and one correction made
with ComfyUI's image_edit): the bride's yellow is taken out, and the nurse's bib is taken from the picture without stitches.

    python tools/art/women.py      writes media/ghost/bride.png, sewn.png; then footage.py and atlas.py
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
SRC, OUT = ROOT / "media/gen/women", ROOT / "media/ghost"


def grey(a, keep, dark):
    """[a] without its colour but for [keep] of it, where it is not the green behind her."""
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    green = np.clip((g - np.maximum(r, b) - 0.02) / 0.08, 0, 1)[..., None]
    lum = (a * [0.45, 0.40, 0.15]).sum(-1, keepdims=True)
    return a * green + (lum + (a - lum) * keep) * dark * [0.97, 1.0, 1.0] * (1 - green)


def load(n, size=None):
    im = Image.open(SRC / n).convert("RGB")
    return np.asarray(im.resize(size, Image.LANCZOS) if size and im.size != size else im, float) / 255


def save(n, a): Image.fromarray((a.clip(0, 1) * 255).astype("uint8")).save(OUT / n)


if __name__ == "__main__":
    save("bride.png", grey(load("bride.png"), 0.10, 0.80))
    # The boy at the window: his eyes give the light back, as an animal's do, and most of him is in the dark.
    a = load("floats.png"); h, w = a.shape[:2]; y, x = np.mgrid[:h, :w] / (h / 700)
    for ex, ey in ((305, 204), (383, 203)):
        d = np.hypot(x - ex, y - ey)[..., None]
        a = a + (np.exp(-(d / 4.2) ** 2) * 1.0 + np.exp(-(d / 11) ** 2) * 0.22) * [0.80, 0.92, 1.0]
    save("floats.png", a)
    a = load("sewn.png"); h, w = a.shape[:2]; b = load("sewn_plain.png", (w, h))
    m = Image.new("L", (w, h)); s = w / 500
    ImageDraw.Draw(m).polygon([(x * s, y * s) for x, y in ((176, 272), (340, 272), (336, 384), (188, 384))], fill=255)
    m = np.asarray(m.filter(ImageFilter.GaussianBlur(5 * s)), float)[..., None] / 255
    save("sewn.png", a * (1 - m) + b * 0.93 * m)
