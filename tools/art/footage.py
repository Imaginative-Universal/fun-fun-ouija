"""Moving pictures of the figures: each still from ghosts.py brought to life by Wan 2.2 through ComfyUI, first frame the
same as the last, so that it loops.

    python tools/art/footage.py [name ...]      writes media/ghost/<name>.mp4
"""
import io, json, sys, time, urllib.parse, urllib.request, uuid
from pathlib import Path
from PIL import Image
sys.path.insert(0, str(Path(__file__).parent))
from ghosts import HOST, OUT, ROOT, call
STILL = " The camera is locked off and does not move. The background stays perfectly flat plain bright green. Photorealistic horror film."
# name: (still, width, height, frames, motion)
CLIPS = {
    # Her face is never lit here: it stays black under the hair. "near" is the same woman when she is all but upon the player.
    "tall": ("tall", 512, 1120, 49, "The ghost woman stands and sways very slowly, her shoulders lift with a slow breath, long wet black hair and gown stir as if under water, her fingers curl and uncurl. Her face stays completely hidden in black shadow under the hair." + STILL),
    "near": ("near", 512, 1120, 49, "The ghost woman stares straight into the camera without blinking from under her wet hair, her head tilts slowly with small jerks, her black mouth opens far too wide and closes again, wet hair stirs." + STILL),
    "walk": ("tall", 512, 1120, 49, "Her face stays completely hidden in black shadow under the hair. The ghost woman walks slowly straight toward the camera on the spot with stiff dragging steps, first one bare foot and then the other stepping forward, knees lifting under the gown, hips and shoulders lurching, arms hanging, hair swinging." + STILL),
    "old": ("old", 560, 1120, 49, "The old man ghost's jaw slowly opens wider and closes, his head tilts in small jerks from side to side, his bony fingers twitch, his white hair drifts." + STILL),
    "veil": ("veil", 560, 1120, 49, "The shrouded figure writhes slowly inside the wet cloth, the face pushes forward against it screaming and sinks back, the torn cloth drifts." + STILL),
    "bent": ("bent", 560, 1120, 49, "The ghost woman's broken head rolls slowly on her shoulder with sudden small jerks, her body sways, her fingers spread, her hair swings." + STILL),
    "witch": ("witch", 720, 720, 49, "The witch hangs in the air above the camera and stares down into it, her grin slowly stretches wider, her head tilts to one side with a small jerk and back, her thin hair drifts as if under water, her long bony fingers open and close toward the camera." + STILL),
    "floats": ("floats", 720, 720, 49, "The dead boy stares into the camera without blinking, smiling faintly. The fingers of one hand slowly scratch down an invisible pane of glass in front of him, lift, and scratch down again. His hair drifts as if under water, his head tilts slowly to one side and back." + STILL),
    # The women of the Sight.
    "widow": ("widow", 560, 1120, 49, "The dead old widow stands perfectly still and stares into the camera, only her head turns very slowly a little to one side with small jerks and back, her bony fingers close and open, her long black lace veil stirs as if under water." + STILL),
    "bride": ("bride", 560, 1120, 49, "The dead bride's jaw slowly drops far too low, hangs, and closes again, her head tips in small sudden jerks, her shoulders lift with a slow breath, the torn veil and gown drift." + STILL),
    "hands": ("hands", 560, 1120, 49, "The ghost woman stands still. Her hands stay pressed on her face the whole time and never leave it. Two fingers slowly part a little, and through the gap one wide black eye stares into the camera without blinking, then the fingers close again. Her shoulders shake once, her hair and nightgown stir." + STILL),
    "sewn": ("sewn", 560, 1120, 49, "The nurse ghost with her eyes sewn shut turns her head slowly from side to side as if listening for the camera, with small sudden jerks, her stitched mouth strains to open, her fingers spread." + STILL),
    "lilith": ("lilith", 560, 1120, 49, "The robed owl woman stands almost perfectly still and watches the camera, her head turns slowly a little too far to one side and back again, the feathers of her robe stir in a faint wind." + STILL),
    "pazuzu": ("pazuzu", 560, 1120, 49, "The bronze winged demon stands watching the camera, its four wings open a little and close, its lopsided eyes never blink, its jaw slowly gapes wider and closes, its head tilts very slightly, its face stays the same dark bronze in the same dim light, its chest lifts with a slow breath, the fringe of its kilt blows in a wind." + STILL),
    "crawl": ("crawl", 960, 752, 49, "The ghost woman crawls on the spot toward the camera, hand over hand, shoulders rolling, hair swaying, with sudden jerks, staring into the camera." + STILL),
    "creep": ("creep", 960, 752, 49, "The dead old man crawls on the spot toward the camera, hand over hand, his bony shoulders rolling, his head jerking suddenly from side to side, staring into the camera, his jaw opening and closing." + STILL),
    # The wet-haired woman's crawl (crawl.png, turned into another with image_edit): she is not in the house before the stairs.
    "shroud": ("shroud", 960, 752, 49, "The hooded ghost in the grey shroud crawls on the spot toward the camera, hand over hand, shoulders rolling, the torn wet cloth swaying, the head jerking suddenly to one side and back, the mouth opening wider in a scream and closing, staring into the camera." + STILL),
    # old.png turned to the side with image_edit: he crosses the room, he does not come nearer.
    "pace": ("pace", 560, 1120, 49, "Side view. The dead old man walks to the right on the spot, as on a treadmill, with slow stiff steps: the back leg swings forward and the front leg goes back, two whole steps, knees lifting under the robe, arms hanging and swinging a little, his head pushed forward, his long white hair swaying. He stays in the middle of the picture." + STILL),
    "boy": ("boy", 720, 720, 49, "The drowned boy stares straight up into the camera without blinking. His mouth slowly closes, stays closed a moment, then opens very wide again as he mews like a cat. His head tilts to one side with a small jerk and back. The little bell on his collar trembles." + STILL),
    "sit": ("sit", 576, 736, 49, "The dead old woman sits perfectly upright and still with her skeletal hands in her lap, her head turns very slowly a little to one side and back to stare straight into the camera, her bony fingers twitch, her black veil stirs in a faint draught, her chest does not move." + STILL),
    # Asked for after Trilogy of Terror (1975): an invented woman, what was in the poppet in her now.
    "squat": ("squat", 768, 768, 49, "The possessed woman squats and never gets up. Only her right arm moves: her fist lifts the big knife straight up a hand's breadth and stabs its point straight down into the floor, and again, slowly and evenly, like a clock. Her stare and her fixed grin never change, her head tips slowly to one side with a small jerk and back." + STILL),
    # Not a cut-out: a piece of the room's own picture (tools/art/sitter.py), with him in it.
    "sitter": ("sitter", 512, 768, 49, "The dead old man sits at the table with his head bowed. Only his hands move: his fingertips slowly slide across the board to one side and slowly back, his head follows them down with one small stiff jerk, his shoulders lift with one slow breath. The chair in front of him, the table, the lamp and the room stay perfectly still. The camera is locked off and does not move. Photorealistic horror film."),
    "face": ("face", 720, 720, 81, "The dead woman stares straight into the camera without blinking, then her head tilts slowly, her black mouth opens far too wide in a silent scream, and closes again. Wet hair moves. The camera does not move. The background stays black. Photorealistic horror film."),
}


