"""Those who sit on either side of the player at the seance: an arm each, laid on the table with its hand beside the player's.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b --factory-startup -P tools/models/sitters.py

The hands are sculpted from photographs (media/hands/*.png, ComfyUI; TRELLIS.2 made *.glb of them, a left hand each: fingers
+z, the back of the hand +y): an old one with the blood gone out of it, and one that has been in the ground and has dried.
Writes props/sitters.glb (groups right and left: the palm's middle over the origin, the table at height 0, the fingers toward
-z, the sleeve going back, up and away from the player) and props/sitters.jpg with candlelight baked in, and shots/sit_*.png.
"""
import math
from pathlib import Path
import bpy, bmesh
import numpy as np
from mathutils import Matrix, Vector, noise
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/props"
bpy.ops.wm.read_factory_settings(use_empty=True)


def G(x, y, z):
    """The game's axes to Blender's."""
    return Vector((x, -z, y))


def st(x, a, b):
    t = min(1, max(0, (x - a) / (b - a))); return t * t * (3 - 2 * t)


# Metres to the length of a model; and in the model's own measure where the wrist, the knuckles and the finger joints are.
SIZE, WRIST, KNUCKLE, MIDDLE, LAST = 0.278, -0.24, 0.06, 0.26, 0.385


def arm(name, bends, seed, stuff, skin):
    """A left arm, for whoever sits on the right. [bends]: degrees down at the knuckles, the middle and the last joints."""
    had = set(bpy.data.objects)
    bpy.ops.import_scene.gltf(filepath=str(ROOT / f"media/hands/{skin}.glb"))
    new = [o for o in bpy.data.objects if o not in had]
    o = next(x for x in new if x.type == "MESH"); me = o.data
    me.transform(o.matrix_world); o.parent = None; o.matrix_world = Matrix()
    for x in new:
        if x is not o: bpy.data.objects.remove(x)
    lo = min(v.co.z for v in me.vertices); hi = max(v.co.z for v in me.vertices); mid = (lo + hi) / 2
    for v in me.vertices: v.co.z -= mid
    # The generator splits its points along the seams of its picture: joined again, they shade as one skin.
    bm = bmesh.new(); bm.from_mesh(me); bmesh.ops.remove_doubles(bm, verts=bm.verts, dist=1e-5)
    # Its own shading belongs to the split points: gone, or it is black in patches.
    # The open end goes on up the sleeve.
    end = [e for e in bm.edges if e.is_boundary and all(v.co.z < -0.45 for v in e.verts)]
    for k in range(3):
        r = bmesh.ops.extrude_edge_only(bm, edges=end)["geom"]
        for v in (q for q in r if isinstance(q, bmesh.types.BMVert)): v.co.z -= 0.09
        end = [q for q in r if isinstance(q, bmesh.types.BMEdge)]
    bm.to_mesh(me); bm.free()
    for a in ("custom_normal", "sharp_edge", "sharp_face"):
        if a in me.attributes: me.attributes.remove(me.attributes[a])
    # Bent along its length, as a hand that rests: the arm comes down to the wrist, the palm arches, the fingers go down again.
    zs = np.linspace(-0.9, 0.6, 600); dz = zs[1] - zs[0]
    def lie(shift):
        a = [math.radians(19 * (1 - st(z, WRIST - 0.10, WRIST + 0.06)) + 5 * st(z, WRIST - 0.05, WRIST + 0.1)
             + sum(b * st(z, j - 0.045, j + 0.045) for b, j in zip(bends, (KNUCKLE, MIDDLE + shift, LAST + shift)))) for z in zs]
        ys = np.cumsum([-math.sin(q) * dz for q in a]); zz = np.cumsum([math.cos(q) * dz for q in a]); i0 = int((0 - zs[0]) / dz)
        return a, ys - ys[i0], zz - zz[i0]
    ways = {q: lie(q) for q in (0.0, -0.03, -0.09)}
    for v in me.vertices:
        x, y, z = v.co
        # The thumb is at -x, and does as the palm does.
        thumb = st(-x, 0.15, 0.18) * (1 - st(z, 0.18, 0.24))
        shift = -0.03 if x < -0.054 else 0.0 if x < 0.075 else -0.03 if x < 0.182 else -0.09
        a, ys, zz = ways[shift]
        i = min(len(zs) - 1, max(0, int(round((z * (1 - thumb) + min(z, KNUCKLE - 0.05) * thumb - zs[0]) / dz))))
        over = (z - zs[i]); c, n = math.cos(a[i]), math.sin(a[i])
        # And at the wrist the arm goes off to the side, where its elbow is.
        x -= 0.27 * max(0, WRIST + 0.05 - z) * st(-z, -WRIST - 0.05, -WRIST + 0.05)
        v.co = Vector((x, ys[i] - n * over + y * c, zz[i] + c * over + y * n))
    fwd = G(-0.36, 0, -0.93).normalized(); up = Vector((0, 0, 1)); side = up.cross(fwd)
    m = Matrix((side, up, fwd)).transposed().to_4x4()
    me.transform(m @ Matrix.Scale(SIZE, 4))
    # What touches the table is the front of it: the arm behind the wrist may not hold it up.
    low = min(v.co.z for v in me.vertices if v.co.dot(fwd) > WRIST * SIZE)
    for v in me.vertices: v.co.z -= low
    mid = fwd * -0.02 * SIZE
    for v in me.vertices: v.co -= Vector((mid.x, mid.y, 0)); v.co.z = max(v.co.z, 0.0004)
    for p in me.polygons: p.use_smooth = True
    o.name = name; me.name = name
    # The tips, for the shader.
    col = me.color_attributes.new("dead", "FLOAT_COLOR", "POINT")
    for v in me.vertices:
        t = st(v.co.dot(fwd) / SIZE, 0.22, 0.46); col.data[v.index].color = (t, t, t, 1)
    paint(me.materials[0], **SKINS[skin])
    w = fwd * (WRIST * SIZE) + Vector((0, 0, 0.034)); e = w - G(-0.55, -0.27, -0.78).normalized() * 0.245; s = e - G(-0.22, -0.72, -0.55).normalized() * 0.28
    x = sleeve({"LeftArm": s, "LeftForeArm": e, "LeftHand": w}, seed, stuff)
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True); x.select_set(True)
    bpy.context.view_layer.objects.active = o
    bpy.ops.object.join()
    print(name, "points", len(o.data.vertices))
    return o


