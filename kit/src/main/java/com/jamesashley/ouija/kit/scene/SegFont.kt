package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.math.Vector3

/**
 * A segment font of lines of light for the readouts in 3D (angles, slice height, counts): numbers that change every
 * frame cannot be painted into textures (each texture costs a handle for good), so they are drawn as bars in a
 * [DynLines]. Cradle's font, with a degree sign. Each glyph is strokes between points of a 1 x 2 cell: 0 top left,
 * 1 top centre, 2 top right, 3..5 the middle row, 6..8 the bottom row, 9 just above the bottom centre (full stop), and
 * a..d a small square at the top left (the degree sign).
 */
object SegFont {
    private val PX = floatArrayOf(0f, 0.5f, 1f, 0f, 0.5f, 1f, 0f, 0.5f, 1f, 0.5f, 0.05f, 0.4f, 0.4f, 0.05f)
    private val PY = floatArrayOf(2f, 2f, 2f, 1f, 1f, 1f, 0f, 0f, 0f, 0.22f, 2f, 2f, 1.62f, 1.62f)

    private val SRC = mapOf(
        '0' to "02 28 86 60 62", '1' to "17 31", '2' to "02 25 53 36 68", '3' to "02 28 86 45", '4' to "03 35 28",
        '5' to "20 03 35 58 86", '6' to "20 06 68 85 53", '7' to "02 27", '8' to "02 28 86 60 35", '9' to "53 30 02 28 86",
        'A' to "60 02 28 35", 'B' to "06 01 15 35 58 86", 'C' to "20 06 68", 'D' to "06 01 15 58 86", 'E' to "20 06 68 34",
        'F' to "20 06 34", 'G' to "20 06 68 85 54", 'H' to "06 28 35", 'I' to "02 17 68", 'J' to "28 86 63", 'K' to "06 32 38", 'L' to "06 68",
        'M' to "60 04 42 28", 'N' to "60 08 82", 'O' to "02 28 86 60", 'P' to "60 02 25 53", 'Q' to "02 28 86 60 48", 'R' to "60 02 25 53 48",
        'S' to "20 03 35 58 86", 'T' to "02 17", 'U' to "06 68 82", 'V' to "07 72", 'W' to "06 64 48 82", 'X' to "08 26",
        'Y' to "04 24 47", 'Z' to "02 26 68", '-' to "35", '.' to "79", '/' to "62", '+' to "35 14 47", '#' to "14 47 35",
        '=' to "34 45 67 78", '°' to "ab bc cd da", '|' to "17", '<' to "23 38", '>' to "05 56",
    )

    private fun point(c: Char): Int = if (c in '0'..'9') c - '0' else 10 + (c - 'a')

    private val STROKES: Map<Char, IntArray> = SRC.mapValues { (_, s) ->
        s.split(' ').filter { it.length == 2 }.flatMap { listOf(point(it[0]), point(it[1])) }.toIntArray()
    }

    /** Advance of one glyph, in glyph heights. */
    const val ADVANCE = 0.78f
    fun width(text: String, h: Float) = (text.length * ADVANCE - (ADVANCE - 0.5f)) * h

    /**
     * Draws [text] (upper case) into [d] in its current colour: [o] is the baseline's start (or its middle with
     * [align] 0.5, its end with 1), [u] runs along the line, [v] up the glyphs (unit vectors), [h] the glyph height,
     * [w] the bar width. [glow]: a dim sleeve under each bar (twice the bars).
     */
    fun draw(d: DynLines, text: String, o: Vector3, u: Vector3, v: Vector3, h: Float, w: Float, align: Float = 0f, glow: Boolean = false) {
        val r0 = d.r; val g0 = d.g; val b0 = d.b; val a0 = d.a
        if (glow) {
            d.color(r0 * 0.22f, g0 * 0.22f, b0 * 0.22f, a0)
            pass(d, text, o, u, v, h, w * 3f, align)
            d.color(r0, g0, b0, a0)
        }
        pass(d, text, o, u, v, h, w, align)
    }

    private fun pass(d: DynLines, text: String, o: Vector3, u: Vector3, v: Vector3, h: Float, w: Float, align: Float) {
        val s = h / 2f
        val start = o + u * (-width(text, h) * align)
        for ((i, c) in text.withIndex()) {
            val st = STROKES[c] ?: continue
            val ox = start.x + u.x * (i * ADVANCE * h); val oy = start.y + u.y * (i * ADVANCE * h); val oz = start.z + u.z * (i * ADVANCE * h)
            var k = 0
            while (k + 1 < st.size) {
                val p = st[k]; val q = st[k + 1]
                if (p == q) { k += 2; continue }
                val px = PX[p] * s; val py = PY[p] * s; val qx = PX[q] * s; val qy = PY[q] * s
                d.rod(ox + u.x * px + v.x * py, oy + u.y * px + v.y * py, oz + u.z * px + v.z * py,
                    ox + u.x * qx + v.x * qy, oy + u.y * qx + v.y * qy, oz + u.z * qx + v.z * qy, w)
                k += 2
            }
        }
    }

    /** The same into a static mesh (built once). */
    fun build(b: MeshBuilder, text: String, o: Vector3, u: Vector3, v: Vector3, h: Float, w: Float, align: Float = 0f) {
        val s = h / 2f
        val start = o + u * (-width(text, h) * align)
        for ((i, c) in text.withIndex()) {
            val st = STROKES[c] ?: continue
            val org = start + u * (i * ADVANCE * h)
            var k = 0
            while (k + 1 < st.size) {
                val p = st[k]; val q = st[k + 1]
                if (p != q) b.rod(org + u * (PX[p] * s) + v * (PY[p] * s), org + u * (PX[q] * s) + v * (PY[q] * s), w)
                k += 2
            }
        }
    }
}
