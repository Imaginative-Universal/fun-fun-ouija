package com.jamesashley.ouija.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/**
 * A haunted house's strobe, made safe for a headset: the dark, and in it a few single flashes, uneven, and never nearer to
 * each other than [LEAST] seconds, which keeps them under two a second. (Three a second is where flashing begins to be a
 * danger to people with photosensitive epilepsy.) What comes nearer does it in the dark between them. Times are seconds
 * since the dark began to fall.
 */
class Flashes(val count: Int, seed: Int) {
    /** When each flash begins. */
    val at: FloatArray = FloatArray(count)

    init {
        var t = FALL + 0.6f
        for (i in 0 until count) {
            at[i] = t
            val h = abs(sin((seed * 31 + i) * 12.9898f) * 43758.547f)
            t += LEAST + 0.05f + 0.55f * (h - floor(h))
            // The longest wait is before the last.
            if (i == count - 2) t += 0.45f
        }
    }

    private val dark = at.last() + LIT + FADE + 0.9f
    val length = dark + RISE

    /** How dark it is, 0 the room as it is .. 1 nothing to be seen. */
    fun darkness(t: Float): Float {
        if (t <= 0f || t >= length) return 0f
        if (t < FALL) return t / FALL
        if (t > dark) return 1f - (t - dark) / RISE
        for (o in at) if (t >= o && t < o + LIT + FADE) return ((t - o - LIT) / FADE).coerceIn(0f, 1f)
        return 1f
    }

    /** Which flash is being shown or is next, 0 the first; [count] when the last is over. It changes only in the dark. */
    fun step(t: Float) = at.count { t >= it + LIT + FADE }

    companion object {
        const val LEAST = 0.55f
        const val LIT = 0.15f
        const val FADE = 0.10f
        private const val FALL = 0.8f
        private const val RISE = 1.4f
    }
}
