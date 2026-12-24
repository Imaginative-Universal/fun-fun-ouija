package com.jamesashley.ouija.unseen

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** The black of the Shade, for what is drawn at the player's feet: smoke for bodies, cloth for legs and arms. */
private fun dark(ctx: SceneContext, m: MeshResource, mat: Material?, sort: Float) {
    if (mat != null) ctx.root.addChild(ModelEntity(m, mat).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(sort)) })
}
private fun smoke() = Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.1f); set("Gain", 1.3f) }?.material
private fun cloth() = Shaders.params("Flow") { set("Speed", 0.3f); set("Scale", 3f); set("Warp", 0.5f); set("Core", 0f); set("Gain", 1.7f) }?.material

/**
 * Things that scurry over the floor round the chair, out at the side where the player is not looking: small and black,
 * running in darts and stopping. Look down at them and they all scatter, out and away, and are gone. [angle]: degrees
 * from the line of sight to a point of the root's frame.
 */
class Skitter(private val ctx: SceneContext, private val around: Around, private val angle: (Vector3) -> Float) {
    private class Thing(var x: Float, var z: Float, var heading: Float) { var run = 0f; var rest = 0f; var step = 0f; var gone = 0f }
    private val c = Vector3(0f, 0.5f, 0f); private val half = Vector3(8f, 3f, 8f)
    private val bodies = Puffs(MOST * 3, c, half, "skitter-body")
    private val legs = Ribbons(MOST * 6 * 2, c, half, "skitter-legs")
    private val things = ArrayList<Thing>()
    private val rnd = Random(System.nanoTime())
    private val pts = FloatArray(9)
    private var age = -1f
    private var fleeing = false
    private val linger = com.jamesashley.ouija.core.Linger()
    private var blank = true
    var gentle = false
    val busy get() = age >= 0f

    init { dark(ctx, bodies.mesh, smoke(), -34f); dark(ctx, legs.mesh, cloth(), -33f) }

    /** They come out at [heading] (radians, as the player's yaw has it) off to the side, round the feet. */
    fun bring(heading: Float) {
        things.clear(); fleeing = false; linger.clear(); age = 0f
        val n = if (gentle) 3 else 4 + rnd.nextInt(MOST - 3)
        val fx = ctx.eye.x; val fz = ctx.eye.z
        repeat(n) {
            val h = heading + (rnd.nextFloat() - 0.5f) * 0.9f; val d = 0.45f + 0.6f * rnd.nextFloat()
            things += Thing(fx - sin(h) * d, fz - cos(h) * d, rnd.nextFloat() * 2f * PI.toFloat()).also { t -> t.rest = rnd.nextFloat() * 0.8f }
        }
        around.haunt("skitter")
        Log.i(Kit.TAG, "unseen: $n skitter %.0f deg".format(heading * 180f / PI.toFloat()))
    }

    fun clear() { age = -1f; things.clear() }

    fun update(dt: Float) {
        if (age < 0f) { if (!blank) draw(); blank = true; return }
        blank = false
        age += dt
        val ex = ctx.eye.x; val ez = ctx.eye.z
        // Looked at, every one of them goes at once. Left alone long enough, they go anyway.
        if (!fleeing && (linger.goes(dt, things.any { angle(Vector3(it.x, ctx.floor + 0.03f, it.z)) < SEEN }, ctx.slow) || age > STAY)) {
            fleeing = true
            for (t in things) { t.heading = atan2(-(t.x - ex), -(t.z - ez)) + PI.toFloat() + (rnd.nextFloat() - 0.5f) * 0.6f; t.run = 9f; t.rest = 0f }
            around.haunt("skitter")
            Log.i(Kit.TAG, "unseen: skitter scatters after %.1f s".format(age))
        }
        for (t in things) {
            if (fleeing) {
                // Away from the feet, fast, and out of being.
                val v = 2.4f
                t.heading = atan2(-(t.x - ex), -(t.z - ez)) + PI.toFloat()
                t.x -= sin(t.heading) * v * dt; t.z -= cos(t.heading) * v * dt
                t.gone += dt / 0.7f; t.step += dt * 30f
                continue
            }
            if (t.run > 0f) {
                t.run -= dt
                val v = 0.75f
                t.x -= sin(t.heading) * v * dt; t.z -= cos(t.heading) * v * dt; t.step += dt * 26f
                if (t.run <= 0f) t.rest = 0.25f + rnd.nextFloat() * 1.1f
            } else {
                t.rest -= dt
                if (t.rest <= 0f) {
                    // A new dart: round the chair, not into the middle of the room nor under the player.
                    val d = hypot(t.x - ex, t.z - ez); val toward = atan2(-(ex - t.x), -(ez - t.z))
                    t.heading = when { d > 1.15f -> toward; d < 0.35f -> toward + PI.toFloat(); else -> t.heading + (rnd.nextFloat() - 0.5f) * 2.4f }
                    t.run = 0.15f + rnd.nextFloat() * 0.35f
                }
            }
        }
        if (fleeing && things.all { it.gone >= 1f }) { age = -1f; things.clear() }
        draw()
    }

