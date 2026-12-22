package com.jamesashley.ouija.acts

import com.jamesashley.ouija.core.Poke
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.spell.Candles
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.launch

/** Draws a mesh that is rewritten every frame, in the root's frame; [sort] orders it among the see-through things. */
internal fun SceneContext.wear(mesh: MeshResource, material: Material?, sort: Float) {
    if (material != null) root.addChild(ModelEntity(mesh, material).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(sort)) })
}

/**
 * The second playthrough's table: candles, hands laid flat, and those who come to it. They rise through the table, go
 * round the player's chair, and at the end all go the same way: up. What lies on the table floats while they are near.
 * The smoke and ribbons are Arcana Lab's (its seance); who they are is ours.
 */
class Seance(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, tapers: Candles, private val say: (String) -> Unit) : Act() {
    private val sitters = Sitters(ctx, table, around)
    private var looks = 0
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val smoke = Puffs(SOULS * 7 + 2 * Sitters.SMOKE + Sitters.MIST, c, half, "seance-smoke")
    private val veils = Ribbons(SOULS * (3 * (TRAIL - 1) + 2 * (HEM - 1)), c, half, "seance-veils")
    private val dark = Dimmer(ctx.root, 1.6f)

    private inner class Light(val k: Int, val taper: Candles.Taper) {
        val at: Vector3 = PLACES[k]
        var near = 0f
    }
    private val lights = List(LIGHTS) { k -> Light(k, tapers.taper("ivory", TALL, k * 1.3f)) }

    private class Soul(val i: Int) {
        /** Seconds since it was called, less its turn to come; -1: not here. */
        var t = -1f
        var here = false
        var leaving = -1f
        var at = PARKED
        var v = Vector3(0f, 0f, 0f)
        val turn = TAU * i / SOULS
        val seed = (i * 0.618f) % 1f
        val trail = FloatArray(TRAIL * 3)
        var kept = 0
        var seen = 0f
    }
    private val souls = List(SOULS) { Soul(it) }
    private val pts = FloatArray(TRAIL * 3)

    private var out = false
    /** Those the wind has blown out, that will light again, and the seconds since. */
    private var blown: List<Light> = emptyList()
    private var back = 0f
    private var dim = 0f
    private var lift = 0f
    private var lifting = false
    private var clock = 0f
    private var step = 0f
    /** Seconds the hands have done what was asked. */
    private var held = 0f
    private var working = 0f
    private var faked = 0f
    private val pinched = Poke()
    /** How near they come: 0 round the room, 1 at the player's shoulder. */
    private var near = 0f
    private var nearer = 0f

    init {
        for (l in lights) { pickable(l.taper.root, Vector3(0.08f, 0.14f, 0.08f)); table.root.addChild(l.taper.root) }
        ctx.wear(smoke.mesh, Shaders.params("Puff") { set("Drift", 0.05f) }?.material, -42f)
        ctx.wear(veils.mesh, Shaders.params("Flow") { set("Speed", 0.35f); set("Scale", 3f); set("Warp", 0.8f); set("Core", 0.12f) }?.material, -41f)
    }

    override val crowded get() = sitters.seated
    override val lined get() = out
    override val atWork get() = working > 0f

    override fun began(l: Lesson) {
        sitters.leave(true)
        if (l.beats.none { it.what == "seance" }) clear()
        if (l.beats.any { it.what == "join" }) ctx.scope.launch { sitters.load() }
    }
    override suspend fun ahead(run: Int, lesson: Int) { if (run == 2 && lesson in 3..6 || run in 3..4 && lesson == 6) sitters.load() }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "seance" -> { out = true; for (l in lights) l.taper.out() }
            "souls" -> {
                val n = b.num("n", 3f).toInt()
                for (s in souls.filter { !it.here }.take(n - souls.count { it.here })) {
                    s.here = true; s.leaving = -1f; s.t = -0.5f * s.i; s.kept = 0; s.seen = 0f; s.v = Vector3(0f, 0f, 0f)
                    s.at = table.world(Vector3(0.16f * sin(s.turn), -0.25f, -0.12f + 0.12f * cos(s.turn)))
                }
                sounds.play("breath", 0.6f, table.at); around.play("voices", table.world(Vector3(0f, 0.3f, -0.3f)), if (around.gentle) 0.5f else 1f)
            }
            "lift" -> { lifting = true; sounds.play("whisper", 0.4f, table.at) }
            "settle" -> { lifting = false; sitters.leave(); sounds.play("thump", 0.5f, table.at) }
            "souls_near" -> { nearer = 1f; around.play("weep", Vector3(ctx.eye.x, ctx.eye.y, ctx.eye.z + 1.2f), if (around.gentle) 0.45f else 1f) }
            // Every one of them goes the same way.
            "souls_up" -> { for (s in souls) if (s.here && s.leaving < 0f) s.leaving = -0.001f - 0.25f * s.i + 0.25f * SOULS; sounds.play("breath", 0.9f) }
            // Attic's: the wind takes the flames as well, and they creep back.
            "gutter" -> { if (out) { blown = lights.filter { it.taper.lit }; for (l in blown) l.taper.light(false); back = 0f }; return false }
            "puff_out" -> { blown = emptyList(); sitters.leave(true); for (l in lights) l.taper.light(false); sounds.play("breath", 0.8f, table.at) }
            "seance_out" -> { out = false; sitters.leave(); lifting = false; for (s in souls) s.here = false; for (l in lights) l.taper.light(false) }
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean { if (b.what == "join") { sitters.come(true); return true }; if (b.what != "kindle") return super.redo(b); for (l in lights) l.taper.light(true); return true }

