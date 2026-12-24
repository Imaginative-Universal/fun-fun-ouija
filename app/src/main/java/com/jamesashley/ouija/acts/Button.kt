package com.jamesashley.ouija.acts

import com.jamesashley.ouija.core.Poke
import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.roomBehind
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.upTo
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A box with a button in it, and no word of what it does: only what the player gets. In the third playthrough it gives
 * back their reflection, of which only the bones are left, and something heavy falls down upstairs. In the fourth the same box is there again and the
 * button goes down by itself. Nobody ever says what it was. [remember] keeps a fact of this playthrough.
 * The model is tools/models/props.py's "case".
 */
class Button(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
             private val gentle: () -> Boolean, private val remember: (String, String) -> Unit) : Act() {
    private val root = Entity().place(PARKED).also { table.root.addChild(it) }
    private var lid: Entity? = null
    private var knob: Entity? = null
    private var hinge = PARKED
    private var up = PARKED
    private val touch = Entity().also { pickable(it, Vector3(0.07f, 0.04f, 0.07f)); root.addChild(it.place(PARKED)) }
    private val once = Mutex()
    private var loaded = false

    private var out = false
    private var size = 0f
    private var open = 0f
    private var openGoal = 0f
    private var age = 0f
    private var itself = false
    private var down = 0f
    private var pressed = false
    private val pinched = Poke()
    private var asked = 0f
    private var near = 0f
    private var fake = 0f

    /** What is given back: a piece of a mirror, with the player's own hands in it, a little late, and with nothing left on the bones. */
    private val shard = Breach(ctx.root, PARKED, Quat.identity(), 0.155f, 23)
    /** Each hand's bones by their names (tools/models/props.py's "bones"), and how long each was made. */
    private val bones = List(2) { HashMap<String, Entity>() }
    private val past = ArrayDeque<Pair<Float, Array<Vector3?>>>()
    private var shown = -1f
    private var clock = 0f

    init {
        // Its cut edge, which catches the light and opens with it.
        shard.fringe(flat().apply { setBaseColor(Color4(0.62f, 0.72f, 0.76f, 1f)) }, 0.045f)
        shard.world.addChild(roomBehind("shard-room", 0.45f, -2.2f).place(Vector3(0f, 0f, 0f)))
    }

    override suspend fun ahead(run: Int, lesson: Int) { if ((run == 3 || run == 4) && lesson == 4) load() }

    private suspend fun load() = once.withLock {
        if (loaded) return@withLock
        val p = ctx.prop("case") ?: return@withLock
        for (e in p.parts) {
            val at = e.components[TransformComponent::class.java]?.position ?: continue
            if (e.getName().startsWith("lid")) { lid = e; hinge = at }
            if (e.getName().startsWith("knob")) { knob = e; up = at }
        }
        root.addChild(p.root.place(Vector3(0f, 0f, 0f)))
        for (h in bones) ctx.prop("bones")?.let { q ->
            for (e in q.parts) e.getName().takeIf { it.isNotEmpty() && (it.startsWith("f") || it.startsWith("t_") || it == "carpus" || it == "arm") }?.let { n -> h[n] = e; e.move(PARKED) }
            shard.world.addChild(q.root.place(Vector3(0f, 0f, 0f)))
        }
        touch.move(Vector3(0f, up.y + 0.01f, 0f))
        loaded = true
        Log.i(Kit.TAG, "button: lid ${lid != null}, knob ${knob != null}, bones ${bones[0].size}")
    }

    override fun began(l: Lesson) { clear(); if (l.beats.any { it.what == "box_in" }) ctx.scope.launch { load() } }
    override val fetching get() = false
    override fun busy(b: Beat) = b.what == "box_in" && !loaded
    override val atWork get() = near > 0f

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "box_in" -> { out = true; age = 0f; itself = b.text("by") == "itself"; pressed = false; down = 0f; asked = 0f; sounds.play("thump", 0.5f, table.world(AT)) }
            "box_shut" -> { openGoal = 0f; sounds.play("creak", 0.5f, table.world(AT)) }
            "box_out" -> { openGoal = 0f; out = false; shown = -1f; shard.close(); unstage() }
            "reflect" -> {
                shown = 0f; past.clear(); shard.open()
                sounds.play("whisper", 0.4f, table.world(SHARD))
            }
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean = when (b.what) {
        "box_in" -> { perform(b); size = 1f; age = 2f; openGoal = 1f; open = 1f; if (itself) press(false); true }
        "button" -> { true }
        else -> super.redo(b)
    }

    /** It can be left alone: after [WAIT] seconds that is the answer. */
    override fun rite(b: Beat, dt: Float): Boolean? {
        if (b.what != "button") return null
        if (pressed) return true
        asked += dt
        if (pinched.take()) { press(true); return true }
        if (asked > WAIT && near <= 0f) { Log.i(Kit.TAG, "button: left alone"); return true }
        return false
    }

    /** Which way a finger or a palm has the button down: the deepest of them, 0..1. */
    private fun push(): Float {
        var deep = 0f; near -= 0.02f
        for (k in 0..1) for (j in intArrayOf(*Joint.TIPS, Joint.PALM)) {
            val p = ctx.jointPos[k * Joint.N + j]?.let { table.local(it) } ?: continue
            val x = p.x - AT.x; val z = p.z - AT.z; val r = hypot(x, z); val h = p.y - AT.y - up.y - 0.0128f
            if (r < 0.16f && h < 0.14f) near = 0.4f
            // The finger's end is some 8 mm under its joint.
            if (r < 0.032f && h < 0.010f && h > -0.05f) deep = maxOf(deep, ((0.010f - h) / 0.012f).coerceAtMost(1f))
        }
        return deep
    }

    private fun press(byHand: Boolean) {
        if (pressed) return
        pressed = true; down = 1f; ctx.fake[1] = null; fake = 0f
        if (byHand) remember("pressed", "1")
        around.play("press", table.world(AT), 1f)
        // Somebody, somewhere above. It is not said who.
        if (byHand) falls = if (gentle()) 3.4f else 2.6f
        Log.i(Kit.TAG, "button: ${if (byHand) "pressed" else "goes down by itself"}")
    }
    private var falls = -1f
    /** The game plays by itself, and there are no hands to be seen: two that are held up to the glass, and close and open. */
    private var staged = false

    override fun auto(b: Beat, dt: Float): Boolean {
        if (b.what != "button") return false
        fake += dt; staged = true
        table.fakeHandAt(Vector3(AT.x, AT.y + up.y + 0.0128f + 0.10f - 0.108f * smooth((fake - 1f) / 1.2f), AT.z))
        return true
    }

    private fun unstage() { if (staged) { staged = false; ctx.fake[0] = null; ctx.fake[1] = null } }

    override fun pinch(e: Entity): Boolean { if (e != touch || !out || pressed) return false; pinched.set(); return true }

    override fun clear() {
        out = false; size = 0f; open = 0f; openGoal = 0f; pressed = false; pinched.clear(); down = 0f; shown = -1f; falls = -1f; near = 0f; fake = 0f; unstage()
        root.move(PARKED); shard.close(); shard.root.move(PARKED); past.clear()
    }

    override fun update(dt: Float) {
        clock += dt
        if (falls > 0f) { falls -= dt; if (falls <= 0f) { around.play("fall", Vector3(ctx.eye.x + 0.7f, ctx.eye.y + 1.5f, ctx.eye.z + 0.9f), if (gentle()) 0.5f else 1f); Log.i(Kit.TAG, "button: something falls upstairs") } }
        mirror(dt)
        if (!loaded || !out && size <= 0f) return
        age += dt
        size = (size + if (out) dt / 0.45f else if (open < 0.05f) -dt / 0.4f else 0f).coerceIn(0f, 1f)
        if (size <= 0f) { root.move(PARKED); return }
        root.move(AT, yawQuat(0.10f), smooth(size).coerceAtLeast(0.001f))
        if (out && age > 0.9f && openGoal == 0f && age - dt <= 0.9f) { openGoal = 1f; sounds.play("creak", 0.4f, table.world(AT)) }
        open = ease(open, openGoal, dt, if (openGoal > 0f) 0.45f else 0.16f)
        lid?.move(hinge, Quat(X_AXIS, -1.85f * open))
        if (itself && age > 4.2f) press(false)
        if (!pressed) {
            val p = if (itself || open < 0.8f) 0f else push()
            if (p >= 0.85f && asked > 0f) press(true) else down = ease(down, p, dt, 0.05f)
        } else if (!itself && age > 0f) down = ease(down, 0.55f, dt, 1.2f)
        knob?.move(Vector3(up.x, up.y - DEEP * down, up.z))
    }

    /** The piece of mirror. What moves in it are the player's hands as they were a third of a second ago. */
    private fun mirror(dt: Float) {
        shard.update(dt)
        if (shown < 0f) { if (shard.open <= 0f) shard.root.move(PARKED); return }
        shown += dt
        val k = smooth(shown / 1.4f)
        val at = table.world(Vector3(SHARD.x, SHARD.y - 0.10f * (1f - k), SHARD.z)); val yaw = atan2(ctx.eye.x - at.x, ctx.eye.z - at.z)
        shard.root.move(at, yawQuat(yaw))
        val c = kotlin.math.cos(yaw); val s = kotlin.math.sin(yaw)
        fun local(p: Vector3): Vector3 { val x = p.x - at.x; val z = p.z - at.z; return Vector3(x * c - z * s, p.y - at.y, x * s + z * c) }
        if (staged) for (h in 0..1) {
            val side = if (h == 0) -1f else 1f; val w = 0.5f - 0.5f * kotlin.math.cos(shown * 1.3f + h)
            val x = side * 0.060f; val z = 0.13f
            ctx.fake[h] = com.jamesashley.ouija.kit.platform.FakePose.palm(Vector3(at.x + c * x + s * z, at.y - 0.09f, at.z - s * x + c * z)).set(0.75f * w, 0.5f * w).also { it.yaw = yaw }
        }
        past.addLast(clock to Array(2 * Joint.N) { ctx.jointPos[it] })
        while (past.size > 1 && past[1].first < clock - LATE) past.removeFirst()
        val was = past.first().second
        for (h in 0..1) {
            // Behind the glass as far as they are before it: left stays left, as in any mirror.
            fun at(j: Int) = was[h * Joint.N + j]?.let { local(it) }?.takeIf { it.z > 0.01f }?.let { Vector3(it.x, it.y, -it.z) }
            val wrist = at(Joint.WRIST); val one = at(Joint.prox(0)); val four = at(Joint.prox(3))
            if (bones[h].isEmpty()) continue
            if (wrist == null || one == null || four == null) { for (e in bones[h].values) e.move(PARKED); continue }
            val mid = (one + four) * 0.5f; val along = (mid - wrist).normalized()
            // Out of the back of the hand; the mirror turns a right hand into a left one, so the two cross the other way.
            val back = (one - wrist).cross(four - wrist).normalized() * (if (h == 1) 1f else -1f)
            fun lay(n: String, a: Vector3?, b: Vector3?, made: Float) {
                val e = bones[h][n] ?: return
                if (a == null || b == null) { e.move(PARKED); return }
                val d = b - a; val l = d.len(); if (l < 0.004f) { e.move(PARKED); return }
                val u = d * (1f / l); val q = upTo(u); val z = q.rotateVector(Z_AXIS); val w = back - u * dot(back, u)
                e.move(a, Quat(u, atan2(dot(z.cross(w), u), dot(z, w))) * q)
                e.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, l / made, 1f))
            }
            for (f in 0 until 4) {
                val k = Joint.prox(f); val root = at(Joint.meta(f))
                lay("f${f}_0", root, at(k), LONG[f][0]); for (i in 1..3) lay("f${f}_$i", at(k + i - 1), if (i < 3) at(k + i) else at(Joint.tip(f)), LONG[f][i])
            }
            lay("t_0", at(Joint.THUMB_META), at(Joint.THUMB_PROX), LONG[4][0]); lay("t_1", at(Joint.THUMB_PROX), at(Joint.THUMB_DIST), LONG[4][1]); lay("t_2", at(Joint.THUMB_DIST), at(Joint.THUMB_TIP), LONG[4][2])
            lay("carpus", wrist - along * 0.004f, wrist + along * 0.031f, 0.035f)
            lay("arm", wrist - along * 0.006f, wrist - along * 0.206f, 0.20f)
        }
    }
    private fun dot(a: Vector3, b: Vector3) = a.x * b.x + a.y * b.y + a.z * b.z

    private companion object {
        val AT = Vector3(0f, 0.001f, -0.01f)
        /** Above the box, a little to the left, before the player's face but lower. */
        val SHARD = Vector3(-0.06f, 0.33f, -0.16f)
        const val DEEP = 0.0085f
        const val WAIT = 25f
        const val LATE = 0.33f
        /** How long the bones were made, metres: tools/models/props.py's LONG. */
        val LONG = listOf(floatArrayOf(0.068f, 0.040f, 0.024f, 0.020f), floatArrayOf(0.066f, 0.044f, 0.028f, 0.021f), floatArrayOf(0.060f, 0.041f, 0.027f, 0.021f), floatArrayOf(0.055f, 0.032f, 0.020f, 0.018f), floatArrayOf(0.045f, 0.032f, 0.025f))
    }
}
