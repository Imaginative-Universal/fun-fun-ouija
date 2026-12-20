package com.jamesashley.ouija.spell

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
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
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * The book. It comes up through a pool of black on the table, opens under the player's palm, and turns its own leaves.
 * Pages are pictures `grimoire/NN.jpg`, two to a spread, left then right; the player's name is written into page [NAMED]
 * here, in the book's own ink. The spine lies along the table's z; closed, the left half lies face down on the right.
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

    private var up = 0f
    private var shown = false
    private var open = 0f
    private var opening = false
    private var turning = -1f
    /** The spread lying open, from 0. */
    var spread = 0
        private set
    private var held = 0f
    private var poked = false
    private var clock = 0f
    val busy get() = turning >= 0f || opening && open < 1f || shown && up < 1f

    init {
        root.addChild(page(1f, skins[1]).place(Vector3(0f, THICK + 0.0006f, 0f)))
        left.addChild(page(-1f, skins[0]).place(Vector3(0f, THICK + 0.0006f, 0f)))
        // The leaf that turns: its front is the right page going, its back the left page coming.
        leaf.addChild(page(1f, skins[2]).place(Vector3(0f, 0.0012f, 0f)))
        leaf.addChild(page(1f, skins[3], under = true).place(Vector3(0f, 0.0010f, 0f)))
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

    /** A page's picture, swelling toward the spine as bound leaves do. */
    private fun page(s: Float, m: UnlitMaterial, under: Boolean = false) = meshEntity("page", m) {
        val n = 10
        fun p(i: Int, z: Float): Vector3 { val t = i / n.toFloat(); return Vector3(s * t * W * 0.985f, if (under) 0f else 0.004f * sin(t * PI.toFloat()), z * D * 0.49f) }
        for (i in 0 until n) {
            val a = i / n.toFloat(); val b = (i + 1) / n.toFloat()
            // The picture reads away from the player; a page's inner edge is at the spine.
            val ua = if (s > 0f != under) a else 1f - a; val ub = if (s > 0f != under) b else 1f - b
            if (s > 0f != under) quadUv(p(i, 1f), p(i + 1, 1f), p(i + 1, -1f), p(i, -1f), Vector2(ua, 0f), Vector2(ub, 0f), Vector2(ub, 1f), Vector2(ua, 1f))
            else quadUv(p(i + 1, 1f), p(i, 1f), p(i, -1f), p(i + 1, -1f), Vector2(ub, 0f), Vector2(ua, 0f), Vector2(ua, 1f), Vector2(ub, 1f))
        }
    }

    /** Paints the pages, [name] on its own: off the main thread, then handed to the runtime on it. */
    suspend fun load(name: String) {
        if (pages.isNotEmpty()) return
        bind()
        val files = ctx.context.assets.list("grimoire")?.filter { it.endsWith(".jpg") }?.sorted().orEmpty()
        val maps = withContext(Dispatchers.Default) {
            files.mapIndexed { i, f ->
                val b = ctx.context.assets.open("grimoire/$f").use { BitmapFactory.decodeStream(it) }.copy(Bitmap.Config.ARGB_8888, true)
                if (i == NAMED) write(b, name)
                b
            }
        }
        pages = maps.mapIndexed { i, b ->
            yield()
            TextureResource.create(b, TextureCreateOption().apply { this.name = "grimoire-$i"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }.also { b.recycle() }
        }
        Log.i(Kit.TAG, "grimoire: ${pages.size} pages")
        if (pages.size >= 2) lay()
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
    private fun lay() { skin(0, spread * 2); skin(1, spread * 2 + 1) }

    fun rise() { shown = true; up = 0f; open = 0f; opening = false; spread = 0; turning = -1f; held = 0f; lay() }

    /** Turns one leaf over. */
    fun turn() {
        if (busy || spread * 2 + 3 >= pages.size) return
        // The leaf takes the old right page with it and uncovers the next.
        skin(2, spread * 2 + 1); skin(3, spread * 2 + 2); skin(1, spread * 2 + 3)
        turning = 0f
    }

    /** True once a palm has lain on the closed book for a moment, and the book has opened for it. */
    fun opened(dt: Float): Boolean {
        if (!opening) {
            held = if (covered()) held + dt else (held - dt).coerceAtLeast(0f)
            if (held > 1.4f || poked) { opening = true; poked = false }
        }
        return open >= 1f
    }

    /** Whether a palm is over the book, near enough to be on it. */
    fun covered(): Boolean = (0..1).any { k ->
        val p = ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) } ?: return@any false
        abs(p.x - AT.x) < 0.16f + 0.10f * open && abs(p.z - AT.z) < 0.18f && p.y in 0f..0.15f
    }

    fun pinch(e: Entity): Boolean = (e == root).also { if (it) poked = true }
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
            turning += dt / 1.5f
            if (turning >= 1f) { turning = -1f; spread++; lay(); leaf.move(PARKED) }
            else leaf.move(Vector3(0f, THICK + 0.002f, 0f), Quat(Z_AXIS, PI.toFloat() * smooth(turning)))
        }
    }

    companion object {
        private const val W = 0.200f
        private const val D = 0.280f
        private const val THICK = 0.026f
        /** The page the player's name is already on. */
        private const val NAMED = 3
        /** Where the book lies, on the table. */
        private val AT = Vector3(0.04f, 0f, -0.02f)
    }
}
