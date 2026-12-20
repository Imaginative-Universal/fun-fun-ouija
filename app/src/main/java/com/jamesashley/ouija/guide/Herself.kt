package com.jamesashley.ouija.guide

import android.util.Log
import com.jamesashley.ouija.core.Apparition
import com.jamesashley.ouija.core.Approach
import com.jamesashley.ouija.core.Periphery
import com.jamesashley.ouija.core.SightRule
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What was wearing the paper girl: a model (tools/models/herself.py, its light baked in) that never takes a step
 * while it is looked at, and is nearer each time it is not; until the bill, when she hauls herself in by what she takes ([haul]). She breathes, her tails stir, and her eyes come slowly alight. [angle]: degrees of a point from the line of sight.
 */
class Herself(private val ctx: SceneContext, private val angle: (Vector3) -> Float) {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private val skin: Params? = Shaders.params("Herself") { set("Gain", 1f); set("Move", 1f) }
    private val plain = if (skin == null) UnlitMaterial.create().apply { setApplyToneMapping(false) } else null
    private val lights = List(2) { Shaders.params("Soft") { set("Color", Color4(1f, 0.05f, 0.02f, 1f)); set("Gain", 0f); set("Core", 0f) } }
    private var life: Apparition? = null
    private var heading = 0f
    /** Where the player sat when she came: she keeps to that, and does not sway with their head. */
    private var seat = Vector3(0f, 0f, 0f)
    private var first = 0f
    private var taken = 0
    private var stoop = 0f
    /** She bends to the player's face when near; over the board she stands up again, her hand on it. */
    var board = false
    private var refused = false
    private var gentle = false
    private var pull = -1f
    private var pullFrom = 0f
    private var turnFrom = 0f
    val here get() = life != null
    private var loaded = false
    /** Seconds since she was sent away; negative: she was not. */
    private var leaving = -1f

    suspend fun load() {
        if (loaded) return
        val model = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/herself.glb") } }
            .onFailure { Log.w(Kit.TAG, "herself: no model", it) }.getOrNull() ?: return
        withContext(Dispatchers.IO) { runCatching { TextureResource.load("props/herself.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
            .onSuccess { t -> skin?.material?.setParameter("Tex", t); plain?.setBaseColorTexture(t) }.onFailure { Log.w(Kit.TAG, "herself: no picture", it) }
        fun walk(e: Entity) { e.components[ModelComponent::class.java]?.let { e.components.set(ModelComponent(it.mesh, skin?.material ?: plain!!)) }; e.getChildren().forEach { walk(it) } }
        walk(model)
        root.addChild(model.place(Vector3(0f, 0f, 0f)))
        // In each socket a small hot point with a wider glow round it.
        for ((l, at) in lights.zip(EYES)) l?.let { root.addChild(meshEntity("herself-eye", it.material) {
            val w = 0.052f
            quadUv(Vector3(-w, -w, 0f), Vector3(w, -w, 0f), Vector3(w, w, 0f), Vector3(-w, w, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }.place(at)) }
        loaded = true
        Log.i(Kit.TAG, "herself: ready")
    }

    /** She stands [away] metres off, [aside] radians from the table's heading [yaw]. */
    fun come(yaw: Float, aside: Float, away: Float) {
        first = yaw; heading = yaw + aside; leaving = -1f; taken = 0; stoop = 0f; refused = false; pull = -1f; seat = ctx.eye
        life = Apparition("herself", SightRule.STALK, away).also { it.nearest = Approach.metres(0, false) }
    }

    /** One step nearer at once, whether looked at or not. */
    fun nearer() { pull = -1f; refused = true; life?.let { it.nearest = Apparition.NEAREST; it.distance = (it.distance * 0.6f).coerceAtLeast(Apparition.NEAREST) } }
    /** She has taken one thing more: as it runs out she is drawn in along it, looked at or not. */
    fun haul(gentle: Boolean) {
        val a = life ?: return
        taken++; this.gentle = gentle; pull = 0f; pullFrom = a.distance; turnFrom = heading
    }
    /** Where her mouth is, if she is there. */
    var mouth: Vector3? = null
        private set
    fun banish() { if (life != null) leaving = 0f }
    fun clear() { life = null; mouth = null; pull = -1f; root.move(PARKED) }

    fun update(dt: Float) {
        val a = life ?: return
        if (leaving >= 0f) { leaving += dt; if (leaving > 3f) { clear(); return } }
        if (pull >= 0f && leaving < 0f) {
            pull += dt
            // Slowly at first, then all of it; she arrives as the last thread lets go.
            val k = smooth((pull - 1.3f) / 2.1f)
            val to = minOf(Approach.metres(taken, gentle), pullFrom)
            a.distance = pullFrom + (to - pullFrom) * k
            heading = turnFrom + (first + Approach.aside(taken) - turnFrom) * k
            a.nearest = a.distance
            if (k >= 1f) { pull = -1f; Log.i(Kit.TAG, "herself: hauled in, %.2f m".format(a.distance)) }
        }
        // She goes after a player who has moved, but only unseen.
        if (angle(Vector3(seat.x - sin(heading) * a.distance, ctx.floor + 1.5f, seat.z - cos(heading) * a.distance)) > Periphery.BLIND) seat = ctx.eye
        val x = seat.x - sin(heading) * a.distance; val z = seat.z - cos(heading) * a.distance
        val was = a.steps
        if (leaving < 0f) a.update(dt, angle(Vector3(x, ctx.floor + 1.5f, z)))
        if (a.steps != was) Log.i(Kit.TAG, "herself: nearer, %.1f m".format(a.distance))
        // Sent away, she goes down through the floor without moving a limb.
        // And as she is hauled in she stoops, to end face to face with someone who is sitting down.
        val close = if (!board || refused) smooth((1.95f - a.distance) / 0.8f) else 0f
        stoop += ((ctx.eye.y - ctx.floor - 1.60f).coerceIn(-0.55f, 0f) * -close - stoop) * (dt * 2f).coerceAtMost(1f)
        val sink = stoop + if (leaving > 0f) leaving * leaving * 0.35f else 0f
        val b = 0.96f + 0.04f * sin(a.age * 5.1f)
        skin?.set("Gain", b); plain?.setBaseColor(Color4(b, b, b, 1f))
        // Dark at first; alight by the time she has been there half a minute, and brighter the nearer she is.
        val near = 1f - ((a.distance - Apparition.NEAREST) / 1.3f).coerceIn(0f, 1f)
        val glow = smooth((a.age - 4f) / 26f) * (0.75f + 0.25f * near) * (0.93f + 0.07f * sin(a.age * 2.3f)) * (1f - (leaving / 2f).coerceIn(0f, 1f))
        for (l in lights) { l?.set("Gain", 1.15f * glow); l?.set("Core", smooth((a.age - 12f) / 20f)) }
        val d = kotlin.math.hypot(ctx.eye.x - x, ctx.eye.z - z).coerceAtLeast(0.1f)
        mouth = Vector3(x + (ctx.eye.x - x) / d * 0.5f, ctx.floor + 1.62f - sink, z + (ctx.eye.z - z) / d * 0.5f)
        root.move(Vector3(x, ctx.floor - sink, z), yawQuat(atan2(ctx.eye.x - x, ctx.eye.z - z)))
    }

    private companion object {
        /** The hollows of her eyes, just in front of the bone. */
        val EYES = listOf(Vector3(-0.0646f, 1.735f, 0.470f), Vector3(0.0417f, 1.733f, 0.470f))
    }
}
