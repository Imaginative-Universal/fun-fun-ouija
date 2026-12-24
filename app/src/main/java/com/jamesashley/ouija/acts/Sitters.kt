package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.dot3
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Those who sit to the left and the right of the player at the seance (tools/models/sitters.py). Each lays a hand on the
 * table beside the player's own, little finger to little finger, and has an arm; where the arm ends there is nobody. They
 * creep nearer while the player looks ahead, and are still while looked at, which Koko forbids.
 */
class Sitters(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private inner class Sitter(val side: Float) {
        val root = Entity().place(PARKED).also { table.root.addChild(it) }
        val skin: Params? = Shaders.params("Herself") { set("Gain", 0f); set("Move", 0f) }
        var x = 0.31f * side
        var z = 0.08f
        /** Where the player's own hand on this side was last seen on the table. */
        var hand = Vector3(0.16f * side, 0f, 0.06f)
        fun at(p: Vector3) = table.world(Vector3(x + p.x * side, p.y, z + p.z))
    }
    private val both = listOf(Sitter(-1f), Sitter(1f))
    private var ready = false
    private var loading = false
    private var here = false
    private var out = 0f
    private var clock = 0f
    private var gap = FAR
    /** 0..1: they are being looked at. */
    var watched = 0f
        private set
    private var stare = 0f
    private var away = 9f
    private var quiet = 9f
    private var told = false
    /** Till the next breath, whose it is, and the seconds of it gone by (below 0: none). */
    private var rest = 4f
    private var whose = 0
    private var breath = -1f
    /** Where the player's head was as it began, in the table's frame: it hangs in the room, and does not go with them. */
    private var lips = Vector3(0f, 0f, 0f)
    /** Their hands are on the table. */
    val seated get() = here || out > 0f

    suspend fun load() {
        if (ready || loading) return
        loading = true
        runCatching {
            val model = withContext(Dispatchers.IO) { Entity.load(uriString = "asset://props/sitters.glb") }
            val t = withContext(Dispatchers.IO) { TextureResource.load("props/sitters.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } }
            for (s in both) s.skin?.material?.setParameter("Tex", t)
            fun walk(e: Entity, name: String) {
                val n = e.getName().takeIf { it == "left" || it == "right" } ?: name
                e.components[ModelComponent::class.java]?.let { m ->
                    val s = both[if (n == "left") 0 else 1]
                    s.skin?.let { s.root.addChild(ModelEntity(m.mesh.also { it.toGlobal() }, it.material).place(Vector3(0f, 0f, 0f))) }
                }
                e.getChildren().forEach { walk(it, n) }
            }
            walk(model, "")
            ready = true
            Log.i(Kit.TAG, "seance: two more to sit down")
        }.onFailure { Log.w(Kit.TAG, "seance: nobody to sit beside", it) }
        loading = false
    }

    /** They reach in from either side; [now]: they are there already. */
    fun come(now: Boolean = false) {
        if (here) return
        here = true; rest = 5f; breath = -1f; gap = FAR; stare = 0f; away = 9f; quiet = 9f; told = false
        for (s in both) { s.x = (abs(s.hand.x) + gap).coerceIn(NEAREST, WIDEST) * s.side; s.z = s.hand.z }
        if (now) out = 1f
    }

    /** They draw back; [now]: they are simply not there. */
    fun leave(now: Boolean = false) { here = false; if (now) { out = 0f; watched = 0f; breath = -1f; for (s in both) s.root.move(PARKED) } }

    /** One frame. True at the moment she must tell the player not to look. */
    fun update(dt: Float): Boolean {
        // What was breathed out thins away also when they who breathed are gone: left as it was, it hung before the eyes for good.
        if (breath >= 0f) { breath += dt; if (breath > LASTS[whose] + 2.5f) { breath = -1f; Log.i(Kit.TAG, "seance: the breath is gone") } }
        if (!ready || !here && out <= 0f) { watched = 0f; return false }
        if (here && !told) { told = true; for ((i, s) in both.withIndex()) around.play("sleeve${1 + i}", s.at(ELBOW), 1f, s.at(HAND)); Log.i(Kit.TAG, "seance: a hand on either side") }
        clock += dt; quiet += dt; breathing(dt)
        out = (out + if (here) dt / 3.2f else -dt / 1.1f).coerceIn(0f, 1f)
        val seen = here && out > 0.5f && both.any { s -> off(s.at(HAND)) < 9f || off(s.at(ELBOW)) < 17f || off(s.at(SHOULDER)) < 22f }
        watched = ease(watched, if (seen) 1f else 0f, dt, 0.25f)
        stare = if (seen) stare + dt else 0f
        if (!seen) away += dt
        val tell = stare > 0.25f && away > 1f && quiet > 7f
        if (stare > 0.25f) away = 0f
        if (!seen) gap = (gap - dt * 0.0022f).coerceAtLeast(CLOSE)
        for ((k, s) in both.withIndex()) {
            ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) }?.let { if (it.y in -0.05f..0.14f && it.x * s.side > 0.02f && abs(it.x) < 0.40f && it.z in -0.30f..0.40f) s.hand = it }
            // Slow, as if it were not they who moved; and not at all under the eyes.
            val most = dt * 0.07f * (1f - watched)
            s.x += ((abs(s.hand.x) + gap).coerceIn(NEAREST, WIDEST) * s.side - s.x).coerceIn(-most, most)
            s.z += (s.hand.z.coerceIn(-0.10f, 0.20f) - s.z).coerceIn(-most, most)
            val o = smooth(out); val back = 1f - o
            // A tremor that stops when it is looked at.
            val shake = (0.0009f * sin(clock * 23f + k) + 0.0014f * sin(clock * 3.1f + 2f * k)) * (1f - watched)
            s.root.move(Vector3(s.x + s.side * back * 0.34f + shake, 0.10f * sin(o * PI.toFloat()) * back, s.z + back * 0.42f), yawQuat(s.side * (0.12f * back + 0.012f * sin(clock * 0.7f + k))))
            s.skin?.set("Gain", 0.62f * smooth(out * 1.6f), 0.004f)
        }
        if (out <= 0f) for (s in both) s.root.move(PARKED)
        if (tell) { quiet = 0f; Log.i(Kit.TAG, "seance: they were looked at"); around.breathe(if (off(both[0].at(ELBOW)) < off(both[1].at(ELBOW))) 1f else -1f) }
        return tell
    }

    /** Now and then one of them breathes out, close beside the player's own head. */
    private fun breathing(dt: Float) {
        if (!here || out < 0.9f) return
        rest -= dt
        // Between the breaths, a nail on the wood, by the player's own hand.
        around.presence("sitters", dt, listOf("taps", "nails"), 13f, 0.7f, 8f) { both[1 - whose].at(HAND) }
        if (rest > 0f || breath >= 0f) return
        rest = 6f + 6f * (0.5f + 0.5f * sin(clock * 7.7f)); whose = 1 - whose; breath = 0f; lips = table.local(ctx.eye)
        around.play(if (whose == 0) "beside1" else "beside2", head(both[whose].side, 0f, 0f), if (around.gentle) 0.45f else 1f)
        Log.i(Kit.TAG, "seance: a breath on the ${if (whose == 0) "left" else "right"}")
    }
    /** Beside where the player's head was ([lips]) on [side], [on] metres further toward the table and [near] metres nearer to them. */
    private fun head(side: Float, on: Float, near: Float): Vector3 = table.world(Vector3(lips.x + side * (0.40f - near), lips.y - 0.07f, lips.z - 0.02f - on))

    /** It is cold where they are: what they breathe out can be seen, going forward past the player's cheek. */
    fun mist(smoke: Puffs) {
        if (breath < 0f || !ready) return
        val s = both[whose].side; val from = OUTS[whose]; val lasts = LASTS[whose] - from
        for (i in 0 until MIST) {
            val t = breath - from - lasts * 0.75f * i / MIST; if (t <= 0f) continue
            val u = t / 2.2f; if (u >= 1f) continue
            // Fast from the lips, and then it hangs.
            val far = 0.62f * (1f - (1f - u) * (1f - u))
            val p = head(s, far, 0.38f * far)
            smoke.color(0.90f, 0.93f, 0.96f, (if (around.gentle) 0.20f else 0.42f) * smooth(u * 8f) * (1f - u) * (1f - u))
            smoke.puff(p.x, p.y - 0.03f * u + 0.02f * sin(i * 2.1f), p.z, 0.045f + 0.20f * u, 0.21f * i + 0.5f * whose, 0.15f + 0.6f * u, 0.3f * t + i)
        }
    }

    /** Degrees of a point from the line of sight. */
    private fun off(p: Vector3): Float = acos(dot3((p - ctx.eye).normalized(), ctx.look).coerceIn(-1f, 1f)) * 180f / PI.toFloat()

    /** Smoke where a shoulder should be. */
    fun shoulders(smoke: Puffs, t: Float) {
        if (!ready || out <= 0f) return
        for (s in both) for (i in 0 until SMOKE) {
            val p = s.at(Vector3(SHOULDER.x - 0.035f * i + (1f - smooth(out)) * 0.34f, SHOULDER.y - 0.075f * i, SHOULDER.z - 0.04f * i + (1f - smooth(out)) * 0.42f))
            smoke.color(0.006f, 0.006f, 0.008f, 0.92f * smooth(out) * (1f - 0.22f * i))
            smoke.puff(p.x, p.y + 0.01f * sin(t * 0.8f + i), p.z, 0.30f - 0.04f * i, 0.17f * i + 0.4f * s.side, 0.10f, 0.15f * t * s.side + i)
        }
    }

    companion object {
        /** Puffs to an arm. */
        const val SMOKE = 3
        /** Puffs to a breath; and, for the one on the left and the one on the right, when it goes out and how long the sound is. */
        const val MIST = 7
        private val OUTS = floatArrayOf(0.7f, 1.6f)
        private val LASTS = floatArrayOf(2.6f, 4.1f)
        /** Metres from the middle of the player's palm to the middle of theirs, at first and at last. */
        private const val FAR = 0.165f
        private const val CLOSE = 0.128f
        private const val NEAREST = 0.23f
        private const val WIDEST = 0.44f
        /** Parts of an arm, from its palm, for the one on the right. */
        private val HAND = Vector3(0f, 0.03f, 0f)
        private val ELBOW = Vector3(0.17f, 0.12f, 0.30f)
        private val SHOULDER = Vector3(0.31f, 0.42f, 0.53f)
    }
}
