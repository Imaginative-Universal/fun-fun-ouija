package com.jamesashley.ouija.spell

import com.jamesashley.ouija.core.Poke
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Typeface
import android.util.Log
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Sigil
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.disc
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.light
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.pickable
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The book. It comes up through a pool of black on the table, opens under the player's palm, and turns its own leaves.
 * Pages are pictures `grimoire/NN.jpg`, two to a spread, left then right; the player's name is written into page [NAMED]
 * here, in the book's own ink. The letters burn where they are looked at ([read]), and cool when the eyes move on. The spine lies along the table's z; closed, the left half lies face down on the right.
 */
class Grimoire(private val ctx: SceneContext, private val table: BoardSet) {
    private val root = Entity().place(PARKED).also { table.root.addChild(it) }
    private val pool = meshEntity("book-pool", UnlitMaterial.create().apply { setBaseColor(Color4(0.006f, 0.004f, 0.008f, 1f)) }) {
        disc(Vector3(0f, 0f, 0f), UP, 1f, 56)
    }.place(PARKED).also { table.root.addChild(it) }
    private val left = Entity().place(Vector3(0f, 0f, 0f)).also { root.addChild(it) }
    private val leaf = Entity().place(Vector3(0f, THICK, 0f)).also { root.addChild(it) }
    private val skins = List(4) { UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.BACK); setBaseColor(Color4(0.82f, 0.78f, 0.70f, 1f)) } }
    private var pages: List<TextureResource> = emptyList()
    /** The writing of each page alone, white on black, and the light it gives on the left and the right page. */
    private var inks: List<TextureResource> = emptyList()
    private val burns = List(2) { light(Color4(1f, 1f, 1f, 1f)) }
    private val fires = List(2) { Cards(NX * NZ, Vector3(0f, THICK, 0f), Vector3(0.3f, 0.1f, 0.3f), "book-fire") }
    private val heat = List(2) { FloatArray((NX + 1) * (NZ + 1)) }
    private var warm = 0f
    private var told = false
    private val once = Mutex()
    private var whose: String? = null

    private var up = 0f
    private var shown = false
    private var open = 0f
    private var opening = false
    private var turning = -1f
    /** Pictures reach the screen a frame or more after the pages move, so each change is made while the leaf covers it: seconds left. */
    private var landing = 0f
    private var uncovered = false
    /** The spread lying open, from 0. */
    var spread = 0
        private set
    private var held = 0f
    private val poked = Poke()
    private var clock = 0f
    val busy get() = turning >= 0f || opening && open < 1f || shown && up < 1f

    init {
        root.addChild(page(1f, skins[1]).place(Vector3(0f, THICK + 0.0006f, 0f)))
        left.addChild(page(-1f, skins[0]).place(Vector3(0f, THICK + 0.0006f, 0f)))
        // The leaf that turns: its front is the right page going, its back the left page coming.
        leaf.addChild(page(1f, skins[2]).place(Vector3(0f, 0.0012f, 0f)))
        leaf.addChild(page(1f, skins[3], under = true).place(Vector3(0f, 0.0010f, 0f)))
        for (k in 0..1) (if (k == 0) left else root).addChild(ModelEntity(fires[k].mesh, burns[k]).place(Vector3(0f, 0f, 0f)))
        leaf.move(PARKED)
        pickable(root, Vector3(0.5f, 0.12f, 0.36f))
    }

    /** The covers and the leaves between them (tools/models/props.py), each half on its own side of the spine. */
    private suspend fun bind() {
        val model = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/book.glb") } }.onFailure { Log.w(Kit.TAG, "grimoire: no model ($it)") }.getOrNull() ?: return
        val skin = UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.BACK); setBaseColor(Color4(0.92f, 0.90f, 0.86f, 1f)) }
        withContext(Dispatchers.IO) { runCatching { TextureResource.load("props/book.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
            .onSuccess { skin.setBaseColorTexture(it) }.onFailure { Log.w(Kit.TAG, "grimoire: no picture ($it)") }
        fun walk(e: Entity, name: String) {
            val n = e.getName().takeIf { it == "left" || it == "right" } ?: name
            e.components[ModelComponent::class.java]?.let { m -> (if (n == "left") left else root).addChild(ModelEntity(m.mesh, skin).place(Vector3(0f, 0f, 0f))) }
            e.getChildren().forEach { walk(it, n) }
        }
        walk(model, "")
    }

    /** A page's picture, swelling toward the spine as bound leaves do. [under]: the back of the leaf, which swells the other way, so that it lies over the left page and not through it. */
    private fun page(s: Float, m: UnlitMaterial, under: Boolean = false) = meshEntity("page", m) {
        val n = 10
        fun p(i: Int, z: Float): Vector3 { val t = i / n.toFloat(); return Vector3(s * t * W * 0.985f, (if (under) -0.004f else 0.004f) * sin(t * PI.toFloat()), z * D * 0.49f) }
        for (i in 0 until n) {
            val a = i / n.toFloat(); val b = (i + 1) / n.toFloat()
            // The picture reads away from the player; a page's inner edge is at the spine.
            val ua = if (s > 0f != under) a else 1f - a; val ub = if (s > 0f != under) b else 1f - b
            if (s > 0f != under) quadUv(p(i, 1f), p(i + 1, 1f), p(i + 1, -1f), p(i, -1f), Vector2(ua, 0f), Vector2(ub, 0f), Vector2(ub, 1f), Vector2(ua, 1f))
            else quadUv(p(i + 1, 1f), p(i, 1f), p(i, -1f), p(i + 1, -1f), Vector2(ub, 0f), Vector2(ua, 0f), Vector2(ua, 1f), Vector2(ub, 1f))
        }
    }

    /** Paints the pages, [name] on its own: all of it off the main thread, where each picture handed to the runtime stopped the game for a second. */
    suspend fun load(name: String) = once.withLock {
        if (pages.isNotEmpty() && name == whose) return@withLock
        if (whose == null) bind()
        whose = name
        val files = ctx.context.assets.list("grimoire")?.filter { it.endsWith(".jpg") }?.sorted().orEmpty()
        val maps = withContext(Dispatchers.Default) {
            files.mapIndexed { i, f ->
                val b = ctx.context.assets.open("grimoire/$f").use { BitmapFactory.decodeStream(it) }.copy(Bitmap.Config.ARGB_8888, true)
                if (i == NAMED) write(b, name)
                b
            }
        }
        val letters = withContext(Dispatchers.Default) { maps.mapIndexed { i, b -> ink(b, i) } }
        inks = letters.mapIndexed { i, b ->
            withContext(Dispatchers.IO) {
            TextureResource.create(b, TextureCreateOption().apply { this.name = "grimoire-ink-$i"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }.also { b.recycle() } }
        }
        pages = maps.mapIndexed { i, b ->
            withContext(Dispatchers.IO) {
            TextureResource.create(b, TextureCreateOption().apply { this.name = "grimoire-$i"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }.also { b.recycle() } }
        }
        Log.i(Kit.TAG, "grimoire: ${pages.size} pages")
        if (pages.size >= 2) { lay(); ready() }
    }

    /** What is drawn on page [i] in thin strokes, darker than the paper just round it, with a little glow about it: the letters and signs. The pictures are held back. */
    private fun ink(b: Bitmap, i: Int): Bitmap {
        val w = b.width; val h = b.height
        val px = IntArray(w * h).also { b.getPixels(it, 0, w, 0, 0, w, h) }
        fun lum(c: Int) = 0.30f * (c shr 16 and 255) + 0.59f * (c shr 8 and 255) + 0.11f * (c and 255)
        // The paper: the lightest of every 12 by 12, and evenly between them.
        val gw = (w + 11) / 12; val gh = (h + 11) / 12; val grid = FloatArray(gw * gh)
        for (y in 0 until h) for (x in 0 until w) { val g = y / 12 * gw + x / 12; grid[g] = maxOf(grid[g], lum(px[y * w + x])) }
        for (y in 0 until h) {
            val fy = ((y - 5.5f) / 12f).coerceIn(0f, gh - 1f); val y0 = fy.toInt(); val y1 = minOf(gh - 1, y0 + 1); val ty = fy - y0
            for (x in 0 until w) {
                val fx = ((x - 5.5f) / 12f).coerceIn(0f, gw - 1f); val x0 = fx.toInt(); val x1 = minOf(gw - 1, x0 + 1); val tx = fx - x0
                val p = (grid[y0 * gw + x0] * (1 - tx) + grid[y0 * gw + x1] * tx) * (1 - ty) + (grid[y1 * gw + x0] * (1 - tx) + grid[y1 * gw + x1] * tx) * ty
                val m = (((p - lum(px[y * w + x])) / maxOf(p, 40f) - 0.28f) / 0.35f).coerceIn(0f, 1f)
                val v = (m * 255f).toInt(); px[y * w + x] = Color.rgb(v, v, v)
            }
        }
        val out = Bitmap.createBitmap(px, w, h, Bitmap.Config.ARGB_8888).copy(Bitmap.Config.ARGB_8888, true)
        val c = Canvas(out)
        val hold = Paint().apply { color = Color.argb(205, 0, 0, 0); maskFilter = BlurMaskFilter(w * 0.012f, BlurMaskFilter.Blur.NORMAL) }
        for (s in PICTURES.getOrNull(i).orEmpty()) c.drawPath(Path().apply { for (k in s.indices step 2) if (k == 0) moveTo(s[0] * w, s[1] * h) else lineTo(s[k] * w, s[k + 1] * h); close() }, hold)
        // Small and large again is a blur.
        val far = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(out, w / 4, h / 4, true), w / 12, h / 12, true)
        c.drawBitmap(far, null, android.graphics.Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = 200; xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) })
        return out
    }

    /**
     * The letters take fire while the player faces the book, and burn brightest a hand's breadth round where the eyes rest.
     * Not every headset tells the eyes from the face, and a reader's face points above the page: hence both.
     */
    private fun read(dt: Float) {
        for (f in fires) f.begin()
        val e = table.local(ctx.eye); val g0 = if (ctx.autoplay) ctx.face else ctx.look
        val l = table.local(Vector3(ctx.eye.x + g0.x, ctx.eye.y + g0.y, ctx.eye.z + g0.z))
        val c = table.world(Vector3(AT.x, THICK, AT.z)); val cx = c.x - ctx.eye.x; val cy = c.y - ctx.eye.y; val cz = c.z - ctx.eye.z
        val cl = kotlin.math.sqrt(cx * cx + cy * cy + cz * cz).coerceAtLeast(0.05f)
        fun toward(v: Vector3) = (cx * v.x + cy * v.y + cz * v.z) / cl
        val facing = smooth((maxOf(toward(g0), toward(ctx.face)) - FACING) / 0.09f)
        val dy = l.y - e.y
        // Where the line of sight meets the open pages, from the middle of the spine.
        val t = if (dy < -0.05f) (THICK - e.y) / dy else -1f
        val x = e.x + (l.x - e.x) * t - AT.x; val z = e.z + (l.z - e.z) * t - AT.z
        val ready = shown && open >= 1f && turning < 0f && inks.isNotEmpty()
        val hit = t > 0f && abs(x) < W + EDGE && abs(z) < D / 2 + EDGE
        val on = ready && (hit || facing > 0.02f)
        if (on && !told) { told = true; Log.i(Kit.TAG, "grimoire: read at %.2f %.2f%s, spread %d, by the %s".format(x, z, if (hit) "" else " (off the page)", spread, if (ctx.lookFromEyes && !ctx.autoplay) "eyes" else "head")) }
        if (!on) told = false
        warm = ease(warm, if (!on) 0f else if (hit) 1f else facing, dt, if (ready) 0.5f else 0.12f)
        val paper = 1f - 0.45f * warm
        for (k in 0..1) skins[k].setBaseColor(Color4(0.82f * paper, 0.78f * paper, 0.70f * paper, 1f))
        for (k in 0..1) {
            val s = if (k == 0) -1f else 1f; val h = heat[k]
            for (j in 0..NZ) for (i in 0..NX) {
                val px = s * W * 0.985f * i / NX; val pz = D * 0.49f * (1f - 2f * j / NZ)
                val q = ((px - x) * (px - x) + (pz - z) * (pz - z)) / (REACH * REACH)
                val g = if (on) maxOf(if (hit) exp(-q) else 0f, if (hit) 0.45f else 0.45f * facing) else 0f
                val n = j * (NX + 1) + i
                h[n] = ease(h[n], g, dt, if (!ready) 0.10f else if (g > h[n]) 0.16f else 0.9f)
            }
            if (h.all { it < 0.01f }) continue
            fun corner(v: Int, i: Int, j: Int) {
                val a = i / NX.toFloat(); val n = j * (NX + 1) + i
                // Fire, not a lamp: it wanders a little along the lines.
                val g = h[n] * (0.88f + 0.12f * sin(clock * 3.1f + i * 1.3f + j * 0.9f + k * 2f))
                fires[k].at(v, Vector3(s * a * W * 0.985f, THICK + 0.0018f + 0.004f * sin(a * PI.toFloat()), D * 0.49f * (1f - 2f * j / NZ)), if (k == 0) 1f - a else a, j / NZ.toFloat(), 1.0f * g, 0.50f * g, 0.12f * g)
            }
            for (j in 0 until NZ) for (i in 0 until NX) { val v = fires[k].open(); if (v >= 0) { corner(v, i, j); corner(v + 1, i + 1, j); corner(v + 2, i + 1, j + 1); corner(v + 3, i, j + 1) } }
        }
        for (f in fires) f.end()
    }

    /** The player's name and its sigil, written small and then again, as if by the same hand for a very long time. */
    private fun write(b: Bitmap, name: String) {
        val c = Canvas(b); val w = b.width.toFloat(); val h = b.height.toFloat()
        val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(44, 20, 14); typeface = Typeface.create(Typeface.SERIF, Typeface.ITALIC); textAlign = Paint.Align.CENTER }
        val who = name.lowercase().replaceFirstChar { it.uppercase() }
        for (i in 0 until 9) {
            ink.textSize = h * (0.030f + 0.0045f * i); ink.alpha = 90 + 18 * i
            c.save(); c.rotate(sin(i * 2.3f) * 1.6f, w / 2, h * (0.13f + 0.045f * i))
            c.drawText(who, w * (0.5f + 0.06f * sin(i * 1.7f)), h * (0.13f + 0.045f * i), ink); c.restore()
        }
        val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(120, 14, 12); strokeWidth = w * 0.009f; style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
        val cx = w / 2; val cy = h * 0.72f; val r = w * 0.24f
        c.drawCircle(cx, cy, r * 1.22f, line)
        // It starts in a ring and ends in a bar, as such signs do.
        val pts = Sigil.points(name).map { cx + it.x * r to cy - it.y * r }
        c.drawCircle(pts.first().first, pts.first().second, r * 0.09f, line)
        val (ex, ey) = pts.last(); val (px, py) = pts[pts.size - 2]; val n = kotlin.math.hypot(ex - px, ey - py).coerceAtLeast(1f)
        c.drawLine(ex - (ey - py) / n * r * 0.16f, ey + (ex - px) / n * r * 0.16f, ex + (ey - py) / n * r * 0.16f, ey - (ex - px) / n * r * 0.16f, line)
        Sigil.points(name).zipWithNext { p, q -> c.drawLine(cx + p.x * r, cy - p.y * r, cx + q.x * r, cy - q.y * r, line) }
    }

    private fun skin(i: Int, page: Int) { pages.getOrNull(page)?.let { skins[i].setBaseColorTexture(it) } }
    /** Puts the next two pages on the leaf, while it is away. */
    private fun ready() { skin(2, spread * 2 + 1); skin(3, spread * 2 + 2) }
    private fun lay() { skin(0, spread * 2); skin(1, spread * 2 + 1); for (k in 0..1) inks.getOrNull(spread * 2 + k)?.let { burns[k].setBaseColorTexture(it) } }

    fun rise() { shown = true; up = 0f; open = 0f; opening = false; spread = 0; turning = -1f; held = 0f; landing = 0f; leaf.move(PARKED); lay(); ready() }

    /** Lies there as it did when the lesson was left: open or not yet, so many leaves turned. */
    fun lie(opened: Boolean, leaves: Int) { rise(); up = 1f; if (opened) { opening = true; open = 1f }; spread = leaves.coerceIn(0, ((pages.size - 2) / 2).coerceAtLeast(0)); lay(); ready() }

    /** Turns one leaf over. */
    fun turn() {
        if (busy || spread * 2 + 3 >= pages.size) return
        // The leaf takes the old right page with it and uncovers the next.
        // Its own two pictures were put on it while it was out of sight; the page under it changes once it lies there.
        turning = 0f; uncovered = false; landing = 0f
    }

    /** True once a palm has lain on the closed book for a moment, and the book has opened for it. */
    fun opened(dt: Float): Boolean {
        if (!opening) {
            held = if (covered()) held + dt else (held - dt).coerceAtLeast(0f)
            if (poked.take() || held > 1.4f) { opening = true }
        }
        return open >= 1f
    }

    /** Whether a palm is over the book, near enough to be on it. */
    fun covered(): Boolean = (0..1).any { k ->
        val p = ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) } ?: return@any false
        abs(p.x - AT.x) < 0.16f + 0.10f * open && abs(p.z - AT.z) < 0.18f && p.y in 0f..0.15f
    }

    fun pinch(e: Entity): Boolean = (e == root).also { if (it) poked.set() }
    fun fakePalm() { table.fakeHandAt(Vector3(AT.x - 0.04f, 0.07f, AT.z - 0.08f)) }

    fun clear() { shown = false }

    fun update(dt: Float) {
        clock += dt
        if (!shown && up <= 0f) return
        up = (up + (if (shown) dt / 4.5f else -dt / 1.5f)).coerceIn(0f, 1f)
        if (up <= 0f) { root.move(PARKED); pool.move(PARKED); return }
        if (opening) open = (open + dt / 1.9f).coerceAtMost(1f)
        val o = smooth(open)
        // The pool spreads, the book comes up through it, and the pool draws in under the book.
        val pool1 = smooth(up / 0.35f) * (1f - 0.55f * smooth((up - 0.75f) / 0.25f))
        pool.move(Vector3(AT.x, 0.0015f, AT.z), null, (0.30f * pool1).coerceAtLeast(0.001f))
        val y = -0.09f * (1f - smooth((up - 0.3f) / 0.55f)) + 0.0025f
        // Closed, it lies to the right of its spine: it slides over as it opens, to stay in the middle.
        root.move(Vector3(AT.x - W / 2 * (1f - o), y, AT.z))
        // The left half hinges at the top of the leaves, and settles beside the right as it comes down.
        val a = PI.toFloat() * (1f - o)
        left.move(Vector3(0f, 2f * THICK * (1f - o), 0f), Quat(Z_AXIS, -a))
        if (turning >= 0f) {
            if (landing > 0f) {
                // It lies on the left page, which has the same picture by now.
                landing -= dt
                if (landing <= 0f) { turning = -1f; leaf.move(PARKED); ready() }
            } else {
                turning = (turning + dt / 1.5f).coerceAtMost(1f)
                if (!uncovered && turning > 0.10f) { uncovered = true; skin(1, spread * 2 + 3) }
                if (turning >= 1f) { spread++; lay(); landing = SETTLE }
            }
            if (turning >= 0f) leaf.move(Vector3(0f, THICK + 0.002f + 0.0015f * smooth(turning), 0f), Quat(Z_AXIS, PI.toFloat() * smooth(turning)))
        }
        read(dt)
    }

    companion object {
        private const val W = 0.200f
        private const val D = 0.280f
        private const val THICK = 0.026f
        private const val SETTLE = 0.3f
        /** The burning letters' grid on each page, how far round the eye they burn (metres), and how far off the page still counts. */
        private const val NX = 6
        private const val NZ = 8
        private const val REACH = 0.055f
        private const val EDGE = 0.03f
        /** Cosine of how far (32 degrees) from the book the face or the eyes may point and it is still being looked at. */
        private const val FACING = 0.848f
        /** Where each page's pictures are (corners, 0..1 across and down): they only glimmer. */
        private val PICTURES: List<List<FloatArray>> = listOf(
            listOf(box(0.38f, 0.29f, 0.62f, 0.62f)),
            listOf(floatArrayOf(0.50f, 0.10f, 0.07f, 0.72f, 0.92f, 0.72f)),
            listOf(box(0.12f, 0.04f, 0.92f, 0.65f), box(0.24f, 0.65f, 0.77f, 0.87f)),
            emptyList(),
            listOf(box(0.21f, 0.03f, 0.79f, 0.82f)),
            listOf(box(0.06f, 0.03f, 0.94f, 0.85f)),
            listOf(box(0.18f, 0.24f, 0.70f, 0.68f)),
            listOf(box(0.20f, 0.07f, 0.80f, 0.83f), box(0.70f, 0.66f, 0.92f, 0.93f)),
        )
        private fun box(x0: Float, y0: Float, x1: Float, y1: Float) = floatArrayOf(x0, y0, x1, y0, x1, y1, x0, y1)
        /** The page the player's name is already on. */
        private const val NAMED = 3
        /** Where the book lies, on the table. */
        private val AT = Vector3(0.04f, 0f, -0.02f)
    }
}
