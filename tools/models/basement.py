"""The basement the house does not have (Blender 5.1, background), its candlelight baked into its pictures.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/basement.py -- [--draft]

Writes to app/src/main/assets/props/:
- shell.glb + shell.jpg: walls, floor and ceiling in ragged tiles named tile_<side>_<n>, each with its origin at its
  middle, so the game can make each grow out of the real room. The ceiling over the stairs is left open.
- cellar.glb + cellar.jpg: what stands in it, one object a group (prop_stairs, prop_shelves, prop_door, ...).
- shaft.glb + shaft.jpg: the stairs seen down through the trapdoor, origin at the middle of the hole, going down and away.
- lid.glb + lid.jpg: the trapdoor's lid, origin at its hinge, lying closed toward the player.
and shots/basement_*.png, views from the player's chair.

App axes: x right, y up, z toward the player; the origin is on the floor under the table. No materials are exported: the
game puts the baked picture on, unlit.
"""
import math
import random
import sys
from pathlib import Path

import bpy
import bmesh
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/props"
SHOTS = ROOT / "shots"
OUT.mkdir(parents=True, exist_ok=True)
SHOTS.mkdir(exist_ok=True)
DRAFT = "--draft" in sys.argv
H, TOP = 2.3, 2.5
rnd = random.Random(13)
LIFT = 1.7


def app(x, y, z):
    return Vector((x, -z, y))


# ---------------------------------------------------------------- materials
def mat(name, build):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = next(x for x in n if x.type == "BSDF_PRINCIPLED")
    build(n, l, b)
    return m


def metres(n):
    """The UV layer 'metres' (shell), else the object's own place."""
    u = n.new("ShaderNodeUVMap")
    u.uv_map = "metres"
    return u.outputs[0]


def noise(n, l, src, scale, detail=6.0, rough=0.6):
    t = n.new("ShaderNodeTexNoise")
    t.inputs["Scale"].default_value = scale
    t.inputs["Detail"].default_value = detail
    t.inputs["Roughness"].default_value = rough
    if src:
        l.new(src, t.inputs["Vector"])
    return t.outputs[0]


def ramp(n, l, src, stops):
    r = n.new("ShaderNodeValToRGB")
    e = r.color_ramp.elements
    while len(e) < len(stops):
        e.new(0.5)
    for k, (p, c) in zip(e, stops):
        k.position = p
        k.color = (*c, 1)
    l.new(src, r.inputs[0])
    return r.outputs[0]


def times(n, l, a, b):
    m = n.new("ShaderNodeMix")
    m.data_type = "RGBA"
    m.blend_type = "MULTIPLY"
    m.inputs[0].default_value = 1.0
    cols = [s for s in m.inputs if s.type == "RGBA"]
    l.new(a, cols[0])
    l.new(b, cols[1])
    return next(s for s in m.outputs if s.type == "RGBA")


def bump(n, l, b, height, strength, dist):
    u = n.new("ShaderNodeBump")
    u.inputs["Strength"].default_value = strength
    u.inputs["Distance"].default_value = dist
    l.new(height, u.inputs["Height"])
    l.new(u.outputs[0], b.inputs["Normal"])


