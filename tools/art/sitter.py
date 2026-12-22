"""What sits under the far rafters in the attic: one picture (media/gen/sitter_c0.png), nearly black, and its head three ways.

    python tools/art/sitter.py      -> app/src/main/assets/ghost/sitter1..3.png + atlas.json
"""
import json, sys
from pathlib import Path
import cv2, numpy as np
from PIL import Image
sys.path.insert(0, str(Path(__file__).parent))
from atlas import matte
ROOT = Path(__file__).resolve().parents[2]
im = Image.open(ROOT / "media/gen/sitter_c0.png").convert("RGB")
a = np.asarray(im).astype(np.float32) / 255
h, w = a.shape[:2]; s = w / 614
y, x = (np.mgrid[0:h, 0:w] / s).astype(np.float32)
soft = lambda v: np.clip(v, 0, 1) ** 2 * (3 - 2 * np.clip(v, 0, 1))
# The ground runs from green to sea green: against red alone it is one colour.
share = (a[..., 1] - a[..., 0]) / np.maximum(a[..., 1], .05) * soft((a[..., 1] - .10) / .08)
body = matte(im) * (1 - soft((share - .22) / .2))
# Off with what the model misunderstood: a stalk on the crown, and ears.
body[(y < 108) & (x > 240) & (x < 345)] = 0
body[(y < 222) & (y > 105) & (((x - 289) / 50) ** 2 + ((y - 165) / 61) ** 2 > 1.0)] = 0
# The face is only black, and has no holes in it.
body = np.maximum(body, soft((1 - np.hypot((x - 289) / 47, (y - 165) / 58)) / .12))
# The dust round its feet goes too.
body *= 1 - soft((y - 728) / 10)
body[(y > 668) & ((x < 175) | (x > 415))] = 0
g = (a @ np.array([.4, .4, .2], np.float32))[..., None]
c = (a * .25 + g * .75) * np.array([1.0, .93, .84], np.float32)
# Only the hands, the shins and the crown have any light on them; what it wears cannot be made out.
lit = .10 + .62 * soft((y - 440) / 200) * (1 - soft((np.abs(x - 307) - 150) / 60) * .55)
lit += .45 * np.exp(-(((x - 289) / 46) ** 2 + ((y - 118) / 22) ** 2))
torso = soft((130 - np.abs(x - 303)) / 40) * soft((y - 215) / 20) * soft((560 - y) / 90)
c = np.clip(c * (lit * (1 - .5 * torso))[..., None], 0, 1)
# A little of the night along the upper edges, so that there is an outline.
b = cv2.GaussianBlur(body, (0, 0), 1.2 * s); up = np.clip(b - np.roll(b, int(5 * s), 0), 0, 1) * body
c += (up * .20 * (1 - soft((y - 330) / 160)))[..., None] * np.array([.75, .88, 1.0], np.float32)

head = soft((228 - y) / 22) * soft((92 - np.abs(x - 289)) / 20)
def turned(deg, tall, dx, dy):
    """The head on its own, [deg] over to one side, [tall] times as high, from the neck."""
    m = cv2.getRotationMatrix2D((289 * s, 222 * s), deg, 1.0)
    st = np.array([[1, 0, 0], [0, tall, 222 * s * (1 - tall)], [0, 0, 1]]); m = (np.vstack([m, [0, 0, 1]]) @ st)[:2]; m[0, 2] += dx * s; m[1, 2] += dy * s
    q = [cv2.warpAffine(v, m, (w, h), flags=cv2.INTER_CUBIC) for v in (c * (body * head)[..., None], body * head)]
    rest = body * (1 - head * soft((222 - y) / 16)); col = c * rest[..., None] * (1 - q[1][..., None]) + q[0]; al = np.clip(rest * (1 - q[1]) + q[1], 0, 1)
    return col, al
OUT = ROOT / "app/src/main/assets/ghost"; info = json.loads((OUT / "atlas.json").read_text())
for n, p in enumerate(((0, 1.30, 0, 10), (-19, 1.34, 4, 4), (-52, 1.40, 14, -4)), 1):
    col, al = turned(*p)
    # A neck, too long, in the dark between.
    neck = soft((26 - np.abs(x - 290 - p[2] * soft((230 - y) / 60))) / 8) * soft((y - 178) / 14) * soft((262 - y) / 14)
    al = np.maximum(al, neck); col = np.where(al[..., None] > .02, col / np.maximum(al, .02)[..., None], 0)
    out = Image.fromarray((np.clip(np.dstack([col, al]), 0, 1) * 255 + .5).astype(np.uint8)).crop([int(v * s) for v in (62, 40, 552, 746)])
    out = out.resize((round(1280 * out.width / out.height), 1280), Image.LANCZOS); out.save(OUT / f"sitter{n}.png")
    info[f"sitter{n}"] = {"cols": 1, "rows": 1, "aspect": round(out.width / out.height, 4)}
(OUT / "atlas.json").write_text(json.dumps(info))
