"""The woman with the wet hair on the stairs, seen from the side: one foot reaching down to the next tread, the other on
the last one or just leaving it. The treads she stands on are green like the ground, so that only she is left.

    python tools/art/steps.py draw [pose[:seed] ...]      ComfyUI (Qwen-Image) -> media/ghost/steps/<pose>_<seed>.png
    python tools/art/steps.py build                       SHEET -> app/src/main/assets/ghost/steps.png + atlas.json

Those in SHEET without a number are the same pictures changed by Qwen-Image-Edit (recipe image_edit): the hair over the
whole face, an arm put out, the head turned to the player. Her front foot stands in the same place in every cell.
"""
import json, sys, time, urllib.parse, urllib.request
from ghosts import HOST, ROOT, call
OUT = ROOT / "media/ghost/steps"
WHO = ("horror film still, strict side view in exact profile, facing left, of one gaunt tall adult woman ghost stepping down off a green wooden block, "
       "very long wet black hair hanging over her whole face and down her chest, long-sleeved high-necked stained white burial gown, its torn hem ending above the ankles so that both grey bare feet are plainly seen, long grey hands. ")
FEET = {
    "reach": "The block is behind her on the right and her rear foot still stands flat on top of it, that knee bent; her front leg is stretched forward and down past the edge of the block, the pointed toes of her front foot just touching the floor in front of the block, lower than the rear foot. ",
    "leave": "Her front foot already stands flat on the floor in front of the block, lower than the rear foot, with her weight on it; behind her on the right the toes of her rear foot are just leaving the top of the block, heel lifted high. ",
}
POSES = {
    "hover": "She balances on her rear leg, that foot flat on top of the green block and that knee bent, while her other leg is stretched out in front of her past the edge of the block, the whole foot hanging in empty air with the toes pointed straight down, like somebody testing cold water, not yet touching the floor. Head bowed, hair hanging forward over her face. ",
    "tall": FEET["reach"] + "She holds herself upright and stiff, head bowed, arms hanging straight down. ",
    "bowed": FEET["leave"] + "She is bent far over forward from the hips, back rounded and almost level, hair and arms hanging straight down toward the steps. ",
    "look": FEET["leave"] + "Her body stays in profile, upright, but her head is turned to face the camera, one wide pale eye staring out through the hair. ",
    "crook": FEET["reach"] + "She is bent over forward with a hunched back, and her head is twisted sideways to stare at the camera, black hollow eyes in a dead white face between curtains of wet hair. ",
    "claw": FEET["leave"] + "She leans forward, one long arm stretched out in front of her with spread bony fingers, head low between her shoulders. ",
    "sway": FEET["reach"] + "She leans back stiffly, head fallen forward on her chest, one hand trailing behind her, shoulders crooked. ",
}
GROUND = ("The block is as high as her shin. The block, the floor and the wall are all the same perfectly flat plain bright chroma key green. "
          "Full body from head to feet inside the picture with a margin, camera level at hip height, photorealistic, cold dim light from above, desaturated, sharp detail of wet hair and cloth, no staircase, no banister, no shadow, no text")

# unseen/Stairs.kt knows these by number: the last two look at the player.
SHEET = ["veiled", "curtain", "claw", "bowed_1", "tall_2", "crook_2", "stare", "twist"]
# Metres a cell shows across and up, her sole at the bottom in the middle; and a metre in pixels of the pictures.
WIDE, HIGH, METRE = 1.28, 1.90, 690.0
# Where her sole is, for those that brought some of the block along; and the faces that stay in the dark under the hair
# (middle and half size, in parts of a cell).
SOLE = {"bowed_1": 1114, "twist": 1270}
DARK = {"veiled": (0.42, 0.135, 0.075, 0.075), "claw": (0.39, 0.15, 0.08, 0.075), "bowed_1": (0.30, 0.31, 0.085, 0.07), "tall_2": (0.42, 0.155, 0.075, 0.075)}


