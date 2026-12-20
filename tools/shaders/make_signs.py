"""The signs in the light that looks the room over (the Scan graph): 64 of the old alchemists' and astrologers' own, 8 by 8.

They are the historical ones as Unicode has them: the planets with their metals, the elements, the zodiac, and the signs
for salts, ores, vessels and works in the alchemical block. A cell holds how far each point is from the stroke, not the
stroke: 0.5 on its edge, more inside. So the shader can draw it sharp at any size, with a glow.
"""
import numpy as np
from PIL import Image, ImageDraw, ImageFont
from scipy.ndimage import distance_transform_edt as far

FONT = "C:/Windows/Fonts/seguisym.ttf"
SIDE, CELL, BIG = 8, 128, 4
SIGNS = [0x2609, 0x263D, 0x263F, 0x2640, 0x2642, 0x2643, 0x2644, 0x2641,            # gold, silver, quicksilver, copper, iron, tin, lead; earth
         0x1F701, 0x1F702, 0x1F703, 0x1F704, 0x1F70D, 0x1F714, 0x1F709, 0x1F70E,    # air, fire, earth, water, sulphur, salt, aqua vitae, philosophers' sulphur
         *range(0x2648, 0x2654),                                                    # the zodiac
         0x1F711, 0x1F722, 0x1F70A, 0x1F70B, 0x1F70F, 0x1F710, 0x1F712, 0x1F73C,
         0x1F715, 0x1F716, 0x1F718, 0x1F71A, 0x1F71B, 0x1F71E, 0x1F720, 0x1F728,
         0x1F729, 0x1F72A, 0x1F72B, 0x1F72D, 0x1F730, 0x1F732, 0x1F733, 0x1F739,
         0x1F73A, 0x1F73B, 0x1F740, 0x1F762, 0x1F74A, 0x1F751, 0x1F753, 0x1F756,
         0x1F758, 0x1F75E, 0x1F76A, 0x1F76E]


def make(path):
    assert len(SIGNS) == len(set(SIGNS)) == SIDE * SIDE, len(SIGNS)
    n = CELL * BIG
    out = np.zeros((SIDE * CELL, SIDE * CELL), np.uint8)
    for k, c in enumerate(SIGNS):
        f = ImageFont.truetype(FONT, int(n * 0.8))
        x0, y0, x1, y1 = f.getbbox(chr(c))
        f = ImageFont.truetype(FONT, int(n * 0.8 * 0.62 * n / max(x1 - x0, y1 - y0)))
        x0, y0, x1, y1 = f.getbbox(chr(c))
        im = Image.new("L", (n, n)); ImageDraw.Draw(im).text(((n - x0 - x1) / 2, (n - y0 - y1) / 2), chr(c), font=f, fill=255)
        ink = np.asarray(im) > 127
        d = (far(ink) - far(~ink)) / (n * 0.10)                  # 0.5 is a twentieth of a cell
        cell = np.clip(0.5 + d * 0.5, 0, 1).reshape(CELL, BIG, CELL, BIG).mean((1, 3))
        r, q = divmod(k, SIDE)
        out[r * CELL:(r + 1) * CELL, q * CELL:(q + 1) * CELL] = (cell * 255).round()
    # As it is: the graph gets the picture's own values back (encoded as sRGB first, the strokes came out as blobs).
    Image.fromarray(np.dstack([out] * 3)).save(path)


if __name__ == "__main__":
    import sys
    make(sys.argv[1])
