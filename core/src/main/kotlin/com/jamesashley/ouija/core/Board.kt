package com.jamesashley.ouija.core

import kotlin.math.hypot

/** A point on the board, metres from its centre: x to the player's right, y away from the player. */
data class P2(val x: Float, val y: Float) {
    operator fun plus(o: P2) = P2(x + o.x, y + o.y)
    operator fun minus(o: P2) = P2(x - o.x, y - o.y)
    operator fun times(k: Float) = P2(x * k, y * k)
    fun dist(o: P2) = hypot(x - o.x, y - o.y)
    val len get() = hypot(x, y)
}

/** The board's layout: where each glyph is printed. The texture is drawn from the same numbers (tools/art/board.py). */
object Board {
    const val W = 0.56f
    const val H = 0.38f
    const val YES = "YES"
    const val NO = "NO"
    const val GOODBYE = "GOODBYE"
    val HOME = P2(0f, -0.1f)

    /** Every glyph and its place. Two arcs of letters, a row of digits, the corners, GOODBYE at the foot. */
    val glyphs: Map<String, P2> = buildMap {
        arc("ABCDEFGHIJKLM", 0.060f, 0.052f)
        arc("NOPQRSTUVWXYZ", 0.005f, 0.046f)
        "1234567890".forEachIndexed { i, c -> put(c.toString(), P2((i - 4.5f) * 0.036f, -0.062f)) }
        put(YES, P2(-0.205f, 0.148f))
        put(NO, P2(0.205f, 0.148f))
        put(GOODBYE, P2(0f, -0.145f))
    }

    private fun MutableMap<String, P2>.arc(s: String, y: Float, rise: Float) = s.forEachIndexed { i, c ->
        val t = (i - 6) / 6f
        put(c.toString(), P2(t * 0.222f, y + rise * (1f - t * t)))
    }

    /** The glyph nearest [p] within [r] metres, or null. */
    fun at(p: P2, r: Float = 0.016f): String? = glyphs.minByOrNull { it.value.dist(p) }?.takeIf { it.value.dist(p) <= r }?.key

    /** The stops that spell [text]: whole-word glyphs stay whole, spaces and anything unprinted are dropped. */
    fun spell(text: String): List<String> = text.uppercase().split(' ').flatMap { w ->
        if (w in glyphs) listOf(w) else w.map { it.toString() }.filter { it in glyphs }
    }
}
