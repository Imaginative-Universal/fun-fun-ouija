package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.unseen.Ghosts
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.Prop
import com.jamesashley.ouija.room.prop
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.yield

/**
 * The second playthrough's other place: a hatch in the real ceiling, then the attic itself, board by board, and in it a
 * trunk with [Pazuzu] inside. Models from tools/models/attic.py; its frame is the table's, the origin on the floor under
 * it. [alone] is called when there should be nobody else in the room but him.
 */
class Attic(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, private val ghosts: Ghosts,
            private val gentle: () -> Boolean, private val angle: (Vector3) -> Float, private val alone: () -> Unit) : Act() {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private val him = Pazuzu(ctx, gentle, angle)
    private val wind = Wind(ctx)
    private val sky = Sky(root, around, gentle) { world(Vector3(0f, Sky.HIGH, -2.2f)) }
    /** What sits under the far rafters in lesson 6. Nobody speaks of it, and nothing comes of it: it hums, and its head turns when it is not watched. */
    private val sitter = ghosts.film(TALL, -36f)?.also { it.stand(); it.hide() }
    private val shroud = Shroud(ctx, "sitter", -36.5f, -35.5f)
    private var sits = false
    private var poseOf = 0
    private var stared = 0f
    private var hush = 0f
    private var sat = 0f

    private class Piece(val e: Entity, val at: Vector3, val turn: Float) { var k = -1f }
    private val pieces = ArrayList<Piece>()
    private val skins = ArrayList<UnlitMaterial>()
    private var hole: Breach? = null
    private var hatch: Entity? = null
    private var ladder: Entity? = null
    private var trunk: Entity? = null
    private var lid: Entity? = null
    private val once = Mutex()
    private var loaded = false
    private var loading = false

    private var taken = 0f
    private var goal = 0f
    private var down = 0f
    private var downGoal = 0f
    private var trunkK = 0f
    private var trunkOut = false
    private var lift = 0f
    private var opened = false
    /** The lowest the lifting hand has been since it was held out; above any hand: none is. */
    private var low = NONE
    private var clock = 0f
    private var fakeUp = 0f
    private var forgetting = -1f

    override val mouth get() = him.mouth
    override val within get() = if (taken > 0.5f) 1.9f else null
    override val atWork get() = low != NONE && !opened

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 2 && lesson in 5..7) { load(); if (lesson == 5) ghosts.fetch(SITS) } }

    private suspend fun load() = once.withLock {
        if (loaded) return@withLock
        for (n in listOf("loft", "lumber")) ctx.prop(n)?.let { p ->
            skins += p.skin
            for (e in p.parts) if (e.getName().let { it.startsWith("tile_") || it.startsWith("prop_") } && pieces.none { it.e.getName() == e.getName() }) {
                val at = e.components[TransformComponent::class.java]?.position ?: Vector3(0f, 0f, 0f)
                // It spreads from the hatch; what stands in it comes just after the boards behind it.
                pieces += Piece(e, at, if (n == "lumber") 0.54f else (dist(at, HATCH) / 5f).coerceAtMost(1f) * 0.88f)
                e.move(at, null, 0.001f)
            }
            root.addChild(p.root.place(Vector3(0f, 0f, 0f)))
            yield()
        }
        fun keep(p: Prop?): Entity? = p?.also { skins += it.skin }?.root
        hatch = keep(ctx.prop("hatch"))
        ladder = keep(ctx.prop("ladder"))?.also { root.addChild(it.place(PARKED)) }
        trunk = keep(ctx.prop("trunk"))?.also { root.addChild(it.place(PARKED)) }
        lid = keep(ctx.prop("trunklid"))?.also { pickable(it, Vector3(0.66f, 0.30f, 0.80f)); root.addChild(it.place(PARKED)) }
        him.load(); sky.load()
        him.thud = { n -> around.play("pound", him.mouth ?: world(PLACES.last()), 0.35f + 0.12f * n) }
        him.heard = { s, p, k -> around.play(s, p, if (gentle()) 0.6f * k else k) }
        him.blow = { val k = if (gentle()) 0.5f else 0.9f; wind.blow(k); around.play("blow", world(Vector3(0f, 1.9f, -2.1f)), k) }
        loaded = pieces.isNotEmpty()
        Log.i(Kit.TAG, "attic: ${pieces.size} pieces")
    }

    private fun settle() {
        root.move(Vector3(table.at.x, ctx.floor + 0.004f, table.at.z), yawQuat(table.yaw))
        taken = 0f; goal = 0f; down = 0f; downGoal = 0f; trunkK = 0f; trunkOut = false; lift = 0f; opened = false; low = NONE
        for (p in pieces) p.k = -1f
        if (hole == null) hatch?.let { h ->
            // It faces down: its own out is the floor, and into it is up.
            hole = Breach(root, HATCH, Quat(X_AXIS, (PI / 2).toFloat()), 1f, 0, Breach.rect(0.40f, 0.50f)).also { it.world.addChild(h.place(Vector3(0f, 0f, 0f), Quat(X_AXIS, (-PI / 2).toFloat()))) }
        }
    }

    /** [p] of the attic's frame in the root's. */
    private fun world(p: Vector3): Vector3 {
        val c = cos(table.yaw); val s = sin(table.yaw)
        return Vector3(table.at.x + p.x * c + p.z * s, ctx.floor + p.y, table.at.z - p.x * s + p.z * c)
    }

    override fun began(l: Lesson) {
        forgetting = -1f; wind.stop(); sits = false; sat = 0f
        val up = l.beats.any { it.what == "loft" }
        if (!up && l.beats.none { it.what == "hatch" }) { clear(); return }
        loading = true; him.clear()
        ctx.scope.launch {
            load()
            if (!up) settle() else if (taken < 0.9f) { settle(); goal = 1f; taken = 1f; trunkOut = true; trunkK = 1f; opened = true; lift = 1f }
            loading = false
        }
        if (!up) ctx.scope.launch { ghosts.fetch(SITS) }
    }

    /** Looked at, it is only a shape, and the hum is louder. Looked away from, its head goes further over. */
    private fun sitting(dt: Float) {
        val f = sitter ?: return
        val on = sits && taken > 0.97f && ghosts.has(SITS[poseOf])
        sat = ease(sat, if (on) 1f else 0f, dt, if (on) 2.5f else 0.8f)
        val p = world(CORNER)
        if (sat < 0.01f) { f.hide(); shroud.draw(dt, ctx.eye, PARKED, 1f, 0f); return }
        val a = angle(Vector3(p.x, p.y + 0.8f, p.z))
        if (a < 20f) stared += dt
        if (a > 45f && stared > 1.0f && poseOf < SITS.size - 1) { stared = 0f; poseOf++; f.wear(SITS[poseOf], TALL); Log.i(Kit.TAG, "attic: its head has turned, ${poseOf + 1} of ${SITS.size}") }
        f.soft = gentle(); f.gain = 0.26f; f.opacity = sat; f.update(dt)
        f.entity.move(p, ctx.facing(p))
        shroud.draw(dt, ctx.eye, p, TALL, sat, 0.88f, 1f)
        hush -= dt
        // Under everything, always: and nearer than it is, when it is being looked at.
        if (hush < 0f) { hush = 4.3f; val k = smooth((50f - a) / 35f); around.play("hum", Vector3(p.x, p.y + 0.8f, p.z), (if (gentle()) 0.5f else 1f) * (0.22f + 0.6f * k)) }
    }

    override val fetching get() = loading
    override fun redo(b: Beat): Boolean {
        when (b.what) {
            "rise" -> { goal = b.num("to"); taken = goal }
            "sky" -> sky.weather.set(b.num("to"))
            "unlid" -> { opened = true; lift = 1f }
            "grow", "gutter" -> soon { him.be(b.num("n", 1f).toInt()) }
            else -> return super.redo(b)
        }
        return true
    }

    override fun busy(b: Beat) = loading && b.what in NEEDS || b.what == "gutter" && him.changing

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "scrape" -> { sounds.play("creak", 0.7f, world(HATCH)); around.play("steps", world(HATCH), 0.6f) }
            // Taken up part way, the lesson asks for these before the models are there: the staging waits, not we.
            "hatch" -> soon { hole?.open(); downGoal = 1f; sounds.play("creak", 0.9f, world(HATCH)) }
            "rise" -> { goal = b.num("to"); sounds.play("creak", 0.8f, world(HATCH)); wind.blow(0.3f) }
            "loft" -> {}
            // The weather in the window: it takes its time, or it is so already.
            "sky" -> if (b.flag("now")) sky.weather.set(b.num("to")) else sky.weather.toward(b.num("to"))
            "sitter" -> { sits = true; poseOf = 0; stared = 0f; hush = 0f; soon { ctx.scope.launch { ghosts.fetch(SITS); sitter?.wear(SITS[poseOf], TALL); Log.i(Kit.TAG, "attic: it sits") } } }
            "trunk" -> { trunkOut = true; soon { him.stand(PLACES.map(::world), 0) }; sounds.play("thump", 0.8f, world(TRUNK)) }
            "statue" -> soon { if (!him.here) him.stand(PLACES.map(::world), b.num("n", 1f).toInt()) }
            "grow" -> soon { him.grow(b.num("n", 1f).toInt()) }
            "gutter" -> soon { him.gutter(b.num("n", 1f).toInt()) }
            "gust" -> { val k = b.num("k", 0.5f) * if (gentle()) 0.6f else 1f; wind.blow(k); around.play("blow", world(Vector3(0f, 1.9f, -2.1f)), k) }
            "wake_him" -> { him.wake(); alone(); sounds.play("breath", if (gentle()) 0.5f else 1f, him.mouth ?: world(PLACES.last())) }
            // The game does its own part of these as well.
            "collect" -> { him.haul(); wind.blow(0.5f); return false }
            "nearer" -> { him.nearer(); wind.blow(0.8f); return false }
            "forget" -> { forgetting = 0f; return false }
            else -> return false
        }
        return true
    }

    private fun soon(act: () -> Unit) { if (!loading) act() else ctx.scope.launch { while (loading) kotlinx.coroutines.delay(50); act() } }

    override fun rite(b: Beat, dt: Float): Boolean? {
        if (b.what != "unlid") return null
        if (opened) return true
        val to = world(TRUNK); val want = atan2(to.x - ctx.eye.x, to.z - ctx.eye.z)
        // A hand held out toward the trunk: only which way counts, since it is out of reach. It opens as the hand rises.
        val palm = (0..1).mapNotNull { ctx.jointPos[it * Joint.N + Joint.PALM] }.filter { p ->
            var d = atan2(p.x - ctx.eye.x, p.z - ctx.eye.z) - want
            while (d > PI) d -= 2 * PI.toFloat()
            while (d < -PI) d += 2 * PI.toFloat()
            abs(d) < 0.40f && kotlin.math.hypot(p.x - ctx.eye.x, p.z - ctx.eye.z) > 0.28f
        }.minByOrNull { dist(it, to) }
        if (palm == null) { low = NONE; lift = ease(lift, 0f, dt, 0.5f); return false }
        low = minOf(low, palm.y)
        lift = ease(lift, ((palm.y - low) / RISE).coerceIn(0f, 1f), dt, 0.12f)
        if (lift > 0.85f) { open(); return true }
        return false
    }

    private fun open() { opened = true; low = NONE; ctx.fake[1] = null; fakeUp = 0f; sounds.play("creak", 0.8f, world(TRUNK)); sounds.play("breath", 0.5f, world(TRUNK)) }

    override fun auto(b: Beat, dt: Float): Boolean {
        if (b.what != "unlid") return false
        if (opened) return true
        fakeUp += dt
        val to = world(TRUNK); val dx = to.x - ctx.eye.x; val dz = to.z - ctx.eye.z; val l = kotlin.math.hypot(dx, dz).coerceAtLeast(0.1f)
        ctx.fake[1] = FakePose.open(Vector3(ctx.eye.x + dx / l * 0.38f, ctx.eye.y - 0.35f + 0.28f * smooth((fakeUp - 1f) / 2f), ctx.eye.z + dz / l * 0.38f)).also { it.yaw = atan2(-dx, -dz) }
        return true
    }

    override fun pinch(e: Entity): Boolean {
        if (e != lid || !trunkOut || opened) return false
        open(); return true
    }

    override fun clear() {
        goal = 0f; taken = 0f; downGoal = 0f; down = 0f; trunkOut = false; trunkK = 0f; opened = false; lift = 0f; forgetting = -1f
        hole?.close(); him.clear(); wind.stop(); root.move(PARKED); sits = false; sat = 0f; sitter?.hide(); sky.close()
    }

    override fun update(dt: Float) {
        clock += dt
        wind.update(dt); him.update(dt); sitting(dt)
        if (forgetting >= 0f) {
            val was = forgetting; forgetting += dt
            if (was < 0.6f && forgetting >= 0.6f) him.banish()
            if (was < 0.6f && forgetting >= 0.6f) sky.weather.toward(0f)
            if (was < 4.4f && forgetting >= 4.4f) { goal = 0f; trunkOut = false }
            if (forgetting > 11f) { clear(); return }
        }
        if (!loaded) return
        hole?.update(dt); sky.update(dt, taken > 0.96f)
        // As a statue he only rattles in the throat, when he is looked at; awake he breathes.
        him.chest?.let { p -> if (him.woken) around.presence("him", dt, listOf("wheeze", "growl"), 4.5f, 0.9f, 2f) { him.chest ?: p } else if (angle(p) < 22f) around.presence("statue", dt, listOf("wheeze"), 6f, 0.4f, 1.5f) { him.chest ?: p } }
        // Once the boards have come as far as the hatch, it is only roof again.
        if (taken > 0.12f && downGoal > 0f) { hole?.close(); downGoal = 0f }
        down = (down + (if (downGoal > down) dt / 1.8f else -dt)).coerceIn(0f, 1f)
        ladder?.let { l ->
            l.move(if (down > 0.01f) HATCH + Vector3(0f, 0f, 0.36f) else PARKED, Quat(X_AXIS, 0.10f))
            l.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, smooth(down).coerceAtLeast(0.001f), 1f))
        }
        taken += (goal - taken).coerceIn(-dt * 0.22f, dt * 0.055f)
        for (p in pieces) {
            val k = smooth(((taken * 1.12f - p.turn) / 0.12f).coerceIn(0f, 1f))
            if (k == p.k) continue
            p.k = k
            p.e.move(if (k <= 0f) Vector3(0f, -60f, 0f) else p.at, null, k.coerceAtLeast(0.001f))
        }
        trunkK = ease(trunkK, if (trunkOut) 1f else 0f, dt, 0.5f)
        if (opened) lift = ease(lift, 1f, dt, 0.6f)
        val shown = trunkK > 0.01f
        trunk?.move(if (shown) TRUNK else PARKED, yawQuat(TURN), trunkK.coerceAtLeast(0.001f))
        val c = cos(TURN); val s = sin(TURN)
        lid?.move(if (shown) TRUNK + Vector3(HINGE.z * s, HINGE.y * trunkK, HINGE.z * c) else PARKED, yawQuat(TURN) * Quat(X_AXIS, -1.75f * smooth(lift)), trunkK.coerceAtLeast(0.001f))
        // Moonlight does not flicker, but the lantern does, and more in the wind.
        val w = wind.force
        val f = 0.95f + (0.025f + 0.03f * w) * sin(clock * 4.9f) + 0.02f * sin(clock * 7.7f + 1f)
        val l = 0.55f * sky.flash
        // The storm takes the moonlight away; the dust makes everything brown, even when he stands before the window.
        val d = if (taken > 0.96f) sky.weather.dust else 0f; val g = f * (1f - 0.14f * (if (taken > 0.96f) sky.weather.cloud else 0f))
        for (m in skins) m.setBaseColor(Color4(g * (1f + 0.10f * d) + 0.8f * l, g * (1f - 0.24f * d) + 0.9f * l, g * (1f - 0.52f * d) + l, 1f))
    }

    private companion object {
        val SITS = listOf("sitter1", "sitter2", "sitter3")
        /** Folded up, it is as high as somebody standing. */
        const val TALL = 1.45f
        /** Under the far rafters, between the window and the chimney: nothing stands before it there. */
        val CORNER = Vector3(0.62f, 0f, -1.98f)
        val NEEDS = setOf("hatch", "loft", "statue", "trunk", "unlid", "gutter")
        /** The middle of the hatch: ahead and to the left, as high as most ceilings. */
        val HATCH = Vector3(-1.05f, 2.32f, -0.95f)
        /** On the open floor to the right: any nearer the middle and the table hides it. */
        val TRUNK = Vector3(1.35f, 0f, -0.35f)
        /** The trunk is turned toward the chair. */
        const val TURN = -0.84f
        val HINGE = Vector3(0f, 0.30f, -0.18f)
        /** In the trunk, beside it, behind it, and under the ridge, where the roof is high enough for him. */
        val PLACES = listOf(Vector3(1.35f, 0.05f, -0.35f), Vector3(1.22f, 0f, -1.05f), Vector3(0.22f, 0f, -1.45f), Vector3(0.12f, 0f, -1.60f))
        const val NONE = 1e6f
        /** Metres a hand must rise to lift the lid. */
        const val RISE = 0.16f
    }
}

