"""Those who sit on either side of the player at the seance: an arm each, laid on the table with its hand beside the player's.

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b -P tools/models/sitters.py

(not with --factory-startup: MPFB, the free human, is a user extension; its bodies and skins are CC0.) Writes
props/sitters.glb (groups right and left: the palm's middle over the origin, the table at height 0, the fingers toward -z, the
sleeve going back, up and away from the player) and props/sitters.jpg with candlelight baked in, and shots/sit_*.png.
"""
import glob, importlib, math, os
from pathlib import Path
import bpy, bmesh
import numpy as np
from mathutils import Matrix, Vector, noise
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/src/main/assets/props"
bpy.ops.wm.read_factory_settings(use_empty=True)
S = importlib.import_module("bl_ext.blender_org.mpfb.services")
SKINS = Path(S.LocationService.get_user_data()) / "skins"


def G(x, y, z):
    """The game's axes to Blender's."""
    return Vector((x, -z, y))


def aim(rig, name, way, up=None):
    """Turns a bone to point along [way], by the shortest arc; [up]: and rolls it so that its [up] side faces there."""
    pb = rig.pose.bones[name]
    bpy.context.view_layer.update()
    m = pb.matrix.copy(); at = m.translation.copy(); r = m.to_3x3()
    q = r.col[1].normalized().rotation_difference(way.normalized())
    r = q.to_matrix() @ r
    if up:
        side, to = up
        have = q @ side
        w = way.normalized()
        a = (have - w * have.dot(w)).normalized(); b = (to - w * to.dot(w)).normalized()
        r = Matrix.Rotation(math.atan2(a.cross(b).dot(w), a.dot(b)), 3, w) @ r
    pb.matrix = Matrix.Translation(at) @ r.to_4x4()
    bpy.context.view_layer.update()


