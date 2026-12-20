"""Graphs from Arcana Lab (D:/Source/Repos/arcana-lab/tools/shaders/magic.py, 19 Dec 2026), unchanged but for Mote, which
is its Soft drawn see-through instead of additive, so that it also shows over a lit room. They sample the baked noise
(make_noise.py). Worn by dynamic meshes, they read the vertex colour (rgb the tint, a the strength) and uv1.

  Flow      energy along a ribbon. uv0: u metres along, v 0..1 across; uv1: x a seed, y how eaten away (0 whole, 1 gone)
  Puff      a billboard of smoke with lit veins. uv0 0..1; uv1: x a seed, y age 0..1 (it thins and breaks up)
  Mote      a small soft light: many foxfires in one mesh
  Dissolve  a mask texture that burns in (Amount 0..1) with a hot edge; Sweep 1 makes it run along u instead
  Phosphor  a dead broadcast: dots, scan lines, tears. uv0 in metres, uv1 0..1 over it
  FlowAdd, Spark  Flow and Mote as light added to what is behind: for the dark basement only, over a lit room they vanish
  Wheel     sparks flung off a spinning ring (BakeMesh.wheel); here its colours are parameters
  PuffAdd   Puff as added light: fire and lit smoke, in the dark only
  Spirit    a body of light or dark on any mesh with normals: a rim, light streaming up through it, a wobble, a melting
  Rim       flames licking out of an edge (Fx.rimBand). uv0: u round the edge, v 0 at the edge to 1 outside
  Wraith    pale wind streaming over a mesh, in world position
"""
import os

from graph import Graph

NOISE = None  # set by make_shaders.main(): the noise texture's absolute path
SPARKS = None  # the same for the Wheel's streaks (make_sparks.py)


def v2(g, x, y): return g.node("ND_combine2_vector2", "vector2", {"in1": ("float", x), "in2": ("float", y)})
def v3c(g, k): return g.node("ND_combine3_color3", "color3", {"in1": ("float", k), "in2": ("float", k), "in3": ("float", k)})
def noise(g, x, y): return g.sep3(g.image3(g.p("Noise"), v2(g, x, y)))      # (cloud, veins, cells)
def mixc(g, a, b, k): return g.node("ND_mix_color3", "color3", {"fg": ("color3", b), "bg": ("color3", a), "mix": ("float", k)})
def lerp(g, a, b, k): return g.add(g.mul(a, g.sub(1.0, k)), g.mul(b, k)) if not isinstance(a, float) else g.add(a, g.mul(k, g.sub(b, a)))


def vertex_colour(g):
    c = g.node("ND_geomcolor_color4", "color4", {})
    rgb = g.node("ND_convert_color4_color3", "color3", {"in": ("color4", c)})
    s = g.node("ND_separate4_color4", "color4", {"in": ("color4", c)}, outputs={"outr": "float", "outg": "float", "outb": "float", "outa": "float"})
    return rgb, s.o("outa")


def clock(g):
    """Time wrapped to 0..1000 s, so scrolled texture coordinates stay precise. Scroll speeds must be multiples of 0.001."""
    t = g.node("ND_time_float", "float", {})
    return g.sub(t, g.mul(g.floor(g.mul(t, 0.001)), 1000.0))


def finish(g, color, opacity, add=False, culling="NONE"):
    if add:
        color = g.color_scale(color, g.clamp(opacity, 0.0, 4.0))
        opacity = 1.0
    else:
        opacity = g.clamp(opacity)
    g.node("ND__unlit_surfaceshader", "surfaceshader", {"color": ("color3", color), "opacity": ("float", opacity)}, name="Surface")
    g.blending, g.depth_write, g.culling = ("ADD" if add else "TRANSPARENT"), 0, culling
    return g


def base(name, **p):
    d = {"Gain": ("float", 1.0), "Noise": ("filename", NOISE)}
    d.update({k: (("color3", v) if isinstance(v, tuple) else ("float", v)) for k, v in p.items()})
    return Graph(name, d)


