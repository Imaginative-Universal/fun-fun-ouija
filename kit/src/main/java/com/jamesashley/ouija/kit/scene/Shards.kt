package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * One piece of the broken air. Its outline ([px], [py]: convex, anticlockwise from the front) is about its own centre,
 * which sat at ([cx], [cy]) in the pane. [bevel] is how far in from the outline its flat face starts (a share of the way
 * to the centre).
 */
class Shard(val px: FloatArray, val py: FloatArray, val cx: Float, val cy: Float, val reach: Float, r: Random) {
    val n = px.size
    val area: Float; val bevel: Float; val thick = 0.009f + 0.006f * r.nextFloat()
    /** Shows another place (else it is chrome, and shows the room). */
    var place = false
    /** Where in the line of reflections the hooded one is (0 furthest .. 1 nearest), or -1: not in this one. */
    var figure = -1f
    var figureK = 0f; var stared = 0f; var hidden = 0f
    val tiltAxis: Vector3; val tilt = 0.16f + 0.3f * r.nextFloat(); val phase = r.nextFloat() * TAU
    val back = -0.2f + 0.28f * r.nextFloat(); val viewA = (r.nextFloat() - 0.5f) * 1.5f; val viewB = (r.nextFloat() - 0.5f) * 0.45f
    val drift = (r.nextFloat() - 0.5f) * 0.08f
    var turn = 0f; var turnTo = 0f; var shown = 0f; var lift = 0f
    // This frame, in the root's frame.
    var pos = Vector3(0f, 0f, 0f); var ax = Vector3(1f, 0f, 0f); var ay = Vector3(0f, 1f, 0f); var an = Vector3(0f, 0f, 1f); var size = 1f
    /** The way the hooded one is looked for, trailing behind the reflection. */
    var seek = Vector3(0f, 0f, 0f)
    var body: Entity? = null

    init {
        var a = 0f; var inr = 9f
        for (i in 0 until n) {
            val j = (i + 1) % n; val c = px[i] * py[j] - px[j] * py[i]
            a += c / 2; inr = min(inr, abs(c) / max(1e-4f, hypot(px[j] - px[i], py[j] - py[i])))
        }
        area = a; bevel = min(0.34f, 0.0085f / max(0.004f, inr))
        val t = r.nextFloat() * TAU; tiltAxis = Vector3(cos(t), sin(t), 0f)
    }

    /** The solid: two flat faces and a bevel all round to a sharp waist. [inset] shrinks it inside the drawn faces. */
    fun solid(inset: Boolean): MeshBuilder {
        val m = MeshBuilder(); val k = if (inset) 0.975f else 1f; val h = thick / 2 * (if (inset) 0.6f else 1f); val q = (1f - bevel) * k
        fun p(i: Int) = Vector3(px[i % n] * k, py[i % n] * k, 0f)
        fun f(i: Int, z: Float) = Vector3(px[i % n] * q, py[i % n] * q, z)
        for (i in 1 until n - 1) {
            m.quad(f(0, h), f(i, h), f(i + 1, h), f(0, h)); m.quad(f(0, -h), f(i + 1, -h), f(i, -h), f(0, -h))
        }
        for (i in 0 until n) { m.quad(p(i), p(i + 1), f(i + 1, h), f(i, h)); m.quad(p(i + 1), p(i), f(i, -h), f(i + 1, -h)) }
        return m
    }
}

/** A crack in the pane, from ([ax], [ay]) to ([bx], [by]); it starts when the break has run out to [from] (0..1) and takes [span] more. */
class Crack(val ax: Float, val ay: Float, val bx: Float, val by: Float, val from: Float, val span: Float, val w: Float, val seed: Float)

/**
 * How the air breaks, round the spot that was struck: uneven spokes, each wedge between them cut across at its own
 * distances, some pieces split again. The innermost tips are crushed and fall out: [hole] is the outline they leave.
 */
class Fracture(seed: Int) {
    private val r = Random(seed)
    val shards = ArrayList<Shard>(); val cracks = ArrayList<Crack>()
    val hole = FloatArray(SPOKES * 2)

