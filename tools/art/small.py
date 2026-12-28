"""The small one of lesson 7 (spell/Ritual.kt): soot.png as it comes, soot_wrong.png once it has been looked away from.
cutout.py takes the green out by colour alone, and there it also thinned what is dark or greenish inside the body: rings
round the eyes, the lower eyes, the hair. The seal's fire showed through. Here whatever the body encloses is solid.

    python tools/art/small.py       reads media/gen/soot.png, soot_wrong.png; writes assets/unseen
"""
from pathlib import Path
import numpy as np
from PIL import Image
from scipy import ndimage as nd
ROOT = Path(__file__).resolve().parents[2]
for name, height in (("soot", 384), ("soot_wrong", 512)):
    a = np.asarray(Image.open(ROOT / f"media/gen/{name}.png").convert("RGB")).astype(np.float32) / 255
    g = np.median(np.concatenate([a[:8].reshape(-1, 3), a[:, :8].reshape(-1, 3), a[:, -8:].reshape(-1, 3)]), 0)
    # How much of the ground is in a pixel, by its light: the figure is dark along its whole outline.
    lum = a @ np.array([0.3, 0.6, 0.1], np.float32); gl = float(g @ np.array([0.3, 0.6, 0.1]))
    green = (a[..., 1] - np.maximum(a[..., 0], a[..., 2])) / np.maximum(a[..., 1], 0.05); gg = (g[1] - max(g[0], g[2])) / g[1]
    alpha = np.clip((1 - lum / gl - 0.12) / 0.6, 0, 1)
    # The shadow on the ground is green and dark: it is not the figure.
    alpha = np.where(green > 0.55 * gg, np.where(lum < 0.22, alpha, 0) if name == "soot_wrong" else np.where(lum < 0.3, alpha, 0), np.maximum(alpha, np.clip((0.55 * gg - green) / (0.3 * gg), 0, 1)))
    # The body: closed over the hair's gaps a little, its holes filled, then drawn in so that the outline keeps its own edge.
    solid = nd.binary_opening(alpha > 0.6, iterations=9); label, n = nd.label(solid); size = nd.sum(solid, label, range(1, n + 1))
    body = nd.binary_fill_holes(nd.binary_closing(label == 1 + int(np.argmax(size)), iterations=4)); body = nd.binary_erosion(body, iterations=3)
    alpha = np.maximum(alpha, np.clip(nd.gaussian_filter(body.astype(np.float32), 1.2) * 2 - 0.6, 0, 1)); alpha[body] = 1
    # Only what hangs on the body: no specks of the ground.
    label, n = nd.label(alpha > 0.08); alpha = np.where(nd.binary_dilation(label == label[body][0], iterations=2), alpha, 0)
    rgb = a.copy(); rgb[..., 1] = np.minimum(rgb[..., 1], np.maximum(rgb[..., 0], rgb[..., 2]) + 0.02)
    # Under the see-through part lies the nearest of the figure's own colour, so that no green shows at the edge.
    i = nd.distance_transform_edt(alpha < 0.9, return_distances=False, return_indices=True); rgb = np.where((alpha < 0.9)[..., None], rgb[tuple(i)], rgb)
    ys, xs = np.where(alpha > 0.1); m = 12; box = (xs.min() - m, ys.min() - m, xs.max() + m, ys.max() + m)
    im = Image.fromarray((np.dstack([rgb, alpha]) * 255 + 0.5).astype(np.uint8)).crop(tuple(int(v) for v in box))
    im = im.resize((round(im.width * height / im.height), height), Image.LANCZOS); im.save(ROOT / f"app/src/main/assets/unseen/{name}.png")
    print(name, im.size, "box", box, f"solid {np.mean(alpha > 0.99):.2f}")
