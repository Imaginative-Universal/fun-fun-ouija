package com.jamesashley.ouija.acts

import com.jamesashley.ouija.core.Poke
import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Runes
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.circ
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.launch

/**
 * The fourth playthrough's table: the player's stars. A wheel of twelve houses lies over the table, low enough to keep
 * clear of what Koko says, and the same sky turns overhead; a hand in the wheel turns both. In one house there is a
 * light on; and something that is no star goes round the rim and tries the doors. The signs on it are invented.
 * [name]: whose stars they are, so that each player has their own.
 */
class Chart(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
            private val gentle: () -> Boolean, private val name: () -> String) : Act() {
    private val c = Vector3(0f, 1.6f, 0f)
    private val half = Vector3(5f, 4f, 5f)
    private val lines = DynLines(900, c, half, "chart-lines")
    private val lights = Motes(STARS + 40, c, half, "chart-stars")
    private val haze = Puffs(16, c, half, "chart-haze")
    private val dark = Dimmer(ctx.root, 1.6f)
    private val touch = Entity().also { pickable(it, Vector3(2.2f * R, 2.2f * R, 0.06f)); table.root.addChild(it.place(PARKED)) }

    private class Star(val a: Float, val up: Float, val size: Float, val phase: Float)
    private var sky: List<Star> = emptyList()
    /** Pairs of stars that stand near each other, joined by a thin line. */
    private var joined: List<Pair<Star, Star>> = emptyList()

    private var out = false
    private var seen = 0f
    private var spin = 0f
    private var spinGoal = 0f
    private var turned = 0f
    private var last = NONE
    private var clock = 0f
    private var working = 0f
    private var near = 0f
    private val pinched = Poke()
    /** The star asked for was pinched. */
    private var chosen = false
    private var fake = 0f
    /** Which of the bright stars is asked for, 1 to 4, and which have been touched. */
    private var asked = 0
    private val lit = BooleanArray(5)
    private val lamp = FloatArray(5)
    private val lampGoal = FloatArray(5)
    private var wrong = false
    private var wrongK = 0f
    private var rim = 0f
    private var stopped = false
    private var big = 0f
    private var bigGoal = 0f

    init {
        ctx.wear(haze.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.02f) }?.material, -38f)
        ctx.wear(lines.mesh, glow(Color4(1f, 1f, 1f, 1f), 0.85f), -37f)
        ctx.wear(lights.mesh, Shaders.params("Mote")?.material, -36f)
    }

    override val atWork get() = working > 0f

    /** The one near to, in the shape of who will come of it. */
    private val shape = Entity().also { ctx.root.addChild(it.place(PARKED)) }
    private val legs = Entity().also { shape.addChild(it.place(Vector3(0f, 0f, 0f))) }
    private var black: List<UnlitMaterial> = emptyList()

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 4 && lesson in 3..4) { if (black.isEmpty()) black = Buer.figure(shape, legs) } }

    override fun began(l: Lesson) {
        if (l.beats.any { it.what == "star_near" }) ctx.scope.launch { if (black.isEmpty()) black = Buer.figure(shape, legs) }
        shape.move(PARKED)
        if (l.beats.none { it.what == "chart_in" }) clear()
    }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "chart_in" -> { clear(); draw(); out = true; sounds.play("whisper", 0.5f, hub()); around.play("blow", Vector3(ctx.eye.x, ctx.eye.y + 1.5f, ctx.eye.z), 0.3f) }
            "chart_out" -> { out = false; sounds.play("breath", 0.5f, hub()) }
            "house" -> { lampGoal[b.num("n", 3f).toInt().coerceIn(1, 4)] = 1f; sounds.play("flame", 0.5f, hub()) }
            "wrong_star" -> { wrong = true; stopped = false; sounds.play("stone", 0.4f, hub()) }
            "star_near" -> { bigGoal = 1f; sounds.play("stone", if (gentle()) 0.4f else 0.8f); around.play("rattle", aloft(), 0.5f) }
            else -> return false
        }
        return true
    }

    /** The sky of one name: always the same for it. */
    private fun draw() {
        val rnd = Random(name().hashCode() * 31 + 7)
        sky = List(STARS) { Star(rnd.nextFloat() * TAU, 0.18f + 1.30f * rnd.nextFloat(), 0.012f + 0.030f * rnd.nextFloat() * rnd.nextFloat(), rnd.nextFloat() * TAU) }
        val bright = sky.sortedByDescending { it.size }.take(26)
        joined = bright.flatMapIndexed { i, s -> bright.drop(i + 1).filter { abs(it.up - s.up) < 0.30f && abs(turn(it.a - s.a)) * cos(s.up) < 0.36f }.take(1).map { s to it } }
    }

    override fun redo(b: Beat): Boolean {
        if (b.what != "star") return super.redo(b)
        val n = b.num("n", 1f).toInt().coerceIn(1, 4); lit[n] = true
        if (n == 4) { wrong = true; stopped = true }
        return true
    }

    override fun rite(b: Beat, dt: Float): Boolean? {
        when (b.what) {
            "turn_sky" -> {
                if (pinched.take()) { spinGoal += 1.9f; return true }
                // Whichever fingertip is lowest in the wheel turns it.
                val tip = tips().filter { (r, _, h) -> r in 0.05f..(R + 0.06f) && abs(h) < 0.11f }.minByOrNull { abs(it.third) }
                if (tip == null) { last = NONE; return false }
                if (last != NONE) {
                    val d = turn(tip.second - last)
                    // A jump is another finger, not a turn.
                    if (abs(d) < 0.5f) { spinGoal += d; turned += abs(d); working = 0.3f }
                }
                last = tip.second
                if (turned < TURNED) return false
                turned = 0f; last = NONE; fake = 0f
                sounds.play("bell", 0.4f, hub())
                return true
            }
            "star" -> {
                val n = b.num("n", 1f).toInt().coerceIn(1, 4); asked = n
                if (n == 4) { wrong = true; stopped = true }
                val at = world(star(n))
                if (pinched.take()) chosen = true
                val on = chosen || (0..1).any { k -> intArrayOf(0, 1).any { f -> ctx.jointPos[k * Joint.N + Joint.tip(f)]?.let { dist(it, at) < 0.045f } == true } }
                if (on) { near += dt; working = 0.3f } else near = 0f
                // The thing on the rim has to come round to a stop before it can be touched.
                if (near < 0.15f && !chosen || n == 4 && abs(turn(rim - REST)) > 0.1f) return false
                chosen = false; near = 0f; asked = 0; lit[n] = true; fake = 0f
                sounds.play(if (n == 4) "stone" else "bell", 0.5f, at)
                Log.i(Kit.TAG, "chart: star $n touched")
                return true
            }
        }
        return null
    }

    /** Both hands' thumb and first fingertips as radius, angle and height over the wheel. */
    private fun tips(): List<Triple<Float, Float, Float>> = (0..1).flatMap { k -> listOfNotNull(ctx.jointPos[k * Joint.N + Joint.tip(0)], ctx.jointPos[k * Joint.N + Joint.tip(1)]) }.map { w ->
        val p = table.local(w) - HUB
        val y = p.y * V.y + p.z * V.z
        Triple(hypot(p.x, y), atan2(y, p.x), p.y * N.y + p.z * N.z)
    }

    override fun auto(b: Beat, dt: Float): Boolean {
        when (b.what) {
            "turn_sky" -> { fake += dt; table.fakeHandAt(on(0.14f, -2.2f + fake * 0.9f, 0.01f)) }
            "star" -> table.fakeHandAt(star(b.num("n", 1f).toInt().coerceIn(1, 4)))
            else -> return false
        }
        return true
    }

    override fun pinch(e: Entity): Boolean { if (e != touch || !out) return false; pinched.set(); return true }

    override fun clear() {
        out = false; seen = 0f; dark.level = 0f; turned = 0f; last = NONE; near = 0f; pinched.clear(); chosen = false; asked = 0; fake = 0f
        spin = 0f; spinGoal = 0f; wrong = false; wrongK = 0f; stopped = false; big = 0f; bigGoal = 0f
        lit.fill(false); lamp.fill(0f); lampGoal.fill(0f); touch.move(PARKED); shape.move(PARKED)
    }

    /** In the table's frame: [r] from the hub at the angle [a], [h] out of the wheel. */
    private fun on(r: Float, a: Float, h: Float = 0f) = HUB + U * (r * cos(a)) + V * (r * sin(a)) + N * h
    private fun world(p: Vector3) = table.world(p)
    private fun hub() = world(HUB)
    private fun star(n: Int) = if (n == 4) on(R + 0.012f, rim, 0.012f) else on(0.155f, spin + TAU * (HOUSES[n] + 0.5f) / 12, 0.012f)
    /** Where the wheel in the sky stands: ahead of the table and well above it. */
    private fun aloft() = table.world(Vector3(0.75f, 1.35f, -2.3f))

    private fun turn(a: Float): Float { var d = a % TAU; if (d > PI) d -= TAU; if (d < -PI) d += TAU; return d }

    override fun update(dt: Float) {
        clock += dt; working -= dt
        seen = ease(seen, if (out) 1f else 0f, dt, if (out) 1.4f else 0.8f)
        if (seen < 0.01f && !out) { if (dark.level != 0f) dark.level = 0f; touch.move(PARKED); shape.move(PARKED); blank(); return }
        dark.follow(ctx.eye); dark.level = 0.72f * seen
        touch.move(if (out) HUB else PARKED, Quat(X_AXIS, -(PI / 2).toFloat() + LEAN))
        spin = ease(spin, spinGoal, dt, 0.18f)
        wrongK = ease(wrongK, if (wrong) 1f else 0f, dt, 0.8f)
        // It rolls until it is asked for, and then on round to the near side of the wheel, where it stops.
        if (!stopped) rim = turn(rim - 0.75f * dt) else { var left = turn(rim - REST); if (left < 0f) left += TAU; if (left > 0.02f && left < TAU - 0.05f) rim = turn(rim - (0.35f + left).coerceAtMost(1.6f) * dt) }
        big = ease(big, bigGoal, dt, 2.2f)
        for (n in 1..4) lamp[n] = ease(lamp[n], lampGoal[n], dt, 1f)
        blanked = false
        lines.begin(); lights.begin(); haze.begin(); haze.eye(ctx.eye)
        wheel(); above()
        lines.end(); lights.end(); haze.end()
    }

    private var blanked = true
    private fun blank() { if (blanked) return; blanked = true; lines.begin(); lights.begin(); haze.begin(); lines.end(); lights.end(); haze.end() }

    private fun mote(p: Vector3, s: Float) { lights.mote(p.x, p.y, p.z, s, ctx.eye.x, ctx.eye.y, ctx.eye.z) }

    private fun wheel() {
        val k = smooth(seen); val o = hub()
        val u = world(HUB + U) - o; val v = world(HUB + V) - o
        lines.color(0.46f, 0.50f, 0.62f, 0.85f * k)
        circ(lines, o, u, v, R * k, 0.0022f, 60); circ(lines, o, u, v, (R - 0.036f) * k, 0.0012f, 60); circ(lines, o, u, v, 0.052f * k, 0.0014f, 28)
        for (h in 0 until 12) {
            val a = spin + TAU * h / 12
            lines.color(0.34f, 0.38f, 0.50f, 0.60f * k)
            lines.rod(world(on(0.052f, a)), world(on(R * k, a)), 0.0012f)
            val m = a + TAU / 24; val r = R - 0.018f
            lines.color(0.62f, 0.56f, 0.40f, 0.85f * k)
            Runes.draw(lines, h + 5, world(on(r * k, m)), u * -sin(m) + v * cos(m), u * -cos(m) + v * -sin(m), 0.020f, 0.0014f)
        }
        // A thirteenth, where there was no room for one.
        if (wrongK > 0.01f) { val a = spin + TAU * 8.28f / 12; lines.color(0.62f, 0.10f, 0.06f, 0.8f * wrongK); lines.rod(world(on(0.052f, a)), world(on(R, a)), 0.0018f) }
        // The same stars as overhead, small.
        for ((i, s) in sky.withIndex()) { if (i % 3 != 0) continue; val p = world(on(0.06f + 0.155f * (1f - s.up / 1.5f), s.a + spin, 0.004f)); val b = 0.5f * k; lights.color(b, b, 1.1f * b); mote(p, 0.0045f) }
        for (n in 1..3) {
            val p = world(star(n)); val ask = asked == n
            val b = k * (if (ask) 1.1f + 0.35f * sin(clock * 3f) else if (lit[n]) 0.9f else 0.45f)
            lights.color(b, 0.92f * b, 0.72f * b); mote(p, if (ask) 0.034f else 0.022f)
        }
        for (n in 1..4) if (lamp[n] > 0.02f) window(n, lamp[n])
        if (wrongK > 0.01f) roller(world(on(R + 0.012f, rim, 0.012f)), u, v, 0.019f, 0.0020f, rim * -9f, wrongK)
    }

    /** A small lighted window standing up out of its house, and the head of whoever is in it. */
    private fun window(n: Int, k: Float) {
        val at = if (n == 4) on(0.185f, REST) else on(0.155f, spin + TAU * (HOUSES[n] + 0.5f) / 12)
        val p = world(at + Vector3(0f, 0.030f + 0.010f * k, 0f))
        val x = world(at + U) - world(at); val y = Vector3(0f, 1f, 0f)
        haze.color(0.85f, 0.48f, 0.16f, 0.75f * k); haze.puff(p.x, p.y, p.z, 0.085f, 0.3f * n, 0f, 0f)
        val w = 0.017f; val h = 0.024f
        lines.color(0.05f, 0.03f, 0.02f, k)
        fun bar(x0: Float, y0: Float, x1: Float, y1: Float) { lines.rod(p + x * x0 + y * y0, p + x * x1 + y * y1, 0.0026f) }
        bar(-w, -h, w, -h); bar(w, -h, w, h); bar(w, h, -w, h); bar(-w, h, -w, -h); bar(0f, -h, 0f, h); bar(-w, 0.004f, w, 0.004f)
        // Very patient: it only leans.
        val lean = 0.003f * sin(clock * 0.5f); val e = (ctx.eye - p).let { it * (1f / dist(ctx.eye, p).coerceAtLeast(0.1f)) }
        haze.color(0.006f, 0.004f, 0.004f, 0.95f * k)
        haze.puff(p.x + x.x * lean + e.x * 0.006f, p.y - 0.004f, p.z + x.z * lean + e.z * 0.006f, 0.022f, 0.7f, 0f, 0f)
        haze.puff(p.x + x.x * lean + e.x * 0.006f, p.y - 0.021f, p.z + x.z * lean + e.z * 0.006f, 0.032f, 0.2f, 0f, 0f)
    }

    /** What goes round: a ring and five bent legs, too small to be sure of. */
    private fun roller(o: Vector3, u: Vector3, v: Vector3, r: Float, w: Float, a0: Float, k: Float) {
        lines.color(0.95f, 0.22f, 0.07f, 0.95f * k)
        circ(lines, o, u, v, r * 0.42f, w, 18)
        for (i in 0 until 5) {
            val a = a0 + TAU * i / 5
            fun p(q: Float, t: Float) = o + u * (q * r * cos(t)) + v * (q * r * sin(t))
            lines.rod(p(0.42f, a), p(0.78f, a + 0.20f), w); lines.rod(p(0.78f, a + 0.20f), p(1f, a - 0.12f), w)
        }
        lights.color(0.9f * k, 0.26f * k, 0.08f * k); mote(o, r * 1.3f)
    }

    /** The same thing near to: black, with a dull fire behind it. */
    private fun wheel(o: Vector3, r: Float, a0: Float, k: Float) {
        haze.color(0.30f, 0.055f, 0.015f, 0.55f * k); haze.puff(o.x, o.y, o.z, r * 4.2f, 0.4f, 0.1f, clock * 0.05f)
        haze.color(0.62f, 0.17f, 0.04f, 0.65f * k); haze.puff(o.x, o.y, o.z, r * 2.6f, 0.1f, 0f, -clock * 0.08f)
        shape.move(o, ctx.facing(o), r.coerceAtLeast(0.001f)); legs.move(Vector3(0f, 0f, 0f), Quat(Z_AXIS, a0))
        for (m in black) { m.setBaseColor(Color4(0.020f, 0.012f, 0.012f, 1f)); m.setOpacity(0.96f * k) }
    }

    private fun above() {
        val k = smooth((seen - 0.25f) / 0.75f); if (k <= 0f) return
        fun at(s: Star): Vector3 { val a = s.a + spin; return Vector3(ctx.eye.x + SKY * cos(s.up) * cos(a), ctx.eye.y + SKY * sin(s.up), ctx.eye.z + SKY * cos(s.up) * sin(a)) }
        for (s in sky) { val b = k * (0.75f + 0.18f * sin(clock * 0.9f + s.phase)); lights.color(0.86f * b, 0.92f * b, b); mote(at(s), s.size * 1.5f) }
        lines.color(0.30f, 0.36f, 0.50f, 0.40f * k)
        for ((p, q) in joined) lines.rod(at(p), at(q), 0.004f)
        // Nearer than any star, and turning.
        if (big > 0.01f) {
            val g = smooth(big) * smooth(seen); wheel(aloft(), (if (gentle()) 0.40f else 0.62f) * g, -clock * 0.5f, g)
        }
    }

    private companion object {
        const val STARS = 260
        const val SKY = 3.2f
        /** The wheel's radius, metres. */
        const val R = 0.235f
        /** How far its far edge is lifted, radians. */
        const val LEAN = 0.42f
        /** Its middle, in the table's frame: clear of Menu and Quit on the left, and under Koko's words. */
        val HUB = Vector3(0.09f, 0.135f, 0.0f)
        val U = Vector3(1f, 0f, 0f)
        val V = Vector3(0f, sin(LEAN), -cos(LEAN))
        val N = Vector3(0f, cos(LEAN), sin(LEAN))
        /** The houses of the three bright stars; the first is not used. */
        val HOUSES = intArrayOf(0, 1, 4, 8)
        /** Where on the rim the thing that is no star stops: the near side, toward the player. */
        val REST = -(PI / 2).toFloat()
        /** Radians a hand must turn the wheel, there and back counted alike. */
        const val TURNED = 1.6f
        const val NONE = 1e6f
    }
}
