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
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.DynQuads
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Runes
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The fourth playthrough's other place. Loose leaves of the book, touched one lot after another, fly up and make a door;
 * it opens on a plain at night; then the player's walls go, and there is only the plain, with the door left standing in
 * it and [Buer] going round. The plain is a painted shell about the player's eye (see [Buer.SHELL]) with grass on the floor.
 * [alone] is called when there should be nobody else here but him.
 */
class Beyond(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around,
             private val gentle: () -> Boolean, private val alone: () -> Unit) : Act() {
    private val him = Buer(ctx, around, gentle)
    /** The painted plain, all round the eye in sectors, each with its own skin so that it can come by itself. */
    private val shellAt = Entity().also { ctx.root.addChild(it.place(PARKED)) }
    private val skins = List(SECTORS) { UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false); setApplyToneMapping(false); setOpacity(0f) } }
    private val field = Entity().also { ctx.root.addChild(it.place(PARKED)) }
    private val grass: Entity
    private val stars = Motes(STARS, Vector3(0f, 1.5f, 0f), Vector3(4f, 4f, 4f), "beyond-stars")
    private val paper = DynQuads(LEAVES.size, Vector3(0f, 1.2f, 0f), Vector3(4f, 3f, 4f), "beyond-leaves")
    private val ink = DynLines(LEAVES.size * 14, Vector3(0f, 1.2f, 0f), Vector3(4f, 3f, 4f), "beyond-ink")
    private val door = Breach(ctx.root, PARKED, Quat.identity(), 1f, 0, Breach.rect(WIDE / 2, HIGH / 2))
    private val stacks = List(3) { Entity().also { e -> pickable(e, Vector3(0.11f, 0.06f, 0.14f)); table.root.addChild(e.place(PARKED)) } }

    private var out = false
    private var rise = 0f
    private val laid = BooleanArray(3)
    private val flown = FloatArray(LEAVES.size)
    private var pinched = -1
    private val poke = Poke()
    private var near = 0f
    private var taken = 0f
    override val hides get() = taken > 0.06f
    private var goal = 0f
    private var drawn = -1f
    private var seat = Vector3(0f, 0f, 0f)
    private var awake = false
    private var forgetting = -1f
    private var clock = 0f
    private var blank = true

    init {
        val rnd = Random(44)
        grass = meshEntity("beyond-grass", UnlitMaterial.create().apply { setBaseColor(Color4(0.052f, 0.046f, 0.030f, 1f)); setCullingMode(MaterialCullingMode.NONE) }) {
            repeat(900) {
                val a = rnd.nextFloat() * TAU; val r = 0.5f + 1.95f * kotlin.math.sqrt(rnd.nextFloat()); val h = 0.05f + 0.16f * rnd.nextFloat() * rnd.nextFloat() + 0.03f
                val x = cos(a) * r; val z = sin(a) * r; val b = rnd.nextFloat() * TAU; val w = 0.004f
                val t = Vector3(x + 0.5f * h * cos(b), h, z + 0.5f * h * sin(b))
                quad(Vector3(x - w * sin(b), 0f, z + w * cos(b)), Vector3(x + w * sin(b), 0f, z - w * cos(b)), t, t)
            }
        }.also { field.addChild(it.place(Vector3(0f, 0f, 0f))) }
        ctx.wear(stars.mesh, Shaders.params("Mote")?.material, -60f)
        ctx.root.addChild(ModelEntity(paper.mesh, flat()).place(Vector3(0f, 0f, 0f)))
        ctx.wear(ink.mesh, glow(Color4(1f, 1f, 1f, 1f), 0.9f), -30f)
    }

    override suspend fun make() {
        for ((i, m) in skins.withIndex()) { shellAt.addChild(meshEntity("beyond-sector", m) {
            for (k in 0 until STEPS) for (j in 0 until BANDS) {
                val a0 = TAU * (i + k / STEPS.toFloat()) / SECTORS; val a1 = TAU * (i + (k + 1f) / STEPS) / SECTORS
                val e0 = FOOT + (HIGHEST - FOOT) * j / BANDS; val e1 = FOOT + (HIGHEST - FOOT) * (j + 1) / BANDS
                // Each part of the sky ends in a torn edge, and the next begins in the same one: while only some of it has
                // come, it meets the room as a tear does and not along a ruler.
                fun torn(n: Int, row: Int): Float { val s = n % (SECTORS * STEPS); val h = sin(s * 12.9898f + row * 78.233f) * 43758.547f; return (0.5f * sin(row * 0.55f + s * 2.1f) + (h - kotlin.math.floor(h) - 0.5f)) * 0.75f * TAU / (SECTORS * STEPS) }
                fun q(a: Float, e: Float) = Vector3(R * cos(e) * cos(a), R * sin(e), R * cos(e) * sin(a))
                // The picture goes half way round and then back again, so that it meets itself.
                fun u(a: Float) = (1f - abs(a / PI.toFloat() - 1f)).coerceIn(0.004f, 0.996f)
                fun v(e: Float) = ((e - LOW) / (HIGHEST - LOW)).coerceIn(0.004f, 0.996f)
                val n = i * STEPS + k; val a = a0 + torn(n, j); val b = a1 + torn(n + 1, j); val c = a1 + torn(n + 1, j + 1); val f = a0 + torn(n, j + 1)
                quadUv(q(a, e0), q(b, e0), q(c, e1), q(f, e1), Vector2(u(a), v(e0)), Vector2(u(b), v(e0)), Vector2(u(c), v(e1)), Vector2(u(f), v(e1)))
            }
        }.also { it.components.set(SortAsUIElementComponent(-70f)) }); delay(12) }
    }

    override val mouth get() = if (awake) him.mouth else null

    /** His song: it begins low as the paper door opens, and has grown by when the walls are gone. It is for going through; the later lessons have their own. */
    private var song = false
    override val tune get() = if (song) "song_buer" else null

    private var hung = false
    private suspend fun load() {
        him.load()
        if (hung) return
        hung = true
        val t = picture() ?: return
        for (m in skins) m.setBaseColorTexture(t)
        strips(door.world, t)
    }

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 4 && lesson in 5..7) { load() } }

    override fun began(l: Lesson) {
        val there = l.beats.any { it.what == "beyond" }
        forgetting = -1f; awake = false; song = false
        if (!there && l.beats.none { it.what == "leaves" }) { clear(); return }
        ctx.scope.launch { load() }
        if (there) him.carry() else him.clear()
        seat = ctx.eye; drawn = -1f
        if (there) { out = true; rise = 1f; laid.fill(true); flown.fill(1f); taken = maxOf(taken, 0.99f); goal = 1f }
        else { taken = 0f; goal = 0f; out = false; rise = 0f; laid.fill(false); flown.fill(0f); door.close() }
    }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "leaves" -> { out = true; rise = 0f; sounds.play("page", 0.8f, table.at) }
            "door_open" -> { song = true; alone(); door.open(); sounds.play("creak", 0.9f, middle()); around.play("blow", middle(), 0.5f) }
            "plain" -> { song = true; goal = b.num("to", 1f); sounds.play("stone", 0.6f); around.play("blow", Vector3(ctx.eye.x, ctx.eye.y, ctx.eye.z + 1.5f), if (gentle()) 0.3f else 0.6f) }
            "beyond" -> {}
            "wheel" -> him.circle(b.num("to"), table.yaw)
            "wake_buer" -> { awake = true; him.wake(); alone(); sounds.play("breath", if (gentle()) 0.5f else 1f, middle()) }
            // The game does its own part of these as well.
            "collect" -> { him.haul(); return false }
            "nearer" -> { him.nearer(); return false }
            "forget" -> { forgetting = 0f; return false }
            else -> return false
        }
        return true
    }

    override fun redo(b: Beat): Boolean {
        if (b.what == "lay") laid[(b.num("n", 1f).toInt() - 1).coerceIn(0, 2)] = true else if (!super.redo(b)) return false
        taken = goal
        return true
    }

    override fun rite(b: Beat, dt: Float): Boolean? {
        if (b.what != "lay") return null
        val n = (b.num("n", 1f).toInt() - 1).coerceIn(0, 2)
        val at = table.world(STACKS[n])
        val now = poke.take() && pinched == n
        val on = now || (0..1).any { k -> intArrayOf(0, 1).any { f -> ctx.jointPos[k * Joint.N + Joint.tip(f)]?.let { dist(it, at) < 0.065f } == true } }
        near = if (on) near + dt else 0f
        if (near < 0.15f && !now) return false
        near = 0f; pinched = -1; laid[n] = true
        sounds.play("page", 0.9f, at)
        return true
    }

    override fun auto(b: Beat, dt: Float): Boolean { if (b.what != "lay") return false; table.fakeHandAt(STACKS[(b.num("n", 1f).toInt() - 1).coerceIn(0, 2)]); return true }

    override fun pinch(e: Entity): Boolean { val n = stacks.indexOf(e); if (n < 0 || !out || laid[n]) return false; pinched = n; poke.set(); return true }

    override fun clear() {
        out = false; rise = 0f; taken = 0f; goal = 0f; drawn = -1f; awake = false; song = false; forgetting = -1f; laid.fill(false); flown.fill(0f); pinched = -1; near = 0f
        him.clear(); door.close(); door.root.move(PARKED); shellAt.move(PARKED); field.move(PARKED); for (s in stacks) s.move(PARKED)
    }

    /** The middle of the doorway, in the root's frame. */
    private fun middle(): Vector3 { val p = table.world(Vector3(DOOR.x, 0f, DOOR.z)); return Vector3(p.x, ctx.floor + HIGH / 2 + 0.03f, p.z) }

    override fun update(dt: Float) {
        clock += dt
        him.update(dt); door.update(dt)
        if (forgetting >= 0f) {
            val was = forgetting; forgetting += dt
            if (was < 0.6f && forgetting >= 0.6f) { him.banish(); awake = false }
            if (was < 4.4f && forgetting >= 4.4f) { goal = 0f; out = false; door.close() }
            if (forgetting > 11f) clear()
        }
        taken += (goal - taken).coerceIn(-dt * 0.22f, dt * 0.09f)
        // With the plain on both sides of it the door is only a frame: its own picture of the plain would hide him as he goes by behind.
        if (taken >= 0.999f && door.open > 0f) door.vanish()
        rise = ease(rise, if (out) 1f else 0f, dt, 0.5f)
        leaves(dt)
        if (taken > 0.001f) {
            shellAt.move(ctx.eye); field.move(Vector3(seat.x, ctx.floor + 0.006f, seat.z))
            if (abs(taken - drawn) > 0.002f || taken != drawn && (taken == goal)) { drawn = taken; plain() }
            grass.move(Vector3(0f, -0.25f * (1f - smooth((taken - 0.6f) / 0.4f)), 0f))
        } else if (drawn > 0f) { drawn = 0f; shellAt.move(PARKED); field.move(PARKED) }
        heavens()
    }

    /** Lets in as much of the plain as has come, those parts by the door first. */
    private fun plain() {
        val d = middle() - ctx.eye; val to = kotlin.math.atan2(d.z, d.x)
        for ((i, m) in skins.withIndex()) {
            var t = abs(TAU * (i + 0.5f) / SECTORS - to) % TAU; if (t > PI) t = TAU - t
            m.setOpacity(smooth((taken * 1.2f - 0.86f * t / PI.toFloat()) / 0.12f))
        }
        if (taken == goal) Log.i(Kit.TAG, "beyond: plain %.2f".format(taken))
    }

    /** Stars that nobody has names for: they stand in rings, and the rings turn. */
    private fun heavens() {
        val k = smooth((taken - 0.7f) / 0.3f)
        if (k <= 0f && blank) return
        stars.begin()
        if (k > 0f) for (i in 0 until STARS) {
            val ring = i % 7; val s = (i * 0.618f) % 1f
            val up = 0.22f + 0.19f * ring + 0.025f * sin(i * 2.3f); val a = TAU * PLACE[i] + clock * 0.012f * (if (ring % 2 == 0) 1f else -1f)
            val b = k * (0.55f + 0.35f * s) * (0.9f + 0.1f * sin(clock * 1.1f + i))
            stars.color(0.95f * b, 0.88f * b, 0.80f * b)
            stars.mote(ctx.eye.x + 2.6f * cos(up) * cos(a), ctx.eye.y + 2.6f * sin(up), ctx.eye.z + 2.6f * cos(up) * sin(a), 0.010f + 0.022f * s * s, ctx.eye.x, ctx.eye.y, ctx.eye.z)
        }
        stars.end(); blank = k <= 0f
    }

    private var papers = false
    private fun leaves(dt: Float) {
        if (rise < 0.01f) { if (papers) { paper.begin(); paper.end(); ink.begin(); ink.end(); papers = false; door.root.move(PARKED); for (s in stacks) s.move(PARKED) }; return }
        papers = true
        val m = middle(); door.root.move(m, yawQuat(table.yaw))
        for ((n, s) in stacks.withIndex()) s.move(if (laid[n]) PARKED else STACKS[n])
        val x = table.world(Vector3(1f, 0f, 0f)) - table.world(Vector3(0f, 0f, 0f)); val z = table.world(Vector3(0f, 0f, 1f)) - table.world(Vector3(0f, 0f, 0f)); val y = Vector3(0f, 1f, 0f)
        paper.begin(); ink.begin()
        for ((i, l) in LEAVES.withIndex()) {
            if (laid[l.lot]) flown[i] = (flown[i] + dt / (1.1f + 0.22f * (i % 3))).coerceAtMost(1f)
            val k = smooth(flown[i])
            // From flat on the table, over in the air, to its place in the door.
            val from = table.world(STACKS[l.lot] + Vector3(0.006f * sin(i * 2f), 0.006f * (i % 3) + 0.012f * sin(clock * 1.1f + l.lot), 0f))
            val to = m + x * l.x + y * (l.y - HIGH / 2) + z * 0.02f
            val p = lerp(from, to, k) + y * (0.35f * sin(PI.toFloat() * k))
            val lean = 0.5f * PI.toFloat() * (1f - k); val spin = l.turn * k + (1f - k) * 0.2f * sin(i * 3f) + TAU * k * (if (k < 1f) 1f else 0f)
            val u0 = x; val v0 = y * cos(lean) + z * -sin(lean)
            val u = (u0 * cos(spin) + v0 * sin(spin)).normalized(); val v = (v0 * cos(spin) - u0 * sin(spin)).normalized()
            val w = (0.045f + (l.w / 2 - 0.045f) * k) * rise; val h = (0.060f + (l.h / 2 - 0.060f) * k) * rise
            val s = 0.82f + 0.18f * ((i * 0.618f) % 1f)
            paper.color(0.46f * s, 0.36f * s, 0.22f * s)
            paper.quad(p - u * w - v * h, p + u * w - v * h, p + u * w + v * h, p - u * w + v * h)
            // A cut frame and a sign: the grain of the block shows in neither.
            val n = Vector3(u.y * v.z - u.z * v.y, u.z * v.x - u.x * v.z, u.x * v.y - u.y * v.x) * 0.003f
            val a = w * 0.86f; val b = h * 0.90f; val o = p + n
            ink.color(0.05f, 0.032f, 0.022f, 0.9f)
            ink.rod(o - u * a - v * b, o + u * a - v * b, 0.004f * rise); ink.rod(o + u * a - v * b, o + u * a + v * b, 0.004f * rise)
            ink.rod(o + u * a + v * b, o - u * a + v * b, 0.004f * rise); ink.rod(o - u * a + v * b, o - u * a - v * b, 0.004f * rise)
            Runes.draw(ink, i * 3 + 2, o, u, v, minOf(a, b) * 1.1f, 0.005f * rise)
        }
        paper.end(); ink.end()
    }

    /** A leaf of the door: the lot it lies in, its middle from the foot of the door, its size and its turn. */
    private class Leaf(val lot: Int, val x: Float, val y: Float, val w: Float, val h: Float, val turn: Float)

    companion object {
        /** The painted plain (tools/art/ghosts.py, plain). */
        suspend fun picture(): TextureResource? = withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/plain.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
            .onFailure { Log.w(Kit.TAG, "beyond: no plain ($it)") }.getOrNull()

        /** The plain as it is seen through a door, from a little way behind it: the horizon at the height of the eyes. */
        fun strips(into: Entity, t: TextureResource) {
            into.addChild(meshEntity("beyond-through", flat().apply { setBaseColorTexture(t) }) { val h = 13f; val w = h * 2f; card(w, h, 0f, h * (0.5f - HORIZON) + 0.35f, -6f) })
        }

        private const val WIDE = 0.78f
        private const val HIGH = 1.84f
        /** The foot of the door, in the table's frame: beyond the table, to the right of Koko and her words. */
        private val DOOR = Vector3(0.72f, 0f, -1.35f)
        private val STACKS = listOf(Vector3(-0.02f, 0.055f, 0.04f), Vector3(0.14f, 0.055f, 0.0f), Vector3(0.30f, 0.055f, 0.04f))
        private val LEAVES = listOf(
            Leaf(0, -0.24f, 0.03f, 0.50f, 0.12f, 0.02f), Leaf(0, 0.24f, 0.03f, 0.50f, 0.12f, -0.03f),
            Leaf(1, -0.45f, 0.34f, 0.17f, 0.56f, 0.02f), Leaf(1, 0.45f, 0.34f, 0.17f, 0.56f, -0.02f), Leaf(1, -0.45f, 0.88f, 0.17f, 0.56f, -0.03f),
            Leaf(1, 0.45f, 0.88f, 0.17f, 0.56f, 0.02f), Leaf(1, -0.45f, 1.42f, 0.17f, 0.56f, 0.01f), Leaf(1, 0.45f, 1.42f, 0.17f, 0.56f, 0.03f),
            Leaf(2, -0.36f, 1.82f, 0.36f, 0.20f, 0.30f), Leaf(2, 0f, 1.92f, 0.42f, 0.22f, 0f), Leaf(2, 0.36f, 1.82f, 0.36f, 0.20f, -0.30f),
        )
        private const val R = 2.7f
        /** The foot of the picture, in radians up, and how far down the shell goes on with its lowest row. */
        private const val LOW = -1.05f
        private const val FOOT = -1.55f
        /** The top of the picture, in radians up: nearly overhead. */
        private const val HIGHEST = 1.5707f
        private const val BANDS = 60
        private const val SECTORS = 24
        private const val STEPS = 2
        /** How far up the picture the horizon is. */
        private const val HORIZON = 0.40f
        private const val STARS = 210
        private val PLACE = Random(12).let { r -> FloatArray(STARS) { r.nextFloat() } }
    }
}
