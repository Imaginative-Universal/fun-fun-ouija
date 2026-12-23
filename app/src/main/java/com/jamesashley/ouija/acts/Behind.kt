package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Relief
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The third playthrough's other place: behind the glass. A tall mirror stands in the room; then the player is on its far
 * side, where their own walls stand the wrong way round, grey, and the ash falls upward. The room in the mirror is not theirs: it
 * is one of the last ones', who still sits there at a board with nobody in the other chair; once the player is through, the
 * light has gone over to him. The place is a picture with depth (tools/art/sitter.py), and she stands on its floor. She is only ever in the glass: the mirror itself comes nearer, and never while it is
 * watched. [angle]: degrees of a point from the line of sight. [alone]: nobody else should be here but her.
 */
class Behind(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, ghosts: Ghosts,
             private val gentle: () -> Boolean, private val angle: (Vector3) -> Float, private val alone: () -> Unit) : Act() {
    private val ghosts = ghosts
    private val edge = FloatArray(72) { i -> outline(TAU * i / 72) }
    private val mirror = Breach(ctx.root, PARKED, Quat.identity(), 1f, 0, edge)
    private val grey = Entity().also { mirror.world.addChild(it.place(Vector3(0f, 0f, 0f))) }
    private val warm = Entity().also { mirror.world.addChild(it.place(PARKED)) }
    private val her = ghosts.film(TALL, -28f)?.also { mirror.world.addChild(it.entity) }
    private val shroud = Shroud(ctx, "behind", -28.5f, -27.5f, mirror.world)
    private val dark = Dimmer(ctx.root, 1.6f, Color4(0.030f, 0.036f, 0.042f, 1f))
    private val c = Vector3(0f, 1.4f, 0f)
    private val half = Vector3(6f, 4f, 6f)
    private val lines = Ribbons(WALLS * 7 * (SEG - 1), c, half, "behind-walls")
    private val ash = Motes(ASH, c, half, "behind-ash")
    private val pts = FloatArray(SEG * 3)

    private var out = false
    private var rise = 0f
    private var taken = 0f
    private var goal = 0f
    private var away = FAR
    private var awayGoal = FAR
    /** How near the glass she stands, 0 the far wall .. 1 against it. */
    private var near = 0f
    private var nearGoal = 0f
    private var heading = 0f
    private var seat = Vector3(0f, 0f, 0f)
    private var awake = false
    private var bills = 0
    private var held = 0f
    private var fake = 0f
    private var waited = 0f
    private var clock = 0f
    private var forgetting = -1f

    init {
        mirror.root.addChild(meshEntity("behind-frame", PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.11f, 0.075f, 0.045f, 1f)); setRoughness(0.5f); setMetallic(0.5f); setCullingMode(MaterialCullingMode.NONE)
        }) {
            for (i in edge.indices) {
                fun p(k: Int, o: Float, z: Float): Vector3 { val t = TAU * (k % 72) / 72; val r = edge[k % 72] + o; return Vector3(cos(t) * r, sin(t) * r, z) }
                quad(p(i, -0.006f, 0.008f), p(i, 0.035f, 0.035f), p(i + 1, 0.035f, 0.035f), p(i + 1, -0.006f, 0.008f))
                quad(p(i, 0.035f, 0.035f), p(i, 0.075f, 0.004f), p(i + 1, 0.075f, 0.004f), p(i + 1, 0.035f, 0.035f))
                quad(p(i, 0.075f, 0.004f), p(i, 0.070f, -0.04f), p(i + 1, 0.070f, -0.04f), p(i + 1, 0.075f, 0.004f))
            }
        })
        ctx.wear(lines.mesh, Shaders.params("Flow") { set("Speed", 0.06f); set("Scale", 4f); set("Warp", 0.12f); set("Core", 0.25f) }?.material, -60f)
        ctx.wear(ash.mesh, Shaders.params("Mote")?.material, -39f)
    }

    private var hung = false
    /** The one who sits there: a piece of the room's picture that moves, laid over it. One skin, drawn in both rooms. */
    private val last = ghosts.film(1f, -29f)
    private var sits = false
    private var sat = 0f
    /** What is seen in the glass: the same room twice, by its own lamp, and grey and the other way round. */
    private suspend fun hang() {
        if (hung) return
        hung = true
        val place = withContext(Dispatchers.IO) { runCatching { Relief.read(ctx.context, "breach/room") }.onFailure { Log.w(Kit.TAG, "behind: no room ($it)") }.getOrNull() }
        ghosts.fetch(listOf(LAST)); last?.let { if (ghosts.has(LAST)) it.wear(LAST) }
        for ((into, n) in listOf(warm to "parlour", grey to "parlour_grey")) {
            val t = withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/$n.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onFailure { Log.w(Kit.TAG, "behind: no $n ($it)") }.getOrNull() ?: continue
            val m = flat().apply { setBaseColorTexture(t) }; val turned = into === grey
            val shape = place?.mesh("behind-$n", flip = turned)
            into.addChild(if (shape != null) ModelEntity(shape, m).place(Vector3(0f, 0f, 0f)) else meshEntity("behind-$n", m) { card(6.6f, 4.8f, 0f, 0.1f, -3.2f) })
            if (last != null && ghosts.has(LAST)) place?.mesh("behind-last-$n", PART, turned, 0.012f, EYE)?.let { s ->
                into.addChild(ModelEntity(s, last.skin.material).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-29f)) })
            }
            delay(16)
        }
    }

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 3 && lesson >= 4) { hang() } }

    override val mouth: Vector3? get() = if (!awake) null else mid().let { m -> Vector3(m.x + (ctx.eye.x - m.x) * 0.06f, m.y + 0.35f, m.z + (ctx.eye.z - m.z) * 0.06f) }
    override val within get() = if (taken > 0.5f) 2.2f else null

    private fun mid() = Vector3(seat.x - sin(heading) * away, ctx.floor + MID, seat.z - cos(heading) * away)

    /** The mirror comes to 0.9 m: her words, as wide as they are, stay a hand's breadth before the glass and its frame. */
    override fun clear(p: Vector3): Float {
        if (!out) return 1f
        val m = mid(); val nx = ctx.eye.x - m.x; val nz = ctx.eye.z - m.z; val d = kotlin.math.hypot(nx, nz).coerceAtLeast(0.01f)
        // How far the words come out of the eye toward the mirror's plane, their far edge included; they face the player, and lean against it when they are aside.
        val dx = p.x - ctx.eye.x; val dz = p.z - ctx.eye.z; val deep = -(dx * nx + dz * nz) / d; val aside = abs(dx * nz - dz * nx) / d
        val far = deep + WORDS * aside / kotlin.math.hypot(dx, dz).coerceAtLeast(0.01f)
        return if (far <= d - ROOM) 1f else ((d - ROOM) / far).coerceIn(0.45f, 1f)
    }

    override fun began(l: Lesson) {
        val through = l.beats.any { it.what == "behind" }
        forgetting = -1f
        if (!through && l.beats.none { it.what == "tall_glass" }) { clear(); return }
        seat = ctx.eye; heading = table.yaw - 0.42f; awake = false; bills = 0; held = 0f
        sits = through; sat = if (through) 1f else 0f
        if (through) { stand(); taken = maxOf(taken, 0.98f); goal = 1f }
    }

    private fun stand() {
        ctx.scope.launch { hang() }
        out = true; away = FAR; awayGoal = FAR; near = 0f; nearGoal = 0f
        her?.let { it.gain = 0.52f; it.soft = gentle() }
        mirror.open()
    }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "tall_glass" -> { stand(); rise = 0f; sounds.play("creak", 0.8f, mid()) }
            "behind" -> {}
            "last_one" -> { sits = true; around.play("whisper", mid(), 0.3f) }
            "through" -> { goal = b.num("to", 1f); sounds.play("breath", if (gentle()) 0.4f else 0.8f); around.play("voices", mid(), 0.4f) }
            "her_near" -> { nearGoal = b.num("to", 0.5f); waited = 0f }
            "her_wake" -> { awake = true; nearGoal = 1f; waited = 0f; alone(); sounds.play("breath", if (gentle()) 0.5f else 1f, mid()) }
            // The game does its own part of these as well.
            "collect" -> { if (awake) { bills++; awayGoal = (FAR - 0.24f * bills).coerceAtLeast(if (gentle()) 1.25f else 0.98f); waited = 0f }; return false }
            "nearer" -> { if (awake) { awayGoal = (awayGoal * 0.88f).coerceAtLeast(if (gentle()) 1.2f else 0.90f); waited = 0f }; return false }
            "forget" -> { forgetting = 0f; return false }
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean {
        if (b.what == "look_away") nearGoal = (nearGoal + 0.25f).coerceAtMost(1f) else if (!super.redo(b)) return false
        near = nearGoal; taken = goal; away = awayGoal; if (sits) sat = 1f
        return true
    }

    /** Done with the eyes alone: looking right away from her for a while, or meeting her eyes and not looking away. */
    override fun rite(b: Beat, dt: Float): Boolean? {
        val a = angle(mid())
        val on = when (b.what) {
            "look_away" -> a > 48f || fake > 0.5f
            "look_at" -> a < 20f || fake > 0.5f
            else -> return null
        }
        held = if (on) held + dt else (held - dt * 0.5f).coerceAtLeast(0f)
        if (held < b.num("seconds", 4f)) return false
        held = 0f; fake = 0f
        if (b.what == "look_away") { nearGoal = (nearGoal + 0.25f).coerceAtMost(1f); near = nearGoal; around.play("steps", mid(), if (gentle()) 0.25f else 0.5f) }
        Log.i(Kit.TAG, "behind: ${b.what} done, she is at $near")
        return true
    }
    override fun auto(b: Beat, dt: Float): Boolean { if (b.what != "look_away" && b.what != "look_at") return false; fake += dt; return true }
    override val atWork get() = held > 0.2f

    override fun clear() {
        out = false; taken = 0f; goal = 0f; awake = false; forgetting = -1f; dark.level = 0f; rise = 0f; held = 0f
        mirror.close(); mirror.root.move(PARKED); her?.hide()
    }

    override fun update(dt: Float) {
        clock += dt
        mirror.update(dt)
        if (forgetting >= 0f) {
            val was = forgetting; forgetting += dt
            if (was < 1f && forgetting >= 1f) { awake = false; nearGoal = 0f; near = 0f; awayGoal = FAR; away = FAR }
            if (was < 4.4f && forgetting >= 4.4f) goal = 0f
            if (forgetting > 10.5f) { clear(); draw(); return }
        }
        taken += (goal - taken).coerceIn(-dt * 0.22f, dt * 0.14f)
        dark.follow(ctx.eye); dark.level = if (taken < 0.01f) 0f else 0.80f * smooth(taken)
        if (!out) { draw(); return }
        rise = ease(rise, 1f, dt, 0.6f)
        // Like everything else here, neither she nor the mirror is ever seen to move.
        waited += dt
        if (angle(mid()) > 40f && waited > 0.4f || waited > PATIENCE) {
            if (near != nearGoal || away != awayGoal) Log.i(Kit.TAG, "behind: she is at $nearGoal, the mirror %.2f m away".format(awayGoal))
            near = nearGoal; away = awayGoal; waited = 0f
        }
        val m = mid()
        mirror.root.move(m, yawQuat(atan2(ctx.eye.x - m.x, ctx.eye.z - m.z)), smooth(rise).coerceAtLeast(0.001f))
        // Once the player is through it, the glass shows what they left.
        val over = taken > 0.6f && !awake && near < 0.2f
        grey.move(if (over) PARKED else Vector3(0f, 0f, 0f)); warm.move(if (over) Vector3(0f, 0f, 0f) else PARKED)
        // He comes as slowly as something the eyes have got used to. In the grey he is no lighter than the room is.
        sat += ((if (sits) 1f else 0f) - sat).coerceIn(-dt * 0.5f, dt * 0.22f)
        last?.let { l -> l.rate = 5f; l.soft = true; l.opacity = if (l.name == LAST) smooth(sat) else 0f; l.gain = if (over) 0.95f else 0.34f; l.update(dt) }
        her?.let { h ->
            // Her pictures may come after the lesson has begun. Until then there is nobody, and never somebody else; nor is
            // she in the room the player has left, which is empty.
            if (h.name != HER && ghosts.has(HER)) h.wear(HER)
            h.opacity = if (h.name == HER && !over) 1f else 0f
            // Round the table and not through it: behind him, beside him, before it, at the glass. Only there does she stoop.
            val q = near * 4f; val i = q.toInt().coerceIn(0, 3); val u = q - i
            val at = Vector3(STANDS[i].x + (STANDS[i + 1].x - STANDS[i].x) * u, -MID + (ctx.eye.y - ctx.floor - TALL * 0.92f).coerceIn(-0.6f, 0f) * smooth((near - 0.6f) / 0.4f), STANDS[i].z + (STANDS[i + 1].z - STANDS[i].z) * u)
            h.entity.move(Vector3(at.x + 0.008f * sin(clock * 0.5f), at.y, at.z)); h.update(dt)
            shroud.draw(dt, Vector3(0f, 0.4f, 1.6f), at, TALL, h.opacity)
            // She hums and clicks her tongue in there; the nearer, the louder.
            if (h.opacity > 0f && rise > 0.6f) around.presence("lilith", dt, listOf("hum", "click"), 6.5f, 0.45f + 0.5f * near) { mid() }
        }
        draw()
    }

    /** The player's own walls, turned about the line from the chair to the table: left for right. */
    private fun draw() {
        lines.begin(); ash.begin(); lines.eye(ctx.eye)
        val k = smooth((taken - 0.15f) / 0.7f)
        if (k > 0.01f) {
            val fx = -sin(table.yaw); val fz = -cos(table.yaw); val ox = table.at.x; val oz = table.at.z
            fun turned(x: Float, z: Float): Pair<Float, Float> { val dx = x - ox; val dz = z - oz; val f = dx * fx + dz * fz; return (ox + 2f * f * fx - dx) to (oz + 2f * f * fz - dz) }
            for ((i, w) in ctx.walls.spans(ctx.root).sortedByDescending { it.width }.take(WALLS).withIndex()) {
                val (ax, az) = turned(w.base.x - w.along.x * w.width / 2, w.base.z - w.along.z * w.width / 2)
                val (bx, bz) = turned(w.base.x + w.along.x * w.width / 2, w.base.z + w.along.z * w.width / 2)
                val lo = ctx.floor + 0.02f; val hi = ctx.floor + 2.45f
                fun run(x0: Float, y0: Float, z0: Float, x1: Float, y1: Float, z1: Float, wide: Float, a: Float, n: Int) {
                    for (q in 0 until SEG) { val u = q / (SEG - 1f); pts[q * 3] = x0 + (x1 - x0) * u; pts[q * 3 + 1] = y0 + (y1 - y0) * u + 0.006f * sin(clock * 0.4f + u * 1.7f + i + n); pts[q * 3 + 2] = z0 + (z1 - z0) * u }
                    // Smudged, like a drawing half rubbed out: thin bright lines looked like a wire model.
                    lines.color(0.13f, 0.15f, 0.165f, a * k); lines.ribbon(pts, SEG, wide * 2.6f, i * 0.21f + n * 0.37f, taper = Ribbons.ONE, eaten = { u -> 0.42f + 0.10f * sin(u * 3.1f + i) })
                }
                run(ax, lo, az, bx, lo, bz, 0.05f, 0.65f, 0); run(ax, hi, az, bx, hi, bz, 0.05f, 0.55f, 1)
                run(ax, lo, az, ax, hi, az, 0.04f, 0.55f, 2); run(bx, lo, bz, bx, hi, bz, 0.04f, 0.55f, 3)
                // The marks where pictures hung.
                for (n in 0..2) { val u = 0.2f + 0.3f * n; val y = 1.15f + 0.3f * ((i + n) % 2); val v = u + 0.13f; run(ax + (bx - ax) * u, ctx.floor + y, az + (bz - az) * u, ax + (bx - ax) * v, ctx.floor + y, az + (bz - az) * v, 0.10f, 0.20f, 4 + n) }
            }
            for (i in 0 until ASH) {
                val s = (i * 0.618f) % 1f; val t = (i * 0.377f) % 1f; val a = TAU * ((i * 0.271f) % 1f); val r = 0.7f + 1.9f * t
                val y = (clock * (0.030f + 0.030f * s) + s * 5f).let { it - floor(it) }
                val b = 0.30f * k * sin(y * 3.14159f)
                ash.color(0.62f * b, 0.66f * b, 0.70f * b)
                ash.mote(ctx.eye.x + sin(a + 0.1f * sin(clock * 0.2f + i)) * r, ctx.floor + 2.5f * y, ctx.eye.z + cos(a) * r, 0.007f + 0.006f * t, ctx.eye.x, ctx.eye.y, ctx.eye.z)
            }
        }
        lines.end(); ash.end()
    }

    private companion object {
        const val HALF_W = 0.36f
        const val HALF_H = 0.86f
        /** The middle of the mirror above the floor. */
        const val MID = 1.05f
        const val TALL = 1.95f
        const val FAR = 1.95f
        const val WALLS = 12
        const val SEG = 7
        const val ASH = 150
        const val PATIENCE = 12f
        /** Half as wide as her words are, metres, and how far before the glass they stay. */
        const val WORDS = 0.22f
        const val ROOM = 0.13f
        const val HER = "lilith"
        const val LAST = "sitter"
        /** Where he is in the room's picture, and where it was taken from: tools/art/sitter.py's BOX, HIGH - MID and AWAY. */
        val PART = floatArrayOf(596f / 1408, 340f / 1024, 1006f / 1408, 955f / 1024)
        val EYE = Vector3(0f, 0.30f, 1.95f)
        /** Where she stands in that room at each quarter of the way to the glass. */
        val STANDS = listOf(Vector3(0.42f, 0f, -2.15f), Vector3(0.52f, 0f, -1.55f), Vector3(0.36f, 0f, -0.95f), Vector3(0.16f, 0f, -0.55f), Vector3(0f, 0f, -0.28f))

        fun outline(a: Float): Float {
            val n = if (sin(a) > 0f) 2.4f else 10f
            return ((abs(cos(a)) / HALF_W).pow(n) + (abs(sin(a)) / HALF_H).pow(n)).pow(-1f / n)
        }
    }
}
