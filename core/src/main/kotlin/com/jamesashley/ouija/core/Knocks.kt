package com.jamesashley.ouija.core

/**
 * Counts knocks on the table as a séance does: once for no, twice for yes. A hand is watched by the height of its lowest
 * knuckle or fingertip over the table. A knock is a hand that was up and comes down; one that then stays there was only put
 * down to rest, and does not count alone.
 */
class Knocks {
    private val up = BooleanArray(2)
    private val rested = FloatArray(2)
    private var last = -1
    private var quiet = 0f
    var count = 0
        private set
    /** A knock was heard this frame. */
    var struck = false
        private set
    /** The answer, once the knocking has stopped: "YES" or "NO"; null until then. */
    var answer: String? = null
        private set

    fun clear() { up.fill(false); rested.fill(0f); last = -1; quiet = 0f; count = 0; struck = false; answer = null }

    /** One frame: metres over the table of the left and the right hand; null where none is tracked. */
    fun update(dt: Float, left: Float?, right: Float?) {
        struck = false
        if (answer != null) return
        for (k in 0..1) {
            val h = if (k == 0) left else right
            if (h == null) { up[k] = false; rested[k] = 0f; continue }
            if (h > HIGH) { up[k] = true; rested[k] = 0f }
            else if (h < LOW) {
                rested[k] += dt
                if (up[k]) { up[k] = false; hit(k) }
            }
        }
        if (count == 0) return
        quiet += dt
        // Laid on the table and left there: that was no knock.
        if (count == 1 && last >= 0 && rested[last] > REST) { count = 0; quiet = 0f; last = -1; return }
        if (quiet > (if (count == 1) REST else 0f) + PAUSE) answer = if (count == 1) "NO" else "YES"
    }

    /** A knock that was not made by a hand that can be seen: a controller's click. */
    fun click() { struck = false; if (answer == null) hit(-1) }

    private fun hit(k: Int) { count++; struck = true; quiet = 0f; last = k }

    companion object {
        /** Metres over the table a hand must have been up, and how low it must come. */
        const val HIGH = 0.050f
        const val LOW = 0.024f
        /** Seconds a hand may stay down after a knock. */
        const val REST = 0.9f
        /** Seconds of quiet that end the answer. */
        const val PAUSE = 0.6f
    }
}
