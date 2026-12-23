"""What was wearing the paper girl: a generated figure (TRELLIS.2), finished here with candlelight baked in from below.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/herself.py -- <in.glb> [yaw degrees]

Writes app/src/main/assets/props/herself.glb (one mesh, feet at the origin, facing +z, 2.25 m tall) and herself.jpg, and
shots/herself.png, four views of it with the baked picture on.
"""
import math
import sys
from pathlib import Path

import bpy
from mathutils import Matrix, Vector

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/props"
args = sys.argv[sys.argv.index("--") + 1:]
# A third and fourth argument make another figure the same way: its name, and how tall ("pazuzu" 1.0).
NAME = args[2] if len(args) > 2 else "herself"
TALL = float(args[3]) if len(args) > 3 else 2.25
# A thing for the hand is lit from as near, for its size, as a figure is; and needs a smaller picture and fewer samples.
SMALL = TALL < 0.5
SIZE, NEAR = (1024, TALL / 2.25) if SMALL else (2048, 1.0)
# A fifth: how far the middle tones are raised after baking (bronze wants less than bone).
LIFT = float(args[4]) if len(args) > 4 else 1.6

if args[0].endswith(".blend"):  # Put together already (pazuzu.py).
    bpy.ops.wm.open_mainfile(filepath=str(Path(args[0]).resolve()))
else:
    bpy.ops.wm.read_factory_settings(use_empty=True)
    bpy.ops.import_scene.gltf(filepath=args[0])
meshes = [o for o in bpy.context.scene.objects if o.type == "MESH"]
for o in bpy.context.scene.objects:
    o.select_set(o.type == "MESH")
bpy.context.view_layer.objects.active = meshes[0]
if len(meshes) > 1:
    bpy.ops.object.join()
o = bpy.context.object
bpy.ops.object.parent_clear(type="CLEAR_KEEP_TRANSFORM")
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
if len(args) > 1:
    o.data.transform(Matrix.Rotation(math.radians(float(args[1])), 4, "Z"))
co = [v.co for v in o.data.vertices]
lo = Vector(min(c[i] for c in co) for i in range(3))
hi = Vector(max(c[i] for c in co) for i in range(3))
k = TALL / (hi.z - lo.z)
o.data.transform(Matrix.Scale(k, 4) @ Matrix.Translation(Vector((-(lo.x + hi.x) / 2, -(lo.y + hi.y) / 2, -lo.z))))
# The generator splits its vertices and leaves some faces inside out: welded, turned outward, its own normals dropped.
bpy.context.view_layer.objects.active = o
bpy.ops.object.select_all(action="DESELECT")
o.select_set(True)
if o.data.has_custom_normals:
    bpy.ops.mesh.customdata_custom_splitnormals_clear()
bpy.ops.object.mode_set(mode="EDIT")
bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.mesh.remove_doubles(threshold=0.0004 * NEAR)
bpy.ops.mesh.normals_make_consistent(inside=False)
bpy.ops.object.mode_set(mode="OBJECT")
for p in o.data.polygons:
    p.use_smooth = True
print("size", [round((hi[i] - lo[i]) * k, 2) for i in range(3)], "faces", len(o.data.polygons), "vertices", len(o.data.vertices))

s = bpy.context.scene
w = bpy.data.worlds.new("w")
w.use_nodes = True
s.world = w
bg = next(n for n in w.node_tree.nodes if n.type == "BACKGROUND")
bg.inputs[0].default_value = (0.35, 0.5, 0.8, 1)
bg.inputs[1].default_value = 0.10
if SMALL:  # It is picked up and turned over: candlelight on every side of it.
    bg.inputs[0].default_value, bg.inputs[1].default_value = (1, 0.75, 0.5, 1), 0.22
LAMPS = ((-0.9, -1.3, 0.25, 90, (1, 0.45, 0.16)), (1.0, -1.1, 0.35, 60, (1, 0.5, 0.2)), (0.4, 1.6, 2.4, 50, (0.4, 0.55, 1)) if not SMALL else (0.5, 1.5, 1.3, 95, (1, 0.55, 0.27)))
if NAME.startswith("pazuzu"):  # Lit only from the floor he was a brown shape: his face, the raised hand and the edges of his wings.
    LAMPS += ((-0.75, -1.05, 1.05, 85, (1, 0.66, 0.36)), (0.9, -0.5, 1.2, 40, (1, 0.6, 0.3)), (-1.0, 0.75, 1.1, 90, (0.45, 0.62, 1)), (1.0, 0.75, 1.0, 90, (0.45, 0.62, 1)))
