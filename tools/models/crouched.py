"""What sits in the attic's corner, with too many arms (Blender 5.1, background).

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/crouched.py -- <body.stl> <head.stl> <neck x,y,z in the STLs' mm> [--draft]

The shapes are the text in tools/models/crouched/, made and built with Claude's 3D Builds (an STL each, mm, z up, the front toward -y). This gives them skin, bakes the light into
one picture: assets/props/crouched.jpg, media/models/crouched.blend and shots/crouched_*.png. crouched_arms.py then makes the GLB.
"""
import math
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Vector

ROOT = Path(__file__).resolve().parents[2]
OUT, SHOTS = ROOT / "app/src/main/assets/props", ROOT / "shots"
a = sys.argv[sys.argv.index("--") + 1:]
DRAFT = "--draft" in a
NECK = Vector([float(v) / 1000 for v in a[2].split(",")])
SIZE = 1024 if DRAFT else 2048

bpy.ops.wm.read_factory_settings(use_empty=True)
S = bpy.context.scene
S.render.engine = "CYCLES"
S.view_settings.view_transform = "Standard"
pref = bpy.context.preferences.addons["cycles"].preferences
pref.compute_device_type = "OPTIX"
pref.get_devices()
for d in pref.devices:
    d.use = d.type == "OPTIX"
S.cycles.device, S.cycles.samples, S.cycles.use_denoising = "GPU", 24 if DRAFT else 128, True
S.world = bpy.data.worlds.new("w")
S.world.use_nodes = True
bg = next(n for n in S.world.node_tree.nodes if n.type == "BACKGROUND")
bg.inputs[0].default_value, bg.inputs[1].default_value = (0.5, 0.6, 0.8, 1), 0.10