def flow(add):
    g = base("FlowAdd" if add else "Flow", Speed=0.6, Scale=3.0, Warp=0.5, Core=1.0, Ink=0.0)
    rgb, a = vertex_colour(g)
    u, v = g.uv(0); seed, eaten = g.uv(1)
    t = clock(g)
    run = g.sub(g.mul(u, g.p("Scale")), g.mul(t, g.p("Speed")))
    n1, _, _ = noise(g, g.add(g.mul(run, 0.31), seed), g.add(g.mul(v, 0.18), g.mul(seed, 3.7)))
    n2, vein, _ = noise(g, g.add(g.mul(run, 0.83), g.mul(n1, 0.35)), g.add(g.add(g.mul(v, 0.42), g.mul(seed, 1.9)), g.mul(n1, 0.2)))
    c = g.add(v, g.mul(g.sub(n1, 0.5), g.p("Warp")))          # the stream wanders across its ribbon
    a0 = g.clamp(g.sub(1.0, g.absf(g.sub(g.mul(v, 2.0), 1.0))))   # 0 at the ribbon's edge: nothing is ever cut off square
    m = g.clamp(g.sub(1.0, g.absf(g.sub(g.mul(c, 2.0), 1.0))))
    edge = g.smoothstep(a0, 0.0, 0.35)
    body = g.mul(g.mul(m, m), g.add(0.25, g.mul(n2, 1.1)))
    body = g.add(body, g.mul(g.mul(vein, m), 0.9))
    keep = g.smoothstep(g.sub(g.add(n2, g.mul(m, 0.35)), g.mul(eaten, 1.4)), 0.0, 0.22)   # ragged as it is eaten away
    core = g.mul(g.mul(g.smoothstep(m, 0.78, 0.97), g.smoothstep(n2, 0.1, 0.6)), g.p("Core"))
    # A dark strand winding round the stream, for the inky magics.
    strand = g.add(0.5, g.mul(g.sin(g.add(g.mul(run, 5.0), g.mul(seed, 20.0))), 0.27))
    ink = g.mul(g.sub(1.0, g.smoothstep(g.absf(g.sub(v, strand)), 0.015, g.add(0.05, g.mul(n1, 0.09)))), g.p("Ink"))
    k = g.mul(g.mul(g.mul(edge, keep), a), g.p("Gain"))
    if add:
        col = g.color_add(g.color_scale(rgb, g.mul(body, 1.5)), v3c(g, core))
        return finish(g, g.color_scale(col, g.sub(1.0, ink)), k, True)
    col = g.color_scale(mixc(g, rgb, (1.0, 1.0, 1.0), g.clamp(core)), g.sub(1.0, ink))
    return finish(g, col, g.mul(g.maxf(g.add(g.mul(body, 1.3), core), g.mul(ink, 0.9)), k))


def puff(add):
    g = base("PuffAdd" if add else "Puff", Vein=(1.0, 0.25, 0.1), VeinGain=0.0, Drift=0.05, Scale=0.45)
    rgb, a = vertex_colour(g)
    u, v = g.uv(0); seed, age = g.uv(1)
    t = clock(g)
    x = g.sub(g.mul(u, 2.0), 1.0); y = g.sub(g.mul(v, 2.0), 1.0)
    d = g.sqrt(g.add(g.mul(x, x), g.mul(y, y)))
    s = g.p("Scale"); dr = g.mul(t, g.p("Drift"))
    n1, _, _ = noise(g, g.add(g.mul(u, s), seed), g.sub(g.add(g.mul(v, s), g.mul(seed, 5.3)), dr))
    n2, vein, _ = noise(g, g.add(g.add(g.mul(u, g.mul(s, 1.7)), g.mul(n1, 0.28)), g.mul(seed, 2.1)),
                        g.add(g.add(g.mul(v, g.mul(s, 1.7)), g.mul(n1, 0.28)), dr))
    r = g.add(d, g.mul(g.sub(n1, 0.5), 0.7))                  # a lumpy edge, not a disc
    soft = g.sub(1.0, g.smoothstep(r, 0.1, 0.95))
    soft = g.mul(soft, g.sub(1.0, g.smoothstep(d, 0.7, 1.0)))
    dens = g.mul(soft, g.smoothstep(g.sub(n2, g.mul(age, 0.9)), 0.0, 0.7))
    lit = g.mul(g.mul(g.mul(vein, vein), soft), g.p("VeinGain"))
    k = g.mul(a, g.p("Gain"))
    shade = g.add(0.45, g.mul(n2, 0.8))
    if add:
        return finish(g, g.color_add(g.color_scale(rgb, g.mul(dens, shade)), g.color_scale(g.p("Vein"), lit)), k, True)
    li = g.clamp(lit)
    return finish(g, mixc(g, g.color_scale(rgb, shade), g.p("Vein"), li), g.mul(g.maxf(dens, li), k))


