"""The pictures of the eye behind the wall (breach/Eye.kt), into app/src/main/assets/breach:

  eye.jpg    the ball, spread by angle: the middle of the pupil in the middle, SIDE radians at the edge of the circle. The
             iris is out of a photograph (media/ghost/eyeball.png, by ghosts.py), its lights taken off and its pupil drawn
             in to SMALL; the white and its vessels are grown here, hair-thin and at several depths.
  lid.jpg    the skin of the lids: the wet edge along the bottom, then up and away over the ball
  shade.png  the shade a lid throws
  broken.jpg the wall's inside, from its face (bottom) back into the dark
  cracks.png what the break did to the wall round the hole: bare plaster, then cracks

  eye_goat.jpg, lid_goat.jpg   playthrough 4's: amber, with a bar for a pupil. The Eye graph draws the picture in as the
             pupil shuts, so a bar SMALL high and any length goes from a fat slot to a slit, and covers the graph's round hole
  eye_dog.jpg, lid_dog.jpg     playthrough 5's: brown under a dead cloud, black hair with the grave still in it

    python tools/art/eye.py [goat dog]    (nothing named: the first five)
"""
import sys
from pathlib import Path

import numpy as np
from PIL import Image, ImageDraw, ImageFilter
from scipy.ndimage import gaussian_filter, map_coordinates, zoom

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/breach"
SIDE, LIMBUS, SMALL = 1.65, 0.52, 0.062          # the same as in Eye.kt and make_shaders.py
N = 2048
rng = np.random.default_rng(7)
step = lambda x, a, b: (lambda t: t * t * (3 - 2 * t))(np.clip((x - a) / (b - a), 0, 1))


def mix(p, q, k):
    return p + (np.asarray(q, np.float32) - p) * np.asarray(k, np.float32)[..., None]


def noise(h, w, cy, cx, octaves=4):
    out = np.zeros((h, w), np.float32); amp = 1.0; tot = 0
    for o in range(octaves):
        g = rng.random((max(2, cy << o) + 3, max(2, cx << o) + 3)).astype(np.float32)
        z = zoom(g, (h / (g.shape[0] - 3) , w / (g.shape[1] - 3)), order=3)[:h, :w]
        out += amp * (z - 0.5); tot += amp; amp *= 0.5
    return out / tot * 2                           # about -1..1


