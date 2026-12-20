package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Ribbons of energy for the `Flow` graph, rewritten every frame: each runs through a list of points and is turned to
 * face the eye all along its length. uv0 is metres along and 0..1 across; uv1 is the ribbon's seed and how eaten away it
 * is there (0 whole .. 1 gone). The vertex colour is the tint, its alpha the strength. [cap] segments in all ribbons.
 * Set [eye] once a frame, then [begin], any number of [ribbon]s, [end].
 */
class Ribbons(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 1, centre, half, name) {
    private var ex = 0f; private var ey = 1.6f; private var ez = 0f
    fun eye(e: Vector3) { ex = e.x; ey = e.y; ez = e.z }

    /** Strength, half width and wear at [k] (0..1 along the ribbon). */
    fun interface Along { fun at(k: Float): Float }

    /**
     * One ribbon through [count] points of [xyz] (three floats a point, from point [first]), [width] metres across,
     * scaled along its length by [taper] and its strength by [strength]; [eaten] wears it away. [u0] shifts the pattern.
     */
    fun ribbon(xyz: FloatArray, count: Int, width: Float, seed: Float, first: Int = 0, u0: Float = 0f,
               taper: Along = ENDS, strength: Along = ONE, eaten: Along = ZERO) {
        if (count < 2) return
        var u = u0
        var sx0 = 0f; var sy0 = 0f; var sz0 = 0f
        var px = 0f; var py = 0f; var pz = 0f; var a0 = 0f; var e0 = 0f; var uPrev = u0
        val a = this.a
        for (i in 0 until count) {
            val o = (first + i) * 3
            val x = xyz[o]; val y = xyz[o + 1]; val z = xyz[o + 2]
            // The direction here: across the neighbours, so bends are smooth.
            val p = if (i > 0) o - 3 else o; val q = if (i < count - 1) o + 3 else o
            val dx = xyz[q] - xyz[p]; val dy = xyz[q + 1] - xyz[p + 1]; val dz = xyz[q + 2] - xyz[p + 2]
            val vx = ex - x; val vy = ey - y; val vz = ez - z
            var sx = dy * vz - dz * vy; var sy = dz * vx - dx * vz; var sz = dx * vy - dy * vx
            val l = sqrt(sx * sx + sy * sy + sz * sz)
            val k = i.toFloat() / (count - 1)
            val h = width / 2 * taper.at(k)
            if (l > 1e-7f) { sx *= h / l; sy *= h / l; sz *= h / l } else { sx = sx0; sy = sy0; sz = sz0 }
            val a1 = a * strength.at(k); val e1 = eaten.at(k)
            if (i > 0) {
                u += sqrt((x - px) * (x - px) + (y - py) * (y - py) + (z - pz) * (z - pz))
                if (n >= cap) return
                val v = n * 4
                this.a = a0
                put(v, px - sx0, py - sy0, pz - sz0); uv(v, uPrev, 0f, seed, e0)
                put(v + 3, px + sx0, py + sy0, pz + sz0); uv(v + 3, uPrev, 1f, seed, e0)
                this.a = a1
                put(v + 1, x - sx, y - sy, z - sz); uv(v + 1, u, 0f, seed, e1)
                put(v + 2, x + sx, y + sy, z + sz); uv(v + 2, u, 1f, seed, e1)
                this.a = a
                n++
            }
            px = x; py = y; pz = z; sx0 = sx; sy0 = sy; sz0 = sz; a0 = a1; e0 = e1; uPrev = u
        }
    }

    companion object {
        val ONE = Along { 1f }
        val ZERO = Along { 0f }
        /** Thin at both ends. */
        val ENDS = Along { k -> sin(k * 3.14159f).coerceAtLeast(0f).let { sqrt(it) } }
        /** Full at the start, thinning to the tail. */
        val TAIL = Along { k -> sqrt(1f - k) }

        /**
         * Fills [out] with [count] points of a curve from [a] to [b] that bows by [bow] and writhes: coiling round its
         * own line [turns] times at radius [coil], moving with [phase]. Both ends stay put.
         */
        fun tendril(out: FloatArray, count: Int, a: Vector3, b: Vector3, bow: Vector3, coil: Float, turns: Float, phase: Float) {
            val d = (b - a)
            val (u, v) = basis(if (d.len() < 1e-5f) UP else d.normalized())
            for (i in 0 until count) {
                val k = i.toFloat() / (count - 1)
                val m = 4f * k * (1f - k)
                val th = k * turns * TAU + phase
                val r = coil * sqrt(m)
                val c = cos(th) * r; val s = sin(th) * r
                out[i * 3] = a.x + d.x * k + bow.x * m + u.x * c + v.x * s
                out[i * 3 + 1] = a.y + d.y * k + bow.y * m + u.y * c + v.y * s
                out[i * 3 + 2] = a.z + d.z * k + bow.z * m + u.z * c + v.z * s
            }
        }
    }
}

/**
 * Billboards of smoke for the `Puff` graph, each turned to the eye: [puff] draws one at (x, y, z), [s] across, turned by
 * [spin], with its own [seed] and [age] (0 fresh .. 1 worn to nothing). Big see-through quads are costly where they
 * overlap: keep it to about 60 at half a metre, fewer if they are near the eye.
 */
class Puffs(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 1, centre, half, name) {
    private var ex = 0f; private var ey = 1.6f; private var ez = 0f
    fun eye(e: Vector3) { ex = e.x; ey = e.y; ez = e.z }

    fun puff(x: Float, y: Float, z: Float, s: Float, seed: Float, age: Float = 0f, spin: Float = 0f): Boolean {
        if (n >= cap) return false
        val fx = ex - x; val fy = ey - y; val fz = ez - z
        val fl = sqrt(fx * fx + fy * fy + fz * fz); val hl = sqrt(fx * fx + fz * fz)
        if (fl < 1e-4f || hl < 1e-5f) return false
        val ux = fz / hl; val uz = -fx / hl
        val vx = (fy * uz) / fl; val vy = (fz * ux - fx * uz) / fl; val vz = (-fy * ux) / fl
        val c = cos(spin) * s / 2; val q = sin(spin) * s / 2
        // Turned axes in the facing plane.
        val ax = ux * c + vx * q; val ay = vy * q; val az = uz * c + vz * q
        val bx = vx * c - ux * q; val by = vy * c; val bz = vz * c - uz * q
        val v = n * 4
        put(v, x - ax - bx, y - ay - by, z - az - bz); uv(v, 0f, 0f, seed, age)
        put(v + 1, x + ax - bx, y + ay - by, z + az - bz); uv(v + 1, 1f, 0f, seed, age)
        put(v + 2, x + ax + bx, y + ay + by, z + az + bz); uv(v + 2, 1f, 1f, seed, age)
        put(v + 3, x - ax + bx, y - ay + by, z - az + bz); uv(v + 3, 0f, 1f, seed, age)
        n++
        return true
    }
}
