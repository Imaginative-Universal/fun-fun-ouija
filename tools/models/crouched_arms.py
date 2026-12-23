"""Moves the arms of what crouched.py made, slowly and by turns (Blender 5.1, background).

    "C:/Program Files/Blender Foundation/Blender 5.1/blender.exe" -b media/models/crouched.blend -P tools/models/crouched_arms.py [-- --look]

Writes assets/props/crouched.glb: "body" (skinned, its foot at the origin), "head" (its origin at the neck) and one clip, "arms",
36 s, which ends where it begins. shots/crouched_arms.png shows it at eight times; --look makes only that.
Every joint's place is the one that the model's own text gives (3D Builds, body.part), so nothing is guessed from the mesh.
"""
import math
import sys
from pathlib import Path

import bpy
import numpy as np
from mathutils import Matrix, Quaternion, Vector

ROOT = Path(__file__).resolve().parents[2]
FPS, LONG = 15, 36
body, head = bpy.data.objects["body"], bpy.data.objects["head"]
S = bpy.context.scene
V = lambda *a: Vector(a)
MX = Matrix.Diagonal((-1, 1, 1))


def rot(x, y, z): return Matrix.Rotation(math.radians(z), 3, "Z") @ Matrix.Rotation(math.radians(y), 3, "Y") @ Matrix.Rotation(math.radians(x), 3, "X")


# name: shoulder, elbow, wrist, the hand's place and turn, its thumb's side, how far the fingers curl, where the arm leaves the trunk (mm along it), mirrored
ARMS = {}
for k, sh, el, wr, at, tn, th, cu, ramp, sides in (
        ("a", (172, 26, 1002), (172, -196, 617), (112, -354, 58), (112, -356, 48), (2, 0, 12), -1, 0.1, (5, 100), "LR"),
        ("b", (118, 84, 930), (500, 40, 664), (594, -134, 62), (595, -138, 50), (1, 0, 24), -1, 0.15, (45, 150), "LR"),
        ("c", (84, 140, 960), (390, 208, 1324), (430, -192, 1031), (430, -196, 1022), (72, 0, 10), 1, 0.5, (60, 175), "L"),
        ("c", (-84, 140, 960), (-424, 167, 1234), (-691, -100, 1374), (-692, -104, 1376), (-28, 62, -14), 1, 0.05, (60, 175), "r"),
        ("d", (94, 0, 852), (120, -225, 736), (89, -246, 965), (88, -243, 968), (-62, 0, 196), 1, 0.45, (55, 140), "LR")):
    for side in sides:
        m = MX if side == "R" else Matrix.Identity(3)
        R = rot(*tn)
        put = lambda q: m @ (R @ V(*q) + V(*at)) / 1000
        f = []
        for x, s in ((-31, 0.86), (-11, 1.08), (10, 1.12), (30, 0.98)):
            f.append([put(q) for q in ((x, -70, 6), (x * 1.3, -70 - 62 * s, 19 - cu * 10), (x * 1.48, -70 - 110 * s, -4 - cu * 42), (x * 1.52, -70 - 146 * s, -30 - cu * 84))])
        ax = m @ (R @ V(1, 0, 0))
        ARMS[k + side.upper()] = dict(S=m @ V(*sh) / 1000, E=m @ V(*el) / 1000, W=m @ V(*wr) / 1000, f=f, ramp=(ramp[0] / 1000, ramp[1] / 1000),
                                      palm=put((0, -62, 6)), thumb=[put(q) for q in ((th * 24, -18, 0), (th * 52, -48, -2), (th * 66, -82, -6 - cu * 8), (th * 70, -112, -20 - cu * 14))],
                                      ax=-ax if side == "R" else ax)

# ---- weights
P = np.array([v.co for v in body.data.vertices])


def seg(a, b):
    a, b = np.array(a), np.array(b)
    t = np.clip(((P - a) @ (b - a)) / ((b - a) @ (b - a)), 0, 1)
    return np.linalg.norm(P - a - t[:, None] * (b - a), axis=1)


def line(q): return np.min([seg(a, b) for a, b in zip(q, q[1:])], axis=0)
def smooth(x): x = np.clip(x, 0, 1); return x * x * (3 - 2 * x)
def past(at, d, lo, hi): return smooth((((P - np.array(at)) @ np.array(d.normalized())) - lo) / (hi - lo))


