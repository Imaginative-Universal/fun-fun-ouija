"""The pictures of the last lessons, drawn by ComfyUI (Qwen-Image) into media/gen: python tools/art/last.py [name ...]"""
import json, sys, time, urllib.parse, urllib.request
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
HOST = "http://127.0.0.1:8188"
GREEN = ", full body, centred, whole figure in the picture, on a perfectly flat plain bright green background, no shadow"
PICS = {
    "soot_wrong": (1024, 1024, 5, "a small round ball of matted black hair with far too many wet white eyes of different sizes all staring forward, and a wide crooked human grin full of flat teeth, horror storybook ink and watercolour illustration" + GREEN),
    "back": (768, 1152, 6, "a tall gaunt monster standing upright seen from the front, its whole body long matted black fur, a bare white fox skull for a head with one dim red light in each eye socket, thin arms hanging to its knees ending in long fingers, nine thin ragged black tails spread behind it, drawn in scratchy black ink and dried red wash on burnt paper, horror illustration" + GREEN),
    "herself": (1024, 1328, 7, "a single dark grey and bone coloured statue of a tall hunched hooded figure in many heavy layers of tattered robes that reach the ground, a large white fox skull face under the hood, long sleeves hanging to the ground hiding the hands, nine thick fox tails raised behind it in a fan, solid massive shape, three-quarter view, standing, whole figure, plain light grey background, soft even light, highly detailed sculpture"),
    "pazuzu": (1024, 1328, 8, "a single ancient Mesopotamian cast bronze statuette of a standing wind demon, Neo-Assyrian style, snarling canine face with bulging deep set eyes and heavy brow, short horns, a thick suspension ring standing on top of the head, lean scaled torso with ribs, four feathered wings held close behind the body, one arm raised with the palm forward and one lowered, legs ending in large eagle talons, on a small square bronze base, dark worn green brown patina, solid massive compact shape, front view, whole figure, plain light grey background, soft even light, museum photograph, highly detailed sculpture"),
}


def call(path, data=None):
    r = urllib.request.Request(HOST + path, json.dumps(data).encode() if data is not None else None, {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(r, timeout=30))


names = sys.argv[1:] or list(PICS)
jobs = {}
for n in names:
    w, h, seed, text = PICS[n]
    g = json.loads((ROOT / "tools/art/qwen_image.json").read_text())
    g["6"]["inputs"]["text"] = text[0].upper() + text[1:]
    g["58"]["inputs"].update(width=w, height=h)
    g["3"]["inputs"]["seed"] = 7000 + seed + (int(time.time()) % 100000 * 10 if sys.argv[1:] else 0)
    g["60"]["inputs"]["filename_prefix"] = f"ouija_{n}"
    jobs[n] = call("/prompt", {"prompt": g})["prompt_id"]
end = time.time() + 400
for n, pid in jobs.items():
    while True:
        h = call(f"/history/{pid}").get(pid)
        if h and h["status"]["completed"]:
            break
        if h and h["status"]["status_str"] == "error" or time.time() > end:
            sys.exit(f"{n}: failed or not finished")
        time.sleep(1)
    im = next(i for o in h["outputs"].values() for i in o.get("images", []))
    (ROOT / f"media/gen/{n}.png").write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: im[k] for k in ("filename", "subfolder", "type")}), timeout=60).read())
    print(n, im["filename"])