def arm(name, skin, gender, curl, spread, seed, rot=False):
    """A left arm, for whoever sits on the right. [rot]: it has been in the ground, green, with holes in it and two fingers bare."""
    md = dict(gender=gender, age=1.0, muscle=0.35, weight=0.0, height=0.55, proportions=0.4, cupsize=0.3, firmness=0.2, race=dict(asian=0.2, caucasian=0.6, african=0.2))
    base = S.HumanService.create_human(scale=0.1, macro_detail_dict=md)
    S.HumanService.set_character_skin(str(SKINS / skin / f"{skin}.mhmat"), base, skin_type="MAKESKIN")
    rig = S.HumanService.add_builtin_rig(base, "mixamo", import_weights=True)
    bone = {b.name.split(":")[-1]: b.name for b in rig.data.bones}
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.mode_set(mode="POSE")
    # The palm's side in the rest pose: away from the back of the hand, found from the fingers themselves.
    R = lambda n: rig.data.bones[bone[n]]
    w = rig.matrix_world.to_3x3()
    f = w @ (R("LeftHandMiddle1").head_local - R("LeftHand").head_local)
    across = w @ (R("LeftHandIndex1").head_local - R("LeftHandPinky1").head_local)
    palm = f.cross(across).normalized()
    print(name, "palm", [round(q, 2) for q in palm], "forward", [round(q, 2) for q in f.normalized()], len(bone), "bones")
    down = G(0, -1, 0)
    aim(rig, bone["LeftArm"], G(-0.22, -0.72, -0.55))
    aim(rig, bone["LeftForeArm"], G(-0.55, -0.24, -0.78))
    # The hand rolled palm down: its palm direction is carried along by the bones above it.
    bpy.context.view_layer.update()
    pb = rig.pose.bones[bone["LeftHand"]]
    carried = (pb.matrix.to_3x3() @ R("LeftHand").matrix_local.to_3x3().inverted()) @ palm
    fwd = G(-0.30, -0.10, -0.95).normalized()
    aim(rig, bone["LeftHand"], fwd, (carried, down))
    out = G(1, 0, -0.30).normalized()                # toward the little finger's side: away from the player... or not
    pinky = rig.pose.bones[bone["LeftHandPinky1"]].head - rig.pose.bones[bone["LeftHandIndex1"]].head
    print(name, "little finger lies toward x", round(pinky.x, 3))
    lat = Vector((pinky.x, pinky.y, 0)).normalized()
    for k, (n, s) in enumerate((("Index", -0.22), ("Middle", -0.04), ("Ring", 0.13), ("Pinky", 0.36))):
        for j, d in enumerate((-0.10, 0.55, 0.95)):
            c = curl[k] * d
            way = Vector((fwd.x, fwd.y, 0)).normalized() + lat * s * spread
            way = way.normalized() * math.cos(c) + down * math.sin(c)
            if bone.get(f"LeftHand{n}{j + 1}"):
                aim(rig, bone[f"LeftHand{n}{j + 1}"], way)
    for j, d in enumerate((0.25, 0.25, 0.45)):
        way = (Vector((fwd.x, fwd.y, 0)).normalized() * 0.75 - lat * 0.85).normalized()
        aim(rig, bone[f"LeftHandThumb{j + 1}"], way * math.cos(d) + down * math.sin(d))
    bpy.ops.object.mode_set(mode="OBJECT")
    bpy.context.view_layer.update()
    P = {k: rig.matrix_world @ rig.pose.bones[v].head for k, v in bone.items()}
    P.update({k[:-1] + "4": rig.matrix_world @ rig.pose.bones[v].tail for k, v in bone.items() if k.startswith("LeftHand") and k.endswith("3")})
    # Only the arm is kept, as it is posed.
    dg = bpy.context.evaluated_depsgraph_get()
    names = [g.name for g in base.vertex_groups]
    mine = {i for i, g in enumerate(names) if g.split(":")[-1].startswith(("LeftArm", "LeftForeArm", "LeftHand"))}
    tips = {i for i, g in enumerate(names) if g.split(":")[-1].startswith("LeftHand") and g[-1] in "34"}
    me = bpy.data.meshes.new_from_object(base.evaluated_get(dg), depsgraph=dg)
    o = bpy.data.objects.new(name, me); bpy.context.collection.objects.link(o)
    me.transform(base.matrix_world)
    print(name, "vertices", len(me.vertices), "of", len(base.data.vertices))
    mat = me.materials[0]
    wt = np.array([sum(g.weight for g in v.groups if g.group in mine) / max(sum(g.weight for g in v.groups if names[g.group].split(":")[-1] in bone), 1e-6) for v in me.vertices])
    tw = np.array([sum(g.weight for g in v.groups if g.group in tips) for v in me.vertices])
    col = me.color_attributes.new("dead", "FLOAT_COLOR", "POINT")
    for i, t in enumerate(tw):
        t = min(1, t * 1.6); col.data[i].color = (t, t, t, 1)
    bm = bmesh.new(); bm.from_mesh(me); bm.verts.ensure_lookup_table()
    bmesh.ops.delete(bm, geom=[v for v in bm.verts if wt[v.index] < 0.5], context="VERTS")
    # MakeHuman's body carries helper shapes: only the piece the hand belongs to stays.
    bm.verts.ensure_lookup_table()
    left, best = set(bm.verts), []
    while left:
        q = [left.pop()]; piece = list(q)
        while q:
            for e in q.pop().link_edges:
                for v in e.verts:
                    if v in left: left.discard(v); q.append(v); piece.append(v)
        if len(piece) > len(best): best = piece
    keep = set(best)
    bmesh.ops.delete(bm, geom=[v for v in bm.verts if v not in keep], context="VERTS")
    # Too long in the fingers.
    knuckle = P["LeftHandMiddle1"]; ahead = Vector((fwd.x, fwd.y, 0)).normalized()
    for v in bm.verts:
        d = (v.co - knuckle).dot(ahead)
        if d > 0 and (v.co - knuckle).length < 0.2:
            v.co += ahead * d * 0.26
    mid = (P["LeftHand"] + P["LeftHandMiddle1"]) / 2
    low = min(v.co.z for v in bm.verts)
    for v in bm.verts:
        v.co -= Vector((mid.x, mid.y, low))
    bm.to_mesh(me); bm.free()
    for k in P:
        d = (P[k] - knuckle).dot(ahead)
        if d > 0 and "Hand" in k and (P[k] - knuckle).length < 0.2: P[k] = P[k] + ahead * d * 0.26
    for k in P: P[k] = P[k] - Vector((mid.x, mid.y, low))
    m = o.modifiers.new("s", "SUBSURF"); m.levels = 2 if rot else 1; m.uv_smooth = "NONE"
    bpy.context.view_layer.objects.active = o
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True)
    bpy.ops.object.modifier_apply(modifier="s")
    if rot: decay(me, P, ahead)
    for p in me.polygons: p.use_smooth = True
    # The skin: the blood gone out of it, dark toward the finger ends.
    nt = mat.node_tree
    b = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"); inp = b.inputs["Base Color"]
    src = next(n for n in nt.nodes if n.type == "TEX_IMAGE").outputs[0]
    for l in list(inp.links): nt.links.remove(l)
    hs = nt.nodes.new("ShaderNodeHueSaturation"); hs.inputs["Saturation"].default_value = 0.30; hs.inputs["Value"].default_value = 0.80
    mx = nt.nodes.new("ShaderNodeMix"); mx.data_type = "RGBA"; mx.blend_type = "MULTIPLY"
    cs = [i for i in mx.inputs if i.type == "RGBA"]; fac = mx.inputs[0]
    at = nt.nodes.new("ShaderNodeVertexColor"); at.layer_name = "dead"
    if rot:
        # The picture's seams would show through; the rot has its own.
        q = nt.nodes.new("ShaderNodeTexNoise"); q.inputs["Scale"].default_value = 210; q.inputs["Detail"].default_value = 6; src = q.outputs[0]
        hs.inputs["Color"].default_value = (0.42, 0.33, 0.26, 1)
    else: nt.links.new(src, hs.inputs["Color"])
    nt.links.new(hs.outputs[0], cs[0]); cs[1].default_value = (0.13, 0.11, 0.14, 1)
    # Veins: the edges of large crooked cells, blue under the skin and raised.
    co, vo, no, ad = nt.nodes.new("ShaderNodeTexCoord"), nt.nodes.new("ShaderNodeTexVoronoi"), nt.nodes.new("ShaderNodeTexNoise"), nt.nodes.new("ShaderNodeVectorMath")
    vo.feature = "DISTANCE_TO_EDGE"; vo.inputs["Scale"].default_value = 24; no.inputs["Scale"].default_value = 30; ad.operation = "MULTIPLY_ADD"; ad.inputs[1].default_value = (0.05, 0.05, 0.05)
    nt.links.new(co.outputs["Object"], no.inputs["Vector"]); nt.links.new(no.outputs[1], ad.inputs[0]); nt.links.new(co.outputs["Object"], ad.inputs[2]); nt.links.new(ad.outputs[0], vo.inputs["Vector"])
    ra = nt.nodes.new("ShaderNodeValToRGB"); ra.color_ramp.elements[0].color = (1, 1, 1, 1); ra.color_ramp.elements[1].color = (0, 0, 0, 1); ra.color_ramp.elements[1].position = 0.085
    nt.links.new(vo.outputs["Distance"], ra.inputs[0])
    vm = nt.nodes.new("ShaderNodeMix"); vm.data_type = "RGBA"; vm.blend_type = "MULTIPLY"; vc = [i for i in vm.inputs if i.type == "RGBA"]; vc[1].default_value = (0.42, 0.52, 0.62, 1)
    nt.links.new(ra.outputs[0], vm.inputs[0]); nt.links.new(hs.outputs[0], vc[0]); nt.links.new(next(q for q in vm.outputs if q.type == "RGBA"), cs[0])
    nt.links.new(at.outputs[0], fac); nt.links.new(next(q for q in mx.outputs if q.type == "RGBA"), inp)
    if rot:
        def mix(kind, k, a, c):
            q = nt.nodes.new("ShaderNodeMix"); q.data_type = "RGBA"; q.blend_type = kind; i = [z for z in q.inputs if z.type == "RGBA"]
            nt.links.new(k, q.inputs[0]) if hasattr(k, "links") else setattr(q.inputs[0], "default_value", k)
            for z, v in zip(i, (a, c)): nt.links.new(v, z) if hasattr(v, "links") else setattr(z, "default_value", v)
            return next(z for z in q.outputs if z.type == "RGBA")
        def noise_ramp(scale, stops):
            n = nt.nodes.new("ShaderNodeTexNoise"); n.inputs["Scale"].default_value = scale; n.inputs["Detail"].default_value = 9; nt.links.new(co.outputs["Object"], n.inputs["Vector"])
            q = nt.nodes.new("ShaderNodeValToRGB"); e = q.color_ramp.elements
            for i, (x, c) in enumerate(stops):
                z = e[i] if i < 2 else e.new(x); z.position = x; z.color = (*c, 1)
            nt.links.new(n.outputs[0], q.inputs[0]); return q.outputs[0]
        # Green, in blooms: olive, a sick yellow, and near black where it has gone furthest.
        hs.inputs["Saturation"].default_value = 0.15; hs.inputs["Value"].default_value = 1.25
        green = noise_ramp(26, ((0.30, (0.035, 0.055, 0.022)), (0.46, (0.13, 0.22, 0.06)), (0.58, (0.30, 0.38, 0.12)), (0.72, (0.46, 0.44, 0.20))))
        skin_ = mix("MULTIPLY", 1.0, next(q for q in mx.outputs if q.type == "RGBA"), green)
        skin_ = mix("ADD", 0.55, skin_, green)
        va = nt.nodes.new("ShaderNodeVertexColor"); va.layer_name = "rot"; sp = nt.nodes.new("ShaderNodeSeparateColor"); nt.links.new(va.outputs[0], sp.inputs[0])
        meat = noise_ramp(140, ((0.35, (0.020, 0.004, 0.004)), (0.60, (0.17, 0.022, 0.014)), (0.75, (0.26, 0.10, 0.03))))
        bone_ = noise_ramp(70, ((0.35, (0.16, 0.12, 0.06)), (0.62, (0.62, 0.54, 0.36))))
        nt.links.new(mix("MIX", sp.outputs[1], mix("MIX", sp.outputs[0], skin_, meat), bone_), inp)
    bp = nt.nodes.new("ShaderNodeBump"); bp.inputs["Strength"].default_value = 0.55; bp.inputs["Distance"].default_value = 0.0016
    b2 = nt.nodes.new("ShaderNodeBump"); b2.inputs["Strength"].default_value = 0.7; b2.inputs["Distance"].default_value = 0.0022
    nt.links.new(ra.outputs[0], b2.inputs["Height"]); nt.links.new(b2.outputs[0], bp.inputs["Normal"])
    nt.links.new(src, bp.inputs["Height"]); nt.links.new(bp.outputs[0], b.inputs["Normal"])
    b.inputs["Roughness"].default_value = 0.24 if rot else 0.42
    for q in ("Alpha",):
        for l in list(b.inputs[q].links): nt.links.remove(l)
        b.inputs[q].default_value = 1
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True)
    for x in [sleeve(P, seed, SHROUD if rot else CLOTH)] + nails(o, P, ahead, BARE if rot else ()): x.select_set(True)
    bpy.context.view_layer.objects.active = o
    bpy.ops.object.join()
    for x in (base, rig): bpy.data.objects.remove(x, do_unlink=True)
    return o


