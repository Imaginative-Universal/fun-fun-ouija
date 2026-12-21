package com.jamesashley.ouija.guide

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Her mouth (tools/models/jaw.py): teeth along the snout, and a jaw that swings down out of the hood as she comes nearer,
 * with spit strung between them. It is the one part of her that is a little lit: in the dark there are her eyes, and this.
 * [her]: the entity she stands in.
 */
class Jaw(private val ctx: SceneContext, private val her: Entity) {
    /** The upper teeth breathe with the head they are in. */
    private val above: Params? = Shaders.params("Herself") { set("Gain", 0f); set("Move", 1f) }
    private val below: Params? = Shaders.params("Herself") { set("Gain", 0f); set("Move", 0f) }
    private var lower: Entity? = null
    private val spit = Ribbons((UP.size + HANG.size) * (SEGS - 1), Vector3(0f, 1.2f, 0f), Vector3(4f, 3f, 4f), "herself-spit")
    private val pts = FloatArray(SEGS * 3)
    private var open = 0f
    private var clock = 0f
    private var blank = true
    private var told = false

    suspend fun load() {
        if (above == null || below == null) return
        val model = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/jaw.glb") } }
            .onFailure { Log.w(Kit.TAG, "herself: no jaw", it) }.getOrNull() ?: return
        withContext(Dispatchers.IO) { runCatching { TextureResource.load("props/jaw.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
            .onSuccess { t -> above.material.setParameter("Tex", t); below.material.setParameter("Tex", t) }.onFailure { Log.w(Kit.TAG, "herself: no picture of the jaw", it) }
        val found = ArrayList<String>()
        fun walk(e: Entity, name: String) {
            val n = e.getName().takeIf { it == "upper" || it == "lower" } ?: name
            e.components[ModelComponent::class.java]?.let { m ->
                val part = ModelEntity(m.mesh.also { it.toGlobal() }, (if (n == "lower") below else above).material).place(Vector3(0f, 0f, 0f))
                her.addChild(part); found += n
                if (n == "lower") lower = part
            }
            e.getChildren().forEach { walk(it, n) }
        }
        walk(model, "")
        Shaders.params("Flow") { set("Speed", 0.05f); set("Scale", 3f); set("Warp", 0.05f); set("Core", 0.5f); set("Gain", 1.2f) }?.material?.let { m ->
            ctx.root.addChild(ModelEntity(spit.mesh, m).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-2.5f)) })
        }
        Log.i(Kit.TAG, "herself: jaw of $found")
    }

    fun shut() { open = 0f; told = false; above?.set("Gain", 0f); below?.set("Gain", 0f); if (!blank) { spit.begin(); spit.end(); blank = true } }

