package com.jamesashley.ouija.unseen

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Periphery
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.hypot

/**
 * The tall one coming down the basement stairs. It stands at the top, a step sounding there now and then, until the
 * player looks round at it (or has been given long enough), so that it is seen to come; then it comes down a tread at a
 * time, looked at or not. At the bottom it only walks while nobody is looking, slowly, until it stands behind the chair. [world]: the basement's frame to the root's; [angle]: degrees from
 * the line of sight.
 */
class Stairs(private val ctx: SceneContext, private val ghosts: Ghosts, private val around: Around, private val world: (Vector3) -> Vector3, private val angle: (Vector3) -> Float) {
    private val film = ghosts.film(1.85f, -29f)
    private var step = -1f
    private var at = Vector3(0f, 0f, 0f)
    private var sounded = 0f
    private var near = false
    /** Seconds it has stood at the top waiting to be seen; negative once it has started down. */
    private var waited = 0f
    /** Down, and looked at: it is not there any more. It is behind the chair. */
    private var lost = false
    private var crept = 0f
    var gentle = false

    fun begin() {
        val f = film ?: return
        if (!ghosts.has("walk")) { Log.w(Kit.TAG, "stairs: no walk"); return }
        f.wear("walk"); f.rate = 0f; f.opacity = 0f; f.soft = gentle; f.broken = false; f.others = emptyList()
        step = 0f; sounded = 0f; near = false; waited = 0f; lost = false; crept = 0f
        Log.i(Kit.TAG, "stairs: it starts down")
    }

    fun clear() { step = -1f; film?.let { it.hide(); it.update(0f) } }

    /** The top of tread [i], counted from the top of the stairs down; after the last, the floor. */
    private fun tread(i: Int): Vector3 { val n = 10 - i; return if (n >= 0) Vector3(X, 2.5f * (n + 1) / 11 - 0.025f, 1.75f - 2.55f * n / 11) else Vector3(X, 0f, 1.75f + 0.32f) }

    fun update(dt: Float) {
        val f = film ?: return
        if (step < 0f) return
        f.opacity = (f.opacity + if (lost) -dt / 0.15f else dt / 1.2f).coerceIn(0f, 1f)
        sounded -= dt
        if (waited >= 0f) {
            // At the top, a foot on the first tread: it waits to be seen.
            at = world(tread(0)); f.seek(0f)
            waited += dt
            if (sounded <= 0f) { sounded = 3.2f; around.play("steps", at, 0.9f) }
            val seen = angle(Vector3(at.x, at.y + 1.2f, at.z)) < 40f
            if (seen && waited > 0.8f || waited > PATIENCE) { Log.i(Kit.TAG, "stairs: it starts down after %.1f s%s".format(waited, if (seen) ", seen" else "")); waited = -1f; sounded = 0f }
        } else if (step < 11f) {
            step = (step + dt / PACE).coerceAtMost(11f)
            val i = step.toInt().coerceAtMost(10); val k = step - i
            val a = tread(i); val b = tread(i + 1)
            // It stands on each tread a moment; the foot goes out, then the weight comes down.
            val go = smooth((k - 0.30f) / 0.60f); val down = smooth((k - 0.55f) / 0.40f)
            at = world(Vector3(a.x, a.y + (b.y - a.y) * down, a.z + (b.z - a.z) * go))
            f.seek((i + go) / 2f)
            if (sounded <= 0f) { sounded = 3.6f; around.play("steps", at, 1f) }
            if (step >= 11f) { f.wear("tall"); f.rate = 9f; f.broken = true; f.others = listOf("old", "veil", "bent"); Log.i(Kit.TAG, "stairs: it is down") }
        } else {
            val deg = angle(Vector3(at.x, at.y + 1.4f, at.z)); val seen = deg < 55f
            // Coming down it is meant to be seen. After that, once it has come on unseen, nobody gets another look.
            if (!lost && crept > 0.25f && deg < Periphery.GLANCE) { lost = true; near = true; around.play("steps", at, 0.9f, Vector3(ctx.eye.x + sin(ctx.yaw) * 0.8f, ctx.floor, ctx.eye.z + cos(ctx.yaw) * 0.8f)); around.breathe(); Log.i(Kit.TAG, "stairs: looked at, and gone behind the chair") }
            val dx = ctx.eye.x - at.x; val dz = ctx.eye.z - at.z; val d = hypot(dx, dz)
            if (lost) {} else if (!seen && d > 0.95f) {
                crept += CREEP * dt
                at = Vector3(at.x + dx / d * CREEP * dt, ctx.floor, at.z + dz / d * CREEP * dt)
                if (sounded <= 0f) { sounded = 3.6f; around.play("steps", at, 0.7f) }
            } else if (d <= 0.95f && !near) { near = true; around.breathe(); Log.i(Kit.TAG, "stairs: behind the chair") }
        }
        f.entity.move(at, ctx.facing(at))
        f.update(dt)
    }

    private companion object {
        const val X = -1.94f
        /** Seconds a tread. */
        const val PACE = 1.1f
        /** Seconds it waits at the top to be seen before it comes down anyway. */
        const val PATIENCE = 18f
        /** Metres a second it walks at the bottom while nobody looks: slow enough to be caught moving now and then. */
        const val CREEP = 0.2f
    }
}
