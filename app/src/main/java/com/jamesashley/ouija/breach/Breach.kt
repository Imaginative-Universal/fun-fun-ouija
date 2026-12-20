package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.MeshBuilder
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * A hole punched through a real surface. [root] stands at the hole's centre with +z out of the surface into the room;
 * [world] holds what is seen through it (put things at negative z). A PICO portal does the cutting: [world] is a
 * PortalWorld, seen only through the ragged [mouth].
 */
class Breach(parent: Entity, at: Vector3, facing: Quat, private val radius: Float, seed: Int, private val edge: FloatArray = jag(seed)) {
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
        rim = ModelEntity(
            MeshBuilder().apply {
                for (i in edge.indices) quad(point(i, 0f), point(i + 1, 0f), point(i + 1, -0.12f) * 1.03f, point(i, -0.12f) * 1.03f)
            }.build("breach-rim"),
            UnlitMaterial.create().apply { setBaseColor(Color4(0.10f, 0.07f, 0.06f, 1f)); setCullingMode(MaterialCullingMode.NONE) },
        )
        world.addChild(rim.place(Vector3(0f, 0f, 0f)))
        Log.i(Kit.TAG, "breach: made, radius $radius")
    }

    private operator fun Vector3.times(k: Float) = Vector3(x * k, y * k, z)

    private fun point(i: Int, z: Float): Vector3 {
        val n = edge.size
        val a = (2 * PI * (i % n) / n).toFloat()
        val r = radius * edge[i % n]
        return Vector3(cos(a) * r, sin(a) * r, z)
    }

    fun open() { target = 1f }
    fun close() { target = 0f }

    fun update(dt: Float) {
        if (open == target) return
        open += (target - open).coerceIn(-dt / 0.9f, dt / 0.45f)
        val k = smooth(open).coerceAtLeast(0.001f)
        mouth.components[TransformComponent::class.java]?.setScaleVector(Vector3(k, k, 1f))
    }

    companion object {
        /** Outlines, as 44 or more distances from the centre, each multiplied by the radius. */
        fun round() = FloatArray(64) { 1f }
        fun rect(w: Float, h: Float) = FloatArray(64) { i ->
            val a = (2 * PI * i / 64).toFloat()
            minOf(w / kotlin.math.abs(cos(a)).coerceAtLeast(1e-4f), h / kotlin.math.abs(sin(a)).coerceAtLeast(1e-4f))
        }
        private fun jag(seed: Int): FloatArray {
            val r = Random(seed)
            return FloatArray(44) { i -> 0.80f + 0.12f * sin(i * 0.9f + seed) + r.nextFloat() * 0.16f }
        }
    }
}