    /** [want]: how wide, 0..1; [loud]: of her voice, which works the jaw; she stands at [at], turned by [yaw]. */
    fun update(dt: Float, want: Float, loud: Float, at: Vector3, yaw: Float) {
        val e = lower ?: return
        clock += dt
        open += (want - open) * (dt * 1.1f).coerceAtMost(1f)
        if (!told && open > 0.9f) { told = true; Log.i(Kit.TAG, "herself: her mouth is open") }
        val k = (open * (0.86f + 0.05f * sin(clock * 1.3f)) + 0.20f * loud * (0.3f + 0.7f * open)).coerceIn(0f, 1.1f)
        val tilt = (24f + 36f * k) * PI.toFloat() / 180f
        val hinge = Vector3(MID, 1.612f - 0.072f * k, 0.375f + 0.055f * k); val s = 1f + 0.12f * k
        e.move(hinge, Quat(X_AXIS, tilt), s)
        val lit = 0.02f + 0.38f * smooth(open)
        above?.set("Gain", lit); below?.set("Gain", lit)
        fun world(p: Vector3) = Vector3(at.x + p.x * cos(yaw) + p.z * sin(yaw), at.y + p.y, at.z - p.x * sin(yaw) + p.z * cos(yaw))
        fun jaw(p: Vector3) = Vector3(hinge.x + p.x * s, hinge.y + (p.y * cos(tilt) - p.z * sin(tilt)) * s, hinge.z + (p.y * sin(tilt) + p.z * cos(tilt)) * s)
        spit.eye(ctx.eye); spit.begin()
        val wet = smooth((open - 0.15f) / 0.5f)
        blank = wet <= 0f
        if (wet > 0f) {
            // Between the teeth: it is drawn out, thins, and lets go; and then there is another.
            for (i in UP.indices) {
                val f = (clock / (4.5f + 0.9f * i) + i * 0.37f) % 1f
                val a = world(UP[i]); val b = world(jaw(LOW[i]))
                val gone = smooth((f - 0.80f) / 0.08f)
                val sag = 0.012f + 0.030f * f
                for (j in 0 until SEGS) {
                    // Let go, what hangs from above is drawn up again.
                    val u = j / (SEGS - 1f) * (1f - 0.75f * gone)
                    put(j, a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u - sag * 4f * u * (1f - u), a.z + (b.z - a.z) * u)
                }
                spit.color(0.42f, 0.41f, 0.36f, 0.75f * wet * smooth(f / 0.12f) * (1f - smooth((f - 0.88f) / 0.1f)))
                spit.ribbon(pts, SEGS, 0.0075f - 0.0035f * f, i * 0.31f, taper = STRING)
            }
            // From the jaw: a thread that lengthens under its own drop, and falls.
            for (i in HANG.indices) {
                val f = (clock / (3.1f + 0.8f * i) + i * 0.43f) % 1f
                val top = world(jaw(HANG[i]))
                val long = 0.02f + 0.17f * smooth(f / 0.75f); val fall = ((f - 0.75f) / 0.25f).coerceAtLeast(0f) * (3.1f + 0.8f * i) * 0.25f
                val drop = 4.9f * fall * fall
                for (j in 0 until SEGS) { val u = j / (SEGS - 1f); put(j, top.x + 0.004f * sin(clock * 1.1f + u * 2f + i) * u, top.y - drop - long * u, top.z) }
                spit.color(0.42f, 0.41f, 0.36f, 0.8f * wet * smooth(f / 0.1f) * (1f - smooth((f - 0.92f) / 0.08f)))
                spit.ribbon(pts, SEGS, 0.010f, 0.5f + i * 0.23f, taper = DROP)
            }
        }
        spit.end()
    }

    private fun put(j: Int, x: Float, y: Float, z: Float) { pts[j * 3] = x; pts[j * 3 + 1] = y; pts[j * 3 + 2] = z }

    private companion object {
        const val SEGS = 12
        /** The middle of her snout, which is not quite the middle of her. */
        const val MID = -0.011f
        /** Points of teeth above, in her frame, and the ones below that they are strung to, in the jaw's. */
        val UP = listOf(Vector3(-0.050f, 1.612f, 0.462f), Vector3(-0.036f, 1.570f, 0.492f), Vector3(-0.020f, 1.545f, 0.503f), Vector3(-0.002f, 1.545f, 0.503f), Vector3(0.014f, 1.570f, 0.492f), Vector3(0.028f, 1.612f, 0.462f))
        val LOW = listOf(Vector3(-0.052f, 0.030f, 0.060f), Vector3(-0.036f, 0.034f, 0.105f), Vector3(-0.012f, 0.045f, 0.138f), Vector3(0.014f, 0.045f, 0.138f), Vector3(0.036f, 0.034f, 0.105f), Vector3(0.052f, 0.030f, 0.060f))
        val HANG = listOf(Vector3(0.004f, -0.004f, 0.156f), Vector3(-0.034f, -0.006f, 0.122f), Vector3(0.040f, -0.006f, 0.108f))
        /** Thick where it clings, thin between. */
        val STRING = Ribbons.Along { k -> 0.35f + 0.65f * (2f * k - 1f) * (2f * k - 1f) }
        /** A thread with a drop at its end. */
        val DROP = Ribbons.Along { k -> if (k < 0.8f) 0.30f else 0.30f + 0.70f * sin((k - 0.8f) / 0.2f * 2.6f) }
    }
}
