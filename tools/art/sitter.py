"""The room in the tall mirror, and who still sits in it: one of the last ones, at the board, with the empty chair facing him.

    python tools/art/sitter.py still <edit.png>   lays the edited picture (him put into media/ghost/parlour.png by image_edit)
                                                  exactly over the empty room -> media/ghost/parlour_sat.png, sitter.png (his part)
    python tools/art/footage.py sitter            he moves (Wan 2.2, first frame the same as the last)
    python tools/art/sitter.py sheet              media/ghost/sitter.mp4 -> assets/ghost/sitter.png + atlas.json
    python tools/art/sitter.py relief             the room with depth -> assets/breach/room.relief (for Kotlin's Relief)
"""
import json, struct, sys
from pathlib import Path
import cv2
import numpy as np
ROOT = Path(__file__).resolve().parents[2]
SRC, ASSETS = ROOT / "media/ghost", ROOT / "app/src/main/assets"
BOX = (596, 340, 1006, 955)             # his part of the room's picture, pixels
COLS, ROWS, CELL = 6, 4, (340, 510)
# The picture's camera, by eye from its own lines: where they run together, how long the lens, how high it stood, and how far in
# front of the glass that puts it (the player's own place).
VP, F, HIGH, AWAY = (690.0, 413.0), 1250.0, 1.35, 1.95
MID = 1.05                              # Behind.MID
GRID = 176
# Round him, the board and the chair before him, in the pixels of a cell.
HIS = [(135, 62), (190, 42), (244, 70), (238, 122), (278, 138), (314, 210), (334, 240), (334, 272), (222, 280), (222, 312), (288, 325), (290, 375), (300, 490), (200, 495), (140, 498), (70, 498),
       (62, 400), (58, 330), (78, 310), (68, 272), (40, 245), (48, 210), (95, 130), (140, 118)]
SEAT = 3.75                             # metres from the camera to him


def still(path):
    a = cv2.imread(str(SRC / "parlour.png")); h, w = a.shape[:2]
    b = cv2.resize(cv2.imread(path), (w, h), interpolation=cv2.INTER_CUBIC)
    ga, gb = (cv2.GaussianBlur(cv2.cvtColor(x, cv2.COLOR_BGR2GRAY), (0, 0), 2) for x in (a, b))
    m = np.full((h, w), 255, np.uint8); m[330:1024, 560:1010] = 0
    warp = np.eye(3, dtype=np.float32)
    cc, warp = cv2.findTransformECC(ga, gb, warp, cv2.MOTION_HOMOGRAPHY, (cv2.TERM_CRITERIA_EPS | cv2.TERM_CRITERIA_COUNT, 300, 1e-7), m, 5)
    b = cv2.warpPerspective(b, warp, (w, h), flags=cv2.INTER_CUBIC | cv2.WARP_INVERSE_MAP, borderMode=cv2.BORDER_REPLICATE)
    x0, y0, x1, y1 = BOX
    # The light of the two differs a little: brought together over what neither has him in.
    k = m > 0; gain = a[k].reshape(-1, 3).mean(0) / b[k].reshape(-1, 3).mean(0); b = np.clip(b * gain, 0, 255).astype(np.uint8)
    print("aligned %.4f, gain %s, left over %.1f of 255" % (cc, np.round(gain, 3), np.abs(a[k].astype(float) - b[k]).mean()))
    cv2.imwrite(str(SRC / "sitter.png"), b[y0:y1, x0:x1]); cv2.imwrite(str(SRC / "parlour_sat.png"), np.where(edge()[..., None] > 0, over(a, b), a))


def edge():
    """1 inside his part of the picture, falling to 0 at its border."""
    x0, y0, x1, y1 = BOX; e = np.zeros((1024, 1408), np.float32)
    e[y0 + 26:y1 - 26, x0 + 26:x1 - 26] = 1
    return cv2.GaussianBlur(e, (0, 0), 9)


def over(a, b): return (a + (b.astype(np.float32) - a) * edge()[..., None]).astype(np.uint8)