def upload(path):
    b = uuid.uuid4().hex
    buf = io.BytesIO()
    Image.open(path).convert("RGB").save(buf, "PNG")
    body = (f'--{b}\r\nContent-Disposition: form-data; name="image"; filename="ouija_{Path(path).name}"\r\nContent-Type: image/png\r\n\r\n').encode() + buf.getvalue() + \
           (f'\r\n--{b}\r\nContent-Disposition: form-data; name="overwrite"\r\n\r\ntrue\r\n--{b}--\r\n').encode()
    r = urllib.request.Request(HOST + "/upload/image", body, {"Content-Type": f"multipart/form-data; boundary={b}"})
    return json.load(urllib.request.urlopen(r, timeout=60))["name"]


if __name__ == "__main__":
    for name in sys.argv[1:] or list(CLIPS):
        still, w, h, frames, text = CLIPS[name]
        pic = upload(OUT / f"{still}.png")
        g = json.loads((ROOT / "tools/art/wan_flf.json").read_text(encoding="utf-8"))
        for n in g.values():
            c, i = n["class_type"], n["inputs"]
            if c == "LoadImage":
                i["image"] = pic
            if c == "ImageScale":
                i.update(width=w, height=h)
            if c == "WanFirstLastFrameToVideo":
                i.update(width=w, height=h, length=frames)
            if "noise_seed" in i:
                i["noise_seed"] = 77 if len(sys.argv) < 2 else int(time.time())
            if "filename_prefix" in i:
                i["filename_prefix"] = f"ouija_clip_{name}"
        g["6"]["inputs"]["text"] = text
        t0 = time.time()
        pid = call("/prompt", {"prompt": g})["prompt_id"]
        while True:
            x = call(f"/history/{pid}").get(pid)
            if x and x["status"]["completed"]:
                break
            if x and x["status"]["status_str"] == "error" or time.time() > t0 + 900:
                print(name, "failed", flush=True); break
            time.sleep(2)
        else:
            continue
        for o in (x or {}).get("outputs", {}).values():
            for v in [q for k in ("images", "videos", "gifs") for q in o.get(k, [])]:
                (OUT / f"{name}.mp4").write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: v[k] for k in ("filename", "subfolder", "type")}), timeout=120).read())
                print(name, v["filename"], f"{time.time() - t0:.0f} s", flush=True)
