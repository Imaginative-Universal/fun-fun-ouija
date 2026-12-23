package com.jamesashley.ouija.acts

import com.jamesashley.ouija.core.Poke
import android.util.Log
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.flat
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.TextureResource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.breach.Water
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.HandPose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Facets
import com.jamesashley.ouija.kit.scene.Fracture
import com.jamesashley.ouija.kit.scene.Glitter
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.Shard
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.pickableSphere
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.EnvironmentLightingSettingsComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay

/**
 * The third playthrough's mirror: it stands on the table and shows a room with somebody in it, and no player. Each time
 * a hand is laid on the glass she has come nearer, but she is never seen to move. At the sixth it cracks; later it
 * bursts, and she is in two of the pieces. The small ones are chrome, which shows the player's own room, and they can be taken
 * between finger and thumb and turned. The way glass breaks is Arcana Lab's (its mirrors); the rest is ours.
 * [angle]: degrees of a point from the line of sight.
 */
class Glass(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, private val ghosts: Ghosts,
            private val gentle: () -> Boolean, private val angle: (Vector3) -> Float) : Act() {
    private val edge = FloatArray(72) { i -> outline(TAU * i / 72) }
    private val glass = Breach(table.root, PARKED, Quat.identity(), 1f, 0, edge)
    private val touch = Entity().also { pickable(it, Vector3(2 * HALF_W, 2 * HALF_H, 0.03f)); glass.root.addChild(it.place(Vector3(0f, 0f, 0f))) }
    private val her = ghosts.film(TALL, -28f, wet = true)
    private var shroud: Shroud? = null
    /** The glass gives like water wherever a hand goes into it. */
    private val water = Water(ctx, glass.root, "glass", HALF_W, HALF_H, -26f, { x, y -> kotlin.math.hypot(x, y) < outline(atan2(y, x)) }, ::local, ::room)
    private var dips = 0

    /** Two of the pieces are large enough to see her in. */
    private inner class Piece(seed: Int, val a: Float, val up: Float, val away: Float) {
        val hole = Breach(ctx.root, PARKED, Quat.identity(), 0.15f, seed)
        val film = ghosts.film(TALL, -27f)?.also { hole.world.addChild(it.entity) }
        init { dress(hole.world, 1.2f) }
    }
    private val pieces = ArrayList<Piece>()

    private val broken = Fracture(33)
    private class Bit(val s: Shard, val body: Entity) {
        var from = PARKED; val r = 0.95f + 1.6f * abs(s.drift) * 5f
        var at = PARKED
        /** How it has been turned, about its own face, upright and level, and how it is asked to be; [held]: brought nearer. */
        var turn = 0f; var turnTo = 0f; var yaw = 0f; var yawTo = 0f; var pitch = 0f; var pitchTo = 0f; var held = 0f
    }
    /** What each hand has hold of, or -1. */
    private val grab = intArrayOf(-1, -1)
    private val twist = FloatArray(2)
    private val palm = arrayOf(PARKED, PARKED)
    private val loose = FloatArray(2)
    private var chime = 0f
    /** Radians turned since it was asked for, and seconds. */
    private var turned = 0f
    private var asked = 0f
    private val bits = ArrayList<Bit>()
    private val glitter = Glitter()
    private val rnd = Random(31)
    private val c = Vector3(0f, 1.3f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val cracks = Ribbons(700, c, half, "glass-cracks")
    private val prints = Puffs(PRINTS * 6, c, half, "glass-prints")
    private val chips = Facets(200, c, half, "glass-chips")
    private val dust = Motes(Glitter.DUST, c, half, "glass-dust")
    private val pts = FloatArray(6 * 3)

    /** Where a hand lay: palm and fingertips on the glass, in its own frame. */
    private class Print { val x = FloatArray(6); val y = FloatArray(6); var n = 0; var age = 99f }
    private val marks = List(PRINTS) { Print() }

    private var shown = false
    private var rise = 0f
    private var step = 0
    private var want = 0
    private var covered = 0f
    private var held = 0f
    private var armed = true
    private val pinched = Poke()
    private var working = 0f
    private var front = -1f
    private var burst = -1f
    private var clock = 0f
    private var fake = 0f

    init {
        dress(glass.world, 1.4f)
        her?.let { glass.world.addChild(it.entity) }
        shroud = Shroud(ctx, "glass", -28.5f, -27.5f, glass.world)
        glass.root.addChild(meshEntity("glass-frame", PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.13f, 0.085f, 0.05f, 1f)); setRoughness(0.45f); setMetallic(0.5f); setCullingMode(MaterialCullingMode.NONE)
        }) {
            for (i in edge.indices) {
                fun p(k: Int, out: Float, z: Float): Vector3 { val t = TAU * (k % 72) / 72; val r = edge[k % 72] + out; return Vector3(cos(t) * r, sin(t) * r, z) }
                quad(p(i, -0.003f, 0.006f), p(i, 0.014f, 0.017f), p(i + 1, 0.014f, 0.017f), p(i + 1, -0.003f, 0.006f))
                quad(p(i, 0.014f, 0.017f), p(i, 0.032f, 0.002f), p(i + 1, 0.032f, 0.002f), p(i + 1, 0.014f, 0.017f))
                quad(p(i, 0.032f, 0.002f), p(i, 0.030f, -0.016f), p(i + 1, 0.030f, -0.016f), p(i + 1, 0.032f, 0.002f))
            }
        })
        ctx.wear(cracks.mesh, Shaders.params("Flow") { set("Speed", 0.03f); set("Scale", 9f); set("Warp", 0.22f); set("Core", 0.6f) }?.material, -24f)
        ctx.wear(prints.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0f) }?.material, -25f)
        ctx.wear(chips.mesh, glow(Color4(1f, 1f, 1f, 1f), 0.95f), -23f)
        ctx.wear(dust.mesh, Shaders.params("Mote")?.material, -22f)
    }

    /** A room nobody has tidied: grey walls, a floor, and a door standing a little open on something lighter. */
    private fun dress(world: Entity, wide: Float) {
        fun skin(k: Float) = UnlitMaterial.create().apply { setBaseColor(Color4(0.060f * k, 0.068f * k, 0.078f * k, 1f)); setCullingMode(MaterialCullingMode.NONE) }
        val lo = -1.62f; val hi = 0.95f; val far = -3.2f
        world.addChild(meshEntity("glass-back", skin(0.8f)) { quad(Vector3(-wide, lo, far), Vector3(wide, lo, far), Vector3(wide, hi, far), Vector3(-wide, hi, far)) })
        world.addChild(meshEntity("glass-sides", skin(0.5f)) { for (s in floatArrayOf(-wide, wide)) quad(Vector3(s, lo, 0f), Vector3(s, lo, far), Vector3(s, hi, far), Vector3(s, hi, 0f)) })
        world.addChild(meshEntity("glass-floor", skin(0.32f)) { quad(Vector3(-wide, lo, 0f), Vector3(wide, lo, 0f), Vector3(wide, lo, far), Vector3(-wide, lo, far)) })
        world.addChild(meshEntity("glass-ceiling", skin(0.22f)) { quad(Vector3(-wide, hi, 0f), Vector3(wide, hi, 0f), Vector3(wide, hi, far), Vector3(-wide, hi, far)) })
        world.addChild(meshEntity("glass-door", skin(0.18f)) { quad(Vector3(-0.95f, lo, far + 0.01f), Vector3(-0.25f, lo, far + 0.01f), Vector3(-0.25f, 0.38f, far + 0.01f), Vector3(-0.95f, 0.38f, far + 0.01f)) })
        world.addChild(meshEntity("glass-gap", skin(3.2f)) { quad(Vector3(-0.29f, lo, far + 0.02f), Vector3(-0.25f, lo, far + 0.02f), Vector3(-0.25f, 0.38f, far + 0.02f), Vector3(-0.29f, 0.38f, far + 0.02f)) })
    }

    override val atWork get() = working > 0f
    override val tall get() = shown && burst < 0f

    private suspend fun picture(name: String): TextureResource? = withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/$name.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
        .onFailure { Log.w(Kit.TAG, "glass: no $name ($it)") }.getOrNull()

    override suspend fun make() {
        pieces += Piece(5, 0.95f, 0.02f, 1.05f); delay(20)
        pieces += Piece(9, -1.10f, 0.12f, 1.15f); delay(20)
        picture("parlour_grey")?.let { t -> for (p in pieces) p.hole.world.addChild(meshEntity("glass-grey", flat().apply { setBaseColorTexture(t) }) { card(6.6f, 4.8f, 0f, 0.1f, -3.15f) }) }
        val chrome = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(Color4(0.93f, 0.96f, 0.98f, 1f)); setMetallic(1f); setRoughness(0.03f) }
        for ((i, s) in broken.shards.sortedByDescending { it.area }.take(BITS).withIndex()) {
            val e = meshEntity("glass-bit$i", chrome, s.solid(false)); e.components.set(EnvironmentLightingSettingsComponent(1f))
            pickableSphere(e, (s.reach * 1.2f).coerceAtLeast(0.05f))
            ctx.root.addChild(e.place(PARKED)); bits += Bit(s, e)
            delay(12)
        }
    }

    override fun began(l: Lesson) { if (l.beats.none { it.what == "glass_in" }) clear() }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "glass_in" -> {
                shown = true; burst = -1f; step = 0; held = 0f; armed = true
                front = if (b.flag("cracked")) 1.2f else -1f
                want = if (b.flag("cracked")) 5 else 0; step = want
                for (m in marks) m.age = 99f
                her?.let { it.gain = 0.52f; it.soft = gentle() }
                glass.open(); sounds.play("creak", 0.5f, table.world(AT))
            }
            "glass_crack" -> { front = 0f; sounds.play("crack", if (gentle()) 0.4f else 0.9f, table.world(AT)); want = 6 }
            "glass_burst" -> shatter()
            "glass_out" -> clear()
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean {
        when (b.what) {
            "glass" -> { want = (want + 1).coerceAtMost(FAR.size - 1); step = want }
            "glass_crack" -> { front = 1.2f; want = 6; step = 6 }
            else -> return super.redo(b)
        }
        return true
    }

    override fun rite(b: Beat, dt: Float): Boolean? {
        // As long as they like, up to a point: it is there to be played with, not to be passed.
        if (b.what == "shards") { asked += dt; return burst < 0f || turned > b.num("turn", 5f) && grab.all { it < 0 } || asked > b.num("seconds", 30f) }
        if (b.what != "glass") return null
        if (pinched.take()) { laid(null); return true }
        val on = (0..1).firstOrNull { k -> listOf(Joint.PALM, Joint.tip(0), Joint.tip(1)).any { j -> ctx.jointPos[k * Joint.N + j]?.let { p -> on(local(p)) } == true } }
        if (on == null) { held = 0f; armed = true; return false }
        // It has to be taken away and laid there again for each.
        if (!armed) return false
        held += dt; working = 0.3f
        if (held < 0.35f) return false
        laid(on); armed = false; held = 0f; fake = 0f
        return true
    }

    private fun on(p: Vector3) = abs(p.x) < HALF_W && abs(p.y) < HALF_H && p.z in -0.35f..0.045f

    private fun laid(hand: Int?) {
        want = (want + 1).coerceAtMost(FAR.size - 1); covered = 0.6f
        val m = marks.maxByOrNull { it.age } ?: return
        m.age = 0f; m.n = 0
        if (hand != null) for (j in intArrayOf(Joint.PALM, *Joint.TIPS)) ctx.jointPos[hand * Joint.N + j]?.let { local(it) }?.takeIf { abs(it.x) < HALF_W - 0.01f && abs(it.y) < HALF_H - 0.01f }?.let { m.x[m.n] = it.x; m.y[m.n] = it.y; m.n++ }
        sounds.play(if (want % 2 == 0) "knock" else "thump", 0.35f + 0.08f * want, table.world(AT))
        if (want >= 4) around.play(if (gentle()) "steps" else "rattle", Vector3(ctx.eye.x, ctx.eye.y, ctx.eye.z + 1.3f), 0.35f)
        Log.i(Kit.TAG, "glass: touched, she is at $want")
    }

    override fun auto(b: Beat, dt: Float): Boolean {
        if (b.what == "shards") { fakeTurn(dt); return true }
        if (b.what != "glass") return false
        fake += dt
        // Away first, then on it.
        val p = room(Vector3(0.02f, -0.02f, if (fake < 0.8f) 0.16f else 0.006f - 0.07f * smooth((fake - 0.8f) / 0.3f)))
        table.fakeHandAt(table.local(p))
        return true
    }

    /** The piece nearest the line from the eye along [dir], within [limit] radians, or -1. */
    private fun pointed(dir: Vector3, limit: Float): Int {
        var best = -1; var least = limit
        for ((i, b) in bits.withIndex()) { val a = HandPose.angle(b.at - ctx.eye, dir); if (a < least) { least = a; best = i } }
        return best
    }

    /** Pinch, and it comes nearer; twist the wrist and it turns in the hand, move the hand and it turns that way. Arcana Lab's. */
    private fun hands(dt: Float) {
        for (k in 0..1) {
            val p = ctx.poses[k]
            if (!p.tracked || burst < 2.6f) { grab[k] = -1; continue }
            val pinched = max(p.pinch[0], p.pinch[1])
            if (grab[k] < 0) {
                if (pinched < 0.75f) continue
                val i = pointed((p.indexTip ?: p.palm) - ctx.eye, 0.30f); if (i < 0 || i == grab[1 - k]) continue
                grab[k] = i; twist[k] = p.twistTotal; palm[k] = p.palm; loose[k] = 0f; sounds.glint()
                Log.i(Kit.TAG, "glass: hand $k has piece $i")
            }
            loose[k] = if (pinched < 0.5f) loose[k] + dt else 0f
            val b = bits[grab[k]]
            if (loose[k] > 0.15f) { Log.i(Kit.TAG, "glass: hand $k lets it go, turned %.1f in all".format(turned)); grab[k] = -1; continue }
            working = 0.3f
            val by = p.twistTotal - twist[k]; twist[k] = p.twistTotal; val d = p.palm - palm[k]; palm[k] = p.palm
            if (abs(by) > 0.6f || d.len() > 0.2f) continue            // the tracker jumped
            val f = b.at - ctx.eye; val l = hypot(f.x, f.z).coerceAtLeast(0.01f); val right = (d.x * -f.z + d.z * f.x) / l
            spin(b, (if (k == 1) -by else by) * 1.7f, right * 7f, -d.y * 7f)
        }
    }

    private fun spin(b: Bit, a: Float, yaw: Float, pitch: Float) {
        b.turnTo += a; b.yawTo += yaw; b.pitchTo = (b.pitchTo + pitch).coerceIn(-1.3f, 1.3f)
        val by = abs(a) + abs(yaw) + abs(pitch); turned += by; chime += by
        if (chime > 0.45f) { chime = 0f; sounds.glint() }
    }

    /** For a run with no player: takes the piece nearest straight ahead, twists it, and draws it aside. */
    private fun fakeTurn(dt: Float) {
        fake += dt
        val b = bits.getOrNull(pointed(ctx.look, 9f)) ?: return
        val d = (b.at - ctx.eye).normalized(); val s = smooth((fake - 2.5f) / 2f)
        val p = FakePose.pinch(ctx.eye + d * 0.45f + Vector3(0.10f * s, -0.05f, 0.16f)).also { it.touchK = if (fake in 0.8f..7f) 1f else 0f; it.yaw = atan2(-d.x, -d.z); it.roll = 0.9f * sin((fake - 0.8f).coerceAtLeast(0f) * 1.4f) }
        ctx.fake[1] = p
        if (fake > 9f) fake = 0f
    }

    override fun pinch(e: Entity): Boolean {
        val b = bits.firstOrNull { it.body == e }
        // By the eyes and a pinch, with no hand to follow: it turns by itself.
        if (b != null) { if (burst > 2.6f && ctx.poses.none { it.tracked }) spin(b, 0.6f, 1.5f, 0f); return burst > 2.6f }
        if (e != touch || !shown) return false; pinched.set(); return true }

    private fun shatter() {
        if (burst >= 0f) return
        burst = 0f; glass.close(); turned = 0f; asked = 0f; fake = 0f; grab.fill(-1)
        for (b in bits) { b.turn = 0f; b.turnTo = 0f; b.yaw = 0f; b.yawTo = 0f; b.pitch = 0f; b.pitchTo = 0f; b.held = 0f }
        sounds.play("crack", if (gentle()) 0.5f else 1f, table.world(AT)); sounds.play("tear", 0.4f, table.world(AT))
        for (b in bits) b.from = room(Vector3(b.s.cx * SX, b.s.cy * SY, 0f))
        repeat(if (gentle()) 160 else 420) {
            val x = (rnd.nextFloat() - 0.5f) * 2f * HALF_W; val y = (rnd.nextFloat() - 0.5f) * 2f * HALF_H; val s = 0.2f + 0.6f * rnd.nextFloat()
            // Up and aside, never at the face.
            glitter.emit(it % 5 == 0, room(Vector3(x, y, 0f)), Vector3(x * 4f * s, 0.35f * s + y, (rnd.nextFloat() - 0.7f) * 0.5f), 1.5f + 3f * rnd.nextFloat(), 0.004f + 0.006f * rnd.nextFloat(), 0.5f, rnd)
        }
        for (p in pieces) { p.film?.let { it.wear(HER); it.opacity = 1f; it.gain = 0.75f; it.soft = gentle() } }
        Log.i(Kit.TAG, "glass: burst into ${bits.size} pieces")
    }

    override fun clear() {
        shown = false; burst = -1f; front = -1f; rise = 0f; glass.close(); glass.root.move(PARKED); her?.hide()
        for (b in bits) b.body.move(PARKED)
        for (p in pieces) { p.hole.close(); p.hole.root.move(PARKED); p.film?.hide() }
        for (m in marks) m.age = 99f
    }

    /** [p] of the mirror's frame (x right, y up, z out of the glass) in the root's; and back. */
    private fun room(p: Vector3): Vector3 { val k = cos(LEAN); val s = sin(LEAN); return table.world(Vector3(AT.x + p.x, AT.y + p.y * k - p.z * s, AT.z + p.y * s + p.z * k)) }
    private fun local(p: Vector3): Vector3 { val q = table.local(p); val y = q.y - AT.y; val z = q.z - AT.z; val k = cos(LEAN); val s = sin(LEAN); return Vector3(q.x - AT.x, y * k + z * s, z * k - y * s) }

    override fun update(dt: Float) {
        clock += dt; working -= dt; covered -= dt
        glass.update(dt)
        for (p in pieces) p.hole.update(dt)
        water.update(dt, shown && burst < 0f && rise > 0.98f)
        if (water.dips != dips) { dips = water.dips; around.play("slither", room(Vector3(0f, 0f, 0f)), 0.4f) }
        if (!shown) { draw(dt); return }
        rise = ease(rise, 1f, dt, 0.5f)
        if (burst < 0f || glass.open > 0.01f) glass.root.move(Vector3(AT.x, AT.y - 0.12f * (1f - rise), AT.z), Quat(X_AXIS, LEAN), smooth(rise).coerceAtLeast(0.001f))
        else glass.root.move(PARKED)
        // She comes nearer behind a hand, or behind the player's back; never in front of their eyes.
        if (step < want && (covered > 0f || angle(room(Vector3(0f, 0f, 0f))) > 25f)) step = want
        // Her pictures may come after the lesson has begun; until then the glass is empty.
        her?.let { h -> if (h.name != HER && ghosts.has(HER)) h.wear(HER); h.opacity = if (h.name == HER) 1f else 0f; val p = Vector3(0.10f * (1f - step / 6f) + 0.01f * sin(clock * 0.4f), HEADS[step] - EYES, FAR[step]); h.entity.move(p); water.bend(h, p); h.update(dt)
            shroud?.draw(dt, Vector3(0f, 0.1f, 0.7f), p, TALL, h.opacity) }
        if (front in 0f..1.3f) front += dt * 1.6f
        if (burst >= 0f) { burst += dt; hang(dt) }
        draw(dt)
    }

    /** The pieces hang round the player and turn; she is in the two that are large enough, and only there. */
    private fun hang(dt: Float) {
        val k = smooth(burst / 2.4f)
        hands(dt)
        for ((i, b) in bits.withIndex()) {
            // All round but for straight ahead, where the table is.
            val a = table.yaw + 0.65f + (TAU - 1.3f) * i / bits.size + 0.04f * sin(clock * 0.2f + i)
            val y = ctx.eye.y - 0.15f + 0.55f * sin(i * 2.4f) + 0.02f * sin(clock * 0.6f + i)
            val to = Vector3(ctx.eye.x - sin(a) * b.r, y, ctx.eye.z - cos(a) * b.r)
            val bow = 0.25f * sin(PI.toFloat() * k)
            val p = Vector3(b.from.x + (to.x - b.from.x) * k, b.from.y + (to.y - b.from.y) * k + bow, b.from.z + (to.z - b.from.z) * k)
            // In the hand it is near, square to the eye and larger; let go, it drifts back and keeps the turn it was given.
            b.held = ease(b.held, if (i == grab[0] || i == grab[1]) 1f else 0f, dt, if (i == grab[0] || i == grab[1]) 0.25f else 0.9f)
            val h = b.held; val far = (p - ctx.eye).len().coerceAtLeast(0.01f)
            b.at = ctx.eye + (p - ctx.eye) * ((far + (0.62f.coerceAtMost(far) - far) * h) / far)
            b.turn = ease(b.turn, b.turnTo, dt, 0.12f); b.yaw = ease(b.yaw, b.yawTo, dt, 0.12f); b.pitch = ease(b.pitch, b.pitchTo, dt, 0.12f)
            b.body.move(b.at, yawQuat(atan2(ctx.eye.x - b.at.x, ctx.eye.z - b.at.z) + 0.5f * (1f - h) * sin(clock * 0.3f + b.s.phase) + b.yaw) * Quat(X_AXIS, b.pitch) * Quat(Z_AXIS, b.turn) *
                Quat(b.s.tiltAxis, b.s.tilt * (1f - 0.6f * h) + 2.5f * (1f - k)), 1.1f + 0.5f * h)
        }
        for ((i, p) in pieces.withIndex()) {
            if (burst > 1.2f && p.hole.open == 0f) p.hole.open()
            val a = table.yaw + p.a; val at = Vector3(ctx.eye.x - sin(a) * p.away, ctx.eye.y + p.up + 0.015f * sin(clock * 0.5f + i * 2f), ctx.eye.z - cos(a) * p.away)
            p.hole.root.move(at, yawQuat(atan2(ctx.eye.x - at.x, ctx.eye.z - at.z)))
            p.film?.let { f -> f.entity.move(Vector3(0.04f * sin(clock * 0.3f + i), -EYES - 0.01f, -0.55f)); f.update(dt) }
        }
    }

    private fun draw(dt: Float) {
        cracks.begin(); prints.begin(); chips.begin(); dust.begin()
        cracks.eye(ctx.eye); prints.eye(ctx.eye)
        if (shown && burst < 0f) {
            if (front > 0f) for (k in broken.cracks) {
                val run = ((front - k.from) / k.span).coerceIn(0f, 1f); if (run <= 0.02f) continue
                for (i in 0 until 6) {
                    val q = run * i / 5f; val j = if (i == 0) 0f else 0.004f * sin(k.seed * 40f + i * 2.7f)
                    // Kept inside the frame.
                    var x = (k.ax + (k.bx - k.ax) * q) * SX + j; var y = (k.ay + (k.by - k.ay) * q) * SY + j
                    val r = kotlin.math.hypot(x, y); val most = outline(atan2(y, x)) - 0.004f
                    if (r > most) { x *= most / r; y *= most / r }
                    val p = room(Vector3(x, y, 0.008f)); pts[i * 3] = p.x; pts[i * 3 + 1] = p.y; pts[i * 3 + 2] = p.z
                }
                cracks.color(0.50f, 0.60f, 0.70f, 0.75f); cracks.ribbon(pts, 6, k.w * 0.75f, k.seed, eaten = { q -> 0.15f + 0.3f * q })
            }
            for (m in marks) {
                m.age += dt; if (m.age > LAST) continue
                val a = 0.42f * smooth(m.age / 0.3f) * (1f - m.age / LAST)
                for (i in 0 until m.n) { val p = room(Vector3(m.x[i], m.y[i], 0.007f)); prints.color(0.42f, 0.48f, 0.54f, a); prints.puff(p.x, p.y, p.z, if (i == 0) 0.085f else 0.032f, i * 0.17f, 0.1f) }
            }
        }
        glitter.update(dt, clock, ctx.floor); glitter.draw(dust, chips, ctx.eye)
        cracks.end(); prints.end(); chips.end(); dust.end()
    }

    private companion object {
        const val HALF_W = 0.155f
        const val HALF_H = 0.215f
        /** From the middle of a broken pane to its edge, Arcana Lab's to ours. */
        const val SX = 0.40f
        const val SY = 0.74f
        val AT = Vector3(0.09f, 0.255f, -0.19f)
        const val LEAN = -0.10f
        const val TALL = 1.95f
        /** From her feet to her eyes. */
        const val EYES = 1.80f
        const val BITS = 22
        const val PRINTS = 4
        /** Seconds a print stays on the glass. */
        const val LAST = 26f
        const val HER = "lilith"
        val FAR = floatArrayOf(-2.9f, -2.4f, -1.9f, -1.45f, -1.0f, -0.66f, -0.44f, -0.30f)
        /** How high her eyes are in the glass at each step: she stoops as she comes. */
        val HEADS = floatArrayOf(0.18f, 0.18f, 0.16f, 0.13f, 0.10f, 0.07f, 0.05f, 0.04f)

        /** The outline, square below and round above: metres from the middle at the angle [a]. */
        fun outline(a: Float): Float {
            val n = if (sin(a) > 0f) 2.3f else 9f
            return ((abs(cos(a)) / HALF_W).pow(n) + (abs(sin(a)) / HALF_H).pow(n)).pow(-1f / n)
        }
    }
}