def ball():
    y, x = np.mgrid[0:N, 0:N].astype(np.float32)
    x, y = (x - N / 2) / (N / 2), (y - N / 2) / (N / 2)
    t = np.hypot(x, y) / 0.98 * SIDE; a = np.arctan2(y, x)
    side = np.abs(np.cos(a)) ** 1.5                # the vessels come in mostly from the two corners
    far = step(t, LIMBUS + 0.05, 1.25)
    img = np.ones((N, N, 3), np.float32) * [222, 208, 196]
    img = mix(img, [206, 178, 128], np.clip(noise(N, N, 5, 5) * 0.8 + 0.1, 0, 0.45) * (0.4 + 0.6 * far))
    img = mix(img, [214, 140, 128], (0.10 + 0.46 * far) * (0.55 + 0.45 * side))
    img = mix(img, [172, 74, 66], step(t, 0.95, 1.6) * 0.75)
    img = mix(img, [150, 152, 168], np.clip(noise(N, N, 9, 9) - 0.15, 0, 1) * 0.35)

    def layer(count, w0, w1, blur, colour, strength, reach):
        m = Image.new("F", (N, N), 0); d = ImageDraw.Draw(m)

        def grow(px, py, h, w, n, dark, depth):
            bend = rng.normal(0, 0.05); ph = rng.uniform(0, 6.3); f = rng.uniform(0.15, 0.4)
            for i in range(n):
                s = 5.0
                hh = h + 0.55 * np.sin(i * f + ph) * min(1, i / 8)
                qx, qy = px + np.cos(hh) * s, py + np.sin(hh) * s
                rr = np.hypot(qx - N / 2, qy - N / 2) / (N / 2) / 0.98 * SIDE
                if rr < LIMBUS * reach or rr > 1.7: return
                fade = min(1.0, (rr / (LIMBUS * reach) - 1) * 5)
                d.line([px, py, qx, qy], fill=float(dark * fade), width=max(1, int(round(w))))
                if depth < 3 and rng.random() < 0.030:
                    grow(qx, qy, hh + rng.choice([-1, 1]) * rng.uniform(0.35, 1.1), w * 0.65, int(n * 0.55), dark * 0.8, depth + 1)
                px, py = qx, qy; bend = 0.94 * bend + rng.normal(0, 0.022); h += bend * 0.5
                w *= 0.997; dark *= 0.9985
        for _ in range(count):
            c = rng.choice([0, np.pi]) + rng.normal(0, 0.62) if rng.random() < 0.72 else rng.uniform(0, 2 * np.pi)
            r0 = rng.uniform(0.95, 1.62) / SIDE * 0.98 * N / 2
            grow(N / 2 + np.cos(c) * r0, N / 2 + np.sin(c) * r0, c + np.pi + rng.normal(0, 0.55), rng.uniform(w0, w1), int(rng.uniform(40, 150)), rng.uniform(0.35, 1), 0)
        k = gaussian_filter(np.asarray(m, np.float32), blur)
        return np.clip(k * strength, 0, 0.92), colour
    for k, c in (layer(90, 5, 10, 9, (150, 96, 128), 1.1, 1.25), layer(190, 2, 5, 2.6, (188, 62, 58), 0.95, 1.10),
                 layer(330, 1, 2.4, 0.9, (172, 26, 26), 0.95, 1.02), layer(26, 3, 6, 1.3, (136, 12, 16), 0.9, 1.22)):
        img = mix(img, c, k)
    # A bleed under the surface, low on one side.
    b = np.hypot((x - 0.50) / 0.22, (y - 0.24) / 0.13) + 0.55 * noise(N, N, 10, 10) + 0.35 * noise(N, N, 60, 60)
    img = mix(img, [128, 10, 12], (1 - step(b, 0.35, 1.25)) * 0.74)
    # Grain of the tissue.
    img *= (1 + 0.035 * noise(N, N, 160, 160, 2))[..., None]

    # The iris, from the photograph, by angle and by how far from pupil to rim.
    src = np.asarray(Image.open(ROOT / "media/ghost/eyeball.png").convert("RGB")).astype(np.float32); S = src.shape[0] / 800
    cx, cy, r0, r1 = 404 * S, 392 * S, 61 * S, 178 * S
    A, K = 2880, 420
    ang = np.arange(A) / A * 2 * np.pi; kk = np.linspace(0, 1, K)
    rad = r0 + (r1 - r0) * kk[:, None]
    strip = np.stack([map_coordinates(src[..., c], [cy + rad * np.sin(ang)[None], cx + rad * np.cos(ang)[None]], order=3, mode="nearest") for c in range(3)], -1)
    # The window's reflections lie high on the left and on the right: other parts of the iris stand in for them.
    deg = ang / np.pi * 180
    for lo, hi, off in ((198, 262, 95), (-22, 34, 140)):
        d = (deg - (lo + hi) / 2 + 180) % 360 - 180; m = 1 - step(np.abs(d), (hi - lo) / 2 - 9, (hi - lo) / 2)
        strip += (np.roll(strip, -int(off / 360 * A), axis=1) - strip) * m[None, :, None]
    g = strip.mean(-1, keepdims=True)
    strip = g + (strip - g) * 0.24                 # nearly colourless
    strip = np.clip((strip / 255) ** 1.12 * 255 * 1.10, 0, 255)
    strip = mix(strip, strip * [1.00, 0.84, 0.70], np.broadcast_to((1 - step(kk, 0.05, 0.42))[:, None] * 0.8, strip.shape[:2]))
    k = np.clip((t - SMALL) / (LIMBUS - SMALL), 0, 1)
    iris = np.stack([map_coordinates(np.concatenate([strip[..., c], strip[:, :2, c]], 1), [k * (K - 1), (a % (2 * np.pi)) / (2 * np.pi) * A], order=1) for c in range(3)], -1)
    iris = mix(iris, [26, 30, 36], step(k, 0.80, 1.0) * 0.80)
    # White creeping over the rim, as in the old, and a soft meeting with the white of the eye.
    haze = np.exp(-((t - LIMBUS * 0.93) / 0.022) ** 2) * (0.35 + 0.35 * noise(N, N, 8, 8))
    iris = mix(iris, [178, 182, 184], np.clip(haze, 0, 0.6))
    img = mix(img, [92, 84, 92], np.exp(-((t - LIMBUS) / 0.045) ** 2) * 0.55)
    img = mix(img, iris, 1 - step(t + 0.006 * noise(N, N, 20, 20), LIMBUS - 0.028, LIMBUS + 0.016))
    img = mix(img, [2, 1, 1], 1 - step(t, SMALL - 0.004, SMALL + 0.004))
    Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).resize((1536, 1536), Image.LANCZOS).save(OUT / "eye.jpg", quality=93)


