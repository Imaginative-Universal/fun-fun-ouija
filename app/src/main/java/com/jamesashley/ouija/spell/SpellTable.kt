package com.jamesashley.ouija.spell

import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.P2
import com.jamesashley.ouija.core.Sigil
import com.jamesashley.ouija.core.Trace
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** The magics worked on the table with bare hands: lines drawn with a fingertip, a candle, a coin. All in the table's frame. */
class SpellTable(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, candles: Candles) {
    private val white = Color4(1f, 1f, 1f, 1f)
    private val box = Vector3(0.6f, 0.3f, 0.5f)
    private val lines = DynLines(700, Vector3(0f, 0f, 0f), box, "spell-lines")
    private val grains = Motes(900, Vector3(0f, 0f, 0f), box, "spell-salt")

    private var line: List<P2> = emptyList()
    private var trace: Trace? = null
    private var salt = false
    private var salted: List<P2> = emptyList()
    private var sealing = false
    private var sealed: List<P2> = emptyList()
    /** How much of the great seal has been drawn, 0..1, and the point it has come to. */
    val drawn get() = if (sealed.isNotEmpty()) 1f else trace?.takeIf { sealing && line.isNotEmpty() }?.let { it.next / line.size.toFloat() } ?: 0f
    val tip get() = if (sealing) trace?.target else null
    /** The seal is alight ([Mandala]): its plain lines are not drawn. */
    var alight = false
    /** How brightly the finished seal burns, 0..1. */
    var heat = 0f
    private var clock = 0f
    private var cursor: P2? = null
    private val pad = Entity().place(PARKED).also { pickable(it, Vector3(0.5f, 0.02f, 0.36f)); table.root.addChild(it) }

    private val taper = candles.taper("ivory", TALL, 1f)
    private val candle = taper.root.also { pickable(it, Vector3(0.1f, 0.2f, 0.1f)); table.root.addChild(it) }
    var lit = false
        private set
    /** The candle's flame, in the table's frame, and how strongly it burns. */
    val flame get() = Vector3(CANDLE.x, TALL + 0.02f, CANDLE.z)
    val burn get() = if (lit) taper.burn else 0f
    private var near = 0f
    private var poked = false

    private val coin = Entity().place(PARKED).also { e ->
        e.addChild(Coin.make())
        pickable(e, Vector3(0.1f, 0.06f, 0.1f))
        table.root.addChild(e)
    }
    private var coinAt: Vector3? = null
    private var coinSpeed = 0f

    /** Each palm's place last frame and its smoothed velocity, in the table's frame. */
    private val palm = arrayOfNulls<Vector3>(2)
    private val drift = Array(2) { Vector3(0f, 0f, 0f) }

    init {
        table.root.addChild(ModelEntity(lines.mesh, glow(white, 0.95f)).place(Vector3(0f, 0f, 0f)))
        table.root.addChild(ModelEntity(grains.mesh, glow(white, 1f)).place(Vector3(0f, 0f, 0f)))
    }


    /** Lays out [shape] to be traced: "sigil" (of [name]) or "salt", the ring. */
    fun draw(shape: String, name: String) {
        salt = shape == "salt"; sealing = shape == "seal"
        line = when (shape) {
            "salt" -> List(49) { val a = (2 * PI * it / 48).toFloat(); P2(0.165f * sin(a), 0.165f * cos(a)) }
            "seal" -> List(6) { val a = (2 * PI * it * 2 / 5).toFloat(); P2(0.125f * sin(a), 0.125f * cos(a)) }
            else -> Sigil.points(name).map { it * 0.13f }
        }
        // A grain every 12 mm; a finger passes within two and a half centimetres.
        trace = Trace(line, 0.026f, 0.012f)
        line = Trace.resample(line, 0.012f)
        pad.move(Vector3(0f, 0f, 0f))
    }

    fun traced(): Boolean {
        val t = trace ?: return true
        if (!t.done) return false
        if (salt) salted = line
        if (sealing) sealed = line
        trace = null; line = emptyList(); cursor = null
        pad.move(PARKED)
        return true
    }

    fun candleIn() { lit = false; taper.out(); candle.move(CANDLE) }
    fun coinIn() { coinAt = COIN; coinSpeed = 0f }

