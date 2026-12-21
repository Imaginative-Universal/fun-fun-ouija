package com.jamesashley.ouija.spell

import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.P2
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.BakeMesh
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.Embers
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlin.random.Random

/**
 * The great seal on the basement table, alight: its lines are streams of red fire, a ring of sparks winds itself round it
 * and spins, signs travel round that, and as the hand stays down figures lift off the wood one above another, turning
 * against each other, with threads climbing from the points of the star to the palm. (After Arcana Lab's Gateway and
 * Scarlet.) Its light is added to what is behind it, which needs the dark room: over a lit one it would not show.
 * Everything swells and sinks smoothly; nothing blinks. All in the table's frame.
 */
class Mandala(private val ctx: SceneContext, private val table: BoardSet) {
    private val c = Vector3(0f, 0.2f, 0f)
    private val half = Vector3(1.2f, 1f, 1.2f)
    private val light = Motes(2, c, half, "seal-light")
    private val smoke = Puffs(SMOKES, c, half, "seal-smoke")
    private val fire = Ribbons(900, c, half, "seal-fire")
    private val signs = DynLines(SIGNS * 4, c, half, "seal-signs")
    private val sparks = DynLines(EMBERS, c, half, "seal-sparks")
    private val embers = Embers(EMBERS).also { it.floor = 0.002f }
    private val wheel = Shaders.params("Wheel") { set("Gain", 0f); set("Wound", 0f); set("Spin", 0.12f); set("Fly", 0.8f); set("Reach", 0.45f) }
    private val ring = wheel?.let { p -> BakeMesh().run { clear(); wheel(); build("seal-wheel") }?.let { ModelEntity(it, p.material).place(PARKED) } }
    private val rnd = Random(11)
    private val pts = FloatArray(64 * 3)

    /** Whether the room is dark enough for it. */
    var on = false
    var gentle = false
    private var clock = 0f
    private var spin = 0f
    private var lit = 0f
    private var wound = 0f
    private var warm = 0f
    private var held = 0f
    private var flare = 0f
    private var due = 0f
    private var blank = true
    /** Seconds to the next beat, and how much of the last one is left. */
    private var next = 0f
    private var beat = 0f
    /** Its heart beats: how loud, 0..1. */
    var throb: (Float) -> Unit = {}

    init {
        fun add(e: Entity, sort: Float) { e.components.set(SortAsUIElementComponent(sort)); table.root.addChild(e) }
        fun dyn(m: MeshResource, mat: Material?, sort: Float) { if (mat != null) add(ModelEntity(m, mat).place(Vector3(0f, 0f, 0f)), sort) }
        dyn(light.mesh, Shaders.params("Spark") { set("Core", 0f) }?.material, -25f)
        ring?.let { add(it, -24f) }
        dyn(smoke.mesh, Shaders.params("Puff") { set("Vein", Color4(1f, 0.06f, 0.03f, 1f)); set("VeinGain", 0.55f); set("Drift", 0.09f) }?.material, -23f)
        dyn(fire.mesh, Shaders.params("FlowAdd") { set("Speed", 0.9f); set("Scale", 9f); set("Warp", 0.55f); set("Core", 0.9f); set("Gain", 1.2f) }?.material, -22f)
        dyn(signs.mesh, Shaders.params("Spark") { set("Core", 0.4f) }?.material, -21f)
        dyn(sparks.mesh, Shaders.params("Spark") { set("Core", 0.8f) }?.material, -20f)
    }

    /** The calling is answered: it flares once, and throws its sparks. */
    fun answer() {
        if (!on || lit < 0.1f) return
        flare = 1f
        repeat(if (gentle) 40 else 110) {
            val a = rnd.nextFloat() * TAU; val v = 0.15f + 0.55f * rnd.nextFloat()
            embers.emit(sin(a) * R, 0.012f, cos(a) * R, sin(a) * v, 0.35f + 0.9f * rnd.nextFloat(), cos(a) * v, 0.6f + 0.8f * rnd.nextFloat(), 1f, 0.16f, 0.05f, 1.5f)
        }
    }

