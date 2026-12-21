"""The face at the end of the first playthrough: seen once, very near, for about a second (app guide/AtBack.kt).

    python tools/art/maw.py            media/ghost/maw.png -> app/src/main/assets/props/maw.jpg and maw.relief

The still (Qwen-Image, "a smooth pale hairless waxy face, far too long ... the mouth stretched open") is a frightened
person. What is wrong with it is done here: the mouth drawn out to more than twice its height, the eyes swollen and
blown black. Then the head alone, going off into black, over relief from Depth-Anything V2 (local cache, on the CPU):
a grid of points in metres, +z toward the player, the origin between the eyes. It is only ever shown in the dark, from
in front, so the black that joins it to nothing is not seen.
"""
import struct
from pathlib import Path

import numpy as np
import torch
from PIL import Image
from scipy.ndimage import binary_fill_holes, gaussian_filter, label, map_coordinates
from transformers import AutoImageProcessor, AutoModelForDepthEstimation

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/props/maw"
im = np.asarray(Image.open(ROOT / "media/ghost/maw.png").convert("RGB")).astype(np.float32)
H, W = im.shape[:2]
S = W / 420                                     # places below were read off a sheet 420 wide
CX, LIP, CHIN, EYES = 212 * S, 262 * S, 352 * S, [(160 * S, 168 * S), (264 * S, 168 * S)]
LONG, TALL, DEEP = 2.3, 0.46, 0.20              # how far the mouth is drawn out; metres crown to chin; metres of relief
NX, NY = 96, 144

oh = int(H * 1.32)
yy, xx = np.mgrid[0:oh, 0:W].astype(np.float32)
y0, y1 = LIP + 10 * S, CHIN - 14 * S
rows = np.arange(H + 1, dtype=np.float32)
gain = 1 + (LONG - 1) * np.clip((rows - y0) / (14 * S), 0, 1) * np.clip((y1 - rows) / (14 * S), 0, 1)
out = np.cumsum(gain) - gain[0]
sy = np.repeat(np.interp(yy[:, 0], out, rows)[:, None], W, 1)
sx = xx.copy()
k = np.exp(-((sy - (y0 + y1) / 2) / (40 * S)) ** 2) * np.exp(-((sx - CX) / (75 * S)) ** 2)
sx = CX + (sx - CX) * (1 - 0.16 * k)
for ex, ey in EYES:
    dx, dy = sx - ex, sy - ey
    r, big = np.hypot(dx, dy * 1.05), 40 * S
    f = np.where(r < big, 1 - 0.46 * np.clip(1 - (r / big) ** 2, 0, 1) ** 2, 1)
    sx, sy = ex + dx * f, ey + dy * f
o = np.clip(np.stack([map_coordinates(im[..., c], [sy, sx], order=3, mode="nearest") for c in range(3)], -1), 0, 255)
for ex, ey in EYES:
    m = np.clip((9.5 * S - np.hypot(sx - ex, sy - ey)) / (1.6 * S), 0, 1)[..., None]
    hot = np.clip((o.min(-1, keepdims=True) - 190) / 50, 0, 1)
    o = o * (1 - m) + 3 * m * (1 - hot) + o * m * hot
g = o.mean(-1, keepdims=True)
o = (np.clip(g + (o - g) * 0.72, 0, 255) / 255) ** 1.18 * 255

MODEL = "depth-anything/Depth-Anything-V2-Metric-Outdoor-Large-hf"
proc = AutoImageProcessor.from_pretrained(MODEL, local_files_only=True)
net = AutoModelForDepthEstimation.from_pretrained(MODEL, local_files_only=True)
img = Image.fromarray(o.astype(np.uint8))
with torch.no_grad():
    d = net(**proc(images=img, return_tensors="pt")).predicted_depth
d = torch.nn.functional.interpolate(d[None].float(), size=(oh, W), mode="bicubic")[0, 0].numpy()

chin = float(np.interp(CHIN + 6 * S, rows, out))
eye = float(np.interp(EYES[0][1], rows, out))
crown = 26 * S
face = d[int(eye - 60 * S):int(eye + 60 * S), int(CX - 40 * S):int(CX + 40 * S)]
near, far = np.percentile(face, 2), np.percentile(d[: int(H * 0.3), : int(W * 0.12)], 50)
head = d < near + 0.45 * (far - near)
lab, _ = label(binary_fill_holes(head))
head = lab == lab[int(eye), int(CX)]
print("depth: near %.2f, behind %.2f, head %.0f%% of the picture" % (near, far, 100 * head.mean()))
# Black outside the head, and down the neck.
fade = gaussian_filter(head.astype(np.float32), 5 * S)
fade = np.clip((fade - 0.5) / 0.4, 0, 1) * np.clip(1 - (yy - chin + 4 * S) / (34 * S), 0, 1)
# The ears hang loose once the face is drawn out: off with them.
fade *= np.where(yy > eye + 24 * S, np.clip((106 * S - np.abs(xx - CX)) / (8 * S), 0, 1), 1)
o = o * fade[..., None]

# Relief: 1 at the tip of the nose, 0 at the ears and behind; and the mouth goes back into the head.
z = np.clip((np.percentile(d[head], 97) - d) / (np.percentile(d[head], 97) - np.percentile(d[head], 1)), 0, 1)
z[~head] = 0
z = gaussian_filter(z, 1.6 * S)
sm, st = float(np.interp(LIP + 12 * S, rows, out)), float(np.interp(CHIN - 22 * S, rows, out))
hole = np.clip(1.25 - ((xx - CX) / (34 * S)) ** 2 - ((yy - (sm + st) / 2) / ((st - sm) / 2)) ** 2, 0, 1)
dark = gaussian_filter(np.clip((60 - o.mean(-1)) / 40, 0, 1), 1.5 * S)
z = z - 0.55 * hole * dark

x0, x1 = int(CX - 135 * S), int(CX + 135 * S)
top, end = 0, int(min(oh, chin + 40 * S))
m = TALL / (chin - crown)
pts = np.zeros((NY + 1, NX + 1, 3), np.float32)
for j in range(NY + 1):
    for i in range(NX + 1):
        px = min(W - 1, max(0, x0 + (x1 - x0) * i / NX)); py = min(oh - 1, top + (end - top) * j / NY)
        pts[j, i] = ((px - CX) * m, (eye - py) * m, float(z[int(py), int(px)]) * DEEP - DEEP * 0.6)
OUT.with_suffix(".relief").write_bytes(struct.pack("<ii", NX, NY) + pts.astype("<f4").tobytes())
crop = Image.fromarray(np.clip(o, 0, 255).astype(np.uint8)).crop((x0, top, x1, end))
crop.resize((1024, 1536), Image.LANCZOS).save(OUT.with_suffix(".jpg"), quality=92)
Image.fromarray((np.clip(z, -0.6, 1) * 159 + 96).astype(np.uint8)).crop((x0, top, x1, end)).resize((1024, 1536)).save(ROOT / "shots/maw_depth.png")
print("grid %d x %d, %.2f m wide, %.2f m tall, z %.2f to %.2f" % (NX, NY, (x1 - x0) * m, (end - top) * m, pts[..., 2].min(), pts[..., 2].max()))
