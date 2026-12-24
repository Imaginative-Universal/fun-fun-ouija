"""The candles, the window and the book (Blender 5.1, background), with their light baked into their pictures.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/props.py -- candle|window|book|case|parlor|salt|bones [--draft]

Writes app/src/main/assets/props/<name>.glb and <name>.jpg (candle_lit.jpg too: the same candles with the flame inside the
wax) and shots/prop_<name>_*.png, the baked thing as the game shows it. App axes: x right, y up, z toward the player.
- candle: objects "ivory" (0.10 m to the rim, in a brass pan) and "blood" (0.06 m), each with its foot at the origin.
- window: objects "casing" (on the wall: old wood, with what is left of the curtains) and "sash" (the boards that line the
  hole and the panes, set 0.10 m back in the wall), facing +z round an opening 0.68 by 0.92 m.
- case: objects "case" (a wooden box, its foot at the origin), "lid" (shut; it turns about its own origin, the hinge at the
  back) and "knob" (the red button, up; it goes down 9 mm).
- parlor: what plays by itself at the seance: "tambourine" (its skin up, its middle at the origin), "trumpet" (tin, for spirits to
  speak through; its mouthpiece at the origin, opening toward +y) and "bow" (along x, its middle at the origin, the hair down).
- salt: object "salt", a stoneware bowl of coarse salt that hands have been in, its foot at the origin, 0.066 m to the rim.
- bones: a person's right hand to the elbow, every bone by itself, its near end at the origin, along +y, the back of the hand toward +z:
  "f<finger>_<n>" (0 first finger .. 3 little; n 0 in the palm .. 3 the tip), "t_<n>" the thumb, "carpus" and "arm".
- book: objects "right" and "left", a cover with its half of the leaves, the spine at x = 0, lying open.
"""
import math
import random
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Vector, noise as mn

ROOT = Path(__file__).resolve().parents[2]
OUT, SHOTS = ROOT / "app/src/main/assets/props", ROOT / "shots"
what = sys.argv[sys.argv.index("--") + 1]
DRAFT = "--draft" in sys.argv
rnd = random.Random(7)


def app(x, y, z): return Vector((x, -z, y))


bpy.ops.wm.read_factory_settings(use_empty=True)
S = bpy.context.scene
S.render.engine = "CYCLES"
S.view_settings.view_transform = "Standard"
pref = bpy.context.preferences.addons["cycles"].preferences
pref.compute_device_type = "OPTIX"
pref.get_devices()
for d in pref.devices:
    d.use = d.type == "OPTIX"
S.cycles.device = "GPU"
S.cycles.samples = 48 if DRAFT else 384
S.cycles.use_denoising = True
W = bpy.data.worlds.new("w")
W.use_nodes = True
S.world = W
BG = next(n for n in W.node_tree.nodes if n.type == "BACKGROUND")


def sky(c, k): BG.inputs[0].default_value, BG.inputs[1].default_value = (*c, 1), k


def lamp(x, y, z, watts, c=(1, 0.55, 0.24), r=0.02):
    d = bpy.data.lights.new("lamp", "POINT")
    d.energy, d.color, d.shadow_soft_size = watts, c, r
    o = bpy.data.objects.new("lamp", d)
    o.location = app(x, y, z)
    bpy.context.collection.objects.link(o)
    return o


def mat(name, build):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    build(n, l, next(x for x in n if x.type == "BSDF_PRINCIPLED"))
    return m


def tex(n, l, scale, stretch=(1, 1, 1), detail=8, rough=0.65):
    c, p, t = n.new("ShaderNodeTexCoord"), n.new("ShaderNodeMapping"), n.new("ShaderNodeTexNoise")
    p.inputs["Scale"].default_value = stretch
    l.new(c.outputs["Object"], p.inputs[0]); l.new(p.outputs[0], t.inputs["Vector"])
    t.inputs["Scale"].default_value, t.inputs["Detail"].default_value, t.inputs["Roughness"].default_value = scale, detail, rough
    return t.outputs[0]


def ramp(n, l, src, stops):
    r = n.new("ShaderNodeValToRGB")
    e = r.color_ramp.elements
    while len(e) < len(stops):
        e.new(0.5)
    for k, (p, c) in zip(e, stops):
        k.position, k.color = p, (*c, 1)
    l.new(src, r.inputs[0])
    return r.outputs[0]


def bump(n, l, b, h, strength, dist):
    u = n.new("ShaderNodeBump")
    u.inputs["Strength"].default_value, u.inputs["Distance"].default_value = strength, dist
    l.new(h, u.inputs["Height"]); l.new(u.outputs[0], b.inputs["Normal"])


def mesh(name, verts, faces, m, smooth=True):
    me = bpy.data.meshes.new(name)
    me.from_pydata([app(*v) for v in verts], [], faces)
    o = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(o)
    me.materials.append(m)
    for p in me.polygons:
        p.use_smooth = smooth
    return o


def lathe(name, prof, m, seg=64, wob=None):
    """prof: (radius, height) from the bottom up."""
    v, f = [], []
    for r, y in prof:
        for i in range(seg):
            a = 2 * math.pi * i / seg
            k = r * (1 + (wob(a, y) if wob else 0))
            v.append((k * math.cos(a), y, k * math.sin(a)))
    for j in range(len(prof) - 1):
        for i in range(seg):
            q = (i + 1) % seg
            f.append((j * seg + i, (j + 1) * seg + i, (j + 1) * seg + q, j * seg + q))
    f.append(tuple(range(seg))); f.append(tuple((len(prof) - 1) * seg + i for i in reversed(range(seg))))
    return mesh(name, v, f, m)


def box(x, y, z, sx, sy, sz, m, bevel=0.004, seg=3, rz=0.0):
    bpy.ops.mesh.primitive_cube_add(size=1, location=app(x, y, z))
    o = bpy.context.object
    o.scale = (sx, sz, sy)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    o.rotation_euler = (0, -rz, 0)
    b = o.modifiers.new("b", "BEVEL")
    b.width, b.segments = bevel, seg
    bpy.ops.object.modifier_apply(modifier="b")
    o.data.materials.append(m)
    for p in o.data.polygons:
        p.use_smooth = True
    return o


def join(objs, name):
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    if len(objs) > 1:
        bpy.ops.object.join()
    o = bpy.context.object
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.normals_make_consistent(inside=False); bpy.ops.object.mode_set(mode="OBJECT")
    o.name = o.data.name = name
    return o


def atlas(objs, angle=62, margin=0.004):
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
        u = o.data.uv_layers.new(name="atlas")
        o.data.uv_layers.active = u
        u.active_render = True
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(angle), island_margin=margin, area_weight=0.0, scale_to_bounds=False)
    bpy.ops.object.mode_set(mode="OBJECT")


def bake(objs, file, size, lift=1.5, clear=True, img=None, hide=()):
    size = size // 4 if DRAFT else size
    img = img or bpy.data.images.new(file, size, size)
    for m in {m for o in objs for m in o.data.materials}:
        t = m.node_tree.nodes.new("ShaderNodeTexImage")
        t.image = img
        m.node_tree.nodes.active = t
    for h in hide:
        h.hide_render = True
    for i, o in enumerate(objs):
        bpy.ops.object.select_all(action="DESELECT")
        o.select_set(True)
        bpy.context.view_layer.objects.active = o
        bpy.ops.object.bake(type="COMBINED", margin=8, use_clear=clear and i == 0)
    for h in hide:
        h.hide_render = False
    return img


def save(img, file, lift=1.5):
    S.render.image_settings.file_format = "JPEG"
    S.render.image_settings.quality = 93
    a = np.empty(img.size[0] * img.size[1] * 4, np.float32)
    img.pixels.foreach_get(a)
    a = a.reshape(-1, 4)
    a[:, :3] = 1 - (1 - np.clip(a[:, :3], 0, 1)) ** lift
    img.pixels.foreach_set(a.ravel())
    img.filepath_raw, img.file_format = str(OUT / f"{file}.jpg"), "JPEG"
    img.save()
    print("baked", file, img.size[0])


# Lids: shown open, exported shut.
SHUT = []