def masonry(w, h, c1, c2, mortar, gap, offset=0.5):
    def build(n, l, b):
        src = metres(n)
        # The courses wander a little.
        warp = n.new("ShaderNodeVectorMath")
        warp.operation = "MULTIPLY_ADD"
        wob = n.new("ShaderNodeTexNoise")
        wob.inputs["Scale"].default_value = 2.3
        l.new(src, wob.inputs["Vector"])
        l.new(wob.outputs[1], warp.inputs[0])
        warp.inputs[1].default_value = (0.05, 0.05, 0)
        l.new(src, warp.inputs[2])
        t = n.new("ShaderNodeTexBrick")
        t.offset = offset
        t.inputs["Scale"].default_value = 1.0
        t.inputs["Brick Width"].default_value = w
        t.inputs["Row Height"].default_value = h
        t.inputs["Mortar Size"].default_value = gap
        t.inputs["Mortar Smooth"].default_value = 0.4
        for k, c in (("Color1", c1), ("Color2", c2), ("Mortar", mortar)):
            t.inputs[k].default_value = (*c, 1)
        l.new(warp.outputs[0], t.inputs["Vector"])
        grain = ramp(n, l, noise(n, l, src, 14, 9, 0.7), [(0.25, (0.45, 0.45, 0.45)), (0.75, (1.2, 1.2, 1.2))])
        damp = ramp(n, l, noise(n, l, src, 0.9, 5, 0.65), [(0.38, (0.30, 0.34, 0.30)), (0.60, (1, 1, 1))])
        l.new(times(n, l, times(n, l, t.outputs[0], grain), damp), b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.75
        mix = n.new("ShaderNodeMath")
        mix.operation = "MULTIPLY_ADD"
        l.new(t.outputs[1], mix.inputs[0])
        mix.inputs[1].default_value = -1.0
        l.new(noise(n, l, src, 22, 8, 0.7), mix.inputs[2])
        bump(n, l, b, mix.outputs[0], 0.9, 0.025)
    return build


def planks(c, width, uv=True):
    def build(n, l, b):
        if uv:
            src = metres(n)
        else:
            src = n.new("ShaderNodeTexCoord").outputs["Object"]
        st = n.new("ShaderNodeMapping")
        st.inputs["Scale"].default_value = (14, 1.2, 14) if uv else (16, 16, 1.6)
        l.new(src, st.inputs[0])
        g = noise(n, l, st.outputs[0], 2.0, 8, 0.65)
        col = ramp(n, l, g, [(0.25, tuple(v * 0.35 for v in c)), (0.7, c)])
        h = g
        if uv:
            t = n.new("ShaderNodeTexBrick")
            t.offset = 0.37
            t.inputs["Scale"].default_value = 1.0
            t.inputs["Brick Width"].default_value = 2.4
            t.inputs["Row Height"].default_value = width
            t.inputs["Mortar Size"].default_value = 0.006
            for k, v in (("Color1", 0.6), ("Color2", 1.0), ("Mortar", 0.04)):
                t.inputs[k].default_value = (v, v, v, 1)
            turn = n.new("ShaderNodeMapping")
            turn.inputs["Rotation"].default_value = (0, 0, math.pi / 2)
            l.new(src, turn.inputs[0])
            l.new(turn.outputs[0], t.inputs["Vector"])
            col = times(n, l, col, t.outputs[0])
        l.new(col, b.inputs["Base Color"])
        b.inputs["Roughness"].default_value = 0.65
        bump(n, l, b, h, 0.5, 0.01)
    return build


def plain(c, rough=0.6, metal=0.0, glow=0.0, speck=0.0):
    def build(n, l, b):
        b.inputs["Base Color"].default_value = (*c, 1)
        b.inputs["Roughness"].default_value = rough
        # Metal bakes as black where it has nothing to mirror: worn iron and brass are drawn as dull paint instead.
        b.inputs["Metallic"].default_value = metal
        if glow:
            b.inputs["Emission Color"].default_value = (*c, 1)
            b.inputs["Emission Strength"].default_value = glow
        if speck:
            g = noise(n, l, n.new("ShaderNodeTexCoord").outputs["Object"], 26, 8, 0.7)
            l.new(ramp(n, l, g, [(0.3, tuple(v * (1 - speck) for v in c)), (0.7, c)]), b.inputs["Base Color"])
            bump(n, l, b, g, 0.4, 0.006)
    return build


def materials():
    return {
        "stone": mat("stone", masonry(0.42, 0.21, (0.17, 0.155, 0.135), (0.10, 0.095, 0.088), (0.03, 0.027, 0.023), 0.012)),
        "flags": mat("flags", masonry(0.62, 0.48, (0.13, 0.12, 0.11), (0.075, 0.072, 0.07), (0.015, 0.014, 0.012), 0.010, 0.33)),
        "boards": mat("boards", planks((0.11, 0.066, 0.036), 0.19)),
        "oak": mat("oak", planks((0.13, 0.072, 0.036), 0, False)),
        "black": mat("black", planks((0.045, 0.028, 0.018), 0, False)),
        "step": mat("step", plain((0.14, 0.13, 0.115), 0.8, speck=0.6)),
        "iron": mat("iron", plain((0.035, 0.032, 0.03), 0.5, speck=0.5)),
        "rust": mat("rust", plain((0.12, 0.045, 0.018), 0.7, speck=0.6)),
        "wax": mat("wax", plain((0.62, 0.52, 0.34), 0.5)),
        "flame": mat("flame", plain((1.0, 0.55, 0.16), 1.0, glow=14)),
        "paper": mat("paper", plain((0.46, 0.37, 0.22), 0.9, speck=0.35)),
        "ink": mat("ink", plain((0.16, 0.012, 0.010), 0.8)),
        "cloth": mat("cloth", plain((0.42, 0.38, 0.31), 0.95, speck=0.4)),
        "glass": mat("glass", plain((0.10, 0.13, 0.10), 0.15, speck=0.5)),
        "murk": mat("murk", plain((0.16, 0.055, 0.020), 0.25, speck=0.7)),
        "book1": mat("book1", plain((0.15, 0.030, 0.022), 0.6, speck=0.5)),
        "book2": mat("book2", plain((0.035, 0.065, 0.050), 0.6, speck=0.5)),
        "book3": mat("book3", plain((0.11, 0.075, 0.035), 0.6, speck=0.5)),
    }


M = {}
group = []


def done(o, m, bevel=0.0):
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
    if bevel:
        k = o.modifiers.new("b", "BEVEL")
        k.width = bevel
        k.segments = 2
        bpy.ops.object.modifier_apply(modifier="b")
    o.data.materials.clear()
    o.data.materials.append(M[m])
    group.append(o)
    return o


def box(x, y, z, sx, sy, sz, m, ry=0.0, rz=0.0, bevel=0.006):
    bpy.ops.mesh.primitive_cube_add(size=1, location=app(x, y, z))
    o = bpy.context.object
    o.scale = (sx, sz, sy)
    bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
    o.rotation_euler = (0, -rz, ry)
    return done(o, m, min(bevel, min(sx, sy, sz) * 0.3))


def rod(x, y, z, r, h, m, r2=None, verts=20):
    """Standing on y."""
    bpy.ops.mesh.primitive_cone_add(radius1=r, radius2=r if r2 is None else r2, depth=h, vertices=verts, location=app(x, y + h / 2, z))
    return done(bpy.context.object, m)


def ball(x, y, z, r, m, sy=1.0):
    bpy.ops.mesh.primitive_uv_sphere_add(radius=r, segments=20, ring_count=12, location=app(x, y, z))
    o = bpy.context.object
    o.scale = (1, 1, sy)
    return done(o, m)


def lamp(x, y, z, watts, c=(1.0, 0.50, 0.19), r=0.02):
    d = bpy.data.lights.new("lamp", "POINT")
    d.energy = watts * 3.2
    d.color = c
    d.shadow_soft_size = r
    o = bpy.data.objects.new("lamp", d)
    o.location = app(x, y, z)
    bpy.context.collection.objects.link(o)


def candle(x, y, z, h, watts=0.0):
    rod(x, y, z, 0.021, h, "wax", 0.018)
    rod(x, y, z, 0.034, 0.008, "wax", 0.022)
    for _ in range(3):
        a = rnd.random() * 6.28
        ball(x + 0.018 * math.cos(a), y + h * rnd.uniform(0.5, 0.95), z + 0.018 * math.sin(a), 0.006, "wax", 3.0)
    ball(x, y + h + 0.022, z, 0.008, "flame", 2.4)
    if watts:
        lamp(x, y + h + 0.05, z, watts)


def close(name):
    """Joins everything made since the last close into one object."""
    bpy.ops.object.select_all(action="DESELECT")
    for o in group:
        o.select_set(True)
    bpy.context.view_layer.objects.active = group[0]
    bpy.ops.object.join()
    o = bpy.context.object
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    o.name = o.data.name = name
    group.clear()
    return o


# ---------------------------------------------------------------- the shell
# side: (name, along, up, origin corner, width, height, columns, rows, place in the picture in metres, material)
SIDES = [
    ("floor", (1, 0, 0), (0, 0, -1), (-H, 0, H), 2 * H, 2 * H, 6, 6, (0, 0), "flags"),
    ("ceil", (1, 0, 0), (0, 0, 1), (-H, TOP, -H), 2 * H, 2 * H, 6, 6, (2 * H, 0), "boards"),
    ("far", (1, 0, 0), (0, 1, 0), (-H, 0, -H), 2 * H, TOP, 6, 4, (0, 2 * H), "stone"),
    ("near", (-1, 0, 0), (0, 1, 0), (H, 0, H), 2 * H, TOP, 6, 4, (2 * H, 2 * H), "stone"),
    ("left", (0, 0, -1), (0, 1, 0), (-H, 0, H), 2 * H, TOP, 6, 4, (0, 2 * H + TOP), "stone"),
    ("right", (0, 0, 1), (0, 1, 0), (H, 0, -H), 2 * H, TOP, 6, 4, (2 * H, 2 * H + TOP), "stone"),
]
SHEET = 2 * H + 2 * TOP  # 9.6 m square
# The opening over the stairs, in the ceiling's own metres from its corner: along x, then toward the player.
GAP = (0.0, 0.85, 1.35, 2.75)


def shell():
    tiles = []
    for name, along, up, corner, w, h, cols, rows, (pu, pv), m in SIDES:
        a, u, c = Vector(along), Vector(up), Vector(corner)
        xs = [[w * i / cols + (rnd.uniform(-0.17, 0.17) if 0 < i < cols else 0) for i in range(cols + 1)] for _ in range(rows + 1)]
        ys = [[h * j / rows + (rnd.uniform(-0.13, 0.13) if 0 < j < rows else 0) for i in range(cols + 1)] for j in range(rows + 1)]
        for j in range(rows):
            for i in range(cols):
                pts = [(xs[j][i], ys[j][i]), (xs[j][i + 1], ys[j][i + 1]), (xs[j + 1][i + 1], ys[j + 1][i + 1]), (xs[j + 1][i], ys[j + 1][i])]
                mx, my = sum(p[0] for p in pts) / 4, sum(p[1] for p in pts) / 4
                if name == "ceil" and GAP[0] <= mx <= GAP[1] and GAP[2] <= my <= GAP[3]:
                    continue
                mid = c + a * mx + u * my
                me = bpy.data.meshes.new(f"tile_{name}_{j * cols + i:02d}")
                me.from_pydata([app(*(c + a * x + u * y - mid)) for x, y in pts], [], [(0, 1, 2, 3)])
                for layer, f in (("atlas", lambda x, y: ((pu + x) / SHEET, (pv + y) / SHEET)), ("metres", lambda x, y: (x + pu * 3.1, y + pv))):
                    lay = me.uv_layers.new(name=layer)
                    for k, (x, y) in enumerate(pts):
                        lay.data[k].uv = f(x, y)
                me.uv_layers.active = me.uv_layers["atlas"]
                me.uv_layers["atlas"].active_render = True
                me.materials.append(M[m])
                o = bpy.data.objects.new(me.name, me)
                o.location = app(*mid)
                bpy.context.collection.objects.link(o)
                tiles.append(o)
    return tiles


# ---------------------------------------------------------------- what stands in it
def cellar():
    out = []
    # Stairs up the left wall to the one place where the player's own room still shows.
    n = 11
    for i in range(n):
        y = TOP * (i + 1) / n - 0.06
        z = 1.75 - 2.55 * i / n
        box(-H + 0.36, y, z, 0.70, 0.07, 0.30, "oak")
        if i % 3 == 1:
            box(-H + 0.66, y / 2, z, 0.07, y, 0.07, "black")
    for s in (0.04, 0.68):
        ln = math.hypot(TOP, 2.55)
        bpy.ops.mesh.primitive_cube_add(size=1, location=app(-H + s, TOP / 2 - 0.10, 1.75 - 2.55 / 2 + 0.10))
        o = bpy.context.object
        o.scale = (0.05, ln, 0.16)
        bpy.ops.object.transform_apply(location=False, rotation=False, scale=True)
        o.rotation_euler = (math.atan2(TOP, 2.55), 0, 0)
        done(o, "black")
    out.append(close("prop_stairs"))

    # Beams.
    for z in (-1.5, -0.1, 1.3):
        if z == -0.1:
            box(0.45, TOP - 0.08, z, 2 * H - 0.95, 0.16, 0.16, "black", bevel=0.012)
        else:
            box(0, TOP - 0.08, z, 2 * H, 0.16, 0.16, "black", bevel=0.012)
    # Rain charms hang from them, as in lesson two. These face the wall.
    for x, z, d in ((0.75, -1.5, 0.42), (1.05, -1.5, 0.30), (1.42, -1.5, 0.52), (-0.35, -1.5, 0.36), (0.9, 1.3, 0.4), (-0.3, 1.3, 0.5)):
        y = TOP - 0.16 - d
        rod(x, y, z, 0.002, d, "cloth", verts=6)
        ball(x, y - 0.045, z, 0.05, "cloth")
        rod(x, y - 0.27, z, 0.085, 0.19, "cloth", 0.022)
        rod(x, y - 0.095, z, 0.030, 0.012, "ink")
    out.append(close("prop_beams"))

    # Shelves down the right wall: jars, books, and gaps where something has been taken.
    for zc in (-1.15, 0.35):
        for s in (-0.66, 0.66):
            box(H - 0.17, 0.98, zc + s, 0.32, 1.96, 0.05, "oak")
        for y in (0.12, 0.58, 1.04, 1.50, 1.94):
            box(H - 0.17, y, zc, 0.32, 0.035, 1.30, "oak")
            if y > 1.9:
                continue
            z = zc - 0.56
            while z < zc + 0.52:
                k = rnd.random()
                if k < 0.48:
                    r = rnd.uniform(0.045, 0.075)
                    h = rnd.uniform(0.13, 0.28)
                    z += r
                    rod(H - 0.17, y + 0.018, z, r, h, "glass" if k < 0.2 else "murk", r * 0.94, 24)
                    rod(H - 0.17, y + 0.018 + h, z, r * 0.8, 0.02, "iron")
                    if rnd.random() < 0.5:
                        box(H - 0.17 - r * 0.98, y + 0.018 + h * 0.5, z, 0.004, h * 0.3, r, "paper", bevel=0)
                    z += r + 0.02
                elif k < 0.86:
                    for _ in range(rnd.randint(2, 6)):
                        t = rnd.uniform(0.022, 0.05)
                        h = rnd.uniform(0.2, 0.31)
                        box(H - 0.16, y + 0.018 + h / 2, z + t / 2, 0.2, h, t * 0.94, rnd.choice(["book1", "book2", "book3"]), bevel=0.004)
                        z += t
                    z += 0.02
                else:
                    z += rnd.uniform(0.1, 0.2)
    out.append(close("prop_shelves"))

    # The door in the far wall: barred on this side.
    x, z = 0.55, -H
    for k in range(5):
        box(x - 0.36 + 0.18 * k, 0.99, z + 0.05, 0.172, 1.94, 0.06, "black", bevel=0.008)
    for s in (-1, 1):
        box(x + s * 0.53, 1.03, z + 0.07, 0.15, 2.06, 0.16, "oak", bevel=0.012)
    box(x, 2.10, z + 0.07, 1.21, 0.16, 0.16, "oak", bevel=0.012)
    for y in (0.35, 1.02, 1.70):
        box(x, y, z + 0.088, 0.88, 0.07, 0.016, "rust", bevel=0.004)
        for k in range(6):
            ball(x - 0.38 + 0.152 * k, y, z + 0.098, 0.012, "iron")
    box(x, 1.30, z + 0.135, 1.20, 0.13, 0.07, "oak", rz=0.02, bevel=0.012)
    # Paper seals pasted across the gap, red marks on them.
    for dx, y, t in ((0.0, 1.50, 0.06), (-0.22, 0.80, -0.12), (0.24, 0.66, 0.16), (0.05, 1.86, -0.05), (0.33, 1.52, 0.1), (-0.31, 1.60, -0.2)):
        box(x + dx, y, z + 0.176 if abs(y - 1.3) < 0.1 else z + 0.101, 0.085, 0.26, 0.003, "paper", rz=t, bevel=0)
        for k in range(4):
            box(x + dx, y + 0.08 - 0.05 * k, z + 0.104, rnd.uniform(0.02, 0.05), 0.012, 0.003, "ink", rz=t + rnd.uniform(-0.3, 0.3), bevel=0)
        box(x + dx, y, z + 0.104, 0.009, 0.20, 0.003, "ink", rz=t, bevel=0)
    out.append(close("prop_door"))

    # Candles: the light of the room.
    for cx, cz, hs, w in ((-1.0, -1.95, (0.22, 0.14, 0.09), 9.0), (1.55, -1.95, (0.18, 0.10, 0.25), 8.0), (1.6, 1.75, (0.2, 0.12), 8.0), (-1.15, 1.95, (0.12, 0.2), 6.0)):
        for k, h in enumerate(hs):
            candle(cx + 0.09 * k, 0.0, cz + 0.07 * ((k * 2) % 3), h, w if k == 0 else 0)
    # A crate, a chair turned to the wall, and a child's small sandals set side by side.
    box(-1.75, 0.2, -1.8, 0.5, 0.4, 0.45, "oak", ry=0.2)
    box(-1.72, 0.52, -1.82, 0.36, 0.24, 0.34, "oak", ry=-0.3)
    cx, cz = -0.35, -1.85
    for sx in (-0.18, 0.18):
        for sz in (-0.18, 0.18):
            box(cx + sx, 0.22 if sz < 0 else 0.46, cz + sz, 0.035, 0.44 if sz < 0 else 0.92, 0.035, "oak")
    box(cx, 0.45, cz, 0.42, 0.03, 0.42, "oak")
    for y in (0.66, 0.84):
        box(cx, y, cz + 0.18, 0.36, 0.07, 0.02, "oak")
    for s in (-0.045, 0.045):
        box(0.55 + s, 0.012, -1.98, 0.06, 0.024, 0.15, "book1", bevel=0.01)
    out.append(close("prop_floor"))
    return out


# ---------------------------------------------------------------- under the trapdoor
def shaft():
    """Stairs down and away from the hole, its middle at the origin; the hole is 0.9 wide and 1.2 deep."""
    n = 14
    for i in range(n):
        box(0, -0.17 - 0.19 * i, 0.42 - 0.235 * i, 0.94, 0.06, 0.28, "step", bevel=0.012)
        box(0, -0.27 - 0.19 * i, 0.30 - 0.235 * i, 0.94, 0.19, 0.03, "step", bevel=0)
    for s in (-1, 1):
        box(s * 0.55, -1.8, -1.4, 0.12, 3.6, 4.2, "stone", bevel=0)
    box(0, -1.8, 0.66, 1.1, 3.6, 0.1, "stone", bevel=0)
    box(0, -1.8, -3.45, 1.1, 3.6, 0.1, "stone", bevel=0)
    box(0, -0.16, -2.1, 1.1, 0.1, 2.9, "oak", bevel=0)
    # A last candle a long way down, with the wall beyond it.
    candle(0.30, -2.62, -2.55, 0.12, 9.0)
    lamp(-0.1, -0.7, -0.3, 2.2)
    o = close("shaft")
    uv = o.data.uv_layers.new(name="metres")
    for p in o.data.polygons:
        for k in p.loop_indices:
            v = o.data.vertices[o.data.loops[k].vertex_index].co
            uv.data[k].uv = (v.y, v.z) if abs(p.normal.x) > 0.5 else (v.x, v.z) if abs(p.normal.y) > 0.5 else (v.x, v.y)
    return o


def lid():
    for k in range(5):
        box(-0.372 + 0.186 * k, 0, 0.61, 0.18, 0.035, 1.22, "oak")
    for z in (0.2, 1.02):
        box(0, -0.03, z, 0.86, 0.03, 0.1, "black")
        box(0, 0.022, z, 0.80, 0.010, 0.06, "iron")
    bpy.ops.mesh.primitive_torus_add(major_radius=0.05, minor_radius=0.007, location=app(0, 0.026, 1.12))
    done(bpy.context.object, "iron")
    lamp(0.8, 1.6, 1.6, 14, (1, 0.8, 0.62), 0.3)
    lamp(-0.9, -1.4, 0.4, 8, (1, 0.55, 0.25), 0.2)
    return close("lid")


# ---------------------------------------------------------------- baking
def scene(world):
    bpy.ops.wm.read_factory_settings(use_empty=True)
    M.clear()
    M.update(materials())
    s = bpy.context.scene
    w = bpy.data.worlds.new("w")
    w.use_nodes = True
    s.world = w
    bg = next(n for n in w.node_tree.nodes if n.type == "BACKGROUND")
    bg.inputs[0].default_value = (0.35, 0.5, 0.8, 1)
    bg.inputs[1].default_value = world
    s.render.engine = "CYCLES"
    s.view_settings.view_transform = "Standard"
    p = bpy.context.preferences.addons["cycles"].preferences
    for kind in ("OPTIX", "CUDA"):
        try:
            p.compute_device_type = kind
            p.get_devices()
            if any(d.type == kind for d in p.devices):
                for d in p.devices:
                    d.use = d.type == kind
                s.cycles.device = "GPU"
                print("cycles on", kind)
                break
        except TypeError:
            pass
    s.cycles.samples = 48 if DRAFT else 512
    s.cycles.use_denoising = True
    return s


def unwrap(objs):
    """One picture for all [objs]: a new layer 'atlas', cut and packed together."""
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        lay = o.data.uv_layers.new(name="atlas")
        o.data.uv_layers.active = lay
        lay.active_render = True
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(60), island_margin=0.0015)
    bpy.ops.uv.select_all(action="SELECT")
    bpy.ops.uv.pack_islands(margin=0.0015)
    bpy.ops.object.mode_set(mode="OBJECT")