/** A draught that can be seen: pale threads that come from the far gable, part round the player and go on. */
private class Wind(private val ctx: SceneContext) {
    private val threads = Ribbons(LINES * (LONG - 1), Vector3(0f, 1.4f, 0f), Vector3(5f, 3.5f, 5f), "attic-wind")
    private val pts = FloatArray(LONG * 3)
    private var goal = 0f
    private var t = 0f
    private var blank = true
    var force = 0f
        private set

    init { ctx.wear(threads.mesh, Shaders.params("Flow") { set("Speed", 0.9f); set("Scale", 2.4f); set("Warp", 0.4f); set("Core", 0f) }?.material, -40f) }

    fun blow(k: Float) { goal = maxOf(goal, k.coerceIn(0f, 1f)) }
    fun stop() { goal = 0f; force = 0f }

    fun update(dt: Float) {
        force = ease(force, goal, dt, if (goal > force) 0.8f else 2.5f)
        goal = (goal - dt * 0.11f).coerceAtLeast(0f)
        if (force < 0.02f) { if (!blank) { threads.begin(); threads.end(); blank = true }; return }
        blank = false
        t += dt * (0.25f + 0.45f * force)
        threads.begin(); threads.eye(ctx.eye)
        for (i in 0 until LINES) {
            val s = (i * 0.618f) % 1f
            val f = (t * (0.7f + 0.5f * s) + s * 7f) % 1f
            // Left of the player or right, never through the face.
            val side = if (i % 2 == 0) 1f else -1f
            val x0 = side * (0.35f + 1.1f * ((i * 0.377f) % 1f)); val y0 = -0.75f + 1.5f * ((i * 0.271f) % 1f)
            for (q in 0 until LONG) {
                val u = f * 1.5f - 0.25f - 0.28f * q / (LONG - 1)
                val z = -2.1f + 4.2f * u
                val round = 0.35f / (1f + z * z * 3f)
                pts[q * 3] = ctx.eye.x + x0 + side * round + 0.07f * sin(z * 2.6f + i)
                pts[q * 3 + 1] = ctx.eye.y + y0 + 0.09f * sin(z * 1.9f + i * 2f)
                pts[q * 3 + 2] = ctx.eye.z + z
            }
            threads.color(0.30f, 0.34f, 0.40f, 0.34f * force * sin(f * PI.toFloat()))
            threads.ribbon(pts, LONG, 0.05f + 0.05f * s, s)
        }
        threads.end()
    }

    private companion object { const val LINES = 22; const val LONG = 14 }
}
