package com.jamesashley.ouija.spell

import android.graphics.Bitmap
import android.graphics.Color
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.Dyn
import com.jamesashley.ouija.kit.scene.TAU
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

/**
 * The poured circle as a picture (Arcana Lab's Circle, whose numbers these are): two lines of crushed chalk and salt,
 * grain by grain, unrolled into [STRIPS] strips one above another.
 */
internal object Chalk {
    /** Takes part of a second or more: call it off the main thread. */
    fun paint(): TextureResource? = runCatching {
        val t0 = System.nanoTime()
        val bmp = paintChalk()
        val tex = TextureResource.create(bmp, TextureCreateOption().apply { name = "ring-chalk"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }
        bmp.recycle()
        Log.i(Kit.TAG, "ring: painted in %.0f ms".format((System.nanoTime() - t0) / 1e6))
        tex
    }.onFailure { Log.w(Kit.TAG, "ring: no picture", it) }.getOrNull()

    private fun hash(x: Int, y: Int): Float {
        var h = x * 374761393 + y * 668265263; h = (h xor (h ushr 13)) * 1274126177; h = h xor (h ushr 16)
        return (h and 0xffff) / 65535f
    }
    /** Smooth noise with cells [s] pixels across, repeating every [wrap] cells along x. */
    private fun noise(x: Int, y: Int, s: Int, wrap: Int): Float {
        val i = x / s; val j = y / s; var u = (x % s) / s.toFloat(); var v = (y % s) / s.toFloat(); u = u * u * (3 - 2 * u); v = v * v * (3 - 2 * v)
        val i0 = i % wrap + s * 977; val i1 = (i + 1) % wrap + s * 977
        val a = hash(i0, j); val b = hash(i1, j); val c = hash(i0, j + 1); val d = hash(i1, j + 1)
        return a + (b - a) * u + (c - a) * v + (a - b - c + d) * u * v
    }
    /** One pixel of chalk: [d] how thickly it lies, [film] how much fine dust lies about. */
    private fun grain(x: Int, y: Int, d: Float, film: Float, wrap: Int): Int {
        val patch = noise(x, y, 64, wrap / 64); val clump = noise(x, y, 8, wrap / 8); val fine = hash(x, y + 7919)
        val need = 0.10f + 0.50f * clump + 0.34f * fine
        var a = ((d * (0.72f + 0.62f * patch) - need) / 0.22f).coerceIn(0f, 1f) * (0.80f + 0.2f * fine)
        a = max(a, film * (0.10f + 0.22f * clump * patch))
        if (hash(x / 2 + 31, y / 2) < film * 0.030f) a = max(a, 0.45f + 0.5f * fine) // grains thrown clear
        val g = (186 + 69 * hash(x + 5, y)).toInt()
        return Color.argb((a * 255).toInt(), g, g, (g * 0.97f).toInt())
    }

    private fun paintChalk(): Bitmap {
        val px = IntArray(W * ROW * STRIPS); val down = ROW / (OUT - IN)
        for (q in 0 until STRIPS) for (x in 0 until W) {
            val gx = q * W + x; val a = gx * TAU / (W * STRIPS)
            // Laid by hand: each ring wanders, swells and thins (whole waves round the circle, so it closes).
            val c0 = RING0 + 0.010f * sin(5f * a + 1f) + 0.006f * sin(13f * a); val w0 = 0.030f + 0.009f * sin(7f * a + 2f) + 0.006f * sin(23f * a)
            val c1 = RING1 + 0.012f * sin(4f * a) + 0.005f * sin(17f * a + 2f); val w1 = 0.038f + 0.010f * sin(9f * a) + 0.006f * sin(31f * a + 1f)
            for (y in 0 until ROW) {
                val rr = OUT - (y + 0.5f) / down; val e0 = (rr - c0) / w0; val e1 = (rr - c1) / w1; val o = (q * ROW + y) * W + x
                val line = max(exp(-e0 * e0 * e0 * e0), exp(-e1 * e1 * e1 * e1))
                val f0 = (rr - c0) / 0.055f; val f1 = (rr - c1) / 0.060f; val rim = (minOf(y, ROW - 1 - y) / 22f).coerceIn(0f, 1f)
                px[o] = if (rim <= 0f) 0 else grain(gx, q * ROW + y, line * rim, (0.14f + exp(-f0 * f0) + exp(-f1 * f1)).coerceAtMost(1f) * rim, W * STRIPS)
            }
        }
        val bmp = Bitmap.createBitmap(W, ROW * STRIPS, Bitmap.Config.ARGB_8888); bmp.setPixels(px, 0, W, 0, 0, W, ROW * STRIPS)
        return bmp
    }

    const val STRIPS = 8
    private const val W = 1024
    private const val ROW = 256
    /** Where the painted band begins and ends, its two lines, and the middle between them, as painted; [Ring] lays it a little smaller. */
    const val IN = 0.96f
    const val OUT = 1.36f
    private const val RING0 = 1.055f
    private const val RING1 = 1.270f
    const val MID = 1.160f
}

/** Up to [cap] textured quads rewritten every frame, each corner with its own colour. */
internal class Cards(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 1, centre, half, name) {
    /** The first vertex of a new quad (fill it and the next three with [at]), or -1 when there is no room. */
    fun open(): Int { if (n >= cap) return -1; n++; return (n - 1) * 4 }
    fun at(v: Int, p: Vector3, u: Float, w: Float, cr: Float, cg: Float, cb: Float, ca: Float = 1f) {
        r = cr; g = cg; b = cb; a = ca
        put(v, p.x, p.y, p.z); uv(v, u, w)
    }
}
