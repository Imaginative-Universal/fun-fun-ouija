"""The mouth of what was wearing the paper girl: her skull has a snout and no jaw under it. Here is what swings down out of
the hood: teeth along the snout's own edge ("upper"), and a jaw with teeth and a tongue ("lower"), its light baked in.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/jaw.py

Reads props/herself.glb for the edge of the snout. Writes props/jaw.glb (groups upper, in her own frame, and lower, its
hinge at the origin, reaching along +z with the teeth up) and props/jaw.jpg, and shots/jaw_*.png: shut, half open, open.
"""
import math, random
from pathlib import Path
import bpy, bmesh
import numpy as np
from mathutils import Matrix, Vector
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/props"
random.seed(4)
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=str(OUT / "herself.glb"))
her = next(o for o in bpy.context.scene.objects if o.type == "MESH")
bpy.context.view_layer.update()
inv = her.matrix_world.inverted()


def front(x, z):
    """Where a ray from before her meets the bone, or None past its edge (the hood lies further back)."""
    ok, p, _, _ = her.ray_cast(inv @ Vector((x, -1.2, z)), inv.to_3x3() @ Vector((0, 1, 0)))
    return (her.matrix_world @ p).y if ok and (her.matrix_world @ p).y < -0.425 else None


MID = -0.011
rows = []
for z in np.arange(1.555, 1.688, 0.004):
    xs = [x for x in np.arange(-0.13, 0.11, 0.002) if front(x, z) is not None]
    if xs:
        rows.append((z, min(xs), max(xs), front(min(xs) + 0.004, z) or -0.47, front(max(xs) - 0.004, z) or -0.47))
print("snout", [tuple(round(float(q), 3) for q in r) for r in rows[::4]])
# Round the edge: down her right side, round the tip, up her left.
edge = [Vector((r[1], r[3], r[0])) for r in rows[::-1]] + [Vector((r[2], r[4], r[0])) for r in rows]


def along(pts, n):
    d = [0.0]
    for a, b in zip(pts, pts[1:]):
        d.append(d[-1] + (b - a).length)
    out = []
    for i in range(n):
        t = d[-1] * (i + 0.5) / n
        j = max(k for k in range(len(d) - 1) if d[k] <= t)
        out.append(pts[j].lerp(pts[j + 1], (t - d[j]) / max(d[j + 1] - d[j], 1e-6)))
    return out


MATS = {}
for name, col, rough in (("tooth", (0.93, 0.84, 0.62), 0.16), ("gum", (0.10, 0.006, 0.010), 0.10), ("bone", (0.46, 0.38, 0.27), 0.45), ("tongue", (0.15, 0.014, 0.024), 0.10)):
    m = MATS[name] = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    b = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED")
    b.inputs["Roughness"].default_value = rough
    no, ramp = nt.nodes.new("ShaderNodeTexNoise"), nt.nodes.new("ShaderNodeValToRGB")
    no.inputs["Scale"].default_value = 90
    ramp.color_ramp.elements[0].color = (*[c * 0.5 for c in col], 1)
    ramp.color_ramp.elements[0].position = 0.35
    ramp.color_ramp.elements[1].color = (*col, 1)
    ramp.color_ramp.elements[1].position = 0.62
    nt.links.new(no.outputs[0], ramp.inputs[0])
    nt.links.new(ramp.outputs[0], b.inputs["Base Color"])


def add(name, verts, faces, mat):
    me = bpy.data.meshes.new(name)
    me.from_pydata([tuple(v) for v in verts], [], faces)
    me.materials.append(MATS[mat])
    for p in me.polygons:
        p.use_smooth = True
    o = bpy.data.objects.new(name, me)
    bpy.context.collection.objects.link(o)
    bm = bmesh.new(); bm.from_mesh(me); bmesh.ops.recalc_face_normals(bm, faces=bm.faces); bm.to_mesh(me); bm.free()
    return o


def tooth(root, way, back, long, wide):
    """A curved spike from [root] along [way], hooked toward [back]."""
    way, side = way.normalized(), way.cross(back).normalized()
    deep = side.cross(way).normalized()
    vs, fs, N, M = [], [], 7, 6
    for i in range(M):
        t = i / (M - 1)
        c = root - way * 0.006 + way * (long + 0.006) * t + back.normalized() * long * 0.22 * t * t
        r = wide / 2 * (1 - t) ** 0.75
        vs += [c + side * r * math.cos(math.tau * k / N) + deep * r * 0.8 * math.sin(math.tau * k / N) for k in range(N)]
    for i in range(M - 1):
        fs += [(i * N + k, i * N + (k + 1) % N, (i + 1) * N + (k + 1) % N, (i + 1) * N + k) for k in range(N)]
    return add("t", vs, fs, "tooth")


