package com.jamesashley.ouija.room

import android.graphics.BitmapFactory
import android.util.Log
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * The basement the house does not have. First a trapdoor in the real floor with stairs under it; then the room itself,
 * stone by stone, until the player's own room shows only through the gap over the stairs. Models, with their light baked
 * in, from tools/models/basement.py; the frame is the table's: origin on the floor under it, -z away from the player.
 */
class Basement(private val ctx: SceneContext) {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private class Piece(val e: Entity, val at: Vector3, /** When it comes, 0 first to 1 last. */ val turn: Float) { var k = -1f }
    private val pieces = ArrayList<Piece>()
    private val skins = ArrayList<UnlitMaterial>()
    private var hole: Breach? = null
    private var shaft: Entity? = null
    private var lid: Entity? = null
    private var ajar = 0f
    private var lidGoal = 0f
    /** How much of the real room is gone, 0..1, and where it is going. */
    var taken = 0f
        private set
    private var goal = 0f
    private var clock = 0f
    private val once = Mutex()
    var ready = false
        private set

    /** Its candlelight, 1 as it is made, 0 none. */
    var light = 1f

    /** Loads the models, once. It takes a while: started a lesson early, and waited for by the one that needs them. */
    suspend fun load(/** Nobody waits for it: it lets the picture move between one thing and the next. */ breathes: Boolean = false) = once.withLock {
        suspend fun rest() { if (breathes) delay(400) }
        if (ready) return@withLock
        val t0 = System.nanoTime()
        dress("shell") { e, n -> if (n.startsWith("tile_")) add(e, 0f) }
        rest()
        dress("cellar") { e, n -> if (n.startsWith("prop_")) add(e, 0.12f) }
        val stands = skins.lastOrNull()
        rest()
        // The same door, bent: it wears the cellar's picture.
        dress("door", stands) { e, n -> if (n.startsWith("door_") && bent.none { it.getName() == n }) { bent += e; e.move(Vector3(0f, -60f, 0f)) } }
        bent.sortBy { it.getName() }
        rest()
        shaft = dress("shaft") { _, _ -> }
        lid = dress("lid") { _, _ -> }?.also { root.addChild(it.place(PARKED)) }
        ready = pieces.isNotEmpty()
        Log.i(Kit.TAG, "basement: ${pieces.size} pieces in ${(System.nanoTime() - t0) / 1_000_000} ms")
    }

    private val bent = ArrayList<Entity>()
    /** The barred door, to be tried from the other side; null if it is not loaded. */
    fun door(around: com.jamesashley.ouija.audio.Around): Door? {
        val p = pieces.firstOrNull { it.e.getName() == "prop_door" } ?: return null
        return if (bent.size < 2) null else Door(ctx, around, bent, p.e, p.at, root) { q -> val o = root.components[TransformComponent::class.java]!!; val r = o.position; val c = cos(turned); val s = sin(turned); Vector3(r.x + q.x * c + q.z * s, r.y + q.y, r.z - q.x * s + q.z * c) }
    }
    private var turned = 0f