    /** Puts back what [what] had left when the lesson was left; for "seal", the great one, drawn. */
    fun redo(what: String, name: String) {
        when (what) {
            "candle" -> candleIn()
            "light" -> lit = true
            "coin" -> coinIn()
            "pull" -> coinAt = Vector3(COIN.x, COIN.y, HOME_Z)
            "seal" -> { draw("seal", name); sealed = line; trace = null; line = emptyList(); pad.move(PARKED) }
        }
    }

    /** True once the wick has been touched long enough to catch. */
    fun light(dt: Float): Boolean {
        val wick = table.world(CANDLE + Vector3(0f, TALL + 0.012f, 0f))
        val d = tips().minOfOrNull { dist(it, wick) } ?: 9f
        near = if (d < 0.045f) near + dt else 0f
        if (near > 0.35f || poked) { poked = false; lit = true; sounds.play("flame", 0.6f, wick) }
        return lit
    }

    /** True once the coin has come across the table. It follows a hand drawn back toward the player, and slides on a little. */
    fun pull(dt: Float): Boolean {
        val c = coinAt ?: return true
        val beckon = (0..1).maxOf { k ->
            val p = palm[k]
            if (p != null && p.y in 0.0f..0.40f && kotlin.math.abs(p.x - c.x) < 0.25f && p.z > c.z - 0.05f) drift[k].z else 0f
        }
        if (poked) { poked = false; coinSpeed = 0.5f }
        coinSpeed = if (beckon > 0.10f) maxOf(coinSpeed, beckon * 0.7f).coerceAtMost(0.5f) else coinSpeed * (1f - 2.2f * dt).coerceAtLeast(0f)
        coinAt = Vector3(c.x, c.y, (c.z + coinSpeed * dt).coerceAtMost(HOME_Z))
        return coinAt!!.z >= HOME_Z - 0.002f
    }

    /** A hard quick wave of either hand. */
    fun flicked() = poked.also { poked = false } || (0..1).any { drift[it].len() > 0.95f }

    private fun tips(): List<Vector3> = (0..1).flatMap { k -> listOfNotNull(ctx.jointPos[k * Joint.N + Joint.tip(0)], ctx.jointPos[k * Joint.N + Joint.tip(1)]) }

    /** A gaze-and-pinch works each magic too, for players whose hands are not seen well. */
    fun pinch(e: Entity): Boolean {
        if (e == pad && trace != null) { cursor = trace!!.target; return true }
        if (e == candle || e == coin) { poked = true; return true }
        return false
    }
    fun pinchAny() { poked = true }
    fun dragBy(d: Vector3): Boolean { val c = cursor ?: return false; val l = table.local(table.world(Vector3(0f, 0f, 0f)) + d); cursor = c + P2(l.x, l.y - l.z); return true }
    fun dragEnd() { cursor = null }

    private var fakeAt = P2(0f, 0f)
    /** Works [what] for a run with no player. */
    fun autoplay(what: String, dt: Float) {
        when (what) {
            "trace" -> trace?.target?.let { t ->
                val d = t - fakeAt
                fakeAt += if (d.len > 0.22f * dt) d * (0.22f * dt / d.len) else d
                table.fakeHandAt(Vector3(fakeAt.x, 0.008f, -fakeAt.y))
            }
            "light" -> table.fakeHandAt(CANDLE + Vector3(0f, TALL + 0.02f, 0f))
            "pull" -> table.fakeHandAt(Vector3(0f, 0.06f, -0.04f + 0.07f * sin(clock * 5f)))
            "flick" -> table.fakeHandAt(Vector3(0.18f * sin(clock * 10f), 0.15f, 0f))
        }
    }

    /** Seconds since the line last grew, its length so far, and how fast it grows (metres, seconds). */
    private var rubbed = 9f
    private var grown = 0f
    private var pen = 0f

    fun clear() {
        trace = null; line = emptyList(); salted = emptyList(); sealed = emptyList(); heat = 0f; cursor = null
        pad.move(PARKED); candle.move(PARKED); lit = false; taper.out(); coinAt = null
    }