    override fun rite(b: Beat, dt: Float): Boolean? = when (b.what) {
        "kindle" -> {
            val tips = (0..1).flatMap { k -> listOfNotNull(ctx.jointPos[k * Joint.N + Joint.tip(0)], ctx.jointPos[k * Joint.N + Joint.tip(1)]) }
            for (l in lights) if (!l.taper.lit) {
                val wick = table.world(Vector3(l.at.x, TALL + 0.012f, l.at.z))
                l.near = if (tips.any { dist(it, wick) < 0.05f }) l.near + dt else 0f
                if (l.near > 0.25f) kindle(l)
            }
            lights.all { it.taper.lit }
        }
        // Both hands flat on the table, and kept there: between Menu and Quit on one side and the edge on the other.
        "join" -> { sitters.come(); keep(b, dt) { p -> p.let { abs(it.x) < 0.30f && it.z in -0.34f..0.40f && it.y in -0.03f..0.12f } } }
        // Both hands lifted to about the height of the face.
        "raise" -> keep(b, dt) { p -> p.y + table.at.y > ctx.eye.y - 0.16f }
        else -> null
    }

    private fun keep(b: Beat, dt: Float, right: (Vector3) -> Boolean): Boolean {
        val palms = (0..1).mapNotNull { ctx.jointPos[it * Joint.N + Joint.PALM] }.map { table.local(it) }
        if (pinched.take()) faked = 10f
        faked = (faked - dt).coerceAtLeast(0f)
        val on = palms.size == 2 && palms.all(right) || faked > 0f
        if (on) { held += dt; working = 0.3f } else held = (held - dt * 0.7f).coerceAtLeast(0f)
        return (held > b.num("seconds", 5f)).also { if (it) { held = 0f; faked = 0f } }
    }

    private fun kindle(l: Light) { l.taper.light(true); sounds.play("flame", 0.6f, table.world(l.at)) }

    override fun auto(b: Beat, dt: Float): Boolean {
        when (b.what) {
            "kindle" -> lights.firstOrNull { !it.taper.lit }?.let { table.fakeHandAt(Vector3(it.at.x, TALL + 0.02f, it.at.z)) }
            "join" -> hands(0.05f, 0.04f, 0f)
            "raise" -> hands(ctx.eye.y - table.at.y - 0.10f, -0.02f, 1.2f)
            else -> return false
        }
        return true
    }
    /** Two stand-in hands over the table, palms at height [y]. */
    private fun hands(y: Float, z: Float, pitch: Float) {
        for (k in 0..1) ctx.fake[k] = (if (pitch > 0f) FakePose.palm(PARKED) else FakePose.open(PARKED)).also { it.yaw = table.yaw; it.pitch = pitch; it.wrist = table.world(Vector3(if (k == 0) -0.16f else 0.16f, y - 0.05f * sin(pitch), z + 0.05f)) }
        both = 0.5f
    }
    /** Seconds until the stand-in left hand is taken away again. */
    private var both = 0f

    /** A candle pinched from afar does the same as a hand: it lights, or for a while stands for both hands. */
    override fun pinch(e: Entity): Boolean {
        val l = lights.firstOrNull { it.taper.root == e } ?: return false
        if (!out) return false
        if (!l.taper.lit) kindle(l) else pinched.set()
        return true
    }

    override fun clear() {
        sitters.leave(true); out = false; blown = emptyList(); lifting = false; lift = 0f; dim = 0f; dark.level = 0f; held = 0f; near = 0f; nearer = 0f; faked = 0f
        for (s in souls) { s.here = false; s.seen = 0f }
        for (l in lights) { l.taper.out(); l.taper.root.move(PARKED) }
    }

