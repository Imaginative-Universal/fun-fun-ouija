package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.PortalComponent
import com.pico.spatial.core.ecs.PortalWorldComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.PortalMaterial
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin

/**
 * A hole into another place (fun-fun-ouiji's route: a PICO portal does the cutting). [root] stands at the hole's centre
 * with +z toward the player; children of [world] are seen only through the hole, so put them at negative z. [radius]
 * opens and shuts it. The outline is a circle, or [edge]: distances from the centre (1 = the radius) round it.
 * Make it while loading: one made in play cost about 300 ms. Where the world is empty the hole is black.
 */
class Portal(parent: Entity, name: String, edge: FloatArray = FloatArray(72) { 1f }) {
    val root: Entity = Entity().also { parent.addChild(it.place(PARKED)) }
    val world: Entity = Entity().also {
        it.components.set(TransformComponent(Vector3(0f, 0f, 0f), Quat.identity(), Vector3(1f, 1f, 1f)))
        it.components.set(PortalWorldComponent())
        root.addChild(it)
    }
    private val mouth = Entity().also { e ->
        val m = MeshBuilder()
        val o = Vector3(0f, 0f, 0f)
        fun p(i: Int): Vector3 { val k = i % edge.size; val a = TAU * k / edge.size; return Vector3(cos(a) * edge[k], sin(a) * edge[k], 0f) }
        for (i in edge.indices) m.quad(o, p(i), p(i + 1), o)
        e.components.set(ModelComponent(m.build("$name-mouth"), PortalMaterial()))
        e.components.set(PortalComponent(world, true, false, true, true))
        e.place(Vector3(0f, 0f, 0f), scale = 0.001f)
        root.addChild(e)
    }
    var radius = 0f
        set(v) {
            field = v
            val k = v.coerceAtLeast(0.001f)
            mouth.components[TransformComponent::class.java]?.setScaleVector(Vector3(k, k, 1f))
        }

    fun at(p: Vector3, q: Quat) = root.move(p, q)
    fun park() { radius = 0f; root.move(PARKED) }
}
