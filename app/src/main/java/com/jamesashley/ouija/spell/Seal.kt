package com.jamesashley.ouija.spell

import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynQuads
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.sheetEntity
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The seal that ends every lesson: a red wax seal over the middle of the table, the same each time, that the player
 * presses and holds. Nothing goes on until they have: every step down is one they took themselves.
 */
class Seal(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private val root = Entity().place(PARKED).also { table.root.addChild(it) }
    private val wax: Entity
    private val light: Params? = Shaders.params("Soft") { set("Color", Color4(1f, 0.10f, 0.04f, 1f)); set("Gain", 0f) }
    private val arc = DynQuads(SEG * 2, Vector3(0f, 0f, 0f), Vector3(0.1f, 0.1f, 0.1f), "seal-ring")
    private var up = 0f
    private var out = false
    private var held = 0f
    private var done = false
    private var poke = 0f
    private var clock = 0f
    private var deep = 0f
    /** A hand is on it. */
    var working = false
        private set

    init {
        val m: Material = Shaders.params("Blood") { set("Color", Color4(0.30f, 0.010f, 0.012f, 1f)); set("Rough", 0.34f) }?.material
            ?: PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(Color4(0.45f, 0.02f, 0.03f, 1f)); setRoughness(0.3f); setMetallic(0f); setCullingMode(MaterialCullingMode.NONE) }
        wax = sheetEntity("seal-wax", m, 44, 121) { i, j ->
            val a = TAU * j; val s = i * 1.0f
            // Poured and pressed: the rim squeezed out unevenly, a flat face, and the star the die left in it.
            val edge = R * (1f + 0.060f * sin(3 * a + 0.6f) + 0.035f * sin(5 * a + 2f) + 0.018f * sin(11 * a))
            val r = edge * s; val x = cos(a) * r; val z = sin(a) * r
            val lip = exp(-((s - 0.84f) / 0.085f).let { it * it }) * 0.0042f
            var cut = exp(-((r - FACE) / 0.0011f).let { it * it }) * 0.0013f
            if (r < FACE) for (k in 0 until 5) {
                val p = star(k); val q = star(k + 1); val dx = q.x - p.x; val dz = q.y - p.y
                val t = (((x - p.x) * dx + (z - p.y) * dz) / (dx * dx + dz * dz)).coerceIn(0f, 1f)
                cut = maxOf(cut, exp(-(hypot(x - p.x - dx * t, z - p.y - dz * t) / 0.0011f).let { it * it }) * 0.0015f)
            }
            val fall = if (s > 0.9f) ((s - 0.9f) / 0.1f).let { it * it } * 0.0062f else 0f
            Vector3(x, 0.0055f + lip - cut - fall, z)
        }.also { root.addChild(it.place(Vector3(0f, 0f, 0f))) }
        light?.let { l -> root.addChild(meshEntity("seal-light", l.material) {
            val w = 0.12f
            quadUv(Vector3(-w, -0.004f, w), Vector3(w, -0.004f, w), Vector3(w, -0.004f, -w), Vector3(-w, -0.004f, -w), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }) }
        root.addChild(ModelEntity(arc.mesh, glow(Color4(1f, 1f, 1f, 1f), 0.95f)).place(Vector3(0f, 0f, 0f)))
        pickable(root, Vector3(0.13f, 0.05f, 0.13f))
    }

    private fun star(k: Int): Vector2 { val a = TAU * k * 2 / 5; return Vector2(sin(a) * FACE, -cos(a) * FACE) }

    /** Shows the seal and waits. True once it has been held down long enough. */
    fun pressed(dt: Float): Boolean {
        if (done) { done = false; return true }
        if (!out) { out = true; up = 0f; held = 0f; poke = 0f }
        if (up < 1f) return false
        poke = (poke - dt).coerceAtLeast(0f)
        val on = poke > 0f || hand()
        if (on && !working) around.play("seal", table.world(AT), 0.9f)
        working = on
        held = (held + if (on) dt else -dt * 1.5f).coerceIn(0f, HOLD)
        if (held < HOLD) return false
        out = false; working = false
        return true
    }

    /** A palm or any two fingertips on the wax. */
    private fun hand(): Boolean = (0..1).any { k ->
        fun over(j: Int, wide: Float, low: Float, high: Float): Boolean {
            val p = ctx.jointPos[k * Joint.N + j]?.let { table.local(it) } ?: return false
            return hypot(p.x - AT.x, p.z - AT.z) < wide && p.y - AT.y in low..high
        }
        over(Joint.PALM, 0.075f, -0.05f, 0.060f) || (0..3).count { over(Joint.tip(it), 0.058f, -0.05f, 0.030f) } >= 1
    }

    fun pinch(e: Entity): Boolean = (e == root && out).also { if (it) poke = HOLD + 0.3f }
    fun autoplay() { table.fakeHandAt(Vector3(AT.x, AT.y + 0.012f, AT.z)) }
    fun clear() { out = false; up = 0f; held = 0f; done = false; working = false; root.move(PARKED) }

    fun update(dt: Float) {
        clock += dt
        if (!out && up <= 0f) return
        up = (up + if (out) dt / 0.7f else -dt / 0.8f).coerceIn(0f, 1f)
        if (up <= 0f) { root.move(PARKED); held = 0f; return }
        val k = held / HOLD
        deep += ((if (working) 1f else 0f) - deep) * (dt * 12f).coerceAtMost(1f)
        // It hangs over whatever the lesson left on the table, tilted to the player like a thing held out.
        root.move(Vector3(AT.x, AT.y - 0.004f * deep + 0.0015f * sin(clock * 1.9f) * (1f - deep), AT.z), Quat(X_AXIS, 0.30f), smooth(up).coerceAtLeast(0.001f))
        light?.set("Gain", up * (0.35f + 0.10f * sin(clock * 2.6f) + 0.5f * k + if (out) 0f else 0.4f * up))
        arc.begin()
        for (i in 0 until SEG) {
            val lit = i < SEG * k
            fun p(n: Int, r: Float): Vector3 { val a = TAU * n / SEG; return Vector3(sin(a) * r, 0.004f, -cos(a) * r) }
            if (lit) arc.color(1f, 0.22f, 0.08f, 1f) else arc.color(0.45f, 0.05f, 0.04f, 0.35f)
            val w = if (lit) 0.0024f else 0.0010f
            arc.quad(p(i, RING - w), p(i + 1, RING - w), p(i + 1, RING + w), p(i, RING + w))
        }
        arc.end()
    }

    private companion object {
        val AT = Vector3(0f, 0.062f, 0.06f)
        const val R = 0.044f
        const val FACE = 0.028f
        const val RING = 0.058f
        const val SEG = 72
        const val HOLD = 1.5f
    }
}