def lid():
    W, H = 2048, 1024
    v = 1 - (np.arange(H)[:, None] + 0.5) / H * np.ones((1, W)); u = (np.arange(W)[None] + 0.5) / W * np.ones((H, 1))
    warp = noise(H, W, 4, 6) * 26
    yy, xx = np.mgrid[0:H, 0:W].astype(np.float32)

    def lines(cy, cx, sharp, amount):
        n = noise(H, W, cy, cx, 3); n = map_coordinates(n, [yy + warp, xx + warp * 0.6], order=1, mode="reflect")
        return -np.exp(-(n / sharp) ** 2) * amount      # a crease wherever the noise crosses nought
    deep = step(v, 0.20, 0.5)
    h = lines(26, 5, 0.10, 1.0) * (0.35 + 0.65 * deep) + lines(52, 12, 0.14, 0.55) + lines(46, 40, 0.16, 0.36) + lines(90, 80, 0.2, 0.20)
    pores = np.zeros((H, W), np.float32); pores[rng.integers(0, H, 5200), rng.integers(0, W, 5200)] = 1
    h -= gaussian_filter(pores, 2.2) * 26 * 0.35
    h = gaussian_filter(h, 0.8)
    gy, gx = np.gradient(h)
    light = np.clip(1 + gy * 1.5 + gx * 0.4, 0.45, 1.5) * (1 + 0.22 * np.clip(h, -1.6, 0))
    img = np.ones((H, W, 3), np.float32) * [184, 146, 128]
    img = mix(img, [146, 84, 88], np.clip(noise(H, W, 5, 9) * 0.9 + 0.15, 0, 0.8))
    img = mix(img, [112, 84, 100], np.clip(noise(H, W, 4, 7) * 0.9, 0, 0.5))
    img = mix(img, [150, 46, 48], (1 - step(v, 0.15, 0.30)) * 0.30)
    spots = noise(H, W, 46, 92, 2); img = mix(img, [92, 52, 44], step(spots, 0.62, 0.80) * 0.45)
    vein = lines(7, 16, 0.035, 1.0); img = mix(img, [118, 40, 62], gaussian_filter(-vein, 1.3) * 0.38)
    img *= light[..., None]
    # The wet edge: smooth, raw, paler at the very lip.
    raw = np.ones((H, W, 3), np.float32) * [176, 108, 98] * (1 + 0.16 * noise(H, W, 20, 120, 3))[..., None]
    raw = mix(raw, [206, 158, 144], np.exp(-((v - 0.10) / 0.030) ** 2) * 0.6)
    raw = mix(raw, [110, 34, 34], 1 - step(v, 0.0, 0.05))
    img = mix(img, raw, 1 - step(v + 0.012 * noise(H, W, 10, 60, 2), 0.125, 0.165))
    img *= (1 - 0.72 * step(v, 0.42, 0.95))[..., None]   # going back into the dark
    Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(OUT / "lid.jpg", quality=92)


def shade():
    v = 1 - (np.arange(128) + 0.5) / 128
    k = (step(v, 0.0, 1.0) ** 1.25 * 0.92)[:, None] * np.ones((1, 8))
    im = np.zeros((128, 8, 4), np.float32); im[..., 0] = 14; im[..., 1] = 3; im[..., 2] = 3; im[..., 3] = k * 255
    Image.fromarray(im.astype(np.uint8), "RGBA").save(OUT / "shade.png")


