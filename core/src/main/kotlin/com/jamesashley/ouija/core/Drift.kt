package com.jamesashley.ouija.core

/**
 * How the figures of the basement come on: always nearer, and always further out to the side, so that what is almost
 * upon the player is only just in the corner of the eye. Degrees are from where the face points; a head turned
 * slowly drives a figure round before it, a head turned fast catches it ([Apparition] then has it gone).
 */
object Drift {
    /** Where it is first seen, and where it is when it can come no nearer: at the very edge of the picture. */
    const val FIRST = 50f
    const val LAST = 66f
    /** Metres a second. */
    const val PACE = 0.14f
    /** Degrees a second it slips outward, and comes back in. */
    const val OUT = 26f
    const val IN = 9f

    fun nearest(gentle: Boolean) = if (gentle) 1.4f else Apparition.NEAREST

    /** How far off it is [dt] later, from [metres]. */
    fun metres(metres: Float, dt: Float, gentle: Boolean) = if (metres <= nearest(gentle)) metres else (metres - PACE * dt * if (gentle) 0.6f else 1f).coerceAtLeast(nearest(gentle))

    /** How far to the side it keeps when it is [metres] off, having come from [from]. */
    fun aside(metres: Float, from: Float, gentle: Boolean): Float {
        val n = nearest(gentle)
        val k = if (from <= n) 1f else ((from - metres) / (from - n)).coerceIn(0f, 1f)
        return FIRST + (LAST - FIRST) * k
    }

    /** Degrees it is to the side [dt] later; [deg] now, negative on the other side. */
    fun turn(deg: Float, aside: Float, dt: Float): Float {
        val a = kotlin.math.abs(deg)
        val b = a + (aside - a).coerceIn(-IN * dt, OUT * dt)
        return if (deg < 0f) -b else b
    }
}
