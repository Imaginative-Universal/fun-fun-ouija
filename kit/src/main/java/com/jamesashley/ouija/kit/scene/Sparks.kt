package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * A burst of sparks where something lands: [COUNT] small glowing beads fly out, fall a little and fade. One pool,
 * reused; a new burst takes over the beads of the oldest.
 */
class Sparks(private val root: Entity) {
    private class Spark(val e: Entity, val mat: UnlitMaterial) {
        var pos = Vector3(0f, 0f, 0f); var vel = Vector3(0f, 0f, 0f); var life = 0f
    }
    private val sparks = ArrayList<Spark>()
    private val rnd = Random(5)
    private var next = 0
    /** A soft flash of light where each burst starts (the Halo graph), swelling and fading; none if it fails to load. */
    private class Flash(val e: Entity, val p: Params) { var life = 0f; var at = PARKED }
    private val flashes = ArrayList<Flash>()
    private var nextFlash = 0

    fun build() {
        repeat(COUNT) {
            val m = glow(Color4(1f, 1f, 1f, 1f), 0f)
            val e = ModelEntity(MeshResource.createSphere(0.006f), m).place(PARKED)
            e.components.set(SortAsUIElementComponent(-300f))
            root.addChild(e)
            sparks += Spark(e, m)
        }
        val ball = MeshResource.createSphere(0.05f)
        repeat(FLASHES) {
            val p = Shaders.params("Halo") { set("Inner", 0f); set("Gain", 0f) } ?: return
            val e = ModelEntity(ball, p.material).place(PARKED)
            e.components.set(SortAsUIElementComponent(-301f))
            root.addChild(e)
            flashes += Flash(e, p)
        }
    }

    fun burst(at: Vector3, color: Color4, n: Int = 16) {
        repeat(n) {
            val s = sparks[next]; next = (next + 1) % sparks.size
            val a = rnd.nextFloat() * 6.283f; val up = 0.3f + rnd.nextFloat() * 0.8f; val sp = 0.25f + rnd.nextFloat() * 0.45f
            s.pos = at; s.vel = Vector3(cos(a) * sp, up * sp * 1.6f, sin(a) * sp); s.life = 1f
            s.mat.setBaseColor(color)
        }
        flashes.getOrNull(nextFlash)?.let { fl ->
            nextFlash = (nextFlash + 1) % flashes.size
            fl.life = 1f; fl.at = at; fl.p.set("Color", color); fl.e.move(at, null, 0.6f)
        }
    }

    fun update(dt: Float) {
        for (fl in flashes) {
            if (fl.life <= 0f) continue
            fl.life -= dt / FLASH_S
            if (fl.life <= 0f) { fl.e.move(PARKED); fl.p.set("Gain", 0f); continue }
            fl.e.move(fl.at, null, 0.6f + 1.4f * (1f - fl.life))
            fl.p.set("Gain", 1.2f * fl.life * fl.life, 0.01f)
        }
        for (s in sparks) {
            if (s.life <= 0f) continue
            s.life -= dt / LIFE_S
            if (s.life <= 0f) { s.e.move(PARKED); s.mat.setOpacity(0f); continue }
            s.vel = Vector3(s.vel.x * (1 - dt * 2.5f), s.vel.y - 1.2f * dt, s.vel.z * (1 - dt * 2.5f))
            s.pos = s.pos + s.vel * dt
            s.e.move(s.pos, null, 0.4f + s.life)
            s.mat.setOpacity(s.life)
        }
    }

    private companion object {
        const val COUNT = 48
        const val LIFE_S = 0.9f
        const val FLASHES = 4
        const val FLASH_S = 0.4f
    }
}
