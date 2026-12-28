package com.jamesashley.ouija.guide

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Nape
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.sin

/**
 * What was wearing the paper girl, in the first playthrough: never where the player is looking, always at their back. She
 * is a voice, a breath on the neck, and the ends of her fingers round the chair at the very edge of sight, which are gone
 * when the eyes go to them. She also makes the dark at the end of the bill ([darken]), in which nothing jumps out.
 *
 * Testers were most afraid of what they did not get to see, and least of the statue that used to stand there through the
 * whole bill. There was a face that rushed up and screamed in the dark, too: it was a scare nobody had earned, and is gone.
 *
 * [angle]: degrees of a point from the line of sight. [heading]: the way the chair faces.
 */
class AtBack(private val ctx: SceneContext, private val around: Around, private val angle: (Vector3) -> Float, private val heading: () -> Float) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val fingers = Ribbons(FINGERS * (SEGS - 1), c, Vector3(4f, 3f, 4f), "back-fingers")
    private val pts = FloatArray(SEGS * 3)
    private val dome = Dimmer(ctx.root, 1.2f, Color4(0f, 0f, 0f, 1f), DARK)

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
    private var blank = true

    val darkening get() = darkGoal > 0f && dark < 1f

    init {
        dome.follow(PARKED)
        Shaders.params("Flow") { set("Speed", 0.05f); set("Scale", 5f); set("Warp", 0.12f); set("Core", 0f); set("Gain", 1.9f) }?.material?.let { m ->
            ctx.root.addChild(ModelEntity(fingers.mesh, m).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-9f)) })
        }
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
    /** The light comes back, and she is not anywhere. */
    fun leave() { here = false; darkGoal = 0f }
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
            if (breath <= 0f && !talking) {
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