    init {
        val dx = FloatArray(SPOKES); val dy = FloatArray(SPOKES); val f0 = FloatArray(SPOKES)
        for (i in 0 until SPOKES) {
            val a = (i + (r.nextFloat() - 0.5f) * 0.66f) * TAU / SPOKES; val far = 0.8f + 0.32f * r.nextFloat()
            dx[i] = cos(a) * 0.41f * far; dy[i] = sin(a) * 0.30f * far; f0[i] = 0.17f + 0.17f * r.nextFloat()
            hole[i * 2] = dx[i] * f0[i]; hole[i * 2 + 1] = dy[i] * f0[i]
            cracks += Crack(0f, 0f, dx[i] * 1.16f, dy[i] * 1.16f, 0f, 1.05f, 0.0062f, r.nextFloat())
            val at = 0.3f + 0.6f * r.nextFloat(); val bend = (0.4f + 0.6f * r.nextFloat()) * (if (r.nextBoolean()) 1f else -1f); val len = 0.16f + 0.25f * r.nextFloat()
            val bx = (dx[i] * cos(bend) - dy[i] * sin(bend)) * len; val by = (dx[i] * sin(bend) + dy[i] * cos(bend)) * len
            cracks += Crack(dx[i] * at, dy[i] * at, dx[i] * at + bx, dy[i] * at + by, at, 0.3f, 0.0035f, r.nextFloat())
        }
        for (i in 0 until SPOKES) {
            val j = (i + 1) % SPOKES; val rings = if (r.nextFloat() < 0.35f) 2 else 3
            var fi = f0[i]; var fj = f0[j]
            cracks += Crack(dx[i] * fi, dy[i] * fi, dx[j] * fj, dy[j] * fj, (fi + fj) / 2, 0.12f, 0.0045f, r.nextFloat())
            for (k in 1..rings) {
                val share = k.toFloat() / rings; val wob = if (k == rings) 0.05f else 0.11f
                val gi = max(fi + 0.1f, f0[i] + (1f - f0[i]) * share + (r.nextFloat() - 0.5f) * 2f * wob)
                val gj = max(fj + 0.1f, f0[j] + (1f - f0[j]) * share + (r.nextFloat() - 0.5f) * 2f * wob)
                val x = floatArrayOf(dx[i] * fi, dx[i] * gi, dx[j] * gj, dx[j] * fj); val y = floatArrayOf(dy[i] * fi, dy[i] * gi, dy[j] * gj, dy[j] * fj)
                val reach = max(gi, gj)
                if (r.nextFloat() < 0.5f) { // split corner to corner
                    cracks += Crack(x[0], y[0], x[2], y[2], min(fi, fj), 0.3f, 0.004f, r.nextFloat())
                    piece(floatArrayOf(x[0], x[1], x[2]), floatArrayOf(y[0], y[1], y[2]), reach); piece(floatArrayOf(x[0], x[2], x[3]), floatArrayOf(y[0], y[2], y[3]), reach)
                } else piece(x, y, reach)
                cracks += Crack(x[1], y[1], x[2], y[2], (gi + gj) / 2, 0.16f, 0.0045f, r.nextFloat())
                fi = gi; fj = gj
            }
        }
    }

    private fun piece(x: FloatArray, y: FloatArray, reach: Float) {
        val cx = x.average().toFloat(); val cy = y.average().toFloat()
        shards += Shard(FloatArray(x.size) { x[it] - cx }, FloatArray(y.size) { y[it] - cy }, cx, cy, reach, r)
    }

    /** The hole's outline for a `Portal`: metres from the centre at [count] even angles. */
    fun holeEdge(count: Int = 144) = FloatArray(count) { k ->
        val a = TAU * k / count; val x = cos(a); val y = sin(a); var best = 0.05f
        for (i in 0 until SPOKES) {
            val j = (i + 1) % SPOKES; val ax = hole[i * 2]; val ay = hole[i * 2 + 1]; val bx = hole[j * 2]; val by = hole[j * 2 + 1]
            // Is this way between the two corners (they run anticlockwise)?
            if (ax * y - ay * x >= 0f && x * by - y * bx >= 0f && ax * x + ay * y > 0f) {
                val d = x * (by - ay) - y * (bx - ax); if (abs(d) > 1e-6f) best = (ax * by - ay * bx) / d
            }
        }
        best.coerceIn(0.02f, 0.2f)
    }

    companion object { const val SPOKES = 13 }
}

/** Loose quads with their own colour and texture position at every corner: call [corner] 0..3, then [next]. */
class Facets(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 1, centre, half, name) {
    fun corner(i: Int, x: Float, y: Float, z: Float, cr: Float, cg: Float, cb: Float, u: Float = 0f, w: Float = 0f, ca: Float = 1f) {
        if (n >= cap) return
        color(cr, cg, cb, ca); put(n * 4 + i, x, y, z); uv(n * 4 + i, u, w)
    }
    fun next() { if (n < cap) n++ }
}

/** Glittering glass dust ([DUST] grains) and tumbling chips ([CHIPS]): each flashes as it turns. */
class Glitter {
    private val px = FloatArray(N); private val py = FloatArray(N); private val pz = FloatArray(N)
    private val vx = FloatArray(N); private val vy = FloatArray(N); private val vz = FloatArray(N)
    private val life = FloatArray(N); private val span = FloatArray(N) { 1f }; private val size = FloatArray(N)
    private val fall = FloatArray(N); private val rate = FloatArray(N); private val turn = FloatArray(N)
    private var nextGrain = 0; private var nextChip = DUST

