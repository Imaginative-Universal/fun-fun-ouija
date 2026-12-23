"""Koko's last looks, h1..h3 (kneeling, hands clasped, hugging her book), once she has been beaten: her fox ears are laid down flat.

    python tools/art/humble.py <h1|h2|h3> <drawn.png>      -> media/koko/<h>/ref.png, for tools/art/faces.py

The drawing (Qwen-Image-Edit on media/koko/k3/ref.png) has the pose and the face right, but no prompt would lay the ears down
without making another girl of her. Here each ear is cut out along the hair in front of it, turned about where its inner edge
meets the hair, put back behind her head, and the sticker's white border is laid round it anew.
"""
import sys
from pathlib import Path

import cv2
import numpy as np

ROOT = Path(__file__).resolve().parents[2]
name, src = sys.argv[1], sys.argv[2]
TURN = {"h1": 47, "h2": 42, "h3": 34}[name]  # degrees: the sorrier, the lower
im = cv2.imread(src).astype(np.float32)
H, W = im.shape[:2]
# The left ear on the first drawing, clockwise from where its inner edge meets the hair, and back along the hair's line.
EAR = np.float32([(393, 181), (330, 122), (285, 93), (262, 88), (246, 100), (243, 150), (250, 200), (262, 238), (255, 246), (266, 262), (279, 274),
                  (295, 264), (313, 238), (330, 218), (343, 207), (366, 193), (380, 186)])
KEY = (300, 90, 580, 260)  # the top of the hair and the ears, to find how far this drawing sits from the first
first = cv2.imread(str(ROOT / "media/koko/h1/drawn.png"))
t = first[90:260, 250:640]
_, _, _, at = cv2.minMaxLoc(cv2.matchTemplate(cv2.imread(src), t, cv2.TM_CCOEFF_NORMED))
dx, dy = at[0] - 250, at[1] - 90
print(name, "sits", dx, dy, "from the first")

b, g, r = im[..., 0], im[..., 1], im[..., 2]
green = (g > r + 18) & (g > b + 18)
cream = (im.min(2) > 205) & (r - b < 48)
# The border: whatever cream can be reached from the green without crossing a line of the drawing.
n, lab = cv2.connectedComponents((green | cream).astype(np.uint8), connectivity=4)
core = lab != lab[0, 0]
core = cv2.morphologyEx(core.astype(np.uint8), cv2.MORPH_OPEN, np.ones((2, 2), np.uint8)) > 0


def poly(p):
    m = np.zeros((H, W), np.uint8); cv2.fillPoly(m, [np.round(p).astype(np.int32)], 1); return m > 0


left = EAR + (dx, dy)
mid = 440.5 + dx  # her middle
right = np.float32([(2 * mid - x, y) for x, y in left])
out = im.copy(); ground = np.median(im[:8].reshape(-1, 3), 0)
ears = []
for p, s in ((left, 1), (right, -1)):
    m = poly(p) & core
    ears.append((m, p, s))
gone = np.zeros((H, W), bool)
for m, _, _ in ears: gone |= m
head = core & ~cv2.dilate(gone.astype(np.uint8), np.ones((2, 2), np.uint8)).astype(bool)
# Slivers of the ear's own line stay behind along the cut: only what is thick enough, and one piece with her, is her.
near = cv2.dilate(gone.astype(np.uint8), np.ones((9, 9), np.uint8)) > 0
thick = cv2.morphologyEx(head.astype(np.uint8), cv2.MORPH_OPEN, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (9, 9))) > 0
head &= ~near | thick
smooth = cv2.GaussianBlur(head.astype(np.float32), (0, 0), 2.2) > 0.5
head = np.where(near, smooth, head)
_, parts, st, _ = cv2.connectedComponentsWithStats(head.astype(np.uint8)); head = parts == 1 + np.argmax(st[1:, 4])
wide = cv2.dilate(gone.astype(np.uint8), cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (55, 55))) > 0
out[wide & ~head] = ground
new = head.astype(np.uint8); layers = []
for m, p, s in ears:
    px, py = p[0]; M = cv2.getRotationMatrix2D((float(px), float(py)), s * TURN, 1.0); M[:, 2] += (0, 4)
    a = cv2.GaussianBlur(m.astype(np.float32), (3, 3), 0)
    full = im.copy(); full[~m] = 0
    k = cv2.warpAffine(m.astype(np.float32), M, (W, H), flags=cv2.INTER_CUBIC); c = cv2.warpAffine(full, M, (W, H), flags=cv2.INTER_CUBIC)
    c = c / np.maximum(k, 0.05)[..., None]; k = np.clip(k, 0, 1); layers.append((c, k)); new |= (k > 0.5).astype(np.uint8)
border = cv2.dilate(new, cv2.getStructuringElement(cv2.MORPH_ELLIPSE, (41, 41))).astype(np.float32)
border = cv2.GaussianBlur(border, (5, 5), 0); border[int(330 + dy):] = 0
paper = np.float32((232, 252, 253))
here = ~core | gone
k = (border * here)[..., None]; out = out * (1 - k) + paper * k
out[(border > 0.5) & near & ~head] = paper
for c, a in layers:
    a = (a * ~head)[..., None]; out = out * (1 - a) + c * a
soft = cv2.GaussianBlur(head.astype(np.float32), (3, 3), 0)[..., None] * head[..., None]
out = np.where(head[..., None], im * np.maximum(soft, 0.5) + out * 0 + im * (1 - np.maximum(soft, 0.5)), out)
# The cut took the ink off the edge of her hair and of the bows: it is drawn again, brown on the one and black on the other.
Q = 4; ink = np.zeros((H * Q, W * Q), np.uint8); dark = ink.copy()
edge, _ = cv2.findContours(head.astype(np.uint8), cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_NONE)
c = max(edge, key=len)[:, 0].astype(np.float32); m = len(c)
c = sum(np.roll(c, j, 0) for j in range(-3, 4)) / 7
red = (r > 1.9 * g) & head; red[:int(205 + dy)] = False
red = cv2.dilate(red.astype(np.uint8), np.ones((9, 9), np.uint8)) > 0
touch = cv2.dilate(gone.astype(np.uint8), np.ones((7, 7), np.uint8)) > 0
for i in range(m):
    x, y = c[i]; u, v = c[(i + 1) % m]
    if touch[int(y), int(x)]: cv2.line(dark if red[int(y), int(x)] else ink, (int(x * Q + 2), int(y * Q + 2)), (int(u * Q + 2), int(v * Q + 2)), 255, 17 if red[int(y), int(x)] else 14, cv2.LINE_AA)
for a, colour in ((ink, (78, 84, 150)), (dark, (12, 8, 16))):
    a = cv2.resize(a, (W, H), interpolation=cv2.INTER_AREA).astype(np.float32)[..., None] / 255; out = out * (1 - a) + np.float32(colour) * a
# Black ink with a breath of green in it would be cut out with the ground.
own = head | (core & ~gone); out[..., 1] = np.where(own, np.minimum(out[..., 1], np.maximum(out[..., 0], out[..., 2])), out[..., 1])
(ROOT / f"media/koko/{name}").mkdir(parents=True, exist_ok=True)
cv2.imwrite(str(ROOT / f"media/koko/{name}/ref.png"), np.clip(out, 0, 255).astype(np.uint8))
