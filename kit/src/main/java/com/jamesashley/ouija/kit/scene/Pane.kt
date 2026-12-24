package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/**
 * A pane that was broken and put together again. The outline ([edge]: convex, anticlockwise, x and y by turns) is split
 * by long straight cracks into [count] pieces, the largest first, as glass goes; each is put back a little crooked.
 */
class Pane(edge: FloatArray, count: Int, seed: Int) {
    /** [x], [y]: its corners in the pane; [tx], [ty]: how far it leans, metres of depth to a metre across. */
    class Piece(val x: FloatArray, val y: FloatArray, r: Random) {
        val n = x.size
        val area: Float; val cx: Float; val cy: Float
        val tx = (r.nextFloat() - 0.5f) * LEAN; val ty = (r.nextFloat() - 0.5f) * LEAN
        /** What is left of it inside its seam, about its middle. */
        val keep: Float

        init {
            var a = 0f; var sx = 0f; var sy = 0f
            for (i in 0 until n) { val j = (i + 1) % n; val c = x[i] * y[j] - x[j] * y[i]; a += c / 2; sx += (x[i] + x[j]) * c; sy += (y[i] + y[j]) * c }
            area = a; cx = sx / (6 * a); cy = sy / (6 * a)
            var near = 9f
            for (i in 0 until n) { val j = (i + 1) % n; val l = hypot(x[j] - x[i], y[j] - y[i]); if (l > 0.004f) near = minOf(near, abs((x[j] - x[i]) * (cy - y[i]) - (y[j] - y[i]) * (cx - x[i])) / l) }
            keep = (1f - SEAM / max(0.004f, near)).coerceIn(0.6f, 0.99f)
        }

        fun has(px: Float, py: Float): Boolean {
            for (i in 0 until n) { val j = (i + 1) % n; if ((x[j] - x[i]) * (py - y[i]) - (y[j] - y[i]) * (px - x[i]) < 0f) return false }
            return true
        }
        private fun at(i: Int, k: Float, z: Float): Vector3 { val dx = (x[i % n] - cx) * k; val dy = (y[i % n] - cy) * k; return Vector3(cx + dx, cy + dy, z + tx * dx + ty * dy) }
        /** The glass itself: a flat face, and a ground edge that catches the light. */
        fun glass() = MeshBuilder().also { m ->
            val q = keep * (2f * keep - 1f).coerceAtLeast(0.7f)
            for (i in 1 until n - 1) m.quad(at(0, q, FRONT), at(i, q, FRONT), at(i + 1, q, FRONT), at(0, q, FRONT))
            for (i in 0 until n) m.quad(at(i, keep, FRONT - 0.004f), at(i + 1, keep, FRONT - 0.004f), at(i + 1, q, FRONT), at(i, q, FRONT))
        }
        /** What holds it: a dark line all round. */
        fun seam(m: MeshBuilder) { for (i in 0 until n) m.quad(at(i, 1f, 0.007f), at(i + 1, 1f, 0.007f), at(i + 1, keep * 0.985f, 0.007f), at(i, keep * 0.985f, 0.007f)) }
    }

    val pieces: List<Piece>

    init {
        val r = Random(seed)
        val all = arrayListOf(Piece(FloatArray(edge.size / 2) { edge[it * 2] }, FloatArray(edge.size / 2) { edge[it * 2 + 1] }, r))
        while (all.size < count) {
            val p = all.maxBy { it.area }; all.remove(p)
            // Across its longer way, more or less, and not through the very middle.
            var xx = 0f; var yy = 0f; var xy = 0f
            for (i in 0 until p.n) { val dx = p.x[i] - p.cx; val dy = p.y[i] - p.cy; xx += dx * dx; yy += dy * dy; xy += dx * dy }
            val along = 0.5f * atan2(2 * xy, xx - yy); val a = along + TAU / 4 + (r.nextFloat() - 0.5f) * 1.5f
            val span = kotlin.math.sqrt(p.area); val ox = p.cx + (r.nextFloat() - 0.5f) * 0.32f * span; val oy = p.cy + (r.nextFloat() - 0.5f) * 0.32f * span
            all += half(p, ox, oy, cos(a), sin(a), 1f, r); all += half(p, ox, oy, cos(a), sin(a), -1f, r)
        }
        pieces = all
    }

    private fun half(p: Piece, ox: Float, oy: Float, dx: Float, dy: Float, side: Float, r: Random): Piece {
        val x = ArrayList<Float>(); val y = ArrayList<Float>()
        fun d(i: Int) = (dx * (p.y[i] - oy) - dy * (p.x[i] - ox)) * side
        for (i in 0 until p.n) {
            val j = (i + 1) % p.n; val a = d(i); val b = d(j)
            if (a >= 0f) { x += p.x[i]; y += p.y[i] }
            if ((a >= 0f) != (b >= 0f)) { val k = a / (a - b); x += p.x[i] + (p.x[j] - p.x[i]) * k; y += p.y[i] + (p.y[j] - p.y[i]) * k }
        }
        return Piece(x.toFloatArray(), y.toFloatArray(), r)
    }

    private companion object {
        const val LEAN = 0.11f
        const val SEAM = 0.0028f
        const val FRONT = 0.022f
    }
}

/** Silvered glass: it shows the room the player is in, as the headset knows it. */
fun silver(): PhysicallyBasedMaterial = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
    setBaseColor(Color4(0.93f, 0.96f, 0.98f, 1f)); setMetallic(1f); setRoughness(0.03f); setCullingMode(MaterialCullingMode.NONE)
}

/** The player's own room, for the far side of a mirror: put it in the world behind the glass, and what stands there before it. [k]: how light it is. */
fun roomBehind(name: String, k: Float, z: Float = -3.2f): Entity = meshEntity(name, silver()) {
    quad(Vector3(-7f, -5f, z), Vector3(7f, -5f, z), Vector3(7f, 5f, z), Vector3(-7f, 5f, z))
}.also { it.components.set(EnvironmentLightingSettingsComponent(k)) }
