#!/usr/bin/env python3
"""The game's Shader Graph materials, written as Spatial Editor scenes under tools/shaders/OuijaShaders and packed by
tools/shaders/pack.ps1 into app/src/main/assets/ouijashaders.bundle. The builder is graph.py, copied from Agent Jones
(the route: D:/Source/Repos/PICO-SHADER-GRAPH.md).

  Flip      a figure from an atlas of frames: crossfades, tears in slices, and grain (tools/art/atlas.py makes the atlas)
  Soft      a soft round light on a quad: eyes, a flame's halo, the glow under the planchette
  Flame     a candle flame on an upright quad
  Scan      the ring of light that goes out over the room at the start; its entity stands at the centre
  Edge      a burning line of light on strips (MeshBuilder.strip): the table's outline
  Veins     ink under the skin: R of the picture is the ink, G how far along the vein it lies
  Herself   her baked picture, with breath, a slow tilt of the head and moving tails
  Blood     wet and thick: dark, smooth, under a clear coat
  Hide      draws nothing and hides what is behind it: the real table over the ring on the floor

  Flow, Puff, Mote, Dissolve, Phosphor: magic.py

  python -I tools/shaders/make_shaders.py      then pack: pwsh tools/shaders/pack.ps1
"""
import os
import struct
import sys
import zlib

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from graph import Graph  # noqa: E402
import magic  # noqa: E402
import make_noise  # noqa: E402
import make_sparks  # noqa: E402

PROJECT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "OuijaShaders")
SCENES = os.path.join(PROJECT, "Sources", "Scenes")
BLANK = os.path.join(PROJECT, "Sources", "Textures", "blank.png").replace("\\", "/")


def write_blank(path, n=4):
    def chunk(kind, data):
        c = kind + data
        return struct.pack(">I", len(data)) + c + struct.pack(">I", zlib.crc32(c) & 0xFFFFFFFF)
    raw = b"".join(b"\x00" + b"\x00\x00\x00\x00" * n for _ in range(n))
    with open(path, "wb") as f:
        f.write(b"\x89PNG\r\n\x1a\n" + chunk(b"IHDR", struct.pack(">IIBBBBB", n, n, 8, 6, 0, 0, 0)) + chunk(b"IDAT", zlib.compress(raw)) + chunk(b"IEND", b""))


def frac(g, x): return g.sub(x, g.floor(x))
def hash1(g, x): return frac(g, g.mul(g.sin(g.mul(x, 12.9898)), 43758.5453))
def inv(g, x): return g.sub(1.0, x)


def clock(g):
    """Time, wrapped to 0..200 s so that the hashes stay exact."""
    t = g.node("ND_time_float", "float", {})
    return g.sub(t, g.mul(g.floor(g.mul(t, 1 / 200)), 200.0))


def vec2(g, x, y): return g.node("ND_combine2_vector2", "vector2", {"in1": ("float", x), "in2": ("float", y)})
def rgb(g, r, gr, b): return g.node("ND_combine3_color3", "color3", {"in1": ("float", r), "in2": ("float", gr), "in3": ("float", b)})


def image4(g, file, uv):
    n = g.node("ND_image_vector4", "vector3", {"file": ("filename", file), "texcoord": ("vector2", uv)}, outputs={"out": "vector4"})
    s = g.node("ND_separate4_vector4", "float", {"in": ("vector4", n)}, outputs={"outx": "float", "outy": "float", "outz": "float", "outw": "float"})
    return s.o("outx"), s.o("outy"), s.o("outz"), s.o("outw")


def blend(g, color, opacity, culling="NONE"):
    g.node("ND__unlit_surfaceshader", "surfaceshader", {"color": ("color3", color), "opacity": ("float", g.clamp(opacity))}, name="Surface")
    g.blending, g.depth_write, g.culling = "TRANSPARENT", 0, culling
    return g