    private fun draw() {
        bodies.eye(ctx.eye); bodies.begin(); legs.eye(ctx.eye); legs.begin()
        val y = ctx.floor
        for ((i, t) in things.withIndex()) {
            val on = (1f - t.gone).coerceIn(0f, 1f) * smooth(age / 0.4f); if (on <= 0f) continue
            val fx = -sin(t.heading); val fz = -cos(t.heading); val rx = -fz; val rz = fx
            // A low smear under it, the body, and a head that goes first.
            bodies.color(0.02f, 0.02f, 0.025f, 0.45f * on); bodies.puff(t.x, y + 0.01f, t.z, 0.16f, i * 0.37f, 0.1f, 0f)
            bodies.color(0.004f, 0.004f, 0.006f, 0.95f * on); bodies.puff(t.x, y + 0.035f, t.z, 0.085f, i * 0.37f + 0.1f, 0.05f, t.heading)
            bodies.puff(t.x + fx * 0.05f, y + 0.03f, t.z + fz * 0.05f, 0.05f, i * 0.37f + 0.2f, 0.05f, t.heading)
            legs.color(0.003f, 0.003f, 0.005f, 0.9f * on)
            for (k in 0 until 6) {
                val side = if (k % 2 == 0) 1f else -1f; val along = (k / 2 - 1) * 0.022f
                val swing = sin(t.step + k * 1.7f) * 0.018f
                val bx = t.x + fx * along; val bz = t.z + fz * along
                pts[0] = bx; pts[1] = y + 0.035f; pts[2] = bz
                pts[3] = bx + rx * side * 0.035f + fx * swing; pts[4] = y + 0.05f; pts[5] = bz + rz * side * 0.035f + fz * swing
                pts[6] = bx + rx * side * 0.06f + fx * (swing * 1.6f + along); pts[7] = y + 0.003f; pts[8] = bz + rz * side * 0.06f + fz * (swing * 1.6f + along)
                legs.ribbon(pts, 3, 0.007f, i * 0.1f + k * 0.01f)
            }
        }
        bodies.end(); legs.end()
    }

    private companion object {
        const val MOST = 8
        /** Degrees from the line of sight within which one of them is seen. */
        const val SEEN = 30f
        /** Seconds they stay if nobody looks. */
        const val STAY = 16f
    }
}

/**
 * Black arms that come up out of the floor beside and behind the chair and reach for the player, slowly, curling, while
 * nobody looks. Looked at, they are snatched back down into the floor. [angle] as for [Skitter].
 */
class Reach(private val ctx: SceneContext, private val around: Around, private val angle: (Vector3) -> Float) {
    private class Arm(val x: Float, val z: Float, val seed: Float) { var out = 0f }
    private val c = Vector3(0f, 0.6f, 0f); private val half = Vector3(8f, 3f, 8f)
    private val pools = Puffs(MOST * 2, c, half, "reach-pool")
    private val arms = Ribbons(MOST * (SEGS - 1), c, half, "reach-arms")
    private val list = ArrayList<Arm>()
    private val rnd = Random(System.nanoTime())
    private val pts = FloatArray(SEGS * 3)
    private var age = -1f
    private var back = false
    private val linger = com.jamesashley.ouija.core.Linger()
    private var clock = 0f
    private var blank = true
    var gentle = false
    val busy get() = age >= 0f