    override fun update(dt: Float) {
        clock += dt; working -= dt
        if (blown.isNotEmpty()) { back += dt; blown.firstOrNull()?.let { if (back > 2.3f) { it.taper.light(true); blown = blown.drop(1); back -= 0.18f } } }
        if (both > 0f) { both -= dt; if (both <= 0f) ctx.fake[0] = null }
        dim = ease(dim, if (out) 0.62f else 0f, dt, 1.6f)
        dark.level = if (dim < 0.01f) 0f else dim
        dark.follow(ctx.eye)
        lift = ease(lift, if (lifting) 1f else 0f, dt, if (lifting) 1.8f else 0.35f)
        near = ease(near, nearer, dt, 3f)
        if (sitters.update(dt)) say("dont_look_${1 + looks++ % 3}")
        if (out) { val eye = table.local(ctx.eye); for (l in lights) {
            val p = Vector3(l.at.x, lift * (0.13f + 0.05f * sin(clock * 0.9f + l.k * 1.9f)), l.at.z)
            l.taper.root.move(p, yawQuat(lift * 0.5f * sin(clock * 0.5f + l.k)))
            l.taper.update(dt, p, eye, (if (souls.any { it.here }) 0.45f else held / 8f) * (1f - sitters.watched) - 0.9f * sitters.watched)
        } } else for (l in lights) l.taper.root.move(PARKED)
        walk(dt)
        paint()
    }

    private fun walk(dt: Float) {
        step += dt
        val keep = step > 0.05f
        if (keep) step = 0f
        for (s in souls) {
            if (!s.here) { s.seen = ease(s.seen, 0f, dt, 0.5f); continue }
            s.t += dt
            if (s.t < 0f) continue
            if (s.leaving != -1f) { s.leaving += dt; if (s.at.y > ctx.floor + 3.0f) { s.here = false; continue } }
            val up = s.leaving > 0.25f * SOULS
            val a = s.turn + s.t * 0.30f
            val r = 1.45f + 0.18f * sin(s.t * 0.4f + s.i) - near * 0.55f
            val to = when {
                up -> Vector3(ctx.eye.x + (s.at.x - ctx.eye.x) * 0.9f, ctx.floor + 4f, ctx.eye.z + (s.at.z - ctx.eye.z) * 0.9f)
                s.t < 2.2f -> table.world(Vector3(0.1f * sin(a), 0.45f, -0.30f))
                else -> Vector3(ctx.eye.x - sin(a) * r, ctx.eye.y - 0.06f + 0.16f * sin(s.t * 0.6f + s.i * 2f), ctx.eye.z - cos(a) * r)
            }
            s.v = (s.v + (to - s.at) * (dt * if (up) 1.6f else 2.2f)) * (1f - (2.3f * dt).coerceAtMost(0.9f))
            val l = s.v.len(); val most = if (up) 0.85f else 1.1f
            if (l > most) s.v = s.v * (most / l)
            var p = s.at + s.v * dt
            // Never in the face.
            val dx = p.x - ctx.eye.x; val dz = p.z - ctx.eye.z; val d = hypot(dx, dz)
            if (d < CLEAR && p.y > ctx.eye.y - 0.35f) { val k = CLEAR / d.coerceAtLeast(0.01f); p = Vector3(ctx.eye.x + dx * k, p.y, ctx.eye.z + dz * k) }
            s.at = p
            // Each of them is heard, from where it is, all the way round: one murmurs, one moans, one weeps.
            if (s.seen > 0.4f) around.presence("soul${s.i}", dt, VOICES[s.i % VOICES.size], 7.5f, 0.75f + 0.25f * near, 0.4f + 1.3f * s.i) { s.at }
            s.seen = ease(s.seen, if (up && p.y > ctx.floor + 2.2f) 0f else 1f, dt, 0.9f)
            if (keep || s.kept == 0) { System.arraycopy(s.trail, 0, s.trail, 3, (TRAIL - 1) * 3); s.kept = minOf(TRAIL, s.kept + 1) }
            s.trail[0] = p.x; s.trail[1] = p.y; s.trail[2] = p.z
        }
    }

    private fun paint() {
        smoke.begin(); veils.begin()
        smoke.eye(ctx.eye); veils.eye(ctx.eye)
        for (s in souls) if (s.seen > 0.02f && s.kept > 0) soul(s)
        sitters.shoulders(smoke, clock); sitters.mist(smoke)
        smoke.end(); veils.end()
    }