def flip():
    """Cell and Next are whole frame numbers, Mix how far from one to the other. Tear 0..1 slides slices sideways."""
    g = Graph("Flip", {"Tex": ("filename", BLANK), "Cell": ("float", 0.0), "Next": ("float", 0.0), "Mix": ("float", 0.0),
                       "Cols": ("float", 6.0), "Rows": ("float", 4.0), "Opacity": ("float", 1.0), "Tear": ("float", 0.0),
                       "Grain": ("float", 0.25), "Gain": ("float", 1.0)})
    t = clock(g)
    u, v = g.uv(0)
    step = g.floor(g.mul(t, 9.0))
    slip = g.mul(g.mul(g.sub(hash1(g, g.add(g.mul(g.floor(g.mul(v, 22.0)), 3.71), step)), 0.5), g.p("Tear")), 0.5)
    uu = g.clamp(g.add(u, slip), 0.008, 0.992)
    vv = g.clamp(v, 0.004, 0.996)
    cols, rows = g.p("Cols"), g.p("Rows")

    def cell(f):
        row = g.floor(g.div(g.add(f, 0.01), cols))
        col = g.sub(f, g.mul(row, cols))
        return image4(g, g.p("Tex"), vec2(g, g.div(g.add(col, uu), cols), g.div(g.add(vv, g.sub(g.sub(rows, 1.0), row)), rows)))
    a, b = cell(g.p("Cell")), cell(g.p("Next"))
    m = g.p("Mix")
    r, gr, bl, al = [g.mix("float", y, x, m) for x, y in zip(a, b)]
    seed = g.add(g.add(g.mul(g.floor(g.mul(u, 150.0)), 1.31), g.mul(g.floor(g.mul(v, 300.0)), 1.73)), g.mul(g.floor(g.mul(t, 14.0)), 0.37))
    grain = g.add(1.0, g.mul(g.sub(hash1(g, seed), 0.5), g.p("Grain")))
    k = g.mul(grain, g.p("Gain"))
    return blend(g, rgb(g, g.mul(r, k), g.mul(gr, k), g.mul(bl, k)), g.mul(al, g.p("Opacity")))


def soft():
    g = Graph("Soft", {"Color": ("color3", (1.0, 0.05, 0.02)), "Gain": ("float", 0.0), "Core": ("float", 0.0)})
    u, v = g.uv(0)
    x, y = g.sub(g.mul(u, 2.0), 1.0), g.sub(g.mul(v, 2.0), 1.0)
    f = g.clamp(inv(g, g.sqrt(g.add(g.mul(x, x), g.mul(y, y)))))
    core = g.mul(g.smoothstep(f, 0.72, 0.9), g.p("Core"))
    c = g.color_add(g.color_scale(g.p("Color"), inv(g, core)), rgb(g, core, g.mul(core, 0.8), g.mul(core, 0.6)))
    return blend(g, c, g.mul(g.add(g.mul(g.mul(f, f), 0.9), core), g.p("Gain")))


def flame():
    """uv 0..1 over the quad, the wick at the bottom middle. Burn 0..1 its size, Seed so no two move alike."""
    g = Graph("Flame", {"Burn": ("float", 1.0), "Seed": ("float", 0.0), "Red": ("float", 0.0)})
    t = g.add(clock(g), g.mul(g.p("Seed"), 7.3))
    u, v = g.uv(0)
    h = g.maxf(g.mul(g.p("Burn"), g.add(0.80, g.mul(g.sin(g.mul(t, 6.1)), 0.05))), 0.02)
    y = g.div(g.sub(v, 0.06), h)                                  # 0 at the wick, 1 at the tip
    up = g.clamp(y)
    sway = g.mul(g.mul(g.mul(up, up), g.add(g.sin(g.add(g.mul(t, 4.3), g.mul(v, 5.0))), g.mul(g.sin(g.add(g.mul(t, 9.7), g.mul(v, 9.0))), 0.45))), 0.055)
    x = g.absf(g.sub(g.sub(u, 0.5), sway))
    # A teardrop: widest a quarter of the way up, drawn out to a point.
    wide = g.mul(g.mul(g.sqrt(g.clamp(g.mul(up, 3.2))), g.power(inv(g, up), 0.72)), 0.30)
    inside = g.mul(g.smoothstep(g.sub(wide, x), 0.0, 0.10), g.mul(g.smoothstep(y, 0.0, 0.05), inv(g, g.smoothstep(y, 0.9, 1.0))))
    heart = g.smoothstep(g.sub(g.mul(wide, 0.62), x), -0.02, 0.10)
    blue = g.mul(inv(g, g.smoothstep(y, 0.04, 0.24)), 0.85)           # the base burns blue and thin
    r = g.mix("float", 0.16, 1.0, blue)
    gr = g.mix("float", 0.28, g.add(0.42, g.mul(heart, 0.50)), blue)
    b = g.mix("float", 0.95, g.add(0.06, g.mul(heart, 0.50)), blue)
    red = g.p("Red")
    c = rgb(g, r, g.mul(gr, inv(g, g.mul(red, 0.62))), g.mul(b, inv(g, g.mul(red, 0.75))))
    return blend(g, c, g.mul(g.mul(inside, g.add(0.62, g.mul(heart, 0.38))), g.sub(1.0, g.mul(blue, 0.55))))