for x, y, z, e, c in LAMPS:
    d = bpy.data.lights.new("lamp", "POINT")
    d.energy, d.color, d.shadow_soft_size = e * (TALL / 2.25) ** (2 if SMALL else 1.4), c, 0.08 * NEAR
    l = bpy.data.objects.new("lamp", d)
    l.location = (x * NEAR, y * NEAR, z * NEAR)
    bpy.context.collection.objects.link(l)
s.render.engine = "CYCLES"
s.view_settings.view_transform = "Standard"
p = bpy.context.preferences.addons["cycles"].preferences
p.compute_device_type = "OPTIX"
p.get_devices()
for d in p.devices:
    d.use = d.type == "OPTIX"
s.cycles.device = "GPU"
s.cycles.samples = 64 if SMALL else 256
s.cycles.use_denoising = True
if NAME == "pazuzu":  # The denoiser draws in the black from outside each island: a dark line along every seam.
    s.cycles.use_denoising, s.cycles.samples = False, 1024

img = bpy.data.images.new("baked", SIZE, SIZE)
for m in o.data.materials:
    b = next((n for n in m.node_tree.nodes if n.type == "BSDF_PRINCIPLED"), None)
    if b:  # The generator's metal is noise, and metal bakes black.
        for name, v in (("Metallic", 0.0), ("Roughness", 0.7), ("Normal", None)):
            for l in list(b.inputs[name].links):
                m.node_tree.links.remove(l)
            if v is not None:
                b.inputs[name].default_value = v
    t = m.node_tree.nodes.new("ShaderNodeTexImage")
    t.image = img
    m.node_tree.nodes.active = t
bpy.ops.object.select_all(action="DESELECT")
o.select_set(True)
bpy.context.view_layer.objects.active = o
bpy.ops.object.bake(type="COMBINED", margin=8, use_clear=True)
s.render.image_settings.file_format = "JPEG"
s.render.image_settings.quality = 92
import numpy as np
a = np.empty(SIZE * SIZE * 4, np.float32)
img.pixels.foreach_get(a)
a = a.reshape(-1, 4)
a[:, :3] = 1 - (1 - np.clip(a[:, :3], 0, 1)) ** LIFT
img.pixels.foreach_set(a.ravel())
img.filepath_raw = str(OUT / f"{NAME}.jpg")
img.file_format = "JPEG"
img.save()

# The finished thing, as the game shows it.
m = bpy.data.materials.new("baked")
m.use_nodes = True
n, l = m.node_tree.nodes, m.node_tree.links
n.clear()
t, e, out = n.new("ShaderNodeTexImage"), n.new("ShaderNodeEmission"), n.new("ShaderNodeOutputMaterial")
t.image = img
l.new(t.outputs[0], e.inputs[0])
l.new(e.outputs[0], out.inputs[0])
o.data.materials.clear()
o.data.materials.append(m)
o.name = o.data.name = NAME
bg.inputs[1].default_value = 0.02
s.cycles.samples = 16
s.render.resolution_x, s.render.resolution_y = 480, 720
s.render.image_settings.file_format = "PNG"
c = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
bpy.context.collection.objects.link(c)
c.data.angle = math.radians(50)
s.camera = c
for i, a in enumerate((0, 50, 180, 270)):
    r = math.radians(a)
    c.location = (math.sin(r) * 1.333 * TALL, -math.cos(r) * 1.333 * TALL, 0.6 * TALL)
    c.rotation_euler = (Vector((0, 0, 0.498 * TALL)) - c.location).to_track_quat("-Z", "Y").to_euler()
    s.render.filepath = str(ROOT / f"shots/{NAME}_{i}.png")
    bpy.ops.render.render(write_still=True)
o.data.materials.clear()
bpy.ops.object.select_all(action="DESELECT")
o.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(OUT / f"{NAME}.glb"), export_format="GLB", use_selection=True, export_yup=True, export_materials="NONE", export_animations=False)
print("exported", NAME)
