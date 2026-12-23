package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Knocks
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.Prop
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * What a seance of the old sort had: questions answered by knocks, once for no and twice for yes, by them ("answer") and by
 * the player ("knocks"); and a tambourine, a violin and a tin trumpet that rise and play with nobody holding them, each
 * heard from where it hangs. Models from tools/models/props.py ("parlor") and tools/models/herself.py ("violin").
 */
class Parlor(private val ctx: SceneContext, private val table: BoardSet, private val around: Around, private val gentle: () -> Boolean, private val keep: (String, String) -> Unit) : Act() {
    /** [aside]: radians from the way the chair faces, the left positive; [away] metres off; [up] metres from the eyes; [tall] how big. */
    private inner class Thing(val sound: String, val aside: Float, val away: Float, val up: Float, val first: Float, val every: Float, val loud: Float) {
        val e = Entity().place(PARKED).also { ctx.root.addChild(it) }
        var at = PARKED
        var next = 0f
        /** Metres it has dropped, and how fast it goes; and seconds since it came down on the floor, or -1. */
        var fell = 0f; var speed = 0f; var down = -1f
    }
    private val tambourine = Thing("tambourine", 0.62f, 1.35f, 0.02f, 1.6f, 8.0f, 0.8f)
    private val violin = Thing("violin", -0.66f, 1.45f, 0.06f, 3.2f, 7.9f, 0.7f)
    private val trumpet = Thing("horn", 0.10f, 1.75f, 0.32f, 5.4f, 6.0f, 0.75f)
    private val things = listOf(tambourine, violin, trumpet)
    private var bow: Entity? = null
    private val skins = ArrayList<Prop>()
    private val once = Mutex()
    private var loaded = false

    /** Seconds they have played, or -1; and since they stopped dead, or -1. */
    private var t = -1f
    private var stopped = -1f
    /** All of them lie on the floor. */
    private var crashed = false
    /** They were asked not to play: they only hang there, and are put down gently. */
    private var quiet = false