def build():
    import numpy as np
    from PIL import Image, ImageFilter
    from scipy import ndimage as nd
    from atlas import OUT as GHOST, key, linen
    cw, ch = 512, round(512 * HIGH / WIDE)
    sheet = Image.new("RGBA", (cw * 4, ch * 2))
    for i, n in enumerate(SHEET):
        im = Image.open(OUT / f"{n}.png").convert("RGB")
        im = im.resize((1024, round(im.height * 1024 / im.width)), Image.LANCZOS)
        c, a = key(im)
        lab, k = nd.label(a > 0.4)
        a = a * nd.binary_dilation(lab == 1 + np.argmax(nd.sum(a > 0.4, lab, range(1, k + 1))), iterations=6)
        c = linen(c)
        foot = SOLE.get(n) or np.where((a > 0.5).sum(1) > 8)[0].max()
        a = a * np.clip((foot + 2 - np.arange(a.shape[0])) / 4, 0, 1)[:, None]
        x = np.where((a[foot - 24:foot] > 0.5).any(0))[0].mean()
        print(f"{n:9} sole {foot} at {x:.0f}, crown {np.where((a > 0.5).any(1))[0].min()}, from {np.where((a > 0.5).any(0))[0].min()} to {np.where((a > 0.5).any(0))[0].max()}")
        # Under the edge the colour goes on outward, so that no green fringe is sampled.
        w = (a > 0.6).astype(np.float32)
        blur = lambda q: np.stack([nd.gaussian_filter(q[..., j], 4) for j in range(q.shape[2])], -1)
        fill = blur(c * w[..., None]) / np.maximum(blur(w[..., None]), 0.02)
        c = np.where(a[..., None] > 0.92, c, np.clip(fill, 0, 1))
        rgba = Image.fromarray((np.dstack([c, a]) * 255).clip(0, 255).astype(np.uint8))
        s = METRE
        box = (x - WIDE / 2 * s, foot + 3 - HIGH * s, x + WIDE / 2 * s, foot + 3)
        cell = np.asarray(rgba.transform((cw, ch), Image.EXTENT, box, Image.BICUBIC)).astype(np.float32)
        if n in DARK:
            u, v, ru, rv = DARK[n]
            y, x = np.mgrid[0:ch, 0:cw]
            d = np.hypot((x / cw - u) / ru, (y / ch - v) / rv)
            cell[..., :3] *= (0.10 + 0.90 * np.clip((d - 0.75) / 0.5, 0, 1))[..., None]
        sheet.paste(Image.fromarray(cell.astype(np.uint8)), (i % 4 * cw, i // 4 * ch))
    sheet.save(GHOST / "steps.png")
    info = json.loads((GHOST / "atlas.json").read_text())
    info["steps"] = {"cols": 4, "rows": 2, "aspect": round(cw / ch, 4)}
    (GHOST / "atlas.json").write_text(json.dumps(info))
    print(sheet.size, f"{(GHOST / 'steps.png').stat().st_size / 1e6:.1f} MB")


if __name__ == "__main__" and sys.argv[1] == "build":
    build()
elif __name__ == "__main__":
    OUT.mkdir(parents=True, exist_ok=True)
    jobs = {}
    for a in sys.argv[2:] or [f"{p}:{s}" for p in POSES for s in (1, 2)]:
        p, s = (a.split(":") + ["1"])[:2]
        g = json.loads((ROOT / "tools/art/qwen_image.json").read_text())
        g["6"]["inputs"]["text"] = WHO[0].upper() + WHO[1:] + POSES[p] + GROUND
        g["58"]["inputs"].update(width=1024, height=1408)
        g["3"]["inputs"]["seed"] = 9400 + int(s)
        g["60"]["inputs"]["filename_prefix"] = f"ouija_step_{p}"
        jobs[f"{p}_{s}"] = call("/prompt", {"prompt": g})["prompt_id"]
    for n, pid in jobs.items():
        while not (h := call(f"/history/{pid}").get(pid)) or not h["status"]["completed"]:
            if h and h["status"]["status_str"] == "error":
                sys.exit(f"{n}: failed")
            time.sleep(0.5)
        im = next(i for o in h["outputs"].values() for i in o.get("images", []))
        (OUT / f"{n}.png").write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: im[k] for k in ("filename", "subfolder", "type")}), timeout=60).read())
        print(n, flush=True)
