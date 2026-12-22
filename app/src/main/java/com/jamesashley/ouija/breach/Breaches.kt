package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Dyn
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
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
 * Holes in the player's own walls, and what looks through them: "eye" is a ragged hole with a great [Eye] behind it,
 * "window" a window the house never had, with someone at it, "static" a dead channel with someone behind the snow. Made closed, before they are needed.
 * The face at the window is one of [ghosts].
 */
class Breaches(private val ctx: SceneContext, private val ghosts: Ghosts) {
    private val film: Ghosts.Film? = ghosts.film(1.95f, -28f)
    /** One face becomes another behind the hole at that place. */
    var flickers: (Vector3) -> Unit = {}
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

    private class Hole(val kind: String, val breach: Breach, val at: Vector3, val yaw: Float, val frame: Entity?, val film: Ghosts.Film? = null) {
        var eye: Eye? = null
        var size = 1f
        var age = 0f
        var opened = false
        var framed = false
        /** Seconds since the thing was driven off; negative: it has not been. */
        var driven = -1f
        /** Seconds since she set off to the right, for the door; and since she came back past, on her way to the stairs. Negative: not yet. */
        var aside = -1f
        var past = -1f
        var gone = false
    }
    private val holes = ArrayList<Hole>()
    /** A place for the next holes, when the walls are not the player's own. */
    var fixed: Pair<Vector3, Float>? = null
    /** Who is at the next window, if it is not her with the wet hair: [BOY]. */
    var guest: String? = null
    /** The boy's nails on the glass: played where the window is. */
    var scratches: (Vector3) -> Unit = {}
    private var scratch = 0f
    /** Seconds since he was asked in, or turned away. Negative: he waits. */
    private var asked = -1f
    private var turned = -1f
    /** The player said yes: he comes at the glass, and is not outside any more. */
    fun letIn() { if (asked < 0f && turned < 0f) asked = 0f }
    /** The player said no: he goes back into the fog, looking in all the while. */
    fun turnAway() { if (asked < 0f && turned < 0f) turned = 0f }

    /** Where the hole [kind] is (any hole, if none is named), for its sounds. */
    fun at(kind: String = "") = holes.firstOrNull { kind.isEmpty() || it.kind == kind }?.at

