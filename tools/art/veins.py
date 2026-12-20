"""The ink under the player's skin: veins grown by space colonisation over an unrolled hand, from the first fingertip in.

The picture: u 0..0.2 is the thumb, then index, middle, ring and little finger, a fifth each; v 0 is the wrist, 0.5 the
knuckles, 1 the tips (v up). R the ink, G how far along the vein it lies (0 at the fingertip it starts from), B the bruise.
    python tools/art/veins.py      writes app/src/main/assets/spell/veins.png
"""
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw, ImageFilter
ROOT = Path(__file__).resolve().parents[2]
rnd = np.random.default_rng(12)
N, S = 768, 3


def inside(p):
    u, v = p[..., 0], p[..., 1]
    k = np.floor(u * 5)
    f = np.abs(u * 5 - k - 0.5)
    finger = (v > 0.5) & (f < 0.40) & (v < 0.985)
    thumb = (u < 0.2) & (v > 0.33) & (f < 0.40) & (v < 0.985)
    palm = (v <= 0.52) & (u > 0.02 + 0.14 * (v < 0.33)) & (u < 0.985) & (v > 0.01)
    return finger | thumb | palm


pts = rnd.random((9000, 2))
pts = pts[inside(pts)]
nodes = [np.array([0.3, 0.97])]
parent, dist = [-1], [0.0]
STEP, REACH, KILL = 0.0075, 0.16, 0.013
alive = pts.copy()
for _ in range(900):
    P = np.array(nodes)
    d = np.linalg.norm(alive[:, None] - P[None], axis=2)
    near = d.argmin(1)
    nd = d[np.arange(len(alive)), near]
    pull = nd < REACH
    if not pull.any():
        break
    grown = 0
    for i in np.unique(near[pull]):
        w = alive[(near == i) & pull] - P[i]
        w /= np.linalg.norm(w, axis=1, keepdims=True)
        dir_ = w.mean(0) + rnd.normal(0, 0.28, 2)
        q = P[i] + STEP * dir_ / (np.linalg.norm(dir_) + 1e-6)
        if not inside(q) or np.min(np.linalg.norm(P - q, axis=1)) < STEP * 0.45:
            continue
        nodes.append(q); parent.append(int(i)); dist.append(dist[i] + STEP); grown += 1
    P = np.array(nodes)
    alive = alive[np.min(np.linalg.norm(alive[:, None] - P[None], axis=2), axis=1) > KILL]
    if not grown or not len(alive):
        break
# Thickness from what each branch carries.
load = np.ones(len(nodes))
for i in range(len(nodes) - 1, 0, -1):
    load[parent[i]] += load[i]
D = np.array(dist) / max(dist)
W = N * S
ink = Image.new("L", (W, W)); di = ImageDraw.Draw(ink)
far = Image.new("L", (W, W)); df = ImageDraw.Draw(far)
thick = Image.new("L", (W, W)); dt = ImageDraw.Draw(thick)
for i in np.argsort(load):
    if parent[i] < 0:
        continue
    a, b = nodes[parent[i]], nodes[i]
    r = min(0.6 + 0.17 * load[i] ** 0.52, 4.2) * S
    q = [(a[0] * W, (1 - a[1]) * W), (b[0] * W, (1 - b[1]) * W)]
    di.line(q, fill=255, width=max(1, round(r)))
    dt.line(q, fill=255, width=max(1, round(r * 4.5)))
    for c in q:
        di.ellipse([c[0] - r / 2, c[1] - r / 2, c[0] + r / 2, c[1] + r / 2], fill=255)
# How far along: each pixel takes it from the nearest vein.
P = np.array(nodes)
yy, xx = np.mgrid[0:192, 0:192]
grid = np.stack([(xx + 0.5) / 192, 1 - (yy + 0.5) / 192], -1).reshape(-1, 2)
G = np.concatenate([D[np.linalg.norm(g[:, None] - P[None], axis=2).argmin(1)] for g in np.array_split(grid, 64)]).reshape(192, 192)
G = Image.fromarray((G * 255).astype(np.uint8)).resize((N, N), Image.BILINEAR)
R = ink.resize((N, N), Image.LANCZOS)
B = thick.resize((N, N), Image.LANCZOS).filter(ImageFilter.GaussianBlur(7))
out = ROOT / "app/src/main/assets/spell"
out.mkdir(parents=True, exist_ok=True)
Image.merge("RGB", (R, G, B)).save(out / "veins.png")
Image.merge("RGB", (R, G, B)).save(ROOT / "shots/veins.png")
print(len(nodes), "nodes")