def tube(pts, rad, mat, flat=1.0, up=Vector((0, 0, 1))):
    vs, fs, N = [], [], 10
    for i, p in enumerate(pts):
        d = (pts[min(i + 1, len(pts) - 1)] - pts[max(i - 1, 0)]).normalized()
        s = d.cross(up).normalized(); u = s.cross(d).normalized()
        r = rad(i / (len(pts) - 1))
        vs += [p + s * r * math.cos(math.tau * k / N) + u * r * flat * math.sin(math.tau * k / N) for k in range(N)]
    for i in range(len(pts) - 1):
        fs += [(i * N + k, i * N + (k + 1) % N, (i + 1) * N + (k + 1) % N, (i + 1) * N + k) for k in range(N)]
    fs += [tuple(range(N)), tuple(range((len(pts) - 1) * N, len(pts) * N))]
    return add("s", vs, fs, mat)


def join(objs, name):
    bpy.ops.object.select_all(action="DESELECT")
    for o in objs:
        o.select_set(True)
    bpy.context.view_layer.objects.active = objs[0]
    bpy.ops.object.join()
    objs[0].name = objs[0].data.name = name
    return objs[0]


# Upper: a wet gum just behind the edge, and teeth out of it, long at the tip.
up, n = [], 22
gum = along(edge, 40)
up.append(tube([p + Vector((0, 0.010, 0.002)) for p in gum], lambda t: 0.0075, "gum"))
tip = min(edge, key=lambda p: p.z)
for i, p in enumerate(along(edge, n)):
    near = 1 - min(abs(p.x - MID) / 0.055, 1)
    out = Vector((p.x - MID, 0, 0)) * 2.0
    long = (0.024 + 0.026 * near) * random.uniform(0.7, 1.2) + (0.024 if i in (n // 2 - 3, n // 2 + 2) else 0)
    up.append(tooth(p + Vector((0, 0.008, 0.004)), Vector((0, -0.18, -1)) + out + Vector((random.uniform(-.12, .12), 0, 0)), Vector((0, 1, 0)), long, 0.0105 + 0.005 * near))
upper = join(up, "upper")

# Lower: a narrow bow of bone, hinge at the origin, 14 cm long, toward -y here (+z in the game).
L, W = 0.145, 0.062
bow = [Vector((W * math.cos(a) * (0.35 + 0.65 * (1 - math.sin(a)) ** 0.5 if a else 1), -L * math.sin(a), 0)) for a in np.linspace(0, math.pi, 41)]
lo = [tube(bow, lambda t: 0.013 + 0.003 * math.sin(t * math.pi), "bone", 0.9), tube([p + Vector((-p.x * 0.06, 0, 0.0095)) for p in bow], lambda t: 0.0085, "gum", 0.9)]
m = 24
for i, p in enumerate(along(bow, m)):
    if i in (0, m - 1):
        continue
    near = max(-p.y / L, 0)
    long = (0.022 + 0.026 * near) * random.uniform(0.7, 1.2) + (0.024 if i in (m // 2 - 4, m // 2 + 3) else 0)
    lo.append(tooth(p + Vector((-p.x * 0.05, 0, 0.013)), Vector((p.x * 2.5, -0.15 * near, 1)) + Vector((random.uniform(-.12, .12), random.uniform(-.1, .1), 0)), Vector((0, 1, 0)), long, 0.0105 + 0.004 * near))
# The floor of the mouth, and a tongue too long for it.
fl, ff = [], []
for i in range(21):
    for j in range(9):
        a, b = bow[i], bow[40 - i]
        t = j / 8
        fl.append(a.lerp(b, t) + Vector((0, 0, 0.004 - 0.020 * math.sin(t * math.pi))))
for i in range(20):
    ff += [(i * 9 + j, i * 9 + j + 1, (i + 1) * 9 + j + 1, (i + 1) * 9 + j) for j in range(8)]
lo.append(add("floor", fl, ff, "gum"))
tg = [Vector((0.004 * math.sin(t * 5), 0.01 - (L + 0.012) * t, 0.004 + 0.020 * math.sin(t * math.pi * 0.95))) for t in np.linspace(0, 1, 20)]
lo.append(tube(tg, lambda t: 0.024 * (1 - t ** 2.6) ** 0.5 * (0.8 + 0.2 * math.sin(t * math.pi)) + 0.003, "tongue", 0.38))
lower = join(lo, "lower")

# One picture for both.
s = bpy.context.scene
bpy.ops.object.select_all(action="DESELECT")
for o in (upper, lower):
    o.select_set(True)
bpy.context.view_layer.objects.active = upper
bpy.ops.object.mode_set(mode="EDIT")
bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.uv.smart_project(angle_limit=1.15, island_margin=0.004)
bpy.ops.object.mode_set(mode="OBJECT")
w = bpy.data.worlds.new("w"); w.use_nodes = True; s.world = w
bg = next(q for q in w.node_tree.nodes if q.type == "BACKGROUND")
bg.inputs[0].default_value = (0.4, 0.5, 0.7, 1); bg.inputs[1].default_value = 0.10


def lamp(at, e, c, size):
    d = bpy.data.lights.new("lamp", "POINT"); d.energy, d.color, d.shadow_soft_size = e, c, size
    l = bpy.data.objects.new("lamp", d); l.location = at; bpy.context.collection.objects.link(l); return l


s.render.engine = "CYCLES"
s.view_settings.view_transform = "Standard"
p = bpy.context.preferences.addons["cycles"].preferences
p.compute_device_type = "OPTIX"; p.get_devices()
for d in p.devices:
    d.use = d.type == "OPTIX"
s.cycles.device = "GPU"; s.cycles.samples = 128; s.cycles.use_denoising = True
img = bpy.data.images.new("baked", 1024, 1024)
for mt in MATS.values():
    t = mt.node_tree.nodes.new("ShaderNodeTexImage"); t.image = img; mt.node_tree.nodes.active = t
her.hide_render = True


def bake(o, lamps, clear, other):
    other.hide_render = True
    ls = [lamp(*q) for q in lamps]
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True); bpy.context.view_layer.objects.active = o
    bpy.ops.object.bake(type="COMBINED", margin=4, use_clear=clear)
    for l in ls:
        bpy.data.objects.remove(l)
    other.hide_render = False


WARM = (1, 0.62, 0.34)
bake(upper, [((0.35, -1.1, 1.25), 9, WARM, 0.05), ((-0.5, -1.0, 1.6), 5, (0.7, 0.8, 1), 0.05)], True, lower)
# The jaw is seen hanging, its teeth toward the player: lit from above it in its own frame.
bake(lower, [((0.25, -0.35, 0.55), 6, WARM, 0.04), ((-0.3, 0.1, 0.5), 3, (0.7, 0.8, 1), 0.04)], False, upper)
img.filepath_raw = str(OUT / "jaw.jpg"); img.file_format = "JPEG"
s.render.image_settings.file_format = "JPEG"; s.render.image_settings.quality = 92
img.save()

bpy.ops.object.select_all(action="DESELECT")
kept = {o: list(o.data.materials) for o in (upper, lower)}
for o in (upper, lower):
    o.data.materials.clear(); o.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(OUT / "jaw.glb"), export_format="GLB", use_selection=True, export_yup=True, export_materials="NONE", export_animations=False)
print("exported", [(o.name, len(o.data.vertices)) for o in (upper, lower)])


def flat(im):
    q = bpy.data.materials.new("flat"); q.use_nodes = True; n = q.node_tree.nodes; n.clear()
    t, e, u = n.new("ShaderNodeTexImage"), n.new("ShaderNodeEmission"), n.new("ShaderNodeOutputMaterial"); t.image = im
    q.node_tree.links.new(t.outputs[0], e.inputs[0]); q.node_tree.links.new(e.outputs[0], u.inputs[0]); return q


for o in (upper, lower):
    o.data.materials.append(flat(img))
her.hide_render = False
her.data.materials.clear(); her.data.materials.append(flat(bpy.data.images.load(str(OUT / "herself.jpg"))))
s.cycles.samples = 16; s.render.resolution_x = s.render.resolution_y = 600; s.render.image_settings.file_format = "PNG"
c = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); bpy.context.collection.objects.link(c); s.camera = c; c.data.lens = 60
# As the game swings it: Herself.JAW.
for i, k in enumerate((0.0, 0.5, 1.0)):
    lower.matrix_world = Matrix.Translation((MID, -(0.375 + 0.055 * k), 1.612 - 0.072 * k)) @ Matrix.Rotation(math.radians(24 + 36 * k), 4, "X") @ Matrix.Scale(1 + 0.12 * k, 4)
    for v, at in (("f", (0.0, -1.35, 1.62)), ("s", (0.75, -1.05, 1.62))):
        c.location = at; c.rotation_euler = (Vector((MID, -0.46, 1.60)) - c.location).to_track_quat("-Z", "Y").to_euler()
        s.render.filepath = str(ROOT / f"shots/jaw_{i}{v}.png"); bpy.ops.render.render(write_still=True)
