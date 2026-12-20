package com.jamesashley.ouija.board

import android.util.Log
import com.jamesashley.ouija.core.Board
import com.jamesashley.ouija.core.P2
import com.jamesashley.ouija.core.Planchette
import com.jamesashley.ouija.core.TableFit
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakeHand
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.MeshBuilder
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.disc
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
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin

/**
 * The board on the table and the planchette on the board. [root] lies at the board's centre on the table top, its -z
 * pointing away from the player; everything that stands on the table is its child. The rules are in core's [Planchette].
 */
class BoardSet(private val ctx: SceneContext) {
    val root = Entity().place(PARKED).also { ctx.root.addChild(it) }
    val planchette = Planchette()
    var at = Vector3(0f, 0.75f, -0.5f)
        private set
    var yaw = 0f
        private set
    /** How fast the planchette is moving, metres a second. */
    var speed = 0f
        private set
    /** On a table the room scan found (else on the stand-in). */
    var real = false
        private set

    /** Where the table has room beside the board: -1 on the left, if it has, or else 1. */
    var side = -1f
        private set

    /** The edge of the table's top, in the root's frame. */
    var outline: List<Vector3> = emptyList()
        private set

    private val board = Entity().place(PARKED).also { root.addChild(it) }
    private val heart = Entity()
    /** The light that answers a hand on the planchette. */
    private val halo = Shaders.params("Soft") { set("Color", Color4(0.15f, 1f, 0.78f, 1f)); set("Gain", 0f) }
    private val glass = glow(Color4(0.75f, 0.9f, 1f, 1f), 0.16f)
    private var glassNow = 0.16f
    private var touch = 0f
    private var clock = 0f
    private val standIn: Entity
    /** 0 put away, 1 out. */
    private var out = 0f
    var shown = false
    /** Where a gaze-and-pinch drag holds the planchette, for players without hand tracking. */
    private var dragged: P2? = null

    init {
        val wood = pbr(Color4(0.10f, 0.055f, 0.03f, 1f), 0.5f)
        board.addChild(ModelEntity(MeshResource.createBox(Vector3(Board.W + 0.012f, THICK, Board.H + 0.012f), 0.004f), wood).place(Vector3(0f, THICK / 2, 0f)))
        val face = pbr(Color4(1f, 1f, 1f, 1f), 0.42f)
        runCatching { face.setBaseColorTexture(TextureResource.load("board/board.jpg", LoadType.FROM_ASSETS)) }
            .onFailure { Log.w(Kit.TAG, "board: no picture ($it)") }
        board.addChild(meshEntity("board-face", face) {
            val w = Board.W / 2; val h = Board.H / 2; val y = THICK + 0.0006f
            quadUv(Vector3(-w, y, h), Vector3(w, y, h), Vector3(w, y, -h), Vector3(-w, y, -h), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        })
        buildHeart()
        board.addChild(heart.place(spot(Board.HOME)))
        standIn = buildStandIn()
    }

    private fun pbr(c: Color4, rough: Float) = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
        setBaseColor(c); setRoughness(rough); setMetallic(0f); setCullingMode(MaterialCullingMode.NONE)
    }