def dissolve():
    g = base("Dissolve", Color=(1.0, 0.16, 0.01), Hot=(1.0, 0.72, 0.28), Amount=1.0, Sweep=0.0, Flicker=0.25, Tile=1.0)
    g.params["Mask"] = ("filename", os.path.join(os.path.dirname(NOISE), "mask_default.png").replace("\\", "/"))
    u, v = g.uv(0)
    t = clock(g)
    m, _, _ = g.sep3(g.image3(g.p("Mask"), v2(g, g.mul(u, g.p("Tile")), v)))
    n, _, _ = noise(g, g.mul(u, 0.9), g.mul(v, 0.9))
    sw = g.p("Sweep")
    order = g.add(g.mul(n, g.sub(1.0, g.mul(sw, 0.88))), g.mul(g.mul(u, sw), 0.88))      # when each spot lights, 0..1
    d = g.sub(g.mul(g.p("Amount"), 1.25), order)
    on = g.smoothstep(d, 0.0, 0.05)
    edge = g.mul(on, g.sub(1.0, g.smoothstep(d, 0.05, 0.25)))
    fl, _, _ = noise(g, g.add(g.mul(u, 0.5), g.mul(t, 0.07)), g.sub(g.mul(v, 0.5), g.mul(t, 0.23)))
    flick = g.sub(1.0, g.mul(fl, g.p("Flicker")))
    heart = g.smoothstep(m, 0.6, 1.0)                          # the stroke's middle burns whiter than its blurred edge
    col = mixc(g, g.p("Color"), g.p("Hot"), g.clamp(g.add(g.mul(heart, 0.55), edge)))
    return finish(g, col, g.mul(g.mul(g.mul(m, on), g.add(flick, edge)), g.p("Gain")))


def soft(add=False):
    """Light with soft edges for Motes and DynLines rods: the vertex colour, brightest in the middle of its quad, gone at the rim."""
    g = base("Spark" if add else "Mote", Core=0.6)
    rgb, a = vertex_colour(g)
    u, v = g.uv(0)
    x = g.sub(g.mul(u, 2.0), 1.0); y = g.sub(g.mul(v, 2.0), 1.0)
    xx, yy = g.mul(x, x), g.mul(y, y)
    # Motes are round: the product of the two reads as a soft square. Spark also draws long rods, which need the product.
    f = g.mul(g.clamp(g.sub(1.0, xx)), g.clamp(g.sub(1.0, yy))) if add else g.clamp(g.sub(1.0, g.add(xx, yy)))
    f2 = g.mul(f, f)
    core = g.mul(g.mul(g.mul(f2, f2), f2), g.p("Core"))         # a hotter middle, so it reads as a light
    if add:
        return finish(g, g.color_scale(rgb, g.add(g.mul(f2, 1.1), core)), g.mul(a, g.p("Gain")), True)
    white = v3c(g, 1.0)
    return finish(g, mixc(g, rgb, white, g.clamp(core)), g.mul(g.mul(g.add(f2, core), a), g.p("Gain")))


