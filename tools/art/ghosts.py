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
    # At the window in the wall (breach/Breaches.kt, "floats"), after Salem's Lot: a boy who asks to be let in.
    "floats": (1024, 1024, 121, "quiet realistic ghost film still, a gaunt dead boy of eleven seen exactly from the front from the waist up, ash grey bloodless skin, cheeks sunken, deep black shadows in his eye sockets with a small cold glint of light in each eye, thin cracked dark lips in a faint knowing smile, dirty tousled dark hair, an old plain colorless nightshirt buttoned to the neck, both hands raised in front of his chest with the palms toward the camera and thin grey fingers bent as if resting against a pane of glass, his face lit dimly from below and one side, most of him in shadow, desaturated almost to black and white, realistic skin, natural child proportions, no makeup. The whole background is one flat plain bright chroma key green, nothing else in the picture."),
    # She hangs in the air above the player and leans down (core Haunt.ABOVE).
    "witch": (1024, 1024, 111, "35mm film photograph of a real haggard woman of forty bending far forward and down over the camera, seen from below, her face close to the lens and looking down into it with her chin tucked in, her body going away behind her. Her scalp is half bald with thin long wisps of pale straw hair hanging loose and blowing. Dead white skin, sunken cheeks, pale staring eyes with small pupils looking up from under her brow, a wide delighted closed-jaw grin with several teeth missing and the others brown and rotten. One arm in a dirty white blouse sleeve reaches down toward the lens, a real human hand with long dirty nails. High-buttoned dirty white blouse. Cold dim blue light, deep shadows, realistic skin with pores, natural human proportions. The whole background is one flat plain bright chroma key green, nothing else in the picture."),
    # The women of the Sight (core Haunt.WOMEN).
    "widow": (704, 1408, 101, "horror film still of a ghost of a gaunt old widow standing facing the camera, a long black lace mourning veil over her head and shoulders, high-collared black Victorian mourning dress to the ankles, sunken grey face with black empty eye sockets and thin lips drawn back from the teeth, both skeletal grey hands held in front of her waist, black buttoned boots" + GREEN),
    "bride": (704, 1408, 102, "horror film still of a ghost of an adult dead bride standing facing the camera, rotten yellowed high-necked long-sleeved lace wedding gown to the floor, torn veil, thin dirty blonde hair, waxen cracked skin, clouded white eyes, the jaw hanging open unnaturally low and black inside, withered flowers in one hand" + GREEN),
    "hands": (704, 1408, 105, "horror film still of a ghost of a gaunt middle-aged woman standing facing the camera, both her hands pressed flat over her whole face, very long thin grey fingers with black nails covering her eyes, nose and mouth completely, elbows held close to her body, lank dark grey hair, dead grey skin with dark veins, long plain dirty grey high-necked long-sleeved nightgown to the ankles, bare grey feet" + GREEN),
    "sewn": (704, 1408, 104, "horror film still of a ghost of an adult nurse standing facing the camera, an old-fashioned long 1910s nurse uniform with a long stained apron and a white cap, grey dead skin, both eyelids sewn shut with thick black thread, mouth crossed by black stitches, arms held a little away from her sides, long grey fingers, black shoes" + GREEN),
    # Made through the ComfyUI connector's image_from_text, then image_edit to turn the floor (and her clear chair) green.
    "creep": (1152, 896, 52, "horror film still of an emaciated dead old man crawling on all fours straight toward the camera, head low and lifted to stare into the lens, bald grey head, pale grey translucent skin with dark veins, completely black eyes, thin lips pulled back from grey teeth, ragged grey hospital gown, long thin arms reaching forward, bony shoulders, seen from the front at floor level" + GREEN),
    "sit": (896, 1152, 61, "horror film still of a ghost of a gaunt old woman sitting upright on an invisible seat, seen exactly from the front, knees together, both hands resting in her lap, sitting very straight and still, a long black mourning veil, high-collared black Victorian mourning dress to the ankles, grey bony hands, black buttoned boots side by side on the ground, no chair, nothing under her" + GREEN),
    # Scares of the later playthroughs (acts/Frights.kt).
    "back": (704, 1408, 91, "horror film still of a tall thin adult man standing with his back turned to the camera, seen exactly from behind, head bowed forward, thin grey hair, long shabby black funeral coat down to the ankles, arms hanging perfectly straight, grey bony hands, bare grey feet, face not visible at all" + GREEN),
    "sheet1": (896, 1152, 93, "photograph of an old armchair completely covered by one large white cotton dust sheet hanging to the floor, and under the sheet the unmistakable shape of a person sitting upright in the chair, head, shoulders, arms on the armrests and knees pressing through the cloth, no face, no skin visible, seen exactly from the front, cold dim light, desaturated, whole chair inside the picture with a margin, centred" + GREEN.split("full body")[0] + "perfectly flat plain bright chroma key green background, no shadow on the background"),
    "lilith": (704, 1408, 21, "horror film still of a very tall solemn adult woman of the night standing facing the camera, heavy layered floor-length robe of dark owl feathers and black wool closed up to the throat, long sleeves hiding her hands, long black hair parted round a still pale face with large round dark owl eyes, under the hem two large feathered owl feet with talons" + GREEN),
    "pazuzu": (704, 1408, 22, "horror film still of a gaunt ancient Mesopotamian wind demon standing facing the camera, a Neo-Assyrian cast bronze figure come to life, the head of a snarling dog with a short wrinkled muzzle and bared teeth, no beak, bulging deep set eyes under a heavy brow, short horns, lean scaled torso with ribs, long ragged fringed kilt, four feathered wings held close behind the body, one arm raised with the palm forward and one lowered, large eagle talons for feet, dark worn green brown patina" + GREEN),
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
