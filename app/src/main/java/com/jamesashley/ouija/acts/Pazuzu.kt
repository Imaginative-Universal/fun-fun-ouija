package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.core.Approach
import com.jamesashley.ouija.core.Periphery
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.Prop
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The bronze from the trunk (tools/models/herself.py with the name pazuzu; one metre tall as made, feet at the origin).
 * He is larger when he is looked at again; and if he is looked at all the while, black smoke closes over him, pours across to
 * where he is to be, and thins about him there ([Pour]): never a cut. Awake he comes nearer slowly, in plain sight. [angle]: degrees of a point from the line of
 * sight. Places are in the root's frame.
 */
class Pazuzu(private val ctx: SceneContext, private val gentle: () -> Boolean, private val angle: (Vector3) -> Float) {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private val lights = List(2) { Shaders.params("Soft") { set("Color", Color4(1f, 0.42f, 0.08f, 1f)); set("Gain", 0f); set("Core", 0f) } }
    private var body: Prop? = null

    /** Where he stands at each size. */
    private var places: List<Vector3> = emptyList()
    private var size = -1
    private var want = -1
    private var waited = 0f
    private var age = 0f
    /** He has turned to look at the player. */
    private var faced = false
    /** Seconds since his eyes opened; negative: they are shut. */
    private var awake = -1f
    private var leaving = -1f
    private var taken = 0
    private var seat = Vector3(0f, 0f, 0f)
    private var from = PARKED
    private var away = 0f
    private var goal = 0f

    val here get() = size >= 0
    /** Which of [SIZES] he is. */
    val tall get() = size
    var mouth: Vector3? = null
        private set

    /** He comes in the flashes, leaning another way in each, and the last time his face is all there is. Then he is back where he stood. */
    val flicker = Flicker(ctx) { n -> thud(n) }
    var thud: (Int) -> Unit = {}
    private val eyes = ArrayList<Entity>()
    private var over = false
    /** What he does while the smoke is over him: [next] is the size he will be, and [eyes] says whether his eyes are seen to rise. */
    private val pour = Pour(gentle)
    private var next = -1
    private var rising = false
    /** 0..1 of the way his body has turned to where his head looks. */
    private var round = 0f
    private var landed = true
    private var turning = false
    /** He is on his way: the story waits for him. */
    val changing get() = pour.going
    /** The wind that brings the smoke, and what is heard in it: a sound, where, and how loud. */
    var blow: () -> Unit = {}
    var heard: (String, Vector3, Float) -> Unit = { _, _, _ -> }
    private val shroud = Shroud(ctx, "pazuzu", -34.5f, -31f)