    /** A teardrop with a round window, its point away from the player, on three felt feet. */
    private fun buildHeart() {
        val n = 48
        fun rim(i: Int): P2 {
            val t = (2 * PI * (i % n) / n).toFloat()
            return P2(0.052f * sin(t) * sin(t / 2).pow(1.1f), 0.004f + 0.060f * cos(t))
        }
        fun hole(i: Int): P2 { val p = rim(i); val l = hypot(p.x, p.y).coerceAtLeast(1e-4f); return P2(p.x / l * WINDOW, p.y / l * WINDOW) }
        fun v(p: P2, y: Float) = Vector3(p.x, y, -p.y)
        heart.addChild(meshEntity("planchette", pbr(Color4(0.80f, 0.62f, 0.40f, 1f), 0.35f)) {
            for (i in 0 until n) {
                val a = rim(i); val b = rim(i + 1); val c = hole(i); val d = hole(i + 1)
                quad(v(d, TOP), v(b, TOP), v(a, TOP), v(c, TOP))
                quad(v(a, TOP), v(b, TOP), v(b, FOOT), v(a, FOOT))
                quad(v(d, TOP), v(c, TOP), v(c, FOOT), v(d, FOOT))
            }
        })
        heart.addChild(meshEntity("planchette-glass", glass) { disc(Vector3(0f, TOP - 0.002f, 0f), UP, WINDOW, 32) })
        heart.addChild(meshEntity("planchette-ring", pbr(Color4(0.85f, 0.65f, 0.25f, 1f), 0.25f).apply { setMetallic(1f) }) {
            for (i in 0 until 40) {
                val a = (2 * PI * i / 40).toFloat(); val b = (2 * PI * (i + 1) / 40).toFloat()
                fun p(t: Float, r: Float, y: Float) = Vector3(sin(t) * r, y, -cos(t) * r)
                quad(p(b, WINDOW, TOP + 0.001f), p(b, WINDOW + 0.002f, TOP + 0.001f), p(a, WINDOW + 0.002f, TOP + 0.001f), p(a, WINDOW, TOP + 0.001f))
            }
        })
        // Its shadow on the board: the room's light does not cast one.
        heart.addChild(meshEntity("planchette-shade", glow(Color4(0f, 0f, 0f, 1f), 0.28f)) {
            for (i in 0 until n) { val a = rim(i) * 1.06f; val b = rim(i + 1) * 1.06f; val z = Vector3(0f, 0.0006f, 0f); quad(z, v(b, 0.0006f), v(a, 0.0006f), z) }
        })
        halo?.let { h -> heart.addChild(meshEntity("planchette-halo", h.material) {
            val w = 0.115f; val y = 0.0010f; val z = -0.006f
            quadUv(Vector3(-w, y, z + w), Vector3(w, y, z + w), Vector3(w, y, z - w), Vector3(-w, y, z - w), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }) }
        pickable(heart, Vector3(0.12f, 0.06f, 0.14f))
    }

    /** A low table of our own, for a room where no real one is in reach. */
    private fun buildStandIn(): Entity {
        val e = Entity().place(PARKED)
        e.addChild(ModelEntity(MeshResource.createBox(Vector3(1.0f, 0.03f, 0.72f), 0.012f), pbr(Color4(0.42f, 0.26f, 0.15f, 1f), 0.55f)).place(Vector3(0f, -0.015f, -0.06f)))
        root.addChild(e)
        return e
    }

    /** Chooses the table: the nearest real top the board fits on, else the stand-in in front of the player. */
    fun settle() {
        val eye = P2(ctx.eye.x, ctx.eye.z)
        val found = ctx.walls.tops(ctx.root).filter { ctx.eye.y - it.y in 0.15f..1.1f }
            .mapNotNull { t -> TableFit.spot(t.outline.map { P2(it.x, it.z) }, eye)?.let { s -> t to s } }
            .minByOrNull { it.second.at.dist(eye) }
        real = found != null
        if (found != null) {
            at = Vector3(found.second.at.x, found.first.y, found.second.at.y); yaw = found.second.yaw
        } else {
            val f = Vector3(-sin(ctx.yaw), 0f, -cos(ctx.yaw))
            at = Vector3(ctx.eye.x + f.x * 0.62f, ctx.eye.y - 0.46f, ctx.eye.z + f.z * 0.62f); yaw = ctx.yaw
        }
        root.move(at, yawQuat(yaw))
        standIn.move(if (real) PARKED else Vector3(0f, 0f, 0f))
        outline = found?.let { (t, _) -> t.outline.map { Vector3(it.x, t.y, it.z) } }
            ?: listOf(-0.5f to 0.30f, 0.5f to 0.30f, 0.5f to -0.42f, -0.5f to -0.42f).map { (x, z) -> world(Vector3(x, 0f, z)) }
        val o = Vector3(0f, 0f, -0.06f); val left = toEdge(o, (PI / 2).toFloat()); val right = toEdge(o, (-PI / 2).toFloat())
        side = if (left >= 0.49f || left >= right) -1f else 1f
        Log.i(Kit.TAG, "table: ${if (real) "real" else "stand-in"} at (%.2f, %.2f, %.2f) yaw %.2f".format(at.x, at.y, at.z, yaw))
    }

    /** A point of the table's own frame, in the root's. */
    fun world(p: Vector3): Vector3 {
        val c = cos(yaw); val s = sin(yaw)
        return Vector3(at.x + p.x * c + p.z * s, at.y + p.y, at.z - p.x * s + p.z * c)
    }

    fun local(p: Vector3): Vector3 {
        val c = cos(yaw); val s = sin(yaw); val x = p.x - at.x; val z = p.z - at.z
        return Vector3(x * c - z * s, p.y - at.y, x * s + z * c)
    }

    /** How far it is from [p] to the table's edge along the heading [yaw], both in the table's frame. */
    fun toEdge(p: Vector3, yaw: Float): Float {
        val dx = -sin(yaw); val dz = -cos(yaw); var far = 9f
        val o = outline.map { local(it) }
        for (i in o.indices) {
            val a = o[i]; val b = o[(i + 1) % o.size]
            val ex = b.x - a.x; val ez = b.z - a.z
            val n = dx * ez - dz * ex
            if (kotlin.math.abs(n) < 1e-6f) continue
            val t = ((a.x - p.x) * ez - (a.z - p.z) * ex) / n
            val u = ((a.x - p.x) * dz - (a.z - p.z) * dx) / n
            if (t > 0f && u in 0f..1f) far = minOf(far, t)
        }
        return far
    }

    private fun spot(p: P2) = Vector3(p.x, THICK + 0.001f, -p.y)

    /** Moves everything one frame. Returns the glyph the planchette named, or null. */
    fun update(dt: Float): String? {
        out = (out + (if (shown) dt else -dt) / 0.8f).coerceIn(0f, 1f)
        speed = 0f
        if (out <= 0f) { board.move(PARKED); return null }
        // It is laid down on the table from a hand's height.
        board.move(Vector3(0f, 0.18f * (1f - smooth(out)), 0f), null, 0.6f + 0.4f * smooth(out))
        if (out < 1f) return null
        val (hand, height) = resting()
        val from = planchette.pos
        val g = planchette.update(dt, hand, height)
        if (dt > 0f) speed = planchette.pos.dist(from) / dt
        clock += dt
        touch += ((if (planchette.touching) 1f else 0f) - touch) * (dt * 7f).coerceAtMost(1f)
        halo?.set("Gain", touch * (0.62f + 0.08f * sin(clock * 3f)), 0.005f)
        val lit = kotlin.math.round((0.16f + 0.44f * touch) * 50f) / 50f
        if (lit != glassNow) { glassNow = lit; glass.setOpacity(lit) }
        heart.move(spot(planchette.pos), yawQuat(atan2(-planchette.pos.x, 0.9f)))
        return g
    }

    /** The point of either hand that best rests on the planchette, over the board, and its height above it. */
    private fun resting(): Pair<P2?, Float> {
        dragged?.let { return it to 0f }
        var best: P2? = null
        var height = 0f
        var cost = Float.MAX_VALUE
        for (k in 0..1) {
            val j = k * Joint.N
            val tips = listOfNotNull(ctx.jointPos[j + Joint.tip(0)], ctx.jointPos[j + Joint.tip(1)])
            val spots = ArrayList<Vector3>(2)
            if (tips.size == 2) spots += Vector3((tips[0].x + tips[1].x) / 2, (tips[0].y + tips[1].y) / 2, (tips[0].z + tips[1].z) / 2)
            ctx.jointPos[j + Joint.PALM]?.let { spots += Vector3(it.x, it.y - 0.02f, it.z) }
            for (s in spots) {
                val l = local(s)
                val p = P2(l.x, -l.z); val h = l.y - THICK - TOP
                val c = p.dist(planchette.pos) + kotlin.math.abs(h)
                if (c < cost) { cost = c; best = p; height = h }
            }
        }
        return best to height
    }

    fun dragStart(e: Entity): Boolean {
        if (e != heart) return false
        dragged = planchette.pos
        return true
    }
    fun dragBy(d: Vector3) {
        val c = cos(yaw); val s = sin(yaw)
        // A hand seen from the player's eyes moves up to push away.
        dragged = dragged?.plus(P2(d.x * c - d.z * s, d.y - (d.x * s + d.z * c)))
    }
    fun dragEnd() { dragged = null }

    private val pose = FakePose().also { it.set(0.12f, 0.2f) }

    /** A stand-in right hand with its fingertips on the planchette, moving as a steering player's would toward [to]. */
    fun fakeHand(to: P2? = null) {
        val from = planchette.pos
        val lead = to?.let { it - from }?.let { if (it.len > 0.035f) it * (0.035f / it.len) else it } ?: P2(0f, 0f)
        val p = from + lead
        fakeHandAt(Vector3(p.x - 0.011f, THICK + TOP + 0.006f, -p.y))
    }

    /** A stand-in right hand with its first fingertip at [tip], in the table's frame. */
    fun fakeHandAt(tip: Vector3) {
        ctx.fake[1] = FakeHand.aim(pose, world(Vector3(tip.x + 0.061f, tip.y + 0.064f, tip.z + 0.17f)), world(tip))
    }

    companion object {
        const val THICK = 0.012f
        private const val FOOT = 0.006f
        private const val TOP = 0.013f
        private const val WINDOW = 0.017f
    }
}