def bake(objs, name, size):
    size = size // 4 if DRAFT else size
    img = bpy.data.images.new(name, size, size)
    used = {m for o in objs for m in o.data.materials}
    for m in used:
        t = m.node_tree.nodes.new("ShaderNodeTexImage")
        t.image = img
        m.node_tree.nodes.active = t
    # Baked as one joined copy: each object is a bake of its own, and 166 tiles one by one took seven minutes.
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.object.duplicate()
    bpy.ops.object.join()
    one = bpy.context.object
    for o in objs:
        o.hide_render = True
    bpy.ops.object.bake(type="COMBINED", margin=8, use_clear=True)
    bpy.data.objects.remove(one)
    for o in objs:
        o.hide_render = False
    r = bpy.context.scene.render.image_settings
    r.file_format = "JPEG"
    r.quality = 92
    img.filepath_raw = str(OUT / f"{name}.jpg")
    img.file_format = "JPEG"
    img.save()
    # Dimmer in the game than in the render: the middle tones are raised, not the flames.
    import numpy as np
    a = np.empty(size * size * 4, np.float32)
    img.pixels.foreach_get(a)
    a = a.reshape(-1, 4)
    a[:, :3] = 1 - (1 - np.clip(a[:, :3], 0, 1)) ** LIFT
    img.pixels.foreach_set(a.ravel())
    img.save()
    print("baked", name, size)