BARE = ("Index", "Ring")


def decay(me, P, ahead):
    """Holes with flesh in them, and two fingers worn down to what is inside."""
    rot = me.color_attributes.new("rot", "FLOAT_COLOR", "POINT")
    st = lambda x, a, b: (lambda t: t * t * (3 - 2 * t))(min(1, max(0, (x - a) / (b - a))))
    nor = [v.normal.copy() for v in me.vertices]
    for v in me.vertices:
        c, bone_ = v.co.copy(), 0.0
        for n in BARE:
            a, m, e = P[f"LeftHand{n}2"], P[f"LeftHand{n}3"], P[f"LeftHand{n}4"]
            for p, q, k0 in ((a, m, 0), (m, e, 1)):
                d = q - p; t = (c - p).dot(d) / d.length_squared
                if -0.05 < t < (1.6 if k0 else 1.0):
                    axis = p + d * t
                    if (c - axis).length < 0.0125:
                        k = 1.0 if k0 else st(t + 0.12 * noise.noise(c * 160), 0.25, 0.60)
                        # A shaft, thick at its ends.
                        thick = 0.40 + 0.24 * (abs(2 * min(max(t, 0), 1) - 1) ** 3)
                        v.co = axis + (c - axis) * (1 - k + k * thick); bone_ = max(bone_, k)
        h = noise.noise(c * 42 + Vector((3, 1, 7))) + 0.35 * noise.noise(c * 120)
        hole = st(h, 0.26, 0.40) * (1 - bone_)
        edge = st(h, 0.12, 0.26) * (1 - hole) * (1 - bone_)
        # The skin has swollen, stands up round each hole, and has gone from the middle of it.
        v.co += nor[v.index] * (0.0011 * edge - 0.0034 * hole + 0.0009 * noise.noise(c * 300) * (1 - bone_))
        v.co.z = max(v.co.z, 0.0)
        rot.data[v.index].color = (hole, bone_, 0, 1)
    me.update()