    /** Makes the closed holes a lesson will open. */
    fun prepare(kinds: List<String>) {
        clear(); asked = -1f; turned = -1f; scratch = 3f
        for (kind in kinds.distinct()) {
            // A hole far off is a bigger one: the eye has to be met, not looked for.
            val size = if (kind != "eye" || fixed != null) 1f else floatArrayOf(1.8f, 1.5f, 1.25f).firstOrNull { k -> wall(HOLE * k)?.let { (q, _) -> hypot(q.x - ctx.eye.x, q.z - ctx.eye.z) > 2.1f * k } == true } ?: 1f
            val half = if (kind == "window") 0.52f else HOLE * size
            val spot = fixed ?: wall(half)
            val (p, yaw) = spot ?: run {
                val h = ctx.yaw + if (holes.isEmpty()) -0.6f else 0.6f
                val q = Vector3(ctx.eye.x - sin(h) * 2f, ctx.eye.y + 0.05f, ctx.eye.z - cos(h) * 2f)
                q to atan2(ctx.eye.x - q.x, ctx.eye.z - q.z)
            }
            Log.i(Kit.TAG, "breach: $kind ${if (spot != null) "on a real wall" else "in the air, no wall"} at (%.2f, %.2f, %.2f)".format(p.x, p.y, p.z))
            holes += if (kind == "window") window(p, yaw) else if (kind == "static") channel(p, yaw) else {
                val eye = Eye()
                val b = Breach(ctx.root, p, yawQuat(yaw), half, 11, Breach.broken(11), eye.plaster)
                b.fringe(eye.cracks, 0.55f)
                b.world.addChild(eye.root.place(Vector3(0f, 0f, DEPTH * size), scale = size * FILL))
                Hole(kind, b, p, yaw, null).also { it.eye = eye; it.size = size }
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
        return Hole("window", b, p, yaw, frame, someone)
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
        return Hole("static", b, p, yaw, null, someone)
    }

    /** Snow; then, slowly, somebody in it, who has been standing there with their face to the glass. */
    private fun tuned(h: Hole, dt: Float, lx: Float, lz: Float) {
        snow?.draw()
        val come = smooth((h.age - 2.5f) / 5f)
        signal?.set("Gain", 1.15f - 0.55f * come); signal?.set("Distress", if (gentle) 0.03f else 0.05f + 0.10f * come)
        val f = h.film ?: return
        if (f.name.isEmpty() || h.age < 0.1f) { f.wear(ghosts.names.filter { it in FACES }.randomOrNull() ?: return); f.others = FACES; f.broken = true; f.soft = gentle; f.flickers = { other -> if (other && f.opacity > 0.1f) flickers(h.at) } }
        f.opacity = come
        val x = (lx / lz * -0.5f).coerceIn(-0.3f, 0.3f)
        f.entity.move(Vector3(x, -1.70f, -0.75f + 0.25f * smooth((h.age - 6f) / 6f)), yawQuat(atan2(lx - x, lz + 0.7f)))
        f.update(dt)
    }

    fun open(kind: String) { for (h in holes) if (h.kind == kind) { h.breach.open(); h.opened = true } }
    fun close() { for (h in holes) h.breach.close() }
    /** Sends off whoever is at the window. */
    fun drive() { for (h in holes) if (h.kind == "window" && h.driven < 0f) h.driven = 0f }

    /** Whoever is at the window leaves it, for good: it is in the room. */
    fun climb() { for (h in holes) if (h.kind == "window" && !h.gone) { h.driven = 0f; h.gone = true } }

    /** Whoever is at the window goes out of it to the right, where the basement's door is. */
    fun shift() { for (h in holes) if (h.kind == "window" && !h.gone && h.aside < 0f) { h.aside = 0f; h.driven = -1f; Log.i(Kit.TAG, "breach: she goes to the door") } }

    /** She goes by outside, from the door to the stairs: right to left, seen from the side, and does not look in. False: there is no window to pass. */
    fun pass(): Boolean {
        val h = holes.firstOrNull { it.kind == "window" && it.opened && !it.gone } ?: return false
        h.past = 0f
        if (ghosts.has("steps")) h.film?.let { it.broken = false; it.rate = 0f; it.wear("steps"); it.seek(UPRIGHT / 8f) }
        Log.i(Kit.TAG, "breach: she goes by the window")
        return true
    }
    /** The basement's window is hers alone until she has left it for the stairs. */
    val staged get() = fixed != null && holes.any { it.kind == "window" && it.opened && !it.gone }
    val passing get() = holes.any { it.past in 0f..PASS && !it.gone }
    /** A place [x] metres to the right of the window's middle, for the sound of her. */
    fun beside(x: Float): Vector3? = holes.firstOrNull { it.kind == "window" }?.let { Vector3(it.at.x + cos(it.yaw) * x, it.at.y - 1.2f, it.at.z - sin(it.yaw) * x) }

    fun update(dt: Float) {
        for (h in holes) {
            h.breach.update(dt)
            h.eye?.grow()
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
            when (h.kind) { "window" -> if (guest == BOY) floater(h, dt, lx, dy, lz) else watcher(h, dt, lx, lz); "static" -> tuned(h, dt, lx, lz); else -> gaze(h, dt, lx, dy, lz) }
        }
    }

    private fun gaze(h: Hole, dt: Float, lx: Float, dy: Float, lz: Float) {
        // It lies on the player's own line through the hole, so it is seen whole from any side.
        val d = DEPTH * h.size
        val at = Vector3((lx / lz * d).coerceIn(-0.6f, 0.6f), (dy / lz * d).coerceIn(-0.3f, 0.3f) + 0.006f * sin(h.age * 0.9f), d + 0.010f * sin(h.age * 1.3f))
        val e = h.eye ?: return
        e.root.move(at); e.gentle = gentle
        e.update(dt, h.age, lx - at.x, dy - at.y, lz - at.z)
    }

    /**
     * A boy who hangs in the air outside, with nothing under him: he drifts up out of the fog to the glass, scratches at it and
     * waits to be asked in. After Salem's Lot (docs/LORE.md).
     */
    private fun floater(h: Hole, dt: Float, lx: Float, dy: Float, lz: Float) {
        val f = h.film ?: return
        if (f.name != BOY) { if (!ghosts.has(BOY)) return; f.wear(BOY, TALL); f.others = emptyList(); f.broken = false; f.near = false; f.gain = 0.9f }
        if (asked >= 0f) asked += dt
        if (turned >= 0f) turned += dt
        val come = smooth((h.age - 1.5f) / 5f); val go = smooth(turned / 5f); val lunge = if (gentle) 0f else smooth(asked / 0.35f)
        // Far off in the fog, then at the pane; asked in, all but through it, and then there is nobody.
        val z = -1.9f + 1.62f * come - 1.7f * go + 0.10f * lunge
        val x = (lx / lz * z).coerceIn(-0.45f, 0.45f) + 0.03f * sin(h.age * 0.6f)
        val face = (dy / lz * z).coerceIn(-0.10f, 0.12f) + 0.035f * sin(h.age * 0.9f) - 0.35f * (1f - come) + 0.10f * go
        f.opacity = come * (1f - go) * (if (asked < 0f) 1f else if (gentle) 1f - smooth(asked / 1.5f) else if (asked < 0.75f) 1f else 0f)
        f.entity.move(if (f.opacity <= 0f && h.age > 2f) Vector3(0f, -9f, -0.7f) else Vector3(x, face - TALL * FACE_UP, z), yawQuat(atan2(lx - x, lz - z)))
        f.update(dt)
        if (come > 0.95f && asked < 0f && turned < 0f) { scratch -= dt; if (scratch < 0f) { scratch = 4.5f + 2f * sin(h.age); scratches(h.at) } }
    }

    /** It rises into the window, sways a little, and is thrown aside when driven off; after a while it is there again. */
    private fun watcher(h: Hole, dt: Float, lx: Float, lz: Float) {
        if (h.driven >= 0f) { h.driven += dt; if (h.driven > 14f && !h.gone) { h.driven = -1f; h.age = 0f } }
        val rise = smooth((h.age - 1.2f) / 2.2f)
        val away = if (h.driven >= 0f) h.driven * h.driven * 9f else 0f
        val f = h.film ?: return
        if (h.past >= 0f && !h.gone) {
            h.past += dt
            val k = h.past / PASS
            // She walks: up and down a little with each step, and quicker in the middle of it.
            val step = h.past * TAU * 0.55f
            f.opacity = if (k < 1f) 1f else 0f
            f.entity.move(if (k < 1f) Vector3(FROM - (FROM + OUT) * k - 0.025f * sin(step * 2f), -1.24f + 0.022f * abs(sin(step)), -0.62f) else Vector3(0f, -9f, -0.7f), yawQuat(0f))
            f.update(dt)
            return
        }
        if (h.aside >= 0f) h.aside += dt
        val go = smooth(h.aside / SHIFT)
        val x = ((lx / lz * -0.7f).coerceIn(-0.5f, 0.5f) + 0.015f * sin(h.age * 0.7f)) * (1f - go) + OUT * go - away
        // Always the woman with the wet hair, who later takes the stairs: testers knew her again.
        if (f.name.isEmpty() || h.age < 0.1f) { f.wear(if (ghosts.has(HER)) HER else ghosts.names.filter { it in FACES }.randomOrNull() ?: return); f.others = emptyList(); f.broken = true; f.soft = gentle }
        f.opacity = if (away > 4f || go >= 1f) 0f else rise
        // Feet far below the sill: what fills the glass is its head and shoulders.
        f.entity.move(if (away > 4f) Vector3(0f, -9f, -0.7f) else Vector3(x, -1.66f - 1.0f * (1f - rise), -0.7f), yawQuat(atan2(lx - x, lz + 0.7f)))
        f.update(dt)
    }

    fun clear() { film?.entity?.removeFromParent(); for (h in holes) h.breach.root.removeFromParent(); holes.clear(); snow = null }

    companion object {
        /** Seconds she takes to leave the glass for the door. */
        const val SHIFT = 1.7f
        private val FACES = listOf("tall", "old", "veil")
        private const val HER = "tall"
        /** The boy at the window; metres his picture is high, and how far up it his face is. */
        const val BOY = "floats"
        private const val TALL = 0.80f
        private const val FACE_UP = 0.72f
        /** Which of the pictures of her on the stairs is upright, with her face hidden. */
        private const val UPRIGHT = 4
        /** Metres to the side at which the wall hides her, from any chair. */
        private const val OUT = 1.35f
        /** Seconds she takes to pass. */
        private const val PASS = 5.4f
        /** Metres to the right she comes from: just out of sight. */
        private const val FROM = 1.0f
        /** Half the hole's width. */
        private const val HOLE = 0.34f
        /** Behind the wall: far enough that its lashes stay there. */
        private const val DEPTH = -0.74f
        /** So much larger than life-size to the hole that the corners of its lids are out of sight. */
        private const val FILL = 1.16f
    }
}
