package com.jamesashley.ouija.core

import kotlin.math.PI
import kotlin.math.abs

/**
 * A ring poured round the player: [N] parts, each filled by a hand held out toward it. Nobody can reach right round a
 * chair, so a hand covers a wide piece, and once most of the ring lies the rest runs together by itself.
 */
class Circle {
    private val part = FloatArray(N)
    private var closing = false
    /** The bearing last poured at, radians. */
    var last = 0f
        private set
    operator fun get(i: Int) = part[i]
    val done get() = part.count { it >= 1f } / N.toFloat()
    val closed get() = part.all { it >= 1f }

    /** A hand at bearing [a] for [dt] seconds; [rate]: fills a second. */
    fun pour(a: Float, dt: Float, rate: Float = 2.2f) {
        last = a
        for (i in 0 until N) {
            var d = (i + 0.5f) * 2 * PI.toFloat() / N - a
            while (d > PI) d -= 2 * PI.toFloat()
            while (d < -PI) d += 2 * PI.toFloat()
            val k = 1f - abs(d) / WIDE
            if (k > 0f) part[i] = (part[i] + dt * rate * minOf(1f, k * 1.6f)).coerceAtMost(1f)
        }
    }

    /** Runs the ends together once enough of it lies. */
    fun settle(dt: Float) {
        if (done >= ENOUGH) closing = true
        if (!closing) return
        val was = part.copyOf()
        for (i in 0 until N) if (maxOf(was[(i + 1) % N], was[(i + N - 1) % N]) > 0.6f) part[i] = (part[i] + dt * 5f).coerceAtMost(1f)
    }

    fun close() { part.fill(1f) }
    fun clear() { part.fill(0f); closing = false }

    companion object {
        const val N = 72
        /** Half the piece one hand covers, radians. */
        const val WIDE = 0.50f
        const val ENOUGH = 0.58f
    }
}
