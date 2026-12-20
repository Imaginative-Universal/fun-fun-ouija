"""The single pictures of the later playthroughs, out of ghosts.py's stills (media/ghost/<name>.png).

    python tools/art/stills.py            all of them
    python tools/art/stills.py dog plain  only those

parlour: the room in the mirror, and the same room reversed and grey.  plain: the empty side of the painting, its horizon
moved to where acts/Beyond.kt wants it.  dog: the head alone; the neck is left to the smoke, and what was red is not.
"""
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageEnhance, ImageFilter, ImageOps
sys.path.insert(0, str(Path(__file__).parent))
from atlas import key
from ghosts import OUT, ROOT
ASSETS = ROOT / "app/src/main/assets"
step = lambda x, a, b: np.clip((x - a) / (b - a), 0, 1)


def parlour():
    p = Image.open(OUT / "parlour.png").convert("RGB")
    p.save(ASSETS / "breach/parlour.jpg", quality=90)
    g = ImageOps.colorize(ImageOps.grayscale(ImageOps.mirror(p)), (0, 0, 0), (120, 128, 138))
    ImageEnhance.Brightness(g).enhance(.55).save(ASSETS / "breach/parlour_grey.jpg", quality=90)


def plain():
    p = Image.open(OUT / "plain.png").convert("RGB"); w, h = p.size
    W, H, up = 1536, 1280, 0.40                      # up: Beyond.HORIZON
    x0, x1, hz, y1 = int(.006 * w), int(.495 * w), int(.605 * h), int(.955 * h)
    out = Image.new("RGB", (W, H)); cut = round(H * (1 - up))
    out.paste(p.crop((x0, int(.006 * h), x1, hz)).resize((W, cut), Image.LANCZOS), (0, 0))
    out.paste(p.crop((x0, hz, x1, y1)).resize((W, H - cut), Image.LANCZOS), (0, cut))
    a = np.asarray(out).astype(np.float32) / 255
    g = a.mean(-1, keepdims=True); a = (g + (a - g) * .72) * .92
    # Grain, so that the dark sky does not fall into bands.
    a += np.random.default_rng(3).normal(0, .010, a.shape[:2])[..., None]
    Image.fromarray((a.clip(0, 1) * 255).astype(np.uint8)).save(ASSETS / "breach/plain.jpg", quality=92)
    s = a[int(.90 * H):].mean((0, 1)); lin = np.where(s <= .04045, s / 12.92, ((s + .055) / 1.055) ** 2.4)
    print("plain", (W, H), "EARTH (linear) %.4ff, %.4ff, %.4ff" % tuple(lin))


def dog():
    rgb, a = key(Image.open(OUT / "inugami.png").convert("RGB"))
    H, W = a.shape; v, u = np.mgrid[0:H, 0:W] / np.array([H, W])[:, None, None]
    grey = rgb.mean(-1, keepdims=True)
    red = step(rgb[..., 0] - 1.35 * np.maximum(rgb[..., 1], rgb[..., 2]), 0, .05) * ((v > .42) | (v < .30))
    rgb = rgb * (1 - red[..., None]) + grey * .8 * red[..., None]
    chin = .712 - 1.6 * (u - .515) ** 2
    a = a * (1 - step(v, chin - .02, chin + .03))     # no neck
    g2 = rgb.mean(-1, keepdims=True); rgb = g2 + (rgb - g2) * .72
    # The smoke between the ears goes as well: above the skull, and clear of the ears' inner edges.
    skull = .208 + .5 * (u - .51) ** 2
    gap = (u > .20 + 2.3 * (v - .1)) & (u < .79 - 2.1 * (v - .1)) & (v < .215)
    a = a * np.where(gap, step(v, skull - .012, skull + .004), 1)
    ys, xs = np.where(a > .3); y0, y1, x0, x1 = ys.min(), ys.max() + 1, xs.min(), xs.max() + 1
    solid = (a > .9).astype(np.float32)
    blur = lambda q: np.asarray(Image.fromarray((np.clip(q, 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(8))).astype(np.float32) / 255
    fill = blur(rgb * solid[..., None]) / np.maximum(blur(solid), .02)[..., None]
    c = np.where(a[..., None] > .9, rgb, np.clip(fill, 0, 1))
    im = Image.fromarray((np.dstack([c, a]) * 255).clip(0, 255).astype(np.uint8)).crop((x0, y0, x1, y1))
    im = im.resize((round(im.width * 1024 / im.height), 1024), Image.LANCZOS)
    (ASSETS / "inugami").mkdir(exist_ok=True); im.save(ASSETS / "inugami/head.png")
    h = y1 - y0
    print("dog", im.size, "ASPECT %.3f" % (im.width / im.height), "EYES", [("%.3f" % ((ex * W - (x0 + x1) / 2) / h), "%.3f" % (((y0 + y1) / 2 - ey * H) / h)) for ex, ey in ((.387, .343), (.627, .340))])


def boards():
    """The sides of the holes in fifth playthrough: old boards, lit at the mouth (the top) and dark within a metre. No picture needed."""
    r = np.random.default_rng(8); W, H, n = 1024, 512, 20
    v, u = np.mgrid[0:H, 0:W] / np.array([H, W])[:, None, None]
    k = (u * n).astype(int); x = u * n - k
    tone = r.uniform(.55, 1., n)[k]; hue = r.uniform(-.03, .03, n)[k]
    g = np.asarray(Image.fromarray((r.random((9, W // 3)) * 255).astype(np.uint8)).resize((W, H), Image.BICUBIC)).astype(np.float32) / 255
    wood = tone * (.62 + .55 * g) * step(np.minimum(x, 1 - x), .015, .07) * (.75 + .25 * step(np.abs(((v * 3 + r.random(n)[k]) % 1) - .5), 0, .012))
    c = wood[..., None] * np.dstack([.50 + hue, .37 + .5 * hue, .25 - hue]) * ((1 - v) ** 2.1)[..., None]
    c += r.normal(0, .006, (H, W))[..., None]
    Image.fromarray((c.clip(0, 1) * 255).astype(np.uint8)).save(ASSETS / "breach/boards.jpg", quality=92)


if __name__ == "__main__":
    for n in sys.argv[1:] or ("parlour", "plain", "dog", "boards"):
        globals()[n]()
