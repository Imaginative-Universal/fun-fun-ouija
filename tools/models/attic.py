"""The attic the house does not have (Blender 5.1, background), its moonlight and one lantern baked into its pictures.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/attic.py -- [--draft]

The materials, shapes, baking and export are basement.py's; only what is built differs. Writes to app/src/main/assets/props/:
- loft.glb + loft.jpg: floor, knee walls, two slopes and two gables in ragged tiles named tile_<side>_<n>.
- lumber.glb + lumber.jpg: what stands in it, one object a group (prop_rafters, prop_window, prop_sheets, ...).
- hatch.glb + hatch.jpg: the loft seen up through the hole in the ceiling, origin at the middle of the hole, going up.
- ladder.glb + ladder.jpg: origin at its top, hanging down.
- laddertop.glb + laddertop.jpg: the metre of it that stands up through the hole, origin at its foot, going up.
- trunk.glb + trunk.jpg, trunklid.glb + trunklid.jpg: the trunk, front to +z, and its lid, origin at the hinge, shut.
and shots/basement_attic_*.png, views from the player's chair.
"""
import sys
from pathlib import Path

exec(compile((Path(__file__).parent / "basement.py").read_text(encoding="utf-8").split("# The room. Its shell")[0], "basement.py", "exec"))

EAVE, RIDGE = 0.9, 2.9
RUN = math.hypot(H, RIDGE - EAVE)
ux, uy = H / RUN, (RIDGE - EAVE) / RUN
SIDES = [
    ("floor", (1, 0, 0), (0, 0, -1), (-H, 0, H), 2 * H, 2 * H, 6, 6, (0, 0), "boards"),
    ("far", (1, 0, 0), (0, 1, 0), (-H, 0, -H), 2 * H, RIDGE, 6, 4, (2 * H, 0), "lath"),
    ("near", (-1, 0, 0), (0, 1, 0), (H, 0, H), 2 * H, RIDGE, 6, 4, (2 * H, RIDGE), "lath"),
    ("left", (0, 0, -1), (ux, uy, 0), (-H, EAVE, H), 2 * H, RUN, 6, 4, (0, 2 * H), "lath"),
    ("right", (0, 0, 1), (-ux, uy, 0), (H, EAVE, -H), 2 * H, RUN, 6, 4, (2 * H, 2 * RIDGE), "lath"),
    ("kneel", (0, 0, -1), (0, 1, 0), (-H, 0, H), 2 * H, EAVE, 6, 1, (0, 2 * H + RUN), "lath"),
    ("kneer", (0, 0, 1), (0, 1, 0), (H, 0, -H), 2 * H, EAVE, 6, 1, (0, 2 * H + RUN + EAVE), "lath"),
]
SHEET = 2 * H + RUN + 2 * EAVE + 0.1
WIN = (0.0, 1.95, 0.36)  # The round window in the far gable: x, y, radius.


def setup(world):
    s = scene(world)
    M["lath"] = mat("lath", planks((0.085, 0.060, 0.042), 0.14))
    M["sheet"] = mat("sheet", plain((0.40, 0.40, 0.42), 0.95, speck=0.25))
    M["night"] = mat("night", plain((0.16, 0.24, 0.42), 1.0, glow=1.6))
    M["hide"] = mat("hide", plain((0.10, 0.052, 0.030), 0.6, speck=0.6))
    M["brass"] = mat("brass", plain((0.26, 0.17, 0.06), 0.4, speck=0.5))
    return s


def beam(a, b, w, d, m):
    """A timber from [a] to [b], both in the app's axes."""
    p, q = app(*a), app(*b)
    bpy.ops.mesh.primitive_cube_add(size=1, location=(p + q) / 2)
    o = bpy.context.object
    o.scale = (w, d, (q - p).length)
    o.rotation_mode = "QUATERNION"
    o.rotation_quaternion = (q - p).to_track_quat("Z", "Y")
    return done(o, m, 0.008)


