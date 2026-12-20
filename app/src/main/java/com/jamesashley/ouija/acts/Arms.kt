package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Spell
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Runes
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.basis
import com.jamesashley.ouija.kit.scene.circ
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.dot3
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The four spells of the fifth playthrough, as the hands do them: a ward (a flat palm held out), a bolt (gathered between
 * two palms, then pushed), a sign (traced in the air with a finger) and salt (a handful, thrown). [aim] is where they go;
 * [lands] is called when one arrives there. The sign is our own invention.
 */
class Arms(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
           private val aim: () -> Vector3, private val lands: (Spell) -> Unit) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val lines = DynLines(900, c, half, "arms-lines")
    private val fume = Puffs(14, c, half, "arms-fume")
    private val sparks = Motes(220, c, half, "arms-sparks")
    private val bowl = Entity().also { pickable(it, Vector3(0.15f, 0.10f, 0.15f)); table.root.addChild(it.place(PARKED)) }

    /** The hands can do them. */
    var on = false
    /** The sign hangs in the air to be traced. */
    var sign = false
        set(v) { if (v && !field) hang(); field = v }
    /** The bowl of salt is on the table. */
    var salt = false

    /** How firmly the ward stands, 0 to 1. */
    var ward = 0f
        private set
    private var wardAt = PARKED
    private var wardOut = Vector3(0f, 0f, -1f)
    private var struck = 0f
    private var charge = 0f
    private var ball = PARKED
    private var held = PARKED
    private val full = BooleanArray(2)
    private var traced = 0
    private var mid = PARKED
    private var right = Vector3(1f, 0f, 0f)
    private val up = Vector3(0f, 1f, 0f)
    private var clock = 0f
    private var blank = true
    /** Seconds since a hand last did any of it. */
    var idle = 9f
        private set

    private class Shot(val spell: Spell, val from: Vector3) { var t = 0f }
    private val shots = ArrayList<Shot>()

    init {
        ctx.wear(lines.mesh, glow(Color4(1f, 1f, 1f, 1f), 1f), -20f)
        ctx.wear(fume.mesh, Shaders.params("Puff") { set("Vein", Color4(0.6f, 1f, 0.9f, 1f)); set("VeinGain", 1.2f); set("Drift", 0.3f) }?.material, -21f)
        ctx.wear(sparks.mesh, Shaders.params("Mote")?.material, -19f)
        fun clay(r: Float, g: Float, b: Float) = UnlitMaterial.create().apply { setBaseColor(Color4(r, g, b, 1f)); setCullingMode(MaterialCullingMode.NONE) }
        fun band(name: String, m: UnlitMaterial, r0: Float, y0: Float, r1: Float, y1: Float) = bowl.addChild(meshEntity(name, m) {
            fun p(r: Float, y: Float, n: Int): Vector3 { val a = TAU * (n % 32) / 32; return Vector3(cos(a) * r, y, sin(a) * r) }
            for (k in 0 until 32) quad(p(r0, y0, k), p(r0, y0, k + 1), p(r1, y1, k + 1), p(r1, y1, k))
        }.place(Vector3(0f, 0f, 0f)))
        // Unlit, so each band carries its own light: foot, side and lip; then the salt heaped inside.
        val side = listOf(Triple(0.030f, 0.000f, 0.050f), Triple(0.050f, 0.018f, 0.075f), Triple(0.062f, 0.038f, 0.105f), Triple(0.066f, 0.048f, 0.17f), Triple(0.058f, 0.046f, 0.09f))
        for ((a, b) in side.zipWithNext()) band("salt-bowl", clay(a.third, a.third * 0.72f, a.third * 0.55f), a.first, a.second, b.first, b.second)
        for (i in 0 until 3) { val s = 0.60f + 0.10f * i; band("salt-heap", clay(s, s * 0.98f, s * 0.94f), 0.058f - 0.019f * i, 0.040f + 0.006f * i, (0.039f - 0.019f * i).coerceAtLeast(0.001f), 0.046f + 0.006f * i) }
    }

    fun clear() { on = false; sign = false; salt = false; ward = 0f; charge = 0f; shots.clear(); full.fill(false); traced = 0; bowl.move(PARKED) }
    /** Something has been turned aside by the ward. */
    fun rang() { struck = 1f }

    private fun flatTo(p: Vector3) = Vector3(p.x - ctx.eye.x, 0f, p.z - ctx.eye.z).normalized()

    /** Hangs the sign within reach, square to the player. */
    private fun hang() {
        traced = 0
        val f = flatTo(aim())
        mid = Vector3(ctx.eye.x + f.x * 0.42f, ctx.eye.y - 0.20f, ctx.eye.z + f.z * 0.42f); right = Vector3(-f.z, 0f, f.x)
    }

    private fun throwIt(s: Spell, from: Vector3) {
        shots += Shot(s, from); idle = 0f
        Log.i(Kit.TAG, "arms: $s cast")
        when (s) { Spell.BOLT -> sounds.play("flame", 0.8f, from); Spell.SIGIL -> sounds.play("bell", 0.5f, from); Spell.SALT -> around.play("salt", from, 0.7f); Spell.WARD -> {} }
    }

    fun update(dt: Float) {
        clock += dt; idle += dt; struck = (struck - dt * 1.4f).coerceAtLeast(0f)
        if (both > 0f) { both -= dt; if (both <= 0f) ctx.fake[0] = null }
        bowl.move(if (on && salt) BOWL else PARKED)
        if (on) hands(dt) else { ward = ease(ward, 0f, dt, 0.2f); charge = ease(charge, 0f, dt, 0.2f) }
        for (s in shots) s.t += dt / FLIGHT
        val done = shots.filter { it.t >= 1f }
        shots.removeAll(done.toSet())
        for (s in done) lands(s.spell)
        draw()
    }

    private fun hands(dt: Float) {
        val f = flatTo(aim())
        // The ward: one open hand, its palm to what is coming, held away from the body.
        var best: Vector3? = null
        for (h in ctx.poses) {
            if (!h.tracked || h.flat < 0.35f) continue
            if (dot3(h.normal, f) > 0.62f && dot3(h.palm - ctx.eye, f) > 0.24f) { best = h.palm; wardOut = h.normal }
        }
        best?.let { b -> wardAt = if (ward < 0.05f) b else lerp(wardAt, b, (dt * 14f).coerceAtMost(1f)); idle = 0f }
        ward = (ward + (if (best != null) dt / 0.30f else -dt / 0.35f)).coerceIn(0f, 1f)

        // The bolt: both palms turned to each other.
        val l = ctx.poses[0]; val r = ctx.poses[1]
        val gap = if (l.tracked && r.tracked) r.palm - l.palm else null
        if (gap != null && gap.len() in 0.05f..0.32f && gap.normalized().let { g -> dot3(l.normal, g) > 0.45f && dot3(r.normal, g) < -0.45f }) {
            val now = l.palm + gap * 0.5f
            ball = now; idle = 0f
            charge = (charge + dt / 1.2f).coerceAtMost(1f)
            // While it grows the hands may wander; once it is whole, only a push counts.
            held = if (charge < 1f) now else lerp(held, now, (dt * 1.5f).coerceAtMost(1f))
        } else charge = (charge - dt / 0.6f).coerceAtLeast(0f)
        if (charge > 0.8f && gap != null) {
            val now = l.palm + gap * 0.5f
            val v = dot3((l.velocity + r.velocity) * 0.5f, f); val gone = dot3(now - held, f)
            if (v > 0.45f && gone > 0.05f || gone > 0.13f) { throwIt(Spell.BOLT, now + f * 0.08f); charge = 0f }
        }

        // The sign: along the line with a fingertip, from the bright end.
        if (sign) {
            for (h in ctx.poses) {
                val tip = h.indexTip
                if (!h.tracked || tip == null) continue
                while (traced < SIGN.size && dist(tip, point(traced, mid, SIZE)) < 0.045f) { traced++; idle = 0f; if (traced % 9 == 0) sounds.glint() }
            }
            if (traced >= SIGN.size) { throwIt(Spell.SIGIL, mid); hang() }
        }

        // Salt: a hand into the bowl, and away towards it.
        for ((k, h) in ctx.poses.withIndex()) {
            if (!salt || !h.tracked) { full[k] = false; continue }
            val p = table.local(h.palm); val near = hypot(p.x - BOWL.x, p.z - BOWL.z)
            if (near < 0.075f && p.y < 0.13f) { if (!full[k]) around.play("salt", h.palm, 0.3f); full[k] = true; idle = 0f }
            else if (full[k] && near > 0.11f && h.velocity.len().let { it > 0.7f && dot3(h.velocity, f) > 0.45f * it }) { full[k] = false; throwIt(Spell.SALT, h.palm) }
        }
    }

    private fun point(i: Int, at: Vector3, size: Float) = at + right * (SIGN[i].first * size) + up * (SIGN[i].second * size)

    private fun draw() {
        val busy = on || ward > 0.01f || charge > 0.01f || shots.isNotEmpty()
        if (!busy && blank) return
        lines.begin(); fume.begin(); sparks.begin(); fume.eye(ctx.eye)
        if (ward > 0.01f) shield()
        if (charge > 0.01f) orb(ball, charge)
        if (on && sign) glyph(mid, SIZE, traced)
        for (s in shots) fly(s)
        for (k in 0..1) if (full[k]) ctx.poses[k].takeIf { it.tracked }?.let { h ->
            sparks.color(0.92f, 0.90f, 0.86f, 0.9f)
            for (i in 0 until 10) mote(h.palm + h.normal * 0.02f + Vector3(0.018f * sin(i * 2.4f), 0.008f * sin(i * 5.1f), 0.018f * cos(i * 2.4f)), 0.006f)
        }
        lines.end(); fume.end(); sparks.end(); blank = !busy
    }

    private fun mote(p: Vector3, s: Float) = sparks.mote(p.x, p.y, p.z, s, ctx.eye.x, ctx.eye.y, ctx.eye.z)

    private fun shield() {
        val (u, v) = basis(wardOut); val k = smooth(ward); val at = wardAt + wardOut * 0.07f; val r = (0.13f + 0.06f * k) * (1f + 0.25f * struck)
        lines.color(0.35f + 0.6f * struck, 0.95f, 0.80f - 0.2f * struck, k * (0.75f + 0.25f * struck))
        circ(lines, at, u, v, r, 0.0035f, 56); circ(lines, at, u, v, r * 0.80f, 0.0020f, 48)
        val a = clock * 0.35f
        for (i in 0 until 9) {
            val t = a + TAU * i / 9; val d = u * cos(t) + v * sin(t); val w = v * cos(t) - u * sin(t)
            Runes.draw(lines, i * 5 + 1, at + d * (r * 0.90f), w, d, r * 0.075f, 0.0016f)
        }
        // Three threads across the middle that turn the other way.
        for (i in 0 until 3) { val t = -a * 1.6f + PI.toFloat() * i / 3; val d = (u * cos(t) + v * sin(t)) * (r * 0.80f); lines.rod(at - d, at + d, 0.0014f) }
        fume.color(0.10f, 0.45f, 0.38f, 0.22f * k); fume.puff(at.x, at.y, at.z, r * 2.3f, 0.3f, 0.35f, a)
    }

    private fun orb(p: Vector3, k: Float) {
        val s = 0.04f + 0.09f * smooth(k)
        fume.color(0.45f, 0.85f, 0.95f, 0.85f); fume.puff(p.x, p.y, p.z, s * 1.7f, 0.21f, 0.15f, clock * 2f)
        fume.color(0.95f, 1f, 1f, 0.9f * k); fume.puff(p.x, p.y, p.z, s * 0.8f, 0.63f, 0f, -clock * 3f)
        for (i in 0 until 14) {
            val t = (clock * 0.9f + i * 0.618f) % 1f; val q = i * 2.4f + clock; val r = s * (2.2f - 1.8f * t)
            sparks.color(0.7f, 0.95f, 1f, t); mote(p + Vector3(r * cos(q), r * sin(i * 1.7f + clock * 1.3f), r * sin(q)), 0.005f)
        }
    }

    private fun glyph(at: Vector3, size: Float, done: Int) {
        for (i in 1 until SIGN.size) {
            if (i <= done) lines.color(1f, 0.80f, 0.38f, 1f) else lines.color(0.55f, 0.75f, 0.72f, 0.42f)
            lines.rod(point(i - 1, at, size), point(i, at, size), size * if (i <= done) 0.036f else 0.020f)
        }
        sparks.color(1f, 0.88f, 0.5f, 1f); mote(point(done.coerceAtMost(SIGN.size - 1), at, size), size * (0.17f + 0.04f * sin(clock * 5f)))
    }

    private fun fly(s: Shot) {
        val to = aim(); val k = s.t.coerceIn(0f, 1f)
        when (s.spell) {
            Spell.BOLT -> {
                orb(lerp(s.from, to, k), 1f)
                for (i in 1..10) { sparks.color(0.6f, 0.9f, 1f, 1f - i / 11f); mote(lerp(s.from, to, (k - 0.02f * i).coerceAtLeast(0f)) + Vector3(0.012f * sin(i * 3f + clock * 9f), 0.012f * cos(i * 4f + clock * 7f), 0f), 0.02f * (1f - i / 14f)) }
            }
            Spell.SIGIL -> glyph(lerp(s.from, to, k), SIZE + 0.16f * k, SIGN.size)
            Spell.SALT -> for (i in 0 until 70) {
                val j = (k - 0.16f * ((i * 0.381f) % 1f)).coerceAtLeast(0f); val w = 0.22f * j
                sparks.color(0.95f, 0.93f, 0.88f, 1f)
                mote(lerp(s.from, to, j) + Vector3(w * sin(i * 2.4f), w * sin(i * 1.3f) + j * (1f - j), w * cos(i * 2.4f)), 0.006f)
            }
            Spell.WARD -> {}
        }
    }

    /** The bowl pinched from afar throws a handful by itself. */
    fun pinch(e: Entity): Boolean { if (e != bowl || !on || !salt) return false; throwIt(Spell.SALT, table.world(BOWL + Vector3(0f, 0.12f, 0f))); return true }

    // ---- for a run with no player -------------------------------------------------------------------------------------

    private var acting: Spell? = null
    private var act = 0f
    /** Seconds until the stand-in left hand is taken away again. */
    private var both = 0f

    /** Does [s] with stand-in hands. */
    fun auto(s: Spell, dt: Float) {
        if (s != acting) { acting = s; act = 0f }
        act += dt
        val eye = table.local(ctx.eye)
        fun pose(k: Int, p: Vector3, roll: Float, flat: Boolean) { ctx.fake[k] = (if (flat) FakePose.palm(PARKED) else FakePose.open(PARKED)).also { it.yaw = table.yaw; it.roll = roll; it.wrist = table.world(p) } }
        when (s) {
            Spell.WARD -> pose(1, Vector3(0.10f, eye.y - 0.28f, eye.z - 0.36f), 0f, true)
            Spell.BOLT -> {
                // Gathered for a second and a half, then pushed.
                val go = smooth((act % 2.6f - 1.6f) / 0.35f) * 0.26f; val q = PI.toFloat() / 2
                for (k in 0..1) pose(k, Vector3(if (k == 0) -0.08f else 0.08f, eye.y - 0.28f, eye.z - 0.24f - go), if (k == 0) q else -q, false)
                both = 0.3f
            }
            Spell.SIGIL -> if (sign) table.fakeHandAt(table.local(point(traced.coerceAtMost(SIGN.size - 1), mid, SIZE)))
            Spell.SALT -> { val go = smooth((act % 2.4f - 1.0f) / 0.35f); pose(1, BOWL + Vector3(0f, 0.07f + 0.22f * go, 0.05f - 0.34f * go), 0f, false) }
        }
    }

    private companion object {
        /** Where the bowl stands, in the table's frame: to the right of the board's place. */
        val BOWL = Vector3(0.30f, 0f, 0.0f)
        const val SIZE = 0.115f
        /** Seconds a spell is in the air. */
        const val FLIGHT = 0.55f
        /** The sign: two posts, a peak and a closed eye, in one line. */
        val SIGN: List<Pair<Float, Float>> = run {
            val k = listOf(-0.95f to -0.35f, -0.95f to 0.75f, -0.35f to 0.10f, 0.0f to 0.95f, 0.35f to 0.10f, 0.95f to 0.75f, 0.95f to -0.35f, 0.40f to -0.80f, -0.40f to -0.80f, 0.0f to -0.25f)
            k.zipWithNext().flatMap { (a, b) -> (0 until 5).map { j -> (a.first + (b.first - a.first) * j / 5f) to (a.second + (b.second - a.second) * j / 5f) } } + k.last()
        }
    }
}
