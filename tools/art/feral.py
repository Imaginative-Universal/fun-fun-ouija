"""Koko as she fights: f1 (wide on her feet, claws out) and f2 (down on one knee, in rags, and no tamer), for the last round.

    python tools/art/feral.py teeth                                  draws the clenched teeth, media/koko/f1, f2/closed.png, from ref.png
    python tools/art/faces.py f1 && python tools/art/faces.py f2     cut the drawings in media/koko/f1, f2 into her parts
    python tools/art/feral.py                                        then this, over what those wrote; shots/feral.png shows it

The drawings (Qwen-Image-Edit on media/koko/k3/ref.png) have the pose and the snarl. Added here, because no prompt would: a mane that
stands on end, red eyes, no blush, shadow round the eyes, and the scorched paper of scorch.py. All but the mane is a function of the
colour and of the place on the paper, so the patches still meet the body. Run it once on fresh parts: it does not know its own work.
"""
import json
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw
from scipy import ndimage as nd

ROOT = Path(__file__).resolve().parents[2]
PAD, K = 150, 3
# grey: how much of the colour is left; burn: how far in it is burnt; bite: how much is burnt away; runs: of ink; mane: spikes and their length
LOOKS = {"f1": dict(grey=0.80, burn=30, bite=5, runs=22, mane=1.0, seed=11), "f2": dict(grey=0.60, burn=62, bite=13, runs=60, mane=0.85, seed=23)}


def colours(a, eyes):
    """No blush; [eyes]: the amber of the irises to red."""
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    k = np.clip((r - g - 8) / 30, 0, 1) * np.clip((24 - (g - b)) / 8, 0, 1) * (r > 222) * (g > 135)
    k = nd.gaussian_filter(k.astype(np.float32), 0.8)[..., None]
    a = a * (1 - k) + np.float32((246, 230, 220)) * k
    if eyes:
        iris = nd.binary_opening((r - b > 85) & (g - b > 24) & (r > 80), iterations=2)
        lab, c = nd.label(nd.binary_closing(iris, iterations=3))
        mid = []
        for q in np.argsort(nd.sum(iris, lab, range(1, c + 1)))[-2:] + 1:
            m = nd.binary_fill_holes(lab == q); ys, xs = np.where(m)
            mid.append((xs.mean() / a.shape[1], ys.mean() / a.shape[0]))
            soft = nd.gaussian_filter(nd.binary_dilation(m, iterations=1).astype(np.float32), 0.6)[..., None]
            light = a.max(2, keepdims=True) / 255; t = ((np.arange(a.shape[0]) - ys.min()) / np.ptp(ys)).clip(0, 1)[:, None, None]
            red = np.concatenate([np.clip(light * 1.1 + 0.25 * t, 0, 1), 0.03 + 0.20 * t ** 2 * light, 0.03 + 0.04 * t * light], 2) * 255
            a = np.where(light < 0.22, a, a * (1 - soft) + red * soft)
        return a, sorted(mid)
    return a


# Clenched teeth, bared: no prompt would shut her mouth without shutting her lips.
if sys.argv[1:] == ["teeth"]:
    for name, (cx, cy) in {"f1": (443, 444), "f2": (433, 470)}.items():
        im = Image.open(ROOT / f"media/koko/{name}/ref.png").convert("RGB"); Q = 6; x0, y0 = cx - 60, cy - 40
        box = json.loads((ROOT / f"media/koko/{name}/boxes.json").read_text())["mouth"]
        skin = im.getpixel((box[0] + 4, cy)); p = im.crop((x0, y0, x0 + 120, y0 + 80)).resize((120 * Q, 80 * Q), Image.LANCZOS); d = ImageDraw.Draw(p)
        at = lambda u, v: ((60 + u) * Q, (40 + v) * Q)
        d.rounded_rectangle([at(-42, -29), at(42, 31)], 60, fill=skin)
        # The lips drawn back: high at the corners, low in the middle, as a dog's are.
        top = [(u, -9 - 5 * (abs(u) / 40) ** 1.5 + 4 * np.exp(-(u / 7) ** 2)) for u in np.linspace(-38, 38, 40)]; low = [(u, 15 - 7 * (u / 38) ** 2) for u in np.linspace(38, -38, 40)]
        ring = [at(*q) for q in top + low]; d.polygon(ring, fill=(250, 246, 236))
        zig = [at(-38 + 76 * i / 14, 2.5 - 2.5 * (abs(i - 7) / 7) + (3.2 if i % 2 else -3.2)) for i in range(15)]; d.line(zig, fill=(24, 8, 10), width=int(1.7 * Q), joint="curve")
        for u in (-24, 24): d.polygon([at(u - 6, -11), at(u, 9), at(u + 6, -11)], fill=(255, 252, 246), outline=(24, 8, 10), width=int(1.3 * Q))
        d.line(ring + ring[:2], fill=(20, 6, 8), width=int(3 * Q), joint="curve")
        for s in (-1, 1): d.line([at(s * 14, -22), at(s * 5, -18)], fill=(150, 96, 88), width=int(1.4 * Q))
        im.paste(p.resize((120, 80), Image.LANCZOS), (x0, y0)); im.save(ROOT / f"media/koko/{name}/closed.png")
    sys.exit()

