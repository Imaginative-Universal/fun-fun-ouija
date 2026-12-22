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
        var fell = 0f; var speed = 0f; var tilt = 0f
    }
    private val tambourine = Thing("tambourine", 0.62f, 1.35f, 0.02f, 1.6f, 8.0f, 0.8f)
    private val violin = Thing("violin", -0.66f, 1.45f, 0.06f, 3.2f, 7.9f, 0.7f)
    private val trumpet = Thing("horn", 0.10f, 1.75f, 0.32f, 5.4f, 6.0f, 0.75f)
    private val things = listOf(tambourine, violin, trumpet)
    private var bow: Entity? = null
    private val once = Mutex()
    private var loaded = false

    /** Seconds they have played, or -1; and since they stopped dead, or -1. */
    private var t = -1f
    private var stopped = -1f
    private var crashed = false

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
            fun of(n: String) = p.parts.firstOrNull { it.getName() == n }?.also { it.removeFromParent() }
            of("tambourine")?.let { tambourine.e.addChild(it.place(Vector3(0f, 0f, 0f))) }
            of("trumpet")?.let { trumpet.e.addChild(it.place(Vector3(0f, -0.2f, 0f))) }
            bow = of("bow")?.also { violin.e.addChild(it.place(PARKED)) }
        }
        ctx.prop("violin")?.let { violin.e.addChild(it.root.place(Vector3(0f, -0.18f, 0f))) }
        loaded = true
    }

    override val atWork get() = working > 0f
    override fun busy(b: Beat) = b.what == "answer" && left > 0 || b.what == "instruments" && !loaded || b.what == "instruments_out" && t >= 0f && !crashed

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "answer" -> { left = b.num("n", 1f).toInt(); until = 0.7f; told++; Log.i(Kit.TAG, "parlor: they knock $left") }
            "instruments" -> { t = 0f; stopped = -1f; crashed = false; for (o in things) { o.next = o.first; o.fell = 0f; o.speed = 0f; o.tilt = 0f }; Log.i(Kit.TAG, "parlor: they play") }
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
        val low = Array<Float?>(2) { null }
        for (k in 0..1) for (f in 0 until 4) for (j in intArrayOf(Joint.prox(f), Joint.prox(f) + 1, Joint.tip(f))) ctx.jointPos[k * Joint.N + j]?.let { table.local(it) }?.let { p ->
            if (abs(p.x) < 0.75f && abs(p.z) < 0.55f && p.y > -0.08f) low[k] = minOf(low[k] ?: 9f, p.y)
        }
        if (low.any { it != null && it < 0.14f }) working = 0.5f
        knocks.update(dt, low[0], low[1])
        if (knocks.struck) heard()
        val said = knocks.answer ?: if (asked > LEFT) "YES".also { Log.i(Kit.TAG, "parlor: nobody knocked") } else return false
        keep(b.text("fact"), said); done()
        Log.i(Kit.TAG, "parlor: ${b.text("fact")} $said")
        return true
    }
    private fun heard() {
        working = 1f
        around.play("rap", table.world(Vector3(0.05f, 0f, 0.05f)), 0.3f)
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
        if (left > 0) { until -= dt; if (until <= 0f) { left--; until = 0.42f; around.play("rap", from(), 0.95f * k) } }
        for (i in echoes.indices.reversed()) { val (w, p) = echoes[i]; if (w - dt <= 0f) { echoes.removeAt(i); around.play("rap", p, 0.9f * k) } else echoes[i] = (w - dt) to p }
        if (t >= 0f) play(dt, k)
    }

    // ---------------------------------------------------------------- the instruments
    private fun play(dt: Float, k: Float) {
        t += dt
        if (stopped >= 0f) stopped += dt
        val still = stopped >= 0f
        for ((i, o) in things.withIndex()) {
            val up = smooth((t - 0.5f * i) / 2.4f)
            if (!still) {
                // They come up from under the edge of the table and drift round, a little nearer all the time.
                val a = o.aside + 0.16f * sin(t * 0.35f + i * 2f)
                val d = o.away - 0.022f * t.coerceAtMost(16f) + 0.06f * sin(t * 0.5f + i)
                val p = off(a, d, o.up + 0.05f * sin(t * 0.8f + i * 1.7f))
                o.at = Vector3(p.x, p.y - (1f - up) * 0.95f, p.z)
                o.next -= dt
                if (o.next <= 0f) { o.next = o.every; around.follow(o.sound, o.loud * k) { o.at } }
            } else if (stopped > HANG) {
                // Dead, for as long as a breath is held; and then dropped. Gently, they are only put down.
                if (gentle()) o.fell += dt * 0.45f else { o.speed += 9.8f * dt; o.fell += o.speed * dt; o.tilt += dt * (3f + i) }
            }
            val y = (o.at.y - o.fell).coerceAtLeast(ctx.floor + 0.03f)
            val gone = crashed && stopped > HANG + 3.2f
            val yaw = kotlin.math.atan2(ctx.eye.x - o.at.x, ctx.eye.z - o.at.z)
            val on = if (still) 0f else 1f
            val q = when (o) {
                // Shaken: its skin toward the player.
                tambourine -> yawQuat(yaw) * Quat(X_AXIS, 1.05f + 0.10f * on * sin(t * 21f) * smooth(sin(t * 1.3f) * 2f) + o.tilt) * Quat(Z, 0.12f * sin(t * 0.9f))
                // As it is held under a chin that is not there.
                violin -> yawQuat(yaw + 0.35f) * Quat(X_AXIS, -0.35f - o.tilt) * Quat(Z, 0.95f + 0.05f * on * sin(t * 1.1f))
                // Its mouth comes round to the player's face.
                else -> yawQuat(yaw) * Quat(X_AXIS, 1.35f + 0.10f * on * sin(t * 0.7f) + o.tilt)
            }
            o.e.move(if (up <= 0f || gone) PARKED else Vector3(o.at.x, y, o.at.z), q)
        }
        // The bow saws at the strings by itself, slowly one way and slowly back.
        bow?.move(Vector3(0.17f * sin(t * 1.9f) * (if (still) 0f else 1f), -0.045f, 0.062f), Quat(Z, 0.10f * sin(t * 0.8f)))
        if (still && !crashed && stopped > HANG + (if (gentle()) 2.2f else 0.50f)) {
            crashed = true
            if (!gentle()) { around.play("crash", Vector3(tambourine.at.x, ctx.floor + 0.05f, tambourine.at.z), 1f); around.play("crash", Vector3(violin.at.x, ctx.floor + 0.05f, violin.at.z), 0.6f) }
            Log.i(Kit.TAG, "parlor: they fall")
        }
        if (crashed && stopped > HANG + 3.4f) { t = -1f; for (o in things) o.e.move(PARKED) }
    }

    private companion object {
        val Z = Vector3(0f, 0f, 1f)
        /** Seconds a knock is waited for. */
        const val LEFT = 30f
        /** Seconds they hang there after they have stopped. */
        const val HANG = 1.1f
    }
}
