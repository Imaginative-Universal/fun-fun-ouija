"""The gardener's shears, opened and shut by hand: no video model keeps two blades two blades.

    python tools/art/shears.py            writes media/ghost/shears.mp4, 24 frames and the first again, for atlas.py

From media/gen/shears/h0.png (she holds them open) and p0.png (the same picture with shears and arms taken away, by
image_edit). Each half turns about the bolt; what is below the bolt turns less, as the handles of real shears are bent
apart; the hands go with the handles and the forearms give between hand and cuff. Frame 0 is shut. Frames 1-16 open them,
17-20 hold, 21-23 shut them: acts/Frights.kt keeps that to the snips in sfx3d/shears.ogg.
"""
import subprocess, sys, tempfile
from pathlib import Path
import cv2
import numpy as np
from PIL import Image
ROOT = Path(__file__).resolve().parents[2]
SRC, OUT = ROOT / "media/gen/shears", ROOT / "media/ghost"
BOLT = (357.0, 600.0)
WIDE, HANDLE = 34.0, 0.48
OPEN = [0] + [((i / 16) ** 0.85) for i in range(1, 17)] + [1, 1, 1, 1] + [0.72, 0.18, 0]


def grid(*p): return np.array([(x / 2, 60 + y / 2) for x, y in p], np.float32)
# Read off a picture of h0.png from y 60 at twice its size.
BLADE_A = grid((55, 80), (60, 150), (108, 270), (248, 510), (358, 700), (478, 880), (588, 1040), (618, 1060), (642, 1066), (658, 1110), (690, 1130), (740, 1130), (766, 1090), (760, 1050), (735, 1030), (715, 1020), (690, 988), (642, 918), (562, 800), (482, 690), (382, 530), (246, 345), (131, 183))
ARM_A = grid((655, 1050), (650, 1100), (690, 1165), (725, 1178), (752, 1186), (757, 1216), (962, 1578), (985, 1580), (1024, 1540), (832, 1178), (815, 1168), (800, 1125), (770, 1090), (757, 1045), (715, 1022))
BLADE_B = grid((1365, 90), (1360, 180), (1313, 290), (1212, 460), (1132, 590), (1022, 750), (942, 880), (852, 1020), (822, 1055), (780, 1072), (750, 1120), (690, 1125), (670, 1070), (720, 1023), (740, 985), (780, 920), (850, 808), (940, 688), (1080, 478), (1200, 298), (1330, 118))
ARM_B = grid((740, 1050), (740, 1120), (700, 1178), (662, 1196), (662, 1216), (467, 1558), (440, 1556), (396, 1526), (594, 1172), (610, 1172), (622, 1143), (655, 1110), (680, 1050))
HAND_L = grid((272, 1168), (330, 1120), (410, 1172), (470, 1213), (547, 1211), (605, 1258), (662, 1298), (678, 1345), (660, 1358), (615, 1337), (606, 1362), (577, 1412), (538, 1414), (478, 1372), (428, 1342), (378, 1292), (285, 1200))
HAND_R = grid((1150, 1172), (1090, 1122), (1010, 1170), (950, 1205), (880, 1219), (848, 1245), (788, 1290), (754, 1345), (765, 1357), (800, 1337), (830, 1382), (858, 1418), (902, 1408), (952, 1367), (992, 1322), (1062, 1272), (1135, 1215))
APRON = np.array([(270, 440), (440, 434), (472, 520), (466, 612), (512, 625), (548, 760), (574, 1125), (500, 1155), (360, 1175), (200, 1155), (158, 1125), (180, 760), (208, 640), (250, 612), (246, 520)], np.float32)
CUFF_L, CUFF_R = (148.0, 212.0), (566.0, 500.0)


def rgb(p): return np.asarray(Image.open(p).convert("RGB")).astype(np.float32)


def mask(poly, shape, soft=1.1):
    m = np.zeros(shape, np.uint8); cv2.fillPoly(m, [np.round(poly * 16).astype(np.int32)], 255, cv2.LINE_AA, 4)
    return cv2.GaussianBlur(m, (0, 0), soft).astype(np.float32) / 255


def turned(im, m, deg, weigh=None):
    """[im] and its mask turned [deg] about the bolt; with [weigh], each point only as far as its weight."""
    h, w = m.shape; y, x = np.mgrid[0:h, 0:w].astype(np.float32); a = np.radians(deg)
    sx, sy = x, y
    for _ in range(1 if weigh is None else 14):
        k = a if weigh is None else a * weigh(sx)
        dx, dy = x - BOLT[0], y - BOLT[1]
        sx, sy = (BOLT[0] + np.cos(k) * dx + np.sin(k) * dy).astype(np.float32), (BOLT[1] - np.sin(k) * dx + np.cos(k) * dy).astype(np.float32)
    return cv2.remap(im, sx, sy, cv2.INTER_CUBIC), cv2.remap(m, sx, sy, cv2.INTER_LINEAR)


