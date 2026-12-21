package com.jamesashley.ouija.spell

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Circle
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.light
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The circle of salt and chalk the player pours on the floor round their own chair: it falls from whichever hand is held
 * out, and lies where that hand points, as two rough lines of sand (Arcana Lab's Circle, [Chalk]). It
 * glows where it has just fallen, and all of it once it is closed: light lies on the floor about it and low mist stands over it. The rule of when that is is core's [Circle].
 */
class Ring(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private val box = Vector3(3f, 2.5f, 3f)
    private val chalk = Cards(Circle.N * ROWS, Vector3(0f, 0.5f, 0f), box, "ring-chalk")
    private val burn = Cards(Circle.N * ROWS, Vector3(0f, 0.5f, 0f), box, "ring-burn")
    /** The light the lines throw on the floor either side. */
    private val halo = Cards(Circle.N / 2 * BANDS, Vector3(0f, 0.5f, 0f), box, "ring-halo")
    private val grains = Motes(260, Vector3(0f, 0.5f, 0f), box, "ring-grains")
    private val dust = Puffs(PUFFS + MIST, Vector3(0f, 0.5f, 0f), box, "ring-dust")
    /** How brightly each part glows, how much lay there last, and seconds since it closed. */
    private val hot = FloatArray(Circle.N)
    private val lay = FloatArray(Circle.N)
    private var woke = 99f
    private var fallingAt = 0f
    /** How much light there is to see it by. */
    var light = 1f
    private val root = Entity().place(Vector3(0f, 0f, 0f)).also { ctx.root.addChild(it) }
    private val circle = Circle()
    private var centre = Vector3(0f, 0f, 0f)
    private var on = false
    private var pouring = false
    private var hiss = 0f
    private var clock = 0f
    private var poke = 0f
    /** The real table top, which hides the far part of the ring as it should. */
    private var top: Entity? = null
    /** 0..1: how red the ring has gone. */
    var stain = 0f

    private class Fall(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float)
    private val falling = ArrayList<Fall>()
    private val rnd = Random(8)

    /** Its lines have been painted, which takes a second or two beside everything else. */
    var painted = false
        private set

    init {
        val white = Color4(1f, 1f, 1f, 1f); val o = Vector3(0f, 0f, 0f)
        ctx.scope.launch {
            val t = withContext(Dispatchers.Default) { Chalk.paint() }
            painted = true
            if (t == null) return@launch
            root.addChild(ModelEntity(chalk.mesh, glow(white).apply { setApplyToneMapping(false); setBaseColorTexture(t) }).place(o).also { it.components.set(SortAsUIElementComponent(-60f)) })
            root.addChild(ModelEntity(burn.mesh, light(white).apply { setBaseColorTexture(t) }).place(o).also { it.components.set(SortAsUIElementComponent(-59f)) })
        }
        root.addChild(ModelEntity(halo.mesh, light(white)).place(o).also { it.components.set(SortAsUIElementComponent(-61f)) })
        Shaders.params("Puff") { set("Drift", 0.16f) }?.let { root.addChild(ModelEntity(dust.mesh, it.material).place(o).also { e -> e.components.set(SortAsUIElementComponent(-58f)) }) }
        root.addChild(ModelEntity(grains.mesh, glow(white, 1f)).place(o))
    }

    /** Begins a new ring round where the player is now. */
    fun begin() {
        circle.clear(); on = true; pouring = true; stain = 0f; poke = 0f; hot.fill(0f); lay.fill(0f); woke = 99f
        stand()
        Log.i(Kit.TAG, "ring: round (%.2f, %.2f)".format(centre.x, centre.z))
    }

    /** The ring as it was left, whole, for when she speaks of it again. */
    fun recall() { if (!on) stand(); circle.close(); on = true; pouring = false; lay.fill(1f); woke = 0f }

    private fun stand() {
        centre = Vector3(ctx.eye.x, ctx.floor + 0.006f, ctx.eye.z)
        top?.removeFromParent(); top = null
        if (table.real && table.outline.size >= 3) Shaders.load("Hide")?.let { m ->
            top = meshEntity("table-hide", m) { val o = table.outline; for (i in 1 until o.size - 1) { val y = table.at.y - 0.012f; quad(Vector3(o[0].x, y, o[0].z), Vector3(o[i].x, y, o[i].z), Vector3(o[i + 1].x, y, o[i + 1].z), Vector3(o[0].x, y, o[0].z)) } }.also { ctx.root.addChild(it) }
        }
    }

    /** True once it is closed. */
    fun poured(): Boolean { if (circle.closed) { if (pouring) woke = 0f; pouring = false; return true }; return false }
    /** A hand is out over the floor. */
    var working = false
        private set
    fun poke() { poke = 9f }

    fun clear() { on = false; pouring = false; falling.clear(); circle.clear(); top?.removeFromParent(); top = null; stain = 0f }

    private fun at(a: Float, r: Float = R) = Vector3(centre.x - sin(a) * r, centre.y, centre.z - cos(a) * r)

    private var fake = 0f
    /** Pours for a run with no player: a hand carried slowly round. */
    fun autoplay(dt: Float) {
        fake += dt * 0.95f
        val p = at(fake, 0.48f)
        table.fakeHandAt(table.local(Vector3(p.x, ctx.eye.y - 0.45f, p.z)))
    }

    fun update(dt: Float) {
        clock += dt
        working = false
        if (pouring) {
            if (poke > 0f) { poke -= dt; circle.pour((9f - poke) * 1.0f, dt, 1f); working = true }
            for (k in 0..1) {
                val h = ctx.jointPos[k * Joint.N + Joint.PALM] ?: continue
                val dx = h.x - centre.x; val dz = h.z - centre.z
                // A hand held out from the body and below the shoulders.
                if (hypot(dx, dz) < 0.22f || h.y > ctx.eye.y - 0.18f) continue
                val a = atan2(-dx, -dz)
                working = true
                circle.pour(a, dt)
                val to = at(a)
                repeat(3) {
                    if (falling.size >= 250) return@repeat
                    // Thrown just so far that it comes down on the ring.
                    val t = kotlin.math.sqrt(2f * (h.y - centre.y).coerceAtLeast(0.1f) / 9.8f)
                    falling += Fall(h.x + jit(0.02f), h.y - 0.03f, h.z + jit(0.02f), (to.x - h.x) / t + jit(0.16f), 0f, (to.z - h.z) / t + jit(0.16f))
                }
            }
            circle.settle(dt)
            hiss -= dt
            if (working && hiss <= 0f) { hiss = 5.6f; around.play("salt", at(circle.last), 0.7f) }
        }
        val it = falling.iterator()
        while (it.hasNext()) { val f = it.next(); f.vy -= 9.8f * dt; f.x += f.vx * dt; f.y += f.vy * dt; f.z += f.vz * dt; if (f.y < centre.y) it.remove() }
        // It glows where it has just come down, and in a wave both ways round when it closes.
        woke += dt; fallingAt = if (working) 1f else (fallingAt - dt / 1.2f).coerceAtLeast(0f)
        for (i in 0 until Circle.N) {
            val k = circle[i]
            var a = (i + 0.5f) * TAU / Circle.N - circle.last; while (a > TAU / 2) a -= TAU; while (a < -TAU / 2) a += TAU
            var g = if (k > lay[i] + 1e-4f) 0.45f else 0f
            if (woke < 3f && kotlin.math.abs(a) < woke * 2.7f) g = maxOf(g, 1f - smooth((woke - 1.3f) / 1.5f))
            // It never quite goes out: it breathes.
            g = maxOf(g, k * (0.13f + 0.04f * sin(clock * 0.9f + i * 0.26f)))
            g = maxOf(g, stain * (0.30f + 0.10f * sin(clock * 1.9f + i * 0.17f)))
            hot[i] = ease(hot[i], g, dt, if (g > hot[i]) 0.14f else 0.8f); lay[i] = k
        }
        paint()
    }

    private fun jit(s: Float) = (rnd.nextFloat() - 0.5f) * s

    private var drawn = false
    private fun paint() {
        if (!on && !drawn) return
        drawn = on
        chalk.begin(); burn.begin(); halo.begin(); grains.begin(); dust.eye(ctx.eye); dust.begin()
        if (on) {
            val e = ctx.eye; val n = Circle.N; val per = n / Chalk.STRIPS
            val cr = 0.84f * light * (1f - 0.35f * stain); val cg = 0.82f * light * (1f - 0.95f * stain); val cb = 0.77f * light * (1f - 0.95f * stain)
            // Gold as it burns, and red once it has turned.
            val hr = 0.95f; val hg = 0.62f * (1f - 0.93f * stain); val hb = 0.24f * (1f - 0.90f * stain)
            for (i in 0 until n) {
                val p = (i + n - 1) % n; val q = (i + 1) % n
                val l0 = (circle[p] + circle[i]) / 2; val l1 = (circle[i] + circle[q]) / 2
                // Where it has still to lie the lines show faintly, to be followed.
                val wait = if (pouring) 0.20f + 0.08f * sin(clock * 2.4f + i * 0.35f) else 0f
                val h0 = maxOf((hot[p] + hot[i]) / 2, wait * (1f - l0)); val h1 = maxOf((hot[i] + hot[q]) / 2, wait * (1f - l1))
                val a0 = TAU * i / n; val a1 = TAU * (i + 1) / n
                val u0 = maxOf(0.0006f, (i % per) / per.toFloat()); val u1 = minOf(0.9994f, (i % per + 1) / per.toFloat())
                for (j in 0 until ROWS) {
                    val f0 = j / ROWS.toFloat(); val f1 = (j + 1f) / ROWS
                    val v0 = 1f - (i / per + 1 - f0) / Chalk.STRIPS; val v1 = 1f - (i / per + 1 - f1) / Chalk.STRIPS
                    val r0 = SIZE * (Chalk.IN + (Chalk.OUT - Chalk.IN) * f0); val r1 = SIZE * (Chalk.IN + (Chalk.OUT - Chalk.IN) * f1)
                    val p00 = at(a0, r0); val p10 = at(a1, r0); val p11 = at(a1, r1); val p01 = at(a0, r1)
                    if (l0 + l1 > 0.02f) chalk.open().let { v -> if (v >= 0) {
                        chalk.at(v, p00, u0, v0, cr, cg, cb, smooth(l0 * 1.15f)); chalk.at(v + 1, p10, u1, v0, cr, cg, cb, smooth(l1 * 1.15f))
                        chalk.at(v + 2, p11, u1, v1, cr, cg, cb, smooth(l1 * 1.15f)); chalk.at(v + 3, p01, u0, v1, cr, cg, cb, smooth(l0 * 1.15f))
                    } }
                    if (h0 + h1 > 0.02f) burn.open().let { v -> if (v >= 0) {
                        burn.at(v, p00, u0, v0, hr * h0, hg * h0, hb * h0); burn.at(v + 1, p10, u1, v0, hr * h1, hg * h1, hb * h1)
                        burn.at(v + 2, p11, u1, v1, hr * h1, hg * h1, hb * h1); burn.at(v + 3, p01, u0, v1, hr * h0, hg * h0, hb * h0)
                    } }
                }
            }
            for (s in 0 until n / 2) {
                val i0 = s * 2; val i1 = (i0 + 2) % n
                val g0 = hot[i0] * circle[i0]; val g1 = hot[i1] * circle[i1]
                if (g0 + g1 < 0.02f) continue
                val a0 = TAU * i0 / n; val a1 = TAU * (i0 + 2) / n
                for (j in 0 until BANDS) {
                    val b0 = j * 2f / BANDS - 1f; val b1 = (j + 1) * 2f / BANDS - 1f
                    // Soft to nothing at both edges.
                    val w0 = (1f - b0 * b0).let { it * it } * 0.50f; val w1 = (1f - b1 * b1).let { it * it } * 0.50f
                    val v = halo.open(); if (v < 0) break
                    halo.at(v, at(a0, R + SPREAD * b0), 0f, 0f, hr * g0 * w0, hg * g0 * w0, hb * g0 * w0); halo.at(v + 1, at(a1, R + SPREAD * b0), 0f, 0f, hr * g1 * w0, hg * g1 * w0, hb * g1 * w0)
                    halo.at(v + 2, at(a1, R + SPREAD * b1), 0f, 0f, hr * g1 * w1, hg * g1 * w1, hb * g1 * w1); halo.at(v + 3, at(a0, R + SPREAD * b1), 0f, 0f, hr * g0 * w1, hg * g0 * w1, hb * g0 * w1)
                }
            }
            // Mist stands low over the lines, lit from under, and creeps round.
            for (m in 0 until MIST) {
                val s = (m * 0.618f) % 1f
                val a = (TAU * m / MIST + clock * 0.025f) % TAU; val c = (a / TAU * n).toInt().coerceIn(0, n - 1)
                val k = circle[c]; if (k < 0.02f) continue
                val h = hot[c]; val o = at(a, R + 0.14f * (s - 0.5f) + 0.05f * sin(clock * 0.31f + m))
                dust.color((0.34f * light + 0.55f * h) * (1f - 0.1f * stain), (0.29f * light + 0.34f * h) * (1f - 0.8f * stain), (0.22f * light + 0.12f * h) * (1f - 0.8f * stain), k * (0.20f + 0.16f * h))
                dust.puff(o.x, o.y + 0.09f + 0.10f * s + 0.03f * sin(clock * 0.4f + m * 1.9f), o.z, 0.42f + 0.16f * s, s, 0.25f + 0.15f * sin(clock * 0.23f + m), m * 1.7f + clock * 0.05f)
            }
            // Dust goes up where it lands.
            if (fallingAt > 0f && pouring) for (i in 0 until PUFFS) {
                val f = (clock * 0.55f + i / PUFFS.toFloat()) % 1f; val o = at(circle.last + 0.35f * sin(i * 2.4f), R + 0.10f * sin(i * 4.1f))
                dust.color(0.42f * light, 0.40f * light, 0.36f * light, 0.22f * fallingAt * sin(f * TAU / 2))
                dust.puff(o.x, o.y + 0.04f + 0.16f * f, o.z, 0.14f + 0.24f * f, i * 0.23f, f, i + clock * 0.2f)
            }
            grains.color(0.95f, 0.94f, 0.92f, 1f)
            for (f in falling) grains.mote(f.x, f.y, f.z, 0.0040f, e.x, e.y, e.z)
        }
        chalk.end(); burn.end(); halo.end(); grains.end(); dust.end()
    }

    private companion object {
        /** How large it is laid, of the size it was painted for: within a small room. */
        const val SIZE = 0.92f
        /** Metres from the player to the middle of it. */
        const val R = Chalk.MID * SIZE
        const val ROWS = 2
        const val PUFFS = 8
        const val MIST = 30
        /** The light on the floor: how far to either side (metres), in how many bands. */
        const val SPREAD = 0.46f
        const val BANDS = 6
    }
}
