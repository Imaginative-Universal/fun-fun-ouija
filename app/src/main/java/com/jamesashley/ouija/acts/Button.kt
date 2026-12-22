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
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * A box with a button in it, and no word of what it does: only what the player gets. In the third playthrough it gives
 * back their reflection, and something heavy falls down upstairs. In the fourth the same box is there again and the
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

    /** What is given back: a piece of a mirror, with the player's own hands in it, a little late. */
    private val shard = Breach(ctx.root, PARKED, Quat.identity(), 0.155f, 23)
    private val hands = Ribbons(2 * 26, Vector3(0f, 0f, 0f), Vector3(2f, 2f, 2f), "shard-hands")
    private val past = ArrayDeque<Pair<Float, Array<Vector3?>>>()
    private val line = FloatArray(6 * 3)
    private var shown = -1f
    private var clock = 0f

    init {
        // Its cut edge, which catches the light and opens with it.
        shard.fringe(flat().apply { setBaseColor(Color4(0.62f, 0.72f, 0.76f, 1f)) }, 0.045f)
        Shaders.params("Flow") { set("Speed", 0f); set("Scale", 3f); set("Warp", 0.04f); set("Core", 0f); set("Gain", 1.6f) }?.material?.let { shard.world.addChild(ModelEntity(hands.mesh, it).place(Vector3(0f, 0f, 0f))) }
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
        // The room that every piece of the mirror has in it, by less light, so that the hands are what shows.
        val room = withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/parlour.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
            .onFailure { Log.w(Kit.TAG, "button: no parlour ($it)") }.getOrNull()
        shard.world.addChild(meshEntity("shard-room", flat().apply { if (room != null) { setBaseColorTexture(room); setBaseColor(Color4(0.30f, 0.36f, 0.42f, 1f)) } else setBaseColor(Color4(0.030f, 0.036f, 0.044f, 1f)) }) { card(4.4f, 3.2f, 0f, 0f, -1.8f) })
        touch.move(Vector3(0f, up.y + 0.01f, 0f))
        loaded = true
        Log.i(Kit.TAG, "button: lid ${lid != null}, knob ${knob != null}")
    }

    override fun began(l: Lesson) { clear(); if (l.beats.any { it.what == "box_in" }) ctx.scope.launch { load() } }
    override val fetching get() = false
    override fun busy(b: Beat) = b.what == "box_in" && !loaded
    override val atWork get() = near > 0f

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "box_in" -> { out = true; age = 0f; itself = b.text("by") == "itself"; pressed = false; down = 0f; asked = 0f; sounds.play("thump", 0.5f, table.world(AT)) }
            "box_shut" -> { openGoal = 0f; sounds.play("creak", 0.5f, table.world(AT)) }
            "box_out" -> { openGoal = 0f; out = false; shown = -1f; shard.close() }
            "reflect" -> {
                shown = 0f; past.clear(); shard.open()
                sounds.play("whisper", 0.4f, table.world(SHARD))
            }
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean = when (b.what) {
        "box_in" -> { perform(b); size = 1f; age = 2f; if (itself) press(false); true }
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

    override fun auto(b: Beat, dt: Float): Boolean {
        if (b.what != "button") return false
        fake += dt
        table.fakeHandAt(Vector3(AT.x, AT.y + up.y + 0.0128f + 0.10f - 0.108f * smooth((fake - 1f) / 1.2f), AT.z))
        return true
    }

    override fun pinch(e: Entity): Boolean { if (e != touch || !out || pressed) return false; pinched.set(); return true }

    override fun clear() {
        out = false; size = 0f; open = 0f; openGoal = 0f; pressed = false; pinched.clear(); down = 0f; shown = -1f; falls = -1f; near = 0f; fake = 0f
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
        past.addLast(clock to Array(2 * Joint.N) { ctx.jointPos[it] })
        while (past.size > 1 && past[1].first < clock - LATE) past.removeFirst()
        val was = past.first().second
        hands.begin(); hands.eye(local(ctx.eye))
        for (h in 0..1) {
            fun at(j: Int) = was[h * Joint.N + j]?.let { local(it) }
            // Behind the glass as far as they are before it; a hand put through it is not shown.
            fun bone(wide: Float, vararg js: Int) {
                var n = 0
                for (j in js) { val p = at(j) ?: return; if (p.z < 0.01f) return; line[n * 3] = p.x; line[n * 3 + 1] = p.y; line[n * 3 + 2] = -p.z; n++ }
                val far = abs(line[2]); val g = 0.55f / (0.7f + far)
                hands.color(0.62f * g, 0.50f * g, 0.45f * g, 1f)
                hands.ribbon(line, n, wide, h * 0.4f + js[1] * 0.03f, taper = { t -> 1f - 0.25f * t })
            }
            for (f in 0 until 4) bone(0.026f, Joint.WRIST, Joint.prox(f), Joint.prox(f) + 1, Joint.prox(f) + 2, Joint.tip(f))
            bone(0.028f, Joint.WRIST, Joint.THUMB_PROX, Joint.THUMB_DIST, Joint.THUMB_TIP)
            bone(0.070f, Joint.WRIST, Joint.PALM, Joint.prox(1))
        }
        hands.end()
    }

    private companion object {
        val AT = Vector3(0f, 0.001f, -0.01f)
        /** Above the box, a little to the left, before the player's face but lower. */
        val SHARD = Vector3(-0.06f, 0.33f, -0.16f)
        const val DEEP = 0.0085f
        const val WAIT = 25f
        const val LATE = 0.33f
    }
}