    fun clear() { lit = 0f; wound = 0f; warm = 0f; held = 0f; flare = 0f; embers.clear() }

    /** [done]: how much of the star is drawn, 0..1; [tip]: where the finger is drawing; [heat]: how far the calling has come. */
    fun update(dt: Float, done: Float, tip: P2?, heat: Float, holding: Boolean) {
        val want = if (on && done > 0f) 1f else 0f
        if (want == 0f && lit <= 0.002f && embers.alive == 0) { if (!blank) { hush(); blank = true }; return }
        blank = false
        clock += dt
        lit += (want - lit) * (dt * 1.8f).coerceAtMost(1f)
        wound = (wound + (if (done >= 1f && want > 0f) dt / 2.6f else -dt)).coerceIn(0f, 1f)
        warm += (heat - warm) * (dt * 4f).coerceAtMost(1f)
        held += ((if (holding) 1f else 0f) - held) * (dt * 3f).coerceAtMost(1f)
        flare = (flare - dt / 1.6f).coerceAtLeast(0f)
        spin += dt * (0.12f + 0.9f * warm + 0.5f * flare)
        shed(dt, tip)
        // It is heard from the first line drawn, slow and low; under the hand it quickens, and is loud when the call is answered.
        beat = (beat - dt / 0.55f).coerceAtLeast(0f); next -= dt
        if (want > 0f && next <= 0f) { next = 2.0f - 0.35f * held - 0.85f * warm; beat = 1f; throb((0.18f + 0.20f * done.coerceAtMost(1f) + 0.22f * held + 0.40f * warm).coerceAtMost(1f)) }
        val blaze = lit * (0.50f + 0.10f * beat * beat + 0.18f * warm + 0.45f * smooth(flare) * (if (gentle) 0.4f else 1f))
        wheel?.run { set("Wound", wound); set("Gain", blaze * 0.95f); set("Reach", 0.35f + 0.45f * warm + 0.3f * flare); set("Heat", 0.7f + 0.5f * warm) }
        ring?.move(Vector3(0f, 0.007f, 0f), Quat(X_AXIS, (-PI / 2).toFloat()), R + 0.012f)
        val eye = table.local(ctx.eye)
        fire.eye(eye); smoke.eye(eye)
        light.begin(); smoke.begin(); fire.begin(); signs.begin(); sparks.begin()
        light.color(0.75f, 0.035f, 0.015f, blaze * 0.50f * (0.4f + 0.6f * done)); light.mote(0f, 0.004f, 0f, 0.62f, 0.05f, 10f, 0.02f)
        star(done, blaze)
        if (wound > 0.01f) { circle(0.004f, R, blaze * 0.8f * wound, 0.026f, 0f, 1f); travel(blaze); figures(blaze); threads(blaze) }
        fume()
        embers.draw(sparks, 0.0030f, 1.6f)
        light.end(); smoke.end(); fire.end(); signs.end(); sparks.end()
    }

    private fun hush() {
        ring?.move(PARKED)
        for (d in listOf(light, smoke, fire, signs, sparks)) { d.begin(); d.end() }
    }

    private fun shed(dt: Float, tip: P2?) {
        embers.update(dt)
        // Under the finger, while it is being drawn.
        due += dt * ((if (tip != null && wound <= 0f) 70f else 0f) + wound * (14f + 130f * warm) * (if (gentle) 0.6f else 1f)) * lit
        while (due >= 1f) {
            due -= 1f
            if (tip != null && wound <= 0f) {
                val a = rnd.nextFloat() * TAU; val v = 0.05f + 0.25f * rnd.nextFloat()
                embers.emit(tip.x, 0.008f, -tip.y, sin(a) * v, 0.10f + 0.40f * rnd.nextFloat(), cos(a) * v, 0.25f + 0.5f * rnd.nextFloat(), 1f, 0.18f, 0.05f, 2.2f)
            } else {
                // Off the ring along the way it turns, as from a grindstone.
                val a = rnd.nextFloat() * TAU; val v = 0.18f + (0.25f + 0.45f * warm) * rnd.nextFloat(); val o = 0.10f * rnd.nextFloat()
                embers.emit(cos(a) * R, 0.010f, -sin(a) * R, -sin(a) * v + cos(a) * o, 0.06f + (0.15f + 0.5f * warm) * rnd.nextFloat(), -cos(a) * v - sin(a) * o, 0.35f + 0.6f * rnd.nextFloat(), 1f, 0.15f, 0.04f, 1.6f)
            }
        }
    }

