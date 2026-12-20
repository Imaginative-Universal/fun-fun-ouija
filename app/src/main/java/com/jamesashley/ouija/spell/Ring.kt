package com.jamesashley.ouija.spell

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Circle
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynQuads
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * The ring of salt the player pours on the floor round their own chair: it falls from whichever hand is held out, and lies
 * where that hand points. The rule of when it is closed is core's [Circle].
 */
class Ring(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private val box = Vector3(3f, 2.5f, 3f)
    private val bed = DynQuads(Circle.N, Vector3(0f, 0.5f, 0f), box, "ring-bed")
    private val grains = Motes(Circle.N * PER + 260, Vector3(0f, 0.5f, 0f), box, "ring-grains")
    private val root = Entity().place(Vector3(0f, 0f, 0f)).also { ctx.root.addChild(it) }
    private val circle = Circle()
    private var centre = Vector3(0f, 0f, 0f)
    private var on = false
    private var pouring = false
    private var hiss = 0f
    private var clock = 0f
    private var poke = 0f
    /** The real table top, which hides the far part of the ring as it should. */
    private var top: Entity? = null
    /** 0..1: how red the ring has gone. */
    var stain = 0f

    private class Fall(var x: Float, var y: Float, var z: Float, var vx: Float, var vy: Float, var vz: Float)
    private val falling = ArrayList<Fall>()
    private val rnd = Random(8)

    init {
        root.addChild(ModelEntity(bed.mesh, glow(Color4(1f, 1f, 1f, 1f), 0.85f)).place(Vector3(0f, 0f, 0f)))
        root.addChild(ModelEntity(grains.mesh, glow(Color4(1f, 1f, 1f, 1f), 1f)).place(Vector3(0f, 0f, 0f)))
    }

    /** Begins a new ring round where the player is now. */
    fun begin() {
        circle.clear(); on = true; pouring = true; stain = 0f; poke = 0f
        stand()
        Log.i(Kit.TAG, "ring: round (%.2f, %.2f)".format(centre.x, centre.z))
    }

    /** The ring as it was left, whole, for when she speaks of it again. */
    fun recall() { if (!on) stand(); circle.close(); on = true; pouring = false }

    private fun stand() {
        centre = Vector3(ctx.eye.x, ctx.floor + 0.006f, ctx.eye.z)
        top?.removeFromParent(); top = null
        if (table.real && table.outline.size >= 3) Shaders.load("Hide")?.let { m ->
            top = meshEntity("table-hide", m) { val o = table.outline; for (i in 1 until o.size - 1) { val y = table.at.y - 0.012f; quad(Vector3(o[0].x, y, o[0].z), Vector3(o[i].x, y, o[i].z), Vector3(o[i + 1].x, y, o[i + 1].z), Vector3(o[0].x, y, o[0].z)) } }.also { ctx.root.addChild(it) }
        }
    }

    /** True once it is closed. */
    fun poured(): Boolean { if (circle.closed) { pouring = false; return true }; return false }
    /** A hand is out over the floor. */
    var working = false
        private set
    fun poke() { poke = 9f }

    fun clear() { on = false; pouring = false; falling.clear(); circle.clear(); top?.removeFromParent(); top = null; stain = 0f }

    private fun at(a: Float, r: Float = R) = Vector3(centre.x - sin(a) * r, centre.y, centre.z - cos(a) * r)

    private var fake = 0f
    /** Pours for a run with no player: a hand carried slowly round. */
    fun autoplay(dt: Float) {
        fake += dt * 0.95f
        val p = at(fake, 0.48f)
        table.fakeHandAt(table.local(Vector3(p.x, ctx.eye.y - 0.45f, p.z)))
    }

    fun update(dt: Float) {
        clock += dt
        working = false
        if (pouring) {
            if (poke > 0f) { poke -= dt; circle.pour((9f - poke) * 1.0f, dt, 1f); working = true }
            for (k in 0..1) {
                val h = ctx.jointPos[k * Joint.N + Joint.PALM] ?: continue
                val dx = h.x - centre.x; val dz = h.z - centre.z
                // A hand held out from the body and below the shoulders.
                if (hypot(dx, dz) < 0.22f || h.y > ctx.eye.y - 0.18f) continue
                val a = atan2(-dx, -dz)
                working = true
                circle.pour(a, dt)
                val to = at(a)
                repeat(3) {
                    if (falling.size >= 250) return@repeat
                    // Thrown just so far that it comes down on the ring.
                    val t = kotlin.math.sqrt(2f * (h.y - centre.y).coerceAtLeast(0.1f) / 9.8f)
                    falling += Fall(h.x + jit(0.02f), h.y - 0.03f, h.z + jit(0.02f), (to.x - h.x) / t + jit(0.16f), 0f, (to.z - h.z) / t + jit(0.16f))
                }
            }
            circle.settle(dt)
            hiss -= dt
            if (working && hiss <= 0f) { hiss = 5.6f; around.play("salt", at(circle.last), 0.7f) }
        }
        val it = falling.iterator()
        while (it.hasNext()) { val f = it.next(); f.vy -= 9.8f * dt; f.x += f.vx * dt; f.y += f.vy * dt; f.z += f.vz * dt; if (f.y < centre.y) it.remove() }
        paint()
    }

    private fun jit(s: Float) = (rnd.nextFloat() - 0.5f) * s

    private var drawn = false
    private fun paint() {
        if (!on && !drawn) return
        drawn = on
        bed.begin(); grains.begin()
        if (on) {
            val q = Random(21); val e = ctx.eye
            val cr = 1f - 0.15f * stain; val cg = 1f - 0.97f * stain
            for (i in 0 until Circle.N) {
                val k = circle[i]
                val a0 = TAU * i / Circle.N; val a1 = TAU * (i + 1) / Circle.N
                val w = (0.011f + 0.007f * q.nextFloat()) * k
                if (k > 0.02f) {
                    bed.color(0.80f * cr, 0.79f * cg, 0.76f * cg, 1f)
                    bed.quad(at(a0, R - w), at(a1, R - w), at(a1, R + w), at(a0, R + w))
                } else if (pouring) {
                    // Where it has still to lie: a faint pale line on the floor.
                    val b = 0.30f + 0.12f * sin(clock * 2.4f + i * 0.35f)
                    bed.color(0.35f * b, 0.95f * b, 0.75f * b, b)
                    bed.quad(at(a0, R - 0.004f), at(a1, R - 0.004f), at(a1, R + 0.004f), at(a0, R + 0.004f))
                }
                for (n in 0 until PER) {
                    val u = q.nextFloat(); val g = (q.nextFloat() + q.nextFloat() + q.nextFloat()) / 1.5f - 1f; val s = 0.80f + 0.20f * q.nextFloat(); val h = q.nextFloat(); val need = q.nextFloat()
                    if (k <= need) continue
                    val p = at(a0 + (a1 - a0) * u, R + g * 0.042f)
                    grains.color(s * cr, s * cg, s * cg, 1f)
                    grains.mote(p.x, p.y + 0.002f + (1f - kotlin.math.abs(g)) * h * 0.009f, p.z, 0.0045f, e.x, e.y, e.z)
                }
            }
            grains.color(0.95f, 0.94f, 0.92f, 1f)
            for (f in falling) grains.mote(f.x, f.y, f.z, 0.0035f, e.x, e.y, e.z)
        }
        bed.end(); grains.end()
    }

    private companion object {
        /** Metres from the player to the ring. */
        const val R = 0.95f
        const val PER = 12
    }
}
