"""Pictures for the realistic figures, the window, the book and the rest, drawn by ComfyUI (Qwen-Image).

    python tools/art/ghosts.py [name ...]      writes media/ghost/<name>.png
"""
import json, sys, time, urllib.parse, urllib.request
from pathlib import Path
ROOT = Path(__file__).resolve().parents[2]
HOST = "http://127.0.0.1:8188"
OUT = ROOT / "media/ghost"
OUT.mkdir(parents=True, exist_ok=True)
GREEN = (", photorealistic, shot on a cinema camera, cold dim light from above, desaturated, sharp detail of wet hair and cloth, full body from head to feet, "
         "centred, feet near the bottom edge, standing on nothing, perfectly flat plain bright chroma key green background, no shadow on the background")
PICS = {
    "tall": (704, 1408, 11, "horror film still of a very tall gaunt adult woman ghost standing facing the camera, long wet black hair hanging over her whole face, long stained white burial gown to the ankles, long grey arms hanging, bare grey feet" + GREEN),
    "old": (704, 1408, 12, "horror film still of a gaunt old man ghost standing facing the camera, sunken black eye sockets, mouth hanging open too wide, thin white hair, dark funeral kimono, grey papery skin, long bony hands" + GREEN),
    "veil": (704, 1408, 13, "horror film still of a thin figure ghost standing facing the camera, completely wrapped in a rotting translucent grey shroud pulled tight over a screaming face, the cloth dripping wet, only the bare feet showing" + GREEN),
    "bent": (704, 1408, 14, "horror film still of an adult ghost woman standing facing the camera with her neck broken and her head lying sideways on her shoulder, one wide white eye staring through wet black hair, pale cracked skin, torn black mourning dress" + GREEN),
    # Made through the ComfyUI connector's image_from_text, then image_edit to turn the floor (and her clear chair) green.
    "creep": (1152, 896, 52, "horror film still of an emaciated dead old man crawling on all fours straight toward the camera, head low and lifted to stare into the lens, bald grey head, pale grey translucent skin with dark veins, completely black eyes, thin lips pulled back from grey teeth, ragged grey hospital gown, long thin arms reaching forward, bony shoulders, seen from the front at floor level" + GREEN),
    "sit": (896, 1152, 61, "horror film still of a ghost of a gaunt old woman sitting upright on an invisible seat, seen exactly from the front, knees together, both hands resting in her lap, sitting very straight and still, a long black mourning veil, high-collared black Victorian mourning dress to the ankles, grey bony hands, black buttoned boots side by side on the ground, no chair, nothing under her" + GREEN),
    # Scares of the later playthroughs (acts/Frights.kt).
    "back": (704, 1408, 91, "horror film still of a tall thin adult man standing with his back turned to the camera, seen exactly from behind, head bowed forward, thin grey hair, long shabby black funeral coat down to the ankles, arms hanging perfectly straight, grey bony hands, bare grey feet, face not visible at all" + GREEN),
    "sheet1": (896, 1152, 93, "photograph of an old armchair completely covered by one large white cotton dust sheet hanging to the floor, and under the sheet the unmistakable shape of a person sitting upright in the chair, head, shoulders, arms on the armrests and knees pressing through the cloth, no face, no skin visible, seen exactly from the front, cold dim light, desaturated, whole chair inside the picture with a margin, centred" + GREEN.split("full body")[0] + "perfectly flat plain bright chroma key green background, no shadow on the background"),
    "lilith": (704, 1408, 21, "horror film still of a very tall solemn adult woman of the night standing facing the camera, heavy layered floor-length robe of dark owl feathers and black wool closed up to the throat, long sleeves hiding her hands, long black hair parted round a still pale face with large round dark owl eyes, under the hem two large feathered owl feet with talons" + GREEN),
    "pazuzu": (704, 1408, 22, "horror film still of a gaunt ancient Mesopotamian wind demon standing facing the camera, a Neo-Assyrian cast bronze figure come to life, the head of a snarling dog with a short wrinkled muzzle and bared teeth, no beak, bulging deep set eyes under a heavy brow, short horns, lean scaled torso with ribs, long ragged fringed kilt, four feathered wings held close behind the body, one arm raised with the palm forward and one lowered, large eagle talons for feet, dark worn green brown patina" + GREEN),
    # Buer is put together from two: the face stays upright while the legs go round it. Cut out with cutout.py into assets/buer.
    "buer_face": (1024, 1024, 23, "horror film still of the huge head of an ancient demon lion seen exactly from the front, perfectly symmetrical, only the head with a very full thick round dark brown mane on all sides, grave old amber eyes looking straight into the camera, closed mouth, old scars, matted fur, no ornaments, no halo, no body, whole mane inside the picture with a margin, photorealistic, even soft light, desaturated, centred, perfectly flat uniform bright chroma key green background, no shadow, no vignette, no floor"),
    "buer_leg": (704, 1408, 24, "a single hairy satyr leg, costume prop, one leg only, isolated, standing upright seen from the side, broad shaggy thigh at the very top ending in loose fur, bent backward hock in the middle, black cloven hoof at the bottom, long matted dark brown fur all the way down, no body, no tail, no second leg, no wounds, no blood, whole leg inside the picture with a margin, photorealistic, even soft light, desaturated, centred, perfectly flat uniform bright chroma key green background, no shadow, no vignette, no floor"),
    "plain": (1792, 896, 27, "wide panoramic matte painting of a vast empty grass plain at night under a huge dark sky, perfectly level straight horizon, last dull ember red glow low along the horizon fading up smoothly into deep blue black, low mist lying on far dark grass, faint far standing stones, no moon, no stars, no people, no trees, no road, very dark, muted, soft film grain, no text"),
    "inugami": (896, 1120, 26, "horror film still of the severed floating head of a huge starved black dog seen exactly from the front, perfectly symmetrical, gaunt skull under thin matted black fur, torn pointed ears, small sunken amber eyes looking straight into the camera, lips drawn back from long yellowed teeth, ragged smoke where the neck would be, no body, no collar, no blood, whole head with both ears inside the picture with a margin, photorealistic, even soft light, desaturated, centred, perfectly flat uniform bright chroma key green background, no shadow, no vignette, no floor"),
    "parlour": (1408, 1024, 25, "an ordinary small living room in the evening seen straight on from the far side of a table, one warm lamp lit, an empty wooden chair pulled out facing the camera at eye level in the middle, bookshelf and curtained window behind, a half open door on the left, nobody there, quiet, slightly too still, photograph, 35mm film grain, no people, no text, no mirror"),
    # The eye behind the wall (eye.py): the ball whole, as a maker of glass eyes would photograph it, and the skin of its lids.
    "eyeball": (1328, 1328, 31, "extreme macro photograph of one complete isolated human eyeball, a hyperrealistic medical ocular prosthesis, perfectly round sphere seen exactly from the front and centred, the whole ball visible with a margin, pale washed out grey blue iris with intricate fibrous crypts and a dark limbal ring, small round black pupil exactly in the middle, yellowish wet sclera, severely bloodshot with many fine branching red capillaries creeping in from the edges towards the iris, jaundiced patches, completely even shadowless light, no highlights, no reflections, no eyelids, no skin, no lashes, plain pure black background, 100mm macro lens, razor sharp"),
    "eyeball2": (1328, 1328, 32, "extreme macro photograph of one complete isolated human eyeball, a hyperrealistic medical ocular prosthesis, perfectly round sphere seen exactly from the front and centred, the whole ball visible with a margin, pale washed out grey blue iris with intricate fibrous crypts and a dark limbal ring, small round black pupil exactly in the middle, yellowish wet sclera, severely bloodshot with many fine branching red capillaries creeping in from the edges towards the iris, jaundiced patches, completely even shadowless light, no highlights, no reflections, no eyelids, no skin, no lashes, plain pure black background, 100mm macro lens, razor sharp"),
    "iris": (1328, 1328, 33, "extreme macro photograph of a real human iris filling the picture, seen exactly from the front, perfectly round and centred, very pale grey blue with a thin rust brown ring round the pupil, deep fibrous crypts and furrows, dark limbal ring, small round black pupil exactly in the middle, white of the eye only in the corners, ring flash light, razor sharp, scientific iridology photograph, no eyelids, no lashes"),
    "redeye": (1536, 1152, 35, "clinical ophthalmology photograph of a real human eye with severe conjunctivitis, slit lamp camera, the eyelids pulled very wide open so that the white of the eye shows all round the iris, the whole white diffusely pink and red with hundreds of very fine thin hair-like tangled capillaries of different depths, some sharp some blurred, matte, pale grey blue iris, small pupil, looking straight into the camera, unretouched medical photograph, textbook, flat light"),
    "redeye2": (1536, 1152, 36, "clinical ophthalmology photograph of a real human eye with severe conjunctivitis, slit lamp camera, the eyelids pulled very wide open so that the white of the eye shows all round the iris, the whole white diffusely pink and red with hundreds of very fine thin hair-like tangled capillaries of different depths, some sharp some blurred, matte, pale grey blue iris, small pupil, looking straight into the camera, unretouched medical photograph, textbook, flat light"),
    "skin": (1536, 1024, 37, "seamless photogrammetry texture scan of thin aged human skin, perfectly flat, seen straight on, fills the whole picture, fine criss-cross creases mostly horizontal, pores, mottled pink grey and faint violet, tiny broken capillaries, matte, completely even shadowless light, albedo map, no folds, no face, no eye, no hair"),
    "skin2": (1536, 1024, 38, "macro photograph of wrinkled thin aged human eyelid skin, stretched flat, fills the whole picture edge to edge, many fine parallel horizontal wrinkles, pores, mottled reddish violet grey, matte, even soft light, no eye, no lashes, no hair, no veins"),
    "crawl": (1152, 896, 15, "horror film still of an adult ghost woman crawling toward the camera on her hands and bare feet, long wet black hair trailing to the ground, one eye visible, long dirty white gown, elbows bent the wrong way, photorealistic, cold dim light, desaturated, whole body in the picture, perfectly flat plain bright chroma key green background, no shadow"),
    "face": (1024, 1024, 16, "horror film still, extreme close up of a dead pale adult woman's face looking straight into the camera through wet black hair, wide clouded eyes, cracked grey skin, black mouth slightly open, photorealistic, very dark, black background"),
    "night": (1408, 1024, 17, "a dead winter forest at night, bare black trees in drifting fog, faint cold moonlight low between the trunks, a narrow path leading away, very dark, deep shadows, nobody there, wide landscape photograph, 35mm film grain"),
    "leather": (1024, 1408, 18, "flat top-down orthographic photograph of the front cover of an ancient grimoire filling the whole picture edge to edge, cracked dark brown-black leather with deep tooled borders, an embossed nine-pointed star inside two rings in the middle, worn and stained, tarnished raised ornament, even soft light, highly detailed texture, no background, no text"),
    "veins": (1024, 1024, 19, "branching network of thin black blood veins growing upward from the bottom edge, spreading into many fine tapering capillaries, organic, medical illustration, pure black ink on a pure white background, high contrast, flat"),
}