def nails(o, P, ahead, without=()):
    """Grown long, yellow and split, and black where they leave the finger."""
    out = []
    co = [v.co for v in o.data.vertices]
    for n in ("Thumb", "Index", "Middle", "Ring", "Pinky"):
        if n in without: continue
        a, b = P[f"LeftHand{n}3"], P.get(f"LeftHand{n}4")
        d = (b - a).normalized()
        near = [c for c in co if (c - a).length < 0.055 and (c - a).dot(d) > 0 and ((c - a) - d * (c - a).dot(d)).length < 0.013]
        tip = max(near, key=lambda c: (c - a).dot(d)); reach = (tip - a).dot(d)
        side = d.cross(Vector((0, 0, 1))).normalized(); up = side.cross(d).normalized()
        wide = 0.0062 if n != "Pinky" else 0.0048
        root = a + d * (reach - 0.0145)
        # Laid on the finger: its own top there.
        root += up * max((c - root).dot(up) for c in near if abs((c - root).dot(d)) < 0.005)
        long, vs, fs, M, N = 0.027 + 0.006 * noise.noise(Vector((a.x * 90, a.y * 90, 1))), [], [], 9, 7
        for i in range(M):
            t = i / (M - 1); w = wide * (1 - 0.15 * t - 0.80 * t ** 4)
            c = root + d * long * t - up * 0.010 * t * t
            for k in range(N):
                u = k / (N - 1) * 2 - 1
                q = c + side * w * u + up * (0.0012 - 0.0034 * u * u)
                q.z = max(q.z, 0.0008)
                vs.append(q)
        fs = [(i * N + k, i * N + k + 1, (i + 1) * N + k + 1, (i + 1) * N + k) for i in range(M - 1) for k in range(N - 1)]
        me = bpy.data.meshes.new("nail"); me.from_pydata([tuple(v) for v in vs], [], fs); me.materials.append(HORN); me.uv_layers.new(name="UVMap")
        x = bpy.data.objects.new("nail", me); bpy.context.collection.objects.link(x)
        m = x.modifiers.new("t", "SOLIDIFY"); m.thickness = 0.0009; m.offset = 0
        bpy.context.view_layer.objects.active = x; bpy.ops.object.modifier_apply(modifier="t")
        for p in me.polygons: p.use_smooth = True
        out.append(x)
    bpy.context.view_layer.objects.active = o
    return out