sheet = Image.new("RGB", (2300, 1024), (60, 48, 40)); at = 0
for name, L in LOOKS.items():
    D = ROOT / "app/src/main/assets/koko" / name
    lay = json.loads((D / "layout.json").read_text())
    if "glow" in lay: raise SystemExit(f"{name} has been through this already: run faces.py {name} first")
    body = Image.open(D / "body.png").convert("RGBA"); w0, H = body.size; W = w0 + 2 * PAD
    wide = Image.new("RGBA", (W, H)); wide.paste(body, (PAD, 0)); a = np.asarray(wide).astype(np.float32)
    rng = np.random.default_rng(L["seed"]); yy, xx = np.mgrid[0:H, 0:W]
    # The sticker's pale border: all the cream that can be reached from outside.
    cream = (a[..., :3].min(2) > 200) & (a[..., 0] - a[..., 2] < 52) | (a[..., 3] < 200)
    lab, _ = nd.label(cream); core = nd.binary_opening(lab != lab[0, 0], iterations=2)
    core = nd.binary_fill_holes(core); lab, c = nd.label(core); core = lab == 1 + np.argmax(nd.sum(core, lab, range(1, c + 1)))
    ex, ey, ew, eh = lay["eyes"]; fx, fy = W / 2 + ex * H, H / 2 - ey * H
    # The mane: long spikes out from behind her head and down her sides, none over the ears.
    mane = Image.new("RGBA", (W * K, H * K)); d = ImageDraw.Draw(mane)
    for side in (-1, 1):
        # Locks, each bent upward to a point; the long ones first, the short ones over them.
        for i, t in enumerate(np.r_[np.linspace(-6, 66, 8), np.linspace(0, 60, 7)]):
            t = np.deg2rad(t + rng.uniform(-4, 4)); long = H * ((0.36 if i < 8 else 0.29) + rng.uniform(-0.035, 0.035)) * L["mane"] * (1 + 0.30 * np.sin(max(t, 0)))
            u = np.linspace(0, 1, 24); bend = t - 0.75 * u ** 2; step = long / 23
            line = np.array([fx, fy + 0.03 * H]) + np.c_[np.cumsum(side * np.cos(bend)), np.cumsum(np.sin(bend))] * step
            n = np.c_[-np.sin(bend), side * np.cos(bend)]; half = (0.050 * H * (1 - u ** 1.6))[:, None]
            p = [tuple(q * K) for q in np.r_[line + n * half, (line - n * half)[::-1]]]; shade = 0.80 if i < 8 else 0.93
            d.polygon(p, fill=tuple(int(v * shade) for v in (244, 190, 160)) + (255,)); d.line(p, fill=(104, 46, 44, 255), width=int(2.6 * K), joint="curve")
            d.line([tuple(q * K) for q in line[8:20]], fill=(176, 112, 100, 255), width=int(1.6 * K), joint="curve")
    mane = np.asarray(mane.resize((W, H), Image.LANCZOS)).astype(np.float32)
    m = nd.gaussian_filter(core.astype(np.float32), 0.7)[..., None]
    rgb = mane[..., :3] * (1 - m) + a[..., :3] * m
    solid = core | (mane[..., 3] > 127)

    def cloud(size, seed):
        n = np.random.default_rng(seed + L["seed"]).normal(size=(H, W)); n = sum(nd.gaussian_filter(n, size / 2 ** k) * 2.0 ** k for k in range(4)); return (n - n.mean()) / n.std()

    inside = nd.distance_transform_edt(solid)
    face = np.clip(np.hypot((xx - fx) / (ew * H * 0.72), (yy - fy - 0.02 * H) / (H * 0.135)) - 0.75, 0, 1)
    left = nd.gaussian_filter((((inside + L["bite"] * cloud(30, 2) - L["bite"] * 0.6 > 0) | (face < 0.5)) & solid).astype(np.float32), 1.0) > 0.5
    lab, c = nd.label(left); left = lab == 1 + np.argmax(nd.sum(left, lab, range(1, c + 1)))
    keep = np.clip(nd.gaussian_filter(left.astype(np.float32), 0.8) * 1.6 - 0.3, 0, 1)
    charred = np.clip(1 - (nd.distance_transform_edt(left) - 1.5) / (4 + 3 * np.clip(cloud(20, 5), -1, 1)), 0, 1)
    brown = np.clip((L["burn"] - inside - 9 * cloud(26, 1)) / 42, 0, 1) * (0.55 + 0.45 * np.clip(cloud(70, 3), -1, 1)) * face
    brown *= np.where(core, 1, 0.35)
    if name == "f2": brown = np.maximum(brown, 0.75 * face * np.clip(cloud(44, 7) - 0.9, 0, 1) * core)
    drip = np.zeros((H, W), np.float32)
    for _ in range(L["runs"]):
        x, y, l, r = rng.uniform(PAD, W - PAD), rng.uniform(H * 0.2, H * 0.82), rng.uniform(40, 190), rng.uniform(1.6, 4.0); t = np.clip((yy - y) / l, 0, 1)
        half = r * (1 - 0.6 * t) + 2.2 * r * np.exp(-((yy - y - l) / (2.2 * r)) ** 2)
        drip = np.maximum(drip, (np.abs(xx - x - 2.5 * np.sin(yy / 23 + x)) < half) * (yy >= y) * (yy <= y + l + 2 * r))
    stain = np.clip(1 - 0.75 * brown - 0.62 * nd.gaussian_filter(drip, 0.9) * face - 0.9 * charred, 0.06, 1)

    parts = {f: np.asarray(Image.open(f).convert("RGBA")).astype(np.float32) for p in ("eyes", "mouth") for f in sorted(D.glob(f"{p}_*.png"))}
    _, mid = colours(parts[D / "eyes_open.png"][..., :3], True)
    lay["glow"] = [[round(ex + (u - 0.5) * ew, 5), round(ey - (v - 0.5) * eh, 5)] for u, v in mid]
    # Shadow lies round each eye, as if she had never slept.
    hollow = sum(np.exp(-(((xx - W / 2 - u * H) / (0.050 * H)) ** 2 + ((yy - H / 2 + v * H - 0.012 * H) / (0.046 * H)) ** 2)) for u, v in lay["glow"]).clip(0, 1) * (0.55 if name == "f1" else 0.75)

    def treat(c, sl):
        grey = c.mean(2, keepdims=True); c = (grey + (c - grey) * L["grey"]) * np.float32((0.93, 0.87, 0.84))
        skin = np.clip((c.min(2, keepdims=True) - 130) / 60, 0, 1); h = hollow[sl][..., None] * skin; c = c * (1 - h) + c * np.float32((0.50, 0.36, 0.42)) * h
        b = brown[sl][..., None]; c = c * (1 - 0.35 * b) + np.float32((70, 34, 14)) * 0.35 * b
        return (c * stain[sl][..., None]).clip(0, 255).astype(np.uint8)

    Image.fromarray(np.dstack([treat(colours(rgb, False), (slice(None), slice(None))), (255 * keep).astype(np.uint8)])).save(D / "body.png")
    for f, q in parts.items():
        x, y, pw, ph = lay[f.stem.split("_")[0]]; h, w = q.shape[:2]
        gx = np.clip(W / 2 + x * H - pw * H / 2 + (np.arange(w) + 0.5) * pw * H / w, 0, W - 1).astype(int); gy = np.clip(H / 2 - y * H - ph * H / 2 + (np.arange(h) + 0.5) * ph * H / h, 0, H - 1).astype(int)
        c = colours(q[..., :3], True)[0] if f.stem.startswith("eyes") else colours(q[..., :3], False)
        Image.fromarray(np.dstack([treat(c, np.ix_(gy, gx)), q[..., 3].astype(np.uint8)])).save(f)
    lay["aspect"] = round(W / H, 5); (D / "layout.json").write_text(json.dumps(lay)); print(name, (W, H), lay)

    def worn(eyes, mouth):
        c = Image.open(D / "body.png")
        for part, which in (("eyes", eyes), ("mouth", mouth)):
            f = D / f"{part}_{which}.png"
            if not f.exists(): continue
            x, y, pw, ph = lay[part]; p = Image.open(f).resize((round(pw * H), round(ph * H))); l = Image.new("RGBA", c.size)
            l.paste(p, (round(W / 2 + x * H - p.width / 2), round(H / 2 - y * H - p.height / 2))); c = Image.alpha_composite(c, l)
        return c
    q = worn("open", "open").resize((int(W * 0.75), 768)); sheet.paste(q, (at, 0), q)
    for i, (e, mo) in enumerate((("open", "closed"), ("open", "small"), ("blink", "small"))):
        z = worn(e, mo).crop((int(fx - 170), int(fy - 120), int(fx + 170), int(fy + 160))).resize((290, 239)); sheet.paste(z, (at + 20 + i * 300, 778), z)
    at += 1130
sheet.save(ROOT / "shots/feral.png")