def finish(objs, name, img, views, extra=None):
    """Puts the baked picture on, takes the views as the game will show it, and exports."""
    def shown(i):
        m = bpy.data.materials.new("baked")
        m.use_nodes = True
        n, l = m.node_tree.nodes, m.node_tree.links
        n.clear()
        t, e, out = n.new("ShaderNodeTexImage"), n.new("ShaderNodeEmission"), n.new("ShaderNodeOutputMaterial")
        t.image = i
        l.new(t.outputs[0], e.inputs[0]); l.new(e.outputs[0], out.inputs[0])
        return m
    for o in objs:
        for u in [u.name for u in o.data.uv_layers if u.name != "atlas"]:
            o.data.uv_layers.remove(o.data.uv_layers[u])
    for k, (eye, at, fov, im) in enumerate(views):
        m = shown(im)
        for o in objs:
            o.data.materials.clear(); o.data.materials.append(m)
        c = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
        bpy.context.collection.objects.link(c)
        c.location = app(*eye)
        c.rotation_euler = (app(*at) - app(*eye)).to_track_quat("-Z", "Y").to_euler()
        c.data.angle, c.data.clip_start = math.radians(fov), 0.005
        S.camera = c
        sky((0.12, 0.12, 0.14), 1.0)
        S.render.resolution_x, S.render.resolution_y = 800, 800
        S.cycles.samples = 24
        S.render.image_settings.file_format = "PNG"
        S.render.filepath = str(SHOTS / f"prop_{name}_{k}.png")
        bpy.ops.render.render(write_still=True)
    for o in SHUT:
        o.rotation_euler.x = 0
    if name in ("parlor", "bones"):
        for o in objs:
            o.location = o.rotation_euler = (0, 0, 0)
    for o in objs:
        o.data.materials.clear()
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(OUT / f"{name}.glb"), export_format="GLB", use_selection=True, export_yup=True,
                              export_apply=True, export_materials="NONE", export_animations=False)
    print("exported", name, [(o.name, len(o.data.polygons)) for o in objs])


# ---------------------------------------------------------------- the candles
def wax(name, c, sub):
    def build(n, l, b):
        g = tex(n, l, 90)
        l.new(ramp(n, l, g, [(0.3, tuple(v * 0.82 for v in c)), (0.7, c)]), b.inputs["Base Color"])
        b.inputs["Subsurface Weight"].default_value = 0.85
        b.inputs["Subsurface Radius"].default_value = sub
        b.inputs["Subsurface Scale"].default_value = 0.020
        b.inputs["Roughness"].default_value = 0.38
        bump(n, l, b, g, 0.12, 0.0006)
    return mat(name, build)


def candle(name, tall, r, m, seed, runs):
    """A candle that has burned a while: a hollow of melted wax round the wick, a low place in the rim, runs down the side."""
    q = random.Random(seed)
    low = q.random() * 6.28

    def rim(a): return 0.0035 * math.cos(a - low) + 0.0012 * math.sin(3 * a + seed)
    seg, v, f = 72, [], []
    prof = [(1.10, 0.0), (1.06, 0.05), (1.0, 0.15), (0.985, 0.4), (0.975, 0.7), (0.97, 0.9), (0.985, 0.965), (0.96, 0.992), (0.86, 1.0), (0.74, 0.975), (0.5, 0.93), (0.2, 0.918)]
    for k, h in prof:
        for i in range(seg):
            a = 2 * math.pi * i / seg
            n = mn.noise(Vector((math.cos(a) * 1.6, math.sin(a) * 1.6, h * 5 + seed)))
            rr = r * k * (1 + 0.035 * n)
            v.append((rr * math.cos(a), tall * h - (rim(a) + 0.002) * max(0, (h - 0.6) / 0.4) ** 2 * (1 if k > 0.6 else 0.45), rr * math.sin(a)))
    for j in range(len(prof) - 1):
        for i in range(seg):
            p = (i + 1) % seg
            f.append((j * seg + i, (j + 1) * seg + i, (j + 1) * seg + p, j * seg + p))
    f.append(tuple(range(seg))); f.append(tuple((len(prof) - 1) * seg + i for i in reversed(range(seg))))
    parts = [mesh("body", v, f, m)]
    for k in range(runs):
        # A run of wax: a chain of balls close enough to melt together, fattest at its end.
        a = low + math.pi + q.gauss(0, 0.9) if k < runs * 0.6 else q.random() * 6.28
        top, end = 0.985, q.uniform(0.02, 0.72) if k else 0.0
        n = 34
        for i in range(n + 1):
            t = i / n
            h = top + (end - top) * t
            w = r * (0.15 + 0.07 * (k % 3 == 0)) * (0.8 + 0.35 * math.sin(t * 9 + k) * 0.4 + 0.9 * max(0, t - 0.86) / 0.14)
            aa = a + 0.10 * math.sin(t * 5 + k * 2)
            rr = r * (1.03 + 0.12 * max(0, 0.12 - h) / 0.12)
            bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=2, radius=w, location=app(rr * math.cos(aa), tall * h - (rim(aa) + 0.002) * max(0, (h - 0.6) / 0.4) ** 2, rr * math.sin(aa)))
            o = bpy.context.object
            o.scale = (1, 1, 1.5)
            o.data.materials.append(m)
            parts.append(o)
    # What has run down to the foot lies there in a skirt.
    parts.append(lathe("skirt", [(r * 1.34, 0.0), (r * 1.32, 0.0014), (r * 1.18, 0.0030), (r * 0.9, 0.0050)], m, 64, lambda a, y: 0.13 * mn.noise(Vector((math.cos(a) * 1.4, math.sin(a) * 1.4, seed * 3.3)))))
    o = join(parts, "wax")
    k = o.modifiers.new("r", "REMESH")
    k.mode, k.voxel_size = "VOXEL", r * 0.022
    bpy.ops.object.modifier_apply(modifier="r")
    k = o.modifiers.new("s", "CORRECTIVE_SMOOTH" if False else "SMOOTH")
    k.factor, k.iterations = 0.5, 4
    bpy.ops.object.modifier_apply(modifier="s")
    k = o.modifiers.new("d", "DECIMATE")
    k.ratio = min(1.0, 5200 / len(o.data.polygons))
    bpy.ops.object.modifier_apply(modifier="d")
    for p in o.data.polygons:
        p.use_smooth = True
    o.data.materials.clear(); o.data.materials.append(m)
    # The wick: burnt, bent at its end.
    v, f, n = [], [], 9
    for i in range(n):
        t = i / (n - 1)
        c = Vector((0.0032 * t * t, tall * 0.90 + 0.017 * t * (1 - 0.18 * t), 0.0))
        w = 0.00095 * (1 - 0.35 * t)
        for j in range(8):
            a = math.tau * j / 8
            v.append((c.x + w * math.cos(a), c.y, c.z + w * math.sin(a)))
    for i in range(n - 1):
        for j in range(8):
            f.append((i * 8 + j, (i + 1) * 8 + j, (i + 1) * 8 + (j + 1) % 8, i * 8 + (j + 1) % 8))
    f.append(tuple((n - 1) * 8 + j for j in reversed(range(8))))
    return [o, mesh("wick", v, f, MATS["char"])]