def horn():
    m = bpy.data.materials.new("horn"); m.use_fake_user = True; m.use_nodes = True; nt = m.node_tree
    b = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"); b.inputs["Roughness"].default_value = 0.25
    no, ra = nt.nodes.new("ShaderNodeTexNoise"), nt.nodes.new("ShaderNodeValToRGB"); no.inputs["Scale"].default_value = 160
    ra.color_ramp.elements[0].color = (0.035, 0.022, 0.012, 1); ra.color_ramp.elements[0].position = 0.35; ra.color_ramp.elements[1].color = (0.32, 0.23, 0.11, 1); ra.color_ramp.elements[1].position = 0.7
    nt.links.new(no.outputs[0], ra.inputs[0]); nt.links.new(ra.outputs[0], b.inputs["Base Color"])
    return m


def cloth(dark=(0.006, 0.006, 0.008), light=(0.075, 0.068, 0.066)):
    m = bpy.data.materials.new("cloth"); m.use_fake_user = True; m.use_nodes = True; nt = m.node_tree
    b = next(n for n in nt.nodes if n.type == "BSDF_PRINCIPLED"); b.inputs["Roughness"].default_value = 0.95
    no, ra = nt.nodes.new("ShaderNodeTexNoise"), nt.nodes.new("ShaderNodeValToRGB"); no.inputs["Scale"].default_value = 130; no.inputs["Detail"].default_value = 10
    ra.color_ramp.elements[0].color = (*dark, 1); ra.color_ramp.elements[1].color = (*light, 1); ra.color_ramp.elements[0].position = 0.20; ra.color_ramp.elements[1].position = 0.85
    nt.links.new(no.outputs[0], ra.inputs[0]); nt.links.new(ra.outputs[0], b.inputs["Base Color"])
    return m


