package com.jamesashley.ouija.core

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.round
import kotlin.math.sin

/** Where the board goes on a real table. Plan view: [P2.x] is the room's x and [P2.y] its z (the player first faced -z). */
object TableFit {
    /** A place for the board: its centre, and the turn about up that points its far side away from the player. */
    data class Spot(val at: P2, val yaw: Float)

    /** How far in front of the eyes the board's centre is best, and the limits, metres along the floor. */
    private const val BEST = 0.48f
    private val REACH = 0.30f..0.95f

    /** A level surface the room scan found: its outline, its height, and whether the scan calls it a table. */
    class Top(val outline: List<P2>, val y: Float, val table: Boolean)
    /** A nearly level plane: [y] high at [mid], rising by [slope] a metre along x and z. */
    class Plane(val mid: P2, val y: Float, val slope: P2) {
        fun at(p: P2) = y + slope.x * (p.x - mid.x) + slope.y * (p.y - mid.y)
        /** Degrees from level. */
        val tilt get() = Math.toDegrees(kotlin.math.atan(slope.len.toDouble())).toFloat()
    }

    /** The plane that lies best through the points ([plan], at [heights]); null when they stand in a line, as a table's side does. */
    fun plane(plan: List<P2>, heights: List<Float>): Plane? {
        val n = plan.size
        if (n < 3 || heights.size != n) return null
        val mx = plan.sumOf { it.x.toDouble() } / n; val mz = plan.sumOf { it.y.toDouble() } / n; val my = heights.sumOf { it.toDouble() } / n
        var xx = 0.0; var zz = 0.0; var xz = 0.0; var xy = 0.0; var zy = 0.0
        for (i in 0 until n) { val x = plan[i].x - mx; val z = plan[i].y - mz; val y = heights[i] - my; xx += x * x; zz += z * z; xz += x * z; xy += x * y; zy += z * y }
        val det = xx * zz - xz * xz
        if (det <= 1e-3 * (xx + zz) * (xx + zz)) return null
        return Plane(P2(mx.toFloat(), mz.toFloat()), my.toFloat(), P2(((xy * zz - zy * xz) / det).toFloat(), ((zy * xx - xy * xz) / det).toFloat()))
    }

    /** Surface [top] of those offered, and the [spot] on it. */
    class Choice(val top: Int, val spot: Spot, val how: String)

    /**
     * The surface to play on, for eyes at [eye], [eyeY] up, facing [ahead] (a unit vector): the nearest table the whole
     * board fits on; else a table in reach that it hangs over a little; else something level straight ahead, at a table's
     * height, that the scan has no better name for. The heights share one zero; [floor] is the floor's.
     */
    fun choose(tops: List<Top>, eye: P2, eyeY: Float, ahead: P2, floor: Float): Choice? {
        fun best(how: String, table: Boolean, w: Float, h: Float, cone: Float) = tops.indices
            .filter { tops[it].table == table && level(tops[it].y, eyeY, floor) }
            .mapNotNull { i -> spot(tops[i].outline, eye, w, h, ahead, cone)?.let { Choice(i, it, how) } }
            .minByOrNull { it.spot.at.dist(eye) }
        return best("table", true, Board.W, Board.H, -1f)
            ?: best("small table", true, Board.W * 0.6f, Board.H * 0.6f, -1f)
            ?: best("unnamed surface", false, Board.W, Board.H, 0.6f)
    }

    /** Whether [y] is a height to sit at: below the eyes, within a hand's reach of them, and well off the floor. */
    fun level(y: Float, eyeY: Float, floor: Float) = eyeY - y in 0.15f..1.1f && y - floor > 0.25f

    /** The most comfortable spot on the table [top] (its outline) for a player whose eyes are at [eye], or null if none fits.
     *  Only spots whose direction lies within [cone] (a cosine) of [ahead] count. */
    fun spot(top: List<P2>, eye: P2, w: Float = Board.W, h: Float = Board.H, ahead: P2 = P2(0f, -1f), cone: Float = -1f): Spot? {
        if (top.size < 3) return null
        val square = square(top)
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
            val look = (c - eye) * (1f / d)
            if (cone > -1f && look.x * ahead.x + look.y * ahead.y < cone) continue
            // Square to the table's sides, turned whichever of the four ways is nearest to facing the player.
            val yaw = square?.let { s -> s + round((atan2(-look.x, -look.y) - s) / QUARTER) * QUARTER } ?: atan2(-look.x, -look.y)
            val f = P2(-sin(yaw), -cos(yaw))
            val r = P2(-f.y, f.x)
            val fits = listOf(-1f to -1f, -1f to 1f, 1f to -1f, 1f to 1f).all { (a, b) -> inside(top, c + r * (a * w / 2) + f * (b * h / 2)) }
            if (fits) { cost = k; best = Spot(c, yaw) }
        }
        return best
    }

    /**
     * The turn (as a yaw) that lies along the sides of the table [top], up to a quarter turn; null for a round one, or one
     * of too many sides to say. Each side counts by its length, its angle taken four times so that all four sides agree.
     */
    fun square(top: List<P2>): Float? {
        var sx = 0.0; var sy = 0.0; var all = 0.0
        for (i in top.indices) {
            val a = top[i]; val b = top[(i + 1) % top.size]
            val len = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
            if (len < 1e-4) continue
            val yaw = atan2(-(b.x - a.x).toDouble(), -(b.y - a.y).toDouble())
            sx += len * cos(4 * yaw); sy += len * sin(4 * yaw); all += len
        }
        if (all <= 0.0 || hypot(sx, sy) < 0.5 * all) return null
        return (atan2(sy, sx) / 4).toFloat()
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
    private const val QUARTER = (PI / 2).toFloat()
}
