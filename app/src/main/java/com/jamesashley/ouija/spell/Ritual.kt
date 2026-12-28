package com.jamesashley.ouija.spell

import com.jamesashley.ouija.core.Poke
import android.util.Log
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynLines
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.disc
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The great rite: five candles round the seal, the hand laid on it, the small one that comes up through it, and at the
 * end the triangle on the ground. [watched]: whether a point is being looked at.
 */
class Ritual(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val tapers: Candles, private val watched: (Vector3) -> Boolean) {
    private val white = Color4(1f, 1f, 1f, 1f)

    private inner class Candle(val at: Vector3, seed: Float) {
        val taper = tapers.taper("blood", TALL, seed)
        val root get() = taper.root
        var lit = false
            set(v) { field = v; taper.light(v) }
        var near = 0f
        init { pickable(root, Vector3(0.08f, 0.12f, 0.08f)); table.root.addChild(root) }
    }

    private val candles = ArrayList<Candle>()
    /** The five candles, one at a time, so that the frames are not held. Once, before anything else. */
    suspend fun make() = repeat(5) { k -> val a = TAU * k / 5; candles += Candle(Vector3(0.215f * sin(a), 0f, -0.215f * cos(a)), k * 1.7f); delay(12) }
    /**
     * The one flame that the lit candles amount to for something standing at [p], in the table's frame: the nearer count
     * for more. Null when none burns. Its strength is [glowing].
     */
    fun flame(p: Vector3): Vector3? {
        var x = 0f; var z = 0f; var w = 0f
        for (c in candles) if (c.lit) { val dx = c.at.x - p.x; val dz = c.at.z - p.z; val k = c.taper.burn / (dx * dx + dz * dz).coerceAtLeast(0.01f); x += c.at.x * k; z += c.at.z * k; w += k }
        return if (w < 0.01f) null else Vector3(x / w, TALL + 0.02f, z / w)
    }
    val glowing get() = candles.sumOf { if (it.lit) it.taper.burn.toDouble() else 0.0 }.toFloat().coerceAtMost(1f)
    private var out = false
    /** Seconds since the candles were told to die; negative: they were not. */
    private var dying = -1f
    private var clock = 0f

    /** The player's hand is on the seal now. */
    var holding = false
        private set
    /** How far the present calling has come, 0..1. */
    var power = 0f
        private set
    private var poke = 0f
    private val pinched = Poke()

