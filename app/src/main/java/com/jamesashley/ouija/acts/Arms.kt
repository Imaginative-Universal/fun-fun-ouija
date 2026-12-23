package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Spell
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.Embers
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Runes
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.basis
import com.jamesashley.ouija.kit.scene.circ
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.dot3
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The four spells of the fifth playthrough, as the hands do them: a ward (a flat palm held out), a bolt (gathered between
 * two palms, then pushed), a sign (traced in the air with a finger) and salt (a handful, thrown). [aim] is where they go;
 * [lands] is called when one arrives there. The bolt is red smoke and strands wound into a ball (after Arcana Lab's
 * Scarlet); the sign is our own invention, and burns where it has been traced.
 */
class Arms(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
           private val aim: () -> Vector3, private val lands: (Spell) -> Unit) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val lines = DynLines(900, c, half, "arms-lines")
    private val fume = Puffs(14, c, half, "arms-fume")
    private val sparks = Motes(220, c, half, "arms-sparks")
    // The bolt: a smoky veil and the bright thread inside it, the smoke round them, and the ball's own body.
    private val veil = Ribbons(1500, c, half, "arms-veil")
    private val thread = Ribbons(1500, c, half, "arms-thread")
    private val haze = Shaders.params("Puff") { set("Vein", Color4(1f, 0.1f, 0.10f, 1f)); set("VeinGain", 0.55f); set("Drift", 0.12f) }
    private val smoke = Puffs(48, c, half, "arms-smoke")
    private val body = Shaders.params("Spirit") {
        set("Scale", 1.7f); set("Wobble", 0.004f); set("Body", 0.6f); set("Rim", 1.1f); set("Streams", 0.85f); set("Speed", 0.9f)
        set("Color", Color4(1f, 0.07f, 0.08f, 1f)); set("Deep", Color4(0.2f, 0f, 0.008f, 1f))
    }
    private val core = body?.let { p -> ModelEntity(MeshResource.createSphere(0.1f), p.material).place(PARKED).also { it.components.set(SortAsUIElementComponent(-22.2f)); ctx.root.addChild(it) } }
    // The sign's fire, and what flies off either.
    private val fire = Ribbons(2600, c, half, "arms-fire")
    private val streaks = DynLines(EMBERS, c, half, "arms-streaks")
    private val embers = Embers(EMBERS)
    private val pts = FloatArray(SIGN.size * 3)
    private val rnd = Random(5)
    private class Burst(val spell: Spell, val at: Vector3) { var t = 0f }
    private val bursts = ArrayList<Burst>()
    private var shed = 0f
    private val bowl = Entity().also { pickable(it, Vector3(0.15f, 0.10f, 0.15f)); table.root.addChild(it.place(PARKED)) }

    /** The hands can do them. */
    var on = false
    /** The sign hangs in the air to be traced. */
    var sign = false
        set(v) { if (v && !field) hang(); field = v }
    /** The bowl of salt is on the table. */
    var salt = false

    /**
     * Against her the spells are another thing: not red strands and fire, but her own foxfire, blue, and the bolt comes apart on
     * its way into as many lights as she will answer to.
     */
    var cold = false
        set(v) {
            if (v == field) return
            field = v
            body?.set("Color", if (v) Color4(0.16f, 0.45f, 1f, 1f) else Color4(1f, 0.07f, 0.08f, 1f)); body?.set("Deep", if (v) Color4(0.01f, 0.03f, 0.26f, 1f) else Color4(0.2f, 0f, 0.008f, 1f))
            haze?.set("Vein", if (v) Color4(0.15f, 0.40f, 1f, 1f) else Color4(1f, 0.1f, 0.10f, 1f))
        }
    /** What the player has left, 0 to 1: their spells are that much smaller. */
    var power = 1f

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
        ctx.wear(smoke.mesh, haze?.material, -23f)
        ctx.wear(veil.mesh, Shaders.params("Flow") { set("Speed", 0.5f); set("Scale", 4.5f); set("Warp", 1.1f); set("Core", 0f) }?.material, -22.8f)
        ctx.wear(fire.mesh, Shaders.params("FlowAdd") { set("Speed", 1.3f); set("Scale", 9f); set("Warp", 0.7f); set("Core", 0.9f); set("Gain", 1.3f) }?.material, -22.6f)
        ctx.wear(thread.mesh, Shaders.params("Flow") { set("Speed", 0.9f); set("Scale", 4f); set("Warp", 0.5f); set("Core", 0.55f) }?.material, -22.5f)
        ctx.wear(streaks.mesh, Shaders.params("Spark") { set("Core", 0.8f) }?.material, -19.5f)
        ctx.scope.launch { ctx.prop("salt")?.let { bowl.addChild(it.root.place(Vector3(0f, 0f, 0f))) } }
    }

    fun clear() { on = false; sign = false; salt = false; ward = 0f; charge = 0f; power = 1f; shots.clear(); bursts.clear(); embers.clear(); full.fill(false); traced = 0; bowl.move(PARKED) }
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
        when (s) { Spell.BOLT -> sounds.play("flame", 0.8f, from); Spell.SIGIL -> { around.play("blaze", from, 1f); scatter(from, SIZE, 70, 0.7f) }; Spell.SALT -> around.play("salt_throw", from, 0.9f); Spell.WARD -> {} }
    }

    fun update(dt: Float) {
        clock += dt; idle += dt; struck = (struck - dt * 1.4f).coerceAtLeast(0f)
        if (both > 0f) { both -= dt; if (both <= 0f) ctx.fake[0] = null }
        bowl.move(if (on && salt) BOWL else PARKED)
        if (on) hands(dt) else { ward = ease(ward, 0f, dt, 0.2f); charge = ease(charge, 0f, dt, 0.2f) }
        for (s in shots) s.t += dt / FLIGHT
        val done = shots.filter { it.t >= 1f }
        shots.removeAll(done.toSet())
        for (s in done) {
            val at = aim()
            if (s.spell == Spell.BOLT || s.spell == Spell.SIGIL) { bursts += Burst(s.spell, at); around.play("fireburst", at, if (s.spell == Spell.SIGIL) 1f else 0.6f) }
            if (s.spell == Spell.SIGIL) scatter(at, BIG, 110, 1.4f) else if (s.spell == Spell.BOLT) shower(at, 110)
            lands(s.spell)
        }
        for (b in bursts) b.t += dt / (if (b.spell == Spell.SIGIL) 1.5f else 0.9f)
        bursts.removeAll { it.t >= 1f }
        embers.floor = ctx.floor; embers.update(dt); smoulder(dt)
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
                while (traced < SIGN.size && dist(tip, point(traced, mid, SIZE)) < 0.045f) { traced++; idle = 0f; if (traced % 9 == 0) sounds.play("flame", 0.25f + 0.45f * traced / SIGN.size, tip) }
            }
            if (traced >= SIGN.size) { throwIt(Spell.SIGIL, mid); hang() }
        }

        // Salt: a hand into the bowl, and away towards it.
        for ((k, h) in ctx.poses.withIndex()) {
            if (!salt || !h.tracked) { full[k] = false; continue }
            val p = table.local(h.palm); val near = hypot(p.x - BOWL.x, p.z - BOWL.z)
            if (near < 0.075f && p.y < 0.13f) { if (!full[k]) around.play("salt_take", h.palm, 0.6f); full[k] = true; idle = 0f }
            else if (full[k] && near > 0.11f && h.velocity.len().let { it > 0.7f && dot3(h.velocity, f) > 0.45f * it }) { full[k] = false; throwIt(Spell.SALT, h.palm) }
        }
    }

    private fun point(i: Int, at: Vector3, size: Float) = at + right * (SIGN[i].first * size) + up * (SIGN[i].second * size)

    private fun draw() {
        val busy = on || ward > 0.01f || charge > 0.01f || shots.isNotEmpty() || bursts.isNotEmpty() || embers.alive > 0
        if (!busy && blank) return
        lines.begin(); fume.begin(); sparks.begin(); fume.eye(ctx.eye)
        for (r in listOf(veil, thread, fire)) { r.begin(); r.eye(ctx.eye) }
        smoke.begin(); smoke.eye(ctx.eye); streaks.begin()
        if (ward > 0.01f) shield()
        if (charge > 0.01f) { strung(charge); orb(ball, charge) }
        if (on && sign) glyph(mid, SIZE, traced)
        for (s in shots) fly(s)
        for (b in bursts) burst(b)
        embers.draw(streaks, 0.007f, 1.6f, 0.04f)
        val whole = shots.lastOrNull { it.spell == Spell.BOLT }
        val r = if (whole != null) radius(1f) else radius(charge)
        core?.move(if (whole != null && cold) PARKED else if (whole != null) lerp(whole.from, aim(), whole.t.coerceIn(0f, 1f)) else if (charge > 0.01f) ball else PARKED, yawQuat(clock * 1.7f), r * (1f + 0.04f * sin(clock * 23f)) / 0.1f)
        for (k in 0..1) if (full[k]) ctx.poses[k].takeIf { it.tracked }?.let { h ->
            sparks.color(0.92f, 0.90f, 0.86f, 0.9f)
            for (i in 0 until 10) mote(h.palm + h.normal * 0.02f + Vector3(0.018f * sin(i * 2.4f), 0.008f * sin(i * 5.1f), 0.018f * cos(i * 2.4f)), 0.006f)
        }
        lines.end(); fume.end(); sparks.end(); veil.end(); thread.end(); fire.end(); smoke.end(); streaks.end(); blank = !busy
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

    private fun radius(k: Float) = (0.016f + 0.034f * smooth(k)) * (0.62f + 0.38f * power)
    private fun chance() = rnd.nextFloat()
    private fun any(): Vector3 { val z = chance() * 2f - 1f; val a = chance() * TAU; val r = sqrt(1f - z * z); return Vector3(cos(a) * r, z, sin(a) * r) }

    /** One strand of the bolt through the first [n] of [pts]: a wide smoky veil, and in it a thin bright thread worn through in places. */
    private fun strand(n: Int, w: Float, seed: Float, k: Float, taper: Ribbons.Along = Ribbons.ENDS, worn: Ribbons.Along = WORN) {
        if (cold) veil.color(0.010f, 0.045f, 0.50f, (k * 0.36f).coerceIn(0f, 1f)) else veil.color(0.55f, 0.003f, 0.018f, (k * 0.36f).coerceIn(0f, 1f)); veil.ribbon(pts, n, w * 3.4f, seed + 0.41f, taper = taper, eaten = worn)
        if (cold) thread.color(0.10f, 0.42f, 1f, (k * 0.9f).coerceIn(0f, 1f)) else thread.color(0.95f, 0.02f, 0.05f, (k * 0.9f).coerceIn(0f, 1f)); thread.ribbon(pts, n, w, seed, taper = taper, eaten = worn)
    }

    private fun red(k: Float, a: Float) = if (cold) smoke.color(0.02f * k, 0.12f * k, 0.9f * k, a) else smoke.color(k, 0.01f * k, 0.045f * k, a)
    private fun blaze(r: Float, g: Float, b: Float, a: Float) = if (cold) fire.color(b * 0.9f, 0.10f + 0.85f * g, r, a) else fire.color(r, g, b, a)
    private fun spark(p: Vector3, v: Vector3, long: Float, gravity: Float, air: Float) = if (cold) embers.emit(p.x, p.y, p.z, v.x, v.y, v.z, long, 0.12f, 0.42f, 1f, gravity, air) else embers.emit(p.x, p.y, p.z, v.x, v.y, v.z, long, 1f, 0.05f + 0.29f * chance(), 0.07f, gravity, air)
    /** [n] sparks out of something struck. */
    fun shower(at: Vector3, n: Int) = repeat(n) { val v = 0.4f + 1.5f * chance(); spark(at, any() * v + UP * 0.3f, 0.5f + 0.9f * chance(), 1.6f, 1.6f) }

    /** What the ball is wound from: coils round the fingers, and strands from each fingertip to its twin. */
    private fun strung(k: Float) {
        fun j(h: Int, i: Int) = ctx.jointPos.getOrNull(h * Joint.N + i)
        for (h in 0..1) for (f in 0 until 4) {
            val a = j(h, Joint.prox(f)) ?: continue; val b = j(h, Joint.tip(f)) ?: continue; val m = j(h, Joint.prox(f) + 1) ?: continue
            Ribbons.tendril(pts, 22, a, b, m - (a + b) * 0.5f, 0.011f, 1.4f, clock * (3f + 3f * k) + f)
            strand(22, 0.009f + 0.008f * k, 0.31f * f + 0.2f * h, 0.15f + 0.85f * k)
        }
        for (f in 0 until 5) {
            val i = if (f == 4) Joint.THUMB_TIP else Joint.tip(f)
            val a = j(0, i) ?: continue; val b = j(1, i) ?: continue
            // They sag to the ball between them.
            Ribbons.tendril(pts, 30, a, b, (ball - (a + b) * 0.5f) * 0.7f, 0.014f + 0.014f * k, 2.1f, clock * (3f + f * 0.6f))
            strand(30, 0.022f, 0.17f * f, 0.75f * smooth(k * 3f))
        }
    }

    /** The ball itself: smoke, a body of its own (the core) and strands going round it at every tilt. */
    private fun orb(p: Vector3, k: Float) {
        val r = radius(k)
        for (j in 0 until 4) { red(0.30f, 0.7f * smooth(k * 4f)); smoke.puff(p.x, p.y, p.z, r * (4.4f + j), 0.27f * j, 0.05f + 0.08f * j, clock * (0.5f + j * 0.25f) * (if (j % 2 == 0) 1f else -1f)) }
        for (j in 0 until 5) {
            val (u, v) = basis(Vector3(sin(j * 2.1f + clock * 0.7f), cos(j * 1.3f), sin(j * 0.7f) + 0.3f).normalized())
            for (i in 0 until 34) { val a = i * 0.2f + clock * (5f + j); put(i, p + u * (cos(a) * r * (1.1f + 0.016f * i)) + v * (sin(a) * r * (1.1f + 0.016f * i))) }
            strand(34, r * 0.36f, 0.21f * j, 0.95f)
        }
    }

    private fun put(i: Int, q: Vector3) { pts[i * 3] = q.x; pts[i * 3 + 1] = q.y; pts[i * 3 + 2] = q.z }

    /**
     * The sign: what has been traced, up to [done], stands in flames; the rest only smoulders, to be followed, and the end
     * to go on from burns brightest. [worn] 0..1: how far it has burnt away.
     */
    private fun glyph(at: Vector3, size: Float, done: Int, worn: Float = 0f) {
        val last = SIGN.size - 1; val k = 1f - worn
        for (i in 1..last) {
            if (i <= done) (if (cold) lines.color(0.45f, 0.75f, 1f, 0.9f * k) else lines.color(1f, 0.62f, 0.22f, 0.9f * k)) else (if (cold) lines.color(0.10f, 0.28f, 0.70f, 0.6f) else lines.color(0.62f, 0.17f, 0.05f, 0.55f))
            lines.rod(point(i - 1, at, size), point(i, at, size), size * if (i <= done) 0.030f else 0.018f)
        }
        val n = done.coerceAtMost(last) + 1
        if (n > 1) {
            for (i in 0 until n) put(i, point(i, at, size) + up * (size * 0.02f * sin(clock * 7f + i)))
            // Deep red about it, orange, and nearly white at the heart.
            blaze(0.90f, 0.07f, 0.01f, k); fire.ribbon(pts, n, size * 0.62f, 0.11f, u0 = clock * 0.15f, taper = Ribbons.ONE, eaten = { worn * 0.9f })
            blaze(1f, 0.30f, 0.04f, k); fire.ribbon(pts, n, size * 0.30f, 0.47f, u0 = -clock * 0.2f, taper = Ribbons.ONE, eaten = { worn * 0.9f })
            blaze(1f, 0.75f, 0.35f, k); fire.ribbon(pts, n, size * 0.11f, 0.83f, u0 = clock * 0.3f, taper = Ribbons.ONE, eaten = { worn })
        }
        // Tongues of it, from every point that burns, each leaping and sinking in its own time.
        for (i in 0 until n) {
            if (done == 0 && i > 0) break
            for (j in 0..1) {
                val beat = 0.5f + 0.5f * sin(clock * (6.1f + 1.3f * ((i * 0.618f) % 1f)) + i * 2.4f + j * 1.9f)
                val tip = i == done.coerceAtMost(last)
                val tall = size * ((if (tip) 0.62f else 0.30f) + 0.42f * beat) * (0.5f + 0.5f * k); val from = point(i, at, size)
                val lean = right * (tall * 0.22f * sin(clock * 3.1f + i * 0.7f + j * 2f))
                Ribbons.tendril(tongue, TONGUE, from, from + up * tall + lean, right * (tall * 0.10f * sin(clock * 5.3f + i)), tall * 0.06f, 0.8f, -clock * 7f + i)
                if (j == 0) blaze(1f, 0.16f, 0.02f, 0.80f * k) else blaze(1f, 0.46f, 0.10f, 0.75f * k)
                fire.ribbon(tongue, TONGUE, size * (if (j == 0) 0.34f else 0.17f), i * 0.173f + j * 0.5f, u0 = -clock * 0.5f, taper = FLAME, eaten = { q -> (worn * 0.8f + 0.75f * q * q).coerceAtMost(1f) })
            }
        }
        if (worn == 0f) { if (cold) sparks.color(0.75f, 0.92f, 1f, 1f) else sparks.color(1f, 0.90f, 0.62f, 1f); mote(point(done.coerceAtMost(last), at, size), size * (0.19f + 0.05f * sin(clock * 5f))) }
        if (done > 0) for (j in 0 until 4) {
            val t = (clock * 0.5f + j * 0.25f) % 1f; val q = point((j * 11 + 3) % n, at, size)
            smoke.color(0.04f, 0.010f, 0.012f, 0.45f * k * sin(t * PI.toFloat())); smoke.puff(q.x, q.y + size * (0.6f + 1.5f * t), q.z, size * (1.0f + 1.2f * t), 0.23f * j, 0.2f + 0.6f * t, clock * 0.3f + j)
        }
    }
    private val tongue = FloatArray(TONGUE * 3)

    /** Embers off everything that burns. */
    private fun smoulder(dt: Float) {
        shed += dt * 60f
        while (shed >= 1f) {
            shed -= 1f
            fun off(at: Vector3, size: Float, done: Int) { val p = point(rnd.nextInt(done.coerceIn(1, SIGN.size)), at, size); spark(p, Vector3((chance() - 0.5f) * 0.12f, 0.10f + 0.28f * chance(), (chance() - 0.5f) * 0.12f), 0.5f + 0.7f * chance(), -0.25f, 1.2f) }
            if (on && sign && traced > 0 && chance() < 0.25f + 0.6f * traced / SIGN.size) off(mid, SIZE, traced)
            for (s in shots) if (s.spell == Spell.SIGIL) repeat(2) { off(lerp(s.from, aim(), s.t.coerceIn(0f, 1f)), lerp1(SIZE, BIG, s.t), SIGN.size) }
            if (charge > 0.4f && chance() < 0.4f * charge) { val d = any(); val p = ball + d * radius(charge); spark(p, d * 0.25f, 0.6f, -0.15f, 1.2f) }
        }
    }
    private fun lerp1(a: Float, b: Float, k: Float) = a + (b - a) * k.coerceIn(0f, 1f)

    /** The sign throws sparks from all along itself. */
    private fun scatter(at: Vector3, size: Float, n: Int, fast: Float) = repeat(n) {
        val p = point(rnd.nextInt(SIGN.size), at, size); val d = any(); val v = fast * (0.3f + 0.7f * chance())
        spark(p, d * v + UP * 0.35f, 0.5f + 0.9f * chance(), 1.2f, 1.6f)
    }
    /** Where a spell has landed: the bolt's strands are thrown out every way; the sign is branded on what it hit, and burns out there. */
    private fun burst(b: Burst) {
        val k = b.t.coerceIn(0f, 1f)
        if (b.spell == Spell.SIGIL) { glyph(aim(), BIG * (1f + 0.25f * smooth(k)), SIGN.size, smooth((k - 0.35f) / 0.65f)); return }
        val out = (1f - (1f - k) * (1f - k)) * 0.42f
        for (j in 0 until 12) {
            val z = 1f - 2f * (j + 0.5f) / 12f; val a = j * 2.399f + b.at.x * 6f; val q = sqrt(1f - z * z); val d = Vector3(cos(a) * q, z, sin(a) * q)
            Ribbons.tendril(pts, 22, b.at + d * (out * 0.3f), b.at + d * (out * (0.8f + 0.4f * ((j * 7) % 5) / 5f)), UP * (-0.06f * k), 0.022f, 1f, j + b.t * 6f)
            strand(22, 0.032f, 0.083f * j, 1.3f * (1f - k), worn = { 0.15f + 0.85f * k })
        }
        red(0.28f, 0.9f * (1f - k))
        for (j in 0 until 5) smoke.puff(b.at.x + 0.06f * k * sin(j * 2f), b.at.y + 0.05f * j * k, b.at.z, (0.20f + 0.4f * k) * (1f + 0.15f * j), 0.23f * j, k * 0.9f, j + k)
    }

    /** The bolt as she gets it: five small lights that part, go round on every side and close on her together. */
    private fun foxfires(from: Vector3, to: Vector3, k: Float) {
        val (u, v) = basis((to - from).normalized()); val r = radius(1f) * 0.62f
        fun on(j: Int, t: Float): Vector3 { val a = TAU * j / 5 + 1.1f * t; val out = 0.34f * sin(t.coerceIn(0f, 1f) * PI.toFloat()); return lerp(from, to, t) + u * (cos(a) * out) + v * (sin(a) * out) }
        for (j in 0 until 5) {
            val p = on(j, k)
            red(0.34f, 0.75f); smoke.puff(p.x, p.y, p.z, r * 5.5f, 0.27f * j, 0.1f, clock + j); smoke.puff(p.x, p.y, p.z, r * 3.4f, 0.27f * j + 0.4f, 0.05f, -clock * 1.6f + j)
            for (q in 0 until 2) {
                val (a1, a2) = basis(Vector3(sin(j * 2.1f + q + clock), cos(j * 1.3f + q), 0.4f).normalized())
                for (i in 0 until 26) { val a = i * 0.26f + clock * (6f + q); put(i, p + a1 * (cos(a) * r * (1f + 0.018f * i)) + a2 * (sin(a) * r * (1f + 0.018f * i))) }
                strand(26, r * 0.5f, 0.21f * j + 0.5f * q, 1f)
            }
            // The way it came, drawn after it.
            for (i in 0 until 24) put(i, on(j, (k - 0.34f * i / 23f).coerceAtLeast(0f)))
            strand(24, r * 0.95f, 0.31f * j, 1f, Ribbons.TAIL) { q -> q * 0.85f }
        }
    }

    private fun fly(s: Shot) {
        val to = aim(); val k = s.t.coerceIn(0f, 1f)
        when (s.spell) {
            Spell.BOLT -> {
                if (cold) { foxfires(s.from, to, k); return }
                val p = lerp(s.from, to, k); orb(p, 1f)
                // Twisting streams behind it, as long as it has had way to go.
                val r = radius(1f); val back = (s.from - to).normalized() * (0.10f + 0.45f * k).coerceAtMost(dist(p, s.from) + 0.10f)
                for (j in 0 until 5) {
                    Ribbons.tendril(pts, 34, p, p + back * (0.7f + 0.12f * j), UP * 0f, r * 0.8f, 1.8f, -clock * 12f + j * 1.26f)
                    strand(34, r * 0.7f, 0.31f * j, 1f, Ribbons.TAIL) { q -> q * 0.85f }
                }
            }
            Spell.SIGIL -> glyph(lerp(s.from, to, k), lerp1(SIZE, BIG, k), SIGN.size)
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
        /** The sign as it lands. */
        const val BIG = 0.27f
        const val EMBERS = 420
        const val TONGUE = 7
        val WORN = Ribbons.Along { k -> 0.18f + 0.22f * sin(k * 9f).let { it * it } }
        /** A tongue of fire: broad a little above its foot, drawn out to a point. */
        val FLAME = Ribbons.Along { k -> sqrt((k * 2.2f).coerceAtMost(1f)) * (1f - k) }
        /** Seconds a spell is in the air. */
        const val FLIGHT = 0.55f
        /** The sign: two posts, a peak and a closed eye, in one line. */
        val SIGN: List<Pair<Float, Float>> = run {
            val k = listOf(-0.95f to -0.35f, -0.95f to 0.75f, -0.35f to 0.10f, 0.0f to 0.95f, 0.35f to 0.10f, 0.95f to 0.75f, 0.95f to -0.35f, 0.40f to -0.80f, -0.40f to -0.80f, 0.0f to -0.25f)
            k.zipWithNext().flatMap { (a, b) -> (0 until 5).map { j -> (a.first + (b.first - a.first) * j / 5f) to (a.second + (b.second - a.second) * j / 5f) } } + k.last()
        }
    }
}
