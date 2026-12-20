"""Cuts a figure off its plain green ground: alpha from the distance to the ground's colour, green spill taken out of the
edge, colour bled outward under the transparent part (so a filtered texture shows no green fringe).

    python tools/art/cutout.py <in.png> <out.png> [height px, default 1024]
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image

src, out = sys.argv[1], sys.argv[2]
height = int(sys.argv[3]) if len(sys.argv) > 3 else 1024

a = np.asarray(Image.open(src).convert("RGB")).astype(np.float32) / 255
edge = np.concatenate([a[:8].reshape(-1, 3), a[:, :8].reshape(-1, 3), a[:, -8:].reshape(-1, 3)])
ground = np.median(edge, axis=0)
if not (ground[1] > ground[0] + 0.15 and ground[1] > ground[2] + 0.15):
    sys.exit(f"the ground is not green: {ground}")
# How green a pixel is for its brightness, against the ground's own share: a shadow on the ground keeps the share, so it goes too.
share = (a[..., 1] - np.maximum(a[..., 0], a[..., 2])) / np.maximum(a[..., 1], 0.05)
alpha = 1 - np.clip(share / ((ground[1] - max(ground[0], ground[2])) / ground[1]), 0, 1)
alpha = np.clip((alpha - 0.12) / 0.76, 0, 1)
rgb = a.copy()
rgb[..., 1] = np.minimum(rgb[..., 1], np.maximum(rgb[..., 0], rgb[..., 2]) + 0.02)

# Bleed the figure's colour outward.
solid = (alpha > 0.95).astype(np.float32)
col, w = rgb * solid[..., None], solid
for r in (3, 9, 27):
    def blur(x):
        for ax in (0, 1):
            c = np.cumsum(np.pad(x, [(r + 1, r) if k == ax else (0, 0) for k in (0, 1)]), axis=ax, dtype=np.float64)
            n, hi, lo = x.shape[ax], [slice(None)] * 2, [slice(None)] * 2
            hi[ax], lo[ax] = slice(2 * r + 1, 2 * r + 1 + n), slice(0, n)
            x = (c[tuple(hi)] - c[tuple(lo)]) / (2 * r + 1)
        return x
    bw = blur(w)
    bc = np.stack([blur(col[..., i]) for i in range(3)], -1) / np.maximum(bw, 1e-5)[..., None]
    new = (w < 0.5) & (bw > 1e-4)
    col[new], w[new] = bc[new], 1
rgb = np.where((alpha > 0.95)[..., None], rgb, np.where((w > 0.5)[..., None], col, 1))

ys, xs = np.where(alpha > 0.1)
m = 12
box = (max(xs.min() - m, 0), max(ys.min() - m, 0), min(xs.max() + m, a.shape[1]), min(ys.max() + m, a.shape[0]))
im = Image.fromarray((np.dstack([rgb, alpha]) * 255 + 0.5).astype(np.uint8)).crop(box)
im = im.resize((round(im.width * height / im.height), height), Image.LANCZOS)
im.save(out)
# The crop, in the source's pixels, for faces.py.
Path(out).with_suffix('.box.json').write_text(json.dumps([int(v) for v in box]))
print(out, im.size, f"ground {ground.round(2)} opaque {np.mean(alpha > 0.95):.2f}")