def wheel():
    """A ring of real sparks: every spark leaves the ring along its tangent, so the mesh carries those lines in uv0."""
    g = base("Wheel", Spin=0.35, Fly=1.1, Reach=0.9, Wound=1.0, Heat=1.0,
             Low=(0.55, 0.0, 0.006), Mid=(1.0, 0.035, 0.02), High=(1.0, 0.62, 0.34))
    g.params["Sparks"] = ("filename", SPARKS)
    line, along = g.uv(0); turn, off = g.uv(1)
    t = clock(g)
    def streaks(x, y): return g.sep3(g.image3(g.p("Sparks"), v2(g, x, y)))
    out = g.maxf(along, 0.0)
    ring = g.sub(line, g.mul(t, g.p("Spin")))                         # the lines turn with the ring
    n1, _, _ = noise(g, g.mul(ring, 5.0), g.mul(t, 0.11))              # some stretches of the ring throw more than others
    n2, _, _ = noise(g, g.mul(ring, 23.0), g.sub(g.mul(along, 0.15), g.mul(t, 0.4)))
    reach = g.mul(g.p("Reach"), g.add(0.35, g.mul(g.mul(n1, n2), 1.9)))
    fade = g.clamp(g.sub(1.0, g.div(out, g.maxf(reach, 0.02))))
    a1, b1, s1 = streaks(g.mul(ring, 4.0), g.sub(g.mul(along, 0.55), g.mul(t, g.p("Fly"))))
    a2, b2, _ = streaks(g.add(g.mul(ring, 7.0), 0.37), g.sub(g.mul(along, 0.8), g.mul(t, g.mul(g.p("Fly"), 1.45))))
    flung = g.mul(g.add(g.add(g.mul(a1, 1.1), g.mul(b1, 1.6)), g.add(g.mul(a2, 0.9), g.mul(b2, 1.1))), fade)
    outside = g.smoothstep(off, -0.015, 0.01)
    flung = g.mul(flung, outside)
    # The ring itself: filaments packed tight and running round it, never one even line.
    r1, q1, _ = streaks(g.add(g.mul(off, 2.6), 0.13), g.sub(g.mul(turn, 3.0), g.mul(t, g.mul(g.p("Spin"), 3.0))))
    r2, q2, _ = streaks(g.add(g.mul(off, 4.1), 0.61), g.sub(g.mul(turn, 5.0), g.mul(t, g.mul(g.p("Spin"), 6.5))))
    c1, _, _ = noise(g, g.sub(g.mul(turn, 4.0), g.mul(t, g.mul(g.p("Spin"), 4.0))), g.mul(off, 0.6))
    wander = g.sub(off, g.mul(g.sub(c1, 0.5), 0.05))
    near = g.sub(1.0, g.smoothstep(g.absf(wander), 0.0, g.add(0.035, g.mul(n1, 0.07))))
    hair = g.sub(1.0, g.smoothstep(g.absf(wander), 0.0, 0.016))
    packed = g.mul(near, g.add(g.add(g.mul(r1, 1.5), g.mul(q1, 2.0)), g.add(g.mul(r2, 1.5), g.mul(q2, 1.5))))
    body = g.add(packed, g.add(g.mul(g.mul(near, near), g.mul(c1, 0.3)), g.mul(hair, g.add(0.06, g.mul(g.mul(c1, c1), 1.1)))))
    # Heat in the air round it.
    haze = g.mul(g.sub(1.0, g.smoothstep(g.absf(off), 0.0, 0.62)), g.add(0.05, g.mul(g.mul(n1, s1), 0.5)))
    haze = g.mul(g.mul(haze, haze), 1.6)
    border = g.mul(g.smoothstep(g.sub(1.25, off), 0.0, 0.35), g.smoothstep(off, -0.13, -0.02))   # nothing well inside the hole
    # White where it leaves, then yellow, orange, and a dull red at the end.
    heat = g.mul(g.clamp(g.add(g.mul(fade, fade), g.mul(body, 0.25))), g.p("Heat"))
    col = mixc(g, g.p("Low"), g.p("Mid"), g.smoothstep(heat, 0.02, 0.4))
    col = mixc(g, col, g.p("High"), g.smoothstep(heat, 0.45, 1.0))
    light = g.add(g.mul(flung, g.add(0.5, g.mul(fade, 1.6))), g.mul(body, 1.3))
    round_ = g.fract(g.add(turn, 0.75))                                # drawn round as it is wound, worn thin at both ends
    made = g.smoothstep(g.sub(g.p("Wound"), round_), 0.0, 0.16)
    made = g.mul(made, g.smoothstep(round_, 0.0, 0.1))
    made = g.maxf(made, g.smoothstep(g.p("Wound"), 0.9, 1.0))
    sum_ = g.color_add(g.color_scale(col, light), g.color_scale(mixc(g, g.p("Low"), g.p("Mid"), n1), haze))
    return finish(g, sum_, g.mul(g.mul(border, made), g.p("Gain")), True)


