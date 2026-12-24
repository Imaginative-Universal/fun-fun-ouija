package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.MeshBuilder
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.sheetEntity
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * A hole punched through a real surface. [root] stands at the hole's centre with +z out of the surface into the room;
 * [world] holds what is seen through it (put things at negative z). A PICO portal does the cutting: [world] is a
 * PortalWorld, seen only through the ragged [mouth].
 */
class Breach(parent: Entity, at: Vector3, facing: Quat, private val radius: Float, seed: Int, private val edge: FloatArray = jag(seed), plaster: Material? = null) {
    val root: Entity = Entity().also { parent.addChild(it.place(at, facing)) }
    val world: Entity = Entity().also {
        it.components.set(TransformComponent(Vector3(0f, 0f, 0f), Quat.identity(), Vector3(1f, 1f, 1f)))
        it.components.set(PortalWorldComponent())
        root.addChild(it)
    }
    private val mouth: Entity
    private val rim: Entity
    var open = 0f
        private set
    private var target = 0f

    init {
        mouth = Entity().also { e ->
            val m = MeshBuilder()
            for (i in edge.indices) {
                val a = point(i, 0f); val b = point(i + 1, 0f)
                m.quad(Vector3(0f, 0f, 0f), a, b, Vector3(0f, 0f, 0f))
            }
            e.components.set(ModelComponent(m.build("breach-mouth"), PortalMaterial()))
            e.components.set(PortalComponent(world, true, false, true, true))
            e.place(Vector3(0f, 0f, 0.004f), scale = 0.001f)
            root.addChild(e)
        }
        // The broken thickness of the wall, inside the hole.
        rim = if (plaster != null) sheetEntity("breach-rim", plaster, 6, edge.size + 1) { i, j ->
            val k = (j * edge.size).roundToInt()
            // It crumbles: each layer is broken a little differently.
            point(k, -0.10f * i) * (1f + 0.05f * i + 0.018f * sin(k * 2.3f + i * 17f) * sin(i * PI.toFloat()))
        } else ModelEntity(
            MeshBuilder().apply {
                for (i in edge.indices) quad(point(i, 0f), point(i + 1, 0f), point(i + 1, -0.12f) * 1.03f, point(i, -0.12f) * 1.03f)
            }.build("breach-rim"),
            UnlitMaterial.create().apply { setBaseColor(Color4(0.10f, 0.07f, 0.06f, 1f)); setCullingMode(MaterialCullingMode.NONE) },
        )
        world.addChild(rim.place(Vector3(0f, 0f, 0f)))
        Log.i(Kit.TAG, "breach: made, radius $radius")
    }

    private operator fun Vector3.times(k: Float) = Vector3(x * k, y * k, z)

    /** A band on the wall round the hole, [out] of its radius wide, that opens with it: u round, v outward. */
    fun fringe(m: Material, out: Float) {
        val n = edge.size
        fringe = sheetEntity("breach-fringe", m, 2, n + 1) { i, j -> point(n - (j * n).roundToInt(), 0f) * (0.985f + out * i) }.also {
            it.components.set(SortAsUIElementComponent(-38f)); root.addChild(it.place(Vector3(0f, 0f, 0.002f), scale = 0.001f))
        }
    }
    private var fringe: Entity? = null

    private fun point(i: Int, z: Float): Vector3 {
        val n = edge.size
        val a = (2 * PI * (i % n) / n).toFloat()
        val r = radius * edge[i % n]
        return Vector3(cos(a) * r, sin(a) * r, z)
    }

    fun open() { target = 1f }
    fun close() { target = 0f }
    /** Gone at once, for one that has the same behind it as in it: closing, its edge would be seen. */
    fun vanish() { target = 0f; if (open > 0f) { open = 0.0001f; update(1f) } }

    fun update(dt: Float) {
        if (open == target) return
        open += (target - open).coerceIn(-dt / 0.9f, dt / 0.45f)
        val k = smooth(open).coerceAtLeast(0.001f)
        mouth.components[TransformComponent::class.java]?.setScaleVector(Vector3(k, k, 1f))
        fringe?.components?.get(TransformComponent::class.java)?.setScaleVector(Vector3(k, k, 1f))
    }

    companion object {
        /** Outlines, as 44 or more distances from the centre, each multiplied by the radius. */
        fun round() = FloatArray(64) { 1f }
        fun rect(w: Float, h: Float) = FloatArray(64) { i ->
            val a = (2 * PI * i / 64).toFloat()
            minOf(w / kotlin.math.abs(cos(a)).coerceAtLeast(1e-4f), h / kotlin.math.abs(sin(a)).coerceAtLeast(1e-4f))
        }
        /** A break as plaster makes it: long shallow bites with small ones in them. */
        fun broken(seed: Int): FloatArray {
            val r = Random(seed); val n = 176; val ph = FloatArray(6) { r.nextFloat() * 6.28f }
            return FloatArray(n) { i ->
                val a = (2 * PI * i / n).toFloat()
                0.86f + 0.07f * sin(2 * a + ph[0]) + 0.05f * sin(5 * a + ph[1]) + 0.035f * kotlin.math.abs(sin(5.5f * a + ph[2])) + 0.022f * sin(17 * a + ph[3]) + 0.014f * sin(41 * a + ph[4]) + (r.nextFloat() - 0.5f) * 0.022f
            }
        }
        private fun jag(seed: Int): FloatArray {
            val r = Random(seed)
            return FloatArray(44) { i -> 0.80f + 0.12f * sin(i * 0.9f + seed) + r.nextFloat() * 0.16f }
        }
    }
}