def broken():
    W, H = 2048, 256
    v = 1 - (np.arange(H)[:, None] + 0.5) / H * np.ones((1, W)); g = noise(H, W, 10, 90, 4); f = noise(H, W, 60, 480, 2)
    img = np.ones((H, W, 3), np.float32) * [206, 200, 190]
    img = mix(img, [150, 138, 124], step(v + 0.10 * g, 0.18, 0.30) * 0.9)          # the coarse coat under the fine
    img = mix(img, [84, 58, 44], step(v + 0.14 * g, 0.46, 0.60))                    # and what it was laid on
    img *= (1 + 0.30 * g + 0.22 * f)[..., None]
    img *= (1 - 0.90 * step(v, 0.15, 0.95))[..., None]
    Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(OUT / "broken.jpg", quality=90)


def cracks():
    W, H = 2048, 256
    v = 1 - (np.arange(H)[:, None] + 0.5) / H; a = np.arange(W) / W * 2 * np.pi
    lip = 0.13 + sum(k * np.sin(n * a + rng.uniform(0, 6.3)) for n, k in ((3, 0.035), (7, 0.03), (16, 0.022), (37, 0.014), (83, 0.009), (190, 0.005)))
    lip = np.clip(lip, 0.015, 0.4)[None]
    g = noise(H, W, 30, 240, 3)
    rgb = np.ones((H, W, 3), np.float32) * [196, 188, 176] * (1 + 0.22 * g)[..., None]
    bare = 1 - step(v, lip - 0.006, lip + 0.006)
    edge = np.exp(-((v - lip) / 0.012) ** 2)                                        # where the paint broke off: a shadow under its lip
    m = Image.new("F", (W * 3, H), 0); d = ImageDraw.Draw(m)
    def crack(x, y, h, w, left, dark):
        while left > 0 and w > 0.5:
            s = rng.uniform(4, 11); hh = h + rng.normal(0, 0.55)
            nx, ny = x + np.sin(hh) * s, y - np.cos(hh) * s
            for o in (0, W, 2 * W): d.line([x + o, y, nx + o, ny], fill=float(dark), width=max(1, int(round(w))))
            if rng.random() < 0.10: crack(nx, ny, h + rng.choice([-1, 1]) * rng.uniform(0.5, 1.2), w * 0.7, left * 0.5, dark * 0.85)
            x, y = nx, ny; left -= s; w *= 0.975; h = 0.92 * h + rng.normal(0, 0.06)
    for _ in range(26): crack(rng.uniform(0, W), H * 0.93, rng.normal(0, 0.5), rng.uniform(1.2, 3.4), rng.uniform(40, 225), rng.uniform(0.6, 1))
    c = gaussian_filter(np.asarray(m, np.float32), 0.6)[:, W:2 * W]
    c = np.clip(c, 0, 1) * (1 - step(v, 0.75, 1.0))
    rgb = mix(rgb, [40, 34, 30], np.clip(c + edge * 0.65, 0, 1))
    alpha = np.clip(np.maximum(bare, np.maximum(c * 0.85, edge * 0.6)), 0, 1)
    Image.fromarray(np.dstack([np.clip(rgb, 0, 255), alpha * 255]).astype(np.uint8), "RGBA").save(OUT / "cracks.png")


def strands():
    """The photograph's iris as brightness, 0..1, by angle (across) and from pupil to rim (down)."""
    src = np.asarray(Image.open(ROOT / "media/ghost/eyeball.png").convert("L")).astype(np.float32); S = src.shape[0] / 800
    A, K = 2880, 420; ang = np.arange(A) / A * 2 * np.pi; rad = (61 + 117 * np.linspace(0, 1, K)[:, None]) * S
    s = map_coordinates(src, [392 * S + rad * np.sin(ang)[None], 404 * S + rad * np.cos(ang)[None]], order=3, mode="nearest")
    deg = ang / np.pi * 180
    for lo, hi, off in ((198, 262, 95), (-22, 34, 140)):                            # the window's reflections, as in ball()
        d = (deg - (lo + hi) / 2 + 180) % 360 - 180; m = 1 - step(np.abs(d), (hi - lo) / 2 - 9, (hi - lo) / 2)
        s += (np.roll(s, -int(off / 360 * A), axis=1) - s) * m[None]
    s -= gaussian_filter(s, (60, 200), mode=("nearest", "wrap"))
    return np.clip(0.5 + s / (4.5 * s.std()), 0, 1)


