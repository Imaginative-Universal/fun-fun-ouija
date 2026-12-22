package com.jamesashley.ouija.unseen

import android.util.Log
import com.jamesashley.ouija.core.Haunt
import com.jamesashley.ouija.core.Json
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.floor
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * The filmed figures: short loops of footage laid out frame by frame on one sheet (tools/art/atlas.py), shown by the
 * Flip shader. A sheet is read once and shared; each [Film] is one figure in the room.
 */
class Ghosts(private val ctx: SceneContext) {
    class Sheet(val texture: TextureResource, val cols: Int, val rows: Int, val aspect: Float) { val frames get() = cols * rows }
    private val sheets = HashMap<String, Sheet>()
    /** Two lessons may ask for the same sheet at once; each is tens of megabytes. */
    private val one = Mutex()
    private val facts: Map<*, *> by lazy {
        runCatching { Json.parse(ctx.context.assets.open("ghost/atlas.json").bufferedReader().use { it.readText() }) as Map<*, *> }
            .onFailure { Log.w(Kit.TAG, "ghosts: no atlas.json ($it)") }.getOrDefault(emptyMap<String, Any>())
    }

    /** Reads the sheets [names], off the main thread. Those already here are left alone. */
    suspend fun fetch(names: Collection<String>) = one.withLock {
        for (n in names) {
            if (n in sheets) continue
            val f = facts[n] as? Map<*, *> ?: continue
            val t0 = System.nanoTime()
            val t = withContext(Dispatchers.IO) { runCatching { TextureResource.load("ghost/$n.png", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onFailure { Log.w(Kit.TAG, "ghosts: no $n ($it)") }.getOrNull() ?: continue
            sheets[n] = Sheet(t, (f["cols"] as Double).toInt(), (f["rows"] as Double).toInt(), (f["aspect"] as Double).toFloat())
            Log.i(Kit.TAG, "ghosts: $n in ${(System.nanoTime() - t0) / 1_000_000} ms")
        }
    }

    fun has(name: String) = name in sheets
    val names get() = sheets.keys.filter { it != NEAR }

    /**
     * One figure, [height] metres tall with its feet at the entity's origin, or null without the shader. [sort]: what is
     * drawn first is drawn behind; Koko's paper is at -13 and up. It is nowhere until its entity is given a parent: [stand], or
     * a hole's world. [wet]: it stands behind a mirror that gives like water ([com.jamesashley.ouija.breach.Water.bend]).
     */
    fun film(height: Float, sort: Float = -30f, wet: Boolean = false): Film? {
        val skin = Shaders.params(if (wet) "Wet" else "Flip") ?: return null
        return Film(skin, height, sort)
    }

    inner class Film(val skin: Params, private val height: Float, sort: Float) {
        // One metre square, its foot at the middle of its lower edge: a change of sheet only changes the scale.
        private val card = meshEntity("ghost", skin.material) {
            quadUv(Vector3(-0.5f, 0f, 0f), Vector3(0.5f, 0f, 0f), Vector3(0.5f, 1f, 0f), Vector3(-0.5f, 1f, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }.also { it.components.set(SortAsUIElementComponent(sort)); it.components[com.pico.spatial.core.ecs.ModelComponent::class.java]?.mesh?.toGlobal() }
        // Only the legs: the lower [LEGS] of the same picture, for one whose top half is above the ceiling.
        private val legs = meshEntity("ghost-legs", skin.material) {
            quadUv(Vector3(-0.5f, 0f, 0f), Vector3(0.5f, 0f, 0f), Vector3(0.5f, LEGS, 0f), Vector3(-0.5f, LEGS, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, LEGS), Vector2(0f, LEGS))
        }.also { it.components.set(SortAsUIElementComponent(sort)); it.components[com.pico.spatial.core.ecs.TransformComponent::class.java]?.setScaleVector(Vector3(0f, 0f, 0f)) }
        val entity = Entity().place(PARKED).also { it.addChild(card); it.addChild(legs) }
        /** Shows only its legs ([LEGS] of it, from the feet): what is above them is through the ceiling. */
        var cut = false
            private set
        /** The height it was last put on at, in place of the film's own. */
        private var tall: Float? = null
        private val rnd = Random(System.nanoTime())
        var name = ""
            private set
        /** All but upon the player: the woman whose face the hair covers shows it. */
        var near = false
            set(v) { if (v != field) { field = v; if (name in HAIR) wear(name) } }
        private var sheet: Sheet? = null
        /** Metres its picture is wide and high. */
        var wide = 1f
            private set
        var high = 1f
            private set
        /** Frames a second. */
        var rate = 9f
        var opacity = 0f
        /** How light the picture is: figures in the room are kept dim. */
        var gain = 0.75f
        /**
         * The old tape: every so often the picture breaks, and when it clears the figure stands another way, or is
         * another figure out of [others]. Never more than one break in [LEAST] seconds; [soft] fades instead.
         */
        var broken = false
        var soft = false
        var others: List<String> = emptyList()
        /** Called as the picture breaks; true: it will clear on another figure. */
        var flickers: ((Boolean) -> Unit)? = null
        private var becomes: String? = null
        private var at = rnd.nextFloat() * 20f
        private var next = 2f
        private var tear = 0f
        private var swapped = true
        private var dip = 1f

        /** Puts on [name], [height] metres tall (else its own), whole or ([cut]) only its legs. */
        fun wear(name: String, height: Float?, cut: Boolean) { tall = height; this.cut = cut; wear(name) }

        fun wear(name: String) {
            val s = (if (near && name in HAIR) sheets[NEAR] else null) ?: sheets[name] ?: return
            this.name = name; sheet = s
            runCatching { skin.material.setParameter("Tex", s.texture) }.onFailure { Log.w(Kit.TAG, "ghosts: no picture on $name ($it)") }
            skin.set("Cols", s.cols.toFloat()); skin.set("Rows", s.rows.toFloat())
            val h = tall ?: when (name) { in Haunt.LOW -> height * LOW; "steps" -> STEPS; else -> height }
            wide = h * s.aspect; high = h
            val zero = Vector3(0f, 0f, 0f)
            card.components[com.pico.spatial.core.ecs.TransformComponent::class.java]?.setScaleVector(if (cut) zero else Vector3(h * s.aspect, h, 1f))
            legs.components[com.pico.spatial.core.ecs.TransformComponent::class.java]?.setScaleVector(if (cut) Vector3(h * s.aspect, h, 1f) else zero)
        }

        /** Sets the loop [k] of the way through, for a walk driven by the ground covered. */
        fun seek(k: Float) { val n = sheet?.frames ?: return; at = (k - floor(k)) * n }

        fun update(dt: Float) {
            val s = sheet ?: return
            at += dt * rate
            if (broken) {
                next -= dt
                if (next <= 0f) { next = LEAST + rnd.nextFloat() * 3.2f; tear = BREAK; swapped = false
                    becomes = others.filter { it != name && it in sheets }.randomOrNull(rnd)?.takeIf { rnd.nextFloat() < 0.6f }; flickers?.invoke(becomes != null) }
            }
            if (tear > 0f) {
                tear = (tear - dt).coerceAtLeast(0f)
                if (!swapped && tear < BREAK / 2) {
                    swapped = true
                    becomes?.let { wear(it) }
                    at = rnd.nextFloat() * (sheet?.frames ?: 1)
                }
            }
            val k = tear / BREAK
            val bump = 4f * k * (1f - k)
            dip = if (soft) 1f - bump else 1f
            val n = (sheet ?: s).frames
            val f = at - floor(at / n) * n
            val c = floor(f).coerceAtMost(n - 1f)
            skin.set("Cell", c, 0f); skin.set("Next", (c + 1f) % n, 0f); skin.set("Mix", f - c, 0.02f)
            skin.set("Tear", if (soft) 0f else bump * 0.9f, 0.01f)
            skin.set("Grain", 0.22f + if (soft) 0f else bump * 0.9f, 0.01f)
            skin.set("Gain", gain); skin.set("Opacity", opacity * dip)
        }

        /** Puts it in the room itself. */
        fun stand() { ctx.root.addChild(entity) }

        fun hide() { opacity = 0f; entity.move(PARKED) }
    }

    companion object {
        /** Of a figure, how much is left below a ceiling it stands through. */
        const val LEGS = 0.42f
        private const val NEAR = "near"
        /** Metres a cell of her on the stairs is high (tools/art/steps.py): bent over she takes up less of it. */
        private const val STEPS = 1.90f
        private val HAIR = listOf("tall")
        /** Of a figure's height, how much of it, if it crawls ([Haunt.LOW]), is above the floor. */
        private const val LOW = 0.42f
        /** Seconds between one break of the picture and the next, at the least: quick changes, never a strobe. */
        private const val LEAST = 1.3f
        private const val BREAK = 0.34f
    }
}