def draped(x, z, w, d, h, seed):
    """A dust sheet over something: a lump that falls in folds to the floor."""
    n, rows = 56, 14
    r = random.Random(seed)
    ph = [r.random() * 6.28 for _ in range(4)]
    vs, fs = [], []
    for j in range(rows + 1):
        k = j / rows
        for i in range(n):
            a = 2 * math.pi * i / n
            c, s = math.cos(a), math.sin(a)
            sq = 1 / max(abs(c), abs(s)) ** 0.7
            top = min(1.0, k / 0.25)
            fold = 1 + 0.10 * k * k * (math.sin(9 * a + ph[0]) + 0.6 * math.sin(14 * a + ph[1]))
            rad = top ** 0.6 * sq * fold * (1 + 0.16 * k)
            y = h * (1 - max(0, (k - 0.22) / 0.78) ** 1.1) + 0.012 * math.sin(3 * a + ph[2]) * (1 - k)
            vs.append(app(x + c * rad * w / 2, max(0.004, y), z + s * rad * d / 2))
    for j in range(rows):
        for i in range(n):
            q = (i + 1) % n
            fs.append((j * n + i, j * n + q, (j + 1) * n + q, (j + 1) * n + i))
    me = bpy.data.meshes.new("sheet")
    me.from_pydata(vs, [], fs)
    o = bpy.data.objects.new("sheet", me)
    bpy.context.collection.objects.link(o)
    bpy.ops.object.select_all(action="DESELECT")
    o.select_set(True)
    bpy.context.view_layer.objects.active = o
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.remove_doubles(threshold=0.0001)
    bpy.ops.mesh.normals_make_consistent(inside=False)
    bpy.ops.object.mode_set(mode="OBJECT")
    for p in me.polygons:
        p.use_smooth = True
    return done(o, "sheet")


