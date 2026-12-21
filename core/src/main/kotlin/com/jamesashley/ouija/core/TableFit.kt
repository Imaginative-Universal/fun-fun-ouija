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
            val look = (c - eye) * (1f / d)
            // Of places as near as each other, the one most nearly ahead; else the board hops from side to side.
            val k = abs(d - BEST) + ASIDE * (1f - (look.x * ahead.x + look.y * ahead.y))
            if (k >= cost) continue
            if (cone > -1f && look.x * ahead.x + look.y * ahead.y < cone) continue
            // Square to the table's sides, turned whichever of the four ways is nearest to facing the player.
            val yaw = square?.let { s -> s + round((atan2(-look.x, -look.y) - s) / QUARTER) * QUARTER } ?: atan2(-look.x, -look.y)
            if (fits(top, Spot(c, yaw), w, h)) { cost = k; best = Spot(c, yaw) }
        }
        return best
    }

    /** Whether a board of this size, lying at [s], is on the table [top] with all four corners. */
    fun fits(top: List<P2>, s: Spot, w: Float = Board.W, h: Float = Board.H): Boolean {
        val f = P2(-sin(s.yaw), -cos(s.yaw))
        val r = P2(-f.y, f.x)
        return listOf(-1f to -1f, -1f to 1f, 1f to -1f, 1f to 1f).all { (a, b) -> inside(top, s.at + r * (a * w / 2) + f * (b * h / 2)) }
    }

    /** A spot the player has shown with a hand at [hand]: there, but never too near the eyes or out of reach, facing them. */
    fun shown(hand: P2, eye: P2, ahead: P2): Spot {
        val d = hand.dist(eye)
        val look = if (d > 0.05f) (hand - eye) * (1f / d) else ahead
        return Spot(eye + look * d.coerceIn(REACH), atan2(-look.x, -look.y))
    }

    /**
     * The table without the scan's mistakes: the scan often runs a corner of it out over a lap or the edge of a seat. The
     * rectangle that agrees best with [top], cut back at each side to where the table is nearly its full breadth; [top]
     * itself when no rectangle is much like it, as for a round table.
     */
    fun tidy(top: List<P2>): List<P2> {
        if (top.size < 3) return top
        val x0 = top.minOf { it.x }; val x1 = top.maxOf { it.x }; val y0 = top.minOf { it.y }; val y1 = top.maxOf { it.y }
        val step = maxOf(0.02f, kotlin.math.sqrt((x1 - x0) * (y1 - y0) / 2500f))
        val cells = ArrayList<P2>()
        for (i in 0..((x1 - x0) / step).toInt()) for (j in 0..((y1 - y0) / step).toInt()) P2(x0 + (i + 0.5f) * step, y0 + (j + 0.5f) * step).let { if (inside(top, it)) cells += it }
        if (cells.size < 20) return top
        var best = top; var agrees = LIKE
        for (deg in 0 until 90 step 2) {
            val a = Math.toRadians(deg.toDouble()).toFloat(); val c = cos(a); val s = sin(a)
            val us = FloatArray(cells.size) { cells[it].x * c + cells[it].y * s }; val vs = FloatArray(cells.size) { cells[it].y * c - cells[it].x * s }
            /** The stretch of [of] over which the table, between [lo] and [hi] of [across], is nearly as broad as anywhere. */
            fun cut(of: FloatArray, across: FloatArray, lo: Float, hi: Float, from: Float, to: Float): Pair<Float, Float>? {
                val bin = step * 2f
                val n = ((to - from) / bin).toInt().coerceAtLeast(1)
                val low = FloatArray(n) { hi }; val high = FloatArray(n) { lo }
                for (k in of.indices) if (across[k] in lo..hi && of[k] in from..to) {
                    val i = ((of[k] - from) / (to - from) * n).toInt().coerceAtMost(n - 1)
                    low[i] = minOf(low[i], across[k]); high[i] = maxOf(high[i], across[k])
                }
                val broad = FloatArray(n) { (high[it] - low[it]).coerceAtLeast(0f) }
                val least = broad.max() * BROAD
                val first = broad.indexOfFirst { it >= least }; val last = broad.indexOfLast { it >= least }
                return if (first < 0) null else (from + (to - from) * first / n) to (from + (to - from) * (last + 1) / n)
            }
            // Which pair of sides is cut back first matters: a corner run out makes the table longer one way only.
            for (first in 0..1) {
                var u0 = us.min() - step / 2; var u1 = us.max() + step / 2; var v0 = vs.min() - step / 2; var v1 = vs.max() + step / 2
                repeat(4) { k ->
                    if (k % 2 == first) cut(vs, us, u0, u1, v0, v1)?.let { v0 = it.first; v1 = it.second }
                    else cut(us, vs, v0, v1, u0, u1)?.let { u0 = it.first; u1 = it.second }
                }
                val kept = us.indices.count { us[it] in u0..u1 && vs[it] in v0..v1 } * step * step
                val both = kept / ((u1 - u0) * (v1 - v0) + cells.size * step * step - kept)
                if (both > agrees) {
                    agrees = both
                    best = listOf(u0 to v0, u1 to v0, u1 to v1, u0 to v1).map { (u, v) -> P2(u * c - v * s, u * s + v * c) }
                }
            }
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
    /** What it costs a spot to lie aside: metres, at a right angle. */
    private const val ASIDE = 0.25f
    /** How much of its greatest breadth a table still has at its edge. */
    private const val BROAD = 0.9f
    /** What a rectangle and the scan must have in common, of all they cover together, for the table to be that rectangle. */
    private const val LIKE = 0.75f
    private const val QUARTER = (PI / 2).toFloat()
}
