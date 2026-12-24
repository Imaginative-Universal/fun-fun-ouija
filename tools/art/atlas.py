"""Makes the room's figures out of the footage: keys the green away, crops every frame to one box, and lays the frames out
on one sheet for the Flip shader.

    python tools/art/atlas.py [name ...]      media/ghost/<name>.mp4 -> app/src/main/assets/ghost/<name>.png + atlas.json
"""
import json, subprocess, sys, tempfile
from functools import lru_cache
from pathlib import Path
import numpy as np
from PIL import Image, ImageFilter
ROOT = Path(__file__).resolve().parents[2]
SRC, OUT = ROOT / "media/ghost", ROOT / "app/src/main/assets/ghost"
OUT.mkdir(parents=True, exist_ok=True)
SHEETS = {"tall": (6, 4), "near": (6, 4), "walk": (6, 4), "old": (6, 4), "veil": (6, 4), "bent": (6, 4), "lilith": (6, 4), "pazuzu": (6, 4), "crawl": (4, 6), "creep": (4, 6), "shroud": (4, 6), "boy": (4, 6), "squat": (4, 6), "pace": (6, 4), "sit": (6, 4), "shears": (6, 4), "witch": (4, 6), "floats": (4, 6), "widow": (6, 4), "bride": (6, 4), "hands": (6, 4), "sewn": (6, 4)}
# Pictures that hold still: one cell, made straight from media/ghost/<name>.png. The chair under a dust sheet, three times
# (sheet1 and sheet3 are edits of sheet2: "cover the head", "the sheet has slipped into the lap"), and a man seen from behind.
STILLS = ("back", "sheet1", "sheet2", "sheet3")
SIZE = 2048


GREY = ("hands", "pace", "tall", "walk", "near", "creep", "shroud", "sit")


def mended(a, c):
    """Her apron is as green as the ground in its folds: holes inside the skirt are filled, and what is left of the floor goes."""
    import cv2
    h, w = a.shape; a = a.copy()
    n, lab, st, _ = cv2.connectedComponentsWithStats((a < 0.6).astype(np.uint8), connectivity=4)
    for i in range(1, n):
        x, y, ww, hh, area = st[i]
        if y > 0.45 * h and x > 0 and y + hh < 0.90 * h and x + ww < w: a[cv2.dilate((lab == i).astype(np.uint8), np.ones((5, 5), np.uint8)) > 0] = 1
    n, lab, st, _ = cv2.connectedComponentsWithStats((a > 0.05).astype(np.uint8), connectivity=8)
    a[lab != 1 + int(np.argmax(st[1:, cv2.CC_STAT_AREA]))] = 0
    y = np.arange(h)[:, None] / h
    a[(y > 0.945) & (cv2.GaussianBlur(c, (0, 0), 3).max(-1) < 0.12)] = 0
    n, lab, st, _ = cv2.connectedComponentsWithStats((a > 0.05).astype(np.uint8), connectivity=8)
    a[lab != 1 + int(np.argmax(st[1:, cv2.CC_STAT_AREA]))] = 0
    return a


# Only the first frames of these, there and back: later in the clip he looks away, and she takes her hands from her face.
THERE_AND_BACK = {"floats": 15, "hands": 9}
# Here the body finder loses thin fingers and a whole arm: inside these outlines (parts of the picture's width and height)
# the green alone decides.
BY_COLOUR = {"witch": [[(0.33, 0.98), (0.33, 0.76), (0.62, 0.57), (1, 0.42), (1, 1)]],
             "floats": [[(0.055, 0.40), (0.29, 0.40), (0.29, 0.75), (0.055, 0.75)], [(0.70, 0.40), (0.95, 0.40), (0.95, 0.80), (0.70, 0.80)]]}


def biggest(a):
    """Lights on the backdrop are not green enough to go by themselves, but they do not touch the body."""
    import cv2
    n, lab, st, _ = cv2.connectedComponentsWithStats((a > 0.3).astype(np.uint8), connectivity=8)
    body = cv2.dilate((lab == 1 + int(np.argmax(st[1:, cv2.CC_STAT_AREA]))).astype(np.uint8), np.ones((9, 9), np.uint8))
    return a * body


def scratching(frames):
    """One hand is dragged slowly down the glass and goes back up quickly: the picture is bent round it, frame by frame."""
    import cv2
    out = []
    for i, f in enumerate(frames):
        a = np.asarray(f); h, w = a.shape[:2]; y, x = np.mgrid[:h, :w].astype(np.float32)
        t = i / len(frames); down = 0.5 - 0.5 * np.cos(np.pi * (t / 0.7 if t < 0.7 else (1 - t) / 0.3))
        # Rigid over the hand itself, giving way over the cuff and the shoulder.
        dx, dy = np.maximum(np.abs(x / w - 0.84) - 0.10, 0) / 0.05, np.maximum(np.abs(y / h - 0.55) - 0.15, 0) / 0.09
        out.append(Image.fromarray(cv2.remap(a, x, y - 0.055 * h * down * np.exp(-dx ** 2 - dy ** 2), cv2.INTER_CUBIC, borderMode=cv2.BORDER_REPLICATE)))
    return out


