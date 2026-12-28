package com.jamesashley.ouija.unseen

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Descent
import com.jamesashley.ouija.core.Haunt
import com.jamesashley.ouija.core.Periphery
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot

/**
 * The woman with the wet hair, coming down the basement stairs. She stands at the top, a step sounding there now and then,
 * until the player has seen her; then she is further down each time they look, seen from the side with one foot on the next
 * tread and the other just leaving the last, another way at every step (tools/art/steps.py), and never moves while they do (core's [Descent]). At the bottom she only walks while nobody is looking, slowly, until she stands behind the
 * chair. Every tread squeaks as she comes onto it, so that she is heard coming while she is not seen. [world]: the basement's frame to the root's; [angle]: degrees from the line of sight.
 */
class Stairs(private val ctx: SceneContext, private val ghosts: Ghosts, private val around: Around, private val world: (Vector3) -> Vector3, private val angle: (Vector3) -> Float) {
    private val film = ghosts.film(1.85f, -29f)?.also { it.stand() }
    private var way: Descent? = null
    init { film?.flickers = { _ -> if (way != null && !lost) around.follow(Haunt.FLICKER, if (gentle) 0.2f else 0.5f) { Vector3(at.x, at.y + 1.5f, at.z) } } }
    private var at = Vector3(0f, 0f, 0f)
    private var sounded = 0f
    private var said = 0
    /** Seconds her face is still to be seen. */
    private var shown = 0f
    private var near = false
    private var order = listOf(0)
    private var pose = 0
    private var looks = 0
    /** The tread she is on, and which squeak was heard last. */
    private var on = 0
    private var squeak = 0
    private var arrived = false
    /** Down, and looked at: it is not there any more. It is behind the chair. */
    private var lost = false
    private val linger = com.jamesashley.ouija.core.Linger()
    private var crept = 0f
    private val rnd = kotlin.random.Random(System.nanoTime())
    var gentle = false

    fun begin() {
        val f = film ?: return
        if (!ghosts.has("steps")) { Log.w(Kit.TAG, "stairs: no steps"); return }
        f.near = false; f.wear("steps"); f.rate = 0f; f.opacity = 0f; f.soft = gentle; f.broken = false; f.others = emptyList()
        // The one she waits in at the top has no face. After that every other one, at most, looks back.
        val blind = (1 until POSES - LOOKING).shuffled(rnd); val eyed = if (gentle) emptyList() else (POSES - LOOKING until POSES).shuffled(rnd)
        order = listOf(0) + rnd.nextBoolean().let { first -> blind.zip(eyed).flatMap { (a, b) -> if (first) listOf(b, a) else listOf(a, b) } } + blind.drop(eyed.size)
        way = Descent(); looks = 0; on = 0; arrived = false; sounded = 0f; near = false; lost = false; linger.clear(); crept = 0f
        Log.i(Kit.TAG, "stairs: it starts down")
    }

    fun clear() { way = null; film?.let { it.hide(); it.update(0f) } }

    /** The top of tread [i], counted from the top of the stairs down; after the last, the floor. */
    private fun tread(i: Int): Vector3 { val n = 10 - i; return if (n >= 0) Vector3(X, 2.5f * (n + 1) / 11 - 0.025f, 1.75f - 2.55f * n / 11) else Vector3(X, 0f, 1.75f + 0.32f) }

    /** Degrees from where the player looks: by the eyes or by the face, whichever is nearer. She is not to be caught moving at the edge of the picture. */
    private fun off(p: Vector3): Float {
        var a = atan2(-(p.x - ctx.eye.x), -(p.z - ctx.eye.z)) - ctx.yaw
        while (a > PI.toFloat()) a -= 2 * PI.toFloat(); while (a < -PI.toFloat()) a += 2 * PI.toFloat()
        return minOf(angle(p), abs(a) * 180f / PI.toFloat())
    }

    /** Across the player's sight as the stairs run, and turned toward them by a little of what is missing: more, and the treads would hide the foot behind. */
    private fun side(): Quat {
        val o = world(Vector3(0f, 0f, 0f)); val x = world(Vector3(1f, 0f, 0f))
        val across = atan2(x.x - o.x, x.z - o.z)
        var d = atan2(ctx.eye.x - at.x, ctx.eye.z - at.z) - across
        while (d > PI.toFloat()) d -= 2 * PI.toFloat(); while (d < -PI.toFloat()) d += 2 * PI.toFloat()
        return yawQuat(across + d * 0.12f)
    }