def phosphor():
    """uv0 in metres over the wall; uv1 0..1 over it (for the soft border)."""
    g = base("Phosphor", Color=(1.0, 0.03, 0.035), Second=(0.1, 0.32, 1.0), Dot=0.012, Panel=0.16, Distress=0.15,
             PX=0.0, PY=0.0, Press=0.0, Wave=0.0, Hole=0.0)
    u, v = g.uv(0); s1, s2 = g.uv(1)
    t = clock(g)
    def frac(x): return g.sub(x, g.floor(x))
    def hash1(x): return frac(g.mul(g.sin(g.mul(x, 12.9898)), 4375.85))
    step = g.floor(g.mul(g.sub(t, g.mul(g.floor(g.mul(t, 0.02)), 50.0)), 9.0))
    # The palm: the wall is dragged toward it, as a magnet drags a tube's picture.
    dx = g.sub(u, g.p("PX")); dy = g.sub(v, g.p("PY"))
    r = g.sqrt(g.add(g.add(g.mul(dx, dx), g.mul(dy, dy)), 0.0001))
    near = g.sub(1.0, g.smoothstep(r, 0.0, 0.55))
    pull = g.mul(g.mul(near, near), g.mul(g.p("Press"), 0.55))
    ring = g.mul(g.sub(1.0, g.smoothstep(g.absf(g.sub(r, g.p("Wave"))), 0.0, 0.07)), g.smoothstep(g.p("Wave"), 0.001, 0.05))
    ring = g.mul(ring, g.sub(1.0, g.smoothstep(g.p("Wave"), 0.6, 2.2)))
    # Lines that tear sideways when the wall is distressed.
    row = g.floor(g.mul(v, 46.0))
    tear = g.smoothstep(hash1(g.add(g.mul(row, 0.377), g.mul(step, 0.91))), g.sub(1.0, g.mul(g.p("Distress"), 0.5)), 1.0)
    uu = g.add(g.add(g.sub(u, g.mul(dx, pull)), g.mul(tear, 0.09)), g.mul(g.mul(dx, ring), 0.25))
    vv = g.add(g.sub(v, g.mul(dy, pull)), g.mul(g.mul(dy, ring), 0.25))
    # 1 phosphor dots
    cx = g.sub(frac(g.div(uu, g.p("Dot"))), 0.5); cy = g.sub(frac(g.div(vv, g.p("Dot"))), 0.5)
    dot = g.sub(1.0, g.smoothstep(g.sqrt(g.add(g.mul(cx, cx), g.mul(cy, cy))), 0.12, 0.42))
    # 2 slow clouds of signal and a rolling bar
    n1, vein, _ = noise(g, g.add(g.mul(uu, 0.33), g.mul(t, 0.012)), g.sub(g.mul(vv, 0.33), g.mul(t, 0.031)))
    bar = frac(g.add(g.mul(vv, 0.45), g.mul(t, 0.13)))
    bar = g.mul(g.smoothstep(bar, 0.86, 0.98), g.sub(1.0, g.smoothstep(bar, 0.98, 1.0)))
    # 3 cube panels that flip brightness one by one
    px = g.floor(g.div(uu, g.p("Panel"))); py = g.floor(g.div(vv, g.p("Panel")))
    ph = hash1(g.add(g.add(g.mul(px, 0.731), g.mul(py, 1.317)), g.mul(g.floor(g.mul(step, 0.34)), 0.57)))
    ex = g.absf(g.sub(frac(g.div(uu, g.p("Panel"))), 0.5)); ey = g.absf(g.sub(frac(g.div(vv, g.p("Panel"))), 0.5))
    seam = g.smoothstep(g.maxf(ex, ey), 0.465, 0.495)
    panel = g.smoothstep(ph, 0.86, 0.95)
    sig = g.add(g.add(g.add(g.mul(n1, 0.35), g.mul(vein, 0.75)), g.mul(panel, 0.35)), g.add(g.mul(bar, 0.6), g.mul(tear, 0.8)))
    amount = g.add(g.mul(sig, g.add(0.25, g.mul(dot, 0.95))), g.mul(seam, 0.16))
    amount = g.add(amount, g.add(g.mul(ring, 1.1), g.mul(g.mul(near, g.p("Press")), 0.55)))
    # The hole torn open, with a hot lip.
    h = g.sub(g.add(r, g.mul(g.sub(n1, 0.5), 0.12)), g.p("Hole"))
    open_ = g.smoothstep(h, 0.0, 0.02)
    lip = g.mul(g.mul(g.sub(1.0, g.smoothstep(h, 0.0, 0.07)), open_), g.smoothstep(g.p("Hole"), 0.01, 0.05))
    amount = g.mul(g.add(amount, g.mul(lip, 1.6)), open_)
    border = g.mul(g.mul(g.smoothstep(s1, 0.0, 0.04), g.smoothstep(g.sub(1.0, s1), 0.0, 0.04)), g.mul(g.smoothstep(s2, 0.0, 0.02), g.smoothstep(g.sub(1.0, s2), 0.0, 0.06)))
    col = mixc(g, g.p("Color"), g.p("Second"), g.clamp(g.add(panel, g.mul(tear, 0.7))))
    col = mixc(g, col, (1.0, 1.0, 1.0), g.clamp(g.mul(g.add(lip, ring), 0.6)))
    return finish(g, col, g.mul(g.mul(amount, border), g.p("Gain")))