def lumber():
    out = []
    # Rafters up both slopes to the ridge, with ties across them above a sitting player's head.
    for z in (-1.95, -1.15, -0.35, 0.45, 1.25, 2.05):
        for s in (-1, 1):
            beam((s * (H - 0.05), EAVE, z), (0, RIDGE - 0.05, z), 0.07, 0.12, "black")
        if z in (-1.95, -0.35, 1.25):
            beam((-1.15, 1.93, z), (1.15, 1.93, z), 0.08, 0.13, "oak")
    beam((0, RIDGE - 0.07, -H), (0, RIDGE - 0.07, H), 0.10, 0.16, "black")
    # Bunches of something dried, and strips of old paper, hang from the ties: they stir when the wind comes.
    for x, z, d in ((-0.8, -1.95, 0.28), (0.85, -1.95, 0.36), (-0.95, 1.25, 0.3), (0.7, 1.25, 0.24)):
        rod(x, 1.87 - d, z, 0.002, d, "cloth", verts=6)
        rod(x, 1.87 - d - 0.16, z, 0.055, 0.17, "paper", 0.012, 9)
    out.append(close("prop_rafters"))

    # The round window, the only light that is not ours.
    x, y, r = WIN
    bpy.ops.mesh.primitive_circle_add(radius=r, vertices=48, fill_type="NGON", location=app(x, y, -H + 0.02), rotation=(math.pi / 2, 0, 0))
    done(bpy.context.object, "night")
    bpy.ops.mesh.primitive_torus_add(major_radius=r + 0.02, minor_radius=0.045, major_segments=48, location=app(x, y, -H + 0.03), rotation=(math.pi / 2, 0, 0))
    done(bpy.context.object, "black")
    for w, h in ((0.025, 2 * r), (2 * r, 0.025)):
        box(x, y, -H + 0.05, w, h, 0.03, "black")
    out.append(close("prop_window"))

    # Under sheets: a chair, something tall, something that could be a person sitting down.
    draped(-1.55, -1.55, 0.70, 0.62, 0.92, 1)
    draped(1.62, 0.95, 0.62, 0.55, 1.18, 2)
    draped(-1.60, 1.10, 0.85, 0.70, 0.74, 3)
    ball(-1.60, 0.86, 1.18, 0.13, "sheet", 1.1)
    out.append(close("prop_sheets"))

    # The chimney comes up through the floor and goes out through the roof.
    box(1.48, 1.25, -2.0, 0.56, 2.5, 0.50, "black", bevel=0)
    for k in range(33):
        y = 0.04 + 0.077 * k
        for s in range(3):  # The face toward the room, then the side.
            box(1.30 + 0.19 * s + (0.045 if k % 2 else -0.045), y, -1.75, 0.182, 0.068, 0.09, "rust" if (k * 3 + s) % 4 else "book1", bevel=0.005)
        for s in range(2):
            box(1.215, y, -1.90 - 0.19 * s + (0.045 if k % 2 else -0.045), 0.09, 0.068, 0.182, "rust" if (k + s) % 3 else "book1", bevel=0.005)
    # Boxes, a birdcage with its door open, a stack of games with one like ours at the bottom.
    box(-0.62, 0.16, -2.0, 0.5, 0.32, 0.36, "oak", ry=0.1)
    for k, m in enumerate(("book1", "paper", "book2", "book3", "book1")):
        box(-0.62, 0.345 + 0.05 * k, -2.0, 0.36, 0.046, 0.26, m, ry=0.1 + 0.13 * math.sin(k * 2.1), bevel=0.004)
    cx, cz = 1.72, -0.75
    rod(cx, 0, cz, 0.17, 0.03, "iron", verts=24)
    for i in range(16):
        a = 2 * math.pi * i / 16
        if i in (6, 7):
            continue
        beam((cx + 0.16 * math.cos(a), 0.03, cz + 0.16 * math.sin(a)), (cx + 0.16 * math.cos(a), 0.36, cz + 0.16 * math.sin(a)), 0.005, 0.005, "iron")
        beam((cx + 0.16 * math.cos(a), 0.36, cz + 0.16 * math.sin(a)), (cx, 0.49, cz), 0.005, 0.005, "iron")
    out.append(close("prop_stacks"))

    # A lantern on the floor behind the trunk, and candle ends left along the boards.
    lx, lz = -0.95, -1.15
    rod(lx, 0, lz, 0.075, 0.03, "iron")
    rod(lx, 0.22, lz, 0.075, 0.05, "iron", 0.02)
    ball(lx, 0.11, lz, 0.026, "flame", 1.9)
    for i in range(6):
        a = math.pi * i / 3
        rod(lx + 0.068 * math.cos(a), 0.03, lz + 0.068 * math.sin(a), 0.004, 0.19, "iron", verts=6)
    lamp(lx, 0.15, lz, 9)
    for cx, cz, h, w in ((1.15, -1.45, 0.08, 4.0), (-1.95, 0.1, 0.06, 4.0), (1.9, 1.75, 0.09, 4.0), (-0.6, 2.0, 0.07, 3.0)):
        candle(cx, 0, cz, h, w)
    out.append(close("prop_floor"))
    return out


def project(o):
    """The plank and stone materials look for a layer called 'metres'."""
    uv = o.data.uv_layers.new(name="metres")
    for p in o.data.polygons:
        n = p.normal
        for k in p.loop_indices:
            v = o.data.vertices[o.data.loops[k].vertex_index].co
            uv.data[k].uv = (v.y, v.z) if abs(n.x) > 0.5 else (v.x, v.z) if abs(n.y) > 0.5 else (v.x, v.y)


