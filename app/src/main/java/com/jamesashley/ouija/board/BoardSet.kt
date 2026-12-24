package com.jamesashley.ouija.board

import android.util.Log
import com.jamesashley.ouija.core.Board
import com.jamesashley.ouija.core.P2
import com.jamesashley.ouija.core.Planchette
import com.jamesashley.ouija.core.TableFit
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.Save
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.FakeHand
import com.jamesashley.ouija.kit.platform.FakePose
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.platform.Walls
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
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.SemanticLabelType
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The board on the table and the planchette on the board. [root] lies at the board's centre on the table top, its -z
 * pointing away from the player; everything that stands on the table is its child. The rules are in core's [Planchette].
 */
class BoardSet(private val ctx: SceneContext, picture: TextureResource?) {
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

    /** How far above the scan's idea of a real table the board is to lie, as the player has set it. It is kept, through Restart too. */
    var lift = Save.float(LIFT).coerceIn(-MOST, MOST)
        private set

    /** Raises everything by [d] metres (down, if negative). */
    fun raise(d: Float) {
        val y = (at.y + d).coerceIn(ctx.floor + 0.15f, ctx.eye.y - 0.15f).let { if (real) it.coerceIn(at.y - lift - MOST, at.y - lift + MOST) else it }
        val by = y - at.y
        at = Vector3(at.x, y, at.z)
        outline = outline.map { Vector3(it.x, it.y + by, it.z) }
        root.move(at, yawQuat(yaw))
        if (real) { lift += by; Save.put(LIFT, lift) }
        Log.i(Kit.TAG, "table: set to %.3f (%+.3f from the scan)".format(at.y, if (real) lift else 0f))
    }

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
    private val wood = pbr(WOOD, 0.55f)
    private val planks = pbr(Color4(1f, 1f, 1f, 1f), 0.42f)
    private val standIn: Entity
    /** 0 put away, 1 out. */
    private var out = 0f
    var shown = false
    /** The board seen from the other side of a mirror: its left is on its right. Only the wood and the hands know; the [planchette] does not. */
    var reversed = false
        set(v) {
            if (v == field) return
            field = v; dragged = null
            plain.move(if (v) PARKED else Vector3(0f, 0f, 0f)); turned.move(if (v) Vector3(0f, 0f, 0f) else PARKED)
            Log.i(Kit.TAG, "table: the board is ${if (v) "back to front" else "the right way round"}")
        }
    private val hand get() = if (reversed) -1f else 1f
    private val plain: Entity
    private val turned: Entity
    /** Where a gaze-and-pinch drag holds the planchette, for players without hand tracking. */
    private var dragged: P2? = null