    /** One stream through [n] points of [pts]: a wide red one with a thin hot one in it. */
    private fun stream(n: Int, w: Float, seed: Float, k: Float, run: Float = 0f, along: Ribbons.Along = EVEN) {
        fire.color(0.85f, 0.030f, 0.018f, k); fire.ribbon(pts, n, w, seed, u0 = run, taper = along)
        fire.color(1f, 0.22f, 0.07f, k * 0.6f); fire.ribbon(pts, n, w * 0.36f, seed + 0.37f, u0 = -run, taper = along)
    }

    private fun star(done: Float, k: Float) {
        for (e in 0 until 5) {
            val part = (done * 5f - e).coerceIn(0f, 1f); if (part <= 0.02f) continue
            val a = corner(e); val b = corner(e + 1); val n = 18
            for (i in 0 until n) {
                val t = -0.05f + i / (n - 1f) * (0.05f + part * 1.05f); val lift = sin(t.coerceIn(0f, 1f) * PI.toFloat())
                // It licks upward as a low flame does, more as the calling grows.
                val up = 0.007f + (0.003f + 0.016f * warm) * lift * (0.5f + 0.5f * sin(clock * 2.6f + t * 11f + e * 1.9f))
                val side = (0.0015f + 0.003f * warm) * sin(clock * 3.3f + t * 17f + e)
                pts[i * 3] = a.x + (b.x - a.x) * t + (b.y - a.y) * side * 5f; pts[i * 3 + 1] = up; pts[i * 3 + 2] = -(a.y + (b.y - a.y) * t) + (b.x - a.x) * side * 5f
            }
            stream(n, 0.028f + 0.008f * warm, 0.13f * e, k, along = POINTED)
        }
    }
    private fun corner(i: Int): P2 { val a = TAU * (i % 5) * 2 / 5; return P2(STAR * sin(a), STAR * cos(a)) }

    private fun circle(y: Float, r: Float, k: Float, w: Float, turn: Float, part: Float) {
        val n = 49
        for (i in 0 until n) { val a = turn + TAU * part * i / (n - 1); pts[i * 3] = cos(a) * r; pts[i * 3 + 1] = y + 0.0015f * sin(a * 5f + clock * 2f); pts[i * 3 + 2] = sin(a) * r }
        stream(n, w, 0.71f + r, k, spin * 0.1f)
    }

    /** A figure of [n] corners, joined to every [by]th, lying at height [y]. */
    private fun figure(n: Int, by: Int, y: Float, r: Float, turn: Float, k: Float, w: Float) {
        for (e in 0 until n) {
            val a = turn + TAU * e / n; val b = turn + TAU * (e + by) / n
            for (i in 0 until 6) { val t = i / 5f; pts[i * 3] = r * (sin(a) + (sin(b) - sin(a)) * t); pts[i * 3 + 1] = y; pts[i * 3 + 2] = r * (cos(a) + (cos(b) - cos(a)) * t) }
            stream(6, w, 0.17f * e + y, k)
        }
    }