def hatch():
    """Up through the hole (0.8 wide, 1.0 deep): a collar of boards, then the underside of a roof that is too far up."""
    for s in (-1, 1):
        box(s * 0.45, 0.16, 0, 0.06, 0.32, 1.12, "oak", bevel=0)
        box(0, 0.16, s * 0.55, 0.96, 0.32, 0.06, "oak", bevel=0)
    for s in (-1, 1):
        for k in range(9):
            beam((s * 1.7, 0.5, -2.0 + 0.5 * k), (0, 3.6, -2.0 + 0.5 * k), 0.07, 0.12, "black")
        beam((s * 1.78, 0.45, 0), (0.0, 3.72, 0), 4.6, 0.04, "boards")
    for z in (-2.3, 2.3):
        box(0, 1.9, z, 3.8, 3.9, 0.05, "boards", bevel=0)
    for k in range(3):
        beam((-0.9, 2.15, -1.2 + 1.2 * k), (0.9, 2.15, -1.2 + 1.2 * k), 0.08, 0.12, "oak")
    lamp(0.9, 0.7, -0.9, 18)
    lamp(-0.8, 0.6, 0.9, 9)
    lamp(-0.3, 2.9, 0.8, 12, (0.5, 0.65, 1.0), 0.2)
    o = close("hatch")
    project(o)
    return o


def ladder():
    for s in (-1, 1):
        box(s * 0.19, -1.15, 0, 0.05, 2.3, 0.035, "oak")
    for k in range(8):
        box(0, -0.16 - 0.28 * k, 0, 0.36, 0.03, 0.045, "oak")
    lamp(0.6, 0.3, 0.9, 8, (1, 0.8, 0.6), 0.2)
    lamp(-0.6, -1.6, 1.1, 8, (0.7, 0.8, 1.0), 0.3)
    return close("ladder")


def laddertop():
    """What of the ladder stands up through the hatch: it goes on from ladder's top, its rungs as far apart. Origin at its foot."""
    for s in (-1, 1):
        box(s * 0.19, 0.50, 0, 0.05, 1.0, 0.035, "oak")
    for k in range(3):
        box(0, 0.12 + 0.28 * k, 0, 0.36, 0.03, 0.045, "oak")
    lamp(0.6, 0.9, 0.9, 6, (1, 0.8, 0.6), 0.2)
    lamp(-0.6, 0.2, 1.1, 6, (0.7, 0.8, 1.0), 0.3)
    return close("laddertop")


def trunk():
    """0.62 wide, 0.36 deep, 0.30 high without its lid, hollow, lined in red."""
    for s in (-1, 1):
        box(s * 0.30, 0.15, 0, 0.025, 0.30, 0.36, "hide")
        box(0, 0.15, s * 0.17, 0.62, 0.30, 0.025, "hide")
        box(s * 0.286, 0.16, 0, 0.006, 0.27, 0.31, "book1", bevel=0)
        box(0, 0.16, s * 0.156, 0.57, 0.27, 0.006, "book1", bevel=0)
        for z in (-0.185, 0.185):
            box(s * 0.2, 0.15, z, 0.035, 0.30, 0.008, "brass", bevel=0.002)
            box(s * 0.306, 0.15, z * 0.97, 0.03, 0.30, 0.03, "brass", bevel=0.004)
    box(0, 0.015, 0, 0.6, 0.03, 0.34, "book1")
    box(0, 0.24, 0.187, 0.07, 0.08, 0.012, "brass")
    lamp(0.5, 0.9, 0.8, 7)
    lamp(-0.7, 0.7, -0.5, 4, (0.5, 0.65, 1.0), 0.2)
    lamp(0, 0.75, 0, 1.2)
    return close("trunk")


