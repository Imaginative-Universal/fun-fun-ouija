package com.jamesashley.ouija.breach

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Dyn
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * A piece of the player's own wall that is cold glass, with nobody behind it. It is breathed on from inside; a hand is laid flat
 * on it and drawn down, and through the streak it leaves an eye looks out, blinks once, and is breathed over again. It is
 * [her] before the player has met her (playthrough 3, lesson 3). [world]: the hole's, z 0 the wall and what is behind it less.
 */
class Fogged(private val ctx: SceneContext, private val world: Entity) {
    /** The fog: a sheet of small squares, each corner as thick as the fog is there. A mesh of this kind is sent every frame. */
    private inner class Sheet : Dyn(NX * NY, 1, Vector3(0f, 0f, 0f), Vector3(W, H, 0.1f), "fogged") {
        fun draw(thick: FloatArray) {
            begin(); var q = 0
            for (j in 0 until NY) for (i in 0 until NX) {
                for (k in 0 until 4) {
                    val ii = i + if (k == 1 || k == 2) 1 else 0; val jj = j + if (k >= 2) 1 else 0; val t = thick[jj * (NX + 1) + ii]
                    // Thick fog is paler, with the room's own light on it.
                    val g = (0.07f + 0.12f * t) * (0.80f + 0.40f * grain[jj * (NX + 1) + ii]); color(g * 0.90f, g, g * 1.06f, t); put(q * 4 + k, x(ii), y(jj), 0f)
                }
                q++
            }
            n = q; end()
        }
    }
    private fun skin() = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false); setApplyToneMapping(false); setOpacity(0f) }
    private val palm = skin(); private val open = skin(); private val shut = skin()
    private val hand = picture("fogged-hand", palm, -28f); private val face = Entity().place(PARKED).also { world.addChild(it) }
    private val size = (NX + 1) * (NY + 1)
    /** How much has been breathed on each place, how clean each has been wiped, and what is seen of both. */
    private val breath = FloatArray(size); private val wiped = FloatArray(size); private val thick = FloatArray(size)
    private val grain = FloatArray(size) { i -> 0.55f * noise(x(i % (NX + 1)) * 9f, y(i / (NX + 1)) * 9f) + 0.45f * noise(x(i % (NX + 1)) * 31f + 7f, y(i / (NX + 1)) * 31f) }
    private val sheet = Sheet()
    private var shape: Bitmap? = null
    private var ready = false
    var gentle = false
    /** Heard as it happens: "blow", "palm", "squeak". */
    var heard: (String) -> Unit = {}
    private var said = 0

    init {
        world.addChild(meshEntity("fogged-dark", UnlitMaterial.create().apply { setBaseColor(Color4(0.006f, 0.008f, 0.010f, 1f)); setCullingMode(MaterialCullingMode.NONE) }) {
            quad(Vector3(-1.5f, -1.5f, -0.8f), Vector3(1.5f, -1.5f, -0.8f), Vector3(1.5f, 1.5f, -0.8f), Vector3(-1.5f, 1.5f, -0.8f)) })
        for ((m, s) in listOf(open to -29.5f, shut to -29f)) face.addChild(card("fogged-face", m, s))
        world.addChild(ModelEntity(sheet.mesh, glow(Color4(1f, 1f, 1f, 1f), 1f)).place(Vector3(0f, 0f, -0.012f)).also { it.components.set(SortAsUIElementComponent(-27f)) })
    }

    private fun card(name: String, m: UnlitMaterial, sort: Float) = meshEntity(name, m) {
        quadUv(Vector3(-0.5f, -0.5f, 0f), Vector3(0.5f, -0.5f, 0f), Vector3(0.5f, 0.5f, 0f), Vector3(-0.5f, 0.5f, 0f), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
    }.also { it.components.set(SortAsUIElementComponent(sort)) }
    private fun picture(name: String, m: UnlitMaterial, sort: Float) = Entity().place(PARKED).also { it.addChild(card(name, m, sort)); world.addChild(it) }

    suspend fun load() {
        if (ready) return
        for ((m, f) in listOf(palm to "palm", open to "stare", shut to "stare_shut"))
            withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/$f.png", LoadType.FROM_ASSETS) } }.onSuccess { m.setBaseColorTexture(it) }.onFailure { Log.w(Kit.TAG, "fogged: no $f ($it)") }
        shape = withContext(Dispatchers.IO) { runCatching { ctx.context.assets.open("breach/palm.png").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 8 }) } }.getOrNull() }
        ready = true
    }

    /** One frame, [t] seconds after it opened; the player's eye at ([lx], [ly], [lz]) of the hole's frame. */
    fun update(dt: Float, t: Float, lx: Float, ly: Float, lz: Float) {
        // Three breaths before the hand, and then one now and again; the one at SHUT is laid over the streak.
        for ((i, at) in BREATHS.withIndex()) if (t in at..at + 1.8f) breathe((t - at) / 1.8f, dt, if (i == 3) 1.6f else 1f)
        if (t > SHUT + 5f) breathe(((t - SHUT) % 5f / 1.8f).coerceAtMost(1f), dt, 0.5f)
        val press = smooth((t - PRESS) / 0.22f); val off = smooth((t - LIFT) / 0.5f); val k = smooth((t - DRAG) / (LIFT - DRAG))
        val hy = TOP - (TOP - LOW) * k
        if (press > 0.6f && off < 0.3f) wipe(hy)
        for (i in 0 until size) {
            // What is left thins by itself, and beads at the streak's lower edge run down.
            breath[i] = (breath[i] - dt * 0.008f).coerceAtLeast(0.10f)
            if (t > SHUT) wiped[i] = (wiped[i] - dt * 0.55f * breath[i] * (0.6f + 0.8f * grain[i])).coerceAtLeast(0f)
        }
        if (t in LIFT..SHUT) drip(t - LIFT)
        for (i in 0 until size) thick[i] = 0.96f * smooth((breath[i] * 1.12f - 0.46f * grain[i]).coerceIn(0f, 1f)) * (1f - smooth(wiped[i]))
        sheet.draw(thick)
        val there = press * (1f - off)
        palm.setOpacity(0.92f * there)
        // It comes out of the dark onto the glass, and the glass flattens it.
        if (there > 0.01f) hand.move(Vector3(0f, hy, -0.018f - 0.10f * (1f - press) - 0.10f * off), null, HAND * (1.05f - 0.05f * press)) else hand.move(PARKED)
        val come = smooth((t - EYE) / 1.6f) * (1f - smooth((t - SHUT - 0.8f) / 1.2f))
        val blink = (1f - abs(t - BLINK) / 0.16f).coerceIn(0f, 1f).let { smooth(it * 1.6f) }
        val light = if (gentle) 0.45f else 0.80f
        open.setOpacity(light * come); shut.setOpacity(light * come * blink)
        // On the player's own line through the streak, so it is met from wherever they sit.
        val d = -0.16f + 0.05f * come; val sy = (TOP + LOW) / 2 + 0.03f
        if (come > 0.01f) face.move(Vector3(-lx / lz * -d + 0.004f * sin(t * 0.7f) - EYE_X * FACE, sy + (ly - sy) / lz * d - EYE_Y * FACE, d), null, FACE) else face.move(PARKED)
        while (said < CUES.size && t >= CUES[said].first) heard(CUES[said++].second)
    }

    private fun breathe(u: Float, dt: Float, hard: Float) {
        val r = 0.07f + 0.30f * smooth(u)
        for (j in 0..NY) for (i in 0..NX) {
            val dx = x(i) - 0.01f; val dy = y(j) - 0.02f
            val o = j * (NX + 1) + i; breath[o] = (breath[o] + dt * hard * 0.75f * exp(-(dx * dx + dy * dy * 0.7f) / (r * r)) * (1f - u * 0.6f)).coerceAtMost(1f)
        }
    }

    /** Clean wherever the hand lies, and it stays so behind it: rough at the edges, with fine lines where the skin dragged. */
    private fun wipe(hy: Float) {
        val s = shape ?: return
        for (j in 0..NY) for (i in 0..NX) {
            val u = x(i) / HAND + 0.5f; val v = 0.5f - (y(j) - hy) / HAND
            if (u !in 0f..0.999f || v !in 0f..0.999f) continue
            val a = (s.getPixel((u * s.width).toInt(), (v * s.height).toInt()) ushr 24) / 255f
            val o = j * (NX + 1) + i; wiped[o] = max(wiped[o], a * (0.86f + 0.14f * noise(x(i) * 160f, 3f)))
        }
    }

    private fun drip(t: Float) {
        for (q in 0 until 4) {
            val at = -0.045f + 0.030f * q; val from = LOW - 0.045f + 0.012f * sin(q * 5f); val to = from - min(0.13f, (0.010f + 0.012f * ((q * 0.618f) % 1f)) * t * 1.6f)
            for (j in 0..NY) if (y(j) in to..from) { for (i in 0..NX) { val d = abs(x(i) - at - 0.003f * sin(y(j) * 60f + q)); if (d < 0.006f) { val o = j * (NX + 1) + i; wiped[o] = max(wiped[o], 0.85f * (1f - d / 0.006f)) } } }
        }
    }

    companion object {
        /** Half its width and height. */
        const val W = 0.30f
        const val H = 0.40f
        private const val NX = 68
        private const val NY = 72
        /** The corners lie close together where the hand goes, and far apart about it. */
        private fun close(i: Int, n: Int, few: Int, half: Float, whole: Float): Float =
            if (i < few) -whole + (whole - half) * i / few else if (i > n - few) half + (whole - half) * (i - n + few) / few else -half + 2 * half * (i - few) / (n - 2 * few)
        private val XS = FloatArray(NX + 1) { close(it, NX, 6, 0.145f, W * 1.05f) }
        private val YS = FloatArray(NY + 1) { close(it, NY, 5, 0.29f, H * 1.05f) }
        private fun x(i: Int) = XS[i]
        private fun y(j: Int) = YS[j]
        /** Seconds until it has all been seen. */
        const val LONG = 17f
        /** Seconds: the hand is laid on, begins to move, is taken off; the eye comes, blinks; it is breathed over. */
        private const val PRESS = 6.2f
        private const val DRAG = 7.4f
        private const val LIFT = 9.6f
        private const val EYE = 9.9f
        private const val BLINK = 12.4f
        private const val SHUT = 14.0f
        private val BREATHS = floatArrayOf(1.0f, 2.9f, 4.6f, SHUT)
        private val CUES = listOf(1.0f to "blow", 2.9f to "blow", 4.6f to "blow", PRESS to "palm", DRAG to "squeak", SHUT to "blow")
        /** The middle of the hand, where it is laid on and where it stops; its picture's and the face's side in metres. */
        private const val TOP = 0.13f
        private const val LOW = -0.09f
        private const val HAND = 0.27f
        private const val FACE = 0.34f
        /** Where the eye is in the face's picture, from its middle, as a share of its side (right and up). */
        private const val EYE_X = 0f
        private const val EYE_Y = 0.04f

        /** Smooth noise, 0..1. */
        private fun noise(x: Float, y: Float): Float {
            fun h(a: Float, b: Float): Float { val s = sin(a * 127.1f + b * 311.7f) * 43758.547f; return s - floor(s) }
            val i = floor(x); val j = floor(y); val u = smooth(x - i); val v = smooth(y - j)
            return (h(i, j) * (1 - u) + h(i + 1, j) * u) * (1 - v) + (h(i, j + 1) * (1 - u) + h(i + 1, j + 1) * u) * v
        }

        /** Its outline: a window's shape with no window's straight lines. */
        fun outline() = FloatArray(120) { i ->
            val a = 2 * Math.PI.toFloat() * i / 120; val c = abs(kotlin.math.cos(a)); val s = abs(sin(a))
            ((c / W).pow(5f) + (s / H).pow(5f)).pow(-0.2f) * (1f + 0.012f * sin(a * 5f) + 0.008f * sin(a * 11f + 1f) + 0.005f * sin(a * 23f))
        }
    }
}
