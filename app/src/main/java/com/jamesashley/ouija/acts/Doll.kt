package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakeHand
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.SegFont
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.upTo
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A poppet, and three pins. The player is asked to think of somebody they do not like; it sews itself a face, and each pin
 * is answered by a cry that is nearer than the last. Then it turns over, and it is the player's own name that is stitched
 * on its back. The pins can be left alone: then it is only taken away. What was done is remembered as "pins" (how many)
 * and "pin1".."pin3" (where), and comes up on the backs of the hands in the next lesson. In the fourth playthrough it
 * sits on a real chair of the room until it has been seen.
 *
 * The model is generated (tools/models/herself.py, "poppet"): feet at the origin, facing +z, [TALL] high.
 */
class Doll(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, private val gentle: () -> Boolean,
           private val angle: (Vector3) -> Float, private val name: () -> String, private val facts: () -> MutableMap<String, String>, private val say: (String) -> Boolean) : Act() {
    private val doll = Entity().place(PARKED).also { table.root.addChild(it) }
    private val thread = DynLines(420, Vector3(0f, TALL / 2, 0f), Vector3(0.2f, 0.2f, 0.2f), "doll-thread")
    private val once = Mutex()
    private var loaded = false

    /** [tip] and [dir] (toward its head) are in the table's frame until it is [stuck], and then in the doll's. */
    private inner class Pin(val n: Int, bead: Color4) {
        val e = Entity().place(PARKED)
        val rest = Vector3(0.150f + 0.012f * (n % 2), 0f, 0.130f - 0.045f * n)
        var tip = rest; var dir = Vector3(0.10f - 0.12f * n, 1f, 0.12f * n - 0.05f).normalized(); val lean = dir
        var stuck = false; var hand = -1; var flight = -1f; var from = rest; var spot = SPOTS[n]
        init {
            val steel = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(Color4(0.75f, 0.76f, 0.80f, 1f)); setMetallic(1f); setRoughness(0.22f) }
            val glass = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(bead); setMetallic(0f); setRoughness(0.12f) }
            e.addChild(meshEntity("pin", steel) { rod(Vector3(0f, 0f, 0f), Vector3(0f, LONG, 0f), 0.0014f) })
            e.addChild(ModelEntity(MeshResource.createSphere(0.0055f), glass).place(Vector3(0f, LONG, 0f)))
            pickable(e, Vector3(0.05f, 0.14f, 0.05f))
            table.root.addChild(e)
        }
        val head get() = tip + dir * LONG
        /** Where it is seen: it comes to the fingers, and goes back to the table, quickly but not in a jump. */
        var shown = rest
    }
    private val pins = listOf(Color4(0.42f, 0.01f, 0.01f, 1f), Color4(0.02f, 0.02f, 0.03f, 1f), Color4(0.70f, 0.66f, 0.55f, 1f)).mapIndexed { i, c -> Pin(i, c) }

    private var out = false
    private var size = 0f
    private var sewn = -1f
    private var flip = -1f
    private var twitch = 0f
    private var idle = 0f
    /** How many pins she has asked for by now. One can be picked up before that, but does not go in. */
    private var asked = 0
    /** Where a pin was put that nobody asked for: what she will say of it, for which pin, in how many seconds; and what she has said. */
    private var remark: String? = null
    private var remarkOn = 0
    private var remarkIn = 0f
    private val remarked = HashSet<String>()
    private var busyHand = 0f
    private var fake = 0f
    private var clock = 0f
    private var blank = true

    private val blood = Puffs(60, Vector3(0f, 1.2f, 0f), Vector3(4f, 2.5f, 4f), "doll-pricks")
    private var pricks = -1f
    private var dry = true

    private var seat: Vector3? = null
    private var seen = 0f

    init {
        doll.addChild(ModelEntity(thread.mesh, flat()).place(Vector3(0f, 0f, 0f)))
        ctx.wear(blood.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0f) }?.material, -8f)
    }

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 2 && lesson == 4 || run == 4 && lesson == 3) load() }

    private suspend fun load() = once.withLock {
        if (loaded) return@withLock
        val p = ctx.prop("poppet") ?: return@withLock
        doll.addChild(p.root.place(Vector3(0f, 0f, 0f)))
        loaded = true
    }

    override fun began(l: Lesson) { clear(); if (l.beats.any { it.what == "doll_in" || it.what == "doll_sit" }) ctx.scope.launch { load() } }
    override fun busy(b: Beat) = b.what == "doll_in" && !loaded || b.what == "doll_turn" && flip in 0f..FLIP
    override val atWork get() = busyHand > 0f

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "doll_in" -> { out = true; for (p in pins) { reset(p); facts().remove("remark${p.n + 1}") }; sounds.play("thump", 0.35f, table.world(AT)) }
            "doll_face" -> { sewn = 0f; around.play("scratch", table.world(AT), 0.25f) }
            "doll_turn" -> { flip = 0f; sounds.play("page", 0.5f, table.world(AT)) }
            "doll_out" -> out = false
            "cry" -> cry(b.num("n", 1f).toInt())
            "pricks" -> { pricks = 0f; Log.i(Kit.TAG, "doll: ${facts()["pins"]} marks on the hand") }
            "doll_sit" -> sit()
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean {
        when (b.what) {
            "doll_in" -> { perform(b); size = 1f }
            "doll_face" -> sewn = 99f
            "doll_turn" -> flip = FLIP + 0.1f
            "pin" -> facts()["pin${b.num("n").toInt()}"]?.split(",")?.let { q -> pins[b.num("n").toInt() - 1].let { p -> p.stuck = true; p.tip = Vector3(q[0].toFloat(), q[1].toFloat(), front(q[0].toFloat(), q[1].toFloat()) - DEEP); p.dir = IN } }
            else -> return super.redo(b)
        }
        return true
    }

    private fun reset(p: Pin) { p.stuck = false; p.hand = -1; p.flight = -1f; p.tip = p.rest; p.dir = p.lean; p.shown = p.rest }

    /** Whoever it is, they are nearer each time: a house or two away; the other side of a wall; and then it is the player's own voice. */
    private fun cry(n: Int) {
        val k = if (gentle()) 0.45f else 1f
        fun off(a: Float, d: Float, up: Float) = (ctx.yaw + a).let { h -> Vector3(ctx.eye.x - sin(h) * d, ctx.eye.y + up, ctx.eye.z - cos(h) * d) }
        when (n) {
            1 -> around.play("cryfar", off(2.1f, 5.5f, 0.3f), 0.75f * k)
            2 -> around.play("crynear", off(-1.9f, 2.4f, 0f), 0.9f * k)
            else -> around.play("gasp", off(0f, 0.10f, -0.09f), k)
        }
        twitch = 1f
    }

    // ---------------------------------------------------------------- where things are
    private val turned get() = if (flip < 0f) 0f else smooth(flip / FLIP)
    /** A point of the doll in the table's frame: it lies on its back with its head away from the player and a little raised, and turns over about its length. */
    private fun lies(p: Vector3): Vector3 {
        val a = PI.toFloat() * turned; val c = cos(a); val s = sin(a)
        val x = p.x * c + p.z * s; val z = -p.x * s + p.z * c
        return Vector3(AT.x + x, AT.y + high + p.y * UP_S + z * UP_C, AT.z + TALL / 2 - p.y * UP_C + z * UP_S)
    }
    private val high get() = THICK + 0.055f * sin(PI.toFloat() * turned) + 0.012f * turned
    private fun lay(d: Vector3): Vector3 { val o = lies(Vector3(0f, 0f, 0f)); return lies(d) - o }
    /** And back, while it lies on its back. */
    private fun model(q: Vector3): Vector3 { val y = q.y - AT.y - THICK; val z = q.z - AT.z - TALL / 2; return Vector3(q.x - AT.x, y * UP_S - z * UP_C, y * UP_C + z * UP_S) }
    /** How far out its front is there: head, legs, the one arm and the other, body. */
    private fun front(x: Float, y: Float) = when { y > 0.147f -> 0.021f; y < 0.065f -> 0.014f; x < -0.041f -> 0.012f; x > 0.041f -> 0.005f; else -> 0.028f }
    private fun inside(p: Vector3): Boolean = p.y in 0.004f..TALL && when {
        p.y > TALL * 0.70f -> hypot(p.x, p.y - HEAD) < 0.034f
        p.y > TALL * 0.48f -> abs(p.x) < 0.085f
        p.y > TALL * 0.30f -> abs(p.x) < 0.042f
        else -> abs(p.x) < 0.055f
    }

    // ---------------------------------------------------------------- the pins
    override fun rite(b: Beat, dt: Float): Boolean? {
        if (b.what != "pin") return null
        val n = b.num("n", 1f).toInt()
        asked = maxOf(asked, n)
        if (pins.count { it.stuck } >= n) { idle = 0f; return true }
        idle += dt
        if (busyHand > 0f || pins.any { it.flight >= 0f }) idle = minOf(idle, WAIT - 6f)
        if (idle > WAIT) { idle = 0f; Log.i(Kit.TAG, "doll: the pin was left alone"); return true }
        return false
    }

    private fun hold(p: Pin) {
        for (k in 0..1) {
            val t = ctx.jointPos[k * Joint.N + Joint.THUMB_TIP] ?: continue; val i = ctx.jointPos[k * Joint.N + Joint.tip(0)] ?: continue
            val gap = (t - i).len(); val mid = table.local((t + i) * 0.5f)
            if (p.hand < 0) {
                if (gap > 0.030f || pins.any { it.hand == k } || (mid - p.head).len() > 0.05f && (mid - p.tip).len() > 0.05f) continue
                p.hand = k; p.flight = -1f; sounds.play("card", 0.25f)
            }
            if (p.hand != k) continue
            busyHand = 0.5f
            if (gap > 0.048f) { p.hand = -1; p.tip = p.rest; p.dir = p.lean; return }
            val w = ctx.jointPos[k * Joint.N + Joint.WRIST]?.let { table.local(it) } ?: mid
            val back = Vector3(w.x - mid.x, 0f, w.z - mid.z).let { val l = it.len(); if (l < 0.02f) Vector3(0f, 0f, 0f) else it * (0.45f / l) }
            p.dir = (UP + back).normalized(); p.tip = mid - p.dir * (LONG * 0.92f)
            val m = model(p.tip)
            if (m.z < front(m.x, m.y) && m.z > -0.05f && inside(m) && pins.count { it.stuck } < asked) stick(p, m)
        }
        if (p.hand >= 0 && ctx.jointPos[p.hand * Joint.N + Joint.THUMB_TIP] == null) { p.hand = -1; p.tip = p.rest; p.dir = p.lean }
    }

    private fun stick(p: Pin, m: Vector3) {
        // The table's up is, nearly, the doll's front.
        val d = p.dir; p.dir = Vector3(d.x, d.y * UP_S - d.z * UP_C, d.y * UP_C + d.z * UP_S).normalized()
        p.tip = Vector3(m.x, m.y, front(m.x, m.y) - DEEP); p.stuck = true; p.hand = -1; p.flight = -1f
        val n = pins.count { it.stuck }
        facts()["pins"] = "$n"; facts()["pin$n"] = "%.3f,%.3f".format(java.util.Locale.ROOT, m.x, m.y)
        twitch = 1f; ctx.fake[1] = null; fake = 0f
        sounds.play("thump", 0.3f, table.world(AT))
        Log.i(Kit.TAG, "doll: pin $n at (%.3f, %.3f)".format(m.x, m.y))
        // In the head, or lower than anybody should: she has something to say about that, each thing once.
        val head = m.y > 0.147f; val groin = m.y in 0.055f..0.082f && abs(m.x) < 0.022f
        if (head || groin) (if (head) listOf("cruel", "much") else listOf("much", "cruel")).firstOrNull { it !in remarked }?.let { remarked += it; remark = "r2_l5_$it"; remarkOn = n; remarkIn = 1.9f }
    }

    /**
     * A pin that is looked at and pinched comes to the fingers, and is the player's to push in: that pinch is how they take
     * hold of it. Only where no hand is seen (a controller) does it go in by itself.
     */
    override fun pinch(e: Entity): Boolean {
        val p = pins.firstOrNull { it.e == e && !it.stuck } ?: return false
        if (!out || p.hand >= 0) return false
        val near = (0..1).mapNotNull { k ->
            val t = ctx.jointPos[k * Joint.N + Joint.THUMB_TIP]; val i = ctx.jointPos[k * Joint.N + Joint.tip(0)]
            if (t == null || i == null) null else k to (t - i).len()
        }
        if (near.isNotEmpty()) {
            val (k, gap) = near.minBy { it.second }
            if (gap < 0.045f && pins.none { it.hand == k }) { p.hand = k; p.flight = -1f; sounds.play("card", 0.25f); Log.i(Kit.TAG, "doll: a pin is taken up") }
        } else if (pins.count { it.stuck } < asked && pins.none { it.flight >= 0f }) { p.flight = 0f; p.from = p.tip }
        return true
    }

    private val grip = arrayOfNulls<Vector3>(Joint.N * 2)
    override fun auto(b: Beat, dt: Float): Boolean {
        if (b.what != "pin") return false
        fake += dt
        val p = pins.firstOrNull { !it.stuck } ?: return true
        // As a player does it: closes on the pin, lifts it, brings it over the doll and pushes it down.
        val take = p.rest + p.lean * (LONG * 0.92f)
        val on = lies(Vector3(p.spot.x, p.spot.y, front(p.spot.x, p.spot.y))) + Vector3(0f, LONG * 0.80f, 0f)
        val over = on + Vector3(0f, 0.05f, 0f)
        fun way(a: Vector3, b: Vector3, t: Float) = a + (b - a) * smooth(t.coerceIn(0f, 1f))
        val at = if (fake < 2.6f) way(take, over, (fake - 1.2f) / 1.4f) else way(over, on, (fake - 2.8f) / 0.8f)
        val hand = FakePose.pinch(Vector3(0f, 0f, 0f)).also { it.yaw = table.yaw; it.pitch = -0.5f; if (fake < 1f) it.touchK = 0f }
        FakeHand.write(hand, grip, Joint.N, false)
        val mid = (grip[Joint.N + Joint.THUMB_TIP]!! + grip[Joint.N + Joint.tip(0)]!!) * 0.5f
        hand.wrist = table.world(at) - mid
        ctx.fake[1] = hand
        return true
    }

    override fun clear() {
        out = false; asked = 0; remark = null; remarked.clear(); size = 0f; sewn = -1f; flip = -1f; twitch = 0f; idle = 0f; busyHand = 0f; fake = 0f; pricks = -1f; seat = null; seen = 0f
        for (p in pins) { reset(p); p.e.move(PARKED) }
        doll.move(PARKED)
    }

    // ---------------------------------------------------------------- on a chair
    private fun sit() {
        val s = runCatching { ctx.walls.seats(ctx.root) }.getOrDefault(emptyList()).filter { hypot(it.at.x - ctx.eye.x, it.at.z - ctx.eye.z) in 1.0f..4.5f }
            .minByOrNull { hypot(it.at.x - ctx.eye.x, it.at.z - ctx.eye.z) }
        facts().remove("dollsat")
        if (s == null) { Log.i(Kit.TAG, "doll: nowhere for it to sit"); return }
        seat = s.at; seen = 0f; sewn = 99f; facts()["dollsat"] = "YES"
        Log.i(Kit.TAG, "doll: on a ${s.label} at (%.2f, %.2f, %.2f)".format(s.at.x, s.at.y, s.at.z))
    }

    override fun update(dt: Float) {
        clock += dt; busyHand -= dt
        remark?.let { id -> remarkIn -= dt; if (remarkIn <= 0f) { remark = null; if (say(id)) { facts()["remark$remarkOn"] = "YES"; Log.i(Kit.TAG, "doll: $id") } } }
        twitch = (twitch - dt * 2.2f).coerceAtLeast(0f)
        bleed(dt)
        if (!loaded) return
        seat?.let { s ->
            // It stays until it has been seen, and is gone by the time it is looked for again.
            val a = angle(Vector3(s.x, s.y + 0.12f, s.z))
            if (a < 16f) seen += dt
            if (seen > 0.7f && a > 38f) { Log.i(Kit.TAG, "doll: it has been seen, and is gone"); seat = null; doll.move(PARKED); return }
            val at = table.local(s); val h = atan2(ctx.eye.x - s.x, ctx.eye.z - s.z) - table.yaw
            doll.move(at, yawQuat(h) * Quat(X_AXIS, -0.22f), 1.35f)
            around.presence("doll", dt, listOf("taps"), 7f, 0.35f, 2.5f) { s }
            sew(); return
        }
        if (!out && size <= 0f) { if (!blank) { thread.begin(); thread.end(); blank = true }; return }
        size = (size + if (out) dt / 0.5f else -dt / 0.4f).coerceIn(0f, 1f)
        if (sewn >= 0f) sewn += dt
        if (flip >= 0f) flip += dt
        val shake = twitch * twitch * sin(clock * 38f)
        val q = Quat(X_AXIS, (-PI / 2).toFloat() + RAISED + 0.10f * twitch * abs(sin(clock * 19f))) * yawQuat(PI.toFloat() * turned + 0.05f * shake)
        doll.move(if (size <= 0f) PARKED else Vector3(AT.x, AT.y + high, AT.z + TALL / 2), q, smooth(size).coerceAtLeast(0.001f))
        if (out && sewn >= 0f && flip < 0f) for (p in pins) if (!p.stuck) hold(p)
        for (p in pins) {
            if (p.flight >= 0f) {
                p.flight += dt / 1.1f
                val to = lies(Vector3(p.spot.x, p.spot.y, front(p.spot.x, p.spot.y))); val k = smooth(p.flight)
                p.dir = UP; p.tip = Vector3(p.from.x + (to.x - p.from.x) * k, p.from.y + (to.y - p.from.y) * k + 0.07f * sin(PI.toFloat() * k), p.from.z + (to.z - p.from.z) * k)
                if (p.flight >= 1f) stick(p, Vector3(p.spot.x, p.spot.y, front(p.spot.x, p.spot.y)))
            }
            // Turned over, it lies on their heads, and the points come out of its back.
            val at = if (p.stuck) lies(p.tip - p.dir * (turned * (LONG - DEEP + 0.006f))) else { p.shown = p.shown + (p.tip - p.shown) * (1f - kotlin.math.exp(-dt * if (p.flight >= 0f) 60f else 16f)); p.shown }; val d = if (p.stuck) lay(p.dir) else p.dir
            p.e.move(if (size <= 0f || p.stuck && size < 1f) PARKED else at, upTo(d), smooth(size).coerceAtLeast(0.001f))
        }
        sew()
    }

    /** How far out the cloth of its face is there. */
    private fun cloth(x: Float, y: Float) = FACE - 8f * (y - 0.165f).coerceAtLeast(0f).let { it * it } - 9f * x * x

    /** The face it sews itself, a stitch at a time; and, once it is over, the name on its back. */
    private fun sew() {
        blank = false
        thread.begin(); thread.color(0.012f, 0.008f, 0.008f)
        var n = (sewn / 0.24f).toInt()
        fun stitch(x0: Float, y0: Float, x1: Float, y1: Float) { if (n-- > 0) thread.rod(x0, EYES + y0, cloth(x0, EYES + y0), x1, EYES + y1, cloth(x1, EYES + y1), 0.0024f) }
        for (s in floatArrayOf(-1f, 1f)) { val x = 0.0125f * s; stitch(x - 0.006f, 0.001f, x + 0.006f, 0.013f); stitch(x - 0.006f, 0.013f, x + 0.006f, 0.001f) }
        for (i in 0 until 6) {
            val a = -0.015f + 0.005f * i; val y = -0.013f - 0.0022f * (1f - (a / 0.015f) * (a / 0.015f)); val b = a + 0.005f; val z = -0.013f - 0.0022f * (1f - (b / 0.015f) * (b / 0.015f))
            stitch(a, y, b, z); stitch(a + 0.0025f, y + 0.0042f, a + 0.0025f, y - 0.0042f)
        }
        if (turned > 0.5f) {
            val who = name().uppercase().ifEmpty { "YOU" }
            // No wider than its back, or the first and the last letter hang in the air.
            val h = minOf(0.017f, 0.046f / SegFont.width(who, 1f))
            thread.color(0.105f, 0.008f, 0.008f)
            SegFont.draw(thread, who, Vector3(0f, NAMED - h / 2, -BACK), Vector3(-1f, 0f, 0f), Vector3(0f, 1f, 0f), h, minOf(0.0022f, h * 0.17f), 0.5f)
        }
        thread.end()
    }

    /** Red marks that well up on the back of a hand where the pins went into the doll, and dry. */
    private fun bleed(dt: Float) {
        if (pricks < 0f) { if (!dry) { blood.begin(); blood.end(); dry = true }; return }
        pricks += dt; dry = false
        blood.begin(); blood.eye(ctx.eye)
        val k = if (ctx.jointPos[Joint.WRIST] != null) 0 else 1; val o = k * Joint.N
        val wrist = ctx.jointPos[o + Joint.WRIST]; val index = ctx.jointPos[o + Joint.prox(0)]; val little = ctx.jointPos[o + Joint.prox(3)]
        if (wrist != null && index != null && little != null) {
            val across = (little - index).normalized(); val mid = (index + little) * 0.5f; val on = mid - wrist
            val up = across.cross(on.normalized()).normalized() * if (k == 1) 1f else -1f
            val a = smooth(pricks / 1.5f) * (1f - smooth((pricks - 24f) / 6f))
            for (i in 1..3) {
                val q = facts()["pin$i"]?.split(",")?.mapNotNull { it.toFloatOrNull() }?.takeIf { it.size == 2 } ?: continue
                val t = pricks - 0.9f * i; if (t < 0f) continue
                val p = wrist + on * (0.15f + 0.75f * (q[1] / TALL)) + across * (q[0] * 0.62f * if (k == 1) 1f else -1f) + up * 0.0135f
                val s = 0.005f + 0.006f * smooth(t / 5f)
                blood.color(0.30f, 0.004f, 0.006f, 0.95f * a)
                blood.puff(p.x, p.y, p.z, s * 1.9f, i * 0.31f); blood.puff(p.x, p.y, p.z, s, i * 0.17f)
                // One drop runs down toward the wrist.
                val run = 0.022f * smooth((t - 3f) / 9f)
                for (j in 1..8) { val u = run * j / 8f; if (run < 0.002f) break; val r = p - on.normalized() * u - Vector3(0f, 0.001f, 0f); blood.puff(r.x, r.y, r.z, 0.0036f, j * 0.1f) }
            }
        }
        blood.end()
        if (pricks > 30f) pricks = -1f
    }

    private companion object {
        /** The model's measures, in metres: its height, the middle of its head, how far the belt's knot, its back and its face are from its middle. */
        const val TALL = 0.21f
        const val HEAD = 0.180f
        const val THICK = 0.037f
        const val BACK = 0.0275f
        const val FACE = 0.0222f
        /** Where on its head the face is: low, or somebody sitting over it could not see it. */
        const val EYES = 0.171f
        /** How far its head is raised, and the cosine and sine of that. */
        const val RAISED = 0.24f
        val UP_C = cos(RAISED)
        val UP_S = sin(RAISED)
        /** The middle of its back, above the belt. */
        const val NAMED = 0.122f
        const val LONG = 0.060f
        /** How far a pin goes in. */
        const val DEEP = 0.022f
        const val WAIT = 25f
        const val FLIP = 1.5f
        val AT = Vector3(-0.005f, 0.001f, 0.085f)
        val IN = Vector3(0f, 0f, 1f)
        val SPOTS = listOf(Vector3(0.012f, 0.112f, 0f), Vector3(-0.055f, 0.116f, 0f), Vector3(0.004f, 0.178f, 0f))
    }
}
