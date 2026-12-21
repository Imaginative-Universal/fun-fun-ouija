package com.jamesashley.ouija.core

/**
 * How the woman comes down the basement stairs: never while she is looked at. She stands at the top until she has been
 * seen; whenever the player looks away she is further down, and when they look back she is there, quite still. She goes
 * only so far on one look away, so that she is met several times on the way.
 */
class Descent(private val treads: Int = 11) {
    /** Treads gone down, 0 the top, [treads] the floor. */
    var at = 0f
        private set
    /** Looked at, and so not moving. */
    var still = false
        private set
    /** How many times she has been caught. */
    var looks = 0
        private set
    private var gone = 0f
    private var unseen = 0f
    val down get() = at >= treads

    /** One frame; [deg]: how far she is from the line of sight. True when she has just started off again, unseen. */
    fun update(dt: Float, deg: Float): Boolean {
        if (down) return false
        if (deg < if (still) LOST else CAUGHT) {
            if (!still) { still = true; looks++ }
            gone = 0f; unseen = 0f
            return false
        }
        still = false
        val was = unseen; unseen += dt
        if (looks == 0 && at == 0f) { if (unseen < FIRST) return false; unseen = BLINK }
        // Even a short look away is enough for one tread, all at once.
        val off = looks > 0 && was < BLINK && unseen >= BLINK
        if (off) go(1f)
        else if (unseen >= BLINK || looks == 0) {
            if (gone < MOST) go(dt / PACE) else if (unseen > PATIENCE) { gone = 0f; unseen = BLINK }
        }
        return off
    }

    private fun go(k: Float) { at = (at + k).coerceAtMost(treads.toFloat()); gone += k }

    companion object {
        /** Degrees from the line of sight at which she stops, and at which she may go on: the edges of what the headset shows. */
        const val CAUGHT = 52f
        const val LOST = 57f
        /** Seconds a tread. */
        const val PACE = 1.1f
        /** Seconds out of sight before she has moved. */
        const val BLINK = 0.3f
        /** Treads she goes on one look away. */
        const val MOST = 3f
        /** Seconds she waits at the top to be seen, and further down to be looked at again. */
        const val FIRST = 18f
        const val PATIENCE = 12f
    }
}
