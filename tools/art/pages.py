"""The grimoire's pages, drawn by ComfyUI (Qwen-Image), aged and trimmed here.

    python tools/art/pages.py submit [N ...]    queue pictures (all, or only those numbers)
    python tools/art/pages.py build             wait for them, then write app/src/main/assets/grimoire/NN.jpg

Two pages to a spread, left then right. Page 3 is left bare: the game writes the player's name on it.
"""
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

import numpy as np
from PIL import Image, ImageFilter

ROOT = Path(__file__).resolve().parents[2]
HOST = "http://127.0.0.1:8188"
SRC = ROOT / "media/grimoire"
JOBS = SRC / "jobs.json"
OUT = ROOT / "app/src/main/assets/grimoire"
W, H = 720, 1008
# No word for a book here: "grimoire" and "page" drew pictures of open books.
STYLE = (", antique pen and ink engraving, brown ink and a little dark red ink, fine hatching, flat monochrome scan, drawn in the middle of one sheet of "
         "plain yellowed parchment that fills the whole picture to every edge, wide empty margins, rows of small cramped illegible handwriting under the drawing")
BARE = "flat even texture of old yellowed parchment, completely empty, faint brown stains, fills the whole picture to every edge, no writing, no drawing"
PAGES = [
    "a large magic circle of two concentric rings with small strange signs between them, a tiny robed figure standing safely in the middle holding a candle",
    "a large triangle with small strange signs along its three sides, inside the triangle a tiny person sits at a small table, seen from above",
    "a cross-section of an ordinary house with a pitched roof and lit windows, and under it room below room below room, going down in the dark to the bottom of the page",
    "blank parchment with no drawing and no writing, only stains and faint ruled lines",
    "three drawings one above another: a small round black creature with two eyes, a very tall thin faceless figure standing outside a window, and a sky with a great hole in it",
    "an enormous black hole in the sky over tiny rooftops, countless thin threads hanging down from it to every house, rings of small closed eyes around the hole",
    "a round seal drawn in dark red ink: a nine-pointed star inside two rings, a fox's head with one open eye at the centre",
    "a closed heavy wooden door covered in paper charms, a thin line of red light along its edge, small handprints on the parchment around it",
]


def call(path, data=None):
    r = urllib.request.Request(HOST + path, json.dumps(data).encode() if data is not None else None, {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(r, timeout=30))


def submit(only):
    SRC.mkdir(parents=True, exist_ok=True)
    jobs = json.loads(JOBS.read_text()) if JOBS.exists() else {}
    for n, text in enumerate(PAGES):
        key = f"{n:02d}"
        if only and str(n) not in only and key not in only:
            continue
        g = json.loads((ROOT / "tools/art/qwen_image.json").read_text())
        g["6"]["inputs"]["text"] = BARE if n == 3 else text[0].upper() + text[1:] + STYLE
        g["58"]["inputs"].update(width=832, height=1168)
        g["3"]["inputs"]["seed"] = 4200 + n + (int(time.time()) % 100000 * 100 if only else 0)
        g["60"]["inputs"]["filename_prefix"] = f"ouija_page_{key}"
        jobs[key] = call("/prompt", {"prompt": g})["prompt_id"]
        (SRC / f"{key}.png").unlink(missing_ok=True)
    JOBS.write_text(json.dumps(jobs, indent=1))
    print("queued", len(only) or len(PAGES))


def build():
    OUT.mkdir(parents=True, exist_ok=True)
    jobs = json.loads(JOBS.read_text())
    end = time.time() + 540
    for key, pid in jobs.items():
        f = SRC / f"{key}.png"
        while not f.exists():
            h = call(f"/history/{pid}").get(pid)
            if h and h["status"]["status_str"] == "error":
                sys.exit(f"page {key}: the job failed")
            if h and h["status"]["completed"]:
                im = next(i for o in h["outputs"].values() for i in o.get("images", []))
                f.write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: im[k] for k in ("filename", "subfolder", "type")}), timeout=60).read())
                break
            if time.time() > end:
                sys.exit(f"page {key}: not finished")
            time.sleep(1)
        im = Image.open(f).convert("RGB")
        m = round(im.width * 0.05)
        a = np.asarray(im.crop((m, m, im.width - m, im.height - m)).resize((W, H), Image.LANCZOS)).astype(np.float32)
        # One parchment for the whole book: each page's own paper is brought to the same colour, and the edges darken.
        paper = np.percentile(a.reshape(-1, 3), 80, axis=0)
        a *= np.array([206, 182, 138]) / paper
        y, x = np.mgrid[0:H, 0:W]
        d = np.minimum(np.minimum(x, W - 1 - x), np.minimum(y, H - 1 - y)) / 90
        a *= (0.62 + 0.38 * np.clip(d, 0, 1) ** 0.6)[..., None]
        Image.fromarray(a.clip(0, 255).astype(np.uint8)).filter(ImageFilter.UnsharpMask(1.2, 60, 2)).save(OUT / f"{key}.jpg", quality=90)
    print("built", len(jobs))


if __name__ == "__main__":
    submit(sys.argv[2:]) if sys.argv[1] == "submit" else build()
