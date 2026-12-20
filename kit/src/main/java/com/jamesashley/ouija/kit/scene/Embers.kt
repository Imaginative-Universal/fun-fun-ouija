package com.jamesashley.ouija.kit.scene

import kotlin.math.min
import kotlin.math.sqrt

/**
 * The sparks of the spellwork: up to [cap] embers, each a short streak along its velocity (motion blur, so they read as
 * sparks rather than dots), white-hot when young and cooling to its own colour, slowed by air and pulled down by its
 * own gravity (portal spray arcs and falls; implosion sparks fly in weightless). A ring buffer: a new ember takes the
 * oldest slot. Drawn into a [DynLines] with a white additive material.
 */
class Embers(val cap: Int) {
    private val px = FloatArray(cap); private val py = FloatArray(cap); private val pz = FloatArray(cap)
    private val vx = FloatArray(cap); private val vy = FloatArray(cap); private val vz = FloatArray(cap)
    private val life = FloatArray(cap); private val dur = FloatArray(cap)
    private val cr = FloatArray(cap); private val cg = FloatArray(cap); private val cb = FloatArray(cap)
    private val grav = FloatArray(cap); private val drag = FloatArray(cap)
    private var next = 0
    /** Embers bounce on this height and slide (the real floor); the default is far below, so they never do. */
    var floor = -1000f
    /** How many are alive (after the last [update]). */
    var alive = 0
        private set

    fun emit(x: Float, y: Float, z: Float, ux: Float, uy: Float, uz: Float, seconds: Float, r: Float, g: Float, b: Float, gravity: Float = 2.6f, air: Float = 1.2f) {
        val i = next; next = (next + 1) % cap
        px[i] = x; py[i] = y; pz[i] = z; vx[i] = ux; vy[i] = uy; vz[i] = uz
        life[i] = seconds; dur[i] = seconds
        cr[i] = r; cg[i] = g; cb[i] = b
        grav[i] = gravity; drag[i] = air
    }

    fun update(dt: Float) {
        var n = 0
        for (i in 0 until cap) {
            if (life[i] <= 0f) continue
            life[i] -= dt
            if (life[i] <= 0f) continue
            n++
            val k = 1f - min(0.9f, drag[i] * dt)
            vx[i] *= k; vy[i] = vy[i] * k - grav[i] * dt; vz[i] *= k
            px[i] += vx[i] * dt; py[i] += vy[i] * dt; pz[i] += vz[i] * dt
            if (py[i] < floor) { py[i] = floor + 0.002f; vy[i] = -vy[i] * 0.35f; vx[i] *= 0.6f; vz[i] *= 0.6f }
        }
        alive = n
    }

    /** Every live ember as a streak [w] wide; [gain] scales the brightness. */
    fun draw(d: DynLines, w: Float, gain: Float = 1f, streak: Float = STREAK) {
        for (i in 0 until cap) {
            if (life[i] <= 0f) continue
            val k = life[i] / dur[i]
            val heat = ((k - 0.55f) / 0.45f).coerceIn(0f, 1f)
            val fade = sqrt(k) * gain
            d.color((cr[i] + (1f - cr[i]) * heat * 0.8f) * fade, (cg[i] + (1f - cg[i]) * heat * 0.8f) * fade, (cb[i] + (1f - cb[i]) * heat * 0.7f) * fade)
            var sx = vx[i] * streak; var sy = vy[i] * streak; var sz = vz[i] * streak
            val l = sqrt(sx * sx + sy * sy + sz * sz)
            if (l < 0.003f) {
                if (l < 1e-6f) { sx = 0f; sy = 0.003f; sz = 0f } else { val m = 0.003f / l; sx *= m; sy *= m; sz *= m }
            }
            d.rod(px[i] - sx, py[i] - sy, pz[i] - sz, px[i], py[i], pz[i], w)
            if (d.full) return
        }
    }

    fun clear() { life.fill(0f); alive = 0 }

    private companion object {
        /** Seconds of motion each streak shows. */
        const val STREAK = 0.028f
    }
}
