package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.PI
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * The dog in the middle of Kokkuri's own name: a head, and behind it nothing but smoke and what he has felt since.
 * His head is a picture (tools/art/ghosts.py). The same smoke, in other colours, is what stands up behind Koko when it
 * is her turn: [tails] instead of a body.
 */
class Inugami(private val ctx: SceneContext) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val body = Puffs(PUFFS + TAILS * FUR, c, half, "dog-body")
    private val rags = Ribbons(maxOf(RAGS * (LONG - 1), TAILS * (2 * (LONG - 1) + TIP)), c, half, "dog-rags")
    private val head = Entity().also { ctx.root.addChild(it.place(PARKED)) }
    private var skin: UnlitMaterial? = null
    private val eyes = List(2) { Shaders.params("Soft") { set("Color", Color4(1f, 0.35f, 0.05f, 1f)); set("Gain", 0f) } }
    private var loading = false
    private val trail = Array(TRAIL) { PARKED }
    private var kept = 0f
    /** His wounds: cracks in his head with fire in them. */
    private val cuts = Ribbons(CUTS * (CUT - 1) * 2 + CUTS * 5, c, half, "dog-cuts")
    private val cut = FloatArray(CUT * 3)
    private val pts = FloatArray(LONG * 3)
    private val end = FloatArray((TIP + 1) * 3)
    private var clock = 0f
    private var blank = true

    init {
        ctx.wear(body.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.12f); set("Gain", 1.3f) }?.material, -34f)
        ctx.wear(rags.mesh, Shaders.params("Flow") { set("Speed", 0.35f); set("Scale", 2.2f); set("Warp", 0.7f); set("Core", 0f); set("Gain", 1.6f) }?.material, -33.5f)
    }

    init { ctx.wear(cuts.mesh, Shaders.params("FlowAdd") { set("Speed", 0.8f); set("Scale", 14f); set("Warp", 0.6f); set("Core", 0.9f); set("Gain", 1.3f) }?.material, -31.2f) }

    /** He is somewhere else now, and his smoke does not trail across the room to it. */
    fun moved(to: Vector3) { trail.fill(to) }

    suspend fun load() {
        if (loading) return
        loading = true
        val t = withContext(Dispatchers.IO) { runCatching { TextureResource.load("inugami/head.png", LoadType.FROM_ASSETS).also { it.toGlobal() } } }.onFailure { Log.w(Kit.TAG, "dog: no head ($it)") }.getOrNull() ?: return
        val m = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColorTexture(t); setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false); setApplyToneMapping(false) }
        skin = m
        head.addChild(meshEntity("dog-head", m) { card(ASPECT, 1f) }.also { it.components.set(SortAsUIElementComponent(-32f)) })
        for ((i, e) in eyes.withIndex()) e?.let { p -> head.addChild(meshEntity("dog-eye", p.material) { card(0.15f, 0.15f, EYES[i].first, EYES[i].second, 0.02f) }.also { it.components.set(SortAsUIElementComponent(-31.5f)) }) }
    }

    fun clear() { head.move(PARKED); kept = 0f; for (i in trail.indices) trail[i] = PARKED; if (!blank) { body.begin(); body.end(); rags.begin(); rags.end(); cuts.begin(); cuts.end(); blank = true } }

    /**
     * One frame of the dog at [at]: [seen] 0..1 how much of him there is, [rage] 0..1 how he gathers himself, [reel] 0..1
     * how far he has been thrown off, [hurt] 0..1 fresh pain, [left] what is left of him in the fight; [stage] 0..2: the smoke
     * he hides in at first is burnt off him, and what comes out of it is larger and angrier; [blaze]: how the cracks burn.
     */
    fun dog(dt: Float, at: Vector3, seen: Float, rage: Float, reel: Float, hurt: Float, left: Float, stage: Int = 0, blaze: Float = 1f) {
        clock += dt
        if (seen < 0.01f) { clear(); return }
        if (trail[0] === PARKED) trail.fill(at)
        kept += dt
        if (kept > 0.05f) { kept = 0f; for (i in TRAIL - 1 downTo 1) trail[i] = trail[i - 1] }
        trail[0] = at
        val v = smooth(seen)
        val big = SIZE * (1f + 0.20f * stage) * (0.75f + 0.25f * v) * (1f + 0.16f * rage)
        val shake = (0.012f * rage + 0.004f * stage) * sin(clock * 31f) + 0.02f * hurt * sin(clock * 47f)
        val p = at + Vector3(shake, 0.5f * shake, 0f)
        head.move(p, ctx.facing(p) * Quat(Z_AXIS, 0.55f * reel * sin(clock * 2.3f) + 0.05f * sin(clock * 0.8f)), big)
        // Hardly to be made out in his own smoke, until he gathers himself.
        val lit = 0.42f + 0.17f * stage + (0.50f - 0.12f * stage) * rage
        skin?.setBaseColor(Color4(lit + 0.5f * hurt, lit, lit, 1f)); skin?.setOpacity(v)
        for (e in eyes) e?.set("Gain", v * (0.35f + 0.30f * stage + 0.75f * rage) * (1f - 0.8f * reel), 0.01f)

        // Away from the player is behind him.
        val back = (p - ctx.eye).let { Vector3(it.x, 0f, it.z) }.normalized(); val side = Vector3(-back.z, 0f, back.x)
        body.begin(); body.eye(ctx.eye); rags.begin(); rags.eye(ctx.eye)
        for (i in 0 until PUFFS) {
            val t = (clock * 0.22f + i * 0.618f) % 1f; val k = (i * 0.381f) % 1f
            val q = trail[(k * (TRAIL - 1)).toInt()] + back * (0.10f + 0.55f * k) + Vector3(0f, -0.06f - 0.35f * k * k + 0.12f * t, 0f) + side * ((0.30f - 0.10f * k) * sin(i * 2.4f) * (0.5f + t))
            val g = 0.006f + 0.016f * ((i * 0.27f) % 1f)
            body.color(g + 0.25f * hurt, g, g * 1.25f, 0.92f * v * (0.45f + 0.55f * left) * (1f - 0.22f * stage) * smooth(t * 5f) * (1f - smooth((t - 0.5f) / 0.5f)))
            body.puff(q.x, q.y, q.z, big * (0.75f + 0.55f * t), i * 0.17f, 0.5f * t, clock * 0.3f + i)
        }
        for (i in 0 until RAGS) {
            val a = TAU * i / RAGS + 0.4f * sin(clock * 0.5f + i); val long = (0.45f + 0.25f * ((i * 0.618f) % 1f)) * (0.6f + 0.4f * left) * (1f + 0.5f * rage)
            // From behind the edge of the head, so that they never lie over his face.
            val from = p + back * 0.14f + side * (0.36f * big * cos(a)) + Vector3(0f, 0.36f * big * sin(a), 0f)
            val to = from + back * (long * (1f - 0.4f * rage)) + side * (long * 0.9f * cos(a)) + Vector3(0f, long * (0.75f * sin(a) + 0.1f), 0f)
            Ribbons.tendril(pts, LONG, from, to, Vector3(0f, 0.06f * sin(clock + i), 0f), 0.05f, 0.9f, clock * 1.7f + i * 1.9f)
            rags.color(0.004f + 0.2f * hurt + 0.014f * stage, 0.004f + 0.001f * stage, 0.006f, 0.95f * v)
            rags.ribbon(pts, LONG, 0.13f * big / SIZE, i * 0.19f, taper = Ribbons.TAIL, eaten = { x -> 0.08f + 0.7f * x * x })
        }
        wounds(p, big, 0.55f * reel * sin(clock * 2.3f) + 0.05f * sin(clock * 0.8f), v * blaze, (CUTS * (1f - left)))
        body.end(); rags.end(); blank = false
    }

    /** [many] cracks in the head at [p], [big] tall and tipped by [tip], the last of them still opening; flames stand in them. */
    private fun wounds(p: Vector3, big: Float, tip: Float, k: Float, many: Float) {
        cuts.begin(); cuts.eye(ctx.eye)
        val f = (ctx.eye - p).normalized(); val r = Vector3(f.z, 0f, -f.x).normalized(); val u = Vector3(f.y * r.z - f.z * r.y, f.z * r.x - f.x * r.z, f.x * r.y - f.y * r.x)
        val cs = cos(tip); val sn = sin(tip)
        for (i in 0 until CUTS) {
            val open = smooth(many - i); if (open <= 0.01f) continue
            val (x0, y0, turn) = SCARS[i]
            for (j in 0 until CUT) {
                val t = j / (CUT - 1f) - 0.5f; val z = 0.030f * (if (j % 2 == 0) 1f else -1f) * sin(j * 2.3f + i * 1.7f); val l = 0.30f * t * open
                val x = x0 + l * cos(turn) - z * sin(turn); val y = y0 + l * sin(turn) + z * cos(turn)
                val q = p + r * ((x * cs - y * sn) * big) + u * ((x * sn + y * cs) * big) + f * (0.035f * big)
                cut[j * 3] = q.x; cut[j * 3 + 1] = q.y; cut[j * 3 + 2] = q.z
            }
            val b = k * open * (0.80f + 0.20f * sin(clock * 5f + i * 2f))
            cuts.color(0.95f, 0.08f, 0.01f, b.coerceAtMost(1f)); cuts.ribbon(cut, CUT, 0.105f * big, i * 0.23f, u0 = clock * 0.06f)
            cuts.color(1f, 0.52f, 0.14f, b.coerceAtMost(1f)); cuts.ribbon(cut, CUT, 0.040f * big, i * 0.23f + 0.4f, u0 = -clock * 0.05f)
            // A lick of fire out of the middle of it.
            val m = (CUT / 2) * 3; val a = Vector3(cut[m], cut[m + 1], cut[m + 2]); val tall = big * (0.16f + 0.10f * sin(clock * 6.3f + i * 2.1f)) * open
            Ribbons.tendril(cut, 6, a, a + Vector3(0f, tall, 0f) + r * (0.25f * tall * sin(clock * 3f + i)), Vector3(0f, 0f, 0f), 0.05f * tall, 0.8f, -clock * 6f + i)
            cuts.color(1f, 0.26f, 0.04f, 0.8f * b.coerceAtMost(1f)); cuts.ribbon(cut, 6, 0.09f * big, i * 0.31f, u0 = -clock * 0.4f, taper = Ribbons.TAIL, eaten = { q -> 0.8f * q })
        }
        cuts.end()
    }

    /** One frame of what stands up behind Koko at [at], [tall] metres high: nine tails, and one less for every ninth of [left] gone. */
    fun tails(dt: Float, at: Vector3, tall: Float, seen: Float, rage: Float, hurt: Float, left: Float) {
        clock += dt
        if (seen < 0.01f) { clear(); return }
        val v = smooth(seen); val back = (at - ctx.eye).let { Vector3(it.x, 0f, it.z) }.normalized(); val side = Vector3(-back.z, 0f, back.x)
        body.begin(); body.eye(ctx.eye); rags.begin(); rags.eye(ctx.eye)
        val root = at + back * 0.07f + Vector3(0f, 0.25f * tall, 0f)
        for (i in 0 until TAILS) {
            val there = smooth(left * TAILS - i + 0.5f); if (there < 0.02f) continue
            // The middle one is the last to go.
            val n = (i + 1) / 2 * (if (i % 2 == 0) 1 else -1); val a = n * 0.30f + 0.10f * sin(clock * 0.7f + i * 1.7f)
            val long = tall * (1.15f + 0.22f * rage - 0.05f * kotlin.math.abs(n)) * there * v
            val to = root + side * (long * sin(a)) + Vector3(0f, long * cos(a), 0f) - back * (0.25f * rage)
            Ribbons.tendril(pts, LONG, root, to, side * (0.14f * sin(clock * 0.9f + i)) + back * 0.12f, 0.05f, 0.7f, clock * 1.4f + i * 2.1f)
            // Fur, as those of the thing behind her: soft all along, dark, lit along one side, and pale at the end.
            for (k in 0 until FUR) {
                val j = ((k + 1f) / (FUR + 1f) * (LONG - 1)).toInt(); val w = tall * (0.15f + 0.10f * sin(PI.toFloat() * (k + 1f) / (FUR + 1f)))
                body.color(0.016f + 0.20f * hurt, 0.010f, 0.011f, 0.85f * v * there)
                body.puff(pts[j * 3] + back.x * 0.02f, pts[j * 3 + 1], pts[j * 3 + 2] + back.z * 0.02f, w, i * 0.17f + k * 0.3f, 0.12f, i + k * 1.3f)
            }
            rags.color(0.022f + 0.30f * hurt + 0.05f * rage, 0.013f, 0.013f, 0.96f * v * there)
            rags.ribbon(pts, LONG, 0.22f * tall, i * 0.23f, taper = TAIL, eaten = { x -> 0.04f + 0.10f * x })
            for (k in 0 until TIP + 1) for (q in 0..2) end[k * 3 + q] = pts[(LONG - 1 - TIP + k) * 3 + q] - (if (q == 0) back.x else if (q == 2) back.z else 0f) * 0.006f
            rags.color(0.30f + 0.3f * hurt, 0.25f, 0.19f, 0.95f * v * there)
            rags.ribbon(end, TIP + 1, 0.17f * tall, i * 0.31f, taper = BRUSH, eaten = { x -> 0.45f * (1f - x) * (1f - x) })
            for (k in 0 until LONG) { pts[k * 3] -= side.x * 0.018f + back.x * 0.004f; pts[k * 3 + 1] += 0.008f; pts[k * 3 + 2] -= side.z * 0.018f + back.z * 0.004f }
            rags.color(0.13f + 0.35f * hurt + 0.16f * rage, 0.035f, 0.022f, 0.55f * v * there)
            rags.ribbon(pts, LONG, 0.07f * tall, i * 0.41f, taper = TAIL, eaten = { x -> 0.25f + 0.3f * x })
        }
        for (i in 0 until PUFFS / 2) {
            val t = (clock * 0.2f + i * 0.618f) % 1f; val q = root + side * (0.35f * tall * sin(i * 2.4f)) + Vector3(0f, tall * (0.9f * t - 0.2f), 0f) + back * 0.05f
            body.color(0.020f + 0.25f * hurt, 0.008f, 0.010f, 0.8f * v * (0.3f + 0.7f * left) * smooth(t * 5f) * (1f - t))
            body.puff(q.x, q.y, q.z, tall * (0.5f + 0.5f * t), i * 0.17f, 0.6f * t, clock * 0.3f + i)
        }
        body.end(); rags.end(); blank = false
    }

    private companion object {
        const val PUFFS = 22
        const val RAGS = 9
        const val TAILS = 9
        /** Soft pieces to each tail, and how many lengths of it its pale end is. */
        const val FUR = 4
        const val TIP = 5
        val BRUSH = Ribbons.Along { k -> (0.75f + 0.35f * smooth(k / 0.4f)) * kotlin.math.sqrt((1f - k).coerceAtLeast(0f)) }
        const val LONG = 16
        const val TRAIL = 14
        const val CUTS = 9
        const val CUT = 7
        /** Where each crack lies on the picture of his head, from its middle in heights of it, and which way it runs; clear of his eyes. */
        val SCARS = listOf(Triple(0.02f, 0.21f, 1.2f), Triple(-0.25f, -0.02f, 1.9f), Triple(0.26f, -0.06f, 1.1f), Triple(-0.13f, 0.27f, 2.2f), Triple(0.15f, 0.27f, 0.7f),
            Triple(-0.12f, -0.17f, 2.5f), Triple(0.13f, -0.19f, 0.5f), Triple(-0.36f, 0.27f, 1.3f), Triple(0.37f, 0.27f, 1.9f))
        /** The height of his head, in metres, and the shape of its picture. */
        const val SIZE = 0.52f
        const val ASPECT = 0.926f
        /** His eyes, from the middle of the picture, in heights of it. */
        val EYES = listOf(-0.133f to 0.081f, 0.157f to 0.085f)
        /** A fox's tail: narrow, then full, then a point. */
        val TAIL = Ribbons.Along { k -> (0.25f + 1.1f * smooth(k / 0.6f)) * kotlin.math.sqrt((1f - k).coerceAtLeast(0f)) }
    }
}
