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
import com.pico.spatial.core.ecs.animation.AnimationPlayConfig
import com.pico.spatial.core.ecs.animation.AnimationPlaybackController
import com.pico.spatial.core.ecs.resource.AnimationResource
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
import kotlinx.coroutines.yield

/**
 * The second playthrough's other place: a hatch in the real ceiling, then the attic itself, board by board, and in it a
 * trunk with [Pazuzu] inside. Models from tools/models/attic.py; its frame is the table's, the origin on the floor under
 * it. [alone] is called when there should be nobody else in the room but him.
 */
class Attic(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
            private val gentle: () -> Boolean, private val angle: (Vector3) -> Float, private val alone: () -> Unit) : Act() {
    private val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private val him = Pazuzu(ctx, gentle, angle)
    private val wind = Wind(ctx)
    private val sky = Sky(root, around, gentle) { world(Vector3(0f, Sky.HIGH, -2.2f)) }
    /** What sits under the far rafters in lesson 6. Nobody speaks of it, and nothing comes of it: it hums, and its head turns when it is not watched. */
    private var sitter: Entity? = null
    private var itsHead: Entity? = null
    private var its: Prop? = null
    private var itsTurn = 0f
    private var neck = Vector3(0f, 0f, 0f)
    /** Its arms take turns, slowly: a clip of 36 s that ends where it begins (tools/models/crouched_arms.py). */
    private var itsBones: Entity? = null
    private var itsArms: AnimationResource? = null
    private var stirring: AnimationPlaybackController? = null
    private var stirred = 0f
    private val shroud = Shroud(ctx, "sitter", -36.5f, -35.5f)
    private var sits = false
    private var poseOf = 0
    private var stared = 0f
    private var hush = 0f
    private var sat = 0f
    /** Seconds the dark has been gathering in its corner; and it is there, in the dark. */
    private var came = 0f
    private var placed = false
    /** Seconds since the dark began to take it back, or -1. */
    private var going = -1f

    private class Piece(val e: Entity, val at: Vector3, val turn: Float) { var k = -1f }
    private val pieces = ArrayList<Piece>()
    private val skins = ArrayList<UnlitMaterial>()
    private var hole: Breach? = null
    private var hatch: Entity? = null
    private var ladder: Entity? = null
    /** The end of it that stands up through the hatch, seen in the hole. */
    private var above: Entity? = null
    /** How high the hatch is over the floor: where the real ceiling is, if the scan has one. */
    private var high = HATCH.y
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
    override val hides get() = taken > 0.06f
    override val atWork get() = low != NONE && !opened

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 2 && lesson in 5..7) load() }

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
        above = keep(ctx.prop("laddertop"))
        trunk = keep(ctx.prop("trunk"))?.also { root.addChild(it.place(PARKED)) }
        lid = keep(ctx.prop("trunklid"))?.also { pickable(it, Vector3(0.66f, 0.30f, 0.80f)); root.addChild(it.place(PARKED)) }
        ctx.prop("crouched")?.let { p ->
            itsHead = p.parts.firstOrNull { it.getName().startsWith("head") }?.also { h -> h.components[TransformComponent::class.java]?.position?.let { neck = it } }
            its = p; sitter = p.root.also { ctx.root.addChild(it.place(PARKED)) }
            itsBones = p.root.findSkeletonRootEntity().firstOrNull()
            itsArms = itsBones?.getAnimationResources()?.firstOrNull()?.repeat(1000)
        }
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
        high = (runCatching { ctx.walls.ceiling(ctx.root) }.getOrNull() ?: 2.4f).also { Log.i(Kit.TAG, "attic: the hatch is %.2f m up".format(it)) }
        if (hole == null) hatch?.let { h ->
            // It faces down: its own out is the floor, and into it is up.
            hole = Breach(root, HATCH, Quat(X_AXIS, (PI / 2).toFloat()), 1f, 0, Breach.rect(0.40f, 0.50f)).also { it.world.addChild(h.place(Vector3(0f, 0f, 0f), Quat(X_AXIS, (-PI / 2).toFloat())))
                // The hole's world lies on its side: x is x, up is -z, toward the chair is y.
                above?.let { a -> it.world.addChild(a.place(Vector3(0f, LADDER, 0f), Quat(X_AXIS, LEANS - (PI / 2).toFloat()))) } }
        }
        hole?.root?.move(Vector3(HATCH.x, high, HATCH.z), Quat(X_AXIS, (PI / 2).toFloat()))
        above?.components?.get(TransformComponent::class.java)?.setScaleVector(Vector3(1f, stretch, 1f))
    }

    /** How much longer or shorter than it was made the ladder must be, to reach the floor from the hatch. */
    private val stretch get() = (high - 0.01f) / (2.3f * cos(LEANS))

    /** [p] of the attic's frame in the root's. */
    private fun world(p: Vector3): Vector3 {
        val c = cos(table.yaw); val s = sin(table.yaw)
        return Vector3(table.at.x + p.x * c + p.z * s, ctx.floor + p.y, table.at.z - p.x * s + p.z * c)
    }

    override fun began(l: Lesson) {
        val up = l.beats.any { it.what == "loft" }
        forgetting = -1f; wind.stop()
        // What sat in the corner is not simply gone with the lesson: the dark closes over it again, and when that thins there is only a corner.
        if (up && sits && placed && taken > 0.97f) { if (going < 0f) { going = 0f; Log.i(Kit.TAG, "attic: the dark takes back what sat in the corner") } }
        else { sits = false; sat = 0f; came = 0f; placed = false; going = -1f }
        if (!up && l.beats.none { it.what == "hatch" }) { clear(); return }
        loading = true
        // From one lesson to the next he stays where he stands: gone for a second and back again is a trick of the light.
        if (!up || him.woken || him.changing) him.clear()
        ctx.scope.launch {
            load()
            if (!up) settle() else if (taken < 0.9f) { settle(); goal = 1f; taken = 1f; trunkOut = true; trunkK = 1f; opened = true; lift = 1f }
            loading = false
        }
    }

    private fun still() { stirring?.let { runCatching { it.close() } }; stirring = null; stirred = 0f }

    /** What moves is heard, from the hand that moves: old joints as it goes, and its fingers as they are set down. [foot] is where the thing sits. */
    private fun stir(dt: Float, foot: Vector3) {
        val was = stirred; stirred = (stirred + dt) % CLIP
        for ((n, m) in STIRS.withIndex()) {
            val now = if (stirred >= was) m.at > was && m.at <= stirred else m.at > was || m.at <= stirred
            if (!now) continue
            val fx = sin(faces); val fz = cos(faces)
            val at = Vector3(foot.x + m.hand.x * fz + m.hand.z * fx, foot.y + m.hand.y, foot.z - m.hand.x * fx + m.hand.z * fz)
            Log.i(Kit.TAG, "attic: %s at %.1f s, %.1f m off".format(if (m.lands) "its fingers come down" else "a joint gives", m.at, hypot(at.x - ctx.eye.x, at.z - ctx.eye.z)))
            around.play(if (m.lands) "tips" else "joint${1 + n % 3}", at, m.loud * (if (gentle()) 0.5f else 1f))
        }
    }

    /** Which way it sits: toward where the player was when it was put there. It never turns after them; a thing that swivels is a picture on a stand. */
    private var faces = 0f

    /** Looked at, it is only a shape, and the hum is louder. Looked away from, its head goes further over. */
    private fun sitting(dt: Float) {
        val e = sitter ?: return
        val on = sits && taken > 0.97f
        val p = world(CORNER)
        // It is never seen to arrive. The corner fills with dark, slowly; once nothing can be seen in there it is put into it;
        // and then the dark thins, more slowly still, and it is what does not.
        if (on) came += dt else came = 0f
        sat = if (on) smooth((came / DARKENS).coerceIn(0f, 1f)) else ease(sat, 0f, dt, 0.8f)
        if (on && going < 0f && !placed && came > DARKENS + 0.6f) { placed = true; faces = atan2(ctx.eye.x - p.x, ctx.eye.z - p.z); Log.i(Kit.TAG, "attic: it is in the dark of the corner, turned %.0f deg".format(Math.toDegrees(faces.toDouble()))) }
        val since = came - DARKENS - 0.6f
        var solid = if (on) smooth(since / THINS) else 1f; var lit = if (on) smooth((since - THINS) / 6f) else 1f
        var cover = if (on) sat * (1f - solid) else 0f
        if (on && going >= 0f) {
            going += dt
            val shut = smooth((going / DARKENS).coerceIn(0f, 1f))
            cover = maxOf(cover, shut); lit *= 1f - shut
            if (placed && going > DARKENS + 1f) { placed = false; still(); Log.i(Kit.TAG, "attic: it is not in the corner any more") }
            if (going > DARKENS + 1f) { solid = 0f; sat = 1f - smooth(((going - DARKENS - 1f) / THINS).coerceIn(0f, 1f)); cover = sat; came = 0f }
            if (going > DARKENS + 1f + THINS) { sits = false; going = -1f; sat = 0f }
        }
        if (on && placed && going < 0f && stirring == null) stirring = itsArms?.let { itsBones?.playAnimation(it, AnimationPlayConfig(transitionDuration = 0f)) }
        if (stirring != null) stir(dt, world(CORNER))
        if (sat < 0.01f) { if (!on) { still(); placed = false }; e.move(PARKED); shroud.draw(dt, ctx.eye, PARKED, 1f, 0f); return }
        val a = angle(Vector3(p.x, p.y + 0.8f, p.z))
        if (a < 20f) stared += dt
        if (a > 45f && stared > 1.0f && poseOf < TURNS.size - 1) { stared = 0f; poseOf++; Log.i(Kit.TAG, "attic: its head has turned, ${poseOf + 1} of ${TURNS.size}") }
        // Only while nobody looks: a head that is seen to turn is a machine.
        if (a > 45f) itsTurn = ease(itsTurn, TURNS[poseOf], dt, 0.4f)
        val g = LIT * sat * lit * (if (gentle()) 0.6f else 1f)
        its?.solid(solid); its?.skin?.setBaseColor(Color4(g, g, g, 1f))
        e.move(if (placed) p else PARKED, yawQuat(faces)); itsHead?.move(neck, Quat(OVER, itsTurn))
        shroud.draw(dt, ctx.eye, p, TALL, sat, 0.88f, 1f, cover)
        hush -= dt
        // Under everything, always: and nearer than it is, when it is being looked at.
        if (hush < 0f && going < 0f) { hush = 4.3f; val k = smooth((50f - a) / 35f); around.play("hum", Vector3(p.x, p.y + 0.8f, p.z), (if (gentle()) 0.5f else 1f) * (0.22f + 0.6f * k)) }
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
            "sitter" -> { sits = true; going = -1f; poseOf = 0; itsTurn = 0f; stared = 0f; hush = 0f; soon { Log.i(Kit.TAG, "attic: it sits, model ${sitter != null}, head ${itsHead != null}, arms ${itsArms != null}") } }
            "trunk" -> { trunkOut = true; soon { him.stand(PLACES.map(::world), 0) }; sounds.play("thump", 0.8f, world(TRUNK)) }
            "statue" -> soon { val n = b.num("n", 1f).toInt(); if (!him.here || him.tall > n) him.stand(PLACES.map(::world), n) else him.grow(n) }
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
        hole?.close(); him.clear(); wind.stop(); root.move(PARKED); sits = false; sat = 0f; came = 0f; placed = false; going = -1f; still(); sitter?.move(PARKED); sky.close()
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
            l.move(if (down > 0.01f) Vector3(HATCH.x, high, HATCH.z + LADDER) else PARKED, Quat(X_AXIS, LEANS))
            l.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, (stretch * smooth(down)).coerceAtLeast(0.001f), 1f))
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
        const val CLIP = 36f
        /** Seconds the dark takes to fill its corner, and to thin again from round it. */
        const val DARKENS = 5f
        const val THINS = 11f
        private class Stir(val at: Float, val hand: Vector3, val lands: Boolean, val loud: Float)
        /** When each arm goes and is set down again in the clip: GO in tools/models/crouched_arms.py, which this must match. */
        private val STIRS = ArrayList<Stir>().apply {
            fun arm(x: Float, y: Float, z: Float, long: Float, floor: Boolean, vararg goes: Float) { for ((i, t) in goes.withIndex()) {
                // Now and then, not a clatter: an arm on the floor is heard to go only the first time, and to come down both times.
                if (!floor || i == 0) add(Stir(t + 0.35f, Vector3(x, y + 0.3f, z), false, if (floor) 0.50f else 0.40f))
                if (floor) add(Stir((t + long - 0.15f) % CLIP, Vector3(x, y, z), true, 0.55f))
            } }
            arm(0.11f, 0.05f, 0.45f, 5.0f, true, 0.8f, 18.6f); arm(-0.11f, 0.05f, 0.45f, 4.8f, true, 12.4f, 28.4f)
            arm(0.60f, 0.05f, 0.24f, 5.0f, true, 10.4f, 24.4f); arm(-0.60f, 0.05f, 0.24f, 5.0f, true, 5.0f, 22.8f)
            arm(0.43f, 1.0f, 0.2f, 5.6f, false, 8.6f, 25.6f); arm(-0.6f, 1.1f, 0.15f, 5.8f, false, 16.8f, 30.0f)
        }
        /** How far round its head has gone each time, about [OVER], the line of its neck: more than a neck goes. */
        val TURNS = listOf(0f, 0.75f, 1.5f)
        val OVER = Vector3(0f, 0.741f, 0.671f)
        /** How much of its baked light is let through: a shape first, and then too many arms. */
        const val LIT = 0.30f
        /** Folded up, it is as high as somebody standing. */
        const val TALL = 1.45f
        /** Under the far rafters, between the window and the chimney: nothing stands before it there. */
        val CORNER = Vector3(0.50f, 0f, -1.98f)
        val NEEDS = setOf("hatch", "loft", "statue", "trunk", "unlid", "gutter")
        /** How far toward the chair from the middle of the hatch the ladder stands, and how it leans. */
        const val LADDER = 0.36f
        const val LEANS = 0.10f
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
