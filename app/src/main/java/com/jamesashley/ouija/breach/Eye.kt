package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.sheetEntity
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The eye behind the wall. At first the hole shows only skin, breathing. Then it opens, looks about for whoever made the
 * noise, finds the player, and its pupil closes down to a point. It is wet (the Eye graph): the player's own room lies in
 * it. The pictures are photographs taken apart by tools/art/eye.py.
 *
 * [root] is the middle of the ball, its +z out of the wall. The lids are shells that turn about the line through the
 * corners of the eye, as real ones slide.
 */
class Eye(private val whose: Whose = Whose.HERS) {
    /** Whose eye it is, and what its pictures are called: a person's, the goat-footed wheel's (playthrough 4) or the buried dog's (5). */
    enum class Whose(val ball: String, val lid: String) { HERS("breach/eye.jpg", "breach/lid.jpg"), GOAT("breach/eye_goat.jpg", "breach/lid_goat.jpg"), DOG("breach/eye_dog.jpg", "breach/lid_dog.jpg") }
    /** What comes back out of a dog's pupil in the dark, laid over the hole. */
    private val shine = if (whose == Whose.DOG) Shaders.params("Soft") { set("Color", Color4(0.55f, 1f, 0.62f, 1f)); set("Gain", 0f); set("Core", 0f) } else null
    private var back: Entity? = null
    val root = Entity()
    private val ball = Entity()
    private val upper = Entity()
    private val lower = Entity()
    private val wet: Params? = Shaders.params("Eye") { set("Pupil", WIDE) }
    private val shade = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setApplyToneMapping(false); setDepthWrite(false); setCullingMode(MaterialCullingMode.NONE); setOpacity(0f) }
    private val skin = pbr(Color4(1f, 1f, 1f, 1f), 0.46f)
    /** The raw edge of the lids, always wet. */
    private val raw = pbr(Color4(1f, 1f, 1f, 1f), 0.16f)
    /** The wall's own inside, and the cracks round the hole. */
    val plaster = pbr(Color4(1f, 1f, 1f, 1f), 0.95f)
    val cracks = PhysicallyBasedMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColor(Color4(1f, 1f, 1f, 0f)); setRoughness(0.95f); setMetallic(0f); setCullingMode(MaterialCullingMode.NONE) }
    private val lash = pbr(if (whose == Whose.GOAT) Color4(0.30f, 0.23f, 0.15f, 1f) else Color4(0.010f, 0.007f, 0.006f, 1f), 0.85f)
    private val parts = ArrayDeque<() -> Unit>()
    private val rnd = Random(9)

    /** As wide as it goes: a goat's is a bar, and a round hole wider than that would show past it. */
    private val widest = if (whose == Whose.GOAT) 0.078f else WIDE
    private var pupil = widest
    private var yaw = 0f
    private var pitch = 0f
    private var toYaw = 0f
    private var toPitch = 0f
    private var nextLook = 0f
    private var nextBlink = 0f
    private var blink = -1f
    var gentle = false

    init {
        root.addChild(ball); root.addChild(upper); root.addChild(lower)
        val m = wet?.material ?: pbr(Color4(0.8f, 0.75f, 0.7f, 1f), 0.2f)
        // Spread by angle from the middle, as the picture is. The cornea stands out from the ball, so what it mirrors bends there.
        parts += { ball.addChild(dome(m)) }
        shine?.let { s -> parts += { back = meshEntity("eye-shine", s.material) { card(1f, 1f, 0f, 0f, 0f) }.also { ball.addChild(it.place(Vector3(0f, 0f, BALL * (1f + BULGE) + 0.003f), scale = 0.001f)) } } }
        lid(upper, 1f); lid(lower, -1f)
        // What is round the eye is more of the same, going back into the dark.
        parts += { root.addChild(sheetEntity("eye-socket", skin, 12, 49, uvs = { i, j -> Vector2(j, 0.35f + 0.65f * i) }) { i, j ->
            val a = -TAU * j; val r = BALL * (0.94f + 0.95f * i)
            Vector3(cos(a) * r, sin(a) * r, BALL * (0.10f + 0.22f * sin(i * PI.toFloat())) + 0.012f * sin(a * 5f + i * 9f) * i)
        }) }
    }

    /** Makes the next part of it: one a frame, for each takes about 10 ms on the headset. */
    fun grow() { parts.removeFirstOrNull()?.invoke(); dress() }
    /** All of it at once, for what is made while a lesson loads. */
    fun whole() { while (parts.isNotEmpty()) grow(); dress() }

    /** The age at which it finds the player; null: a couple of seconds after it wakes. Until then it looks about. */
    var finds: Float? = null

    private fun pbr(c: Color4, rough: Float) = PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply { setBaseColor(c); setRoughness(rough); setMetallic(0f); setCullingMode(MaterialCullingMode.NONE) }

    /** The front of the ball, with shared normals: flat faces would break up what it mirrors. uv goes by angle from the middle. */
    private fun dome(m: Material): Entity = sheetEntity("breach-eye", m, 44, 73, uvs = { i, j -> val r = 0.49f * i; val a = -TAU * j; Vector2(0.5f + r * cos(a), 0.5f + r * sin(a)) }) { i, j ->
        val t = (SIDE * i).coerceAtLeast(0.002f); val a = -TAU * j
        val k = (t / LIMBUS).coerceAtMost(1f); val r = BALL * (1f + BULGE * (1f - k * k) * (1f - k * k))
        Vector3(sin(t) * cos(a) * r, sin(t) * sin(a) * r, cos(t) * r)
    }

    /** Where a lid's shell is, [a] across from one corner (-PI/2) to the other, [e] up from the middle line, [r] from the centre. */
    private fun shell(a: Float, e: Float, r: Float) = Vector3(sin(a) * r, cos(a) * sin(e) * r, cos(a) * cos(e) * r)

    /** One lid at rest along the middle line: its thick wet edge, its skin up and over the ball, its lashes, and the shade under it. */
    private fun lid(on: Entity, s: Float) {
        val half = (PI / 2).toFloat()
        // Fewer folds near the edge, more where it gathers under the brow.
        fun folds(a: Float, e: Float) = 0.010f * exp(-((e - 0.50f - 0.05f * sin(a * 2f)) / 0.05f).let { it * it }) * -1f + 0.004f * sin(e * 46f + 2f * sin(a * 3f)) * smooth((e - 0.10f) / 0.4f)
        fun at(i: Float, j: Float): Vector3 {
            val a = (j * 2f - 1f) * half * 0.985f * s
            // From the inner edge, round its thickness, and away over the ball. The edge is not quite even.
            val e: Float; val r: Float; val w = 0.006f * sin(a * 9f + s) + 0.004f * sin(a * 23f)
            if (i < EDGE) { val t = i / EDGE * half; e = 0.060f * (1f - cos(t)) + w; r = BALL * (1.006f + 0.072f * sin(t)) }
            else { val t = (i - EDGE) / (1f - EDGE); e = 0.060f + w * (1f - t) + 1.75f * t; r = BALL * (1.078f + 0.05f * smooth(t * 2f)) + BALL * folds(a, e) }
            return shell(a, e * s, r)
        }
        // The raw edge runs a little way on to the skin, under it.
        parts += { on.addChild(sheetEntity("eye-edge", raw, 12, 61, uvs = { i, j -> Vector2(j, i * EDGE) }) { i, j -> at(i * EDGE, j) }) }
        parts += { on.addChild(sheetEntity("eye-lid", skin, 40, 61, uvs = { i, j -> Vector2(j, EDGE + i * (1f - EDGE)) }) { i, j -> at(EDGE + i * (1f - EDGE), j) }) }
        // The shade it throws on the ball, darkest at the edge.
        // Bent both ways and clear of the cornea, which would otherwise come through it as a pale disc.
        val drop = if (s > 0) 0.55f else 0.20f
        parts += { on.addChild(sheetEntity("eye-shade", shade, 12, 41) { i, j -> shell((j * 2f - 1f) * half * 0.98f, (-drop + (drop + 0.02f) * i) * s, BALL * (1f + BULGE + 0.010f)) }) }
        // Lashes: they stand out from the edge into the room and droop, then curl; uneven, and wet ones cling together.
        parts += { on.addChild(meshEntity("eye-lashes", lash) {
            val r = Random(if (s > 0) 4 else 5); val n = if (s > 0) 44 else 26
            for (c in 0 until n) {
                val mid = ((c + 0.2f + 0.6f * r.nextFloat()) / n * 2f - 1f) * 1.20f
                val tip = mid + (r.nextFloat() - 0.5f) * 0.10f; val reach = (if (s > 0) 0.36f else 0.17f) * (0.65f + 0.45f * r.nextFloat()) * cos(mid * 0.7f)
                val drop = if (s > 0) 0.50f + 0.35f * r.nextFloat() else -0.55f - 0.3f * r.nextFloat()
                for (h in 0 until 2 + r.nextInt(3)) {
                    val a = mid + (r.nextFloat() - 0.5f) * 0.075f; val long = BALL * reach * (0.8f + 0.3f * r.nextFloat()); val w = 0.0020f + 0.0010f * r.nextFloat()
                    val from = shell(a, 0.050f * s, BALL * 1.088f); val out = shell(a, 0f, 1f); val lean = tip * 0.75f
                    fun p(t: Float) = Vector3(from.x + out.x * long * t * 0.6f + (sin(tip) - sin(a)) * BALL * t + sin(lean) * long * 0.5f * t * t, from.y + s * long * (-drop * t + 0.62f * t * t), from.z + long * (0.85f * t - 0.22f * t * t))
                    for (q in 0 until 5) {
                        val p0 = p(q / 5f); val p1 = p((q + 1) / 5f); val w0 = w * (1f - q / 5f * q / 5f); val w1 = w * (1f - (q + 1) / 5f * (q + 1) / 5f) + 0.0001f
                        quad(Vector3(p0.x - w0, p0.y, p0.z), Vector3(p0.x + w0, p0.y, p0.z), Vector3(p1.x + w1, p1.y, p1.z), Vector3(p1.x - w1, p1.y, p1.z))
                    }
                }
            }
        }) }
    }

    /**
     * Where the player is from the ball's centre ([x], [y], [z] in the wall's frame), [age] seconds after the hole opened.
     */
    fun update(dt: Float, age: Float, x: Float, y: Float, z: Float) {
        val slow = if (gentle) 1.6f else 1f
        val wake = AWAKE * slow
        val sees = finds ?: (wake + 2.1f * slow)
        val found = age > sees
        // The lids part a crack, wait, and go wide.
        val crack = smooth((age - wake) / (0.7f * slow)) * 0.30f
        val wide = smooth((age - wake - 1.0f * slow) / (0.35f * slow))
        val stare = if (found && !gentle) smooth((age - sees - 0.1f) / 0.15f) else 0f
        // Wide at the sight of the player; then the lid comes down to the pupil, and it is looking out from under it.
        val glare = if (found) smooth((age - sees - 1.0f * slow) / 1.6f) else 0f
        var lift = (crack + (1f - crack) * wide) * (if (gentle) 0.72f else 0.74f + 0.22f * stare - 0.30f * glare)
        if (age > nextBlink && found) { blink = 0f; nextBlink = age + 3.5f + 5f * rnd.nextFloat(); if (rnd.nextFloat() < 0.2f) nextBlink = age + 0.45f }
        if (!found) nextBlink = age + 3.2f
        if (blink >= 0f) { blink += dt; val k = if (blink < 0.09f) blink / 0.09f else 1f - (blink - 0.12f).coerceAtLeast(0f) / 0.20f; lift *= 1f - smooth(k); if (blink > 0.34f) blink = -1f }
        // It looks here and there in jumps; then at the player, with the small restless jumps of an eye held still.
        val py = atan2(x, z); val pp = atan2(y, hypot(x, z))
        if (age > nextLook) {
            if (found) { toYaw = (rnd.nextFloat() - 0.5f) * 0.030f; toPitch = (rnd.nextFloat() - 0.5f) * 0.022f; nextLook = age + 0.25f + 1.1f * rnd.nextFloat() }
            else { toYaw = (rnd.nextFloat() - 0.5f) * 1.1f; toPitch = (rnd.nextFloat() - 0.6f) * 0.5f; nextLook = age + 0.28f + 0.3f * rnd.nextFloat() }
        }
        val k = (dt * if (gentle) 9f else 38f).coerceAtMost(1f)
        yaw += ((if (found) py else 0f) + toYaw - yaw) * k; pitch += ((if (found) pp else 0f) + toPitch - pitch) * k
        ball.move(Vector3(0f, 0f, 0f), yawQuat(yaw) * Quat(X_AXIS, -pitch))
        // The light shuts the pupil down; when it has the player it goes to a point, then swells slowly.
        val want = if (!found) widest * (1f - 0.27f * wide) else { val h = age - sees; SMALL + (widest * 0.80f - SMALL) * smooth((h - 2.2f) / 6f) + 0.006f * sin(age * 1.9f) }
        pupil += (want - pupil) * (dt * if (want < pupil) 7f else 2f).coerceAtMost(1f)
        wet?.set("Pupil", pupil, 0.0008f)
        shine?.let { s ->
            // It is there only when it looks this way, and is fullest once it has found the player.
            val k = lift.coerceIn(0f, 1f) * (if (found) 1f else 0.35f)
            s.set("Gain", (if (gentle) 0.45f else 0.85f) * k * (0.94f + 0.06f * sin(age * 7f)), 0.004f)
            back?.move(Vector3(0f, 0f, BALL * (1f + BULGE) + 0.003f), null, (2.5f * BALL * pupil).coerceAtLeast(0.001f))
        }
        // The upper lid rides with the gaze. Shut, they meet a little below the middle; they tremble while it sleeps.
        val rest = 0.010f * sin(age * 2.1f) * (1f - wide) + 0.006f * sin(age * 23f) * (1f - smooth((age - wake) / 0.3f)) * smooth((age - wake + 0.7f) / 0.3f)
        upper.move(Vector3(0f, 0f, 0f), Quat(X_AXIS, -(-0.16f + 0.86f * lift + (pitch * 0.5f).coerceIn(-0.18f, 0.14f) * lift + rest)))
        lower.move(Vector3(0f, 0f, 0f), Quat(X_AXIS, 0.16f + 0.40f * lift - (pitch * 0.25f).coerceIn(-0.10f, 0.10f) * lift))
    }
    private var dressed = false
    private fun dress() {
        if (dressed || skins[whose.ball] == null || skins[whose.lid] == null) return
        dressed = true
        wet?.let { w -> skins[whose.ball]?.let { t -> runCatching { w.material.setParameter("Tex", t) }.onFailure { Log.w(Kit.TAG, "eye: no picture ($it)") } } }
        skins[whose.lid]?.let { skin.setBaseColorTexture(it); raw.setBaseColorTexture(it) }
        skins["shade"]?.let { shade.setBaseColorTexture(it); shade.setOpacity(1f) }
        skins["wall"]?.let { plaster.setBaseColorTexture(it) }
        skins["crack"]?.let { cracks.setBaseColorTexture(it); cracks.setBaseColor(Color4(1f, 1f, 1f, 1f)) }
    }

    companion object {
        const val BALL = 0.42f
        private const val BULGE = 0.055f
        /** Where the coloured part ends, in radians from the middle of the ball. */
        private const val LIMBUS = 0.52f
        /** How much of a lid's picture is its raw edge. */
        private const val EDGE = 0.16f
        private const val WIDE = 0.185f
        private const val SMALL = 0.062f
        /** How long it sleeps after the hole opens. */
        private const val AWAKE = 1.7f
        private val skins = HashMap<String, TextureResource>()
        /** The picture reaches this many radians from the middle (tools/art/eye.py and the Eye graph have it too). */
        private const val SIDE = 1.65f

        /** Reads the pictures and the graph, off the main thread. */
        suspend fun load(whose: Whose = Whose.HERS) {
            if (whose.ball in skins) return
            Shaders.warm("Eye")
            val got = withContext(Dispatchers.IO) { listOf(whose.ball to whose.ball, whose.lid to whose.lid, "shade" to "breach/shade.png", "wall" to "breach/broken.jpg", "crack" to "breach/cracks.png").mapNotNull { (n, f) ->
                runCatching { n to TextureResource.load(f, LoadType.FROM_ASSETS).also { it.toGlobal() } }.onFailure { Log.w(Kit.TAG, "eye: no $f ($it)") }.getOrNull() } }
            for ((n, t) in got) skins[n] = t
        }
    }
}
