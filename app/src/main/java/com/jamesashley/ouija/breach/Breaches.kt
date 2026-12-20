package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Dyn
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Holes in the player's own walls, and what looks through them: "eye" is a ragged hole with a great eye behind it,
 * "window" a window the house never had, with someone at it, "static" a dead channel with someone behind the snow. Made closed, before they are needed.
 * The face at the window is one of [ghosts].
 */
class Breaches(private val ctx: SceneContext, private val ghosts: Ghosts) {
    private val film: Ghosts.Film? = ghosts.film(1.95f, -28f)
    private val night = UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.NONE); setBaseColor(Color4(0.80f, 0.86f, 1f, 1f)) }
    private val paint = UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.NONE); setBaseColor(Color4(0.88f, 0.88f, 0.88f, 1f)) }
    /** The window's two parts: "casing", on the wall, and "sash", set back in its thickness. */
    private val shapes = HashMap<String, MeshResource>()
    /** The shade the casing throws on the wall round it. */
    private val dusk: Params? = Shaders.params("Soft") { set("Color", Color4(0.015f, 0.010f, 0.006f, 1f)); set("Gain", 0.62f) }

    // Worn by one window after another: without this they go with the first.
    init { night.toGlobal(); paint.toGlobal() }
    private val one = Mutex()
    var gentle = false

    /** Reads the window's model and pictures (tools/models/props.py), off the main thread. */
    suspend fun load() = one.withLock {
        if (shapes.isNotEmpty()) return@withLock
        val m = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/window.glb") } }.onFailure { Log.w(Kit.TAG, "breach: no window ($it)") }.getOrNull()
        fun walk(e: Entity, name: String) {
            val n = e.getName().takeIf { it == "casing" || it == "sash" } ?: name
            e.components[ModelComponent::class.java]?.let { it.mesh.toGlobal(); shapes[n] = it.mesh }
            e.getChildren().forEach { walk(it, n) }
        }
        m?.let { walk(it, "") }
        Log.i(Kit.TAG, "breach: window of ${shapes.keys}")
        for ((f, to) in listOf("props/window.jpg" to paint, "breach/night.jpg" to night))
            withContext(Dispatchers.IO) { runCatching { TextureResource.load(f, LoadType.FROM_ASSETS).also { it.toGlobal() } } }.onSuccess { to.setBaseColorTexture(it) }.onFailure { Log.w(Kit.TAG, "breach: no $f ($it)") }
    }

    private class Hole(val kind: String, val breach: Breach, val at: Vector3, val yaw: Float, val thing: Entity?, val frame: Entity?, val film: Ghosts.Film? = null) {
        var age = 0f
        var opened = false
        var framed = false
        /** Seconds since the thing was driven off; negative: it has not been. */
        var driven = -1f
        var gone = false
    }
    private val holes = ArrayList<Hole>()
    /** A place for the next holes, when the walls are not the player's own. */
    var fixed: Pair<Vector3, Float>? = null

    /** Where the hole [kind] is (any hole, if none is named), for its sounds. */
    fun at(kind: String = "") = holes.firstOrNull { kind.isEmpty() || it.kind == kind }?.at

    /** Makes the closed holes a lesson will open. */
    fun prepare(kinds: List<String>) {
        clear()
        for (kind in kinds.distinct()) {
            val half = if (kind == "window") 0.52f else 0.34f
            val spot = fixed ?: wall(half)
            val (p, yaw) = spot ?: run {
                val h = ctx.yaw + if (holes.isEmpty()) -0.6f else 0.6f
                val q = Vector3(ctx.eye.x - sin(h) * 2f, ctx.eye.y + 0.05f, ctx.eye.z - cos(h) * 2f)
                q to atan2(ctx.eye.x - q.x, ctx.eye.z - q.z)
            }
            Log.i(Kit.TAG, "breach: $kind ${if (spot != null) "on a real wall" else "in the air, no wall"} at (%.2f, %.2f, %.2f)".format(p.x, p.y, p.z))
            holes += if (kind == "window") window(p, yaw) else if (kind == "static") channel(p, yaw) else {
                val b = Breach(ctx.root, p, yawQuat(yaw), half, 11)
                val eye = eyeball()
                b.world.addChild(eye.place(Vector3(0.9f, -0.1f, DEPTH)))
                Hole(kind, b, p, yaw, eye, null)
            }
        }
    }

    /** The spot on a real wall nearest to 35 degrees right or left of straight ahead, and the heading out of the wall. */
    private fun wall(half: Float): Pair<Vector3, Float>? {
        var best: Pair<Vector3, Float>? = null
        var cost = 0.9f
        for (w in ctx.walls.spans(ctx.root)) {
            if (w.width < half * 2.2f || w.height < 1.5f) continue
            val run = w.width / 2 - half * 1.1f
            for (i in -4..4) {
                val u = run * i / 4
                val y = (ctx.eye.y - ctx.floor + 0.05f).coerceAtMost(w.height - half * 1.3f)
                val p = Vector3(w.base.x + w.along.x * u, ctx.floor + w.base.y + y, w.base.z + w.along.z * u)
                if (holes.any { dist(it.at, p) < 1f }) continue
                val dx = p.x - ctx.eye.x; val dz = p.z - ctx.eye.z
                val d = hypot(dx, dz)
                if (d !in 0.8f..5f) continue
                if (-(dx * w.normal.x + dz * w.normal.z) / d < 0.35f) continue
                var h = atan2(-dx, -dz) - ctx.yaw
                while (h > PI) h -= TAU
                while (h < -PI) h += TAU
                val c = abs(abs(h) - 0.6f) + d * 0.12f
                if (c < cost) { cost = c; best = p to atan2(w.normal.x, w.normal.z) }
            }
        }
        return best
    }

    private fun plain(c: Color4) = UnlitMaterial.create().apply { setBaseColor(c); setCullingMode(MaterialCullingMode.NONE) }

    private fun window(p: Vector3, yaw: Float): Hole {
        val w = 0.34f; val h = 0.46f
        val b = Breach(ctx.root, p, yawQuat(yaw), 1f, 0, Breach.rect(w, h))
        // A winter wood by moonlight: a place that is not outside this house.
        b.world.addChild(meshEntity("night", night) {
            val hw = 4.4f; val y0 = -2.75f; val y1 = 3.65f
            quadUv(Vector3(-hw, y0, -4f), Vector3(hw, y0, -4f), Vector3(hw, y1, -4f), Vector3(-hw, y1, -4f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        })
        val someone = film?.also { it.hide(); it.gain = 0.95f; b.world.addChild(it.entity.place(Vector3(0f, -5f, -0.7f))) }
        // Old glass: a little of the room's light lies on it.
        b.world.addChild(meshEntity("pane", glow(Color4(0.55f, 0.66f, 0.78f, 1f), 0.055f)) { quad(Vector3(-w, -h, -0.135f), Vector3(w, -h, -0.135f), Vector3(w, h, -0.135f), Vector3(-w, h, -0.135f)) })
        val frame = Entity().place(Vector3(0f, 0f, 0.012f), scale = 0.001f)
        b.root.addChild(frame)
        dusk?.let { d -> frame.addChild(shadow(w + 0.11f, h + 0.13f, 0.13f, d).place(Vector3(0.012f, -0.030f, -0.009f))) }
        return Hole("window", b, p, yaw, null, frame, someone)
    }

    /** A soft-edged band round a [w] by [h] (half sizes) board, [out] wide. The Soft graph fades from the middle of its uv square. */
    private fun shadow(w: Float, h: Float, out: Float, skin: Params): Entity {
        val xs = floatArrayOf(-w - out, -w, w, w + out); val ys = floatArrayOf(-h - out, -h, h, h + out); val t = floatArrayOf(0f, 0.5f, 0.5f, 1f)
        return meshEntity("window-shade", skin.material) {
            for (i in 0..2) for (j in 0..2) if (i != 1 || j != 1)
                quadUv(Vector3(xs[i], ys[j], 0f), Vector3(xs[i + 1], ys[j], 0f), Vector3(xs[i + 1], ys[j + 1], 0f), Vector3(xs[i], ys[j + 1], 0f), Vector2(t[i], t[j]), Vector2(t[i + 1], t[j]), Vector2(t[i + 1], t[j + 1]), Vector2(t[i], t[j + 1]))
        }.also { it.components.set(SortAsUIElementComponent(-39f)) }
    }

    /** A sheet of the Phosphor graph: uv0 in metres, uv1 0..1 over it. A mesh of this kind must be sent every frame to show. */
    private class Snow(val w: Float, val h: Float) : Dyn(1, 1, Vector3(0f, 0f, 0f), Vector3(w, h, 0.1f), "snow") {
        fun draw() {
            begin()
            put(0, -w, -h, 0f); uv(0, 0f, 0f, 0f, 0f); put(1, w, -h, 0f); uv(1, 2 * w, 0f, 1f, 0f)
            put(2, w, h, 0f); uv(2, 2 * w, 2 * h, 1f, 1f); put(3, -w, h, 0f); uv(3, 0f, 2 * h, 0f, 1f)
            n = 1; end()
        }
    }
    private var snow: Snow? = null
    private val signal: Params? = Shaders.params("Phosphor") { set("Color", Color4(0.62f, 0.72f, 0.70f, 1f)); set("Second", Color4(0.20f, 0.34f, 0.40f, 1f)); set("Dot", 0.009f); set("Panel", 0.21f); set("Distress", 0.05f); set("Gain", 0f) }

    private fun channel(p: Vector3, yaw: Float): Hole {
        val w = 0.44f; val h = 0.33f
        val b = Breach(ctx.root, p, yawQuat(yaw), 1f, 0, Breach.rect(w, h))
        val someone = film?.also { it.hide(); it.gain = 0.55f; b.world.addChild(it.entity.place(Vector3(0f, -5f, -0.7f))) }
        snow = Snow(w * 1.1f, h * 1.1f).also { s -> signal?.let { b.world.addChild(ModelEntity(s.mesh, it.material).place(Vector3(0f, 0f, -0.03f)).also { e -> e.components.set(SortAsUIElementComponent(-27f)) }) } }
        return Hole("static", b, p, yaw, null, null, someone)
    }

    /** Snow; then, slowly, somebody in it, who has been standing there with their face to the glass. */
    private fun tuned(h: Hole, dt: Float, lx: Float, lz: Float) {
        snow?.draw()
        val come = smooth((h.age - 2.5f) / 5f)
        signal?.set("Gain", 1.15f - 0.55f * come); signal?.set("Distress", if (gentle) 0.03f else 0.05f + 0.10f * come)
        val f = h.film ?: return
        if (f.name.isEmpty() || h.age < 0.1f) { f.wear(ghosts.names.filter { it in FACES }.randomOrNull() ?: return); f.others = FACES; f.broken = true; f.soft = gentle }
        f.opacity = come
        val x = (lx / lz * -0.5f).coerceIn(-0.3f, 0.3f)
        f.entity.move(Vector3(x, -1.70f, -0.75f + 0.25f * smooth((h.age - 6f) / 6f)), yawQuat(atan2(lx - x, lz + 0.7f)))
        f.update(dt)
    }

    /** The front of an eye, its picture laid on from straight ahead. */
    private fun eyeball(): Entity {
        val skin = plain(Color4(1f, 1f, 1f, 1f))
        runCatching { skin.setBaseColorTexture(TextureResource.load("breach/eye.jpg", LoadType.FROM_ASSETS)) }
            .onFailure { Log.w(Kit.TAG, "breach: no eye picture ($it)") }
        return meshEntity("breach-eye", skin) {
            val rings = 14; val seg = 40
            fun p(i: Int, j: Int): Vector3 {
                val t = 1.65f * i / rings; val a = TAU * j / seg
                return Vector3(sin(t) * cos(a) * EYE, sin(t) * sin(a) * EYE, cos(t) * EYE)
            }
            // The picture is spread by angle from the middle, so it does not streak at the sides.
            fun uv(i: Int, j: Int): Vector2 { val r = 0.49f * i / rings; val a = TAU * j / seg; return Vector2(0.5f + r * cos(a), 0.5f + r * sin(a)) }
            for (i in 0 until rings) for (j in 0 until seg)
                quadUv(p(i, j), p(i + 1, j), p(i + 1, j + 1), p(i, j + 1), uv(i, j), uv(i + 1, j), uv(i + 1, j + 1), uv(i, j + 1))
        }
    }

    fun open(kind: String) { for (h in holes) if (h.kind == kind) { h.breach.open(); h.opened = true } }
    fun close() { for (h in holes) h.breach.close() }
    /** Sends off whoever is at the window. */
    fun drive() { for (h in holes) if (h.kind == "window" && h.driven < 0f) h.driven = 0f }

    /** Whoever is at the window leaves it, for good: it is in the room. */
    fun climb() { for (h in holes) if (h.kind == "window") { h.driven = 0f; h.gone = true } }

    fun update(dt: Float) {
        for (h in holes) {
            h.breach.update(dt)
            // The model may still be on its way when the window is made.
            if (h.frame != null && !h.framed && shapes.isNotEmpty()) {
                h.framed = true
                shapes["casing"]?.let { h.frame.addChild(ModelEntity(it, paint).place(Vector3(0f, 0f, 0f))) }
                // Inside the wall it is seen only through the hole, as the thing behind it is.
                shapes["sash"]?.let { h.breach.world.addChild(ModelEntity(it, paint).place(Vector3(0f, 0f, 0f))) }
            }
            h.frame?.move(Vector3(0f, 0f, 0.01f), null, smooth(h.breach.open).coerceAtLeast(0.001f))
            if (!h.opened) continue
            h.age += dt
            val dx = ctx.eye.x - h.at.x; val dy = ctx.eye.y - h.at.y; val dz = ctx.eye.z - h.at.z
            val c = cos(h.yaw); val s = sin(h.yaw)
            val lx = dx * c - dz * s; val lz = (dx * s + dz * c).coerceAtLeast(0.2f)
            when (h.kind) { "window" -> watcher(h, dt, lx, lz); "static" -> tuned(h, dt, lx, lz); else -> gaze(h, lx, dy, lz) }
        }
    }

    private fun gaze(h: Hole, lx: Float, dy: Float, lz: Float) {
        // Nothing but the dark for a moment; then it rolls into the hole from the side, and finds the player.
        val k = smooth((h.age - 1.6f) / 1.4f)
        // It comes to rest on the player's own line through the hole, so it is seen whole from any side.
        val at = Vector3((lx / lz * DEPTH).coerceIn(-0.6f, 0.6f) * k + 0.9f * (1f - k), (dy / lz * DEPTH).coerceIn(-0.3f, 0.3f) * k - 0.1f * (1f - k) + 0.01f * sin(h.age * 0.9f), DEPTH)
        val x = lx - at.x; val z = lz - at.z; val y = dy - at.y
        // Small quick jumps, as eyes make.
        val jump = sin(kotlin.math.floor(h.age * 1.7f) * 12.9f) * 0.05f * k
        val yaw = atan2(x, z) * k + (1f - k) * 1.4f + jump
        h.thing?.move(at, yawQuat(yaw) * Quat(X_AXIS, -atan2(y, hypot(x, z)) * k))
    }

    /** It rises into the window, sways a little, and is thrown aside when driven off; after a while it is there again. */
    private fun watcher(h: Hole, dt: Float, lx: Float, lz: Float) {
        if (h.driven >= 0f) { h.driven += dt; if (h.driven > 14f && !h.gone) { h.driven = -1f; h.age = 0f } }
        val rise = smooth((h.age - 1.2f) / 2.2f)
        val away = if (h.driven >= 0f) h.driven * h.driven * 9f else 0f
        val x = (lx / lz * -0.7f).coerceIn(-0.5f, 0.5f) + 0.015f * sin(h.age * 0.7f) - away
        val f = h.film ?: return
        if (f.name.isEmpty() || h.age < 0.1f) { f.wear(ghosts.names.filter { it in FACES }.randomOrNull() ?: return); f.others = FACES; f.broken = true; f.soft = gentle }
        f.opacity = if (away > 4f) 0f else rise
        // Feet far below the sill: what fills the glass is its head and shoulders.
        f.entity.move(if (away > 4f) Vector3(0f, -9f, -0.7f) else Vector3(x, -1.66f - 1.0f * (1f - rise), -0.7f), yawQuat(atan2(lx - x, lz + 0.7f)))
        f.update(dt)
    }

    fun clear() { film?.entity?.removeFromParent(); for (h in holes) h.breach.root.removeFromParent(); holes.clear(); snow = null }

    private companion object {
        val FACES = listOf("tall", "old", "veil")
        const val EYE = 0.30f
        const val DEPTH = -0.42f
    }
}