still = [seg((0, .12, .34), (0, .118, .64)) - .09, seg((0, .1, .7), (0, .05, .985)) - .11, seg((0, .04, 1.03), (0, -.09, 1.2)) - .045]
for x in (-1, 1):
    still += [line([(x * .092, .1, .35), (x * .322, -.118, .69)]) - .05, line([(x * .326, -.122, .69), (x * .338, -.04, .48), (x * .318, .048, .095), (x * .344, -.1, .024), (x * .35, -.17, .01)]) - .045]
still = np.min(still, axis=0)
near = {k: np.min([seg(a["S"], a["E"]) - .034, seg(a["E"], a["W"]) - .027, seg(a["W"], a["palm"]) - .040, line(a["thumb"]) - .012] + [line(f) - .010 for f in a["f"]], axis=0) for k, a in ARMS.items()}
keys = list(ARMS)
stack = np.array([near[k] for k in keys])
who, dist = stack.argmin(0), stack.min(0)
mine = (dist < .015) | (dist < still)
bones = ["root"] + [f"{k}_{p}" for k in keys for p in ("up", "fore", "hand", "f0", "f1", "f2", "f3")]
W = np.zeros((len(P), len(bones)))
for i, k in enumerate(keys):
    a = ARMS[k]
    u, f, h = (a["E"] - a["S"]).normalized(), (a["W"] - a["E"]).normalized(), (a["palm"] - a["W"]).normalized()
    fore = past(a["E"], u + f, -.035, .035)
    hand = past(a["W"], f + h, -.022, .022) * fore
    arm = np.maximum(past(a["S"], u, *a["ramp"]), fore)
    d = np.array([line(q) - .010 for q in a["f"]] + [np.minimum(seg(a["W"], a["palm"]) - .040, line(a["thumb"]) - .012)])
    pick = d[:4].argmin(0)
    fw = np.array([past(q[0], q[1] - q[0], -.012, .016) for q in a["f"]])[pick, np.arange(len(P))] * (d[:4].min(0) < line(a["thumb"]) - .012) * hand
    on = mine & (who == i)
    b = 1 + 7 * i
    for j, w in ((0, 1 - arm), (b, arm - fore), (b + 1, fore - hand), (b + 2, hand - fw)):
        W[on, j] = np.maximum(w[on], 0)
    W[on, (b + 3 + pick)[on]] += fw[on]
W[~mine, 0] = 1
E = np.array([e.vertices for e in body.data.edges])
for _ in range(4):
    acc, n = W.copy(), np.ones(len(P))
    np.add.at(acc, E[:, 0], W[E[:, 1]]); np.add.at(acc, E[:, 1], W[E[:, 0]])
    np.add.at(n, E[:, 0], 1); np.add.at(n, E[:, 1], 1)
    W = acc / n[:, None]
low = np.sort(W, axis=1)[:, -4][:, None]
W[W < np.maximum(low, .01)] = 0
W /= W.sum(1, keepdims=True)
print("weighted: %d of %d vertices move" % ((W[:, 0] < .99).sum(), len(P)))

# ---- bones
arm = bpy.data.objects.new("rig", bpy.data.armatures.new("rig"))
S.collection.objects.link(arm)
bpy.context.view_layer.objects.active = arm
bpy.ops.object.mode_set(mode="EDIT")


def bone(n, a, b, parent=None):
    e = arm.data.edit_bones.new(n)
    e.head, e.tail = a, b
    if parent:
        e.parent = arm.data.edit_bones[parent]


bone("root", (0, .1, .35), (0, .1, .6))
for k, a in ARMS.items():
    bone(k + "_up", a["S"], a["E"], "root"); bone(k + "_fore", a["E"], a["W"], k + "_up"); bone(k + "_hand", a["W"], a["palm"], k + "_fore")
    for i, q in enumerate(a["f"]):
        bone(f"{k}_f{i}", q[0], q[2], k + "_hand")
