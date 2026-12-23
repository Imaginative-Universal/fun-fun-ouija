package com.jamesashley.ouija.core

/**
 * Counts knocks on the table as a séance does: once for no, twice for yes. A hand is watched by the height of its lowest
 * knuckle or fingertip over the table.
 *
 * A knock is known by how the hand moves, not by the height it comes to: the scan may lay the table a few centimetres off,
 * and knuckles rise only two or three between one knock and the next. It comes down, quickly, and stops short, somewhere
 * near the table. A hand that is lowered to rest comes slowly.
 */
class Knocks {
    private class Hand {
        /** Seconds, on [clock]: when it was last at the top of its fall, when lowest, when last seen. */
        var topAt = 0f; var lowAt = 0f; var seen = -9f
        /** Metres: the top of the fall, the lowest since; [down]: this fall has been counted, or was none. */
        var top = 0f; var low = 0f; var down = true
    }
    private val hands = Array(2) { Hand() }
    private var clock = 0f
    private var quiet = 0f
    var count = 0
        private set
    /** A knock was heard this frame. */
    var struck = false
        private set
    /** What the last fall was like: metres it fell, metres a second, metres over the table where it stopped. For the log. */
    var fell = 0f; private set
    var speed = 0f; private set
    var stopped = 0f; private set
    /** The answer, once the knocking has stopped: "YES" or "NO"; null until then. */
    var answer: String? = null
        private set

    fun clear() { for (h in hands) { h.seen = -9f; h.down = true }; quiet = 0f; count = 0; struck = false; answer = null }

    /** One frame: metres over the table of the left and the right hand; null where none is tracked. */
    fun update(dt: Float, left: Float?, right: Float?) {
        struck = false; clock += dt
        if (answer != null) return
        watch(hands[0], left, dt); watch(hands[1], right, dt)
        if (count == 0) return
        quiet += dt
        if (quiet > if (count == 1) SECOND else PAUSE) answer = if (count == 1) "NO" else "YES"
    }

    private fun watch(h: Hand, y: Float?, dt: Float) {
        // Lost for a moment, as a fast hand is, it goes on from where it was.
        if (y == null) return
        if (clock - h.seen > LOST) { h.top = y; h.low = y; h.topAt = clock; h.lowAt = clock; h.down = true }
        h.seen = clock
        if (y < h.low - STILL) { h.low = y; h.lowAt = clock; h.down = false }
        // It has stopped: it is on its way up again, or has come no lower for a moment.
        if (!h.down && (y > h.low + TURN || clock - h.lowAt > HELD)) {
            h.down = true
            val d = h.top - h.low; val v = d / (h.lowAt - h.topAt).coerceAtLeast(0.03f)
            if (d >= FALL) { fell = d; speed = v; stopped = h.low; if (v >= FAST && h.low < NEAR) hit() }
            h.top = y; h.topAt = clock; h.low = y; h.lowAt = clock
        }
        // Lowered slowly, it takes the top of the next fall down with it.
        if (h.down) { h.top -= DRIFT * dt; if (y >= h.top - STILL) { h.topAt = clock; h.top = maxOf(h.top, y) }; h.low = minOf(h.top, y); h.lowAt = clock }
    }

    /** A knock that was not made by a hand that can be seen: a controller's click. */
    fun click() { struck = false; if (answer == null) hit() }

    private fun hit() { count++; struck = true; quiet = 0f }

    companion object {
        /** Metres a hand must fall, metres a second at the least, and how near the table it must stop. */
        const val FALL = 0.013f
        const val FAST = 0.16f
        const val NEAR = 0.085f
        /** Metres a second: a hand lowered no faster than this is not falling. */
        const val DRIFT = 0.10f
        /** Metres: less than this is the tracker's own trembling; and how far up again is a turn. */
        const val STILL = 0.0015f
        const val TURN = 0.004f
        /** Seconds without coming lower that are a stop; and out of sight before it is another hand. */
        const val HELD = 0.05f
        const val LOST = 0.25f
        /** Seconds a second knock is waited for, and of quiet that end the answer. */
        const val SECOND = 1.3f
        const val PAUSE = 0.7f
    }
}