    suspend fun load() {
        if (body != null) return
        val p = ctx.prop("pazuzu") ?: return
        root.addChild(p.root.place(Vector3(0f, 0f, 0f)))
        for ((l, at) in lights.zip(EYES)) l?.let { eyes += meshEntity("pazuzu-eye", it.material) {
            val w = 0.020f
            quadUv(Vector3(-w, -w, 0f), Vector3(w, -w, 0f), Vector3(w, w, 0f), Vector3(-w, w, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }.place(at, yawQuat(-HEAD)).also { e -> root.addChild(e) } }
        body = p
    }

    /** He is there, [n] sizes up, at the first of [at] for the smallest and so on. */
    fun stand(at: List<Vector3>, n: Int) { places = at; size = n; want = n; waited = 0f; awake = -1f; leaving = -1f; taken = 0; mouth = null; faced = false; round = 0f }

    /** He will be [n] sizes up once nobody is looking. */
    fun grow(n: Int) { if (here && n > want) { want = n.coerceAtMost(SIZES.size - 1); waited = 0f } }

    /** He is [n] sizes up at once, without the show. */
    fun be(n: Int) { if (here) { size = n.coerceAtMost(SIZES.size - 1); want = size; waited = 0f } }

    /** The smoke takes him, and leaves him [n] sizes up. If he has grown already, behind the player's back, it is only wind. */
    fun gutter(n: Int) {
        if (!here) return
        blow()
        val to = n.coerceAtMost(SIZES.size - 1)
        if (to <= size) return
        want = to
        hide(to, when (to) { 1 -> 3.0f; 2 -> 2.8f; else -> 4.4f }, to == SIZES.size - 1)
        when (to) { 1 -> heard("drag", places[0], 0.9f); else -> heard("bend", middle(), if (to == 2) 0.6f else 0.9f) }
        Log.i(Kit.TAG, "pazuzu: the smoke comes, and he is to be size $to")
    }

    private fun hide(to: Int, seconds: Float, eyes: Boolean) { next = to; rising = eyes; landed = false; pour.start(seconds) }

    fun wake() {
        if (!here) return
        if (pour.on) { pour.clear(); if (!landed) land() }
        awake = 0f; seat = ctx.eye; from = places[size]
        away = hypot(from.x - seat.x, from.z - seat.z); goal = away
        if (!gentle()) flicker.start(LEANS.size, 9)
    }
    /** One thing more is his, and he is nearer by it. */
    fun haul() { if (awake >= 0f) { taken++; goal = minOf(goal, Approach.metres(taken, gentle()) + 0.35f); heard("drag", at(), 0.6f) } }
    fun nearer() { if (awake >= 0f) { goal = (goal * 0.75f).coerceAtLeast(NEAREST); heard("drag", at(), 0.8f) } }
    fun banish() { if (here) leaving = 0f }
    fun clear() { size = -1; want = -1; awake = -1f; leaving = -1f; mouth = null; flicker.clear(); pour.clear(); round = 0f; landed = true; rising = false; root.move(PARKED) }

    fun update(dt: Float) {
        flicker.update(dt); pour.update(dt)
        val b = body ?: return
        if (!here) { shroud.draw(dt, ctx.eye, PARKED, 1f, 0f); return }
        age += dt
        if (leaving >= 0f) { leaving += dt; if (leaving > 2.5f) { clear(); return } }
        val unseen = angle(middle()) > Periphery.BLIND
        if (pour.on || flicker.on) waited = 0f
        else if (want > size) {
            waited += dt
            // If he is watched all the while, the smoke comes for him.
            if (unseen && waited > 0.4f) { next = size + 1; land() }
            else if (waited > PATIENCE) { blow(); hide(size + 1, 2.8f, false) }
        }
        // Awake, he comes on as slowly as a thing that heavy would, and turns more slowly than that.
        if (awake >= 0f && !flicker.on && away > goal) away = (away - dt * (if (gentle()) 0.10f else 0.16f)).coerceAtLeast(goal)
        if (awake >= 0f && !faced && (flicker.on && flicker.step > 0 || awake > 2f)) faced = true
        if (faced) round = if (flicker.on) 1f else (round + dt / 5f).coerceAtMost(1f)
        // How far he has come in the smoke. At the last his eyes open first, low down, and are shut again before it thins.
        val s = pour.since; val span = pour.span
        val k = if (landed) 0f else if (rising) smooth(((s - 0.7f) / (span - 1.4f)).coerceIn(0f, 1f)) else smooth((s / span).coerceIn(0f, 1f))
        val lid = if (pour.on && rising) smooth(((s - 0.1f) / 0.4f).coerceIn(0f, 1f)) * (1f - smooth(((s - span + 0.55f) / 0.4f).coerceIn(0f, 1f))) else 0f
        if (!landed && k >= 1f) land()
        val u0 = if (landed) 0f else k
        val p = if (u0 > 0f && next != size) at() + (places[next] - at()) * u0 + Vector3(0f, (if (size == 0) OVER_RIM else 0f) * sin(PI.toFloat() * u0), 0f) else at()
        val tall = if (u0 > 0f) SIZES[size] + (SIZES[next] - SIZES[size]) * u0 else SIZES[size]
        turning = lid > 0f
        val sink = if (leaving > 0f) leaving * leaving * 0.5f else 0f
        val big = size >= 2
        // The larger he is, the less light is on him.
        val f = (if (flicker.on && !flicker.last) 0.9f else if (big) 0.50f else 0.85f) * (1f + 0.05f * sin(age * 4.7f)) *
            // His raised arm may be nearer than the veil: he goes dark himself.
            flicker.light * (1f - smooth(pour.cover / 0.55f))
        val about = if (!big || flicker.on && !flicker.last) 0f else 1f - (leaving / 1.5f).coerceIn(0f, 1f)
        shroud.draw(dt, ctx.eye, p, if (pour.on) tall.coerceAtLeast(0.40f) else tall, maxOf(about, pour.cover), cover = pour.cover)
        // Black by the time the smoke is half over him, and then not there at all: only the smoke goes across.
        b.solid(1f - smooth((pour.cover - 0.6f) / 0.4f))
        b.skin.setBaseColor(Color4(f, f * 0.98f, f * 0.95f, 1f))
        val glow = if (awake < 0f) 0.75f * lid else (if (flicker.on && flicker.step > 0) 1f else smooth(awake / 6f)) * (0.9f + 0.1f * sin(age * 2.1f)) * (1f - (leaving / 1.5f).coerceIn(0f, 1f))
        if (awake >= 0f) awake += dt
        for (l in lights) { l?.set("Gain", (if (gentle()) 0.6f else 1.1f) * glow); l?.set("Core", glow) }
        val d = hypot(ctx.eye.x - p.x, ctx.eye.z - p.z).coerceAtLeast(0.1f)
        mouth = if (awake < 0f) null else Vector3(p.x + (ctx.eye.x - p.x) / d * 0.25f, p.y + tall * 0.80f - sink, p.z + (ctx.eye.z - p.z) / d * 0.25f)
        // In the dark between the flashes his eyes are all there is.
        val lone = flicker.on || turning
        if (lone != over) { over = lone; for (e in eyes) if (over) e.components.set(SortAsUIElementComponent(Flicker.OVER)) else e.components.remove(SortAsUIElementComponent::class.java) }
        val n = flicker.step
        if (flicker.on && n in 1 until LEANS.size) {
            val (near, lean) = LEANS[n]; val u = n / (LEANS.size - 1f)
            val far = (d * near).coerceAtLeast(0.95f); val yaw = atan2(ctx.eye.x - p.x, ctx.eye.z - p.z) + HEAD
            // His head is put where it is to be, and the rest of him hangs from that.
            val hx = ctx.eye.x + (p.x - ctx.eye.x) / d * far; val hz = ctx.eye.z + (p.z - ctx.eye.z) / d * far
            val hy = p.y + tall * 0.834f + (ctx.eye.y + 0.04f - p.y - tall * 0.834f) * u
            val l = tall * 0.834f
            root.move(Vector3(hx + sin(lean) * cos(yaw) * l, hy - cos(lean) * l, hz - sin(lean) * sin(yaw) * l), yawQuat(yaw) * Quat(Z_AXIS, lean), tall)
            return
        }
        root.move(Vector3(p.x, p.y - sink, p.z), yawQuat(atan2(ctx.eye.x - p.x, ctx.eye.z - p.z) + HEAD * smooth(round)), tall)
    }

    /** What was to change has changed. */
    private fun land() {
        val grew = next > size
        size = next; landed = true; waited = 0f
        if (awake >= 0f) { faced = true } else from = places[size]
        if (pour.on) heard("pound", at(), if (!grew) 0.35f else if (size >= 3) 0.9f else if (size == 2) 0.6f else 0.3f)
        Log.i(Kit.TAG, "pazuzu: size $size, %.1f m away, ${if (pour.on) "in the smoke" else "unseen"}".format(hypot(at().x - ctx.eye.x, at().z - ctx.eye.z)))
    }

    private fun at(): Vector3 {
        if (awake < 0f) return places[size]
        val dx = from.x - seat.x; val dz = from.z - seat.z; val l = hypot(dx, dz).coerceAtLeast(0.1f)
        return Vector3(seat.x + dx / l * away, from.y, seat.z + dz / l * away)
    }
    /** Where he is heard from while the player may look at him; null when he is gone, or on his way in the smoke. */
    val chest: Vector3? get() = if (here && leaving < 0f && !pour.on && !flicker.on) middle() else null
    val woken get() = awake >= 0f
    private fun middle(): Vector3 { val p = at(); return Vector3(p.x, p.y + SIZES[size] * 0.6f, p.z) }

    companion object {
        /** How tall he is in the trunk, beside it, as tall as a person sitting, and at the last. */
        val SIZES = floatArrayOf(0.24f, 0.82f, 1.35f, 2.35f)
        private const val NEAREST = 0.95f
        /** In each flash: how much of the way off he still is, and how far he leans. The first is as he stood. */
        private val LEANS = listOf(1f to 0f, 0.80f to 0.32f, 0.95f to -0.45f, 0.62f to 0.55f, 0.40f to -0.38f)
        /** Seconds he will wait for the player to look away, before the smoke has to come. */
        private const val PATIENCE = 12f
        /** How high he is carried to clear the rim of the trunk. */
        private const val OVER_RIM = 0.42f
        /** His head is turned this far from his body (radians): he looks past the player, until he is awake. */
        private const val HEAD = 0.785f
        /** In front of his sockets, on the model one metre tall (measured on shots/pazuzu_heads.png). */
        private val EYES = listOf(Vector3(-0.087f, 0.834f, 0.021f), Vector3(-0.001f, 0.834f, 0.065f))
    }
}