def spirit():
    g = base("Spirit", Color=(0.75, 0.9, 1.0), Deep=(0.1, 0.25, 0.4), Body=0.12, Rim=1.0, Streams=0.7, Speed=0.25, Scale=1.0,
             Wobble=0.0, Dissolve=0.0)
    t = clock(g)
    x, y, z = g.sep3(g.position("object"))
    s = g.p("Scale")
    px = g.mul(g.add(x, g.mul(z, 0.73)), s); py = g.mul(g.add(y, g.mul(z, 0.31)), s)
    rise = g.mul(t, g.p("Speed"))
    n1, _, _ = noise(g, px, g.sub(g.mul(py, 0.6), rise))
    n2, vein, _ = noise(g, g.add(g.mul(px, 1.9), g.mul(n1, 0.3)), g.sub(g.mul(py, 1.1), g.mul(rise, 1.6)))
    f = g.fresnel()
    rim = g.mul(g.mul(f, f), g.p("Rim"))
    stream = g.mul(g.add(g.mul(vein, 0.9), g.mul(g.mul(n2, n1), 0.5)), g.p("Streams"))
    light = g.add(rim, stream)
    keep = g.smoothstep(g.sub(g.add(n2, 0.02), g.mul(g.p("Dissolve"), 1.1)), 0.0, 0.12)
    col = mixc(g, g.p("Deep"), g.p("Color"), g.clamp(light))
    hot = g.clamp(g.sub(light, 0.8))
    if True:  # vertex wobble: its own nodes
        tv = g.node("ND_time_float", "float", {})
        vx, vy, vz = g.sep3(g.position("object"))
        w = g.p("Wobble"); k = g.mul(s, 9.0)
        dx = g.mul(g.sin(g.add(g.mul(vy, k), g.mul(tv, 2.3))), w)
        dy = g.mul(g.sin(g.add(g.mul(vz, k), g.mul(tv, 1.7))), w)
        dz = g.mul(g.sin(g.add(g.mul(vx, k), g.mul(tv, 2.9))), w)
        g.vertex = g.node("ND_geometrymodifier_vertexshader", "vertexshader", {"modelPositionOffset": ("vector3", g.vec3(dx, dy, dz))}, name="Vertex")
    return finish(g, g.color_add(col, v3c(g, hot)), g.mul(g.mul(g.add(g.p("Body"), light), keep), g.p("Gain")), culling="BACK")