def sleeve(P, seed, stuff):
    """A black sleeve, worn through at the hem, from half way down the forearm to where a shoulder would be."""
    s, e, w = P["LeftArm"], P["LeftForeArm"], P["LeftHand"]
    top = s + (s - e).normalized() * 0.10 + G(0.05, 0.02, 0.05)
    knots = [w.lerp(e, 0.34), w.lerp(e, 0.62), w.lerp(e, 0.90), e.lerp(s, 0.18), e.lerp(s, 0.55), s, top]
    path = []
    for i in range(len(knots) - 1):
        a, b, c, d = knots[max(i - 1, 0)], knots[i], knots[i + 1], knots[min(i + 2, len(knots) - 1)]
        for t in np.linspace(0, 1, 9)[:-1]:
            path.append(0.5 * ((2 * b) + (c - a) * t + (2 * a - 5 * b + 4 * c - d) * t * t + (3 * b - a - 3 * c + d) * t ** 3))
    path.append(knots[-1])
    N, n, vs, fs = 56, len(path), [], []
    for i, p in enumerate(path):
        d = (path[min(i + 1, n - 1)] - path[max(i - 1, 0)]).normalized()
        x = d.cross(Vector((0, 0, 1))).normalized(); y = x.cross(d).normalized(); t = i / (n - 1)
        for k in range(N):
            a = math.tau * k / N; q = Vector((math.cos(a), math.sin(a), t * 4 + seed))
            r = 0.056 + 0.012 * t + 0.010 * noise.noise(q * 1.3) + 0.007 * noise.noise(q * 4.1) + 0.004 * math.sin(a * 7 + 9 * t + seed)
            # It hangs: more of it below the arm than above, and most at the hem.
            sag = max(0, -math.sin(a)) * (0.030 * (1 - t) ** 2 + 0.010)
            v = p + x * r * math.cos(a) + y * r * math.sin(a) * 0.92 - Vector((0, 0, sag))
            if i == 0: v -= d * (0.020 + 0.035 * noise.noise(Vector((math.cos(a) * 3, math.sin(a) * 3, seed))) + (0.028 if noise.noise(Vector((k * 0.9, seed, 0))) > 0.22 else 0))
            if t > 0.72:
                # Torn off at the shoulder: it narrows, and hangs on in long shreds. There is nobody in it.
                u = (t - 0.72) / 0.28
                long = 0.5 + 0.9 * noise.noise(Vector((math.cos(a) * 2.6, math.sin(a) * 2.6, seed + 4))) + 0.55 * noise.noise(Vector((k * 0.8, seed + 9, 0)))
                v = p + (v - p) * (1 - 0.45 * u * u) + d * 0.20 * u ** 3 * max(long, -0.45) + Vector((0, 0, 0.012 * u * noise.noise(q * 6)))
            v.z = max(v.z, 0.002)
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