def trunklid():
    """Hinge along the back edge at the origin; it lies toward +z when shut."""
    # One arched board with a thickness, shut at both ends: separate slats showed the room between them.
    n = 14
    p = lambda i, r, x: app(x, 0.02 + 0.10 * math.sin(math.pi * i / n) * r, 0.18 - 0.18 * math.cos(math.pi * i / n) * r)
    vs, fs = [], []
    for i in range(n + 1):
        vs += [p(i, 1, -0.31), p(i, 1, 0.31), p(i, 0.88, 0.31), p(i, 0.88, -0.31)]
    for i in range(n):
        for k in range(4):
            fs.append((4 * i + k, 4 * i + (k + 1) % 4, 4 * i + 4 + (k + 1) % 4, 4 * i + 4 + k))
    fs += [(0, 1, 2, 3), (4 * n + 3, 4 * n + 2, 4 * n + 1, 4 * n)]
    for x in (-0.31, 0.298):
        a = len(vs)
        for q in (x, x + 0.012):
            vs += [p(i, 0.95, q) for i in range(n + 1)]
        m = n + 1
        fs += [tuple(range(a, a + m)), tuple(range(a + 2 * m - 1, a + m - 1, -1))]
        fs += [(a + i, a + (i + 1) % m, a + m + (i + 1) % m, a + m + i) for i in range(m)]
    me = bpy.data.meshes.new("vault")
    me.from_pydata(vs, [], fs)
    o = bpy.data.objects.new("vault", me)
    bpy.context.collection.objects.link(o)
    bpy.ops.object.select_all(action="DESELECT")
    o.select_set(True)
    bpy.context.view_layer.objects.active = o
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.normals_make_consistent(inside=False)
    bpy.ops.object.mode_set(mode="OBJECT")
    done(o, "hide")
    for x in (-0.2, 0.2):
        box(x, 0.118, 0.18, 0.035, 0.008, 0.16, "brass", bevel=0.002)
    for s in (-1, 1):
        box(s * 0.302, 0.05, 0.18, 0.012, 0.085, 0.30, "hide", bevel=0.003)
    box(0, 0.02, 0.352, 0.07, 0.06, 0.012, "brass")
    lamp(0.5, 0.9, 0.8, 7)
    lamp(-0.7, 0.7, -0.5, 4, (0.5, 0.65, 1.0), 0.2)
    return close("trunklid")


# After --: the names of the models to make again (hatch, ladder, laddertop, trunk, trunklid); without any, the room and all of them.
ONLY = [a for a in sys.argv[sys.argv.index("--") + 1:] if not a.startswith("--")] if "--" in sys.argv else []
if not ONLY:
    s = setup(0.03)
    tiles = shell()
    props = lumber()
    # The moon through the round window, along the boards toward the chair; and a little of it everywhere.
    d = bpy.data.lights.new("moon", "SPOT")
    d.energy, d.color, d.spot_size, d.spot_blend, d.shadow_soft_size = 900, (0.50, 0.66, 1.0), 0.5, 0.2, 0.05
    o = bpy.data.objects.new("moon", d)
    o.location = app(WIN[0], WIN[1], -H + 0.12)
    o.rotation_euler = (app(0.2, 0, -0.75) - o.location).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(o)
    lamp(WIN[0], WIN[1], -H + 0.35, 7, (0.5, 0.66, 1.0), 0.25)
    for n, at in (("far", (0.1, 1.2, -2)), ("left", (-2, 1.1, -0.4)), ("right", (2, 1.1, -0.4)), ("behind", (0, 1.3, 2))):
        view("attic_" + n, (0, 1.2, 0.5 if n != "behind" else -0.5), at)
    unwrap(props)
    bake(tiles, "loft", 4096)
    bake(props, "lumber", 4096)
    export(tiles, "loft")
    export(props, "lumber")

for make, size, world in ((hatch, 2048, 0.0), (ladder, 1024, 0.12), (laddertop, 1024, 0.12), (trunk, 1024, 0.08), (trunklid, 1024, 0.08)):
    if ONLY and make.__name__ not in ONLY:
        continue
    s = setup(world)
    o = make()
    if make is hatch:
        view("attic_hatch", (0.25, -1.1, 0.9), (0, 0.6, -0.1), 70)
    if make is trunk:
        view("attic_trunk", (0.5, 0.8, 0.9), (0, 0.12, 0), 50)
    if make is trunklid:
        view("attic_lid", (0.5, 0.6, 0.9), (0, 0.05, 0.15), 50)
    unwrap([o])
    bake([o], o.name, size)
    export([o], o.name)