def linen(c):
    l = (c @ np.array([0.4, 0.4, 0.2], np.float32))[..., None]
    return (c * 0.25 + l * 0.75) * np.array([0.93, 0.95, 0.92], np.float32)


@lru_cache(None)
def cutter():
    from rembg import new_session
    return new_session("isnet-general-use", providers=["CPUExecutionProvider"])


def matte(im):
    """Where the body is, from a segmentation model: the studio's lamp and floor are too pale for the colour key alone."""
    from rembg import remove
    return np.asarray(remove(im, session=cutter(), only_mask=True).convert("L")).astype(np.float32) / 255


def key(im, wide=False, dark=False, by=None):
    a = np.asarray(im).astype(np.float32) / 255
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    other = np.maximum(r, b)
    spill = np.clip(g - other, 0, 1)
    # How green for how bright: the ground is darker at the bottom and round the edges.
    k = spill / np.maximum(g, 0.16 if dark else 0.06)
    alpha = 1 - np.clip((k - 0.50) / 0.28, 0, 1)
    if dark:
        # A black robe with the ground's light in it is barely green at all; the ground between the feet, in shadow, is.
        alpha = np.minimum(alpha, 1 - np.clip((spill - 0.10) / 0.06, 0, 1))
    g2 = np.minimum(g, other * 1.0)
    rgb = np.stack([r, g2, b], -1)
    m = matte(im)
    if by:
        import cv2
        h, w = m.shape; hands = np.zeros((h, w), np.uint8)
        for p in by: cv2.fillPoly(hands, [np.array([(x * w, y * h) for x, y in p], np.int32)], 1)
        green = 1 - np.clip((k - 0.10) / 0.14, 0, 1)
        # Sure of the body: solid, unless it is plainly the ground. Else both must agree.
        whole = np.where(m > 0.7, np.maximum(1 - np.clip((k - 0.30) / 0.1, 0, 1), np.clip((0.42 - g) / 0.1, 0, 1)), np.minimum(green, np.clip((m - 0.15) / 0.5, 0, 1)))
        return rgb, biggest(np.where(hands > 0, np.maximum(green, whole), whole))
    if wide:
        # The mask only says where to look (it ate the back of a brown chair); what is green there is the ground all the same.
        sure = np.clip((m - 0.75) / 0.2, 0, 1)
        m = np.asarray(Image.fromarray((m * 255).astype(np.uint8)).resize((im.width // 4, im.height // 4)).filter(ImageFilter.MaxFilter(41)).resize(im.size)).astype(np.float32) / 255
        alpha = np.maximum(1 - np.clip((k - 0.06) / 0.09, 0, 1), sure)
    alpha = np.minimum(alpha, np.clip((m - 0.08) / 0.5, 0, 1))
    return rgb, alpha


def other_foot(keyed):
    """The footage lifts one foot only. The second half of the loop is the same step turned
    over left to right, all of her: her long sleeves hang past the hips."""
    full = np.stack([np.dstack([c, a]) for c, a in keyed])
    moved = np.abs(full[:, int(full.shape[1] * .6):] - full[0, int(full.shape[1] * .6):]).mean((1, 2, 3))
    on = np.where(moved > moved.max() * 0.22)[0]
    lo, hi = max(on[0] - 1, 0), min(on[-1] + 1, len(full) - 1)
    pick = [full[round(lo + (hi - lo) * i / 12)] for i in range(12)]
    a0 = full[0, ..., 3]
    xs = np.where(a0[int(a0.shape[0] * .35)] > 0.5)[0]
    mid = (xs[0] + xs[-1]) / 2
    h, w = a0.shape
    back = np.clip(np.round(2 * mid - np.arange(w)).astype(int), 0, w - 1)
    turned = [f[:, back] for f in pick]
    return [(f[..., :3], f[..., 3]) for f in pick + turned]


if __name__ == "__main__":
    info = json.loads((OUT / "atlas.json").read_text()) if (OUT / "atlas.json").exists() else {}
    for name in sys.argv[1:] or [*SHEETS, *STILLS]:
        cols, rows = SHEETS.get(name, (1, 1))
        n = cols * rows
        if name in STILLS:
            frames = [Image.open(SRC / f"{name}.png").convert("RGB")]
        else:
          with tempfile.TemporaryDirectory() as t:
              subprocess.run(["ffmpeg", "-v", "error", "-i", str(SRC / f"{name}.mp4"), f"{t}/%03d.png"], check=True)
              files = sorted(Path(t).glob("*.png"))
              # The last frame is the first again.
              last = THERE_AND_BACK.get(name)
              at = [2 + round((last - 2) * (1 - abs(2 * i / n - 1))) if last else round(i * (len(files) - 1) / n) for i in range(n)]
              frames = [Image.open(files[k]).convert("RGB") for k in at]
          if name == "floats": frames = scratching(frames)
        keyed = [key(f, name == "sheet3", name == "pace", BY_COLOUR.get(name)) for f in frames]
        if name in GREY:
            # The gown took the ground's colour: grave linen, not turquoise.
            keyed = [(linen(c), a) for c, a in keyed]
        if name == "shears":
            # Cold light on dead skin and dull straw; the rust keeps some of its red.
            keyed = [(c, mended(a, c)) for c, a in keyed]
            # Her feet do not move: the cut round them is the same in every frame.
            f = round(keyed[0][1].shape[0] * 0.88)
            for c, a in keyed: a[f:] = keyed[18][1][f:]
            keyed = [((c * 0.5 + (c @ np.array([0.4, 0.4, 0.2], np.float32))[..., None] * 0.5) * np.array([0.95, 0.97, 0.95], np.float32), a) for c, a in keyed]
        fade = 1.0
        if name in BY_COLOUR:
            # Dead, not blue; and where the picture ends they go off into the dark: her body up and behind her, his below the chest.
            h, w = keyed[0][1].shape; y, x = np.mgrid[:h, :w]; y = y / h; x = x / w
            f = np.clip((0.97 - x) / 0.30, 0, 1) * np.clip((0.97 - y) / 0.10, 0, 1) if name == "witch" else np.clip((0.97 - y) / 0.24, 0, 1)
            keep = 0.30 if name == "witch" else 0.35
            keyed = [((c * keep + (c @ np.array([0.4, 0.4, 0.2], np.float32))[..., None] * (1 - keep)) * np.array([0.92, 0.95, 0.95], np.float32) * (0.25 + 0.75 * f[..., None]), a) for c, a in keyed]
            fade = f ** 1.2
        if name == "boy":
            # Drowned, not blue: most of the lamp's colour goes, and he goes off into the dark from the chest down.
            h = keyed[0][1].shape[0]; y = np.arange(h)[:, None] / h
            keyed = [((c * 0.35 + (c @ np.array([0.4, 0.4, 0.2], np.float32))[..., None] * 0.65) * np.array([0.92, 0.95, 0.88], np.float32) * np.clip(1.1 - 0.9 * np.clip((y - 0.62) / 0.3, 0, 1), 0.2, 1)[..., None],
                      a * np.clip((0.88 - y) / 0.26, 0, 1) ** 1.3) for c, a in keyed]
        if name == "walk":
            keyed = other_foot(keyed)
        # Those that go off into the dark are cropped where they are gone, not halfway.
        solid = np.max([a * fade for _, a in keyed], 0) > (0.03 if name in BY_COLOUR else 0.5)
        # Specks far from the body do not count toward the box.
        solid = np.asarray(Image.fromarray((solid * 255).astype(np.uint8)).filter(ImageFilter.MedianFilter(9))) > 127
        ys, xs = np.where(solid.any(1))[0], np.where(solid.any(0))[0]
        m = 10
        x0, x1, y0, y1 = max(xs[0] - m, 0), min(xs[-1] + m, solid.shape[1]), max(ys[0] - m, 0), min(ys[-1] + 3, solid.shape[0])
        cw, ch = (SIZE // 2 if name in STILLS else SIZE) // cols, round((SIZE / 2 if name in STILLS else SIZE) / cols * (y1 - y0) / (x1 - x0))
        most = 1280 if name in STILLS else 3072
        if ch * rows > most:
            ch = most // rows
            cw = round(ch * (x1 - x0) / (y1 - y0))
        sheet = Image.new("RGBA", (cw * cols, ch * rows))
        for i, (rgb, a) in enumerate(keyed):
            a = a * np.clip(np.arange(a.shape[0])[::-1, None] / 6, 0, 1)
            # Under the edge the colour goes on outward, so that no green or black fringe is sampled.
            c = np.where(a[..., None] > 0.5, rgb, 0)
            w = (a > 0.5).astype(np.float32)
            blur = lambda q: np.asarray(Image.fromarray((np.clip(q, 0, 1) * 255).astype(np.uint8)).filter(ImageFilter.GaussianBlur(5))).astype(np.float32) / 255
            fill = blur(c) / np.maximum(blur(w), 0.02)[..., None]
            c = np.where(a[..., None] > 0.9, rgb, np.clip(fill, 0, 1))
            f = Image.fromarray((np.dstack([c, a * fade]) * 255).clip(0, 255).astype(np.uint8)).crop((x0, y0, x1, y1)).resize((cw, ch), Image.LANCZOS)
            sheet.paste(f, (i % cols * cw, i // cols * ch))
        sheet.save(OUT / f"{name}.png")
        info[name] = {"cols": cols, "rows": rows, "aspect": round((x1 - x0) / (y1 - y0), 4)}
        print(name, sheet.size, info[name], f"{(OUT / f'{name}.png').stat().st_size / 1e6:.1f} MB")
        (OUT / "atlas.json").write_text(json.dumps(info))
