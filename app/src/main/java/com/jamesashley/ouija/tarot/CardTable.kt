package com.jamesashley.ouija.tarot

import com.jamesashley.ouija.core.Poke
import android.util.Log
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Card
import com.jamesashley.ouija.core.Deck
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.lerp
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
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * The tarot deck on the table. The player touches the deck; the card it has already decided on turns over in its place.
 * [unwatched]: whether a point (in the root's frame) is outside what the player is looking at.
 */
class CardTable(private val ctx: SceneContext, private val table: BoardSet, backing: TextureResource?, private val unwatched: (Vector3) -> Boolean) {
    private class Slot(val at: Vector3, val turn: Float)
    private inner class Sprite {
        val face = paper()
        val entity = Entity().place(PARKED).also { e ->
            // Two leaves a hair apart: each hides the other from its own side.
            e.addChild(leaf("card-face", face, 0.0006f)); e.addChild(leaf("card-back", back, -0.0006f))
            table.root.addChild(e)
        }
        var card: Card? = null
        var slot = Slot(PARKED, 0f)
        var age = 0f
        var leaving = -1f
    }

    private val textures = HashMap<String, TextureResource?>()
    private val back = paper().also { m -> backing?.let { m.setBaseColorTexture(it) } }
    private val deck = Entity().place(PARKED).also { e ->
        val edge = paper().apply { setBaseColor(Color4(0.80f, 0.74f, 0.60f, 1f)) }
        e.addChild(ModelEntity(MeshResource.createBox(Vector3(W, THICK, H), 0.002f), edge).place(Vector3(0f, THICK / 2, 0f)))
        e.addChild(leaf("deck-top", back, THICK + 0.0005f))
        pickable(e, Vector3(0.12f, 0.08f, 0.16f))
        table.root.addChild(e)
    }
    private val sprites = ArrayList<Sprite>()
    /** The seven that can lie on the table, one a frame. Before the first draw. */
    suspend fun make() = repeat(7) { sprites += Sprite(); delay(12) }
    private var rigged = Deck(emptyList())
    private var slots: List<Slot> = emptyList()
    private var dealt = 0

    private var wanted = false
    var out = false
        private set
    private var waited = 0f
    private var turning = false
    private var armed = true
    private val pinched = Poke()
    /** Seconds no hand has been seen at all, and whether the deck was asked about this frame. */
    private var unseen = 0f
    private var asked = false
    /** A drawn card is still on its way. */
    val busy get() = sprites.any { it.card != null && it.leaving < 0f && it.age < DEAL_S }
    val changing get() = turning

    private fun paper() = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setRoughness(0.6f); setMetallic(0f); setCullingMode(MaterialCullingMode.NONE) }

    private fun leaf(name: String, m: PhysicallyBasedMaterial, y: Float) = meshEntity(name, m) {
        val w = W / 2; val h = H / 2
        quadUv(Vector3(-w, y, h), Vector3(w, y, h), Vector3(w, y, -h), Vector3(-w, y, -h), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
    }

    private fun texture(path: String): TextureResource? = textures.getOrPut(path) {
        runCatching { TextureResource.load(path, LoadType.FROM_ASSETS).also { it.toGlobal() } }.onFailure { Log.w(Kit.TAG, "cards: no $path ($it)") }.getOrNull()
    }

    /** Loads the faces that will be dealt, so that no draw stutters. */
    fun prepare() { for (path in dealtArt()) texture(path) }
    /** Which card the first of the three is, this time round. */
    var past = "a"
    private fun dealtArt() = (Deck.three(past) + Deck.CROSS + Card.GUEST).flatMap { listOf(it.art, Deck.turned(it).art) }.distinct()

    /** The same a lesson early and off the main thread: all at once they held the frames for nearly three seconds. */
    suspend fun prefetch() {
        for (path in dealtArt()) if (path !in textures) {
            val t = withContext(Dispatchers.IO) { runCatching { TextureResource.load(path, LoadType.FROM_ASSETS).also { it.toGlobal() } }.getOrNull() } ?: continue
            if (path !in textures) textures[path] = t
        }
    }

    /** Puts the deck on the table when nobody is looking there (or, at last, regardless). */
    fun deckIn() { wanted = true; waited = 0f }
    fun deckOut() { wanted = false; out = false; gather() }

    fun spread(name: String) {
        dealt = 0
        if (name == "three") { rigged = Deck(Deck.three(past)); slots = listOf(-0.09f, 0f, 0.09f).map { Slot(Vector3(it - 0.04f, 0f, 0.02f), 0f) } }
        else {
            rigged = Deck(Deck.CROSS + Card.GUEST)
            val c = Vector3(-0.07f, 0f, 0f)
            slots = listOf(Slot(c, 0f), Slot(c + Vector3(0f, 0.003f, 0f), (PI / 2).toFloat()), Slot(c + Vector3(0f, 0f, 0.125f), 0f),
                Slot(c + Vector3(-0.115f, 0f, 0f), 0f), Slot(c + Vector3(0f, 0f, -0.125f), 0f), Slot(c + Vector3(0.115f, 0f, 0f), 0f),
                // The last is laid over the heart of the cross.
                Slot(c + Vector3(0f, 0.007f, 0f), 0f))
        }
    }

    fun draw(): Card? {
        val slot = slots.getOrNull(dealt) ?: return null
        val s = sprites.firstOrNull { it.card == null } ?: return null
        val c = rigged.draw() ?: return null
        dealt++
        s.card = c; s.slot = slot; s.age = 0f; s.leaving = -1f
        texture(c.art)?.let { s.face.setBaseColorTexture(it) }
        Log.i(Kit.TAG, "cards: $c")
        return c
    }

    fun gather() { for (s in sprites) if (s.card != null && s.leaving < 0f) s.leaving = 0f }

    /** Changes the faces that change, once nobody is watching them. */
    fun turn() { turning = true; waited = 0f }

    /** Puts back what [what] (deck_in, spread, draw, turn) had left when the lesson was left: dealt cards lie face up at once. */
    fun redo(what: String, spread: String) {
        when (what) {
            "deck_in" -> { wanted = true; out = true }
            "spread" -> { for (s in sprites) { s.card = null; s.entity.move(PARKED) }; spread(spread) }
            "draw" -> { val n = dealt; draw(); if (dealt > n) sprites.last { it.card != null && it.age == 0f }.age = DEAL_S }
            "turn" -> for (s in sprites) s.card?.let { c -> val n = Deck.turned(c); s.card = n; texture(n.art)?.let { s.face.setBaseColorTexture(it) } }
        }
    }

    /** Whether the deck was touched this frame. A hand must leave it before it counts again. */
    fun touched(): Boolean {
        asked = true
        val pinch = pinched.take()
        if (!out) return false
        if (!pinch && (!armed || (near() ?: 9f) > 0.055f)) return false
        armed = false
        return true
    }

    /** Metres from the deck to the nearest fingertip, or null with no hand in sight. */
    private fun near(): Float? { val top = table.world(DECK + Vector3(0f, THICK, 0f)); return (0..1).flatMap { k -> listOf(Joint.tip(0), Joint.tip(1)).mapNotNull { ctx.jointPos[k * Joint.N + it] } }.minOfOrNull { dist(it, top) } }

    /** A hand counts once it has left the deck. One that lies there before a card is due, or is lost from sight for a moment, does not. */
    private fun hands(dt: Float) {
        val d = near()
        unseen = if (d == null) unseen + dt else 0f
        if (unseen > 0.5f || d != null && d > 0.11f) armed = true
        else if (!asked && d != null && d < 0.055f) armed = false
        asked = false
    }

    fun pinch(e: Entity): Boolean { if (e != deck || !out) return false; pinched.set(); return true }
    fun fakeTouch() = table.fakeHandAt(DECK + Vector3(0f, THICK + 0.01f, 0f))

    fun update(dt: Float) {
        waited += dt
        hands(dt)
        if (wanted && !out && (unwatched(table.world(DECK)) || waited > 8f)) { out = true; Log.i(Kit.TAG, "cards: the deck is there after %.1f s".format(waited)) }
        deck.move(if (out) DECK else PARKED, yawQuat(0.12f))
        if (turning) {
            val open = sprites.filter { it.card != null && it.leaving < 0f }
            if (waited > 9f || open.all { unwatched(table.world(it.slot.at)) }) {
                turning = false
                for (s in open) { val n = Deck.turned(s.card!!); if (n != s.card) { s.card = n; texture(n.art)?.let { s.face.setBaseColorTexture(it) }; Log.i(Kit.TAG, "cards: now $n") } }
            }
        }
        for (s in sprites) {
            if (s.card == null) continue
            s.age += dt
            if (s.leaving >= 0f) { s.leaving += dt; if (s.leaving > 0.5f) { s.card = null; s.entity.move(PARKED); continue } }
            val k = smooth(if (s.leaving >= 0f) 1f - s.leaving / 0.5f else s.age / DEAL_S)
            val flip = smooth(if (s.leaving >= 0f) 1f - s.leaving / 0.4f else (s.age - 0.35f) / 0.6f)
            val p = lerp(DECK + Vector3(0f, THICK, 0f), s.slot.at + Vector3(0f, 0.002f, 0f), k) + Vector3(0f, 0.07f * sin(k * PI.toFloat()), 0f)
            s.entity.move(p, yawQuat(0.12f * (1f - k) + s.slot.turn * k) * Quat(Z_AXIS, PI.toFloat() * (1f - flip)))
        }
    }

    companion object {
        private const val W = 0.070f
        private const val H = 0.1208f
        private const val THICK = 0.016f
        private const val DEAL_S = 1.1f
        private val DECK = Vector3(0.21f, 0f, 0.06f)
        /** The back of every card, read off the main thread. */
        suspend fun backing(): TextureResource? = withContext(Dispatchers.IO) {
            runCatching { TextureResource.load("tarot/back.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } }.onFailure { Log.w(Kit.TAG, "cards: no back ($it)") }.getOrNull()
        }
    }
}