def sheet():
    """Every other frame of him, with the soft border, his colors mostly gone."""
    x0, y0, x1, y1 = BOX; e = edge()[y0:y1, x0:x1]
    # Only what he changed is his: the rest of the piece is the empty room's, and stays clear.
    bare = cv2.imread(str(SRC / "parlour.png"))[y0:y1, x0:x1].astype(np.float32); frames = []
    cap = cv2.VideoCapture(str(SRC / "sitter.mp4"))
    while True:
        ok, f = cap.read()
        if not ok: break
        frames.append(cv2.resize(f, (x1 - x0, y1 - y0), interpolation=cv2.INTER_AREA).astype(np.float32))
    n = COLS * ROWS; pick = [frames[int(i * (len(frames) - 1) / n)] for i in range(n)]
    # The film's colors are stronger than the still's: brought back to it, channel by channel.
    want = cv2.imread(str(SRC / "sitter.png")).astype(np.float32); fit = [np.polyfit(pick[0][..., c].ravel(), want[..., c].ravel(), 1) for c in range(3)]
    pick = [np.clip(np.dstack([np.polyval(fit[c], f[..., c]) for c in range(3)]), 0, 255) for f in pick]
    line = np.zeros(bare.shape[:2], np.float32); cv2.fillPoly(line, [np.int32(np.float32(HIS) * ((x1 - x0) / CELL[0], (y1 - y0) / CELL[1]))], 1.0)
    al = cv2.GaussianBlur(line, (0, 0), 5) * e
    # Gray where he is, and not the chair and the table before him.
    d = np.max([np.abs(cv2.GaussianBlur(f, (0, 0), 2) - cv2.GaussianBlur(bare, (0, 0), 2)).max(-1) for f in pick], 0)
    his = cv2.GaussianBlur((d > 26).astype(np.float32), (0, 0), 4)[..., None]
    W, H = CELL; out = np.zeros((ROWS * H, COLS * W, 4), np.uint8)
    for i, f in enumerate(pick):
        g = cv2.cvtColor(f.astype(np.uint8), cv2.COLOR_BGR2GRAY).astype(np.float32)[..., None]
        f = np.clip(f + his * (f * 0.35 + g * np.float32([0.70, 0.66, 0.62]) - f), 0, 255)
        c4 = cv2.resize(np.dstack([f, al * 255]).astype(np.float32), (W, H), interpolation=cv2.INTER_AREA)
        r, q = divmod(i, COLS); out[r * H:(r + 1) * H, q * W:(q + 1) * W] = c4.astype(np.uint8)
    cv2.imwrite(str(ASSETS / "ghost/sitter.png"), out, [cv2.IMWRITE_PNG_COMPRESSION, 9])
    p = ASSETS / "ghost/atlas.json"; info = json.loads(p.read_text()); info["sitter"] = {"cols": COLS, "rows": ROWS, "aspect": round(W / H, 4)}
    p.write_text(json.dumps(info)); print("sheet", out.shape, len(frames), "frames", (ASSETS / "ghost/sitter.png").stat().st_size // 1024, "KB")


def relief():
    """Depth-Anything's depth, brought to metres by the floor and the far wall, whose places the picture's own lines give."""
    import torch
    from PIL import Image
    from transformers import AutoImageProcessor, AutoModelForDepthEstimation
    name = "depth-anything/Depth-Anything-V2-Metric-Outdoor-Large-hf"
    img = Image.open(SRC / "parlour_sat.png").convert("RGB"); w, h = img.size
    with torch.no_grad():
        d = AutoModelForDepthEstimation.from_pretrained(name, local_files_only=True)(**AutoImageProcessor.from_pretrained(name, local_files_only=True)(images=img, return_tensors="pt")).predicted_depth
    d = torch.nn.functional.interpolate(d[None].float(), size=(h, w), mode="bicubic")[0, 0].numpy()
    yy, xx = np.mgrid[0:h, 0:w].astype(np.float32); wall = F * HIGH / (795 - VP[1])
    ground = F * HIGH / np.maximum(yy - VP[1], 1)
    floor = (yy > 845) & (xx > 300) & (xx < 580); back = (yy > 130) & (yy < 320) & (xx > 330) & (xx < 480)
    s = np.concatenate([d[floor], np.repeat(d[back], 3)]); t = np.concatenate([ground[floor], np.full(3 * back.sum(), wall)])
    k = np.polyfit(s, t, 1); z = np.polyval(k, d)
    print("fit", np.round(k, 3), "off by %.3f m on the floor, %.3f m on the wall" % (np.abs(z[floor] - ground[floor]).mean(), np.abs(z[back] - wall).mean()))
    z = np.clip(np.minimum(z, np.minimum(ground, wall)), 0.6, None)         # nothing under the floor or through the far wall
    body = np.zeros((h, w), np.float32); cv2.fillPoly(body, [np.int32([(x * 410 / 340 + BOX[0], y * 615 / 510 + BOX[1]) for x, y in HIS if y < 250])], 1.0)
    z = np.where((body > 0) & (z > SEAT), SEAT, z)                          # he sits before the wall, not on it
    z = np.where((ground < wall) & (z > ground - 0.13), ground, z)          # and the carpet is flat, for her to stand on
    z = np.where(z > wall - 0.10, np.minimum(wall, ground), z)
    nx = GRID; ny = round(nx * h / w); pts = np.zeros((ny + 1, nx + 1, 3), np.float32)
    small = cv2.resize(z.astype(np.float32), (nx + 1, ny + 1), interpolation=cv2.INTER_AREA)
    for j in range(ny + 1):
        for i in range(nx + 1):
            x, y, m = (i / nx * w - VP[0]) / F, (VP[1] - j / ny * h) / F, small[j, i]
            if j == ny: y *= 1.0; m = -HIGH / y if small[j, i] > 0.8 * HIGH / -y else m
            pts[j, i] = (x * m, y * m + HIGH - MID, AWAY - m)
        if j == ny: pts[j, :, 2] = np.maximum(pts[j, :, 2], 0.0); pts[j, :, 1] = -MID    # the carpet runs on to the glass
    with open(ASSETS / "breach/room.relief", "wb") as fh: fh.write(struct.pack("<ii", nx, ny)); fh.write(pts.astype("<f4").tobytes())
    Image.fromarray(np.uint8(np.clip((z - 1.5) / 3.2, 0, 1) * 255)).save(ROOT / "shots/room_depth.png")
    print("relief", nx, "x", ny, "z", pts[..., 2].min(), pts[..., 2].max())


if __name__ == "__main__":
    {"still": lambda: still(sys.argv[2]), "sheet": sheet, "relief": relief}[sys.argv[1]]()