    private val pool = meshEntity("rite-pool", UnlitMaterial.create().apply { setBaseColor(Color4(0.004f, 0.002f, 0.004f, 1f)) }) { disc(Vector3(0f, 0f, 0f), UP, 1f, 48) }
        .place(PARKED).also { table.root.addChild(it) }
    // Without depth: the clear corners of its picture cut a square out of the light round the table.
    private val smallSkin = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false) }
    private val small = ModelEntity(MeshResource.createPlane(SMALL * 0.88f, SMALL), smallSkin).place(PARKED).also { table.root.addChild(it) }
    private var pictures: List<TextureResource?> = emptyList()
    private var smallAge = -1f
    private var turning = false
    /** Seconds it has waited for the player to look away. */
    private var stared = 0f
    private var wrong = false

    private val ground = DynLines(420, Vector3(0f, 0.5f, 0f), Vector3(4f, 2.5f, 4f), "rite-ground")
    private var triangle = -1f
    private var centre = Vector3(0f, 0f, 0f)
    private var heading = 0f

    init { ctx.root.addChild(ModelEntity(ground.mesh, glow(white, 0.95f)).place(Vector3(0f, 0f, 0f))) }

    /** Loads the pictures, before the lesson that shows them. */
    suspend fun prepare() {
        if (pictures.isEmpty()) pictures = withContext(Dispatchers.IO) { listOf("soot", "soot_wrong").map { n ->
            runCatching { TextureResource.load("unseen/$n.png", LoadType.FROM_ASSETS).also { it.toGlobal() } }.onFailure { Log.w(Kit.TAG, "ritual: no $n ($it)") }.getOrNull()
        } }
        pictures.first()?.let { smallSkin.setBaseColorTexture(it) }
    }

    fun candlesIn() { out = true; dying = -1f; for (c in candles) { c.lit = false; c.taper.out(); c.root.move(c.at) } }

    /** True once a fingertip has woken every candle. */
    fun wake(dt: Float): Boolean {
        val tips = (0..1).flatMap { k -> listOfNotNull(ctx.jointPos[k * Joint.N + Joint.tip(0)], ctx.jointPos[k * Joint.N + Joint.tip(1)]) }
        for (c in candles) if (!c.lit) {
            val wick = table.world(Vector3(c.at.x, TALL + 0.012f, c.at.z))
            c.near = if (tips.any { dist(it, wick) < 0.05f }) c.near + dt else 0f
            if (c.near > 0.25f) light(c)
        }
        return candles.all { it.lit }
    }
    private fun light(c: Candle) { c.lit = true; sounds.play("flame", 0.6f, table.world(c.at)) }

    /** True once a palm has lain on the seal for [seconds] in all; lifted, what was done drains away again. */
    fun hold(dt: Float, seconds: Float): Boolean {
        val palm = (0..1).any { k ->
            val p = ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) } ?: return@any false
            abs(p.x) < 0.15f && abs(p.z) < 0.16f && p.y in -0.02f..0.13f
        }
        if (pinched.take()) poke = 12f
        poke = (poke - dt).coerceAtLeast(0f)
        val on = palm || poke > 0f
        if (on && !holding) sounds.play("whisper", 0.4f)
        holding = on
        power = (power + (if (on) dt / seconds else -dt / (seconds * 1.5f))).coerceIn(0f, 1f)
        if (power < 1f) return false
        holding = false
        return true
    }

    /** Puts back what [what] had left when the lesson was left. */
    fun redo(what: String) {
        when (what) {
            "points" -> candlesIn()
            "wake" -> for (c in candles) c.lit = true
            "call" -> { call(); smallAge = 6f }
            "small_turn" -> { turning = true; wrong = true; pictures.getOrNull(1)?.let { smallSkin.setBaseColorTexture(it) } }
        }
    }

    /** Answers the calling: the power is spent. */
    fun spend() { power = 0f; holding = false }
    fun call() { smallAge = 0f; wrong = false; turning = false; stared = 0f; spend() }
    /** It changes the next time it is not looked at. */
    fun turnSmall() { turning = true }
    val changing get() = turning && !wrong

    fun snuff() { dying = 0f }
    fun drawTriangle() { triangle = 0f; centre = Vector3(ctx.eye.x, ctx.floor + 0.015f, ctx.eye.z); heading = table.yaw }

    fun pinch(e: Entity): Boolean {
        val c = candles.firstOrNull { it.root == e } ?: return false
        if (!c.lit) light(c) else pinched.set()
        return true
    }

    fun autoplay(what: String) {
        when (what) {
            "wake" -> candles.firstOrNull { !it.lit }?.let { table.fakeHandAt(Vector3(it.at.x, TALL + 0.02f, it.at.z)) }
            "hold" -> table.fakeHandAt(Vector3(-0.04f, 0.05f, -0.08f))
        }
    }

    fun clear() {
        out = false; for (c in candles) { c.lit = false; c.taper.out(); c.root.move(PARKED) }
        power = 0f; holding = false; smallAge = -1f; small.move(PARKED); pool.move(PARKED); triangle = -1f; dying = -1f
    }

    fun update(dt: Float) {
        clock += dt
        if (dying >= 0f) { dying += dt; for ((i, c) in candles.withIndex()) if (c.lit && dying > 0.5f + 0.6f * i) { c.lit = false; sounds.play("flame", 0.25f, table.world(c.at)) } }
        // The flames stand up and redden as the calling grows.
        if (out) { val eye = table.local(ctx.eye); for (c in candles) c.taper.update(dt, c.at, eye, power) }
        if (smallAge >= 0f) smallOne(dt)
        paint(dt)
    }

    private fun smallOne(dt: Float) {
        smallAge += dt
        val k = smooth((smallAge - 0.6f) / 1.8f)
        pool.move(Vector3(0f, 0.004f, 0f), null, (0.11f * smooth(smallAge / 0.7f) * (1f - smooth((smallAge - 2.8f) / 1.0f))).coerceAtLeast(0.001f))
        // Up through the seal, then a few hops to the corner of the table, where it stays.
        val go = smooth((smallAge - 3.2f) / 2.4f)
        val hop = abs(sin(go * PI.toFloat() * 3)) * 0.03f
        // On its feet, whatever its size.
        val size = if (wrong) 1.18f else 1f
        val p = Vector3(0.30f * go, -0.10f + (0.10f + SMALL / 2 * size) * k + hop + 0.0015f * (1f + sin(clock * 3f)), -0.16f * go)
        val eye = table.local(ctx.eye)
        small.move(p, yawQuat(atan2(eye.x - p.x, eye.z - p.z)), size)
        if (turning) stared += dt
        // While nobody looks; but whoever will not look away is not kept waiting for ever.
        if (turning && !wrong && (stared > STARE || !watched(table.world(p)))) { wrong = true; pictures.getOrNull(1)?.let { smallSkin.setBaseColorTexture(it) }; Log.i(Kit.TAG, "ritual: the small one has changed") }
    }

    private fun paint(dt: Float) {
        ground.begin()
        if (triangle >= 0f) {
            triangle = (triangle + dt / 5f).coerceAtMost(1f)
            val beat = 0.75f + 0.25f * sin(clock * 2.1f)
            for ((r, w) in listOf(1.45f to 0.022f, 1.28f to 0.008f)) {
                fun corner(i: Int): Vector3 { val a = heading + TAU * (i % 3) / 3; return Vector3(centre.x - sin(a) * r, centre.y, centre.z - cos(a) * r) }
                val steps = 60
                for (i in 0 until (steps * triangle).toInt()) {
                    val s = i * 3 / steps; val u = (i * 3 % steps) / steps.toFloat(); val v = u + 3f / steps
                    val a = corner(s); val b = corner(s + 1)
                    fun at(t: Float) = Vector3(a.x + (b.x - a.x) * t, a.y, a.z + (b.z - a.z) * t)
                    ground.color(0.95f * beat, 0.05f, 0.06f, 0.95f)
                    ground.rod(at(u), at(v), w)
                }
            }
        }
        ground.end()
    }

    private companion object { /** Metres the small one is high. */ const val SMALL = 0.17f; const val TALL = 0.068f; const val STARE = 12f }
}
