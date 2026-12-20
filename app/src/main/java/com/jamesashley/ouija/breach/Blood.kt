package com.jamesashley.ouija.breach

import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.DynSkin
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * What comes out of the torn ceiling: thick, wet, slow. It creeps outward round the hole; strings of it gather at the
 * edge, swell, draw out on a thinning neck, and let go; what falls lies where it lands, on the table or the floor, and
 * spreads. Every surface is one smooth mesh, remade each frame, under a wet clear coat (the Blood shader).
 */
class Blood(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private val skin: Params? = Shaders.params("Blood")
    private val box = Vector3(4f, 3f, 4f)
    private val strands = DynSkin(STRANDS * 2, ROWS, COLS, Vector3(0f, 1.2f, 0f), box, "blood-strands")
    private val pools = DynSkin(POOLS, 6, 65, Vector3(0f, 1.2f, 0f), box, "blood-pools")
    private val rim = DynSkin(1, 7, 145, Vector3(0f, 1.2f, 0f), box, "blood-rim")
    private val entities = skin?.let { s -> listOf(strands, pools, rim).map { ModelEntity(it.mesh, s.material).place(Vector3(0f, 0f, 0f)).also { e -> ctx.root.addChild(e) } } }
    private val rnd = Random(12)

    /** One string of it. [l] its length, [b] the weight at its end, [n] how thick its neck is. */
    private class Strand(val a: Float, val r: Float, val long: Float, val fat: Float, val wait: Float) {
        var t = 0f; var l = 0f; var b = 0f; var n = 0f; var round = 0
        /** The drop that has let go: its place, speed and size; none when size is 0. */
        var fx = 0f; var fy = 0f; var fz = 0f; var v = 0f; var size = 0f
        /** Where the string was when it let go. */
        var from = 0f
        var back = 0f
    }
    private val all = List(STRANDS) { i ->
        val edge = i % 3 != 0
        Strand(TAU * (i + rnd.nextFloat() * 0.7f) / STRANDS, if (edge) 0.80f + 0.16f * rnd.nextFloat() else 0.98f + 0.16f * rnd.nextFloat(),
            if (i % 5 == 0) 0.75f + 0.35f * rnd.nextFloat() else 0.10f + 0.24f * rnd.nextFloat(), 0.010f + 0.009f * rnd.nextFloat(), 2.5f + 7f * rnd.nextFloat())
    }
    private class Pool(val x: Float, val y: Float, val z: Float, val turn: Float) { var r = 0f; var to = 0f }
    private val lying = ArrayList<Pool>()
    private var c = Vector3(0f, 0f, 0f)
    private var age = -1f
    private var going = 0f
    private var heard = 0f

    /** Begins round the hole at [at], in the ceiling. */
    fun open(at: Vector3) { c = at; age = 0f; going = 0f; lying.clear(); for (s in all) { s.t = 0f; s.l = 0f; s.b = 0f; s.size = 0f; s.round = 0; s.back = 0f } }
    /** It draws back up into the hole, all but what has fallen. */
    fun close() { if (going <= 0f) going = 0.001f }
    fun clear() { age = -1f; lying.clear(); for (d in listOf(strands, pools, rim)) { d.begin(); d.end() } }

    fun update(dt: Float) {
        if (age < 0f || entities == null) return
        age += dt
        if (going > 0f) { going += dt; if (going > 9f) { clear(); return } }
        val up = smooth(going / 1.6f)
        strands.begin()
        for ((i, s) in all.withIndex()) { flow(s, dt, up); hang(i, s, up); fall(STRANDS + i, s, dt) }
        strands.end(closed = true)
        lie(dt)
        creep(up)
        heard -= dt
        if (heard <= 0f && age > 4f && going <= 0f) { heard = 5.2f; lying.lastOrNull()?.let { around.play("drip", Vector3(it.x, it.y, it.z), 0.8f) } }
    }

    private fun flow(s: Strand, dt: Float, up: Float) {
        s.t += dt
        val t = s.t - if (s.round == 0) s.wait else 0.6f
        s.back = (s.back - dt * 2.6f).coerceAtLeast(0f)
        if (t < 0f || up > 0f) return
        // It swells where it hangs; then its own weight has it, slowly and then all at once; the neck thins as it goes.
        val swell = smooth(t / 3.2f)
        val run = ((t - 2.4f) / 4.2f).coerceAtLeast(0f)
        s.b = s.fat * (0.25f + 0.75f * swell)
        s.l = 0.016f * swell + s.long * run.pow(2.3f)
        s.n = s.fat * 0.42f * swell / (1f + 3.4f * run)
        if (run < 1f) return
        val (x, z) = foot(s, s.l)
        s.fx = x; s.fz = z; s.fy = c.y - s.l + s.b; s.v = 0.35f; s.size = s.b
        s.from = s.l; s.back = 1f; s.t = -rnd.nextFloat() * 2.5f; s.round++
        s.b = s.fat * 0.25f; s.l = 0.016f; s.n = s.fat * 0.1f
    }

    /** Where a string from [s] is at [down] metres: it sways a little, more the lower. */
    private fun foot(s: Strand, down: Float): Pair<Float, Float> {
        val w = down * down * 0.05f
        return c.x + sin(s.a) * s.r + w * sin(age * 0.9f + s.a * 3f) to c.z + cos(s.a) * s.r + w * cos(age * 0.7f + s.a * 5f)
    }

    private fun hang(k: Int, s: Strand, up: Float) {
        // Let go, the string springs back up into the rest.
        val l = max(s.l, s.from * s.back * s.back * 0.55f) * (1f - up)
        val b = s.b * (1f - up) * if (s.back > 0f) 0.45f else 1f
        if (l < 0.002f || b < 0.0008f) return
        val n = max(s.n, 0.0007f)
        val yc = min(-(l - b), -0.001f)
        for (i in 0 until ROWS) {
            val y: Float; val r: Float
            if (i < NECK) {
                val u = i / NECK.toFloat()
                y = yc * 0.98f * u * u
                r = n + (s.fat * 1.9f) * kotlin.math.exp(y / 0.010f) + b * 0.75f * smooth((u - 0.72f) / 0.28f) * smooth(l / (b * 5f))
            } else {
                val f = PI.toFloat() * (0.30f + 0.70f * (i - NECK) / (ROWS - 1 - NECK))
                y = yc + b * cos(f); r = b * sin(f)
            }
            val (x, z) = foot(s, -y)
            for (j in 0 until COLS) { val a = TAU * (j % (COLS - 1)) / (COLS - 1); strands.set(k, i, j, x + cos(a) * r, c.y + y, z + sin(a) * r) }
        }
    }

    private fun fall(k: Int, s: Strand, dt: Float) {
        if (s.size <= 0f) return
        s.v += 9.8f * dt; s.fy -= s.v * dt
        val y = under(s.fx, s.fz)
        if (s.fy < y + s.size * 0.5f) { land(s.fx, y, s.fz, s.size); s.size = 0f; return }
        // Drawn out behind as it goes, with a tail of its neck.
        val long = 1f + (s.v * 0.22f).coerceAtMost(1.1f)
        for (i in 0 until ROWS) {
            val f = PI.toFloat() * i / (ROWS - 1)
            val h = if (i < ROWS / 2) cos(f) * long * 1.7f else cos(f)
            val r = s.size * 0.86f * sin(f) * (if (i < ROWS / 2) sin(f).pow(0.7f) else 1f)
            for (j in 0 until COLS) { val a = TAU * (j % (COLS - 1)) / (COLS - 1); strands.set(k, i, j, s.fx + cos(a) * r, s.fy + h * s.size, s.fz + sin(a) * r) }
        }
    }

    /** The height of what lies under a point: the table's top, or the floor. */
    private fun under(x: Float, z: Float): Float {
        val o = table.outline
        var side = 0
        for (i in o.indices) {
            val a = o[i]; val b = o[(i + 1) % o.size]
            val k = (b.x - a.x) * (z - a.z) - (b.z - a.z) * (x - a.x)
            val n = if (k > 0f) 1 else -1
            if (side == 0) side = n else if (side != n) return ctx.floor + 0.003f
        }
        return if (o.size >= 3) table.at.y + 0.002f else ctx.floor + 0.003f
    }

    private fun land(x: Float, y: Float, z: Float, size: Float) {
        val p = lying.filter { kotlin.math.abs(it.y - y) < 0.05f }.minByOrNull { hypot(it.x - x, it.z - z) }?.takeIf { hypot(it.x - x, it.z - z) < it.r + 0.05f }
        if (p != null) { p.to = min(MOST, kotlin.math.sqrt(p.to * p.to + size * size * 5f)); return }
        if (lying.size < POOLS) lying += Pool(x, y, z, x * 37f + z * 53f).also { it.r = size; it.to = size * 2.6f }
    }

    private fun lie(dt: Float) {
        pools.begin()
        val dry = 1f - smooth((going - 6f) / 3f)
        for ((k, p) in lying.withIndex()) {
            p.r += (p.to - p.r) * (dt * 1.6f).coerceAtMost(1f)
            val h = min(0.0035f, p.r * 0.10f)
            for (i in 0 until 6) for (j in 0 until 65) {
                // Round this way, the normals face up and out.
                val a = TAU * (j % 64) / 64; val u = i / 5f
                val edge = p.r * dry * (1f + 0.16f * sin(3 * a + p.turn) + 0.09f * sin(5 * a + p.turn * 1.7f) + 0.05f * sin(9 * a + p.turn * 0.6f))
                // Flat on top and round at its edge, as a wet thing lies.
                pools.set(k, i, j, p.x + cos(a) * edge * u, p.y + h * kotlin.math.sqrt(1f - u * u * u * u), p.z + sin(a) * edge * u)
            }
        }
        pools.end(closed = true)
    }

    /** It comes over the broken edge and creeps out along the ceiling, in lobes. */
    private fun creep(up: Float) {
        rim.begin()
        val g = smooth((age - 1f) / 16f) * (1f - up)
        if (g > 0.001f) for (i in 0 until 7) for (j in 0 until 145) {
            val a = TAU * (j % 144) / 144; val u = i / 6f
            val lobe = 0.5f + 0.22f * sin(4 * a + 1f) + 0.17f * sin(7 * a + 3.1f) + 0.11f * sin(13 * a + 0.04f * age)
            val inner = 0.74f + 0.04f * sin(6 * a); val outer = inner + 0.10f + (0.04f + 0.34f * lobe.coerceIn(0f, 1f)) * g
            val r = inner + (outer - inner) * u
            val h = (0.006f + 0.011f * lobe + 0.003f * sin(19 * a + 11f * u + age * 0.5f)) * g * kotlin.math.sqrt((1f - u * u * u).coerceAtLeast(0f))
            rim.set(0, i, j, c.x + sin(a) * r, c.y - 0.003f - h, c.z + cos(a) * r)
        }
        rim.end(closed = true)
    }

    private companion object {
        const val STRANDS = 26
        const val ROWS = 18
        const val NECK = 9
        const val COLS = 13
        const val POOLS = 14
        /** How wide a pool can grow, metres. */
        const val MOST = 0.085f
    }
}