SKINS = {
    # Drained: what is left of the color, the wash over all of it, and over the finger ends.
    "pale": dict(keep=0.26, wash=(0.80, 0.83, 0.86), tips=(0.46, 0.41, 0.50), bright=0.92, rough=0.46),
    "dried": dict(keep=0.50, wash=(0.60, 0.50, 0.38), tips=(0.42, 0.34, 0.27), bright=0.95, rough=0.62),
}


def paint(mat, keep, wash, tips, bright, rough):
    nt = mat.node_tree; b = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"); inp = b.inputs["Base Color"]
    src = inp.links[0].from_node
    while src.type != "TEX_IMAGE": src = next(i for i in src.inputs if i.links).links[0].from_node
    for n in ("Metallic", "Roughness", "Normal", "Alpha"):
        for l in list(b.inputs[n].links): nt.links.remove(l)
    b.inputs["Metallic"].default_value = 0; b.inputs["Roughness"].default_value = rough; b.inputs["Alpha"].default_value = 1
    # Light goes a little way into it, as it does in skin.
    b.inputs["Subsurface Weight"].default_value = 0.25; b.inputs["Subsurface Scale"].default_value = 0.004
    hs = nt.nodes.new("ShaderNodeHueSaturation"); hs.inputs["Saturation"].default_value = keep; hs.inputs["Value"].default_value = bright
    nt.links.new(src.outputs[0], hs.inputs["Color"])
    def mix(k, a, c):
        q = nt.nodes.new("ShaderNodeMix"); q.data_type = "RGBA"; q.blend_type = "MULTIPLY"; i = [z for z in q.inputs if z.type == "RGBA"]
        nt.links.new(k, q.inputs[0]) if hasattr(k, "links") else setattr(q.inputs[0], "default_value", k)
        nt.links.new(a, i[0]); nt.links.new(c, i[1]) if hasattr(c, "links") else setattr(i[1], "default_value", (*c, 1))
        return next(z for z in q.outputs if z.type == "RGBA")
    at = nt.nodes.new("ShaderNodeVertexColor"); at.layer_name = "dead"
    out = mix(at.outputs[0], mix(1.0, hs.outputs[0], wash), tips)
    # Blotches, where what is left of the blood has settled.
    co, no, ra = nt.nodes.new("ShaderNodeTexCoord"), nt.nodes.new("ShaderNodeTexNoise"), nt.nodes.new("ShaderNodeValToRGB")
    no.inputs["Scale"].default_value = 34; no.inputs["Detail"].default_value = 7; nt.links.new(co.outputs["Object"], no.inputs["Vector"]); nt.links.new(no.outputs[0], ra.inputs[0])
    ra.color_ramp.elements[0].color = (0.62, 0.58, 0.66, 1); ra.color_ramp.elements[0].position = 0.36; ra.color_ramp.elements[1].color = (1, 1, 1, 1); ra.color_ramp.elements[1].position = 0.58
    nt.links.new(mix(0.8, out, ra.outputs[0]), inp)
    # Pores, finer than the photograph has. Not a bump made of its colors: that draws a crack along each seam of the picture.
    b2, po = nt.nodes.new("ShaderNodeBump"), nt.nodes.new("ShaderNodeTexNoise")
    b2.inputs["Strength"].default_value = 0.25; b2.inputs["Distance"].default_value = 0.0004
    po.inputs["Scale"].default_value = 900; po.inputs["Detail"].default_value = 3
    nt.links.new(co.outputs["Object"], po.inputs["Vector"]); nt.links.new(po.outputs[0], b2.inputs["Height"]); nt.links.new(b2.outputs[0], b.inputs["Normal"])


