"""Koko's fifth look, k5, made from k4: her eyes gone red with slit pupils, and fangs in every mouth.

    python tools/art/fangs.py      reads assets/koko/k4, writes assets/koko/k5 and shots/k5.png; layout.json also gets
                                   "glow": the middle of each eye in body heights, for the light over them
"""
import json
import shutil
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as nd
ROOT = Path(__file__).resolve().parents[2]
SRC, OUT = ROOT / "app/src/main/assets/koko/k4", ROOT / "app/src/main/assets/koko/k5"
OUT.mkdir(parents=True, exist_ok=True)
lay = json.loads((SRC / "layout.json").read_text())
shutil.copy(SRC / "body.png", OUT / "body.png")
for n in ("blink", "joy"):
    shutil.copy(SRC / f"eyes_{n}.png", OUT / f"eyes_{n}.png")
K = 6
glow = []
for n in ("open", "stern"):
    im = Image.open(SRC / f"eyes_{n}.png").convert("RGBA")
    a = np.asarray(im).astype(np.float32)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    iris = (r - b > 62) & (r > 90) & (g < r * 0.80)
    iris = nd.binary_opening(iris, iterations=1)
    lab, c = nd.label(nd.binary_closing(iris, iterations=2))
    big = np.argsort(nd.sum(iris, lab, range(1, c + 1)))[-2:] + 1
    big = im.resize((im.width * K, im.height * K), Image.LANCZOS) if False else big
    out = a.copy()
    boxes = []
    for q in sorted(big, key=lambda q: nd.center_of_mass(lab == q)[1]):
        m = nd.binary_fill_holes(lab == q)
        ys, xs = np.where(m)
        boxes.append((xs.min(), ys.min(), xs.max() + 1, ys.max() + 1))
        soft = nd.gaussian_filter(nd.binary_dilation(m, iterations=1).astype(np.float32), 0.6)[..., None]
        light = (a[..., :3].max(2) / 255)[..., None]
        t = ((np.arange(a.shape[0]) - ys.min()) / (ys.max() - ys.min())).clip(0, 1)[:, None, None]
        # Dark above, burning below, as her own eyes are drawn.
        red = np.concatenate([np.clip(light * 1.15 + 0.30 * t, 0, 1), 0.02 + 0.22 * t ** 2 * light, 0.03 + 0.04 * t * light], 2) * 255
        dark = light < 0.22
        out[..., :3] = np.where(dark, out[..., :3], out[..., :3] * (1 - soft) + red * soft)
    p = Image.fromarray(out.clip(0, 255).astype(np.uint8)).resize((im.width * K, im.height * K), Image.LANCZOS)
    d = ImageDraw.Draw(p)
    for x0, y0, x1, y1 in boxes:
        cx, cy, hh, ww = (x0 + x1) / 2 * K, (y0 + y1) / 2 * K, (y1 - y0) * 0.36 * K, (x1 - x0) * 0.085 * K
        d.polygon([(cx, cy - hh), (cx + ww, cy), (cx, cy + hh), (cx - ww, cy)], fill=(12, 0, 2, 255))
        if n == "open":
            glow.append([round(lay["eyes"][0] + ((x0 + x1) / 2 / im.width - 0.5) * lay["eyes"][2], 5), round(lay["eyes"][1] - ((y0 + y1) / 2 / im.height - 0.5) * lay["eyes"][3], 5)])
    p.resize(im.size, Image.LANCZOS).save(OUT / f"eyes_{n}.png")
    print(n, boxes)


def fang(d, x, y, w, l, lean=0):
    pts = [(x - w / 2, y), (x - w * 0.36 + lean * 0.4, y + l * 0.55), (x + lean, y + l), (x + w * 0.36 + lean * 0.4, y + l * 0.55), (x + w / 2, y)]
    d.polygon(pts, fill=(250, 244, 230, 255))
    d.line(pts, fill=(20, 6, 8, 255), width=round(0.75 * K), joint="curve")


# Places read off the k4 patches (92 x 52): the line of the closed lips, the upper edge of each open mouth.
MOUTHS = {"closed": [(30.5, 24.0, 6, 9.5, 0.5), (57.0, 24.0, 6, 9.5, -0.5)], "small": [(34.5, 15.5, 6.5, 12, 0.5), (49.5, 15.5, 6.5, 12, -0.5)],
          "open": [(19.5, 8.5, 9, 17, 1.5), (68.5, 8.5, 9, 17, -1.5)]}
for n, fs in MOUTHS.items():
    im = Image.open(SRC / f"mouth_{n}.png").convert("RGBA")
    p = im.resize((im.width * K, im.height * K), Image.LANCZOS)
    d = ImageDraw.Draw(p)
    if n == "closed":
        # The smile is drawn longer, up past where a smile should end.
        d.line([(20 * K + i * K, (24.6 - 7.5 * ((i - 24) / 24) ** 2 + 1.2) * K) for i in range(49)], fill=(34, 10, 12, 255), width=round(1.5 * K), joint="curve")
    for f in fs:
        fang(d, *[v * K for v in f])
    p.resize(im.size, Image.LANCZOS).save(OUT / f"mouth_{n}.png")
lay["glow"] = glow
(OUT / "layout.json").write_text(json.dumps(lay))

H = 1024
sheet = Image.new("RGB", (3 * 620, 620), (60, 48, 40))
for i, (eyes, mouth) in enumerate((("open", "closed"), ("stern", "small"), ("open", "open"))):
    c = Image.open(OUT / "body.png").convert("RGBA")
    W = c.width
    for part, which in (("eyes", eyes), ("mouth", mouth)):
        x, y, pw, ph = lay[part]
        p = Image.open(OUT / f"{part}_{which}.png").resize((round(pw * H), round(ph * H)))
        l = Image.new("RGBA", c.size)
        l.paste(p, (round(W / 2 + x * H - p.width / 2), round(H / 2 - y * H - p.height / 2)))
        c = Image.alpha_composite(c, l)
    q = c.crop((W // 2 - 190, 60, W // 2 + 190, 440)).resize((620, 620))
    sheet.paste(q, (i * 620, 0), q)
sheet.save(ROOT / "shots/k5.png")
print(lay)
