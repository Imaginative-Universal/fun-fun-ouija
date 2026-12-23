"""Koko's mouths for her last looks, small ones: the open mouth the picture model drew, made smaller on the plain skin about it.

    python tools/art/meek.py h1 h2 h3      media/koko/<h>/wide.png -> open.png, small.png, for tools/art/faces.py
"""
import json
import sys
from pathlib import Path

import cv2
import numpy as np

for h in sys.argv[1:]:
    d = Path(__file__).resolve().parents[2] / "media/koko" / h
    x0, y0, x1, y1 = json.loads((d / "boxes.json").read_text())["mouth"]
    ref = cv2.imread(str(d / "ref.png")); wide = cv2.resize(cv2.imread(str(d / "wide.png")), (ref.shape[1], ref.shape[0])).astype(np.float32)
    p = wide[y0:y1, x0:x1]; skin = np.median(p[:4].reshape(-1, 3), 0)
    inked = np.abs(p - skin).max(2) > 60; inked[:, :12] = inked[:, -12:] = False
    ys, xs = np.where(inked); cx, cy = xs.mean(), ys.min() + 6
    p = p.copy(); p[:, np.abs(np.arange(x1 - x0) - cx) > 34] = skin
    for name, kx, ky in (("open", 0.70, 0.62), ("small", 0.48, 0.36)):
        m = np.float32([[kx, 0, cx * (1 - kx)], [0, ky, cy * (1 - ky)]])
        q = cv2.warpAffine(p, m, (x1 - x0, y1 - y0), flags=cv2.INTER_AREA, borderMode=cv2.BORDER_CONSTANT, borderValue=tuple(map(float, skin)))
        # Only the mouth: what lies about it keeps the skin of the drawing.
        a = np.clip((np.abs(q - skin).max(2) - 12) / 30, 0, 1); a[:3] = a[-3:] = 0; a[:, np.abs(np.arange(x1 - x0) - cx) > 26] = 0; a = a[..., None]
        base = ref[y0:y1, x0:x1].astype(np.float32); line = (np.abs(base - skin).max(2) > 28) & (np.abs(np.arange(x1 - x0) - cx) < 26); bare = np.where(line[..., None], skin, base); bare[:4], bare[-4:] = base[:4], base[-4:]
        out = ref.copy(); out[y0:y1, x0:x1] = np.clip(bare * (1 - a) + q * a, 0, 255).astype(np.uint8); cv2.imwrite(str(d / f"{name}.png"), out)
