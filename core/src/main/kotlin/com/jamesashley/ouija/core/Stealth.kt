package com.jamesashley.ouija.core

import kotlin.math.acos

/**
 * Whether the head is being turned by stealth: so slowly that what hides from the eyes has not noticed yet. A quick turn is
 * known at once; to be stealthy again the head must have been slow for a while.
 */
class Stealth {
    private var x = 0f; private var y = 0f; private var z = 0f
    private var known = false
    /** Degrees a second, evened out over a few frames. */
    var speed = 0f
        private set
    private var calm = 0f
    val slow get() = calm >= CALM

    /** One frame: the unit direction of the face. */
    fun update(dt: Float, dx: Float, dy: Float, dz: Float) {
        if (dt <= 0f) return
        if (known) {
            val turned = acos((x * dx + y * dy + z * dz).coerceIn(-1f, 1f)) * 57.29578f
            speed += (turned / dt - speed) * (dt / (dt + SMOOTH))
        }
        known = true; x = dx; y = dy; z = dz
        calm = if (speed < SLOW) calm + dt else 0f
    }

    companion object {
        /** Degrees a second under which a turn is a stealthy one. */
        const val SLOW = 18f
        /** Seconds it must have been that slow. */
        const val CALM = 0.4f
        private const val SMOOTH = 0.08f
    }
}

/** What is gone as soon as it is looked at, unless the head came round by stealth: then it is there a second longer. */
class Linger(private val extra: Float = EXTRA, private val stay: Float = 0f) {
    private var seen = 0f
    fun clear() { seen = 0f }
    /** One frame: whether it is [looked] at, and by [slow] stealth. True: it goes now. */
    fun goes(dt: Float, looked: Boolean, slow: Boolean): Boolean {
        if (!looked) return false
        seen += dt
        return seen >= stay + if (slow) extra else 0f
    }
    companion object { const val EXTRA = 1f }
}
