package com.jamesashley.ouija.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

/** Sigils after Austin Osman Spare: strike the vowels and the repeats, and draw what is left as one line. */
object Sigil {
    fun reduce(name: String): String {
        val letters = name.uppercase().filter { it in 'A'..'Z' }
        val kept = letters.filter { it !in "AEIOU" }.toList().distinct().joinToString("")
        return kept.ifEmpty { letters.toList().distinct().joinToString("") }
    }

    /** The sigil's corners on a unit disc (always three or more): each letter has its place on a wheel of twenty-six. */
    fun points(name: String): List<P2> {
        val word = reduce(name).ifEmpty { "KX" }
        val pts = word.mapIndexed { i, c ->
            val a = ((c - 'A') / 26.0 * 2 * PI).toFloat()
            val k = if (i % 2 == 0) 0.95f else 0.62f
            P2(sin(a) * k, cos(a) * k)
        }
        fun turned(p: P2, k: Float) = P2(-p.y * k, p.x * k)
        return when (pts.size) {
            1 -> listOf(pts[0], turned(pts[0], -0.6f), turned(pts[0], 0.8f), pts[0] * -0.9f, pts[0] * 0.2f)
            2 -> {
                // Two letters alone are one line: the first gives the place to start, the second how far round each corner is.
                val a = atan2(pts[0].x, pts[0].y); val step = (2 * PI).toFloat() * (0.36f + 0.09f * (word.last() - 'A') / 26f)
                listOf(0.95f, 0.75f, 0.9f, 0.55f, 0.85f).mapIndexed { i, k -> P2(sin(a + i * step) * k, cos(a + i * step) * k) }
            }
            3 -> pts + listOf(turned(pts[0], 0.8f), pts[1] * -0.9f)
            else -> pts
        }
    }
}

/** Tracing a line with a fingertip: the stroke must pass near each mark in order. It forgives wobble, not skipping. */
class Trace(private val marks: List<P2>, private val reach: Float) {
    constructor(line: List<P2>, reach: Float, spacing: Float) : this(resample(line, spacing), reach)

    var next = 0
        private set
    val done get() = next >= marks.size
    val progress get() = if (marks.isEmpty()) 1f else next / marks.size.toFloat()
    val target: P2? get() = marks.getOrNull(next)

    /** The fingertip on the surface at [p]. Returns true when it advanced. */
    fun touch(p: P2): Boolean {
        val from = next
        while (next < marks.size && marks[next].dist(p) <= reach) next++
        return next > from
    }

    companion object {
        fun resample(line: List<P2>, spacing: Float): List<P2> {
            if (line.size < 2) return line
            val out = arrayListOf(line[0])
            for (i in 1 until line.size) {
                val a = line[i - 1]; val b = line[i]
                val n = (a.dist(b) / spacing).toInt().coerceAtLeast(1)
                for (k in 1..n) out += a + (b - a) * (k / n.toFloat())
            }
            return out
        }
    }
}
