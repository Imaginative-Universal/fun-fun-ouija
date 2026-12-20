package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3

/**
 * A soft contact shadow on a desk under something held over it: cards and letters are panels and cast no shadow of
 * their own, so one is drawn (the Shade graph: dark in the middle, fading to a round edge). No UI sort order: it is
 * drawn with the scene's transparent things, over the opaque desk it lies on. Darker and tighter the
 * nearer the thing is to the surface. Nothing is drawn if the graph fails to load.
 */
class Shade(private val root: Entity) {
    private var e: Entity? = null
    private var p: Params? = null
    private var shown = false

    fun build() {
        val params = Shaders.params("Shade") { set("Gain", 0f) } ?: return
        p = params
        e = ModelEntity(mesh, params.material).place(PARKED).also {
            root.addChild(it)
        }
    }

    /**
     * Shows it on the surface at height [surface] under [over], for a thing [w] by [d] m (in the root's x and z), turned
     * by [yaw] about the vertical; [dark] its darkness when touching (0..1).
     */
    fun show(over: Vector3, surface: Float, w: Float, d: Float, yaw: Float = 0f, dark: Float = 0.8f) {
        val e = e ?: return
        val h = (over.y - surface).coerceAtLeast(0f)
        val k = (1f - h / LIFT).coerceIn(0f, 1f)
        if (k <= 0f) { hide(); return }
        val grow = 1.15f + 0.6f * (1f - k)
        e.move(Vector3(over.x, surface + 0.006f, over.z), Quat(UP, yaw))
        e.components[TransformComponent::class.java]?.setScaleVector(Vector3(w * grow, 1f, d * grow))
        p?.set("Gain", dark * k * k, 0.01f)
        shown = true
    }

    fun hide() {
        if (!shown) return
        shown = false
        e?.move(PARKED); p?.set("Gain", 0f)
    }

    private companion object {
        /** Above this height (m) over the surface no shadow shows. */
        const val LIFT = 0.35f
        val mesh: MeshResource by lazy {
            MeshBuilder().apply {
                val h = 0.5f
                quadUv(Vector3(-h, 0f, -h), Vector3(h, 0f, -h), Vector3(h, 0f, h), Vector3(-h, 0f, h),
                    Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
            }.build("shade")
        }
    }
}