def cloth(dark=(0.006, 0.006, 0.008), light=(0.075, 0.068, 0.066)):
    m = bpy.data.materials.new("cloth"); m.use_fake_user = True; m.use_nodes = True; nt = m.node_tree
    b = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"); b.inputs["Roughness"].default_value = 0.95
    no, ra = nt.nodes.new("ShaderNodeTexNoise"), nt.nodes.new("ShaderNodeValToRGB"); no.inputs["Scale"].default_value = 130; no.inputs["Detail"].default_value = 10
    ra.color_ramp.elements[0].color = (*dark, 1); ra.color_ramp.elements[1].color = (*light, 1); ra.color_ramp.elements[0].position = 0.20; ra.color_ramp.elements[1].position = 0.85
    nt.links.new(no.outputs[0], ra.inputs[0]); nt.links.new(ra.outputs[0], b.inputs["Base Color"])
    # Coarse wool: a thread's roughness in the light.
    bp = nt.nodes.new("ShaderNodeBump"); wv = nt.nodes.new("ShaderNodeTexNoise"); wv.inputs["Scale"].default_value = 620; wv.inputs["Detail"].default_value = 4
    bp.inputs["Strength"].default_value = 0.6; bp.inputs["Distance"].default_value = 0.0012; nt.links.new(wv.outputs[0], bp.inputs["Height"]); nt.links.new(bp.outputs[0], b.inputs["Normal"])
    return m


