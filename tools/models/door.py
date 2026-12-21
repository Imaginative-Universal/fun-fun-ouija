"""The barred door of the basement, bending: something on the other side leans on it (Blender 5.1, background).

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/door.py

Reads prop_door out of app/src/main/assets/props/cellar.glb and writes door.glb beside it: door_0 to door_6, the same door
pushed further and further into the room, with the marks of a head and two hands in the wood. It keeps the cellar's
picture (cellar.jpg). The frame does not move. The game shows one at a time, and none until it is needed.
"""
import math
from pathlib import Path
import bpy
import bmesh

OUT = Path(__file__).resolve().parents[2] / "app/src/main/assets/props"
X, WALL = 0.55, -2.3
LEVELS = (0.0, 0.035, 0.07, 0.115, 0.16, 0.215, 0.27)     # Door.DEEP

bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=str(OUT / "cellar.glb"))
door = max((o for o in bpy.data.objects if o.type == "MESH" and o.name.startswith("prop_door")), key=lambda o: len(o.data.vertices))
for o in [o for o in bpy.data.objects if o is not door]:
    m = door.matrix_world.copy()
    bpy.data.objects.remove(o) if o.type == "MESH" else None
door.parent = None
door.matrix_world = m
bpy.context.view_layer.objects.active = door
door.select_set(True)
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
b = bmesh.new()
b.from_mesh(door.data)
# Cut across and along, evenly, so that there is something to bend.
for axis, lo, hi, step in ((0, X - 0.44, X + 0.44, 0.05), (2, 0.05, 1.98, 0.05)):
    v = lo
    while v < hi:
        n = [0, 0, 0]; c = [0, 0, 0]; n[axis] = 1; c[axis] = v
        bmesh.ops.bisect_plane(b, geom=b.verts[:] + b.edges[:] + b.faces[:], plane_co=c, plane_no=n)
        v += step
rest = [v.co.copy() for v in b.verts]


def dome(d):
    return math.exp(-d * d)


def push(x, y):
    """0 at the frame, 1 at the worst; x, y from the door's middle and from the floor."""
    side = max(0.0, 1 - (abs(x) / 0.45) ** 2) ** 0.8
    end = min(1.0, max(0.0, y / 0.45)) * min(1.0, max(0.0, (2.0 - y) / 0.40))
    body = 0.62 * dome(math.hypot(x / 0.34, (y - 1.05) / 0.62))
    head = 0.55 * dome(math.hypot((x - 0.02) / 0.115, (y - 1.62) / 0.15))
    hands = sum(0.50 * dome(math.hypot((x - s * 0.25) / 0.075, (y - h) / 0.10)) for s, h in ((-1, 1.36), (1, 1.47)))
    return side * end * (body + head + hands)


made = []
for i, deep in enumerate(LEVELS):
    for v, r in zip(b.verts, rest):
        x, y = r.x - X, r.z
        # The frame, and the bar's two ends that are let into it, stay.
        k = push(x, y) if abs(x) < 0.45 and 0.0 < y < 2.01 else 0.0
        v.co = r.copy()
        v.co.y = r.y - deep * k
    m = bpy.data.meshes.new(f"door_{i}")
    b.normal_update()
    b.to_mesh(m)
    o = bpy.data.objects.new(f"door_{i}", m)
    bpy.context.collection.objects.link(o)
    made.append(o)
bpy.data.objects.remove(door)
bpy.ops.object.select_all(action="DESELECT")
for o in made:
    o.data.materials.clear()
    o.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(OUT / "door.glb"), export_format="GLB", use_selection=True, export_yup=True, export_materials="NONE", export_animations=False, export_normals=False)
xs = [r.x for r in rest]; ys = [r.y for r in rest]; zs = [r.z for r in rest]
print("door", len(rest), "points", min(xs), max(xs), min(ys), max(ys), min(zs), max(zs), [l.name for l in made[0].data.uv_layers])