def scan():
    """On the room's floor, walls and tables, its uv in metres along each. Radius is how far the ring has gone."""
    g = Graph("Scan", {"Radius": ("float", 0.0), "Gain": ("float", 1.0), "Color": ("color3", (0.05, 0.85, 0.62))})
    d = g.node("ND_distance_vector3", "float", {"in1": ("vector3", g.position("object")), "in2": ("vector3", (0.0, 0.0, 0.0))})
    u, v = g.uv(0)
    behind = g.sub(g.p("Radius"), d)                               # metres behind the front
    front = g.mul(g.smoothstep(behind, 0.0, 0.015), inv(g, g.smoothstep(behind, 0.015, 0.09)))
    trail = g.mul(g.smoothstep(behind, 0.0, 0.03), inv(g, g.smoothstep(behind, 0.10, 1.5)))
    # A lattice of hand-sized cells, each with a sign in it made of strokes the cell's own number chooses.
    s = 7.0
    cu, cv = g.mul(g.add(u, 40.0), s), g.mul(g.add(v, 40.0), s)
    iu, iv = g.floor(cu), g.floor(cv)
    fu, fv = g.sub(cu, iu), g.sub(cv, iv)
    n = g.add(g.mul(g.sub(iu, 280.0), 0.731), g.mul(g.sub(iv, 280.0), 1.917))

    def line(x, at, w=0.035): return inv(g, g.smoothstep(g.absf(g.sub(x, at)), w * 0.4, w))
    def on(k, p): return g.smoothstep(hash1(g, g.add(n, k)), p, p + 0.01)
    box = g.mul(g.mul(g.smoothstep(fu, 0.24, 0.27), inv(g, g.smoothstep(fu, 0.73, 0.76))), g.mul(g.smoothstep(fv, 0.17, 0.20), inv(g, g.smoothstep(fv, 0.80, 0.83))))
    sign = g.mul(line(fu, 0.5), on(1.0, 0.25))
    sign = g.maxf(sign, g.mul(line(fv, 0.5), on(2.0, 0.55)))
    sign = g.maxf(sign, g.mul(line(g.add(fu, fv), 1.0), on(3.0, 0.5)))
    sign = g.maxf(sign, g.mul(line(g.sub(fu, fv), 0.0), on(4.0, 0.6)))
    sign = g.maxf(sign, g.mul(line(fv, 0.74), on(5.0, 0.6)))
    sign = g.mul(g.mul(sign, box), on(6.0, 0.45))
    web = g.mul(g.maxf(line(fu, 0.0, 0.02), line(fv, 0.0, 0.02)), 0.35)
    k = g.add(front, g.mul(trail, g.add(g.add(g.mul(sign, 0.9), web), 0.07)))
    far = inv(g, g.smoothstep(d, 3.5, 5.5))
    white = g.mul(front, 0.55)
    c = g.color_add(g.color_scale(g.p("Color"), inv(g, white)), rgb(g, g.mul(white, 0.7), white, white))
    return blend(g, c, g.mul(g.mul(k, far), g.p("Gain")))