CLOTH, HORN = cloth(), horn()
# What the other one was buried in: linen, once.
SHROUD = cloth((0.018, 0.020, 0.010), (0.23, 0.215, 0.14))
right = arm("right", "old_caucasian_female", 0.0, (0.55, 0.50, 0.62, 0.80), 1.0, 1.7)
left = arm("left", "old_caucasian_male", 1.0, (0.85, 0.70, 0.60, 0.42), 1.25, 5.2, rot=True)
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
w = bpy.data.worlds.new("w"); w.use_nodes = True; s.world = w
bg = next(q for q in w.node_tree.nodes if q.type == "BACKGROUND"); bg.inputs[0].default_value = (0.35, 0.5, 0.8, 1); bg.inputs[1].default_value = 0.10
s.render.engine = "CYCLES"; s.view_settings.view_transform = "Standard"
p = bpy.context.preferences.addons["cycles"].preferences; p.compute_device_type = "OPTIX"; p.get_devices()
for d in p.devices: d.use = d.type == "OPTIX"
s.cycles.device = "GPU"; s.cycles.samples = 128; s.cycles.use_denoising = True
img = bpy.data.images.new("baked", 2048, 2048)
for m in {m for o in (right, left) for m in o.data.materials}:
    t = m.node_tree.nodes.new("ShaderNodeTexImage"); t.image = img; m.node_tree.nodes.active = t


def lamp(at, e, c, size):
    d = bpy.data.lights.new("lamp", "POINT"); d.energy, d.color, d.shadow_soft_size = e, c, size
    l = bpy.data.objects.new("lamp", d); l.location = at; bpy.context.collection.objects.link(l); return l


for o, other, k, first in ((right, left, 1, True), (left, right, -1, False)):
    other.hide_render = True
    # Six candles stand beyond the hands, toward the middle of the table.
    ls = [lamp(G(-0.10 * k, 0.16, -0.30), 1.5, (1, 0.60, 0.30), 0.03), lamp(G(-0.40 * k, 0.16, -0.34), 1.5, (1, 0.56, 0.26), 0.04), lamp(G(0.5 * k, 0.9, 0.5), 1.0, (0.45, 0.6, 1), 0.2)]
    bpy.ops.object.select_all(action="DESELECT"); o.select_set(True); bpy.context.view_layer.objects.active = o
    bpy.ops.object.bake(type="COMBINED", margin=6, use_clear=first)
    for l in ls: bpy.data.objects.remove(l)
    other.hide_render = False
a = np.empty(2048 * 2048 * 4, np.float32); img.pixels.foreach_get(a); a = a.reshape(-1, 4)
a[:, :3] = 1 - (1 - np.clip(a[:, :3], 0, 1)) ** 1.25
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
for k, (at, to, lens) in enumerate(((G(0, .46, .48), G(0, 0, -.05), 18), (G(0, .46, .48), G(.36, .05, .15), 26), (G(0, .46, .48), G(-.36, .05, .15), 26), (G(-.08, .2, -.25), G(-.33, .03, .05), 45))):
    c.location = at; c.data.lens = lens; c.rotation_euler = (to - at).to_track_quat("-Z", "Y").to_euler()
    s.render.filepath = str(ROOT / f"shots/sit_{k}.png"); bpy.ops.render.render(write_still=True)
