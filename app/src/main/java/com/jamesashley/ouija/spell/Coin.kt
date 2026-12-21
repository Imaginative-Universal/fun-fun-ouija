package com.jamesashley.ouija.spell

import com.jamesashley.ouija.kit.scene.sheetEntity
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The coin, struck with a fox's mask, a ring of beads and a raised rim. Metal shows only what it mirrors: a flat disc
 * mirrors one spot and looks painted, so it is the relief that makes it metal.
 */
object Coin {
    /** Metres: from the middle to the edge, and from the table to the top of the rim. */
    const val R = 0.017f
    const val HIGH = 0.0028f

    fun make(): Entity {
        val gold = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(Color4(0.98f, 0.72f, 0.34f, 1f)); setMetallic(1f); setRoughness(0.16f) }
        // From the middle out over the face, and at the last down the side to the table.
        return sheetEntity("coin", gold, 72, 181) { i, j ->
            val r = (i / 0.94f).coerceAtMost(1f); val a = (2 * PI).toFloat() * j
            val x = -sin(a) * r; val z = cos(a) * r
            val y = if (i <= 0.94f) top(x, -z, r, a) else HIGH * 0.8f * (1f - (i - 0.94f) / 0.06f)
            Vector3(x * R, y, z * R)
        }.also { it.components.set(EnvironmentLightingSettingsComponent(1.7f)) }
    }

    private fun top(u: Float, v: Float, r: Float, a: Float): Float {
        val rim = smooth((r - 0.87f) / 0.05f) - 0.25f * smooth((r - 0.96f) / 0.04f)
        val bead = (1f - abs(r - 0.79f) / 0.045f).coerceAtLeast(0f) * (0.5f + 0.5f * cos(36 * a))
        val mask = smooth(inside(abs(u), v) / 0.10f)
        val eye = 1f - smooth((sqrt(sq((abs(u) - 0.19f + (v - 0.06f) * -0.5f) / 0.10f) + sq((v - 0.06f) / 0.045f)) - 0.7f) / 0.6f)
        val nose = 1f - smooth((sqrt(sq(u) + sq(v + 0.44f)) - 0.03f) / 0.05f)
        // A field a little hollow, as a struck coin has.
        return 0.0017f + 0.0003f * r * r + 0.0009f * rim + 0.0005f * bead + 0.0007f * mask * (1f - 0.8f * eye) + 0.0003f * nose
    }

    private fun sq(x: Float) = x * x

    /** Half of the mask's outline, ear to chin; the other half is its mirror. */
    private val HALF = floatArrayOf(0f, 0.28f, 0.15f, 0.33f, 0.42f, 0.64f, 0.46f, 0.08f, 0.25f, -0.26f, 0f, -0.60f)

    /** How far inside the outline the point is; negative outside. */
    private fun inside(x: Float, y: Float): Float {
        var d = 9f; var odd = false
        for (k in 0 until HALF.size / 2 - 1) {
            val ax = HALF[k * 2]; val ay = HALF[k * 2 + 1]; val bx = HALF[k * 2 + 2]; val by = HALF[k * 2 + 3]
            val t = (((x - ax) * (bx - ax) + (y - ay) * (by - ay)) / (sq(bx - ax) + sq(by - ay))).coerceIn(0f, 1f)
            d = minOf(d, sqrt(sq(x - ax - (bx - ax) * t) + sq(y - ay - (by - ay) * t)))
            if ((ay > y) != (by > y) && x < ax + (y - ay) / (by - ay) * (bx - ax)) odd = !odd
        }
        return if (odd) d else -d
    }
}