def sleeve(P, seed, stuff):
    """A black sleeve, worn through at the hem, from half way down the forearm to where a shoulder would be."""
    s, e, w = P["LeftArm"], P["LeftForeArm"], P["LeftHand"]
    top = s + (s - e).normalized() * 0.10 + G(0.05, 0.02, 0.05)
    knots = [w.lerp(e, 0.10), w.lerp(e, 0.52), w.lerp(e, 0.90), e.lerp(s, 0.18), e.lerp(s, 0.55), s, top]
    path = []
    for i in range(len(knots) - 1):
        a, b, c, d = knots[max(i - 1, 0)], knots[i], knots[i + 1], knots[min(i + 2, len(knots) - 1)]
        for t in np.linspace(0, 1, 15)[:-1]:
            path.append(0.5 * ((2 * b) + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    path.append(knots[-1])
    N, n, vs, fs = 120, len(path), [], []
    for i, p in enumerate(path):
        d = (path[min(i + 1, n - 1)] - path[max(i - 1, 0)]).normalized()
        x = d.cross(Vector((0, 0, 1))).normalized(); y = x.cross(d).normalized(); t = i / (n - 1)
        for k in range(N):
            a = math.tau * k / N; q = Vector((math.cos(a), math.sin(a), t * 4 + seed))
            r = 0.045 + 0.018 * t + 0.009 * noise.noise(q * 1.3) + 0.0025 * noise.noise(q * 4.1) 
            # Folds that run round it, close together where it bends and where it has slid down to the wrist.
            f = 1 - abs(noise.noise(Vector((math.cos(a) * 1.1, math.sin(a) * 1.1, t * 21 + 0.8 * math.sin(a + seed) + seed * 3))) * 2.2)
            r += 0.009 * max(f, 0) ** 2 * (0.35 + 0.65 * max(math.exp(-((t - 0.52) / 0.13) ** 2), math.exp(-((t - 0.10) / 0.12) ** 2)))
            # It hangs: more of it below the arm than above, and most at the hem.
            sag = max(0, -math.sin(a)) * (0.030 * (1 - t) ** 2 + 0.010)
            v = p + x * r * math.cos(a) + y * r * math.sin(a) * 0.92 - Vector((0, 0, sag))
            # Worn through at the hem: uneven, with threads hanging out of it.
            if i <= 1: v -= d * (1 - 0.5 * i) * (0.010 + 0.013 * noise.noise(Vector((math.cos(a) * 1.7, math.sin(a) * 1.7, seed))) + 0.009 * noise.noise(Vector((k * 0.31, seed, 5))) + (0.012 * max(0, noise.noise(Vector((k * 0.93, seed, 0)))) if i == 0 else 0))
            if t > 0.72:
                # Torn off at the shoulder: it narrows, and hangs on in long shreds. There is nobody in it.
                u = (t - 0.72) / 0.28
                long = 0.5 + 0.9 * noise.noise(Vector((math.cos(a) * 2.6, math.sin(a) * 2.6, seed + 4))) + 0.55 * noise.noise(Vector((k * 0.37, seed + 9, 0)))
                v = p + (v - p) * (1 - 0.45 * u * u) + d * 0.20 * u ** 3 * max(long, -0.45) + Vector((0, 0, 0.012 * u * noise.noise(q * 6)))
            v.z = max(v.z, 0.005 + 0.002 * noise.noise(q * 5))
            vs.append(v)
    for i in range(n - 1):
        fs += [(i * N + k, i * N + (k + 1) % N, (i + 1) * N + (k + 1) % N, (i + 1) * N + k) for k in range(N)]
    me = bpy.data.meshes.new("sleeve"); me.from_pydata([tuple(v) for v in vs], [], fs); me.materials.append(stuff)
    me.uv_layers.new(name="UVMap")
    o = bpy.data.objects.new("sleeve", me); bpy.context.collection.objects.link(o)
    m = o.modifiers.new("t", "SOLIDIFY"); m.thickness = 0.0022
    bpy.context.view_layer.objects.active = o; bpy.ops.object.modifier_apply(modifier="t")
    for p in me.polygons: p.use_smooth = True
    return o


CLOTH = cloth()
# What the other one was buried in: linen, once.
SHROUD = cloth((0.018, 0.017, 0.012), (0.19, 0.175, 0.13))
right = arm("right", (3, 12, 9), 1.7, CLOTH, "pale")
left = arm("left", (-2, 19, 15), 5.2, SHROUD, "dried")
left.data.transform(Matrix.Scale(-1, 4, Vector((1, 0, 0)))); left.data.flip_normals()

s = bpy.context.scene
for o in (right, left):
    # A layer of its own for the baked picture; the skin goes on reading its first one.
    first = o.data.uv_layers[0].name
    for m in o.data.materials:
        for t in [n for n in m.node_tree.nodes if n.type == "TEX_IMAGE"]:
            u = m.node_tree.nodes.new("ShaderNodeUVMap"); u.uv_map = first; m.node_tree.links.new(u.outputs[0], t.inputs[0])
    l = o.data.uv_layers.new(name="baked"); o.data.uv_layers.active = l
bpy.ops.object.select_all(action="DESELECT")
for o in (right, left): o.select_set(True)
bpy.context.view_layer.objects.active = right
bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.uv.smart_project(angle_limit=1.15, island_margin=0.003)
bpy.ops.object.mode_set(mode="OBJECT")
# The skin gets most of the picture: its pieces are three times as large there as the cloth's.
for o in (right, left):
    uv = o.data.uv_layers.active.data
    for p in o.data.polygons:
        if o.data.materials[p.material_index] not in (CLOTH, SHROUD):
            for l in p.loop_indices: uv[l].uv = uv[l].uv * 3
bpy.ops.object.mode_set(mode="EDIT"); bpy.ops.mesh.select_all(action="SELECT")
bpy.ops.uv.select_all(action="SELECT"); bpy.ops.uv.pack_islands(rotate=True, scale=True, margin=0.0015, shape_method="CONVEX")
bpy.ops.object.mode_set(mode="OBJECT")
w = bpy.data.worlds.new("w"); w.use_nodes = True; s.world = w
bg = next(q for q in w.node_tree.nodes if q.type == "BACKGROUND"); bg.inputs[0].default_value = (0.35, 0.5, 0.8, 1); bg.inputs[1].default_value = 0.10
s.render.engine = "CYCLES"; s.view_settings.view_transform = "Standard"
p = bpy.context.preferences.addons["cycles"].preferences; p.compute_device_type = "OPTIX"; p.get_devices()
for d in p.devices: d.use = d.type == "OPTIX"
s.cycles.device = "GPU"; s.cycles.samples = 768
# Not denoised: that lets the black round each piece of the picture into its edge, and there is a crack along every seam.
s.cycles.use_denoising = False
img = bpy.data.images.new("baked", 2048, 2048)
for m in {m for o in (right, left) for m in o.data.materials}:
    t = m.node_tree.nodes.new("ShaderNodeTexImage"); t.image = img; m.node_tree.nodes.active = t


def lamp(at, e, c, size):
    d = bpy.data.lights.new("lamp", "POINT"); d.energy, d.color, d.shadow_soft_size = e, c, size
    l = bpy.data.objects.new("lamp", d); l.location = at; bpy.context.collection.objects.link(l); return l


for o, other, k, first in ((right, left, 1, True), (left, right, -1, False)):
    other.hide_render = True
    # Six candles stand beyond the hands, toward the middle of the table.
    ls = [lamp(G(-0.10 * k, 0.16, -0.30), 3.2, (1, 0.66, 0.40), 0.03), lamp(G(-0.40 * k, 0.16, -0.34), 3.0, (1, 0.62, 0.36), 0.04), lamp(G(0.5 * k, 0.9, 0.5), 2.2, (0.55, 0.68, 1), 0.2)]
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True); bpy.context.view_layer.objects.active = o
    bpy.ops.object.bake(type="COMBINED", margin=6, use_clear=first)
    for l in ls: bpy.data.objects.remove(l)
    other.hide_render = False
a = np.empty(2048 * 2048 * 4, np.float32); img.pixels.foreach_get(a); a = a.reshape(-1, 4)
a[:, :3] = 1 - (1 - np.clip(a[:, :3], 0, 1)) ** 1.7
img.pixels.foreach_set(a.ravel())
img.filepath_raw = str(OUT / "sitters.jpg"); img.file_format = "JPEG"; s.render.image_settings.file_format = "JPEG"; s.render.image_settings.quality = 90; img.save()
fl = bpy.data.materials.new("flat"); fl.use_nodes = True; n = fl.node_tree.nodes; n.clear()
t, e, u = n.new("ShaderNodeTexImage"), n.new("ShaderNodeEmission"), n.new("ShaderNodeOutputMaterial"); t.image = img
fl.node_tree.links.new(t.outputs[0], e.inputs[0]); fl.node_tree.links.new(e.outputs[0], u.inputs[0])
for o in (right, left):
    while len(o.data.uv_layers) > 1: o.data.uv_layers.remove(o.data.uv_layers[0])
    for c in list(o.data.color_attributes): o.data.color_attributes.remove(c)
    o.data.materials.clear(); o.vertex_groups.clear()
    for q in o.data.polygons: q.material_index = 0
bpy.ops.object.select_all(action="DESELECT")
for o in (right, left): o.select_set(True)
bpy.ops.export_scene.gltf(filepath=str(OUT / "sitters.glb"), export_format="GLB", use_selection=True, export_yup=True, export_materials="NONE", export_animations=False, export_skins=False, export_morph=False)
for o in (right, left):
    c = [v.co for v in o.data.vertices]
    print("exported", o.name, len(c), "x %.2f..%.2f up %.2f..%.2f z %.2f..%.2f" % (min(v.x for v in c), max(v.x for v in c), min(v.z for v in c), max(v.z for v in c), -max(v.y for v in c), -min(v.y for v in c)))
    o.data.materials.append(fl)
right.location = G(0.31, 0, 0.08); left.location = G(-0.31, 0, 0.08)
bg.inputs[0].default_value = (0.25, 0.2, 0.17, 1); bg.inputs[1].default_value = 0.5
s.cycles.samples = 16; s.render.resolution_x, s.render.resolution_y = 900, 640; s.render.image_settings.file_format = "PNG"
c = bpy.data.objects.new("cam", bpy.data.cameras.new("cam")); bpy.context.collection.objects.link(c); s.camera = c
for k, (at, to, lens) in enumerate(((G(0, .46, .48), G(0, 0, -.05), 18), (G(0, .46, .48), G(.36, .05, .15), 26), (G(0, .46, .48), G(-.36, .05, .15), 26), (G(-.10, .42, .30), G(-.33, .02, .06), 60), (G(.10, .42, .30), G(.33, .02, .06), 60))):
    c.location = at; c.data.lens = lens; c.rotation_euler = (to - at).to_track_quat("-Z", "Y").to_euler()
    s.render.filepath = str(ROOT / f"shots/sit_{k}.png"); bpy.ops.render.render(write_still=True)
