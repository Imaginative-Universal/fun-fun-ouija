package com.jamesashley.ouija.guide

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Apparition
import com.jamesashley.ouija.core.Approach
import com.jamesashley.ouija.core.Periphery
import com.jamesashley.ouija.core.SightRule
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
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
 * while it is looked at, and is nearer each time it is not; until the bill, when she hauls herself in by what she takes ([haul]).
 *
 * She is never properly seen. Testers were afraid of her until they had a good look: so the light goes down when she comes
 * ([room]), she stands in dark mist, a shape with tails and no face, and what there is to look at is her eyes. They flare
 * as she feeds. When all light goes ([loom]) they are still there, and nearer. [angle]: degrees of a point from the line of sight.
 */
class Herself(private val ctx: SceneContext, private val around: Around, private val angle: (Vector3) -> Float) {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private val skin: Params? = Shaders.params("Herself") { set("Gain", 1f); set("Move", 1f) }
    private val plain = if (skin == null) UnlitMaterial.create().apply { setApplyToneMapping(false) } else null
    private val lights = List(2) { Shaders.params("Soft") { set("Color", Color4(1f, 0.05f, 0.02f, 1f)); set("Gain", 0f); set("Core", 0f) } }
    /** The glow her eyes make in the mist about them. */
    private val halos = List(2) { Shaders.params("Soft") { set("Color", Color4(0.85f, 0.02f, 0.01f, 1f)); set("Gain", 0f); set("Core", 0f) } }
    private val mist = Puffs(MIST, Vector3(0f, 1.2f, 0f), Vector3(4f, 3f, 4f), "herself-mist")
    private var blank = true
    /** 0..1: how far the light has gone down for her; and how much of the room's is left. */
    private var gloom = 0f
    val room get() = 1f - 0.78f * smooth(gloom)
    /** 0..1: she is feeding. */
    private var fed = 0f
    /** Seconds since all light went; negative: it has not. */
    private var looming = -1f
    private var breath = 6f
    private val jaw = Jaw(ctx, root)
    /** Seconds to the next sound of her mouth, which is heard behind the player, wherever she stands. */
    private var drool = 0f
    private var drools = 0
    /** 0..1: how loud she is speaking now. */
    var loud = 0f
    var talking = false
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
        }.place(at).also { it.components.set(SortAsUIElementComponent(-2f)) }) }
        for ((l, at) in halos.zip(EYES)) l?.let { root.addChild(meshEntity("herself-halo", it.material) {
            val w = 0.17f
            quadUv(Vector3(-w, -w, 0f), Vector3(w, -w, 0f), Vector3(w, w, 0f), Vector3(-w, w, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }.place(Vector3(at.x, at.y, at.z + 0.01f)).also { it.components.set(SortAsUIElementComponent(-3f)) }) }
        // Drawn before what she takes and before her eyes: neither is dimmed by it.
        Shaders.params("Puff") { set("Drift", 0.10f) }?.let { p -> ctx.root.addChild(ModelEntity(mist.mesh, p.material).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-20f)) }) }
        jaw.load()
        loaded = true
        Log.i(Kit.TAG, "herself: ready")
    }

    /** 0 a shape and no more; 1 as she is, for the last playthrough. */
    private var plainly = 0f
    /** She stands [away] metres off, [aside] radians from the table's heading [yaw]; the more of her can be seen the higher [plainly]. */
    fun come(yaw: Float, aside: Float, away: Float, plainly: Float = 0f) {
        this.plainly = plainly
        first = yaw; heading = yaw + aside; leaving = -1f; taken = 0; stoop = 0f; refused = false; pull = -1f; seat = ctx.eye; looming = -1f; fed = 0f; leaning = -1f; breath = 6f; drool = 5f; jaw.shut()
        life = Apparition("herself", SightRule.STALK, away).also { it.nearest = Approach.metres(0, false) }
    }

    /** One step nearer at once, whether looked at or not. */
    fun nearer() { pull = -1f; refused = true; life?.let { it.nearest = Apparition.NEAREST; it.distance = (it.distance * 0.6f).coerceAtLeast(Apparition.NEAREST) } }
    /** She has been refused a name: she bends down over the board to the player's face. Gentle, she only bends. */
    fun lean(gentle: Boolean) { val a = life ?: return; this.gentle = gentle; pull = -1f; refused = true; leaning = 0f; pullFrom = a.distance }
    private var leaning = -1f
    /** All light has gone: her eyes stay, and come up to the player's own. Gentle, they stay where they are. */
    fun loom(gentle: Boolean) { val a = life ?: return; this.gentle = gentle; pull = -1f; refused = true; leaning = -1f; looming = 0f; pullFrom = a.distance }
    /** She has taken one thing more: as it runs out she is drawn in along it, looked at or not. */
    fun haul(gentle: Boolean) {
        val a = life ?: return
        taken++; this.gentle = gentle; pull = 0f; pullFrom = a.distance; turnFrom = heading
    }
    /** Where her mouth is, if she is there. */
    var mouth: Vector3? = null
        private set
    fun banish() { if (life != null) leaving = 0f }
    fun clear() { life = null; mouth = null; pull = -1f; looming = -1f; gloom = 0f; jaw.shut(); root.move(PARKED) }

    fun update(dt: Float) {
        gloom = (gloom + if (life != null && leaving < 0f) dt / 3f else -dt / 2f).coerceIn(0f, 1f)
        if (life != null || !blank) fog(dt)
        val a = life ?: return
        if (leaving >= 0f) { leaving += dt; if (leaving > 3f) { clear(); return } }
        if (pull >= 0f && leaving < 0f) {
            pull += dt
            // Slowly at first, then all of it; she arrives as the last thread lets go.
            val k = smooth((pull - 1.3f) / 2.1f)
            val to = minOf(Approach.metres(taken, gentle), pullFrom)
            a.distance = pullFrom + (to - pullFrom) * k
            a.nearest = a.distance
            if (k >= 1f) { pull = -1f; Log.i(Kit.TAG, "herself: hauled in, %.2f m".format(a.distance)) }
        }
        if (looming >= 0f) {
            looming += dt
            if (!gentle) { a.distance = pullFrom + (minOf(LOOM, pullFrom) - pullFrom) * smooth((looming - 1.2f) / 5f); a.nearest = a.distance }
        }
        if (leaning >= 0f) {
            leaning += dt
            if (!gentle) { a.distance = pullFrom + (minOf(LEAN, pullFrom) - pullFrom) * smooth(leaning / 1.8f); a.nearest = a.distance }
        }
        a.distance = maxOf(a.distance, if (looming >= 0f) LOOM else if (leaning >= 0f) LEAN else CLOSE)
        fed += ((if (pull in 0.4f..2.8f) 1f else 0f) - fed) * (dt * 2.2f).coerceAtMost(1f)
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
        // A shape against the wall behind, and no more; in the dark not even that.
        val lit = b * (SHADOW + 0.02f * fed + plainly * smooth((a.age - 1.5f) / 4f)) * if (looming >= 0f) 1f - smooth(looming / 1.2f) else 1f
        skin?.set("Gain", lit); plain?.setBaseColor(Color4(lit, lit, lit, 1f))
        // The mist first, then her eyes open in it; brighter the nearer she is, and as she feeds.
        val near = 1f - ((a.distance - Apparition.NEAREST) / 1.3f).coerceIn(0f, 1f)
        val glow = smooth((a.age - 2.2f) / 2.6f) * (0.75f + 0.25f * near) * (0.93f + 0.07f * sin(a.age * 2.3f)) * (1f - (leaving / 2f).coerceIn(0f, 1f))
        for (l in lights) { l?.set("Gain", (1.15f + 0.35f * fed) * glow); l?.set("Core", smooth((a.age - 3.5f) / 5f)) }
        for (l in halos) l?.set("Gain", (0.16f + 0.22f * fed) * glow)
        val d = kotlin.math.hypot(ctx.eye.x - x, ctx.eye.z - z).coerceAtLeast(0.1f)
        mouth = Vector3(x + (ctx.eye.x - x) / d * 0.5f, ctx.floor + 1.62f - sink, z + (ctx.eye.z - z) / d * 0.5f)
        breath -= dt
        if (breath <= 0f && !talking && leaving < 0f) { breath = if (looming >= 0f) 3.6f else 8f; around.play("nape", mouth!!, if (gentle) 0.4f else 0.8f) }
        // The nearer she is the wider her mouth, and the more it runs.
        val hunger = if (leaving >= 0f) 0f else if (looming >= 0f) 1f else smooth((1.90f - a.distance) / 0.60f)
        drool -= dt
        if (hunger > 0.12f && drool <= 0f) {
            drool = 6.5f - 2.8f * hunger
            val s = sin(ctx.yaw); val c = cos(ctx.yaw); val aside = if (drools % 2 == 0) 0.16f else -0.16f
            around.play("drool${1 + drools++ % 2}", Vector3(ctx.eye.x + s * 0.34f + c * aside, ctx.eye.y - 0.04f, ctx.eye.z + c * 0.34f - s * aside), (0.45f + 0.55f * hunger) * (if (gentle) 0.45f else 1f) * if (talking) 0.6f else 1f)
        }
        val turn = atan2(ctx.eye.x - x, ctx.eye.z - z)
        root.move(Vector3(x, ctx.floor - sink, z), yawQuat(turn))
        jaw.update(dt, hunger * if (gentle) 0.45f else 1f, loud, Vector3(x, ctx.floor - sink, z), turn)
    }

    /** Dark mist, turning slowly about her: thick at the floor and at her sides, thinner before her face. */
    private fun fog(dt: Float) {
        drift += dt
        mist.eye(ctx.eye); mist.begin()
        blank = gloom <= 0f
        val m = mouth
        if (gloom > 0f && m != null) { where = m; }
        val c = where
        val dx = ctx.eye.x - c.x; val dz = ctx.eye.z - c.z; val d = kotlin.math.hypot(dx, dz).coerceAtLeast(0.1f)
        val fx = dx / d; val fz = dz / d
        // [mouth] is half a metre before her.
        val hx = c.x - fx * 0.5f; val hz = c.z - fz * 0.5f
        if (gloom > 0f) for (i in 0 until MIST) {
            val low = i % 3 == 0
            val s = (i * 0.618f) % 1f
            val a = if (i % 2 == 0) i * 2.4f + drift * (0.10f + 0.10f * s) else kotlin.math.atan2(fx, fz) + 1.1f * sin(i * 1.3f + drift * (0.12f + 0.08f * s))
            // Every other one keeps to the side the player sees.
            val r = if (low) 0.55f + 0.60f * s else 0.48f + 0.22f * s
            val x = hx + sin(a) * r; val z = hz + cos(a) * r
            val y = ctx.floor + if (low) 0.12f + 0.25f * s else 0.45f + 1.55f * ((i * 0.381f) % 1f) + 0.06f * sin(drift * 0.5f + i)
            if (kotlin.math.hypot(ctx.eye.x - x, ctx.eye.z - z) < 0.55f) continue
            // Before her face it is thin enough for her shape to be guessed at.
            val ahead = sin(a) * fx + cos(a) * fz
            val thin = if (!low && ahead > 0.3f && y > ctx.floor + 1.3f) 0.60f else 1f
            mist.color(0.0025f, 0.0022f, 0.0030f, 0.95f * thin * smooth(gloom))
            mist.puff(x, y, z, if (low) 0.95f else 0.62f + 0.25f * s, s, 0.15f + 0.12f * sin(drift * 0.3f + i), i * 1.7f + drift * 0.08f)
        }
        mist.end()
    }
    private var drift = 0f
    private var where = PARKED

    private companion object {
        const val MIST = 40
        /** How much of her own light the model is shown in. */
        const val SHADOW = 0.022f
        /** Metres to her at the nearest; and in the dark. Her face is half a metre before her. */
        const val CLOSE = 1.25f
        const val LOOM = 1.05f
        const val LEAN = 1.14f
        /** The hollows of her eyes, just in front of the bone. */
        val EYES = listOf(Vector3(-0.0646f, 1.735f, 0.470f), Vector3(0.0417f, 1.733f, 0.470f))
    }
}
