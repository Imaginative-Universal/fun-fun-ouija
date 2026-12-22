"""Buer's two pictures, out of media/gen/buer_face_b0.png (on black) and buer_leg_b0.png (on green).

    python tools/art/buer.py      -> app/src/main/assets/buer/face.png, leg.png

Prompts (ComfyUI image_from_text): a long-dead starved lion's face that is partly an old man's, seed 51; one extremely long
starved leg, seed 61. The leg's width over its height is LEG_ASPECT in acts/Buer.kt.
"""
from pathlib import Path
import cv2, numpy as np
from PIL import Image
ROOT = Path(__file__).resolve().parents[2]
SRC, OUT = ROOT / "media/gen", ROOT / "app/src/main/assets/buer"
load = lambda n: np.asarray(Image.open(SRC / n).convert("RGB")).astype(np.float32) / 255
save = lambda c, a, box, size, n: Image.fromarray((np.dstack([c, a]).clip(0, 1) * 255 + .5).astype(np.uint8)).crop(box).resize(size, Image.LANCZOS).save(OUT / n)
LUMA = np.array([.3, .55, .15], np.float32)

a = load("buer_face_b0.png"); h, w = a.shape[:2]; s = w / 768
y, x = np.mgrid[0:h, 0:w] / s; cx, cy = 392, 345
# No candle and no shoulders: the head and its hair, and black round it that thins out.
r = np.hypot((x - cx) / 300, (y - cy) / np.where(y > cy, 320, 330)); th = np.arctan2(y - cy, x - cx)
soft = lambda v: np.clip(v, 0, 1) ** 2 * (3 - 2 * np.clip(v, 0, 1))
# Not a disc: the black goes in and out like the hair, and past it only the lit strands are left.
ragged = r * (1 + .07 * np.sin(5 * th + 1) + .06 * np.sin(11 * th + 2.2) + .05 * np.sin(23 * th) + .04 * np.sin(41 * th + 1.3))
body = np.maximum(soft((.86 - ragged) / .26), soft((a @ LUMA) * 7 - .25) * soft((1 - r) / .15))
shoulders = np.clip((y - 430) / 90, 0, 1) * np.clip((np.abs(x - cx) - 150) / 70, 0, 1); candle = np.clip((y - 600) / 40, 0, 1)
c = a * (1 - np.maximum(shoulders, candle))[..., None]
c = (c * .45 + (c @ LUMA)[..., None] * .55) * np.array([1, .97, .92])
# The brow is lost: what light there is comes from below.
c = c * (np.clip((y - 90) / 330, 0, 1) * .85 + .15)[..., None] * .95
save(c, body, [int(v * s) for v in (cx - 330, cy - 330, cx + 330, cy + 330)], (768, 768), "face.png")

a = load("buer_leg_b0.png"); h, w = a.shape[:2]
al = 1 - np.clip(((a[..., 1] - np.maximum(a[..., 0], a[..., 2])) / np.maximum(a[..., 1], .05) - .16) / .20, 0, 1)
m = cv2.morphologyEx((al > .4).astype(np.uint8), cv2.MORPH_OPEN, np.ones((3, 3), np.uint8))
n, lab, st, _ = cv2.connectedComponentsWithStats(m)
al *= cv2.dilate((lab == 1 + np.argmax(st[1:, 4])).astype(np.uint8), np.ones((5, 5), np.uint8))
c = a.copy(); c[..., 1] = np.minimum(c[..., 1], (c[..., 0] + c[..., 2]) / 2 * 1.02)
c = (c * .55 + (c @ LUMA)[..., None] * .45) * np.array([1, .96, .92]); c = np.clip(c ** 1.25 * .85, 0, 1)
ys, xs = np.where(al > .3)
c = c * (.15 + .85 * np.clip((np.arange(h) - ys.min()) / (h * .12), 0, 1))[:, None, None]
box = (xs.min() - 4, ys.min() - 4, xs.max() + 4, ys.max() + 4)
save(c, al, box, (round((box[2] - box[0]) * 1024 / (box[3] - box[1])), 1024), "leg.png")