    init {
        val dark = pbr(Color4(0.10f, 0.055f, 0.03f, 1f), 0.5f)
        board.addChild(ModelEntity(MeshResource.createBox(Vector3(Board.W + 0.012f, THICK, Board.H + 0.012f), 0.004f), dark).place(Vector3(0f, THICK / 2, 0f)))
        val face = pbr(Color4(1f, 1f, 1f, 1f), 0.42f)
        picture?.let { face.setBaseColorTexture(it) }
        fun print(name: String, l: Float) = meshEntity(name, face) {
            val w = Board.W / 2; val h = Board.H / 2; val y = THICK + 0.0006f; val r = 1f - l
            quadUv(Vector3(-w, y, h), Vector3(w, y, h), Vector3(w, y, -h), Vector3(-w, y, -h), Vector2(l, 0f), Vector2(r, 0f), Vector2(r, 1f), Vector2(l, 1f))
        }.also { board.addChild(it) }
        plain = print("board-face", 0f); turned = print("board-face-reversed", 1f).also { it.move(PARKED) }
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

    /** How much light falls on the stand-in, 1 all of it; with none it is not there. A real table goes dark with the room. */
    var light = 1f
        set(v) {
            if (v == field) return
            field = v
            wood.setBaseColor(Color4(WOOD.red * v, WOOD.green * v, WOOD.blue * v, 1f))
            planks.setBaseColor(Color4(v, v, v, 1f))
            standIn.move(if (real || v <= 0.02f) PARKED else Vector3(0f, 0f, 0f))
        }

    private var over: Entity? = null
    private var overK = 0f

    /**
     * [on]: another place has been put round the player, and it hides the real table, on which everything still stands and the
     * hands still lie. So one of ours grows over it, of the same shape and height, down to the floor there.
     */
    fun cover(on: Boolean, dt: Float) {
        val want = on && real
        if (!want && overK <= 0f) return
        if (want && over == null) over = buildOver().also { root.addChild(it); Log.i(Kit.TAG, "table: hidden, so ours stands there") }
        overK = (overK + (if (want) dt / 2.5f else -dt / 1.2f)).coerceIn(0f, 1f)
        val e = over ?: return
        if (overK <= 0f) { e.removeFromParent(); over = null; return }
        val k = smooth(overK).coerceAtLeast(0.001f)
        e.move(if (light <= 0.02f) PARKED else Vector3(0f, 0f, 0f)); e.components[TransformComponent::class.java]?.setScaleVector(Vector3(k, 1f, k))
    }

    private fun buildOver(): Entity {
        val e = Entity().place(PARKED)
        // Of a very long table, as much as there is room for.
        var o = outline.map { local(it) }.map { Vector3(it.x.coerceIn(-0.85f, 0.85f), 0f, it.z.coerceIn(-0.60f, 0.42f)) }
        var area = 0f
        for (i in o.indices) { val a = o[i]; val b = o[(i + 1) % o.size]; area += a.z * b.x - a.x * b.z }
        if (area < 0f) o = o.reversed()
        val x0 = o.minOf { it.x }; val x1 = o.maxOf { it.x }; val z0 = o.minOf { it.z }; val z1 = o.maxOf { it.z }
        fun at(p: Vector3, y: Float) = Vector3(p.x, y, p.z)
        fun uv(p: Vector3) = Vector2((p.x - x0) / (x1 - x0), (z1 - p.z) / (z1 - z0))
        e.addChild(meshEntity("table-over", planks) {
            for (i in 1 until o.size - 1) { val c = o[i + 1]; quadUv(at(o[0], -0.001f), at(o[i], -0.001f), at(c, -0.001f), at(c, -0.001f), uv(o[0]), uv(o[i]), uv(c), uv(c)) }
        })
        e.addChild(meshEntity("table-edge", wood) {
            for (i in o.indices) { val a = o[i]; val b = o[(i + 1) % o.size]; quad(at(a, -0.035f), at(b, -0.035f), at(b, -0.001f), at(a, -0.001f)) }
        })
        val down = (at.y - ctx.floor - 0.03f).coerceAtLeast(0.05f)
        for (x in listOf(x0 + 0.07f, x1 - 0.07f)) for (z in listOf(z0 + 0.07f, z1 - 0.07f))
            e.addChild(ModelEntity(MeshResource.createBox(Vector3(0.05f, down, 0.05f), 0.004f), wood).place(Vector3(x, -0.03f - down / 2f, z)))
        return e
    }

    /** A low table of our own, for a room where no real one is in reach. */
    private fun buildStandIn(): Entity {
        val e = Entity().place(PARKED)
        e.addChild(ModelEntity(MeshResource.createBox(Vector3(1.0f, 0.03f, 0.72f), 0.012f), wood).place(Vector3(0f, -0.015f, -0.06f)))
        // Its planks (tools/art/tabletop.py), inside the rounded edge.
        ctx.scope.launch {
            val t = picture("table") ?: return@launch
            planks.setBaseColorTexture(t)
            e.addChild(meshEntity("table-top", planks) {
                val w = 0.489f; val h = 0.349f; val y = 0.0004f; val z = -0.06f
                quadUv(Vector3(-w, y, z + h), Vector3(w, y, z + h), Vector3(w, y, z - h), Vector3(-w, y, z - h), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
            })
        }
        root.addChild(e)
        return e
    }

    /** A surface and the plane through it, if it has one near enough to level to play on. */
    private fun plane(t: Walls.Top) = TableFit.plane(t.points.map { P2(it.x, it.z) }, t.points.map { it.y })
    private fun TableFit.Plane.flat() = tilt <= TILT

    /** Nothing is chosen, and nothing of it stands in the room: the player is still being asked to look for a table. */
    fun unsettle() { real = false; root.move(PARKED); standIn.move(PARKED); outline = emptyList() }

    /** What each outline came to: the same one is asked about again and again. */
    private val tidied = HashMap<List<P2>, List<P2>>()
    /** The outline last written in the log. */
    private var told = emptyList<P2>()

    /** Looks for a real table ([TableFit.choose]) and goes to it. False if there is none yet. */
    fun seek(): Boolean {
        // Seen from nearer, the floor may have turned out to lie elsewhere. One too near the eyes is something else.
        ctx.walls.floor(ctx.root)?.takeIf { ctx.eye.y - it > 0.75f }?.let { ctx.floor = it }
        // A sofa, a bed or a chair the scan knows by name is never taken for a table. The height sorts out the real floors.
        val tops = ctx.walls.surfaces(ctx.root).filter { it.table || it.label in NAMELESS }.mapNotNull { t -> plane(t)?.takeIf { it.flat() }?.let { t to it } }
            .filter { (_, p) -> TableFit.level(p.y, ctx.eye.y, ctx.floor) }
        if (tidied.size > 40) tidied.clear()
        val raw = tops.map { (t, p) -> TableFit.Top(t.outline.map { P2(it.x, it.z) }, p.y, t.table) }
        val tidy = raw.map { TableFit.Top(tidied.getOrPut(it.outline) { TableFit.tidy(it.outline) }, it.y, it.table) }
        fun choose(of: List<TableFit.Top>) = TableFit.choose(of, P2(ctx.eye.x, ctx.eye.z), ctx.eye.y, P2(-sin(ctx.yaw), -cos(ctx.yaw)), ctx.floor)?.let { it to of[it.top].outline }
        val (pick, edge) = choose(tidy) ?: choose(raw) ?: return false
        val (top, p) = tops[pick.top]
        // While the scan is followed the board stays where it was put, as long as that is still on the table.
        val was = TableFit.Spot(P2(at.x, at.z), yaw)
        val spot = if (real && abs(was.yaw - pick.spot.yaw) < 0.02f && abs(at.y - lift - p.at(was.at)) < 0.03f && TableFit.fits(edge, was)) was else pick.spot
        if (edge != told) Log.i(Kit.TAG, "table: scanned " + raw[pick.top].outline.joinToString(" ") { "%.2f,%.2f".format(it.x, it.y) } + "; taken as " + edge.joinToString(" ") { "%.2f,%.2f".format(it.x, it.y) })
        real = true; told = edge
        // As high as the table is just there.
        at = Vector3(spot.at.x, p.at(spot.at) + lift, spot.at.y); yaw = spot.yaw
        outline = edge.map { Vector3(it.x, p.at(it) + lift, it.y) }
        settled("${pick.how} (${top.label}, %.1f deg, lifted %.3f)".format(p.tilt, lift))
        return true
    }

    /** There is no table: the stand-in, in front of the player. */
    fun own() {
        // "desk": as if the scan had found one there, for a check on the emulator, where there is none.
        real = ctx.flag("desk")
        val f = Vector3(-sin(ctx.yaw), 0f, -cos(ctx.yaw))
        at = Vector3(ctx.eye.x + f.x * 0.62f, ctx.eye.y - 0.46f, ctx.eye.z + f.z * 0.62f); yaw = ctx.yaw
        outline = listOf(-0.5f to 0.30f, 0.5f to 0.30f, 0.5f to -0.42f, -0.5f to -0.42f).map { (x, z) -> world(Vector3(x, 0f, z)) }
        settled("stand-in")
    }

    /** The player has shown where, with a hand lying on the table: a table's worth round it, whatever the scan says. */
    fun put(hand: Vector3) {
        val s = TableFit.shown(P2(hand.x, hand.z), P2(ctx.eye.x, ctx.eye.z), P2(-sin(ctx.yaw), -cos(ctx.yaw)))
        real = true
        at = Vector3(s.at.x, hand.y, s.at.y); yaw = s.yaw
        outline = listOf(-0.42f to 0.24f, 0.42f to 0.24f, 0.42f to -0.30f, -0.42f to -0.30f).map { (x, z) -> world(Vector3(x, 0f, z)) }
        settled("shown by hand")
    }

    private fun settled(how: String) {
        root.move(at, yawQuat(yaw))
        standIn.move(if (real) PARKED else Vector3(0f, 0f, 0f))
        val o = Vector3(0f, 0f, -0.06f); val left = toEdge(o, (PI / 2).toFloat()); val right = toEdge(o, (-PI / 2).toFloat())
        side = if (left >= 0.49f || left >= right) -1f else 1f
        Log.i(Kit.TAG, "table: $how at (%.2f, %.2f, %.2f) yaw %.2f".format(at.x, at.y, at.z, yaw))
    }

    /** Writes down every surface the scan knows, and what is wrong with it, for when the wrong one, or none, was chosen. */
    fun report() {
        Log.i(Kit.TAG, "table: scan has ${ctx.walls.describe()}; eye (%.2f, %.2f, %.2f), floor %.2f".format(ctx.eye.x, ctx.eye.y, ctx.eye.z, ctx.floor))
        for (t in ctx.walls.surfaces(ctx.root)) {
            val w = t.outline.maxOf { it.x } - t.outline.minOf { it.x }; val d = t.outline.maxOf { it.z } - t.outline.minOf { it.z }
            val near = t.outline.minOf { hypot(it.x - ctx.eye.x, it.z - ctx.eye.z) }
            val p = plane(t); val spread = t.points.maxOf { it.y } - t.points.minOf { it.y }
            val fault = when {
                !t.table && t.label !in NAMELESS -> ", not a table"
                p == null -> ", on its edge"
                !p.flat() -> ", too steep"
                !TableFit.level(p.y, ctx.eye.y, ctx.floor) -> ", wrong height"
                else -> ""
            }
            Log.i(Kit.TAG, "table: ${t.label}/${t.facing}, %.2f high, %.2f x %.2f, ${t.points.size} points %.3f apart in height, %.1f deg, nearest corner %.2f m$fault".format(t.y - ctx.floor, w, d, spread, p?.tilt ?: 90f, near))
        }
    }

    /** A point of the table's own frame, in the root's. */
    fun world(p: Vector3): Vector3 {
        val c = cos(yaw); val s = sin(yaw)
        return Vector3(at.x + p.x * c + p.z * s, at.y + p.y, at.z - p.x * s + p.z * c)
    }

    /** Metres over the table of the lowest knuckle or fingertip of hand [k]; null: it is not there. */
    fun knuckles(k: Int): Float? {
        var low: Float? = null
        for (f in 0 until 4) for (n in 0..3) { val p = local(ctx.jointPos[k * Joint.N + Joint.prox(f) + n] ?: continue); if (kotlin.math.abs(p.x) < 0.75f && kotlin.math.abs(p.z) < 0.55f && p.y > -0.10f) low = minOf(low ?: 9f, p.y) }
        return low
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

    private fun spot(p: P2) = Vector3(p.x * hand, THICK + 0.001f, -p.y)

    /** Moves everything one frame. Returns the glyph the planchette named, or null. */
    fun update(dt: Float): String? {
        out = (out + (if (shown) dt else -dt) / 0.8f).coerceIn(0f, 1f)
        speed = 0f
        if (out <= 0f) { board.move(PARKED); return null }
        // It is laid down on the table from a hand's height.
        board.move(Vector3(0f, 0.18f * (1f - smooth(out)), 0f), null, 0.6f + 0.4f * smooth(out))
        if (out < 1f) return null
        val (rest, height) = resting()
        val from = planchette.pos
        val g = planchette.update(dt, rest, height)
        if (dt > 0f) speed = planchette.pos.dist(from) / dt
        clock += dt
        touch += ((if (planchette.touching) 1f else 0f) - touch) * (dt * 7f).coerceAtMost(1f)
        halo?.set("Gain", touch * (0.62f + 0.08f * sin(clock * 3f)), 0.005f)
        val lit = kotlin.math.round((0.16f + 0.44f * touch) * 50f) / 50f
        if (lit != glassNow) { glassNow = lit; glass.setOpacity(lit) }
        heart.move(spot(planchette.pos), yawQuat(atan2(-planchette.pos.x * hand, 0.9f)))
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
                val p = P2(l.x * hand, -l.z); val h = l.y - THICK - TOP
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
        dragged = dragged?.plus(P2((d.x * c - d.z * s) * hand, d.y - (d.x * s + d.z * c)))
    }
    fun dragEnd() { dragged = null }

    private val pose = FakePose().also { it.set(0.12f, 0.2f) }

    /** A stand-in right hand with its fingertips on the planchette, moving as a steering player's would toward [to]. */
    fun fakeHand(to: P2? = null) {
        val from = planchette.pos
        val lead = to?.let { it - from }?.let { if (it.len > 0.035f) it * (0.035f / it.len) else it } ?: P2(0f, 0f)
        val p = from + lead
        fakeHandAt(Vector3(p.x * hand - 0.011f, THICK + TOP + 0.006f, -p.y))
    }

    /** A stand-in right hand with its first fingertip at [tip], in the table's frame. */
    fun fakeHandAt(tip: Vector3) {
        ctx.fake[1] = FakeHand.aim(pose, world(Vector3(tip.x + 0.061f, tip.y + 0.064f, tip.z + 0.17f)), world(tip))
    }

    companion object {
        private val WOOD = Color4(0.24f, 0.135f, 0.072f, 1f)
        /** The board's face, read off the main thread: there it held the frames for over two seconds (emulator). */
        suspend fun picture(name: String = "board"): TextureResource? = withContext(Dispatchers.IO) {
            runCatching { TextureResource.load("board/$name.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } }.onFailure { Log.w(Kit.TAG, "board: no picture ($it)") }.getOrNull()
        }
        private val NAMELESS = setOf(SemanticLabelType.UNKNOWN, SemanticLabelType.CABINET, SemanticLabelType.FLOOR)
        /** Degrees: the scan may draw a level table a little aslant. */
        private const val TILT = 12f
        private const val LIFT = "set.table"
        private const val MOST = 0.30f
        const val THICK = 0.012f
        private const val FOOT = 0.006f
        private const val TOP = 0.013f
        private const val WINDOW = 0.017f
    }
}