    fun update(dt: Float) {
        clock += dt
        for (k in 0..1) {
            val p = ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) }
            val q = palm[k]
            // A hand that jumps was lost and found again, not waved.
            val v = if (p != null && q != null && dt > 0f) (p - q) * (1f / dt) else Vector3(0f, 0f, 0f)
            drift[k] = drift[k] + ((if (v.len() > 4f) Vector3(0f, 0f, 0f) else v) - drift[k]) * (dt * 14f).coerceAtMost(1f)
            palm[k] = p
        }
        trace?.let { t ->
            var on = cursor?.takeIf { t.touch(it) }
            for (w in tips()) { val l = table.local(w); if (l.y in -0.03f..0.035f && t.touch(P2(l.x, -l.z))) on = P2(l.x, -l.z) }
            if (on != null) rubbed = 0f
        }
        // The pencil is heard while the line grows, as fast as it grows.
        rubbed += dt
        val far = trace?.let { t -> (1 until minOf(t.next, line.size)).sumOf { i -> kotlin.math.hypot(line[i].x - line[i - 1].x, line[i].y - line[i - 1].y).toDouble() }.toFloat() } ?: 0f
        if (dt > 0f) pen += ((far - grown).coerceAtLeast(0f) / dt - pen) * (dt * 8f).coerceAtMost(1f)
        grown = far
        sounds.grease(if (trace == null || salt || rubbed > 0.18f) 0f else pen.coerceIn(0.03f, 0.4f), dt, trace?.target?.let { table.world(up(it)) })
        // It chatters over the wood as it comes, so the light runs round it.
        val tilt = 0.16f * coinSpeed.coerceAtMost(0.5f)
        coin.move(coinAt?.let { Vector3(it.x, it.y + tilt * Coin.R, it.z) } ?: PARKED, Quat(Vector3(cos(clock * 24f), 0f, sin(clock * 24f)), tilt))
        taper.light(lit); taper.update(dt, CANDLE, table.local(ctx.eye))
        paint()
    }

    private fun paint() {
        lines.begin(); grains.begin()
        val t = trace
        if (t != null) {
            for (i in 1 until line.size) {
                val done = i < t.next
                if (done && (salt || sealing && alight)) continue
                val ahead = (i - t.next) in 0..6
                if (done) lines.color(0.95f, 0.10f, 0.16f, 0.95f) else lines.color(1f, 0.86f, 0.55f, if (ahead) 0.85f else 0.28f)
                lines.rod(up(line[i - 1]), up(line[i]), if (done) 0.0045f else 0.0025f)
            }
            t.target?.let { m -> val r = 0.006f + 0.003f * sin(clock * 6f); lines.color(1f, 0.95f, 0.8f, 1f); lines.rod(up(m) + Vector3(-r, 0f, 0f), up(m) + Vector3(r, 0f, 0f), r * 2) }
        }
        if (sealed.isNotEmpty() && !alight) {
            val b = 0.45f + 0.10f * sin(clock * 2.4f) + 0.55f * heat
            lines.color(b.coerceAtMost(1f), 0.06f + 0.35f * heat, 0.07f + 0.12f * heat, 0.95f)
            for (i in 1 until sealed.size) lines.rod(up(sealed[i - 1]), up(sealed[i]), 0.004f + 0.003f * heat)
            for (i in 0 until 48) { val a = (2 * PI * i / 48).toFloat(); val c = (2 * PI * (i + 1) / 48).toFloat(); lines.rod(up(P2(0.140f * sin(a), 0.140f * cos(a))), up(P2(0.140f * sin(c), 0.140f * cos(c))), 0.003f + 0.002f * heat) }
        }
        val poured = if (t != null && salt) line.take(t.next) else salted
        if (poured.isNotEmpty()) {
            val rnd = Random(4); val eye = table.local(ctx.eye)
            for (p in poured) for (k in 0 until 10) {
                val s = 0.82f + rnd.nextFloat() * 0.18f
                grains.color(s, s, s, 1f)
                val h = rnd.nextFloat()
                grains.mote(p.x + (rnd.nextFloat() - 0.5f) * 0.013f, 0.0015f + h * h * 0.004f, -p.y + (rnd.nextFloat() - 0.5f) * 0.013f, 0.0022f, eye.x, eye.y, eye.z)
            }
        }
        lines.end(); grains.end()
    }

    private fun up(p: P2) = Vector3(p.x, 0.003f, -p.y)

    private companion object {
        const val TALL = 0.104f
        const val HOME_Z = 0.13f
        val CANDLE = Vector3(0.19f, 0f, -0.10f)
        val COIN = Vector3(0f, 0.0004f, -0.17f)
    }
}
