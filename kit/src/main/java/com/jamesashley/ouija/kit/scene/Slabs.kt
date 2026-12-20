package com.jamesashley.ouija.kit.scene

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3

/**
 * One board's cards as glass slabs (the `Slab` graph): the cards' text painted once into a [TextPlate] (with a page
 * for each state a card can show), one slab mesh per card built a frame at a time (a mesh costs about 15 ms), one
 * material per card so each lights on its own. [show] starts a set; [put] places card i each frame; [clear] takes the
 * set away. Until a card's slab is built, [ready] says no, and the caller draws its old panel face instead.
 */
class Slabs(private val root: Entity, private val name: String) {
    /** How card [i] looks this frame. [page] the TextPlate page; [hot] 0..1 the edge's glow; [edge] its colour. */
    class Look(val page: Int = 0, val hot: Float = 0f, val edge: Color4 = AQUA, val gain: Float = 1f, val glass: Color4? = null,
               /** Stretched along its own axes (a melting card sags): null keeps the plain [scale]. */
               val stretch: Vector3? = null, val scale: Float = 1f)

    private var key: String? = null
    private var cards: List<TextPlate.Card> = emptyList()
    private var plate: TextPlate? = null
    private var tex: TextureResource? = null
    private val built = ArrayList<Entity?>()
    private val mats = ArrayList<Params>()
    private var depth = 0.012f
    private var glassTint = GLASS

    /** Set [cards] up under [key] (nothing happens if that set is already up). [mono]: the noir look's greys. */
    fun show(key: String, cards: List<TextPlate.Card>, pages: List<TextPlate.Page>, mono: Boolean = false, depth: Float = 0.012f) {
        if (key == this.key) return
        clear()
        this.key = key; this.cards = cards; this.depth = depth
        glassTint = if (mono) GLASS_MONO else GLASS
        val p = TextPlate("$name-$key").also { plate = it }
        p.paint(cards, pages, mono) { t -> if (this.key == key) { tex = t; mats.take(cards.size).forEach { runCatching { it.material.setParameter("Text", t) } } } }
        repeat(cards.size) { built += null }
    }

    /** One frame's building: the next card's mesh, once the text is painted. */
    fun update() {
        val p = plate ?: return
        if (tex == null) return
        val i = built.indexOfFirst { it == null }
        if (i < 0) return
        while (mats.size <= i) mats += (Shaders.params("Slab") ?: return).also { m -> tex?.let { runCatching { m.material.setParameter("Text", it) } } }
        val m = mats[i]
        runCatching { m.material.setParameter("Text", tex!!) }
        val c = cards[i]
        m.set("HW", c.w / 2); m.set("HH", c.h / 2); m.set("Glass", glassTint)
        val e = ModelEntity(TextPlate.slab("$name$i", c.w, c.h, depth, p.cells[i]), m.material).place(PARKED)
        root.addChild(e)
        built[i] = e
        if (built.none { it == null }) Log.i(Kit.TAG, "slabs $name: ${cards.size} cards of $key built")
    }

    fun ready(i: Int) = built.getOrNull(i) != null

    /** Places card [i] at [at] turned [rot] ([at] PARKED hides it), looking as [look] says. */
    fun put(i: Int, at: Vector3, rot: Quat, look: Look = Look()) {
        val e = built.getOrNull(i) ?: return
        e.move(at, rot, look.scale)
        look.stretch?.let { s -> e.components[TransformComponent::class.java]?.setScaleVector(Vector3(s.x * look.scale, s.y * look.scale, s.z * look.scale)) }
        if (at == PARKED) return
        val m = mats[i]
        m.set("VOff", -look.page * (plate?.pageShift ?: 0f), eps = 1e-5f)
        m.set("Hot", look.hot); m.set("Gain", look.gain)
        m.set("Edge", look.edge); m.set("Glass", look.glass ?: glassTint)
    }

    fun hide(i: Int) { built.getOrNull(i)?.move(PARKED) }

    fun clear() {
        built.forEach { it?.let { e -> root.removeChild(e) } }
        // New materials for the next set: a material whose entity is taken away is released with it (reusing one
        // throws "can't construct ModelComponent with a closed ShaderGraphMaterial", seen 16 Dec going from the life
        // costs to the dossier).
        built.clear(); mats.clear(); key = null; plate = null; tex = null; cards = emptyList()
    }