def beast(kind):
    goat = kind == "goat"; rim = 0.84 if goat else 0.66                             # an animal shows hardly any white
    y, x = np.mgrid[0:N, 0:N].astype(np.float32); x, y = (x - N / 2) / (N / 2), (y - N / 2) / (N / 2)
    t = np.hypot(x, y) / 0.98 * SIDE; a = np.arctan2(y, x)
    X, Y = x / 0.98 * SIDE, y / 0.98 * SIDE
    img = np.ones((N, N, 3), np.float32) * ([92, 66, 50] if goat else [128, 96, 80])
    img = mix(img, [54, 30, 24] if goat else [120, 30, 28], np.clip(noise(N, N, 9, 9) + 0.2, 0, 0.8))
    img = mix(img, [130, 40, 34], np.exp(-(noise(N, N, 16, 16) / 0.035) ** 2) * 0.55)
    g = strands(); K, A = g.shape
    k = np.clip((t - SMALL) / (rim - SMALL), 0, 1); at = (a % (2 * np.pi)) / (2 * np.pi) * A
    g = np.concatenate([g, g[:, :2]], 1)
    s = 0.6 * map_coordinates(g, [k * (K - 1), at], order=1) + 0.4 * map_coordinates(g, [k ** 0.7 * (K - 1), (at * 2) % A], order=1)
    s = np.clip(s + 0.10 * noise(N, N, 60, 60, 3), 0, 1)[..., None]
    ramp = np.array([[70, 34, 8], [176, 108, 22], [232, 178, 66], [250, 226, 142]] if goat else [[24, 12, 6], [84, 44, 16], [150, 88, 34], [196, 138, 74]], np.float32)
    q = s[..., 0] * 3; i = np.clip(q.astype(int), 0, 2); iris = ramp[i] + (ramp[i + 1] - ramp[i]) * (q - i)[..., None]
    iris = mix(iris, ramp[0] * 0.5, step(k, 0.72, 1.0) * 0.85)
    iris = mix(iris, ramp[0], np.clip(noise(N, N, 14, 14, 5), 0, 1) * 0.75)
    img = mix(img, [16, 9, 7], np.exp(-((t - rim) / 0.05) ** 2) * 0.9)
    img = mix(img, iris, 1 - step(t + 0.010 * noise(N, N, 20, 20), rim - 0.045, rim + 0.02))
    if goat:
        # The bar, a little ragged, its upper lip hung with dark beads as theirs are.
        w = 0.006 * noise(N, N, 50, 50, 2); beads = 0.022 * np.clip(np.sin(X * 44 + 2 * noise(N, N, 12, 12)), 0, 1) * (np.abs(X) < 0.24)
        d = np.hypot(np.maximum(np.abs(X) - 0.33, 0), Y + 0 * X) - SMALL * (1 + 0.10 * np.clip(np.abs(X) / 0.33, 0, 1)) + w
        img = mix(img, [46, 22, 8], np.exp(-(np.clip(d, 0, 1) / 0.035) ** 2) * 0.8)
        img = mix(img, [22, 11, 6], (1 - step(d - beads * (Y < 0), -0.003, 0.004)))
        img = mix(img, [2, 1, 1], 1 - step(d, -0.004, 0.004))
    else:
        cloud = np.clip(0.58 + 0.80 * noise(N, N, 5, 5, 5), 0, 1) * (1 - step(t, rim - 0.12, rim + 0.06))
        img = mix(img, [150, 164, 172], cloud * 0.72)
        img = mix(img, [2, 1, 1], 1 - step(t, SMALL - 0.004, SMALL + 0.004))
    Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).resize((1536, 1536), Image.LANCZOS).save(OUT / f"eye_{kind}.jpg", quality=92)