def edge():
    """uv: u metres along, v across 0..1. Drawn is how many metres of it are lit."""
    g = Graph("Edge", {"Gain": ("float", 1.0), "Drawn": ("float", 0.0), "Color": ("color3", (0.05, 0.85, 0.62))})
    t = clock(g)
    u, v = g.uv(0)
    wob = g.mul(g.add(g.sin(g.add(g.mul(u, 23.0), g.mul(t, 2.1))), g.sin(g.sub(g.mul(u, 41.0), g.mul(t, 3.3)))), 0.035)
    a = g.clamp(inv(g, g.absf(g.sub(g.mul(g.add(v, wob), 2.0), 1.0))))
    core = g.smoothstep(a, 0.78, 0.96)
    run = frac(g, g.sub(g.mul(u, 1.3), g.mul(t, 0.45)))
    pulse = g.mul(g.smoothstep(run, 0.0, 0.05), inv(g, g.smoothstep(run, 0.05, 0.4)))
    lit = inv(g, g.smoothstep(g.sub(u, g.p("Drawn")), -0.04, 0.0))
    w = g.clamp(g.add(g.mul(core, 0.5), g.mul(g.mul(pulse, core), 0.4)))
    c = g.color_add(g.color_scale(g.p("Color"), inv(g, w)), rgb(g, g.mul(w, 0.75), w, w))
    glow = g.add(g.mul(g.mul(g.mul(a, a), a), 0.55), g.mul(core, 0.6))
    return blend(g, c, g.mul(g.mul(g.mul(glow, g.add(0.75, g.mul(pulse, 0.6))), lit), g.p("Gain")))


def veins():
    """Growth 0..1 is how far along the veins the ink has come. The skin round a vein is bruised."""
    g = Graph("Veins", {"Tex": ("filename", BLANK), "Growth": ("float", 0.0), "Gain": ("float", 1.0)})
    t = clock(g)
    u, v = g.uv(0)
    ink, along, bruise, _ = image4(g, g.p("Tex"), vec2(g, u, v))
    lit = inv(g, g.smoothstep(g.sub(along, g.p("Growth")), -0.06, 0.0))
    beat = g.add(0.5, g.mul(g.sin(g.sub(g.mul(t, 4.4), g.mul(along, 9.0))), 0.5))
    tip = g.mul(g.smoothstep(g.sub(along, g.p("Growth")), -0.14, -0.02), lit)     # the creeping end is still red
    r = g.add(g.add(0.018, g.mul(beat, 0.035)), g.add(g.mul(tip, 0.22), g.mul(inv(g, ink), 0.07)))
    c = rgb(g, r, g.mul(inv(g, ink), 0.006), g.add(0.012, g.mul(inv(g, ink), 0.05)))
    o = g.mul(g.add(g.mul(ink, 0.92), g.mul(g.mul(bruise, inv(g, ink)), 0.42)), lit)
    return blend(g, c, g.mul(o, g.p("Gain")))


