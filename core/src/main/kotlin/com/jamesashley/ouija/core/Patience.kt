package com.jamesashley.ouija.core

import kotlin.math.sqrt

/**
 * How long she lets the player be before she hurries them. The heart is asked for soon, since nothing can go on without a
 * hand on it. A thing to be done with the hands is given longer, and a hand on the move is about to do it: she waits for
 * the hands to have been still, though never beyond [MOST], so a player who is only lost still hears from her.
 */
class Patience {
    private var still = 0f
    private var since = 0f
    private var said = 0
    private val at = arrayOfNulls<FloatArray>(2)

    /** A new thing is asked for. */
    fun begin() { still = 0f; since = 0f; said = 0 }

    /** Hand [k] is here (metres), or not seen. True: it has gone somewhere, more than a resting hand trembles. */
    fun stir(k: Int, x: Float, y: Float, z: Float): Boolean {
        val a = at[k]
        if (a != null) { val dx = x - a[0]; val dy = y - a[1]; val dz = z - a[2]; if (sqrt(dx * dx + dy * dy + dz * dz) < FAR) return false }
        at[k] = floatArrayOf(x, y, z); still = 0f
        return true
    }

    /** True when it is time to say something. [busy]: at it already, or being spoken to. [rite]: a thing for the hands. */
    fun due(dt: Float, busy: Boolean, rite: Boolean): Boolean {
        // A thing half done and left again only stops the clock: a player who keeps trying the wrong way still hears from her.
        if (busy) { still = 0f; if (!rite) since = 0f; return false }
        still += dt; since += dt
        val now = if (rite) still >= RITE + 10f * said || since >= MOST + 10f * said else since >= HEART + 5f * said
        if (now) { still = 0f; since = 0f; said++ }
        return now
    }

    companion object { const val HEART = 6f; const val RITE = 18f; const val MOST = 28f; const val FAR = 0.05f }
}