    companion object {
        /**
         * A glass vessel (a sorting slot): an open cup of radius [r] and height [h] about +Y, centred on its origin,
         * walls inside and out and a floor. For the `Slab` graph with HW 1 and HH h/2: uv1.y is the height from the
         * middle, so the two rims are lit; uv0 is a black texel of any plate, so no text shows.
         */
        fun vessel(name: String, r: Float, h: Float, seg: Int = 40): com.pico.spatial.core.ecs.resource.MeshResource {
            val pos = ArrayList<Vector3>(); val nor = ArrayList<Vector3>(); val idx = ArrayList<Int>()
            val uv0 = ArrayList<com.pico.spatial.core.math.Vector2>(); val uv1 = ArrayList<com.pico.spatial.core.math.Vector2>()
            val black = com.pico.spatial.core.math.Vector2(2f / TextPlate.SIZE, 0.9999f)
            fun v(p: Vector3, n: Vector3, y: Float) { pos += p; nor += n; uv0 += black; uv1 += com.pico.spatial.core.math.Vector2(0f, y) }
            val hh = h / 2
            for (side in listOf(1f, -1f)) for (k in 0 until seg) {
                val a0 = k * 2 * Math.PI.toFloat() / seg; val a1 = (k + 1) * 2 * Math.PI.toFloat() / seg
                val rr = if (side > 0) r else r * 0.94f
                val i = pos.size
                for ((a, y) in listOf(a0 to -hh, a1 to -hh, a1 to hh, a0 to hh)) {
                    v(Vector3(kotlin.math.cos(a) * rr, y, kotlin.math.sin(a) * rr), Vector3(kotlin.math.cos(a) * side, 0f, kotlin.math.sin(a) * side), y)
                }
                // Outside wound one way, inside the other, so each faces out of its own surface.
                if (side > 0) idx += listOf(i, i + 3, i + 2, i, i + 2, i + 1) else idx += listOf(i, i + 1, i + 2, i, i + 2, i + 3)
            }
            // The rim's top: a thin ring joining the walls.
            for (k in 0 until seg) {
                val a0 = k * 2 * Math.PI.toFloat() / seg; val a1 = (k + 1) * 2 * Math.PI.toFloat() / seg
                val i = pos.size
                for ((a, rr) in listOf(a0 to r, a1 to r, a1 to r * 0.94f, a0 to r * 0.94f)) v(Vector3(kotlin.math.cos(a) * rr, hh, kotlin.math.sin(a) * rr), UP, hh)
                idx += listOf(i, i + 3, i + 2, i, i + 2, i + 1)
            }
            // The floor, facing up into the cup.
            val c = pos.size
            v(Vector3(0f, -hh + 0.002f, 0f), UP, 0f)
            for (k in 0..seg) { val a = k * 2 * Math.PI.toFloat() / seg; v(Vector3(kotlin.math.cos(a) * r * 0.94f, -hh + 0.002f, kotlin.math.sin(a) * r * 0.94f), UP, 0f) }
            for (k in 0 until seg) idx += listOf(c, c + 2 + k, c + 1 + k)
            val model = com.pico.spatial.core.ecs.resource.MeshModel(pos, idx, nor, emptyList(), uv0, uv1)
            return com.pico.spatial.core.ecs.resource.MeshResource.createWithMeshModel(model,
                com.pico.spatial.core.ecs.BoundingBox(center = Vector3(0f, 0f, 0f), halfExtent = Vector3(r, hh, r)), name)
        }

        /**
         * A glass chute or tray: an open box [w] x [d] (x, z), [h] tall about +Y, centred on its origin, walls inside
         * and out, a rim and a floor. For the `Slab` graph with HW 1 and HH h: uv1.y is the height above the floor, so
         * only the top rim is lit (and a glow fades down the walls from it).
         */
        fun chute(name: String, w: Float, d: Float, h: Float, wall: Float = 0.006f): com.pico.spatial.core.ecs.resource.MeshResource {
            val pos = ArrayList<Vector3>(); val nor = ArrayList<Vector3>(); val idx = ArrayList<Int>()
            val uv0 = ArrayList<com.pico.spatial.core.math.Vector2>(); val uv1 = ArrayList<com.pico.spatial.core.math.Vector2>()
            val black = com.pico.spatial.core.math.Vector2(2f / TextPlate.SIZE, 0.9999f)
            val hh = h / 2
            /** A quad a, b, c, e (counter-clockwise seen from where [n] points). */
            fun quad(a: Vector3, b: Vector3, c: Vector3, e: Vector3, n: Vector3) {
                val i = pos.size
                for (p in listOf(a, b, c, e)) { pos += p; nor += n; uv0 += black; uv1 += com.pico.spatial.core.math.Vector2(0f, p.y + hh) }
                idx += listOf(i, i + 1, i + 2, i, i + 2, i + 3)
            }
            for ((inset, out) in listOf(0f to 1f, wall to -1f)) {
                val x = w / 2 - inset; val z = d / 2 - inset
                val y0 = if (inset > 0f) -hh + 0.002f else -hh
                // Front (+Z), back (-Z), right (+X), left (-X); the inner walls face inward.
                if (out > 0) {
                    quad(Vector3(-x, y0, z), Vector3(x, y0, z), Vector3(x, hh, z), Vector3(-x, hh, z), Vector3(0f, 0f, 1f))
                    quad(Vector3(x, y0, -z), Vector3(-x, y0, -z), Vector3(-x, hh, -z), Vector3(x, hh, -z), Vector3(0f, 0f, -1f))
                    quad(Vector3(x, y0, z), Vector3(x, y0, -z), Vector3(x, hh, -z), Vector3(x, hh, z), Vector3(1f, 0f, 0f))
                    quad(Vector3(-x, y0, -z), Vector3(-x, y0, z), Vector3(-x, hh, z), Vector3(-x, hh, -z), Vector3(-1f, 0f, 0f))
                } else {
                    quad(Vector3(x, y0, z), Vector3(-x, y0, z), Vector3(-x, hh, z), Vector3(x, hh, z), Vector3(0f, 0f, -1f))
                    quad(Vector3(-x, y0, -z), Vector3(x, y0, -z), Vector3(x, hh, -z), Vector3(-x, hh, -z), Vector3(0f, 0f, 1f))
                    quad(Vector3(x, y0, -z), Vector3(x, y0, z), Vector3(x, hh, z), Vector3(x, hh, -z), Vector3(-1f, 0f, 0f))
                    quad(Vector3(-x, y0, z), Vector3(-x, y0, -z), Vector3(-x, hh, -z), Vector3(-x, hh, z), Vector3(1f, 0f, 0f))
                }
            }
            // The rim: four strips joining the walls at the top.
            val ox = w / 2; val oz = d / 2; val ix = ox - wall; val iz = oz - wall
            quad(Vector3(-ox, hh, oz), Vector3(ox, hh, oz), Vector3(ix, hh, iz), Vector3(-ix, hh, iz), UP)
            quad(Vector3(ox, hh, -oz), Vector3(-ox, hh, -oz), Vector3(-ix, hh, -iz), Vector3(ix, hh, -iz), UP)
            quad(Vector3(ox, hh, oz), Vector3(ox, hh, -oz), Vector3(ix, hh, -iz), Vector3(ix, hh, iz), UP)
            quad(Vector3(-ox, hh, -oz), Vector3(-ox, hh, oz), Vector3(-ix, hh, iz), Vector3(-ix, hh, -iz), UP)
            // The floor, inside, facing up.
            quad(Vector3(-ix, -hh + 0.002f, iz), Vector3(ix, -hh + 0.002f, iz), Vector3(ix, -hh + 0.002f, -iz), Vector3(-ix, -hh + 0.002f, -iz), UP)
            val model = com.pico.spatial.core.ecs.resource.MeshModel(pos, idx, nor, emptyList(), uv0, uv1)
            return com.pico.spatial.core.ecs.resource.MeshResource.createWithMeshModel(model,
                com.pico.spatial.core.ecs.BoundingBox(center = Vector3(0f, 0f, 0f), halfExtent = Vector3(ox, hh, oz)), name)
        }

        val AQUA = Color4(0.45f, 0.95f, 1f, 1f)
        val GREEN = Color4(0.25f, 1f, 0.5f, 1f)
        val CORAL = Color4(1f, 0.42f, 0.34f, 1f)
        val AMBER = Color4(1f, 0.72f, 0.25f, 1f)
        val SILVER = Color4(0.9f, 0.9f, 0.9f, 1f)
        val GLASS = Color4(0.035f, 0.07f, 0.09f, 1f)
        val GLASS_MONO = Color4(0.08f, 0.08f, 0.08f, 1f)
        val GLASS_GREY = Color4(0.2f, 0.2f, 0.21f, 1f)
    }
}