    /** Loads [name].glb, puts its baked picture on every part, and shows each part to [each] by name. */
    private suspend fun dress(name: String, wears: UnlitMaterial? = null, each: (Entity, String) -> Unit): Entity? {
        val t0 = System.nanoTime()
        val model = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/$name.glb") } }
            .onFailure { Log.w(Kit.TAG, "basement: no $name.glb", it) }.getOrNull() ?: return null
        val skin = wears ?: UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.BACK) }
        val t1 = System.nanoTime()
        if (wears == null) withContext(Dispatchers.IO) { runCatching {
            val b = ctx.context.assets.open("props/$name.jpg").use { BitmapFactory.decodeStream(it) }
            val t = System.nanoTime()
            TextureResource.create(b, TextureCreateOption().apply { this.name = "props-$name"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }.also {
                Log.i(Kit.TAG, "basement: $name ${b.width} px, decoded in %d, handed over in %d ms".format((t - t1) / 1_000_000, (System.nanoTime() - t) / 1_000_000)); b.recycle()
            }
        } }
            .onSuccess { skin.setBaseColorTexture(it) }.onFailure { Log.w(Kit.TAG, "basement: no $name.jpg", it) }
        val t2 = System.nanoTime()
        if (wears == null) skins += skin
        val parts = ArrayList<Entity>()
        fun walk(e: Entity) {
            e.components[ModelComponent::class.java]?.let { e.components.set(ModelComponent(it.mesh, skin)) }
            parts += e
            e.getChildren().forEach { walk(it) }
        }
        walk(model)
        yield()
        for (e in parts) each(e, e.getName())
        Log.i(Kit.TAG, "basement: $name model %d, picture %d, parts %d ms".format((t1 - t0) / 1_000_000, (t2 - t1) / 1_000_000, (System.nanoTime() - t2) / 1_000_000))
        if (name == "shell" || name == "cellar" || name == "door") root.addChild(model.place(Vector3(0f, 0f, 0f)))
        return model
    }

    private fun add(e: Entity, late: Float) {
        // The mesh of a part may hang under an entity of the same name: the outermost one is moved.
        if (pieces.any { it.e.getName() == e.getName() }) return
        val p = e.components[TransformComponent::class.java]?.position ?: Vector3(0f, 0f, 0f)
        // The dark spreads from the trapdoor; the things in the room come just after the stones behind them.
        val turn = if (late > 0f) 0.42f else (dist(p, TRAP) / 5.0f).coerceAtMost(1f) * 0.88f
        pieces += Piece(e, p, (turn + late).coerceAtMost(1f))
        e.move(p, null, 0.001f)
    }

    /** Puts the whole frame under the table standing at [at], turned by [yaw], and makes the trapdoor, shut. */
    fun settle(at: Vector3, yaw: Float) {
        root.move(Vector3(at.x, ctx.floor + 0.004f, at.z), yawQuat(yaw)); turned = yaw
        taken = 0f; goal = 0f; ajar = 0f; lidGoal = 0f; light = 1f
        for (p in pieces) { p.k = -1f }
        if (hole == null) shaft?.let { s ->
            // The hole lies on its back: its own up is away from the player, and into it is down.
            hole = Breach(root, TRAP, Quat(X_AXIS, (-PI / 2).toFloat()), 1f, 0, Breach.rect(0.45f, 0.60f)).also {
                it.world.addChild(s.place(Vector3(0f, 0f, 0f), Quat(X_AXIS, (PI / 2).toFloat())))
            }
        }
    }

    /** Where the trapdoor is, in the root's frame, for its sounds. */
    fun trap(at: Vector3, yaw: Float): Vector3 {
        val c = cos(yaw); val s = sin(yaw)
        return Vector3(at.x + TRAP.x * c + TRAP.z * s, ctx.floor, at.z - TRAP.x * s + TRAP.z * c)
    }

    fun openTrap() { hole?.open(); lidGoal = 1f }
    /** The trapdoor is there to be looked at: nothing else should stand in front of it. */
    val trapOut get() = lidGoal > 0f || ajar > 0.01f
    /** The stones are on their way, or going. */
    val coming get() = goal != taken
    fun take(k: Float) { goal = k }
    /** All of it at once, for a lesson taken up down here. */
    fun jump(k: Float = 1f) { goal = k; taken = k }

    fun clear() { goal = 0f; taken = 0f; hole?.close(); lidGoal = 0f; ajar = 0f; root.move(PARKED) }

    fun update(dt: Float) {
        hole?.update(dt)
        clock += dt
        ajar = (ajar + (if (lidGoal > ajar) dt / 2.6f else -dt)).coerceIn(0f, 1f)
        // Once the stones have come as far as the trapdoor it is only floor again: they are under it now.
        if (taken > 0.12f && lidGoal > 0f) { hole?.close(); lidGoal = 0f }
        val shown = (hole?.open ?: 0f) > 0.01f || ajar > 0.01f
        lid?.move(if (shown && taken < 0.12f) TRAP + Vector3(0f, 0.02f, -0.61f) else PARKED, Quat(X_AXIS, -1.9f * smooth(ajar)))
        taken += (goal - taken).coerceIn(-dt * 0.16f, dt * 0.055f)
        for (p in pieces) {
            val k = smooth(((taken * 1.12f - p.turn) / 0.12f).coerceIn(0f, 1f))
            if (k == p.k) continue
            p.k = k
            p.e.move(if (k <= 0f) Vector3(0f, -60f, 0f) else p.at, null, k.coerceAtLeast(0.001f))
        }
        if (taken > 0f || shown) {
            // Candlelight, never quite still and never fast.
            val f = (0.94f + 0.035f * sin(clock * 5.3f) + 0.025f * sin(clock * 8.9f + 1f)) * light
            for (s in skins) s.setBaseColor(Color4(f, f * 0.985f, f * 0.96f, 1f))
        }
    }

    private operator fun Vector3.plus(o: Vector3) = Vector3(x + o.x, y + o.y, z + o.z)

    companion object {
        /** The middle of the trapdoor: ahead and to the left, clear of the table. */
        val TRAP = Vector3(-1.30f, 0f, -0.85f)
    }
}