    fun emit(chip: Boolean, at: Vector3, v: Vector3, seconds: Float, s: Float, gravity: Float, r: Random) {
        val i = if (chip) nextChip.also { nextChip = if (it + 1 >= N) DUST else it + 1 } else nextGrain.also { nextGrain = (it + 1) % DUST }
        px[i] = at.x; py[i] = at.y; pz[i] = at.z; vx[i] = v.x; vy[i] = v.y; vz[i] = v.z
        life[i] = seconds; span[i] = seconds; size[i] = s; fall[i] = gravity; rate[i] = 3f + 9f * r.nextFloat(); turn[i] = r.nextFloat() * TAU
    }

    fun update(dt: Float, time: Float, floor: Float) {
        for (i in 0 until N) {
            if (life[i] <= 0f) continue
            life[i] -= dt; turn[i] += rate[i] * dt
            val k = 1f - min(0.9f, (if (i < DUST) 1.7f else 0.5f) * dt)
            vx[i] = vx[i] * k + 0.05f * sin(time * 1.3f + i) * dt; vy[i] = vy[i] * k - fall[i] * dt; vz[i] = vz[i] * k + 0.05f * cos(time * 1.1f + i * 1.7f) * dt
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; pz[i] += vz[i] * dt
            if (py[i] < floor + 0.004f) { py[i] = floor + 0.004f; vy[i] = -vy[i] * 0.3f; vx[i] *= 0.5f; vz[i] *= 0.5f }
        }
    }

    fun draw(m: Motes, f: Facets, e: Vector3) {
        for (i in 0 until N) {
            if (life[i] <= 0f) continue
            val k = life[i] / span[i]; val fade = min(1f, k * 2.2f) * min(1f, (1f - k) * 12f + 0.3f)
            val s = max(0f, sin(turn[i])); val s2 = s * s; val flash = s2 * s2 * s2 * s2; val hue = i % 7
            val b = (0.10f + 1.1f * flash) * fade
            val cr = b * (if (hue == 1) 1f else 0.72f); val cg = b * (if (hue == 3) 0.95f else 0.82f); val cb = b * (if (hue == 1) 0.6f else 1f)
            if (i < DUST) { m.color(cr, cg, cb); m.mote(px[i], py[i], pz[i], size[i] * (0.8f + 0.9f * flash), e.x, e.y, e.z) }
            else { // a three-cornered splinter, tumbling
                val a = turn[i]; val c = turn[i] * 0.63f + i
                val ux = cos(a) * size[i]; val uy = sin(a) * cos(c) * size[i]; val uz = sin(a) * sin(c) * size[i]
                val wx = -sin(a) * size[i] * 0.45f; val wy = cos(a) * cos(c) * size[i] * 0.45f; val wz = cos(a) * sin(c) * size[i] * 0.45f
                f.corner(0, px[i] + ux, py[i] + uy, pz[i] + uz, cr, cg, cb); f.corner(1, px[i] - ux * 0.6f + wx, py[i] - uy * 0.6f + wy, pz[i] - uz * 0.6f + wz, cr * 0.4f, cg * 0.5f, cb * 0.6f)
                f.corner(2, px[i] - ux * 0.8f - wx, py[i] - uy * 0.8f - wy, pz[i] - uz * 0.8f - wz, cr * 0.2f, cg * 0.25f, cb * 0.4f); f.corner(3, px[i] + ux, py[i] + uy, pz[i] + uz, cr, cg, cb)
                f.next()
            }
        }
    }

    companion object { const val DUST = 1300; const val CHIPS = 150; const val N = DUST + CHIPS }
}

/**
 * A convex outline that also carries a texture position, cut down to the part whose picture lies inside 0..1, so a
 * cut-out card never repeats or smears at its border. Five floats a point: x, y, z, u, v.
 */
class Clip {
    private var a = FloatArray(16 * 5); private var b = FloatArray(16 * 5)
    var count = 0
        private set
    val xyzuv get() = a

    fun clear() { count = 0 }
    fun add(x: Float, y: Float, z: Float, u: Float, v: Float) {
        if (count >= 8) return
        val o = count * 5; a[o] = x; a[o + 1] = y; a[o + 2] = z; a[o + 3] = u; a[o + 4] = v; count++
    }

    fun cut() { side(3, 0.01f, 1f); side(3, 0.99f, -1f); side(4, 0.01f, 1f); side(4, 0.99f, -1f) }

    private fun side(c: Int, limit: Float, sign: Float) {
        if (count < 3) { count = 0; return }
        var m = 0
        for (i in 0 until count) {
            val o = i * 5; val q = ((i + 1) % count) * 5
            val d0 = (a[o + c] - limit) * sign; val d1 = (a[q + c] - limit) * sign
            if (d0 >= 0f) { System.arraycopy(a, o, b, m * 5, 5); m++ }
            if ((d0 >= 0f) != (d1 >= 0f)) { val k = d0 / (d0 - d1); for (t in 0 until 5) b[m * 5 + t] = a[o + t] + (a[q + t] - a[o + t]) * k; m++ }
        }
        val s = a; a = b; b = s; count = m
    }
}

/** 1 over the length, safe at 0. */
internal fun inv(x: Float, y: Float, z: Float) = 1f / max(1e-6f, sqrt(x * x + y * y + z * z))