    fun update(dt: Float) {
        val f = film ?: return
        val w = way ?: return
        f.opacity = (f.opacity + if (lost && shown <= 0f) -dt / 0.15f else dt / 1.2f).coerceIn(0f, 1f)
        sounded -= dt; shown -= dt
        if (!arrived) {
            // Always in the middle of a step: her front foot is flat on the tread below the one her other foot is leaving.
            val i = w.at.toInt().coerceAtMost(10)
            at = tread(i + 1).let { world(Vector3(it.x + NEARER, it.y, it.z)) }
            val left = w.update(dt, off(Vector3(at.x, at.y + 1.2f, at.z)))
            if (left) sounded = 0f
            // Wood: each tread gives under her. The floor after the last is stone.
            val now = w.at.toInt(); if (now > on) { on = now; if (!w.down) squeak() }
            // Another pose each time she is found, changed while she is not looked at.
            if (!w.still) pose = order[w.looks % order.size]
            f.seek(pose / POSES.toFloat())
            if (w.looks != looks) { looks = w.looks; Log.i(Kit.TAG, "stairs: caught on tread %.1f, look %d, pose %d".format(w.at, looks, pose)) }
            // Her steps are heard while she is not watched, and stop when she is.
            if (w.still) sounded = 0.4f else if (sounded <= 0f) { sounded = 3.2f; heard(1f) }
            if (w.down) { arrived = true; f.wear("tall"); f.rate = 9f; f.broken = true; Log.i(Kit.TAG, "stairs: it is down after $looks looks") }
        } else {
            val deg = off(Vector3(at.x, at.y + 1.4f, at.z)); val seen = deg < 55f
            // Coming down it is meant to be seen. After that, once it has come on unseen, nobody gets another look.
            if (!lost && crept > 0.25f && linger.goes(dt, deg < Periphery.GLANCE, ctx.slow)) { lost = true; near = true; shown = if (hypot(ctx.eye.x - at.x, ctx.eye.z - at.z) < FACE) 0.55f else 0f; f.near = shown > 0f; if (shown > 0f) around.follow(Haunt.FLICKER, if (gentle) 0.3f else 1f) { at }; around.play("steps", at, 0.9f, Vector3(ctx.eye.x + sin(ctx.yaw) * 0.8f, ctx.floor, ctx.eye.z + cos(ctx.yaw) * 0.8f)); around.breathe(); Log.i(Kit.TAG, "stairs: looked at, and gone behind the chair") }
            val dx = ctx.eye.x - at.x; val dz = ctx.eye.z - at.z; val d = hypot(dx, dz)
            if (lost) {} else if (!seen && d > 0.95f) {
                crept += CREEP * dt
                at = Vector3(at.x + dx / d * CREEP * dt, ctx.floor, at.z + dz / d * CREEP * dt)
                if (sounded <= 0f) { sounded = 3.6f; heard(0.8f) }
            } else if (d <= 0.95f && !near) { near = true; around.breathe(); Log.i(Kit.TAG, "stairs: behind the chair") }
        }
        f.entity.move(at, if (arrived) ctx.facing(at) else side())
        f.update(dt)
    }

    /** A tread gives under her; no two running sound the same. */
    private fun squeak() {
        squeak = (squeak + 1 + rnd.nextInt(SQUEAKS - 1)) % SQUEAKS
        around.play("stair${squeak + 1}", at, if (gentle) 0.5f else 1f); Log.i(Kit.TAG, "stairs: tread $on squeaks, ${squeak + 1}")
    }

    /** A step, and then what comes out of her throat, by turns. */
    private fun heard(v: Float) {
        val k = v * if (gentle) 0.5f else 1f
        if (said % 2 == 0) around.play("steps", at, k) else around.follow(Haunt.voice("tall", said / 2), k) { Vector3(at.x, at.y + 1.5f, at.z) }
        said++
    }

    private companion object {
        const val X = -1.94f
        /** Metres from the middle of the treads to where she walks: along the side toward the table, so that both feet are seen. */
        const val NEARER = 0.24f
        /** Pictures of her on the stairs, and how many of them, the last, look at the player. */
        const val POSES = 8
        const val LOOKING = 3
        const val SQUEAKS = 3
        /** Metres a second it walks at the bottom while nobody looks: slow enough to be caught moving now and then. */
        const val CREEP = 0.2f
        /** Metres within which the last look finds her face. */
        const val FACE = 1.7f
    }
}
