package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Dot product (the kit has none at top level). */
fun dot3(a: Vector3, b: Vector3) = a.x * b.x + a.y * b.y + a.z * b.z

/** The point at angle [a] on the circle of radius [r] round [c] in the plane of unit vectors [u], [v]. */
fun ptOn(c: Vector3, u: Vector3, v: Vector3, r: Float, a: Float): Vector3 {
    val ca = cos(a) * r; val sa = sin(a) * r
    return Vector3(c.x + u.x * ca + v.x * sa, c.y + u.y * ca + v.y * sa, c.z + u.z * ca + v.z * sa)
}

/** A circle (or an arc from [a0] over [arc]) of [seg] bars in the plane of [u], [v], in [d]'s current colour. */
fun circ(d: DynLines, c: Vector3, u: Vector3, v: Vector3, r: Float, w: Float, seg: Int, a0: Float = 0f, arc: Float = TAU) {
    if (r <= 1e-5f || seg <= 0) return
    var px = c.x + (u.x * cos(a0) + v.x * sin(a0)) * r
    var py = c.y + (u.y * cos(a0) + v.y * sin(a0)) * r
    var pz = c.z + (u.z * cos(a0) + v.z * sin(a0)) * r
    for (i in 1..seg) {
        val a = a0 + arc * i / seg
        val ca = cos(a); val sa = sin(a)
        val qx = c.x + (u.x * ca + v.x * sa) * r
        val qy = c.y + (u.y * ca + v.y * sa) * r
        val qz = c.z + (u.z * ca + v.z * sa) * r
        d.rod(px, py, pz, qx, qy, qz, w)
        px = qx; py = qy; pz = qz
    }
}

/** The same circle into a static mesh. */
fun circB(b: MeshBuilder, c: Vector3, u: Vector3, v: Vector3, r: Float, w: Float, seg: Int, a0: Float = 0f, arc: Float = TAU) {
    for (i in 0 until seg) b.rod(ptOn(c, u, v, r, a0 + arc * i / seg), ptOn(c, u, v, r, a0 + arc * (i + 1) / seg), w)
}

/**
 * An invented alphabet of sigils for the wards, the gate and the rings (no real script): each rune is a few strokes on
 * a 3 x 3 lattice of a unit cell (a stem or a bar, two or three short strokes between neighbouring points, sometimes a
 * small ring or a tick), made once from a fixed seed so every run draws the same glyphs.
 */
object Runes {
    const val N = 32
    /** Per rune: segments x0, y0, x1, y1 in -0.5 .. 0.5 (y up). */
    private val SEG: Array<FloatArray>

    init {
        val rnd = Random(22)
        fun lx(i: Int) = (i % 3) * 0.5f - 0.5f
        fun ly(i: Int) = 0.5f - (i / 3) * 0.5f
        SEG = Array(N) {
            val s = ArrayList<Float>()
            fun line(a: Int, b: Int) { s += lx(a); s += ly(a); s += lx(b); s += ly(b) }
            when (rnd.nextInt(4)) {
                0, 1 -> line(1, 7) // a stem
                2 -> line(0, 2) // a bar over it
                else -> { line(6, 8); line(1, 4) } // a foot and a short stem
            }
            repeat(2 + rnd.nextInt(2)) {
                val a = rnd.nextInt(9)
                var b = a
                do { b = rnd.nextInt(9) } while (b == a || abs(a % 3 - b % 3) > 1 || abs(a / 3 - b / 3) > 1)
                line(a, b)
            }
            if (rnd.nextFloat() < 0.4f) {
                val p = intArrayOf(0, 2, 4, 6, 8)[rnd.nextInt(5)]
                val cx = lx(p) * 0.8f; val cy = ly(p) * 0.8f
                for (k in 0 until 6) {
                    val a0 = TAU * k / 6; val a1 = TAU * (k + 1) / 6
                    s += cx + cos(a0) * 0.15f; s += cy + sin(a0) * 0.15f; s += cx + cos(a1) * 0.15f; s += cy + sin(a1) * 0.15f
                }
            }
            if (rnd.nextFloat() < 0.3f) { val y = ly(rnd.nextInt(3) * 3); s += -0.2f; s += y; s += 0.2f; s += y }
            s.toFloatArray()
        }
    }

    /** Rune [i] centred on [c], its right along [ru] and up along [rv] (unit), [size] across, bars [w] wide. */
    fun draw(d: DynLines, i: Int, c: Vector3, ru: Vector3, rv: Vector3, size: Float, w: Float) {
        val s = SEG[((i % N) + N) % N]
        var k = 0
        while (k + 3 < s.size) {
            val x0 = s[k] * size; val y0 = s[k + 1] * size; val x1 = s[k + 2] * size; val y1 = s[k + 3] * size
            d.rod(c.x + ru.x * x0 + rv.x * y0, c.y + ru.y * x0 + rv.y * y0, c.z + ru.z * x0 + rv.z * y0,
                c.x + ru.x * x1 + rv.x * y1, c.y + ru.y * x1 + rv.y * y1, c.z + ru.z * x1 + rv.z * y1, w)
            k += 4
        }
    }

    /** The same into a static mesh (built once). */
    fun build(b: MeshBuilder, i: Int, c: Vector3, ru: Vector3, rv: Vector3, size: Float, w: Float) {
        val s = SEG[((i % N) + N) % N]
        var k = 0
        while (k + 3 < s.size) {
            b.rod(c + ru * (s[k] * size) + rv * (s[k + 1] * size), c + ru * (s[k + 2] * size) + rv * (s[k + 3] * size), w)
            k += 4
        }
    }
}