    /** What lifts off the table, one above another, while the hand is down. */
    private fun figures(blaze: Float) {
        val lift = smooth(warm * 1.15f)
        fun at(i: Int) = smooth((warm - 0.04f - 0.20f * i) / 0.28f) * wound
        fun high(i: Int) = 0.012f + lift * (0.030f + 0.046f * i) + 0.003f * sin(clock * 1.3f + i * 2f)
        at(0).let { k -> if (k > 0.01f) { figure(4, 1, high(0), 0.152f, spin * 0.9f, blaze * 0.8f * k, 0.012f); figure(4, 1, high(0), 0.152f, spin * 0.9f + TAU / 8, blaze * 0.8f * k, 0.012f) } }
        at(1).let { k -> if (k > 0.01f) { circle(high(1), 0.112f, blaze * 0.7f * k, 0.011f, 0f, 1f); figure(6, 2, high(1), 0.110f, -spin * 1.3f, blaze * 0.8f * k, 0.010f) } }
        at(2).let { k -> if (k > 0.01f) { figure(7, 3, high(2), 0.074f, spin * 1.9f, blaze * 0.8f * k, 0.009f); circle(high(2), 0.076f, blaze * 0.6f * k, 0.009f, 0f, 1f) } }
    }

    /** Signs of no alphabet going round outside the ring. */
    private fun travel(blaze: Float) {
        for (i in 0 until SIGNS) {
            val a = TAU * i / SIGNS - spin * 0.35f; val r = R + 0.036f; val y = 0.008f + 0.014f * warm
            val k = blaze * wound * (0.55f + 0.45f * sin(clock * 0.9f + i * 1.7f))
            signs.color(1f * k, 0.16f * k, 0.06f * k)
            // A cell 18 mm wide and 26 mm deep, four strokes between its six points.
            fun p(n: Int): Vector3 { val u = (n % 2 - 0.5f) * 0.018f; val v = (n / 2 - 1) * 0.013f; return Vector3(cos(a) * (r + v) - sin(a) * u, y, sin(a) * (r + v) + cos(a) * u) }
            for (s in 0 until 4) { val m = (hash(i, s) * 6).toInt().coerceAtMost(5); val n = (m + 1 + (hash(i, s + 7) * 5).toInt().coerceAtMost(4)) % 6; signs.rod(p(m), p(n), 0.0040f) }
        }
    }

    /** From the points of the star up to the palm on it. */
    private fun threads(blaze: Float) {
        if (held < 0.02f) return
        val palm = (0..1).firstNotNullOfOrNull { k -> ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) }?.takeIf { abs(it.x) < 0.2f && abs(it.z) < 0.2f && it.y < 0.2f } } ?: Vector3(0f, 0.07f, 0f)
        for (i in 0 until 5) {
            val s = corner(i)
            Ribbons.tendril(pts, 22, Vector3(s.x, 0.008f, -s.y), palm, Vector3(s.x * 0.30f, 0.030f, -s.y * 0.30f), 0.008f + 0.008f * warm, 1.6f, clock * 2.2f + i * 1.3f)
            stream(22, 0.020f + 0.014f * warm, 0.21f * i + 0.5f, blaze * held * 0.9f, clock * 0.25f)
        }
    }

    private fun fume() {
        val k = lit * (0.10f + 0.30f * warm) * wound
        if (k > 0.01f) for (i in 0 until SMOKES) {
            val ph = clock * (0.16f + 0.06f * hash(i, 3)) + hash(i, 4); val f = ph - floor(ph); val id = i * 13 + floor(ph).toInt() * 7
            val a = hash(id, 1) * TAU; val r = R * (0.5f + 0.6f * hash(id, 2))
            smoke.color(0.050f, 0.004f, 0.005f, k * smooth(f * 5f) * (1f - f))
            smoke.puff(cos(a) * r * (1f - 0.3f * f), 0.02f + 0.26f * f, sin(a) * r * (1f - 0.3f * f), 0.09f + 0.14f * f, hash(id, 5), 0.15f + 0.6f * f, a + f)
        }
    }

    private companion object {
        /** The star's points and the ring, as SpellTable lays them out. */
        const val STAR = 0.125f; const val R = 0.140f
        const val SIGNS = 16; const val EMBERS = 320; const val SMOKES = 12
        val EVEN = Ribbons.Along { 1f }
        val POINTED = Ribbons.Along { t -> smooth(minOf(t, 1f - t) / 0.09f) }
        fun hash(i: Int, k: Int): Float { val v = abs(sin(i * 1.2913f + k * 7.823f) * 4375.85f); return v - floor(v) }
    }
}