def shadow(a):
    """Her face sunk in the dark under the brim."""
    h, w = a.shape[:2]; y, x = np.mgrid[0:h, 0:w]; x = x / w * 497; y = y / h * 1000
    r = np.hypot((x - 245) / 54, (y - 178) / 62); k = np.clip((1.12 - r) / 0.42, 0, 1)
    r = np.hypot((x - 245) / 46, (y - 195) / 50); k = np.maximum(k, np.clip((1.1 - r) / 0.35, 0, 1))
    k *= np.clip((y - (134 + ((x - 245) / 54) ** 2 * 10)) / 10, 0, 1)
    return a * (1 - 0.97 * k[..., None])


def grin(plate):
    """All that is seen of her under the brim: a fixed grin (g0.png, another edit), pulled wider than a face is and up at its ends."""
    im = rgb(SRC / "g0.png"); h, w = im.shape[:2]; y, x = np.mgrid[0:h, 0:w].astype(np.float32)
    dx, dy = x - 352, y - 291; bent = dy + 0.0076 * dx * dx
    # The ends are drawn thin.
    thin = 1 - 0.45 * np.clip(np.abs(dx) / 58, 0, 1) ** 2
    patch = cv2.remap(im, 347 + dx / 1.62, 282 + bent / (1.12 * thin), cv2.INTER_CUBIC).clip(0, 255)
    grey = patch @ np.array([0.45, 0.45, 0.10], np.float32)
    patch = (patch * 0.22 + grey[..., None] * 0.78) * np.array([1.02, 0.96, 0.82], np.float32)
    patch = 255 * (patch / 255) ** 1.25 * 1.15
    r = np.hypot(dx / 60, bent / (25 * thin)); k = np.clip((1.0 - r) / 0.30, 0, 1); k = (k * k * (3 - 2 * k))[..., None]
    return plate * (1 - k) + patch * k


def main():
    still, bare = rgb(SRC / "h0.png"), rgb(SRC / "p0.png"); shape = still.shape[:2]
    m = {n: mask(globals()[n], shape) for n in ("BLADE_A", "ARM_A", "BLADE_B", "ARM_B", "HAND_L", "HAND_R")}
    # The bare picture only where the shears and arms were taken off; and not its own two arms, which hang beside the skirt.
    gone = cv2.GaussianBlur(cv2.dilate(np.maximum.reduce(list(m.values())), np.ones((15, 15), np.uint8)), (0, 0), 3)[..., None]
    y, x = np.mgrid[0:shape[0], 0:shape[1]]
    hang = ((y > 672) & ((x < 188) | (x > 532)))[..., None]
    bare = np.where(hang, still[:, 40:41], bare)
    plate = shadow(still * (1 - gone) + bare * gone)
    plate = grin(plate)
    # The blood on her apron, from another edit of the bare picture (q0.png): only what got darker and redder, only on the apron.
    clean, stained = rgb(SRC / "p0.png"), rgb(SRC / "q0.png")
    tint = np.clip((cv2.GaussianBlur(stained, (0, 0), 0.8) + 4) / (cv2.GaussianBlur(clean, (0, 0), 0.8) + 4), 0.05, 1.25)
    red = np.clip((tint[..., 0] - tint[..., 1] - 0.07) / 0.13, 0, 1)
    # Lower than it was painted, clear of her hands; and redder, since atlas.py takes half the colour out.
    tint = tint * np.array([1.12, 0.62, 0.62], np.float32); down = np.float32([[1, 0, -4], [0, 1, 105]])
    tint, red = (cv2.warpAffine(q, down, shape[::-1], borderValue=v) for q, v in ((tint, (1, 1, 1)), (red, 0)))
    plate = plate * (1 + (tint - 1) * (cv2.GaussianBlur(red, (0, 0), 1) * mask(APRON, shape, 3))[..., None])
    ramp = lambda c: lambda x: np.clip((x - c[0]) / (c[1] - c[0]), 0, 1)
    def over(base, layer): i, a = layer; a = a[..., None]; return base * (1 - a) + i * a
    def frame(o):
        shut = WIDE * (1 - o); f = plate
        f = over(f, turned(still, m["ARM_B"], -shut * HANDLE)); f = over(f, turned(still, m["BLADE_B"], -shut))
        f = over(f, turned(still, m["ARM_A"], shut * HANDLE)); f = over(f, turned(still, m["BLADE_A"], shut))
        f = over(f, turned(still, m["HAND_L"], -shut * HANDLE, ramp(CUFF_L)))
        return over(f, turned(still, m["HAND_R"], shut * HANDLE, ramp(CUFF_R)))
    with tempfile.TemporaryDirectory() as t:
        for i, o in enumerate(OPEN + [OPEN[0]]):
            Image.fromarray(frame(o).clip(0, 255).astype(np.uint8)).save(f"{t}/{i:03}.png")
        subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", "9", "-i", f"{t}/%03d.png", "-c:v", "libx264", "-crf", "8", "-pix_fmt", "yuv444p", str(OUT / "shears.mp4")], check=True)


if __name__ == "__main__":
    main()
