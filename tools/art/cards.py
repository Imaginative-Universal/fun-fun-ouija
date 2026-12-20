"""The tarot deck: 23 faces and a back, drawn by ComfyUI (Qwen-Image), framed and titled here.

    python tools/art/cards.py submit [NN ...]    queue pictures (all, or only those numbers; "back" for the back)
    python tools/art/cards.py build              wait for them, then write app/src/main/assets/tarot/NN.jpg and back.jpg

qwen_image.json is the API form of the image_from_text recipe.
"""
import json
import sys
import time
import urllib.parse
import urllib.request
from pathlib import Path

from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parents[2]
HOST = "http://127.0.0.1:8188"
SRC = ROOT / "media/tarot"
JOBS = SRC / "jobs.json"
OUT = ROOT / "app/src/main/assets/tarot"
STYLE = (", antique hand-coloured woodcut tarot card illustration, thick black carved lines, aged cream paper, limited palette of "
         "brick red, ochre, dusty indigo and black, flat colour, single centred composition filling the picture, no text, no letters, no numbers, no border")
CARDS = [
    ("0", "THE FOOL", "a cheerful traveller with a smooth blank visor strapped over the eyes, stepping off the edge of a cliff with one hand held out in front, a small white dog pulling at their coat"),
    ("I", "THE MAGICIAN", "a robed magician behind a table, one arm raised with a wand, the other pointing down, a cup, a coin, a knife and a candle on the table"),
    ("II", "THE HIGH PRIESTESS", "a solemn seated priestess in heavy robes wearing a white fox mask with red markings, between one black pillar and one white pillar, a small bell at her neck, a veil behind her"),
    ("III", "THE EMPRESS", "a crowned empress in a flowing gown on a cushioned throne in a field of wheat"),
    ("IV", "THE EMPEROR", "a stern bearded emperor in armour on a stone throne carved with rams' heads"),
    ("V", "THE HIEROPHANT", "a high priest in a tall crown raising two fingers in blessing, two kneeling figures before him, crossed keys at his feet"),
    ("VI", "THE LOVERS", "two clothed lovers in medieval dress holding hands under a great winged figure and a radiant sun"),
    ("VII", "THE CHARIOT", "an armoured charioteer under a starry canopy drawn by one black and one white sphinx"),
    ("VIII", "STRENGTH", "a calm robed woman gently closing the jaws of a lion"),
    ("IX", "THE HERMIT", "an old hooded hermit on a snowy peak holding up a lantern with a star inside"),
    ("X", "WHEEL OF FORTUNE", "a great spoked wheel in the clouds with strange beasts climbing and falling around its rim"),
    ("XI", "JUSTICE", "a seated robed judge holding an upright sword in one hand and scales in the other"),
    ("XII", "THE HANGED MAN", "a clothed man hanging upside down by one ankle from a wooden beam, calm face, a halo of light around his head"),
    ("XIII", "DEATH", "a skeleton in black armour riding a pale horse, carrying a black banner with a white flower, the sun setting between two towers"),
    ("XIV", "TEMPERANCE", "a winged robed angel pouring water between two cups, one foot in a stream"),
    ("XV", "THE DEVIL", "a huge horned goat-headed figure with bat wings crouched on a black block, two small clothed people below wearing loose chains around their necks"),
    ("XVI", "THE TOWER", "a tall stone tower struck by lightning, its crown blown off, flames in the windows, two people falling"),
    ("XVII", "THE STAR", "a robed woman kneeling by a pool pouring water from two jugs under one great star and seven small ones"),
    ("XVIII", "THE MOON", "a full moon with a sleeping face between two towers, a dog and a wolf howling, a crayfish crawling out of a pool onto a winding path"),
    ("XIX", "THE SUN", "a great smiling sun with a face over a garden wall of sunflowers, a happy clothed child riding a white horse"),
    ("XX", "JUDGEMENT", "an angel in the clouds blowing a long trumpet, shrouded people rising from stone coffins"),
    ("XXI", "THE WORLD", "a robed dancer inside a great oval wreath, an angel, an eagle, a bull and a lion in the four corners"),
    ("XXII", "THE GUEST", "an ordinary modern living room at night seen from inside, a table with an empty chair, behind the chair an impossibly tall thin black shape bending its head under the ceiling, its long hand resting on the back of the chair"),
]
BACK = ("perfectly symmetrical ornamental playing card back, an open eye in the centre surrounded by nine fox tails spreading like a fan above and below, "
        "fine repeating spiral pattern, cream lines on deep dark red, antique woodcut print, no text, no letters, no numbers")


