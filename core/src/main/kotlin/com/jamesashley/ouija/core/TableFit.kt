package com.jamesashley.ouija.core

import kotlin.math.abs
import kotlin.math.atan2

/** Where the board goes on a real table. Plan view: [P2.x] is the room's x and [P2.y] its z (the player first faced -z). */
object TableFit {
    /** A place for the board: its centre, and the turn about up that points its far side away from the player. */
    data class Spot(val at: P2, val yaw: Float)

    /** How far in front of the eyes the board's centre is best, and the limits, metres along the floor. */
    private const val BEST = 0.48f
    private val REACH = 0.30f..0.95f

    /** The most comfortable spot on the table [top] (its outline) for a player whose eyes are at [eye], or null if none fits. */
    fun spot(top: List<P2>, eye: P2, w: Float = Board.W, h: Float = Board.H): Spot? {
        if (top.size < 3) return null
        val x0 = top.minOf { it.x }; val y0 = top.minOf { it.y }
        val nx = ((top.maxOf { it.x } - x0) / STEP).toInt().coerceAtMost(200)
        val ny = ((top.maxOf { it.y } - y0) / STEP).toInt().coerceAtMost(200)
        var best: Spot? = null
        var cost = Float.MAX_VALUE
        for (i in 0..nx) for (j in 0..ny) {
            val c = P2(x0 + i * STEP, y0 + j * STEP)
            val d = c.dist(eye)
            if (d !in REACH) continue
            val k = abs(d - BEST)
            if (k >= cost) continue
            val f = (c - eye) * (1f / d)
            val r = P2(-f.y, f.x)
            val fits = listOf(-1f to -1f, -1f to 1f, 1f to -1f, 1f to 1f).all { (a, b) -> inside(top, c + r * (a * w / 2) + f * (b * h / 2)) }
            if (fits) { cost = k; best = Spot(c, atan2(-f.x, -f.y)) }
        }
        return best
    }

    fun inside(poly: List<P2>, p: P2): Boolean {
        var odd = false
        var j = poly.size - 1
        for (i in poly.indices) {
            val a = poly[i]; val b = poly[j]
            if ((a.y > p.y) != (b.y > p.y) && p.x < (b.x - a.x) * (p.y - a.y) / (b.y - a.y) + a.x) odd = !odd
            j = i
        }
        return odd
    }

    private const val STEP = 0.03f
}