def fur(kind):
    """Hair by hair, rooted on the lid and lying away from the eye: laid from the far end down, so that each lies on the next."""
    goat = kind == "goat"; W, H = 2048, 1024
    v = 1 - (np.arange(H)[:, None] + 0.5) / H * np.ones((1, W))
    skin = np.ones((H, W, 3), np.float32) * ([104, 78, 66] if goat else [30, 25, 25]) * (1 + 0.2 * noise(H, W, 40, 80, 3))[..., None]
    im = Image.fromarray(np.clip(skin, 0, 255).astype(np.uint8)); d = ImageDraw.Draw(im)
    lean = gaussian_filter(rng.normal(0, 1, (24, 48)), 2.2, mode="wrap"); lean *= 0.55 / np.abs(lean).max(); patch = noise(H, W, 5, 10)
    pal = np.array([[196, 164, 120], [150, 112, 76], [98, 70, 48], [220, 200, 168]] if goat else [[20, 18, 20], [34, 30, 32], [12, 10, 11], [70, 64, 66]], np.float32)
    n = 30000
    roots = np.sort(rng.uniform(0.0, H * 0.885, n))                                # rows from the top; the edge is bare
    for r in roots:
        px, py = rng.uniform(-20, W + 20), r; near = 1 - r / H                      # near: how far from the edge
        c = pal[rng.choice(4, p=[0.4, 0.33, 0.2, 0.07])] * rng.uniform(0.7, 1.15) * (1 + 0.45 * patch[int(py), int(px) % W])
        long = (26 + 90 * min(1, near * 2.2)) * rng.uniform(0.6, 1.2); h = lean[int(py / H * 23), int(px / W * 47) % 48] + rng.normal(0, 0.13) + (0.0 if goat else 0.25 * np.sin(px / 38 + py / 90))
        curl = rng.normal(0, 0.05); w = rng.choice([1, 2, 2, 3])
        for i in range(7):
            qx, qy = px + np.sin(h) * long / 7, py - np.cos(h) * long / 7
            f = (0.50 + 0.75 * i / 6)                                               # dark at the root, light where it bends over
            d.line([px, py, qx, qy], fill=tuple(int(z) for z in np.clip(c * f, 0, 255)), width=int(w if i < 5 else 1)); px, py, h = qx, qy, h + curl
    if not goat:                                                                    # earth
        for _ in range(900):
            cx, cy, rr = rng.uniform(0, W), rng.uniform(0, H * 0.87), rng.gamma(1.6, 2.4) + 1; b = np.array([104, 74, 50]) * rng.uniform(0.45, 1.15)
            pts = [(cx + np.cos(o) * rr * rng.uniform(0.7, 1.2), cy + np.sin(o) * rr * rng.uniform(0.6, 1.1)) for o in np.linspace(0, 6.28, 9)[:-1]]
            d.polygon([(p + 1.5, q + 2) for p, q in pts], fill=(8, 6, 6)); d.polygon(pts, fill=tuple(int(z) for z in b))
    img = np.asarray(im).astype(np.float32); img = mix(img, gaussian_filter(img, (0.7, 0.7, 0)), np.full((H, W), 0.6))
    raw = np.ones((H, W, 3), np.float32) * ([92, 58, 54] if goat else [44, 30, 32]) * (1 + 0.25 * noise(H, W, 20, 120, 3))[..., None]
    raw = mix(raw, [150, 104, 96] if goat else [104, 60, 60], np.exp(-((v - 0.10) / 0.028) ** 2) * 0.5); raw = mix(raw, [70, 18, 18], 1 - step(v, 0.0, 0.05))
    img = mix(img, raw, 1 - step(v + 0.012 * noise(H, W, 10, 60, 2), 0.115, 0.150))
    img *= (1 - 0.70 * step(v, 0.45, 0.98))[..., None]
    Image.fromarray(np.clip(img, 0, 255).astype(np.uint8)).save(OUT / f"lid_{kind}.jpg", quality=91)


if __name__ == "__main__":
    for kind in sys.argv[1:]: beast(kind); fur(kind)
    if not sys.argv[1:]: ball(); lid(); shade(); broken(); cracks()
