"""Pazuzu's second pair of wings: a copy of the pair he was made with, smaller, turned up and out from the same shoulders,
as the bronzes and the statue in the desert have them. His skin (pazuzu.jpg) is untouched: the copy wears the same feathers.

    blender -b -P tools/models/wings.py -- <the statue with two wings.glb> <out.glb> [pictures' prefix]
"""
import bpy, bmesh, math, sys
from mathutils import Matrix, Vector
src, out, *pre = sys.argv[sys.argv.index("--") + 1:]
bpy.ops.wm.read_factory_settings(use_empty=True)
bpy.ops.import_scene.gltf(filepath=src)
body = next(o for o in bpy.data.objects if o.type == "MESH")
bpy.context.view_layer.objects.active = body; body.select_set(True)
bpy.ops.object.transform_apply(location=True, rotation=True, scale=True)
BACK = 0.050          # what lies behind this is wing or back; the arms and legs are in front of it
def is_wing(c): return c.y > BACK and abs(c.x) > 0.115 and c.z > 0.21 or abs(c.x) > 0.17 and c.y > 0.045 and 0.2 < c.z < 0.76
SHOULDER = Vector((0.10, 0.095, 0.665))
parts = []
for side in (-1, 1):
    bm = bmesh.new(); bm.from_mesh(body.data)
    bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-6)
    # A straight cut through the root, so that it can be closed; it goes inside the shoulder.
    bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=(0.116 * side, 0, 0), plane_no=(side, 0, 0), clear_inner=True)
    gone = [f for f in bm.faces if not (f.calc_center_median().x * side > 0 and all(is_wing(v.co) for v in f.verts))]
    bmesh.ops.delete(bm, geom=gone, context="FACES")
    # Only the wing itself: the biggest piece of what is left.
    seen, best = set(), []
    for v in bm.verts:
        if v in seen: continue
        stack, piece = [v], []; seen.add(v)
        while stack:
            a = stack.pop(); piece.append(a)
            for e in a.link_edges:
                b = e.other_vert(a)
                if b not in seen: seen.add(b); stack.append(b)
        if len(piece) > len(best): best = piece
    keep = set(best); bmesh.ops.delete(bm, geom=[v for v in bm.verts if v not in keep], context="VERTS")
    p = Vector((SHOULDER.x * side, SHOULDER.y, SHOULDER.z))
    # Upside down and out: the tips that hung by his knees are over his shoulders. The front stays the front.
    turn = Matrix.Rotation(math.radians(-side * 122), 4, "Y")
    size = Matrix.Diagonal((0.84, 0.84, 0.84, 1))
    bm.transform(Matrix.Translation(p + Vector((side * 0.004, 0.012, -0.055))) @ turn @ size @ Matrix.Translation(-p))
    # The root ends inside his back; its outer corner, which came out in front of his shoulder, is cut off higher.
    def cut(co, no, clear): bmesh.ops.bisect_plane(bm, geom=bm.verts[:] + bm.edges[:] + bm.faces[:], plane_co=co, plane_no=no, clear_inner=clear)
    cut((0, 0, 0.655), (0, 0, 1), True); cut((0, 0, 0.703), (0, 0, 1), False); cut((0.138 * side, 0, 0), (1, 0, 0), False)
    def corner(c): return c.z < 0.703 and c.x * side > 0.138
    bmesh.ops.delete(bm, geom=[f for f in bm.faces if corner(f.calc_center_median())], context="FACES")
    # Shut, and the cut of one color: a point of the skin beside it.
    uv = bm.loops.layers.uv.active; near = {l.vert: l[uv].uv.copy() for f in bm.faces for l in f.loops}
    shut = bmesh.ops.holes_fill(bm, edges=[e for e in bm.edges if e.is_boundary], sides=0)["faces"]
    for f in shut:
        one = near[f.loops[0].vert]
        for l in f.loops: l[uv].uv = one
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces); print("SHUT", len(shut), "OPEN", sum(e.is_boundary for e in bm.edges))
    me = bpy.data.meshes.new("upper"); bm.to_mesh(me); bm.free()
    o = bpy.data.objects.new("upper", me); bpy.context.collection.objects.link(o)
    print("WING", side, len(me.polygons), [tuple(round(f(v.co[i] for v in me.vertices), 3) for f in (min, max)) for i in range(3)])
    parts.append(o)
for o in parts: o.select_set(True)
bpy.context.view_layer.objects.active = body; bpy.ops.object.join()
print("VERTS", len(body.data.vertices), "FACES", len(body.data.polygons))
bpy.ops.export_scene.gltf(filepath=out, export_format="GLB", export_materials="NONE", use_selection=True)
if pre:
    m = bpy.data.materials.new("m"); m.use_nodes = True; nt = m.node_tree
    im = nt.nodes.new("ShaderNodeTexImage"); im.image = bpy.data.images.load(src[:-3] + "jpg"); em = nt.nodes.new("ShaderNodeEmission")
    nt.links.new(im.outputs[0], em.inputs[0]); nt.links.new(em.outputs[0], next(n for n in nt.nodes if n.type == "OUTPUT_MATERIAL").inputs[0])
    body.data.materials.clear(); body.data.materials.append(m)
    s = bpy.context.scene; s.view_settings.view_transform = "Standard"; s.render.resolution_x, s.render.resolution_y = 620, 760
    try: s.render.engine = "BLENDER_EEVEE"
    except TypeError: s.render.engine = "BLENDER_EEVEE_NEXT"
    w = bpy.data.worlds.new("w"); s.world = w; w.use_nodes = True; next(n for n in w.node_tree.nodes if n.type == "BACKGROUND").inputs[0].default_value = (.18, .18, .2, 1)
    cam = bpy.data.objects.new("c", bpy.data.cameras.new("c")); cam.data.type = "ORTHO"; cam.data.ortho_scale = 1.2; s.collection.objects.link(cam); s.camera = cam
    for n, a in (("f", 0), ("l", 40), ("s", 80), ("b", 180)):
        r = math.radians(a); cam.location = (math.sin(r) * 3, -math.cos(r) * 3, 0.52); cam.rotation_euler = (math.pi / 2, 0, r)
        s.render.filepath = f"{pre[0]}_{n}.png"; bpy.ops.render.render(write_still=True)