def rim():
    g = base("Rim", Color=(1.0, 0.14, 0.008), Hot=(1.0, 0.62, 0.2), Spin=0.2, Lick=0.35, Turns=6.0, Height=0.8)
    u, v = g.uv(0)
    t = clock(g)
    along = g.sub(g.mul(u, g.p("Turns")), g.mul(t, g.p("Spin")))
    n1, _, _ = noise(g, g.mul(along, 0.5), g.sub(g.mul(v, 0.3), g.mul(t, g.p("Lick"))))
    n2, vein, _ = noise(g, g.add(along, g.mul(n1, 0.2)), g.sub(g.mul(v, 0.6), g.mul(t, g.mul(g.p("Lick"), 1.7))))
    h = g.mul(g.add(0.15, g.mul(g.mul(n1, n2), 1.7)), g.p("Height"))
    f = g.clamp(g.sub(1.0, g.div(v, g.maxf(h, 0.02))))
    line = g.sub(1.0, g.smoothstep(v, 0.02, 0.14))
    k = g.add(g.add(g.mul(g.mul(f, f), 0.9), g.mul(g.mul(vein, f), 0.8)), g.mul(line, 1.2))
    col = mixc(g, g.p("Color"), g.p("Hot"), g.clamp(g.add(g.mul(line, 0.8), g.mul(g.mul(f, f), g.mul(f, 0.6)))))
    return finish(g, col, g.mul(g.mul(k, g.smoothstep(g.sub(1.0, v), 0.0, 0.2)), g.p("Gain")))


def wraith():
    g = base("Wraith", Color=(0.78, 0.85, 0.9), Deep=(0.05, 0.07, 0.1), Speed=0.5, Scale=0.35, Cover=0.75, WX=0.95, WZ=0.31)
    t = clock(g)
    x, y, z = g.sep3(g.position("world"))
    along = g.add(g.mul(x, g.p("WX")), g.mul(z, g.p("WZ")))
    across = g.add(g.mul(y, 1.0), g.mul(g.sub(g.mul(z, g.p("WX")), g.mul(x, g.p("WZ"))), 0.83))
    run = g.sub(g.mul(along, 0.22), g.mul(t, g.mul(g.p("Speed"), 0.22)))
    s = g.p("Scale")
    n1, _, _ = noise(g, run, g.mul(across, g.mul(s, 2.0)))
    n2, vein, _ = noise(g, g.sub(g.mul(run, 2.1), g.mul(t, 0.06)), g.add(g.mul(across, g.mul(s, 6.0)), g.mul(n1, 0.25)))
    f = g.fresnel()
    # The light comes in broad gusts (n1 squared) with real dark between them: even streaks everywhere read as marble.
    gust = g.clamp(g.mul(g.mul(n1, n1), 1.9))
    light = g.add(g.mul(gust, g.add(g.mul(n2, 0.55), g.mul(vein, 0.45))), g.mul(g.mul(f, f), 0.55))
    col = mixc(g, g.p("Deep"), g.p("Color"), g.clamp(light))
    return finish(g, col, g.mul(g.maxf(g.p("Cover"), g.mul(light, 0.9)), g.p("Gain")))


def all_graphs():
    return [flow(False), puff(False), soft(), dissolve(), phosphor(), flow(True), soft(True), wheel(), puff(True), spirit(), rim(), wraith()]