def herself():
    g = Graph("Herself", {"Tex": ("filename", BLANK), "Gain": ("float", 1.0), "Move": ("float", 1.0)})
    u, v = g.uv(0)
    x, y, z = g.sep3(g.image3(g.p("Tex"), vec2(g, u, v)))
    k = g.p("Gain")
    g.node("ND__unlit_surfaceshader", "surfaceshader", {"color": ("color3", rgb(g, g.mul(x, k), g.mul(y, k), g.mul(z, k))), "opacity": ("float", 1.0)}, name="Surface")
    g.blending, g.depth_write, g.culling = "OPAQUE", 1, "NONE"
    # The vertex stage has its own clock and place: it shares nothing with the pixels. Offsets in metres.
    t = clock(g)
    px, py, pz = g.sep3(g.position("object"))
    breath = g.add(0.5, g.mul(g.sin(g.mul(t, 1.15)), 0.5))
    chest = g.mul(g.smoothstep(py, 1.05, 1.45), inv(g, g.smoothstep(py, 1.55, 1.80)))
    dz = g.mul(g.mul(chest, breath), 0.011)
    dy = g.mul(g.mul(g.smoothstep(py, 1.25, 1.65), breath), 0.006)
    head = g.maxf(g.sub(py, 1.72), 0.0)
    tilt = g.mul(g.sin(g.mul(t, 0.43)), g.add(0.75, g.mul(g.sin(g.mul(t, 0.17)), 0.25)))
    dx = g.mul(g.mul(head, tilt), 0.13)
    # What is behind her are her tails: they move more the further back they are.
    tail = g.maxf(g.sub(g.mul(pz, -1.0), 0.22), 0.0)
    dx = g.add(dx, g.mul(g.mul(tail, g.sin(g.add(g.add(g.mul(t, 0.9), g.mul(py, 2.3)), g.mul(px, 1.7)))), 0.14))
    dy = g.add(dy, g.mul(g.mul(tail, g.sin(g.add(g.mul(t, 0.7), g.mul(px, 3.1)))), 0.08))
    m = g.p("Move")
    g.vertex = g.node("ND_geometrymodifier_vertexshader", "vertexshader", {"modelPositionOffset": ("vector3", g.vec3(g.mul(dx, m), g.mul(dy, m), g.mul(dz, m)))}, name="Vertex")
    return g


def blood():
    g = Graph("Blood", {"Color": ("color3", (0.085, 0.002, 0.003)), "Rough": ("float", 0.16)})
    f = g.fresnel()
    # Thin edges let a little light through: redder there than in the thick of it.
    rim = g.mul(g.mul(f, f), 0.05)
    # A small drop is nearly all edge, and there a clear coat mirrors the whole room: it looked like glass. So it dulls there.
    wet = g.sub(1.0, g.smoothstep(f, 0.25, 0.80))
    g.node("ND__pbr_surfaceshader", "surfaceshader", {
        "baseColor": ("color3", g.p("Color")), "emissiveColor": ("color3", rgb(g, g.add(0.010, rim), 0.0, g.mul(rim, 0.04))),
        "roughness": ("float", g.add(g.p("Rough"), g.mul(g.sub(1.0, wet), 0.6))), "metallic": ("float", 0.0), "specular": ("float", g.mul(wet, 0.8)),
        "clearcoat": ("float", wet), "clearcoatRoughness": ("float", 0.05)}, name="Surface")
    g.blending, g.depth_write, g.culling = "OPAQUE", 1, "NONE"
    return g


def hide():
    g = Graph("Hide", {"Unused": ("float", 0.0)})
    g.node("ND__occlusion_surfaceshader", "surfaceshader", {}, name="Surface")
    g.blending, g.depth_write, g.culling = "OPAQUE", 1, "NONE"
    return g


def main():
    graphs = [flip(), soft(), flame(), scan(), edge(), veins(), herself(), blood(), hide()]
    os.makedirs(SCENES, exist_ok=True)
    os.makedirs(os.path.dirname(BLANK), exist_ok=True)
    magic.NOISE = os.path.join(os.path.dirname(BLANK), "arcana_noise.png").replace("\\", "/")
    make_noise.make(magic.NOISE)
    magic.SPARKS = os.path.join(os.path.dirname(BLANK), "arcana_sparks.png").replace("\\", "/")
    make_sparks.make(magic.SPARKS)
    from PIL import Image
    Image.new("RGB", (16, 16)).save(os.path.join(os.path.dirname(BLANK), "mask_default.png"))
    graphs += magic.all_graphs()
    write_blank(BLANK)
    keep = {g.name.lower() + ".usda" for g in graphs}
    for old in os.listdir(SCENES):
        if old.endswith(".usda") and old not in keep:
            os.remove(os.path.join(SCENES, old))
    for i, g in enumerate(graphs):
        with open(os.path.join(SCENES, g.name.lower() + ".usda"), "w", newline="\n") as f:
            f.write(g.emit(f"7c1b5f20-3e84-4a6d-b1c9-0d52e7a31a{i + 1:02x}"))
        print(f"{g.name}: {len(g.nodes)} nodes, {g.blending}")


if __name__ == "__main__":
    main()
