"""Draws the Ouija board's face (app/src/main/assets/board/board.jpg) and the planchette's (planchette.png).

Every glyph's place is read from core/.../Board.kt's numbers, repeated in PLACES below and checked against the Kotlin
source, so the printing and the planchette's stops cannot drift apart.

    python tools/art/board.py
"""
import math
import re
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/board"
SRC = (ROOT / "core/src/main/kotlin/com/jamesashley/ouija/core/Board.kt").read_text(encoding="utf-8")


def need(pattern):
    m = re.search(pattern, SRC)
    if not m:
        sys.exit(f"Board.kt has changed, update board.py: {pattern}")
    return [float(g) for g in m.groups()]


N = r"(-?[\d.]+)f"
W, = need(rf"const val W = {N}")
H, = need(rf"const val H = {N}")
P = {}
for row in ("ABCDEFGHIJKLM", "NOPQRSTUVWXYZ"):
    y, rise = need(rf'arc\("{row}", {N}, {N}\)')
    for i, c in enumerate(row):
        t = (i - 6) / 6
        P[c] = (t * 0.222, y + rise * (1 - t * t))
need(r"P2\(t \* (0\.222)f")
step, dy = need(rf"\(i - 4\.5f\) \* {N}, {N}\)")
for i, c in enumerate("1234567890"):
    P[c] = ((i - 4.5) * step, dy)
for name in ("YES", "NO", "GOODBYE"):
    P[name] = tuple(need(rf"put\({name}, P2\({N}, {N}\)\)"))

PX = 2048 / W
SS = 2  # drawn at twice the size
S = PX * SS
w, h = round(W * S), round(H * S)
rng = np.random.default_rng(7)


def xy(p):
    return (p[0] + W / 2) * S, (H / 2 - p[1]) * S


def noise(cells_x, cells_y):
    g = rng.random((cells_y, cells_x)).astype(np.float32)
    return np.asarray(Image.fromarray(g).resize((w, h), Image.BICUBIC))


# Old varnished maple: long grain, slow colour drift, wear toward the middle, dark edges.
grain = noise(6, 420) * 0.55 + noise(14, 900) * 0.3 + noise(5, 9) * 0.5
grain = (grain - grain.mean()) / grain.std()
yy, xx = np.mgrid[0:h, 0:w].astype(np.float32)
u, v = (xx / w - 0.5) * 2, (yy / h - 0.5) * 2
edge = np.clip((np.maximum(np.abs(u) ** 6, np.abs(v) ** 6) + (u * u + v * v) * 0.22), 0, 1)
lum = 1 + grain * 0.055 - edge * 0.55
base = np.array([196, 146, 88], np.float32)
wood = np.clip(base * lum[..., None] * np.array([1, 0.99 - 0.0, 0.97]), 0, 255)
img = Image.fromarray(wood.astype(np.uint8))

FONTS = Path("C:/Windows/Fonts")


def font(size, *names):
    for n in names:
        if (FONTS / n).exists():
            return ImageFont.truetype(str(FONTS / n), round(size * S))
    sys.exit(f"none of {names} found")


ink = Image.new("L", (w, h), 0)
d = ImageDraw.Draw(ink)
SERIF = ("GOUDYSTO.TTF", "ROCKB.TTF", "georgiab.ttf")
BODY = ("ROCKB.TTF", "georgiab.ttf")
for g, p in P.items():
    size = 0.030 if len(g) == 1 and g.isalpha() else 0.024 if len(g) == 1 else 0.027
    ang = -math.degrees(math.atan(2 * 0.05 / 0.222 * (p[0] / 0.222))) if g.isalpha() and len(g) == 1 else 0
    f = font(size, *BODY)
    tile = Image.new("L", (round(0.2 * S), round(0.06 * S)), 0)
    ImageDraw.Draw(tile).text((tile.width / 2, tile.height / 2), g, font=f, fill=255, anchor="mm")
    tile = tile.rotate(ang, Image.BICUBIC)
    x, y = xy(p)
    ink.paste(255, (round(x - tile.width / 2), round(y - tile.height / 2)), tile)


def line(points, width):
    d.line([xy(p) for p in points], fill=255, width=max(1, round(width * S)), joint="curve")


def circle(p, r, width=None, fill=False):
    x, y = xy(p)
    box = [x - r * S, y - r * S, x + r * S, y + r * S]
    d.ellipse(box, fill=255 if fill else None, outline=255, width=max(1, round((width or 0.001) * S)))


# A double border with corner stars.
for m, t in ((0.010, 0.0016), (0.014, 0.0006)):
    a, b = W / 2 - m, H / 2 - m
    line([(-a, -b), (a, -b), (a, b), (-a, b), (-a, -b)], t)


def star(p, r, n=5, width=0.0011, turn=math.pi / 2, skip=2):
    pts = [(p[0] + r * math.cos(turn + 2 * math.pi * k * skip / n), p[1] + r * math.sin(turn + 2 * math.pi * k * skip / n)) for k in range(n + 1)]
    line(pts, width)


for sx in (-1, 1):
    star((sx * (W / 2 - 0.035), -H / 2 + 0.035), 0.013)
    circle((sx * (W / 2 - 0.035), -H / 2 + 0.035), 0.016)

# The sun beside YES, the moon beside NO; between them a small torii, the gate the spirit comes by.
s = (-0.205, 0.118)
circle(s, 0.0065, fill=True)
for k in range(12):
    a = 2 * math.pi * k / 12
    line([(s[0] + 0.009 * math.cos(a), s[1] + 0.009 * math.sin(a)), (s[0] + 0.0135 * math.cos(a), s[1] + 0.0135 * math.sin(a))], 0.0011)
m = (0.205, 0.118)
circle(m, 0.0095, fill=True)
x, y = xy((m[0] + 0.0045, m[1] + 0.002))
d.ellipse([x - 0.0085 * S, y - 0.0085 * S, x + 0.0085 * S, y + 0.0085 * S], fill=0)
t = (0.0, 0.146)
line([(t[0] - 0.024, t[1] + 0.014), (t[0], t[1] + 0.0118), (t[0] + 0.024, t[1] + 0.014)], 0.0036)
line([(t[0] - 0.018, t[1] + 0.004), (t[0] + 0.018, t[1] + 0.004)], 0.002)
for k in (-1, 1):
    line([(t[0] + k * 0.013, t[1] + 0.012), (t[0] + k * 0.0155, t[1] - 0.016)], 0.0028)
for k in (-1, 1):
    line([(k * 0.062, -0.145), (k * 0.19, -0.145)], 0.0009)
    star((k * 0.2, -0.145), 0.007, width=0.0008)

# Printed long ago: the ink is worn through in specks and softened.
worn = noise(700, 480) * 0.6 + noise(60, 40) * 0.4
ink = ImageChops.multiply(ink, Image.fromarray((np.clip((0.82 - worn) * 6, 0.25, 1) * 255).astype(np.uint8)))
ink = ink.filter(ImageFilter.GaussianBlur(0.8))
img.paste(Image.new("RGB", (w, h), (38, 20, 14)), (0, 0), ink)
OUT.mkdir(parents=True, exist_ok=True)
img.resize((w // SS, h // SS), Image.LANCZOS).save(OUT / "board.jpg", quality=92)
print("board", (w // SS, h // SS), len(P), "glyphs")