bpy.ops.object.mode_set(mode="OBJECT")
REST = {b.name: b.matrix_local.copy() for b in arm.data.bones}
for j, n in enumerate(bones):
    g = body.vertex_groups.new(name=n)
    for v in np.nonzero(W[:, j])[0]:
        g.add([int(v)], float(W[v, j]), "REPLACE")
body.parent = arm
body.modifiers.new("rig", "ARMATURE").object = arm

# ---- the motion


def s1(x): x = min(max(x, 0), 1); return x * x * x * (x * (6 * x - 15) + 10)


# When each arm goes, when it comes back, how long it takes, how far (m), and how high it is lifted on the way.
GO = {"aL": (0.8, 18.6, 5.0, (.03, .09, 0), .10), "bR": (5.0, 22.8, 5.0, (-.05, -.07, 0), .12), "cL": (8.6, 25.6, 5.6, (-.12, -.17, .04), 0), "aR": (12.4, 28.4, 4.8, (.02, .11, 0), .09),
      "dR": (15.4, 33.0, 2.8, (-.03, -.06, -.06), 0), "cR": (16.8, 30.0, 5.8, (.22, -.26, -.10), 0), "bL": (10.4, 24.4, 5.0, (.04, -.08, 0), .13), "dL": (3.4, 20.6, 3.4, (.03, -.05, -.05), 0)}
TAU = 2 * math.pi


def state(k, t):
    """How far it has gone 0..1, and how high it is held 0..1."""
    a, b, d, _, _ = GO[k]
    g = lambda t0: ((t - t0) / d)
    up = max(s1(u / .32) * (1 - s1((u - .66) / .34)) if 0 < u < 1 else 0 for u in (g(a), g(b)))
    return s1((g(a) - .22) / .56) - s1((g(b) - .22) / .56), up


def frame(d, n):
    x = d.normalized(); z = n.normalized(); y = z.cross(x).normalized()
    return Matrix((x, y, x.cross(y))).transposed()


def about(p, r): return Matrix.Translation(p) @ r.to_4x4() @ Matrix.Translation(-p)


def pose(t):
    D = {"root": Matrix.Identity(4)}
    w = TAU * t / LONG
    for n, (k, a) in enumerate(ARMS.items()):
        far, up = state(k, t)
        d, high = V(*GO[k][3]), GO[k][4]
        to = a["W"] + d * far + V(0, -.02, high) * (up if high else 0)
        if k[0] == "c":
            to += V(.012 * math.sin(3 * w + n), .010 * math.sin(4 * w), .014 * math.sin(2 * w + n))
        S0, l1, l2 = a["S"], (a["E"] - a["S"]).length, (a["W"] - a["E"]).length
        v = to - S0
        L = min(v.length, (l1 + l2) * .9985); v.normalize(); to = S0 + v * L
        x = (l1 * l1 - l2 * l2 + L * L) / (2 * L)
        pole = a["E"] - S0; pole = (pole - v * pole.dot(v)).normalized()
        el = S0 + v * x + pole * math.sqrt(max(l1 * l1 - x * x, 0))
        n0, n1 = (a["E"] - S0).cross(a["W"] - a["E"]), (el - S0).cross(to - el)
        r1 = frame(el - S0, n1) @ frame(a["E"] - S0, n0).transposed()
        r2 = frame(to - el, n1) @ frame(a["W"] - a["E"], n0).transposed()
        D[k + "_up"] = Matrix.Translation(S0) @ r1.to_4x4() @ Matrix.Translation(-S0)
        D[k + "_fore"] = Matrix.Translation(el) @ r2.to_4x4() @ Matrix.Translation(-a["E"])
        droop = {"a": .50 * up * up, "b": .55 * up * up, "c": .30 * far + .10 * math.sin(3 * w + 2 * n), "d": .06 * math.sin(4 * w + n)}[k[0]]
        turn = Matrix.Rotation(droop, 3, a["ax"])
        if k[0] == "c":
            turn = turn @ Matrix.Rotation(.35 * far + .12 * math.sin(2 * w + n), 3, (a["palm"] - a["W"]).normalized())
        D[k + "_hand"] = Matrix.Translation(to) @ turn.to_4x4() @ Matrix.Translation(-a["W"])
        for i, q in enumerate(a["f"]):
            # The fingers leave the floor together, and come down one after the other, the smallest last.
            late = state(k, t - .20 * i)[1]
            if k[0] in "ab":
                c = .06 * up * up + .26 * late * late
                tap = (t - GO[k][0] - GO[k][2] - 1.2 - .22 * i) / .5
                c -= .16 * math.sin(math.pi * tap) ** 2 if 0 < tap < 1 else 0
            else:
                c = (.17 if k[0] == "c" else .13) * math.sin((6 if k[0] == "c" else 8) * w - .75 * i + n) - (.25 * far if k == "cL" else 0)
            D[f"{k}_f{i}"] = D[k + "_hand"] @ about(q[0], Matrix.Rotation(c, 3, a["ax"]))
    return D