def lamp(at, watts, c, r):
    d = bpy.data.lights.new("lamp", "AREA")
    d.energy, d.color, d.size = watts, c, r
    o = bpy.data.objects.new("lamp", d)
    o.location = at
    o.rotation_euler = (Vector((0, 0, 0.7)) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    bpy.context.collection.objects.link(o)


# The moon from behind and above on one side, and the lamp on the table, low and far before it.
lamp((1.3, 1.0, 2.6), 110, (0.62, 0.74, 1.0), 0.5)
lamp((-0.9, -2.4, 0.7), 15, (1.0, 0.62, 0.32), 0.3)


def skin():
    m = bpy.data.materials.new("skin")
    m.use_nodes = True
    n, l = m.node_tree.nodes, m.node_tree.links
    b = next(x for x in n if x.type == "BSDF_PRINCIPLED")
    c = n.new("ShaderNodeTexCoord")

    def noise(scale, detail=8, rough=0.6, warp=0.0):
        t = n.new("ShaderNodeTexNoise")
        t.inputs["Scale"].default_value, t.inputs["Detail"].default_value = scale, detail
        t.inputs["Roughness"].default_value, t.inputs["Distortion"].default_value = rough, warp
        l.new(c.outputs["Object"], t.inputs["Vector"])
        return t.outputs[0]

    def times(x, y, op="MULTIPLY"):
        k = n.new("ShaderNodeMath")
        k.operation = op
        l.new(x, k.inputs[0])
        if isinstance(y, float):
            k.inputs[1].default_value = y
        else:
            l.new(y, k.inputs[1])
        return k.outputs[0]

    r = n.new("ShaderNodeValToRGB")
    e = r.color_ramp.elements
    e.new(0.5)
    for k, (p, col) in zip(e, [(0.30, (0.050, 0.034, 0.030)), (0.52, (0.20, 0.150, 0.125)), (0.72, (0.36, 0.30, 0.26))]):
        k.position, k.color = p, (*col, 1)
    l.new(noise(7, 10, 0.68, 0.6), r.inputs[0])
    # Dirt in the hollows: between the ribs, in the elbows, round the tendons.
    ao = n.new("ShaderNodeAmbientOcclusion")
    ao.inputs["Distance"].default_value = 0.05
    mix = n.new("ShaderNodeMix")
    mix.data_type, mix.blend_type = "RGBA", "MULTIPLY"
    mix.inputs[0].default_value = 0.85
    l.new(r.outputs[0], mix.inputs[6]); l.new(ao.outputs[0], mix.inputs[7])
    l.new(mix.outputs[2], b.inputs["Base Color"])
    b.inputs["Roughness"].default_value = 0.52
    v = n.new("ShaderNodeTexVoronoi")
    v.feature = "DISTANCE_TO_EDGE"
    v.inputs["Scale"].default_value = 130
    l.new(c.outputs["Object"], v.inputs["Vector"])
    creases = times(noise(38, 6, 0.6, 2.2), 1.0)
    h = times(times(creases, times(v.outputs[0], 0.6), "ADD"), times(noise(9, 4, 0.5, 1.5), 1.6), "ADD")
    u = n.new("ShaderNodeBump")
    u.inputs["Strength"].default_value, u.inputs["Distance"].default_value = 0.75, 0.006
    l.new(h, u.inputs["Height"]); l.new(u.outputs[0], b.inputs["Normal"])
    return m


SKIN = skin()


def take(path, name, faces):
    bpy.ops.wm.stl_import(filepath=path, global_scale=0.001)
    o = bpy.context.object
    bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
    bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.mesh.remove_doubles(threshold=0.00005); bpy.ops.mesh.normals_make_consistent(inside=False)
    bpy.ops.object.mode_set(mode="OBJECT")
    k = o.modifiers.new("d", "DECIMATE")
    k.ratio = min(1, faces / len(o.data.polygons))
    bpy.ops.object.modifier_apply(modifier="d")
    o.data.materials.clear(); o.data.materials.append(SKIN)
    for p in o.data.polygons:
        p.use_smooth = True
    o.name = o.data.name = name
    v = np.array([q.co for q in o.data.vertices])
    print(name, "faces", len(o.data.polygons), "from", v.min(0).round(3), "to", v.max(0).round(3))
    return o


body, head = take(a[0], "body", 34000), take(a[1], "head", 9000)
objs = [body, head]
bpy.ops.object.select_all(action="DESELECT")
for o in objs:
    o.select_set(True)
    o.data.uv_layers.new(name="atlas")
bpy.context.view_layer.objects.active = body
bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.uv.smart_project(angle_limit=math.radians(62), island_margin=0.003, area_weight=0.0, scale_to_bounds=False)
bpy.ops.object.mode_set(mode="OBJECT")

img = bpy.data.images.new("crouched", SIZE, SIZE)
t = SKIN.node_tree.nodes.new("ShaderNodeTexImage")
t.image = img
SKIN.node_tree.nodes.active = t
S.render.bake.use_selected_to_active = False
# The head by itself: what the neck and the fingers hide of it now shows when it turns.
for one, other, first in ((body, head, True), (head, body, False)):
    bpy.ops.object.select_all(action="DESELECT")
    one.select_set(True)
    bpy.context.view_layer.objects.active = one
    other.hide_render = not first
    bpy.ops.object.bake(type="COMBINED", margin=6, use_clear=first)
    other.hide_render = False
img.filepath_raw, img.file_format = str(OUT / "crouched.jpg"), "JPEG"
S.render.image_settings.quality = 90
img.save()

m = bpy.data.materials.new("baked")
m.use_nodes = True
n, l = m.node_tree.nodes, m.node_tree.links
n.clear()
i, e, o = n.new("ShaderNodeTexImage"), n.new("ShaderNodeEmission"), n.new("ShaderNodeOutputMaterial")
i.image = img
l.new(i.outputs[0], e.inputs[0]); l.new(e.outputs[0], o.inputs[0])
for x in objs:
    x.data.materials.clear(); x.data.materials.append(m)
for x in [x for x in S.objects if x.type == "LIGHT"]:
    bpy.data.objects.remove(x)
bg.inputs[1].default_value = 0.0
cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
bpy.context.collection.objects.link(cam)
S.camera, cam.data.lens = cam, 50
S.render.resolution_x, S.render.resolution_y, S.cycles.samples = 900, 1000, 8
for name, at in (("front", (0, -3.0, 1.0)), ("left", (-2.3, -2.0, 1.0)), ("near", (0.5, -1.4, 1.35))):
    cam.location = at
    cam.rotation_euler = (Vector((0, 0, 0.72 if name != "near" else 1.15)) - Vector(at)).to_track_quat("-Z", "Y").to_euler()
    S.render.filepath = str(SHOTS / f"crouched_{name}.png")
    bpy.ops.render.render(write_still=True)

head.data.transform(__import__("mathutils").Matrix.Translation(-NECK))
head.location = NECK
bpy.ops.wm.save_as_mainfile(filepath=str(ROOT / "media/models/crouched.blend"))
print("saved; now crouched_arms.py")
