package com.jamesashley.ouija.ui

import com.jamesashley.ouija.kit.SceneContext
import com.pico.spatial.core.math.Vector3

/**
 * Two panels that take turns, [id]0 and [id]1, for words in a box that is as large as they are. A panel that changes its size
 * in plain sight shows its last picture, stretched and out of place, for a frame. So the next words are laid out in the one
 * that is not shown, too small to see and where it will be (a parked panel may not draw), and then the two change places.
 */
class Turns(private val id: String) {
    val text = arrayOf("", "")
    private var front = 0
    private var live = false
    /** Seconds and frames the other one has had to lay out its words; below 0: it has nothing to do. */
    private var ready = -1f
    private var frames = 0

    /** [line] at [at], facing the player; nothing if either is null. */
    fun show(ctx: SceneContext, dt: Float, line: String?, at: Vector3?, scale: Float = 1f) {
        if (line.isNullOrEmpty() || at == null) { hide(ctx); return }
        if (line == text[front]) { live = true; ready = -1f }
        else {
            val back = 1 - front
            if (ready < 0f || text[back] != line) { text[back] = line; ready = 0f; frames = 0 }
            ready += dt; frames++
            if (ready >= 0.12f && frames >= 6) { front = back; live = true; ready = -1f }
        }
        ctx.show(id + front, if (live) at else null, scale)
        ctx.show(id + (1 - front), if (ready >= 0f) at else null, 0.002f)
    }

    fun hide(ctx: SceneContext) { live = false; ready = -1f; for (i in 0..1) ctx.show(id + i, null) }
}