    /** A pale hood round a dark place where a face would be, a body that gives out below the chest, and what trails off it. */
    private fun soul(s: Soul) {
        val v = smooth(s.seen); val p = s.at
        val to = ctx.eye - p; val d = to.len().coerceAtLeast(0.1f)
        fun at(y: Float, back: Float, size: Float, n: Int, r: Float, g: Float, b: Float, a: Float, age: Float, side: Float = 0f) {
            smoke.color(r, g, b, a * v)
            smoke.puff(p.x - s.v.x * back + to.z / d * side, p.y + y, p.z - s.v.z * back - to.x / d * side, size, s.seed + 0.13f * n, age, 0.12f * clock * (if (n % 2 == 0) 1f else -1f) + s.i + n)
        }
        // From the hem up, so that the hood is drawn over the shoulders.
        at(-0.72f, 0.28f, 0.40f, 0, 0.09f, 0.11f, 0.14f, 0.45f, 0.40f)
        at(-0.46f, 0.16f, 0.50f, 1, 0.13f, 0.16f, 0.20f, 0.65f, 0.22f)
        at(-0.24f, 0.07f, 0.46f, 2, 0.18f, 0.22f, 0.27f, 0.80f, 0.10f, 0.07f)
        at(-0.24f, 0.07f, 0.46f, 3, 0.18f, 0.22f, 0.27f, 0.80f, 0.10f, -0.07f)
        at(0.03f, 0f, 0.42f, 4, 0.27f, 0.32f, 0.38f, 0.90f, 0.02f)
        // Where a face would be, nearer to the eye than the hood: deep, and deeper still where the mouth hangs open.
        smoke.color(0.004f, 0.005f, 0.008f, 0.95f * v)
        smoke.puff(p.x + to.x / d * 0.09f, p.y + 0.035f, p.z + to.z / d * 0.09f, 0.20f, s.seed + 0.7f, 0f, 0.2f * sin(clock + s.i))
        smoke.puff(p.x + to.x / d * 0.10f, p.y - 0.035f, p.z + to.z / d * 0.10f, 0.14f, s.seed + 0.9f, 0f, 0.2f * cos(clock + s.i))
        veils.color(0.30f, 0.36f, 0.43f, 0.42f * v)
        // Across the way it goes, so that the three strands lie side by side.
        val sx = to.z / d; val sz = -to.x / d
        if (s.kept > 3) for (j in -1..1) {
            for (q in 0 until s.kept) {
                val u = q.toFloat() / (TRAIL - 1); val w = j * 0.085f * (1f + u) + 0.04f * u * sin(clock * 2f - q * 0.45f + j * 2f + s.i)
                pts[q * 3] = s.trail[q * 3] + sx * w; pts[q * 3 + 1] = s.trail[q * 3 + 1] + (0.07f - 0.05f * abs(j)) + 0.10f * u; pts[q * 3 + 2] = s.trail[q * 3 + 2] + sz * w
            }
            veils.ribbon(pts, s.kept, 0.075f, s.seed + 0.17f * j, taper = STRAND, strength = STRAND, eaten = { k -> 0.25f + k * 0.7f })
        }
        for (j in 0..1) {
            val o = (j - 0.5f) * 0.20f
            Ribbons.tendril(pts, HEM, Vector3(p.x + sx * o, p.y - 0.22f, p.z + sz * o), Vector3(p.x + sx * o * 0.5f - s.v.x * 0.3f, p.y - 0.95f, p.z + sz * o * 0.5f - s.v.z * 0.3f), s.v * -0.06f, 0.04f, 0.8f, clock * 1.3f + j * 2.4f + s.i)
            veils.ribbon(pts, HEM, 0.10f, s.seed + 0.5f + 0.2f * j, strength = STRAND, eaten = { k -> 0.2f + k * 0.75f })
        }
    }

    private companion object {
        const val SOULS = 6
        /** What each is heard by. */
        val VOICES = listOf(listOf("moan", "voices"), listOf("voices", "wheeze"), listOf("weep"))
        /** Nothing where it leaves the smoke, full soon after, and thinning to the end. */
        val STRAND = Ribbons.Along { k -> smooth(k / 0.22f) * kotlin.math.sqrt(1f - k) }
        /** Two to the left of Koko and four to the right: where she stands, and sways, none of them does (she is up to 0.46 wide round x -0.17). */
        val PLACES = listOf(Vector3(-0.42f, 0f, -0.19f), Vector3(-0.43f, 0f, -0.31f), Vector3(0.09f, 0f, -0.33f), Vector3(0.21f, 0f, -0.32f), Vector3(0.32f, 0f, -0.26f), Vector3(0.39f, 0f, -0.16f))
        const val LIGHTS = 6
        const val TRAIL = 16
        const val HEM = 11
        /** From the foot of the ivory candle to the end of its wick, as tools/models/props.py makes it. */
        const val TALL = 0.104f
        const val CLEAR = 0.65f
    }
}
