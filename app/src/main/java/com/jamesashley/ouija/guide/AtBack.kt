package com.jamesashley.ouija.guide

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Nape
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.BakeMesh
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What was wearing the paper girl, in the first playthrough: never where the player is looking, always at their back. She
 * is a voice, a breath on the neck, and the ends of her fingers round the chair at the very edge of sight, which are gone
 * when the eyes go to them. Then, once ([strike]): the dark, and her face in front, for about a second.
 *
 * Testers were most afraid of what they did not get to see, and least of the statue that used to stand there through the
 * whole bill. So the face is short, near, and only once. In the gentle setting it neither lunges nor screams.
 *
 * [angle]: degrees of a point from the line of sight. [heading]: the way the chair faces.
 */
class AtBack(private val ctx: SceneContext, private val around: Around, private val angle: (Vector3) -> Float, private val heading: () -> Float) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val fingers = Ribbons(FINGERS * (SEGS - 1), c, Vector3(4f, 3f, 4f), "back-fingers")
    private val pts = FloatArray(SEGS * 3)
    private val dome = Dimmer(ctx.root, 1.2f, Color4(0f, 0f, 0f, 1f), DARK)
    private val face = Entity().place(PARKED).also { ctx.root.addChild(it) }
    private var skin: UnlitMaterial? = null

    var gentle = false
    var here = false
        private set
    /** How many times she has drawn closer. */
    private var grip = 0
    private var clock = 0f
    private var breath = 0f
    private var wet = 1
    private var back = 0f
    private var moved = 9f
    /** Which shoulder her hand is at, how far it has come round, and how long it stays away. */
    private var side = 1f
    private var out = 0f
    private var shy = 3f
    private var fled = false
    private val linger = com.jamesashley.ouija.core.Linger()
    private var seat = Vector3(0f, 0f, 0f)

    /** How dark it is, 0..1: the room's own light goes down with it. */
    var dark = 0f
        private set
    private var darkGoal = 0f
    /** Seconds into the strike; negative: there is none. */
    private var hit = -1f
    private var cue = 0
    private var from = Vector3(0f, 0f, 0f)
    private var turned = 0f
    /** Where the face is. */
    private var mask = Vector3(0f, 1.2f, 0f)
    private var blank = true

    val darkening get() = darkGoal > 0f && dark < 1f
    val striking get() = hit >= 0f

    init {
        dome.follow(PARKED)
        Shaders.params("Flow") { set("Speed", 0.05f); set("Scale", 5f); set("Warp", 0.12f); set("Core", 0f); set("Gain", 1.9f) }?.material?.let { m ->
            ctx.root.addChild(ModelEntity(fingers.mesh, m).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-9f)) })
        }
    }

    /** Fetches the face (tools/art/maw.py): a picture over a grid of points in metres, facing +z. */
    suspend fun load() {
        if (skin != null) return
        runCatching {
            val t0 = System.nanoTime()
            val m = UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.NONE); setBaseColor(Color4(0f, 0f, 0f, 1f)) }
            val (b, tex) = withContext(Dispatchers.IO) { grid() to TextureResource.load("props/maw.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } }
            m.setBaseColorTexture(tex)
            face.addChild(ModelEntity(b.build("maw")!!, m).place(Vector3(0f, 0f, 0f)))
            skin = m
            Log.i(Kit.TAG, "at back: the face, ${b.verts} points, in ${(System.nanoTime() - t0) / 1_000_000} ms")
        }.onFailure { Log.w(Kit.TAG, "at back: no face", it) }
    }

    private fun grid(): BakeMesh {
        val bb = ByteBuffer.wrap(ctx.context.assets.open("props/maw.relief").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
        val nx = bb.getInt(); val ny = bb.getInt()
        val f = FloatArray((nx + 1) * (ny + 1) * 3); bb.asFloatBuffer().get(f)
        val b = BakeMesh(); b.clear()
        val p = FloatArray(12); val uv = FloatArray(8)
        for (j in 0 until ny) for (i in 0 until nx) {
            for (k in 0 until 4) {
                val ii = i + if (k == 1 || k == 2) 1 else 0; val jj = j + if (k < 2) 1 else 0
                val o = (jj * (nx + 1) + ii) * 3
                for (t in 0 until 3) p[k * 3 + t] = f[o + t]
                uv[k * 2] = ii.toFloat() / nx; uv[k * 2 + 1] = 1f - jj.toFloat() / ny
            }
            b.quadUv(p, uv)
        }
        return b
    }

    fun begin() {
        if (here) return
        here = true; grip = 0; clock = 0f; breath = 2.5f; back = ctx.yaw; moved = 9f; out = 0f; shy = 6f; seat = ctx.eye
        around.play("nails", behind(0.45f), if (gentle) 0.4f else 0.9f)
        Log.i(Kit.TAG, "at back: she is behind the chair")
    }

    /** She has taken something, or been refused: her hand comes further round, and her breath nearer. */
    fun closer() { if (here) { grip++; shy = minOf(shy, 0.8f); breath = minOf(breath, 1.2f) } }

    /** All light goes. */
    fun darken() { darkGoal = 1f; shy = 99f }
    /** She is in front. */
    fun strike() { hit = 0f; cue = 0 }
    /** The light comes back, and she is not anywhere. */
    fun leave() { here = false; darkGoal = 0f; hit = -1f; hide() }
    fun clear() { leave(); dark = 0f; dome.level = 0f; dome.entity.place(PARKED); out = 0f }

    /** [d] metres behind the head, [aside] metres to its right. */
    private fun behind(d: Float, aside: Float = 0f, up: Float = -0.05f): Vector3 {
        val s = sin(ctx.yaw); val k = cos(ctx.yaw)
        return Vector3(ctx.eye.x + s * d + k * aside, ctx.eye.y + up, ctx.eye.z + k * d - s * aside)
    }

    /** Where her voice comes from: just behind the head, now at one ear and now at the other. */
    val voice get() = behind(0.32f, 0.16f * sin(clock * 0.5f))
    /** Where what she is owed is drawn to, from the hand on [side]: past the shoulder, out of sight. */
    fun mouth(side: Float) = behind(0.45f, 0.38f * side, -0.12f)

    private fun turn(d: Float) = d - TAU * floor(d / TAU + 0.5f)

    fun update(dt: Float, talking: Boolean) {
        dark = (dark + (darkGoal - dark).coerceIn(-dt / 2.5f, dt / 1.6f)).coerceIn(0f, 1f)
        if (dark > 0f || dome.level > 0f) { dome.level = smooth(dark); dome.follow(if (dark > 0f) ctx.eye else PARKED) }
        if (hit >= 0f) strike(dt)
        if (here) {
            clock += dt; moved += dt
            // Turned round to find her, they hear her go round behind them again.
            if (kotlin.math.abs(turn(ctx.yaw - back)) > 1.1f && moved > 2.5f) {
                val was = Vector3(ctx.eye.x + sin(back) * 0.6f, ctx.floor + 0.05f, ctx.eye.z + cos(back) * 0.6f)
                back = ctx.yaw; moved = 0f
                around.play("slither", was, if (gentle) 0.4f else 0.9f, behind(0.6f).let { Vector3(it.x, ctx.floor + 0.05f, it.z) })
                Log.i(Kit.TAG, "at back: looked for, and round behind again")
            }
            breath -= dt
            if (breath <= 0f && !talking && hit < 0f) {
                breath = Nape.breath(grip)
                if (wet++ % 2 == 1) around.play("drool1", behind(0.3f, -0.12f * side), if (gentle) 0.35f else 0.8f)
                // By turns at one place, and going from one ear to the other.
                val v = Nape.loud(grip) * if (gentle) 0.5f else 1f
                if (wet % 2 == 1) around.pass("nape", v, side, Nape.metres(grip)) else around.play("nape", behind(Nape.metres(grip), 0.10f * side), v)
            }
        }
        if (here || !blank) hand(dt)
    }

    /** The ends of her fingers, come round the side of the chair. */
    private fun hand(dt: Float) {
        seat = Vector3(seat.x + (ctx.eye.x - seat.x) * (dt * 2f).coerceAtMost(1f), seat.y + (ctx.eye.y - seat.y) * (dt * 2f).coerceAtMost(1f), seat.z + (ctx.eye.z - seat.z) * (dt * 2f).coerceAtMost(1f))
        val h = heading()
        shy -= dt
        val on = here && shy <= 0f && !fled && dark < 0.3f
        out = (out + if (on) dt / 5f else -dt / 0.14f).coerceIn(0f, 1f)
        if (fled && out <= 0f) { fled = false; side = -side; shy = 5f - 0.6f * grip.coerceAtMost(5) }
        fingers.eye(ctx.eye); fingers.begin()
        var seen = false
        if (out > 0f) for (i in 0 until FINGERS) {
            val tip = finger(i, h)
            if (angle(tip) < Nape.SEEN) seen = true
            fingers.color(0.105f, 0.095f, 0.09f, 0.96f * smooth(out * 4f))
            fingers.ribbon(pts, SEGS, 0.021f, 0.3f * i, taper = BONE)
        }
        fingers.end()
        blank = out <= 0f
        if (!seen) linger.clear()
        if (!fled && linger.goes(dt, seen, ctx.slow)) { fled = true; linger.clear(); around.play("nails", behind(0.4f, -0.2f * side), if (gentle) 0.3f else 0.7f); Log.i(Kit.TAG, "at back: the hand on the ${if (side > 0f) "right" else "left"} is gone, %.0f%% round".format(out * 100)) }
    }

    /** Lays finger [i] in [pts], over the edge of the chair's back and bent at each joint, and gives its tip. */
    private fun finger(i: Int, h: Float): Vector3 {
        val fx = -sin(h); val fz = -cos(h); val rx = cos(h); val rz = -sin(h)
        val reach = Nape.reach(grip) * smooth(out) * (1f - 0.10f * kotlin.math.abs(i - 1.3f))
        val tap = 0.012f * sin(clock * 1.7f + i * 0.9f).coerceAtLeast(0f)
        for (j in 0 until SEGS) {
            val t = j / (SEGS - 1f)
            // From behind the shoulder forward, up over a knuckle and down to the point.
            val f = -0.16f + (reach + 0.16f) * t
            val s = side * (0.30f + 0.045f * i * 0.35f + 0.05f * sin(t * PI.toFloat()))
            val y = -0.24f + 0.030f * i + 0.055f * sin(t * PI.toFloat() * 0.9f + 0.3f) - 0.05f * t * t + tap * t
            pts[j * 3] = seat.x + fx * f + rx * s; pts[j * 3 + 1] = seat.y + y; pts[j * 3 + 2] = seat.z + fz * f + rz * s
        }
        val o = (SEGS - 1) * 3
        return Vector3(pts[o], pts[o + 1], pts[o + 2])
    }

    private fun strike(dt: Float) {
        hit += dt
        fun at(n: Int, s: Float, act: () -> Unit) { if (cue == n && hit >= s) { cue++; act() } }
        // The last thing heard is behind them, so that it is not where they are braced for it.
        at(0, 0.4f) { around.pass("nape", if (gentle) 0.5f else 1f, 1f, 0.2f) }
        // Something goes round them, nearer and louder, and stops; for a moment there is nothing at all.
        at(1, Nape.LUNGE - Nape.HUSH - 1.8f) { around.rise(if (gentle) 0.25f else 0.9f) }
        at(2, Nape.DIM) { around.play("jaw", ahead(1.5f), if (gentle) 0.3f else 0.9f) }
        at(3, Nape.LUNGE - Nape.HUSH) { around.quiet() }
        // It screams as it comes, from where it is; and all the rest lands when it does.
        at(4, Nape.LUNGE) { if (!gentle) around.follow("scream", 1f) { mask }; Log.i(Kit.TAG, "at back: seen${if (gentle) ", gently" else ""}") }
        at(5, Nape.LUNGE + Nape.RUSH * 0.85f) { if (!gentle) around.shock() }
        at(6, Nape.GONE) { if (!gentle) around.whirl() }
        val dim = smooth((hit - Nape.DIM) / 1.4f)
        val go = if (gentle) 0f else Nape.rush(hit - Nape.LUNGE)
        if (hit < Nape.DIM || hit >= Nape.GONE) hide()
        else {
            // It is before them wherever they look, until it moves; then it comes from there.
            if (hit < Nape.LUNGE || from.y == 0f) { from = ctx.eye; val to = ctx.yaw; turned = if (hit - dt < Nape.DIM) to else turned + turn(to - turned) * (dt * 5f).coerceAtMost(1f) }
            else from = ctx.eye
            val d = Nape.away(gentle, go)
            val held = (hit - Nape.LUNGE - Nape.RUSH).coerceAtLeast(0f)
            // The head shakes too fast for a neck; it is a movement, not a flicker: its light is steady.
            val shake = if (gentle) 0f else 0.055f * go * go * sin((hit - Nape.LUNGE) * 62f)
            val x = from.x - sin(turned) * d + cos(turned) * shake * 0.25f; val z = from.z - cos(turned) * d - sin(turned) * shake * 0.25f
            val lit = if (gentle) 0.30f * dim * (1f - smooth((hit - Nape.GONE + 1.0f) / 1.0f)) else dim * Nape.lit(go)
            skin?.setBaseColor(Color4(lit, lit, lit, 1f))
            mask = Vector3(x, from.y, z)
            face.move(Vector3(x, from.y - 0.02f + 0.03f * go, z), 1f + 0.22f * go + 0.10f * held, atan2(ctx.eye.x - x, ctx.eye.z - z) + shake)
        }
        if (hit > Nape.OVER) hit = -1f
    }

    private fun ahead(d: Float) = Vector3(ctx.eye.x - sin(ctx.yaw) * d, ctx.eye.y, ctx.eye.z - cos(ctx.yaw) * d)
    private fun hide() { skin?.setBaseColor(Color4(0f, 0f, 0f, 1f)); face.move(PARKED, 1f, 0f) }
    /** The jaw goes on dropping: it is drawn out downward by [tall]. */
    private fun Entity.move(p: Vector3, tall: Float, yaw: Float) {
        components[TransformComponent::class.java]?.apply { setPosition(p); quaternion = yawQuat(yaw); setScaleVector(Vector3(1f, tall, 1f)) }
    }

    private companion object {
        const val FINGERS = 4
        const val SEGS = 12
        const val TAU = 6.2831855f
        /** Metres to the dark: nearer than the basement's walls, further than anything the player must still reach (Quit). */
        const val DARK = 1.9f
        /** Thin at the knuckles, and to a point. */
        val BONE = Ribbons.Along { k -> (0.72f + 0.28f * kotlin.math.abs(cos(k * 8f))) * if (k > 0.8f) (1f - k) / 0.2f + 0.05f else 1f }
    }
}
