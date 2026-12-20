package com.jamesashley.ouija.unseen

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.math.Vector3
import kotlin.math.hypot

/**
 * The tall one coming down the basement stairs, a tread at a time, looked at or not. At the bottom it only walks while
 * nobody is looking, until it stands behind the chair. [world]: the basement's frame to the root's; [angle]: degrees from
 * the line of sight.
 */
class Stairs(private val ctx: SceneContext, private val ghosts: Ghosts, private val around: Around, private val world: (Vector3) -> Vector3, private val angle: (Vector3) -> Float) {
    private val film = ghosts.film(1.85f, -29f)
    private var step = -1f
    private var at = Vector3(0f, 0f, 0f)
    private var sounded = 0f
    private var near = false
    var gentle = false

    fun begin() {
        val f = film ?: return
        if (!ghosts.has("walk")) { Log.w(Kit.TAG, "stairs: no walk"); return }
        f.wear("walk"); f.rate = 0f; f.opacity = 0f; f.soft = gentle; f.broken = false; f.others = emptyList()
        step = 0f; sounded = 0f; near = false
        Log.i(Kit.TAG, "stairs: it starts down")
    }

    fun clear() { step = -1f; film?.let { it.hide(); it.update(0f) } }

    /** The top of tread [i], counted from the top of the stairs down; after the last, the floor. */
    private fun tread(i: Int): Vector3 { val n = 10 - i; return if (n >= 0) Vector3(X, 2.5f * (n + 1) / 11 - 0.025f, 1.75f - 2.55f * n / 11) else Vector3(X, 0f, 1.75f + 0.32f) }

    fun update(dt: Float) {
        val f = film ?: return
        if (step < 0f) return
        f.opacity = (f.opacity + dt / 1.2f).coerceAtMost(1f)
        sounded -= dt
        if (step < 11f) {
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
            val seen = angle(Vector3(at.x, at.y + 1.4f, at.z)) < 55f
            val dx = ctx.eye.x - at.x; val dz = ctx.eye.z - at.z; val d = hypot(dx, dz)
            if (!seen && d > 0.95f) {
                at = Vector3(at.x + dx / d * 0.42f * dt, ctx.floor, at.z + dz / d * 0.42f * dt)
                if (sounded <= 0f) { sounded = 3.6f; around.play("steps", at, 0.7f) }
            } else if (d <= 0.95f && !near) { near = true; around.breathe(); Log.i(Kit.TAG, "stairs: behind the chair") }
        }
        f.entity.move(at, ctx.facing(at))
        f.update(dt)
    }

    private companion object { const val X = -1.94f; /** Seconds a tread. */ const val PACE = 0.95f }
}