def call(path, data=None):
    r = urllib.request.Request(HOST + path, json.dumps(data).encode() if data is not None else None, {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(r, timeout=30))


if __name__ == "__main__":
    names = sys.argv[1:] or list(PICS)
    jobs = {}
    for n in names:
        w, h, seed, text = PICS[n]
        g = json.loads((ROOT / "tools/art/qwen_image.json").read_text())
        g["6"]["inputs"]["text"] = text[0].upper() + text[1:]
        g["58"]["inputs"].update(width=w, height=h)
        g["3"]["inputs"]["seed"] = 9000 + seed + (int(time.time()) % 100000 * 10 if sys.argv[1:] else 0)
        g["60"]["inputs"]["filename_prefix"] = f"ouija_{n}"
        jobs[n] = call("/prompt", {"prompt": g})["prompt_id"]
    end = time.time() + 560
    for n, pid in jobs.items():
        while True:
            h = call(f"/history/{pid}").get(pid)
            if h and h["status"]["completed"]:
                break
            if h and h["status"]["status_str"] == "error" or time.time() > end:
                sys.exit(f"{n}: failed or not finished")
            time.sleep(1)
        im = next(i for o in h["outputs"].values() for i in o.get("images", []))
        (OUT / f"{n}.png").write_bytes(urllib.request.urlopen(HOST + "/view?" + urllib.parse.urlencode({k: im[k] for k in ("filename", "subfolder", "type")}), timeout=60).read())
        print(n, im["filename"], flush=True)
