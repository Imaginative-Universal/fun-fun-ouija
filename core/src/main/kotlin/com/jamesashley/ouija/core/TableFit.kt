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
            // The scan can hold on to an old reading of a table, a hand under the new one: what lies under another top is not the top.
            .let { all -> all.filter { c -> table || all.none { tops[it.top].y > tops[c.top].y + 0.04f && inside(tops[it.top].outline, c.spot.at) } } }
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
     * The table without the scan's mistakes: the scan rounds the corners off, and often runs one of them out over a lap or
     * the edge of a seat. The rectangle, at any angle, that covers the most of [top] and the least of what lies outside it;
     * [top] itself when an oval is truer to it, or no rectangle is much like it.
     */
    fun tidy(top: List<P2>): List<P2> {
        if (top.size < 3) return top
        val all = area(top)
        if (all < 0.01f || oval(top, all)) return top
        var most = -Float.MAX_VALUE; var turn = 0f; var sides = FloatArray(4); var agrees = 0f
        fun attempt(deg: Float) {
            val a = Math.toRadians(deg.toDouble()).toFloat(); val c = cos(a); val s = sin(a)
            val q = top.map { P2(it.x * c + it.y * s, it.y * c - it.x * s) }
            val r = floatArrayOf(q.minOf { it.x }, q.maxOf { it.x }, q.minOf { it.y }, q.maxOf { it.y })
            var on = 0f
            fun worth(): Float {
                if (r[1] - r[0] < 0.05f || r[3] - r[2] < 0.05f) return -Float.MAX_VALUE
                on = area(cut(cut(cut(cut(q, true, r[0], 1f), true, r[1], -1f), false, r[2], 1f), false, r[3], -1f))
                return (1f + EMPTY) * on - EMPTY * (r[1] - r[0]) * (r[3] - r[2])
            }
            var now = worth()
            // Each side comes in for as long as that leaves out more of nothing than of the table.
            for (step in floatArrayOf(0.04f, 0.01f)) do {
                var better = false
                for (i in 0..3) {
                    val was = r[i]; r[i] += if (i % 2 == 0) step else -step
                    val v = worth()
                    if (v > now + 1e-6f) { now = v; better = true } else r[i] = was
                }
            } while (better)
            if (now > most) { most = now; turn = deg; sides = r; worth(); agrees = on / ((r[1] - r[0]) * (r[3] - r[2]) + all - on) }
        }
        for (deg in -45 until 45 step 3) attempt(deg.toFloat())
        val about = turn
        for (k in -4..4) if (k != 0) attempt(about + k * 0.5f)
        if (agrees < LIKE) return top
        val a = Math.toRadians(turn.toDouble()).toFloat(); val c = cos(a); val s = sin(a)
        // What is left of a corner run out: each side comes in to where the table is nearly its full breadth.
        val q = top.map { P2(it.x * c + it.y * s, it.y * c - it.x * s) }
        repeat(2) { for (long in 0..1) for (k in 0..1) {
            val i = 2 * (1 - long) + k; val lo = 2 * long
            while (sides[i - k + 1] - sides[i - k] > 0.1f && broad(q, long == 1, sides[i], sides[lo], sides[lo + 1]) < BROAD * (sides[lo + 1] - sides[lo])) sides[i] += if (k == 0) 0.005f else -0.005f
        } }
        return listOf(sides[0] to sides[2], sides[1] to sides[2], sides[1] to sides[3], sides[0] to sides[3]).map { (u, v) -> P2(u * c - v * s, u * s + v * c) }
    }

    /** How broad [p] is, between [lo] and [hi], along the line where x ([wide]) or y is [at]. */
    private fun broad(p: List<P2>, wide: Boolean, at: Float, lo: Float, hi: Float): Float {
        var from = Float.MAX_VALUE; var to = -Float.MAX_VALUE
        for (i in p.indices) {
            val a = p[i]; val b = p[(i + 1) % p.size]
            val a0 = if (wide) a.x else a.y; val b0 = if (wide) b.x else b.y
            if ((a0 >= at) == (b0 >= at)) continue
            val a1 = if (wide) a.y else a.x; val b1 = if (wide) b.y else b.x
            val v = a1 + (b1 - a1) * (at - a0) / (b0 - a0)
            from = minOf(from, v); to = maxOf(to, v)
        }
        return (minOf(to, hi) - maxOf(from, lo)).coerceAtLeast(0f)
    }

    private fun area(p: List<P2>): Float {
        var sum = 0f
        for (i in p.indices) { val a = p[i]; val b = p[(i + 1) % p.size]; sum += a.x * b.y - b.x * a.y }
        return abs(sum) / 2
    }

    /** What of [p] lies past [limit] along x ([wide]) or y, on the side [sign] points to. */
    private fun cut(p: List<P2>, wide: Boolean, limit: Float, sign: Float): List<P2> {
        val out = ArrayList<P2>(p.size + 2)
        for (i in p.indices) {
            val a = p[(i + p.size - 1) % p.size]; val b = p[i]
            val da = ((if (wide) a.x else a.y) - limit) * sign; val db = ((if (wide) b.x else b.y) - limit) * sign
            if ((da >= 0f) != (db >= 0f)) out += a + (b - a) * (da / (da - db))
            if (db >= 0f) out += b
        }
        return out
    }

    /** Whether [top], [all] in area, is round: nearly the same as the ellipse that is spread as it is. */
    private fun oval(top: List<P2>, all: Float): Boolean {
        val x0 = top.minOf { it.x }; val x1 = top.maxOf { it.x }; val y0 = top.minOf { it.y }; val y1 = top.maxOf { it.y }
        val step = kotlin.math.sqrt((x1 - x0) * (y1 - y0) / 2500f)
        val cells = ArrayList<P2>()
        for (i in 0..((x1 - x0) / step).toInt()) for (j in 0..((y1 - y0) / step).toInt()) P2(x0 + (i + 0.5f) * step, y0 + (j + 0.5f) * step).let { if (inside(top, it)) cells += it }
        if (cells.size < 20) return false
        val mx = cells.map { it.x }.average().toFloat(); val my = cells.map { it.y }.average().toFloat()
        var xx = 0f; var yy = 0f; var xy = 0f
        for (p in cells) { val x = p.x - mx; val y = p.y - my; xx += x * x; yy += y * y; xy += x * y }
        xx /= cells.size; yy /= cells.size; xy /= cells.size
        val det = xx * yy - xy * xy
        if (det <= 0f) return false
        val both = all * cells.count { val x = it.x - mx; val y = it.y - my; (yy * x * x - 2 * xy * x * y + xx * y * y) / det <= 4f } / cells.size
        return both / (4f * PI.toFloat() * kotlin.math.sqrt(det) + all - both) > ROUND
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
    /** How much worse it is for the rectangle to cover what is not table than to leave out what is. */
    private const val EMPTY = 2f
    /** How much of its breadth a table still has at its very edge: less, and it is something run out from it. */
    private const val BROAD = 0.8f
    /** What an ellipse and the scan must have in common for the table to be a round one; a scanned rectangle has under 0.9. */
    private const val ROUND = 0.95f
    /** What a rectangle and the scan must have in common, of all they cover together, for the table to be that rectangle. */
    private const val LIKE = 0.75f
    private const val QUARTER = (PI / 2).toFloat()
}