def candles():
    global MATS
    MATS = {
        "char": mat("char", lambda n, l, b: (setattr(b.inputs["Base Color"], "default_value", (0.012, 0.010, 0.009, 1)), setattr(b.inputs["Roughness"], "default_value", 0.95))),
        "brass": mat("brass", lambda n, l, b: (l.new(ramp(n, l, tex(n, l, 60), [(0.32, (0.07, 0.045, 0.018)), (0.62, (0.42, 0.27, 0.085))]), b.inputs["Base Color"]), setattr(b.inputs["Roughness"], "default_value", 0.35), bump(n, l, b, tex(n, l, 110), 0.2, 0.0006))),
    }
    ivory, blood = wax("ivory", (0.80, 0.68, 0.46), (1.0, 0.42, 0.14)), wax("bloodwax", (0.115, 0.006, 0.007), (1.0, 0.12, 0.05))
    pan = lathe("pan", [(0.030, 0.0), (0.036, 0.0005), (0.0425, 0.0028), (0.0468, 0.0083), (0.0474, 0.0094), (0.0464, 0.0098), (0.0446, 0.0086), (0.0405, 0.0050), (0.0262, 0.0040), (0.0256, 0.0092), (0.0248, 0.0097), (0.0240, 0.0092), (0.0236, 0.0040)], MATS["brass"])
    # Its handle: a ring standing off the side.
    bpy.ops.mesh.primitive_torus_add(major_radius=0.011, minor_radius=0.0019, major_segments=32, minor_segments=10, location=app(0.0555, 0.010, 0), rotation=(math.pi / 2, 0, 0))
    ring = bpy.context.object
    ring.data.materials.append(MATS["brass"])
    a = candle("ivory", 0.096, 0.0155, ivory, 3, 9)
    for o in a:
        o.location.z += 0.004
    ob = join(a + [pan, ring], "ivory")
    bl = join(candle("blood", 0.06, 0.0135, blood, 8, 7), "blood")
    bl.location.x = 1.0
    atlas([ob, bl])
    floor = box(0.5, -0.02, 0, 4, 0.04, 4, mat("table", lambda n, l, b: setattr(b.inputs["Base Color"], "default_value", (0.10, 0.06, 0.035, 1))))
    sky((1.0, 0.82, 0.62), 0.42)
    lamps = [lamp(0.4 + x, 0.5, 0.5, 5.5, (1, 0.78, 0.55), 0.15) for x in (0, 1)]
    off = bake([ob, bl], "candle", 2048)
    for x in lamps:
        x.data.energy = 0.9
    sky((1.0, 0.75, 0.5), 0.13)
    for x, top in ((0.0, 0.121), (1.0, 0.079)):
        lamp(x, top, 0, 0.085, (1, 0.52, 0.17), 0.004)
    lit = bake([ob, bl], "candle_lit", 2048)
    bl.location.x = 0.16
    save(off, "candle"); save(lit, "candle_lit")
    floor.hide_render = True
    finish([ob, bl], "candle", off, [((0.08, 0.16, 0.30), (0.07, 0.05, 0), 38, off), ((0.08, 0.16, 0.30), (0.07, 0.05, 0), 38, lit), ((0.02, 0.20, 0.12), (0.0, 0.08, 0), 40, lit)])