def export(objs, name):
    """Geometry and the atlas only."""
    for o in objs:
        for lay in [x.name for x in o.data.uv_layers if x.name != "atlas"]:
            o.data.uv_layers.remove(o.data.uv_layers[lay])
        o.data.materials.clear()
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(OUT / f"{name}.glb"), export_format="GLB", use_selection=True, export_yup=True,
                              export_apply=True, export_materials="NONE", export_animations=False)
    print("exported", name, len(objs), "objects", sum(len(o.data.loop_triangles) or len(o.data.polygons) for o in objs), "faces")


def view(name, eye, at, fov=85):
    s = bpy.context.scene
    c = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    bpy.context.collection.objects.link(c)
    c.location = app(*eye)
    c.rotation_euler = (app(*at) - app(*eye)).to_track_quat("-Z", "Y").to_euler()
    c.data.angle = math.radians(fov)
    c.data.clip_start = 0.01
    s.camera = c
    s.render.resolution_x, s.render.resolution_y = 960, 720
    samples, s.cycles.samples = s.cycles.samples, 64
    s.render.image_settings.file_format = "PNG"
    s.render.filepath = str(SHOTS / f"basement_{name}.png")
    bpy.ops.render.render(write_still=True)
    s.cycles.samples = samples


# The room. Its shell is seen from inside only; the light falls on the side the player sees.
s = scene(0.04)
tiles = shell()
props = cellar()
lamp(-H + 0.4, TOP + 0.5, -0.3, 10, (0.55, 0.7, 1.0), 0.25)
for n, at in (("far", (0.1, 1.0, -2)), ("left", (-2, 1.1, -0.4)), ("right", (2, 1.0, -0.4)), ("behind", (0, 1.2, 2))):
    view(n, (0, 1.2, 0.5 if n != "behind" else -0.5), at)
unwrap(props)
bake(tiles, "shell", 4096)
bake(props, "cellar", 4096)
export(tiles, "shell")
export(props, "cellar")

s = scene(0.0)
o = shaft()
view("shaft", (0.1, 1.0, 0.9), (0, -1.2, -0.9), 70)
unwrap([o])
bake([o], "shaft", 2048)
export([o], "shaft")

s = scene(0.25)
o = lid()
unwrap([o])
bake([o], "lid", 1024)
export([o], "lid")