    init { dark(ctx, pools.mesh, smoke(), -32f); dark(ctx, arms.mesh, cloth(), -31f) }

    /** They come up at [heading] (radians, as the player's yaw has it) beside or behind the chair. */
    fun bring(heading: Float) {
        list.clear(); back = false; linger.clear(); age = 0f
        val n = if (gentle) 2 else 3 + rnd.nextInt(MOST - 2)
        repeat(n) {
            val h = heading + (rnd.nextFloat() - 0.5f) * 0.8f; val d = 0.45f + 0.35f * rnd.nextFloat()
            list += Arm(ctx.eye.x - sin(h) * d, ctx.eye.z - cos(h) * d, rnd.nextFloat())
        }
        around.haunt("slither", 0.35f)
        Log.i(Kit.TAG, "unseen: $n reach %.0f deg".format(heading * 180f / PI.toFloat()))
    }

    fun clear() { age = -1f; list.clear() }

    /** The tip of an arm [out] of the way grown, curled toward the player's knees. */
    private fun shape(a: Arm, out: Float) {
        val kx = ctx.eye.x; val kz = ctx.eye.z; val ky = ctx.floor + 0.45f
        val tall = (0.55f + 0.35f * a.seed) * out
        for (j in 0 until SEGS) {
            val t = j / (SEGS - 1f)
            // Up out of the floor, then bending over toward the knees, and the end curling on itself.
            val lean = smooth((t - 0.25f) / 0.75f) * 0.75f * out
            val sway = sin(clock * (1.3f + a.seed) + t * 4f + a.seed * 9f) * 0.05f * t
            val curl = sin(t * 3.5f + clock * 2f + a.seed * 5f) * 0.06f * t * t
            val x = a.x + (kx - a.x) * lean + sway + curl; val z = a.z + (kz - a.z) * lean - sway
            val y = ctx.floor + tall * t + (ky - ctx.floor - tall * t) * lean * 0.6f
            pts[j * 3] = x; pts[j * 3 + 1] = y; pts[j * 3 + 2] = z
        }
    }

    fun update(dt: Float) {
        if (age < 0f) { if (!blank) draw(); blank = true; return }
        blank = false
        age += dt; clock += dt
        if (!back) {
            val seen = list.any { a -> shape(a, a.out); angle(Vector3(pts[(SEGS / 2) * 3], pts[(SEGS / 2) * 3 + 1], pts[(SEGS / 2) * 3 + 2])) < SEEN || angle(Vector3(a.x, ctx.floor, a.z)) < SEEN }
            if (linger.goes(dt, seen, ctx.slow) || age > STAY) {
                back = true
                around.haunt("slither", if (gentle) 0.35f else 0.7f)
                Log.i(Kit.TAG, "unseen: reach pulled back after %.1f s%s".format(age, if (seen) ", looked at" else ""))
            }
        }
        for (a in list) a.out = if (back) (a.out - dt / 0.3f).coerceAtLeast(0f) else (a.out + dt / (4f + 2f * a.seed)).coerceAtMost(1f)
        if (back && list.all { it.out <= 0f }) { age = -1f; list.clear() }
        draw()
    }

    private fun draw() {
        pools.eye(ctx.eye); pools.begin(); arms.eye(ctx.eye); arms.begin()
        for ((i, a) in list.withIndex()) {
            val on = smooth(age / 0.6f)
            pools.color(0.003f, 0.003f, 0.005f, 0.85f * on * (0.4f + 0.6f * smooth(a.out * 3f)))
            pools.puff(a.x, ctx.floor + 0.015f, a.z, 0.30f, a.seed, 0.1f, clock * 0.2f)
            if (a.out <= 0.01f) continue
            shape(a, a.out)
            arms.color(0.003f, 0.003f, 0.005f, 0.95f * on)
            arms.ribbon(pts, SEGS, 0.13f, a.seed + i, u0 = clock * 0.05f, taper = TAPER)
        }
        pools.end(); arms.end()
    }

    private companion object {
        const val MOST = 5
        const val SEGS = 14
        const val SEEN = 32f
        const val STAY = 18f
        /** Thick at the floor, to a point. */
        val TAPER = Ribbons.Along { k -> (1f - k) * (0.6f + 0.4f * smooth(k * 4f)) + 0.04f }
    }
}