S.render.fps, S.frame_start, S.frame_end = FPS, 0, LONG * FPS
up = {b.name: (b.parent.name if b.parent else None) for b in arm.data.bones}
last = {}
for fr in range(LONG * FPS + 1):
    D = pose((fr / FPS) % LONG)
    for n, p in up.items():
        if not p:
            continue
        here = (D[p] @ REST[p]).inverted() @ (D[n] @ REST[n])
        q = ((REST[p].inverted() @ REST[n]).inverted() @ here).to_quaternion()
        if n in last and last[n].dot(q) < 0:
            q.negate()
        last[n] = q
        b = arm.pose.bones[n]
        b.rotation_mode, b.rotation_quaternion = "QUATERNION", q
        b.keyframe_insert("rotation_quaternion", frame=fr)
arm.animation_data.action.name = "arms"

# ---- a look at it, and how far the skin is pulled
rest = np.array([v.co for v in body.data.vertices])
long0 = np.linalg.norm(rest[E[:, 0]] - rest[E[:, 1]], axis=1)
worst = 0
shots = []
S.render.resolution_x, S.render.resolution_y, S.cycles.samples = 480, 500, 4
S.camera.location = (-.9, -2.7, 1.15)
S.camera.rotation_euler = (V(0, 0, .74) - S.camera.location).to_track_quat("-Z", "Y").to_euler()
S.camera.data.lens = 45
from_exp = S.view_settings.exposure
S.view_settings.exposure = 1.0
for i, t in enumerate((0, 3, 7.5, 11.5, 15, 20, 26, 33)):
    S.frame_set(int(t * FPS))
    ev = body.evaluated_get(bpy.context.evaluated_depsgraph_get())
    q = np.array([v.co for v in ev.data.vertices])
    st = np.linalg.norm(q[E[:, 0]] - q[E[:, 1]], axis=1) / np.maximum(long0, 1e-4)
    print("t %.1f: stretched over 2x %d edges, lowest %.3f" % (t, ((st > 2) & (long0 > .002)).sum(), q[:, 2].min()))
    head.matrix_basis = Matrix.Translation(head.location) @ Quaternion((0, -.67, .74), (0, 0, .75, .75, .75, 1.5, 1.5, 1.5)[i]).to_matrix().to_4x4()
    S.render.filepath = str(ROOT / f"shots/_arms{i}.png")
    bpy.ops.render.render(write_still=True)
    im = bpy.data.images.load(S.render.filepath)
    shots.append(np.array(im.pixels[:]).reshape(500, 480, 4))
sheet = np.concatenate([np.concatenate(shots[4:], 1), np.concatenate(shots[:4], 1)], 0)
im = bpy.data.images.new("sheet", 1920, 1000)
im.pixels = sheet.ravel().tolist()
im.filepath_raw, im.file_format = str(ROOT / "shots/crouched_arms.png"), "PNG"
im.save()
for i in range(8):
    (ROOT / f"shots/_arms{i}.png").unlink()
head.rotation_euler = (0, 0, 0)
if "--look" not in sys.argv:
    S.frame_set(0)
    bpy.ops.object.select_all(action="DESELECT")
    for o in (arm, body, head):
        o.select_set(True)
    bpy.ops.export_scene.gltf(filepath=str(ROOT / "app/src/main/assets/props/crouched.glb"), export_format="GLB", use_selection=True, export_yup=True,
                              export_materials="NONE", export_animations=True, export_skins=True, export_force_sampling=True, export_optimize_animation_size=True)
    print("exported crouched, %d bones" % len(up))