def call(path, data=None):
    r = urllib.request.Request(HOST + path, json.dumps(data).encode() if data is not None else None, {"Content-Type": "application/json"})
    return json.load(urllib.request.urlopen(r, timeout=30))


def submit(only):
    SRC.mkdir(parents=True, exist_ok=True)
    jobs = json.loads(JOBS.read_text()) if JOBS.exists() else {}
    for key, text in [(f"{n:02d}", c[2] + STYLE) for n, c in enumerate(CARDS)] + [("back", BACK)]:
        if only and key not in only:
            continue
        g = json.loads((ROOT / "tools/art/qwen_image.json").read_text())
        g["6"]["inputs"]["text"] = text[0].upper() + text[1:]
        g["58"]["inputs"].update(width=704, height=1152)
        g["3"]["inputs"]["seed"] = 900 + (99 if key == "back" else int(key)) + (int(time.time()) % 100000 * 100 if only else 0)
        g["60"]["inputs"]["filename_prefix"] = f"ouija_card_{key}"
        jobs[key] = call("/prompt", {"prompt": g})["prompt_id"]
        (SRC / f"{key}.png").unlink(missing_ok=True)
    JOBS.write_text(json.dumps(jobs, indent=1))
    print("queued", len(jobs))


def fetch(key, pid):
    out = SRC / f"{key}.png"
    end = time.time() + 560
    while not out.exists():
        h = call(f"/history/{pid}").get(pid)
        if h:
            if h["status"]["status_str"] != "success":
                sys.exit(f"{key}: {h['status']['status_str']}")
            f = h["outputs"]["60"]["images"][0]
            q = urllib.parse.urlencode({x: f[x] for x in ("filename", "subfolder", "type")})
            out.write_bytes(urllib.request.urlopen(f"{HOST}/view?{q}", timeout=60).read())
        elif time.time() > end:
            sys.exit(f"{key}: not finished")
        else:
            time.sleep(1)
    return Image.open(out).convert("RGB")


def build():
    OUT.mkdir(parents=True, exist_ok=True)
    W, H = 512, 884
    font = "C:/Windows/Fonts/georgiab.ttf"
    for key, pid in sorted(json.loads(JOBS.read_text()).items()):
        im = fetch(key, pid)
        if key == "back":
            c = Image.new("RGB", (W, H), (238, 226, 198))
            # Inside its own cream edge, stretched the little it takes to fill the card evenly.
            m = round(im.width * 0.055)
            c.paste(im.crop((m, m, im.width - m, im.height - m)).resize((W - 36, H - 36), Image.LANCZOS), (18, 18))
        else:
            num, title, _ = CARDS[int(key)]
            c = Image.new("RGB", (W, H), (234, 220, 188))
            d = ImageDraw.Draw(c)
            bw, bh = W - 56, H - 56 - 92
            # The model draws a frame and nonsense numerals of its own: take what is inside them.
            im = im.crop((round(im.width * 0.085), round(im.height * 0.105), round(im.width * 0.915), round(im.height * 0.945)))
            k = max(bw / im.width, bh / im.height)
            im = im.resize((round(im.width * k), round(im.height * k)), Image.LANCZOS)
            x, y = (im.width - bw) // 2, (im.height - bh) // 2
            c.paste(im.crop((x, y, x + bw, y + bh)), (28, 70))
            d.rectangle([28, 70, 28 + bw, 70 + bh], outline=(30, 18, 14), width=4)
            d.rectangle([12, 12, W - 13, H - 13], outline=(30, 18, 14), width=3)
            d.text((W / 2, 42), num, font=ImageFont.truetype(font, 32), fill=(30, 18, 14), anchor="mm")
            size = 36
            while ImageFont.truetype(font, size).getlength(title) > W - 70:
                size -= 1
            d.text((W / 2, H - 45), title, font=ImageFont.truetype(font, size), fill=(30, 18, 14), anchor="mm")
        c.save(OUT / f"{key}.jpg", quality=88)
    print("built", len(list(OUT.glob("*.jpg"))))


submit(sys.argv[2:]) if sys.argv[1] == "submit" else build()