    private var left = 0
    private var until = 0f
    private var told = 0
    private val knocks = Knocks()
    private var asked = 0f
    private var fake = 0f
    private var working = 0f
    /** Each knock of the player's is given back from somewhere in the room. */
    private val echoes = ArrayList<Pair<Float, Vector3>>()
    private var clock = 0f
    /** The table's top, for whoever knocks with a pinch: no hand is seen then. */
    private val top = Entity().also { pickable(it, Vector3(0.24f, 0.02f, 0.16f)) }

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 2 && lesson == 4) load() }
    override fun began(l: Lesson) { clear(); if (l.beats.any { it.what == "instruments" }) ctx.scope.launch { load() } }

    private suspend fun load() = once.withLock {
        if (loaded) return@withLock
        ctx.prop("parlor")?.let { p ->
            skins += p
            fun of(n: String) = p.parts.firstOrNull { it.getName() == n }?.also { it.removeFromParent() }
            of("tambourine")?.let { tambourine.e.addChild(it.place(Vector3(0f, 0f, 0f))) }
            of("trumpet")?.let { trumpet.e.addChild(it.place(Vector3(0f, -0.2f, 0f))) }
            bow = of("bow")?.also { violin.e.addChild(it.place(PARKED)) }
        }
        ctx.prop("violin")?.let { skins += it; violin.e.addChild(it.root.place(Vector3(0f, -0.18f, 0f))) }
        loaded = true
    }

    override val atWork get() = working > 0f
    override fun busy(b: Beat) = b.what == "answer" && left > 0 || b.what == "instruments" && !loaded || b.what == "instruments_out" && t >= 0f && !crashed

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "answer" -> { left = b.num("n", 1f).toInt(); until = 0.7f; told++; Log.i(Kit.TAG, "parlor: they knock $left") }
            "instruments" -> { t = 0f; stopped = -1f; crashed = false; quiet = b.flag("quiet"); for (p in skins) p.fade(1f); for (o in things) { o.next = o.first; o.fell = 0f; o.speed = 0f; o.down = -1f }; Log.i(Kit.TAG, if (quiet) "parlor: they were told not to play" else "parlor: they play") }
            "instruments_out" -> if (t >= 0f && stopped < 0f) stopped = 0f
            else -> return false
        }
        return true
    }
    /** Knocks and music are over when they are over. */
    override fun redo(b: Beat): Boolean = b.what in setOf("answer", "instruments", "instruments_out")

    /** Where they knock from: under the table by turns with the walls, and the third time from above. */
    private fun from(): Vector3 = when (told % 3) { 1 -> table.world(Vector3(0f, -0.03f, -0.15f)); 2 -> off(-0.9f, 2.4f, -0.2f); else -> off(0.2f, 1.1f, 1.15f) }
    private fun off(aside: Float, away: Float, up: Float) = (table.yaw + aside).let { h -> Vector3(ctx.eye.x - sin(h) * away, ctx.eye.y + up, ctx.eye.z - cos(h) * away) }

    // ---------------------------------------------------------------- the player's own knocks
    override fun rite(b: Beat, dt: Float): Boolean? {
        if (b.what != "knocks") return null
        if (asked == 0f) { knocks.clear(); if (top.getParent() == null) table.root.addChild(top.place(Vector3(0f, 0.01f, 0.05f))) }
        asked += dt
        val l = table.knuckles(0); val r = table.knuckles(1)
        if (l != null && l < 0.14f || r != null && r < 0.14f) working = 0.5f
        val was = knocks.fell
        knocks.update(dt, l, r)
        if (knocks.fell != was) Log.i(Kit.TAG, "parlor: a hand fell %.3f m at %.2f m/s, to %.3f".format(knocks.fell, knocks.speed, knocks.stopped))
        if (knocks.struck) heard()
        val said = knocks.answer ?: if (asked > LEFT) "YES".also { Log.i(Kit.TAG, "parlor: nobody knocked") } else return false
        keep(b.text("fact"), said); done()
        Log.i(Kit.TAG, "parlor: ${b.text("fact")} $said, ${knocks.count} knocks")
        return true
    }
    private fun heard() {
        working = 1f
        around.rap(table.world(Vector3(0.05f, 0f, 0.05f)), 0.7f)
        echoes += 0.34f to off(2.4f - 1.1f * knocks.count, 1.7f, -0.1f)
        Log.i(Kit.TAG, "parlor: knock ${knocks.count}")
    }
    private fun done() { asked = 0f; fake = 0f; ctx.fake[1] = null; top.removeFromParent() }

    override fun pinch(e: Entity): Boolean {
        if (e != top || asked <= 0f) return false
        if ((0..1).any { ctx.jointPos[it * Joint.N + Joint.PALM] != null }) return true
        knocks.click(); heard(); return true
    }

    override fun auto(b: Beat, dt: Float): Boolean {
        if (b.what != "knocks") return false
        fake += dt
        val n = if (ctx.flag("refuse")) 1 else 2
        val u = fake - 1.6f; val i = if (u < 0f) -1 else (u / 0.5f).toInt()
        val y = if (i !in 0 until n) 0.10f else 0.10f - 0.095f * sin(PI.toFloat() * (u - i * 0.5f) / 0.5f)
        table.fakeHandAt(Vector3(0.12f, y, 0.02f))
        return true
    }

    override fun clear() {
        t = -1f; stopped = -1f; crashed = false; left = 0; told = 0; echoes.clear(); knocks.clear()
        if (asked > 0f) done()
        for (o in things) o.e.move(PARKED)
    }

    override fun update(dt: Float) {
        clock += dt; working -= dt
        val k = if (gentle()) 0.5f else 1f
        if (left > 0) { until -= dt; if (until <= 0f) { left--; until = 0.42f; around.rap(from(), 0.95f * k) } }
        for (i in echoes.indices.reversed()) { val (w, p) = echoes[i]; if (w - dt <= 0f) { echoes.removeAt(i); around.rap(p, 0.9f * k) } else echoes[i] = (w - dt) to p }
        if (t >= 0f) play(dt, k)
    }

    // ---------------------------------------------------------------- the instruments
    private fun play(dt: Float, k: Float) {
        t += dt
        if (stopped >= 0f) stopped += dt
        val still = stopped >= 0f; val soft = quiet || gentle()
        for ((i, o) in things.withIndex()) {
            val up = smooth((t - 0.5f * i) / 2.4f)
            if (!still) {
                // They come up from under the edge of the table and drift round, a little nearer all the time.
                val a = o.aside + 0.16f * sin(t * 0.35f + i * 2f)
                val d = o.away - 0.022f * t.coerceAtMost(16f) + 0.06f * sin(t * 0.5f + i)
                val p = off(a, d, o.up + 0.05f * sin(t * 0.8f + i * 1.7f))
                o.at = Vector3(p.x, p.y - (1f - up) * 0.95f, p.z)
                o.next -= dt
                if (o.next <= 0f && !quiet) { o.next = o.every; around.follow(o.sound, o.loud * k) { o.at } }
            } else if (stopped > HANG) {
                // Dead, for as long as a breath is held; and then dropped. Gently, they are only put down.
                if (o.down < 0f) { if (soft) o.fell += dt * 0.45f else { o.speed += 9.8f * dt; o.fell += o.speed * dt } } else o.down += dt
            }
            val rests = ctx.floor + (when (o) { tambourine -> 0.027f; violin -> 0.056f; else -> 0.048f })
            val drop = (o.at.y - rests).coerceAtLeast(0.01f)
            if (still && o.down < 0f && o.fell >= drop) { o.down = 0f; landed(o, k, soft) }
            // It turns over as it drops, just so far that it lands as such a thing lies; dropped, it hops once, and then it lies still.
            val laid = if (o.down >= 0f) 1f else (o.fell / drop).coerceIn(0f, 1f).let { if (soft) smooth(it) else kotlin.math.sqrt(it) }
            val hop = if (soft || o.down < 0f || o.down > HOP) 0f else (o.down / HOP).let { 4f * it * (1f - it) }
            val y = if (o.down >= 0f) rests + 0.05f * hop else o.at.y - o.fell
            val yaw = kotlin.math.atan2(ctx.eye.x - o.at.x, ctx.eye.z - o.at.z)
            val on = if (still) 0f else 1f
            val held = when (o) {
                // Shaken: its skin toward the player.
                tambourine -> yawQuat(yaw) * Quat(X_AXIS, 1.05f + 0.10f * on * sin(t * 21f) * smooth(sin(t * 1.3f) * 2f)) * Quat(Z, 0.12f * sin(t * 0.9f))
                // As it is held under a chin that is not there.
                violin -> yawQuat(yaw + 0.35f) * Quat(X_AXIS, -0.35f) * Quat(Z, 0.95f + 0.05f * on * sin(t * 1.1f))
                // Its mouth comes round to the player's face.
                else -> yawQuat(yaw) * Quat(X_AXIS, 1.35f + 0.10f * on * sin(t * 0.7f))
            }
            val lies = when (o) {
                tambourine -> yawQuat(yaw + 0.5f) * Quat(X_AXIS, 0.10f * hop)
                // On its back, the bow across it.
                violin -> yawQuat(yaw + 0.9f) * Quat(X_AXIS, (-PI / 2).toFloat() + 0.12f * hop)
                // On the rim of its bell and its mouthpiece.
                else -> yawQuat(yaw - 1.1f) * Quat(X_AXIS, (PI / 2).toFloat() - 0.145f - 0.12f * hop)
            }
            val q = if (still) turn(held, lies, laid) else held
            o.e.move(if (up <= 0f) PARKED else Vector3(o.at.x, y, o.at.z), q)
        }
        // The bow saws at the strings by itself, slowly one way and slowly back.
        bow?.move(Vector3(0.17f * sin(t * 1.9f) * (if (still) 0f else 1f), -0.045f, 0.062f), Quat(Z, 0.10f * sin(t * 0.8f)))
        if (still && !crashed && things.all { it.down >= 0f }) { crashed = true; Log.i(Kit.TAG, "parlor: they lie on the floor") }
        // They lie there a while, and then there is less and less of them.
        val gone = if (crashed) (things.minOf { it.down } - LIES) / FADES else 0f
        if (gone > 0f) for (p in skins) p.fade(1f - smooth(gone.coerceAtMost(1f)))
        if (gone >= 1f) { t = -1f; for (o in things) o.e.move(PARKED); Log.i(Kit.TAG, "parlor: they are gone") }
    }

    private fun landed(o: Thing, k: Float, soft: Boolean) {
        val p = Vector3(o.at.x, ctx.floor + 0.05f, o.at.z)
        if (soft) around.play("tips", p, 0.35f * k) else if (o != trumpet) around.play("crash", p, if (o == tambourine) 1f else 0.6f)
    }

    /** From [a] to [b] by the shorter way, [k] of it. */
    private fun turn(a: Quat, b: Quat, k: Float): Quat {
        val s = if (a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w < 0f) -1f else 1f
        val x = a.x + (b.x * s - a.x) * k; val y = a.y + (b.y * s - a.y) * k; val z = a.z + (b.z * s - a.z) * k; val w = a.w + (b.w * s - a.w) * k
        val n = 1f / kotlin.math.sqrt(x * x + y * y + z * z + w * w).coerceAtLeast(1e-4f)
        return Quat(x * n, y * n, z * n, w * n)
    }

    private companion object {
        val Z = Vector3(0f, 0f, 1f)
        /** Seconds a knock is waited for. */
        const val LEFT = 30f
        /** Seconds they hang there after they have stopped. */
        const val HANG = 1.1f
        /** Seconds of the one hop they make, that they lie there after it, and that they take to fade. */
        const val HOP = 0.26f
        const val LIES = 2.2f
        const val FADES = 3f
    }
}