# ---------------------------------------------------------------- the window
def window():
    w, h = 0.34, 0.46

    def painted(n, l, b):
        grain = tex(n, l, 9, (9, 9, 1.2))
        wood = ramp(n, l, grain, [(0.28, (0.060, 0.030, 0.014)), (0.5, (0.17, 0.088, 0.041)), (0.74, (0.31, 0.175, 0.088))])
        paint = ramp(n, l, tex(n, l, 30), [(0.3, (0.30, 0.29, 0.245)), (0.7, (0.50, 0.485, 0.42))])
        flake = ramp(n, l, tex(n, l, 13, (1.6, 1.6, 0.7), 12, 0.74), [(0.375, (0, 0, 0)), (0.40, (1, 1, 1))])
        mx = n.new("ShaderNodeMix")
        mx.data_type = "RGBA"
        cols = [s for s in mx.inputs if s.type == "RGBA"]
        l.new(flake, mx.inputs[0]); l.new(paint, cols[0]); l.new(wood, cols[1])
        l.new(next(s for s in mx.outputs if s.type == "RGBA"), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.62
        inv = n.new("ShaderNodeMath")
        inv.operation = "MULTIPLY_ADD"
        l.new(flake, inv.inputs[0]); inv.inputs[1].default_value = -1.0; l.new(grain, inv.inputs[2])
        bump(n, l, b, inv.outputs[0], 0.55, 0.0035)
    P = mat("painted", painted)
    iron = mat("iron", lambda n, l, b: (l.new(ramp(n, l, tex(n, l, 70), [(0.35, (0.02, 0.014, 0.010)), (0.7, (0.13, 0.06, 0.03))]), b.inputs["Base Color"]), setattr(b.inputs["Roughness"], "default_value", 0.55)))

    def cloth(n, l, b):
        c = n.new("ShaderNodeTexCoord")
        g = tex(n, l, 5, (1, 1, 0.5))
        l.new(ramp(n, l, g, [(0.3, (0.16, 0.13, 0.10)), (0.72, (0.46, 0.42, 0.34))]), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.95
        bump(n, l, b, tex(n, l, 420), 0.25, 0.0008)
    C = mat("cloth", cloth)
    parts = []
    back_z = -0.10
    # The casing: three steps of moulding round the opening, a head board and a sill on brackets.
    for out, wide, deep, z in ((0.0, 0.030, 0.056, 0.012), (0.030, 0.066, 0.036, 0.012), (0.096, 0.022, 0.054, 0.018)):
        for s in (-1, 1):
            parts.append(box(s * (w + out + wide / 2), 0, z, wide, 2 * h + 2 * out + (0 if out == 0 else 0.02), deep, P, 0.006, 4))
        parts.append(box(0, h + out + wide / 2, z, 2 * w + 2 * (out + wide), wide, deep, P, 0.006, 4))
    parts.append(box(0, h + 0.138, 0.030, 2 * w + 0.31, 0.036, 0.088, P, 0.008, 4))
    parts.append(box(0, h + 0.163, 0.036, 2 * w + 0.36, 0.016, 0.112, P, 0.005, 3))
    parts.append(box(0, -h - 0.020, 0.052, 2 * w + 0.33, 0.040, 0.160, P, 0.011, 5))
    parts.append(box(0, -h - 0.083, 0.018, 2 * w + 0.23, 0.086, 0.034, P, 0.008, 4))
    casing, parts = parts, []
    # The wall is thick: boards line the hole, and a stop runs round it before the panes.
    for s in (-1, 1):
        parts.append(box(s * (w + 0.006), 0, -0.088, 0.020, 2 * h + 0.02, 0.200, P, 0.003, 2))
        parts.append(box(s * (w - 0.010), 0, back_z + 0.026, 0.014, 2 * h, 0.014, P, 0.003, 2))
    for s in (-1, 1):
        parts.append(box(0, s * (h + 0.006), -0.088, 2 * w + 0.02, 0.020, 0.200, P, 0.003, 2))
    parts.append(box(0, h - 0.010, back_z + 0.026, 2 * w, 0.014, 0.014, P, 0.003, 2))
    # Two sashes, the lower in front, each with its bars.
    for y0, y1, z in ((-h, 0.022, back_z), (-0.012, h, back_z - 0.030)):
        ym, hh = (y0 + y1) / 2, y1 - y0
        for s in (-1, 1):
            parts.append(box(s * (w - 0.017), ym, z, 0.036, hh, 0.030, P, 0.005, 3))
        parts.append(box(0, y0 + 0.018 if y0 < -0.1 else y0 + 0.014, z, 2 * w, 0.038 if y0 < -0.1 else 0.030, 0.030, P, 0.005, 3))
        parts.append(box(0, y1 - 0.015, z, 2 * w, 0.032, 0.030, P, 0.005, 3))
        for x in (-w / 3, w / 3):
            parts.append(box(x, ym, z, 0.015, hh, 0.022, P, 0.005, 3))
    parts.append(box(0, 0.030, back_z + 0.012, 0.050, 0.013, 0.026, iron, 0.004, 3))
    parts.append(box(0.012, 0.041, back_z + 0.016, 0.034, 0.010, 0.010, iron, 0.004, 3, 0.35))
    for x in (-0.17, 0.17):
        parts.append(box(x, -h + 0.040, back_z + 0.020, 0.060, 0.011, 0.016, iron, 0.004, 3))
    sash, parts = parts, casing
    # The rod, and what is left of the curtains, drawn back so that the wood is seen.
    bpy.ops.mesh.primitive_cylinder_add(radius=0.0065, depth=2 * w + 0.60, vertices=20, location=app(0, h + 0.072, 0.105), rotation=(0, math.pi / 2, 0))
    bpy.context.object.data.materials.append(iron)
    parts.append(bpy.context.object)
    for s in (-1, 1):
        bpy.ops.mesh.primitive_uv_sphere_add(radius=0.015, segments=20, ring_count=12, location=app(s * (w + 0.305), h + 0.072, 0.105))
        bpy.context.object.data.materials.append(iron)
        parts.append(bpy.context.object)
        q = random.Random(31 + s)
        nu, nv = 110, 80
        v, f = [], []
        x0, x1 = w + 0.285, w + 0.098
        long = [1.02 + 0.05 * math.sin(i * 0.21) + 0.10 * mn.noise(Vector((i * 0.09, s * 5.0, 0))) + (0.05 * mn.noise(Vector((i * 0.8, s * 2.0, 3)))) for i in range(nu + 1)]
        for j in range(nv + 1):
            t = j / nv
            for i in range(nu + 1):
                u = i / nu
                # Gathered at the rod, hanging in folds that widen and wander; drawn in a little half way down.
                fold = math.sin(u * 34 + 0.9 * math.sin(t * 2.2 + s) + 0.5 * mn.noise(Vector((u * 4, t * 2, s))))
                pinch = 1 - 0.22 * math.exp(-((t - 0.55) / 0.22) ** 2)
                x = x0 + (x1 - x0) * u * pinch
                v.append((s * x, h + 0.072 - t * long[i] * 0.93, 0.105 + fold * (0.009 + 0.010 * t) + 0.012 * mn.noise(Vector((u * 2, t * 3, 9 + s)))))
        for j in range(nv):
            for i in range(nu):
                # Holes, and long tears that run up from the hem.
                c = Vector((i * 0.10, j * 0.035, s * 7))
                if mn.noise(c) > 0.46 or (j > nv * 0.5 and mn.noise(Vector((i * 0.21, 0.02 * j, s * 11.0))) > 0.52 - 0.18 * (j / nv)):
                    continue
                a = j * (nu + 1) + i
                f.append((a, a + 1, a + nu + 2, a + nu + 1))
        parts.append(mesh("curtain", v, f, C))
    o, q = join(parts, "casing"), join(sash, "sash")
    print("window faces", len(o.data.polygons), len(q.data.polygons))
    atlas([o, q], 50, 0.002)
    # The wall it hangs on, for the shadows round it; the moon behind, a little lamplight in front.
    wall = mat("wall", lambda n, l, b: setattr(b.inputs["Base Color"], "default_value", (0.5, 0.48, 0.44, 1)))
    W0, H0 = w + 0.020, h + 0.020
    back = [box(s * (W0 + 1.0), 0, -0.11, 2.0, 4, 0.20, wall) for s in (-1, 1)] + [box(0, s * (H0 + 1.0), -0.11, 2 * W0, 2.0, 0.20, wall) for s in (-1, 1)]
    sky((0.42, 0.52, 0.72), 0.30)
    moon = bpy.data.lights.new("moon", "AREA")
    moon.energy, moon.color, moon.size = 20, (0.42, 0.62, 1.0), 0.7
    mo = bpy.data.objects.new("moon", moon)
    mo.location = app(0.5, 0.9, -1.3)
    mo.rotation_euler = (app(0, 0, 0) - app(0.5, 0.9, -1.3)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(mo)
    lamp(-0.5, 0.25, 1.5, 34, (1, 0.72, 0.46), 0.2)
    img = bake([o, q], "window", 2048)
    for b in back:
        b.hide_render = True
    save(img, "window", 1.4)
    finish([o, q], "window", img, [((0, 0.05, 1.9), (0, 0.02, 0), 46, img), ((0.75, 0.2, 0.9), (0.1, 0, 0), 46, img), ((-0.28, 0.2, 0.45), (-0.25, 0.1, 0), 46, img)])


# ---------------------------------------------------------------- the book
def book():
    BW, D, T = 0.200, 0.280, 0.026
    photo = bpy.data.images.load(str(ROOT / "media/ghost/leather.png"))

    def cover(n, l, b):
        u = n.new("ShaderNodeUVMap")
        u.uv_map = "photo"
        t = n.new("ShaderNodeTexImage")
        t.image = photo
        t.extension = "EXTEND"
        l.new(u.outputs[0], t.inputs[0])
        l.new(t.outputs[0], b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.42
        bw = n.new("ShaderNodeRGBToBW")
        l.new(t.outputs[0], bw.inputs[0])
        bump(n, l, b, bw.outputs[0], 0.35, 0.002)
    L = mat("cover", cover)

    def hide(n, l, b):
        g = tex(n, l, 55, detail=12, rough=0.72)
        l.new(ramp(n, l, g, [(0.30, (0.012, 0.006, 0.005)), (0.58, (0.060, 0.022, 0.014)), (0.74, (0.19, 0.085, 0.035))]), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.45
        bump(n, l, b, g, 0.5, 0.0012)
    K = mat("hide", hide)

    def leaves(n, l, b):
        # Hundreds of leaves, seen on edge: lines that run level and waver, darker where fingers have been.
        g = tex(n, l, 10, (3, 3, 330), 6, 0.7)
        st = tex(n, l, 16, detail=8)
        a = ramp(n, l, g, [(0.30, (0.10, 0.060, 0.026)), (0.52, (0.46, 0.34, 0.19)), (0.75, (0.66, 0.54, 0.35))])
        s = ramp(n, l, st, [(0.34, (0.30, 0.22, 0.15)), (0.62, (1, 1, 1))])
        m = n.new("ShaderNodeMix")
        m.data_type, m.blend_type = "RGBA", "MULTIPLY"
        m.inputs[0].default_value = 1.0
        c = [q for q in m.inputs if q.type == "RGBA"]
        l.new(a, c[0]); l.new(s, c[1])
        l.new(next(q for q in m.outputs if q.type == "RGBA"), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.95
        bump(n, l, b, g, 0.9, 0.0014)
    E = mat("leaves", leaves)
    brass = mat("brass", lambda n, l, b: (l.new(ramp(n, l, tex(n, l, 80), [(0.34, (0.045, 0.034, 0.016)), (0.64, (0.50, 0.33, 0.11))]), b.inputs["Base Color"]), setattr(b.inputs["Roughness"], "default_value", 0.3), bump(n, l, b, tex(n, l, 130), 0.25, 0.0006)))

    def half(s, name):
        parts = []
        board = box(s * (BW / 2 + 0.004), 0.0035, 0, BW + 0.010, 0.007, D + 0.018, L, 0.0026, 4)
        uv = board.data.uv_layers.new(name="photo")
        for lp in board.data.loops:
            c = board.data.vertices[lp.vertex_index].co
            px, pz = board.location.x + c.x, -(board.location.y + c.y)
            # The photograph's cover, in pixels of 1024 x 1408: the spine's joint at 112, the fore edge at 962.
            k = min(max(abs(px) / (BW + 0.009), 0), 1)
            uv.data[lp.index].uv = ((112 + 850 * k) / 1024, 1 - (74 + 1248 * min(max((pz + (D + 0.018) / 2) / (D + 0.018), 0), 1)) / 1408)
        parts.append(board)
        # The leaves: a block whose sides wander in and out, sheaf by sheaf.
        nx, ny, nz = 24, 14, 40
        v, f, idx = [], [], {}

        def at(i, j, k):
            key = (i, j, k)
            if key not in idx:
                x, y, z = i / nx, j / ny, k / nz * 2 - 1
                n = mn.noise(Vector((y * 9, z * 1.5 + x * 2, s * 4.0))) * 0.0016 + mn.noise(Vector((y * 30, z * 6, s))) * 0.0007
                ex = (BW - 0.004) * x + (n if i == nx else 0)
                ez = z * (D / 2) + (n * (1 if z > 0 else -1) if k in (0, nz) else 0)
                idx[key] = len(v)
                v.append((s * ex, 0.007 + (T - 0.0072) * y + (0.0032 * math.sin(math.pi * x) if j == ny else 0), ez))
            return idx[key]
        for i in range(nx):
            for k in range(nz):
                f.append((at(i, ny, k), at(i + 1, ny, k), at(i + 1, ny, k + 1), at(i, ny, k + 1)))
        for j in range(ny):
            for k in range(nz):
                f.append((at(nx, j, k), at(nx, j + 1, k), at(nx, j + 1, k + 1), at(nx, j, k + 1)))
            for i in range(nx):
                for k in (0, nz):
                    f.append((at(i, j, k), at(i + 1, j, k), at(i + 1, j + 1, k), at(i, j + 1, k)))
        parts.append(mesh("block", v, f, E))
        # Its half of the spine, rounded, with raised cords across it.
        n, v, f = 10, [], []
        for k in range(61):
            z = (k / 60 * 2 - 1) * (D + 0.016) / 2
            cord = sum(math.exp(-((z - c) / 0.0042) ** 2) for c in (-0.105, -0.052, 0.0, 0.052, 0.105))
            for i in range(n + 1):
                a = i / n * math.pi / 2
                r = 0.0105 + 0.0026 * cord
                v.append((-s * r * math.sin(a), T - T * math.cos(a), z))
        for k in range(60):
            for i in range(n):
                q = k * (n + 1) + i
                f.append((q, q + 1, q + n + 2, q + n + 1))
        sp = mesh("spine", v, f, K)
        m = sp.modifiers.new("s", "SOLIDIFY")
        m.thickness = 0.0022
        bpy.context.view_layer.objects.active = sp
        bpy.ops.object.modifier_apply(modifier="s")
        parts.append(sp)
        # Brass on the corners, cut to a point and studded; and half a clasp.
        for z in (-1, 1):
            X, Z = s * (BW + 0.0105), z * (D / 2 + 0.0105)
            for y0, y1 in ((-0.0012, 0.0004),):
                pts = [(X, Z), (X - s * 0.040, Z), (X - s * 0.034, Z - z * 0.010), (X - s * 0.020, Z - z * 0.013), (X - s * 0.013, Z - z * 0.020), (X - s * 0.010, Z - z * 0.034), (X, Z - z * 0.040)]
                v = [(x, y0, q) for x, q in pts] + [(x, y1, q) for x, q in pts]
                k = len(pts)
                parts.append(mesh("corner", v, [tuple(range(k)), tuple(range(2 * k - 1, k - 1, -1))] + [(i, (i + 1) % k, (i + 1) % k + k, i + k) for i in range(k)], brass, False))
            parts.append(box(X + s * 0.0004, 0.0034, Z - z * 0.020, 0.0018, 0.0090, 0.040, brass, 0.0005, 2))
            parts.append(box(X - s * 0.020, 0.0034, Z + z * 0.0004, 0.040, 0.0090, 0.0018, brass, 0.0005, 2))
            for dx, dz in ((0.007, 0.007), (0.028, 0.006), (0.006, 0.028)):
                bpy.ops.mesh.primitive_uv_sphere_add(radius=0.0026, segments=14, ring_count=8, location=app(X - s * dx, -0.0012, Z - z * dz))
                bpy.context.object.scale.z = 0.55
                bpy.context.object.data.materials.append(brass)
                parts.append(bpy.context.object)
        for z in (-0.062, 0.062):
            parts.append(box(s * (BW + 0.0100), T * 0.52, z, 0.0024, T * 1.0, 0.020, brass, 0.0008, 2))
            parts.append(box(s * (BW - 0.008), -0.0010, z, 0.038, 0.0024, 0.020, brass, 0.0008, 2))
        return join(parts, name)
    right, left = half(1, "right"), half(-1, "left")
    atlas([right, left], 60, 0.003)
    # Each side of it will be uppermost in turn, so it is lit from all round, a little more from the player's left.
    sky((1.0, 0.86, 0.70), 0.42)
    lamp(-0.5, 0.5, 0.45, 9, (1, 0.74, 0.48), 0.06)
    lamp(0.45, -0.55, 0.40, 11, (1, 0.74, 0.48), 0.06)
    left.hide_render = True
    img = bake([right], "book", 2048)
    left.hide_render, right.hide_render = False, True
    bake([left], "book", 2048, clear=False, img=img)
    right.hide_render = False
    save(img, "book", 1.2)
    views = [((0.0, 0.42, 0.34), (0, 0, 0), 42, img)]
    finish([right, left], "book", img, views + [((-0.12, -0.45, 0.22), (-0.1, 0, 0), 40, img), ((0.34, 0.10, 0.28), (0.1, 0.01, 0.05), 36, img)])


# ---------------------------------------------------------------- the box with the button
def case():
    W2, D2, H = 0.080, 0.062, 0.078

    def wood(n, l, b):
        g = tex(n, l, 14, (1.0, 7, 7), 10, 0.7)
        w = ramp(n, l, g, [(0.30, (0.030, 0.013, 0.007)), (0.52, (0.105, 0.045, 0.021)), (0.74, (0.20, 0.095, 0.045))])
        wear = ramp(n, l, tex(n, l, 34, (1, 1, 1), 12, 0.8), [(0.56, (1, 1, 1)), (0.70, (0.42, 0.36, 0.30))])
        m = n.new("ShaderNodeMix")
        m.data_type, m.blend_type = "RGBA", "MULTIPLY"
        m.inputs[0].default_value = 1.0
        c = [q for q in m.inputs if q.type == "RGBA"]
        l.new(w, c[0]); l.new(wear, c[1])
        l.new(next(q for q in m.outputs if q.type == "RGBA"), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.42
        bump(n, l, b, g, 0.45, 0.0012)
    O = mat("wood", wood)
    brass = mat("brass", lambda n, l, b: (l.new(ramp(n, l, tex(n, l, 90), [(0.34, (0.060, 0.042, 0.018)), (0.64, (0.46, 0.30, 0.10))]), b.inputs["Base Color"]), setattr(b.inputs["Roughness"], "default_value", 0.4)))
    felt = mat("felt", lambda n, l, b: (l.new(ramp(n, l, tex(n, l, 300), [(0.3, (0.010, 0.012, 0.010)), (0.7, (0.028, 0.034, 0.028))]), b.inputs["Base Color"]), setattr(b.inputs["Roughness"], "default_value", 1.0)))

    def red(n, l, b):
        l.new(ramp(n, l, tex(n, l, 60, detail=12, rough=0.75), [(0.30, (0.16, 0.006, 0.005)), (0.46, (0.52, 0.016, 0.012)), (0.75, (0.66, 0.030, 0.020))]), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.24
    R = mat("red", red)

    def stud(x, y, z, r, m, flat=0.5):
        bpy.ops.mesh.primitive_uv_sphere_add(radius=r, segments=14, ring_count=8, location=app(x, y, z))
        o = bpy.context.object
        o.scale.z = flat
        o.data.materials.append(m)
        return o
    t = 0.009
    parts = [box(s * (W2 - t / 2), H / 2 + 0.004, 0, t, H - 0.008, 2 * D2, O, 0.0016) for s in (-1, 1)]
    parts += [box(0, H / 2 + 0.004, s * (D2 - t / 2), 2 * W2 - 2 * t + 0.001, H - 0.008, t, O, 0.0012) for s in (-1, 1)]
    parts.append(box(0, 0.005, 0, 2 * W2 + 0.012, 0.010, 2 * D2 + 0.012, O, 0.003))
    parts.append(box(0, H - 0.024, 0, 2 * (W2 - t), 0.004, 2 * (D2 - t), felt, 0.0005))
    # What the button stands in: a brass plate with a screw at each corner, and a collar.
    parts.append(box(0, H - 0.0205, 0, 0.088, 0.0032, 0.074, brass, 0.0012))
    parts += [stud(x * 0.038, H - 0.0189, z * 0.031, 0.0032, brass) for x in (-1, 1) for z in (-1, 1)]
    parts.append(lathe("collar", [(0.0300, H - 0.020), (0.0296, H - 0.0135), (0.0280, H - 0.0118), (0.0262, H - 0.0130), (0.0258, H - 0.020)], brass, 64))
    # Corners bound in brass, and half a clasp.
    for x in (-1, 1):
        for z in (-1, 1):
            parts.append(box(x * (W2 - 0.0085), H * 0.5, z * (D2 + 0.0004), 0.019, 0.026, 0.0016, brass, 0.0006, 2))
            parts.append(box(x * (W2 + 0.0004), H * 0.5, z * (D2 - 0.0085), 0.0016, 0.026, 0.019, brass, 0.0006, 2))
            parts.append(stud(x * (W2 - 0.013), H * 0.5, z * (D2 + 0.0010), 0.0022, brass, 1.0))
    parts.append(box(0, H - 0.012, D2 + 0.0012, 0.020, 0.016, 0.0030, brass, 0.0009, 2))
    body = join(parts, "case")
    # The lid, built where it lies when shut, about its hinge.
    L, dz = 0.020, D2
    lid = [box(0, L - 0.004, dz, 2 * W2 + 0.006, 0.008, 2 * D2 + 0.006, O, 0.0028)]
    lid += [box(s * (W2 - t / 2), L / 2 - 0.004, dz, t, L - 0.007, 2 * D2, O, 0.0012) for s in (-1, 1)]
    lid += [box(0, L / 2 - 0.004, dz + s * (D2 - t / 2), 2 * W2 - 2 * t + 0.001, L - 0.007, t, O, 0.0012) for s in (-1, 1)]
    lid.append(box(0, L - 0.0088, dz, 2 * (W2 - t), 0.0016, 2 * (D2 - t), felt, 0.0004))
    lid.append(box(0, 0.006, 2 * D2 + 0.0014, 0.016, 0.018, 0.0030, brass, 0.0009, 2))
    lid += [box(x, L + 0.0004, dz, 0.012, 0.0014, 2 * D2 + 0.0064, brass, 0.0005, 2) for x in (-0.052, 0.052)]
    cover = join(lid, "lid")
    cover.location = app(0, H + 0.001, -D2)
    knob = join([lathe("knob", [(0.0250, -0.012), (0.0250, 0.004), (0.0242, 0.0070), (0.0205, 0.0096), (0.0140, 0.0116), (0.0070, 0.0125), (0.0008, 0.0128)], R, 64)], "knob")
    knob.location = app(0, H - 0.0118, 0)
    atlas([body, cover, knob], 60, 0.018)
    # Lit as it is seen: open, by candles in front of it.
    cover.rotation_euler.x = -1.85
    floor = box(0, -0.02, 0, 4, 0.04, 4, mat("table", lambda n, l, b: setattr(b.inputs["Base Color"], "default_value", (0.10, 0.06, 0.035, 1))))
    sky((1.0, 0.84, 0.66), 0.45)
    lamp(-0.35, 0.40, 0.42, 6, (1, 0.74, 0.48), 0.05); lamp(0.40, 0.30, 0.30, 4, (1, 0.70, 0.44), 0.05)
    img = bake([body, cover, knob], "case", 1024)
    save(img, "case", 1.0)
    SHUT.append(cover)
    floor.hide_render = True
    finish([body, cover, knob], "case", img, [((0.10, 0.30, 0.32), (0, 0.06, 0), 40, img), ((-0.26, 0.10, 0.24), (0, 0.05, 0), 40, img)])


def parlor():
    def old(lo, mid, hi, scale=22, stretch=(1, 1, 1), rough=0.5, metal=0.0, dent=0.4):
        def build(n, l, b):
            g = tex(n, l, scale, stretch, 10, 0.7)
            l.new(ramp(n, l, g, [(0.30, lo), (0.52, mid), (0.76, hi)]), b.inputs["Base Color"])
            b.inputs["Roughness"].default_value, b.inputs["Metallic"].default_value = rough, metal
            bump(n, l, b, g, dent, 0.0012)
        return build
    hoopm = mat("hoop", old((0.030, 0.012, 0.006), (0.12, 0.050, 0.022), (0.23, 0.11, 0.050), 16, (1, 1, 6)))
    skin = mat("skin", old((0.20, 0.13, 0.065), (0.47, 0.36, 0.22), (0.62, 0.52, 0.36), 9, rough=0.75, dent=0.2))
    brass = mat("brass", old((0.06, 0.042, 0.018), (0.34, 0.22, 0.075), (0.62, 0.43, 0.17), 80, rough=0.35))
    tin = mat("tin", old((0.050, 0.042, 0.036), (0.21, 0.205, 0.20), (0.42, 0.42, 0.41), 13, rough=0.38, dent=0.7))
    ebony = mat("ebony", old((0.006, 0.005, 0.005), (0.016, 0.013, 0.012), (0.045, 0.035, 0.03), 40, rough=0.35))
    hair = mat("hair", old((0.30, 0.27, 0.21), (0.55, 0.51, 0.42), (0.72, 0.68, 0.58), 40, (1, 40, 40), rough=0.7))
    R, H, W = 0.125, 0.050, 0.0065

    def ring(y, h, m, r=R):
        return lathe("ring", [(r - W, y - h / 2), (r, y - h / 2), (r + 0.0005, y), (r, y + h / 2), (r - W, y + h / 2), (r - W, y - h / 2 + 0.0001)], m, 96)
    # Two hoops with posts between them, and the jingles in the gaps.
    parts = []
    for o in (ring(0.0175, 0.015, hoopm), ring(-0.0175, 0.015, hoopm)):
        me = o.data
        # An open band, not a drum with two lids.
        import bmesh
        bm = bmesh.new(); bm.from_mesh(me)
        bmesh.ops.delete(bm, geom=[f for f in bm.faces if len(f.verts) > 4], context="FACES")
        bm.to_mesh(me); bm.free()
        parts.append(o)
    N = 7
    for i in range(N):
        a0 = 2 * math.pi * i / N
        for k in range(5):
            a = a0 + (k - 2) * 0.075
            parts.append(box((R - W / 2) * math.cos(a), 0, (R - W / 2) * math.sin(a), 0.0125, 0.022, W, hoopm, 0.0008, 2))
            parts[-1].rotation_euler = (0, 0, -a + math.pi / 2)
        a = a0 + math.pi / N
        for s in (-1, 1):
            j = lathe("jingle", [(0.0005, 0.0030), (0.006, 0.0032), (0.009, 0.0012), (0.0215, 0.0006), (0.0225, 0.0), (0.009, 0.0002), (0.006, 0.0022), (0.0005, 0.0020)], brass, 28)
            j.scale.z = s
            j.rotation_euler = (rnd.uniform(-0.12, 0.12), rnd.uniform(-0.12, 0.12), 0)
            j.location = app((R - W / 2) * math.cos(a), s * 0.0030, (R - W / 2) * math.sin(a))
            parts.append(j)
        parts.append(lathe("pin", [(0.0011, -0.012), (0.0011, 0.012)], brass, 8))
        parts[-1].location = app((R - W / 2) * math.cos(a), 0, (R - W / 2) * math.sin(a))
    parts.append(lathe("head", [(0.0005, 0.0252), (R * 0.6, 0.0254), (R + 0.0005, 0.0256), (R + 0.0022, 0.0235), (R + 0.0022, 0.0165), (R + 0.0008, 0.0160), (R - W - 0.001, 0.0235), (0.0005, 0.0238)], skin, 96))
    for i in range(28):
        a = 2 * math.pi * i / 28
        bpy.ops.mesh.primitive_uv_sphere_add(radius=0.0024, segments=8, ring_count=6, location=app((R + 0.0022) * math.cos(a), 0.0185, (R + 0.0022) * math.sin(a)))
        bpy.context.object.data.materials.append(brass); parts.append(bpy.context.object)
    tambourine = join(parts, "tambourine")

    # A cone of three joints that slide into each other, rolled at the lip, a little knocked about.
    dent = lambda a, y: 0.028 * mn.noise(Vector((math.cos(a) * 1.7, math.sin(a) * 1.7, y * 14)))
    L = 0.46
    r = lambda y: 0.0105 + 0.066 * (y / L) ** 1.45
    out = [(0.0100, 0.0), (0.0150, 0.0015), (0.0152, 0.0055), (0.0112, 0.0090)]
    for y in [0.02 * i for i in range(1, 23)]:
        out.append((r(y), y))
        if y in (0.14, 0.02 * 15):
            out += [(r(y) + 0.0024, y + 0.001), (r(y) + 0.0026, y + 0.006), (r(y + 0.007), y + 0.007)]
    out += [(r(L) - 0.001, L - 0.004), (r(L) + 0.0032, L - 0.002), (r(L) + 0.0040, L + 0.001), (r(L) + 0.0020, L + 0.0032), (r(L) - 0.0015, L)]
    out += [(r(y) - 0.0015, y) for y in [0.02 * i for i in range(22, 1, -1)]] + [(0.0085, 0.02), (0.0082, 0.0)]
    trumpet = lathe("trumpet", out, tin, 72, dent)
    me = trumpet.data
    import bmesh
    bm = bmesh.new(); bm.from_mesh(me)
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if len(f.verts) > 4], context="FACES")
    bm.to_mesh(me); bm.free()
    trumpet = join([trumpet], "trumpet")

    # The bow: a stick that bends in toward the hair, its frog and its tip.
    B = 0.60
    v, f = [], []
    M, K = 24, 10
    for i in range(M + 1):
        u = i / M
        x, y, rr = (u - 0.5) * B, 0.020 - 0.010 * math.sin(math.pi * u), 0.0042 - 0.0014 * u
        for k in range(K):
            a = 2 * math.pi * k / K
            v.append((x, y + rr * math.cos(a), rr * math.sin(a)))
    for i in range(M):
        for k in range(K):
            q = (k + 1) % K
            f.append((i * K + k, i * K + q, (i + 1) * K + q, (i + 1) * K + k))
    f += [tuple(range(K)), tuple(M * K + k for k in reversed(range(K)))]
    bow = join([mesh("stick", v, f, hoopm), box(0, 0.0004, 0, B - 0.05, 0.0009, 0.0095, hair, 0.0002, 1), box(-B / 2 + 0.045, 0.0085, 0, 0.044, 0.018, 0.0125, ebony, 0.003),
                box(B / 2 - 0.012, 0.0095, 0, 0.010, 0.022, 0.0085, ebony, 0.003), box(-B / 2 + 0.004, 0.020, 0, 0.016, 0.0095, 0.0095, brass, 0.003)], "bow")
    all_ = [tambourine, trumpet, bow]
    atlas(all_, 60, 0.012)
    # Apart while they are lit, by candles from below and in front.
    trumpet.location, bow.location = app(0.5, -0.2, 0), app(0, -0.35, 0)
    sky((1.0, 0.84, 0.66), 0.35)
    for x in (-0.5, 0.15, 0.8):
        lamp(x, -0.45, 0.6, 5, (1, 0.72, 0.45), 0.06)
    lamp(0.2, 0.8, 0.5, 9, (0.75, 0.85, 1.0), 0.2)
    img = bake(all_, "parlor", 1024)
    save(img, "parlor", 1.3)
    trumpet.location = bow.location = (0, 0, 0)
    trumpet.location, bow.location = app(0.24, -0.2, 0), app(0.05, -0.28, 0.05)
    finish(all_, "parlor", img, [((0.10, 0.28, 0.70), (0.08, -0.06, 0), 46, img), ((0.45, 0.62, 0.22), (0.18, 0.0, 0), 46, img)], extra=None)


# ---------------------------------------------------------------- the salt
def salt():
    """Thrown by hand and dipped in a dark glaze that ran thin on the lip and stopped short of the foot; salt that has been dug into."""
    def ware(n, l, b):
        c, sep = n.new("ShaderNodeTexCoord"), n.new("ShaderNodeSeparateXYZ")
        l.new(c.outputs["Object"], sep.inputs[0])
        h = n.new("ShaderNodeMath"); h.operation = "MULTIPLY_ADD"
        l.new(sep.outputs[2], h.inputs[0]); h.inputs[1].default_value = 1 / 0.052
        run = n.new("ShaderNodeMath"); run.operation = "MULTIPLY_ADD"
        l.new(tex(n, l, 28, (1, 1, 0.5)), run.inputs[0]); run.inputs[1].default_value, run.inputs[2].default_value = 0.22, -0.11
        l.new(run.outputs[0], h.inputs[2])
        l.new(ramp(n, l, h.outputs[0], [(0.15, (0.17, 0.105, 0.062)), (0.18, (0.020, 0.012, 0.009)), (0.55, (0.040, 0.022, 0.014)), (0.84, (0.085, 0.036, 0.015)), (0.95, (0.30, 0.145, 0.055))]), b.inputs["Base Color"])
        l.new(ramp(n, l, h.outputs[0], [(0.15, (0.9, 0.9, 0.9)), (0.19, (0.24, 0.24, 0.24))]), b.inputs["Roughness"])
        # The rings the fingers left as it turned, and the grit of the clay.
        ring = tex(n, l, 60, (0.15, 0.15, 5), 3)
        bump(n, l, b, ring, 0.5, 0.0012)

    def white(n, l, b):
        l.new(ramp(n, l, tex(n, l, 420, detail=3), [(0.30, (0.42, 0.41, 0.39)), (0.52, (0.74, 0.73, 0.70)), (0.72, (0.90, 0.89, 0.87))]), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.55
        b.inputs["Subsurface Weight"].default_value, b.inputs["Subsurface Scale"].default_value = 0.3, 0.002
        bump(n, l, b, tex(n, l, 650, detail=2), 0.9, 0.0010)
    W1, W2 = mat("ware", ware), mat("white", white)
    W3 = mat("grain", lambda n, l, b: (setattr(b.inputs["Base Color"], "default_value", (0.93, 0.92, 0.90, 1)), setattr(b.inputs["Roughness"], "default_value", 0.3)))
    lop = lambda a, y: 0.018 * math.sin(a + 0.6) * y / 0.05 + 0.010 * math.sin(3 * a + 2) * y / 0.05
    parts = [lathe("bowl", [(0.026, 0.0015), (0.030, 0.0), (0.033, 0.0008), (0.0335, 0.0050), (0.0375, 0.0085), (0.0475, 0.0160), (0.0555, 0.0250), (0.0610, 0.0350), (0.0645, 0.0440), (0.0660, 0.0485),
                            (0.0657, 0.0503), (0.0642, 0.0510), (0.0626, 0.0503), (0.0615, 0.0480), (0.0590, 0.0400), (0.0540, 0.0300)], W1, 96, lop)]

    def top(x, z):
        r = math.hypot(x, z) / 0.060
        y = 0.0405 + 0.0150 * (1 - r * r) + 0.0022 * mn.noise(Vector((x * 60, z * 60, 3))) + 0.0010 * mn.noise(Vector((x * 190, z * 190, 8)))
        # Where fingers have been in: a scoop toward whoever sits there, its edge pushed up, and a lesser one beside it.
        for cx, cz, w, d in ((0.012, 0.018, 0.021, 0.0125), (-0.021, -0.006, 0.013, 0.0055)):
            q = math.hypot(x - cx, (z - cz) * 0.8) / w
            y += -d * math.exp(-q * q * 1.6) + d * 0.28 * math.exp(-((q - 1.35) / 0.35) ** 2)
        return y
    seg, rings, v, f = 96, 34, [(0, top(0, 0), 0)], []
    for j in range(1, rings + 1):
        for i in range(seg):
            a = math.tau * i / seg; r = 0.0612 * j / rings * (1 + lop(a, 0.042))
            v.append((r * math.cos(a), top(r * math.cos(a), r * math.sin(a)), r * math.sin(a)))
    f += [(0, 1 + (i + 1) % seg, 1 + i) for i in range(seg)]
    for j in range(rings - 1):
        for i in range(seg):
            p, q = 1 + j * seg, (i + 1) % seg
            f.append((p + i, p + q, p + seg + q, p + seg + i))
    parts.append(mesh("heap", v, f, W2))
    q = random.Random(11)
    for k in range(150):
        # Coarse grains: on the heap, a few caught on the lip, the rest dropped round the foot on the side the hand goes.
        s = q.uniform(0.0007, 0.0015)
        if k < 95:
            a, r = q.random() * math.tau, 0.056 * math.sqrt(q.random()); x, z = r * math.cos(a), r * math.sin(a); y = top(x, z) + s * 0.25
        elif k < 105:
            a = q.random() * math.tau; r = 0.0642 * (1 + lop(a, 0.05)); x, z, y = r * math.cos(a), r * math.sin(a), 0.0510 + s * 0.3
        else:
            a, r = q.gauss(1.2, 0.9), 0.040 + abs(q.gauss(0, 0.026)); x, z, y = r * math.cos(a), r * math.sin(a), s * 0.42
        bpy.ops.mesh.primitive_cube_add(size=s, location=app(x, y, z), rotation=(q.random() * 3, q.random() * 3, q.random() * 3) if k < 105 else (0, 0, q.random() * 3))
        o = bpy.context.object; o.scale = (1, q.uniform(0.7, 1), q.uniform(0.7, 1)); o.data.materials.append(W3); parts.append(o)
    o = join(parts, "salt")
    atlas([o], 66, 0.0015)
    floor = box(0, -0.0205, 0, 3, 0.04, 3, mat("table", lambda n, l, b: setattr(b.inputs["Base Color"], "default_value", (0.10, 0.06, 0.035, 1))))
    sky((0.80, 0.86, 1.0), 0.30)
    lamp(-0.35, 0.38, -0.12, 3.6, (1, 0.72, 0.44), 0.03); lamp(0.45, 0.55, 0.50, 1.6, (0.75, 0.85, 1.0), 0.12)
    img = bake([o], "salt", 2048)
    save(img, "salt", 1.25)
    floor.hide_render = True
    finish([o], "salt", img, [((0.0, 0.30, 0.34), (0, 0.025, 0), 26, img), ((0.10, 0.10, 0.22), (0, 0.025, 0), 34, img)])


# ---------------------------------------------------------------- the bones of a hand
# Lengths in metres, from the palm to the tip; the game stretches them to the player's own.
LONG = {"f0": (0.068, 0.040, 0.024, 0.020), "f1": (0.066, 0.044, 0.028, 0.021), "f2": (0.060, 0.041, 0.027, 0.021), "f3": (0.055, 0.032, 0.020, 0.018), "t": (0.045, 0.032, 0.025)}


def bones():
    """Old and dry: ivory gone brown where the flesh held on, darker in the pits and at the joints."""
    def dry(n, l, b):
        c = ramp(n, l, tex(n, l, 55, (1, 1, 0.35)), [(0.30, (0.20, 0.120, 0.060)), (0.45, (0.42, 0.31, 0.19)), (0.62, (0.62, 0.52, 0.37)), (0.8, (0.71, 0.63, 0.49))])
        geo = n.new("ShaderNodeNewGeometry"); pit = ramp(n, l, geo.outputs["Pointiness"], [(0.43, (0.22, 0.16, 0.11)), (0.50, (0.9, 0.88, 0.84)), (0.58, (1, 1, 1))])
        m = n.new("ShaderNodeMix"); m.data_type = "RGBA"; m.blend_type = "MULTIPLY"; m.inputs["Factor"].default_value = 1
        l.new(c, m.inputs["A"]); l.new(pit, m.inputs["B"]); l.new(m.outputs["Result"], b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.62
        # The grain runs along the shaft; small holes at the ends come with it.
        bump(n, l, b, tex(n, l, 420, (1, 1, 0.22), 5), 0.55, 0.0006)
    M = mat("bone", dry)

    def long(name, size, w0, w1, w2, tip=False, seed=0.0, rings=30, seg=22):
        """w0 the near end, w1 the shaft, w2 the far end: half widths. The far end has two knuckles with a groove between."""
        v, f = [], []
        for j in range(rings + 1):
            t = 0.5 - 0.5 * math.cos(math.pi * j / rings); y = size * t      # closer together at the ends, which are round
            near, far = math.exp(-((t - 0.05) / 0.13) ** 2), math.exp(-((t - 0.93) / 0.10) ** 2)
            w = w1 + (w0 - w1) * near + (w2 - w1) * far
            d = min(1.0, min(y, size - y) / (0.95 * (w0 if t < 0.5 else w2))); end = max(0.03, math.sqrt(1 - (1 - d) ** 2))
            for i in range(seg):
                a = math.tau * i / seg; c, s = math.cos(a), math.sin(a)
                flat = 0.80 - (0.22 * smoothstep(0.55, 0.95, t) if tip else 0.0)
                x, z = w * end * c * (1 + 0.10 * near), w * end * s * flat
                if not tip:
                    x *= 1 + 0.10 * far; z += 0.24 * w2 * far * (abs(c) ** 1.5) * (1 if s > 0 else -1) * abs(s) * end
                    z -= 0.16 * w2 * far * math.exp(-(c / 0.33) ** 2) * s * end
                # Hollow on the palm's side, and bowed a little.
                if s < 0: z *= 1 - 0.30 * math.sin(math.pi * t)
                z += 0.045 * size * math.sin(math.pi * t) * (0.6 if tip else 1)
                k = 1 + 0.07 * mn.noise(Vector((c * 1.3 + seed, s * 1.3, t * 5 + seed)))
                v.append((x * k, y, z * k))
        for j in range(rings):
            for i in range(seg):
                q = (i + 1) % seg; f.append((j * seg + i, (j + 1) * seg + i, (j + 1) * seg + q, j * seg + q))
        f.append(tuple(range(seg))); f.append(tuple(rings * seg + i for i in reversed(range(seg))))
        return mesh(name, v, f, M)

    def smoothstep(a, b, t): t = min(1, max(0, (t - a) / (b - a))); return t * t * (3 - 2 * t)
    parts = []
    for d, (name, sizes) in enumerate(LONG.items()):
        g = (1.0, 1.05, 0.98, 0.86, 1.15)[d]
        for k, size in enumerate(sizes):
            last = k == len(sizes) - 1; q = k if name != "t" else k + (1 if k else 0)
            w = ((0.0070, 0.0040, 0.0072), (0.0070, 0.0040, 0.0056), (0.0058, 0.0034, 0.0047), (0.0050, 0.0024, 0.0040))[min(q, 3)]
            parts.append(join([long(f"{name}_{k}", size, *(e * g for e in w), tip=last, seed=d * 3.1 + k)], f"{name}_{k}"))
    # Eight pebbles in two rows.
    peb = []
    for i, (x, y, z, r) in enumerate(((-0.018, 0.010, 0.0, 0.0088), (-0.005, 0.007, 0.002, 0.0095), (0.009, 0.009, 0.0, 0.0084), (0.019, 0.013, -0.005, 0.0065),
                                      (-0.021, 0.026, 0.0, 0.0084), (-0.008, 0.025, 0.002, 0.0082), (0.005, 0.026, 0.003, 0.0098), (0.018, 0.027, 0.0, 0.0086))):
        bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=4, radius=r, location=app(x, y, z)); o = bpy.context.object
        for u in o.data.vertices:
            u.co *= 1 + 0.24 * mn.noise(u.co * 95 + Vector((i * 7, 0, 0))) + 0.07 * mn.noise(u.co * 260 + Vector((0, i * 5, 0)))
        for p in o.data.polygons: p.use_smooth = True
        o.data.materials.append(M); peb.append(o)
    parts.append(join(peb, "carpus"))
    two = [long("radius", 0.20, 0.0125, 0.0066, 0.0090, seed=21, rings=44), long("ulna", 0.20, 0.0085, 0.0055, 0.0110, seed=33, rings=44)]
    two[0].location, two[1].location = app(-0.013, 0, 0), app(0.014, 0.003, -0.002)
    parts.append(join(two, "arm"))
    # Baked apart from each other, or they would shade each other where they do not lie.
    for i, o in enumerate(parts): o.location = app(0.09 * (i % 7) - 0.27, 0.0, 0.0) + app(0, 0, 0) + Vector((0, 0, 0.28 * (i // 7)))
    atlas(parts, 66, 0.004)
    sky((0.80, 0.88, 1.0), 0.55); lamp(-0.5, 0.9, 1.1, 14, (1, 0.90, 0.78), 0.25); lamp(0.8, 0.5, -0.7, 5, (0.72, 0.84, 1.0), 0.2)
    img = bake(parts, "bones", 2048); save(img, "bones", 1.2)
    # For the picture alone they are laid out as a hand; exported each at its own origin.
    for o in parts:
        n = o.name
        if n == "carpus": o.location = app(0, -0.032, 0)
        elif n == "arm": o.location, o.rotation_euler = app(0, -0.036, 0), (math.pi, 0, 0)
        elif n[0] == "f": d, k = int(n[1]), int(n[3]); o.location = app(-0.024 + 0.0165 * d, 0.006 + sum(LONG[f"f{d}"][:k]) * 1.03, 0)
        else: o.location, o.rotation_euler = app(-0.030 - 0.030 * int(n[2]), -0.018 + 0.032 * int(n[2]), 0), (0, -0.75, 0)
    finish(parts, "bones", img, [((0.0, 0.05, 0.62), (0, 0.03, 0), 30, img), ((-0.05, 0.09, 0.26), (0, 0.06, 0), 30, img)])


{"bones": bones, "candle": candles, "window": window, "book": book, "case": case, "parlor": parlor, "salt": salt}[what]()
