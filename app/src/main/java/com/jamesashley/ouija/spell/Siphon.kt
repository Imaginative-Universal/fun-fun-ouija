package com.jamesashley.ouija.spell

import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * What she is owed, drawn out of the player's hands: pale threads that redden as they reach her (Arcana Lab's Siphon).
 * And [undo], the same thing the other way about: what has run down runs back up.
 */
class Siphon(private val ctx: SceneContext) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val veil = Ribbons(THREADS * 2 * SEG, c, half, "siphon-veil")
    private val core = Ribbons(THREADS * 2 * SEG, c, half, "siphon-core")
    private val fume = Puffs(14, c, half, "siphon-fume")
    private val drops = Motes(DROPS, c, half, "undo-drops")
    private val line = FloatArray(SEG * 3)
    private val rnd = Random(4)
    private class Drop(val x: Float, val z: Float, val wait: Float, val size: Float)
    private val rising = List(DROPS) { val a = rnd.nextFloat() * 6.28f; val r = 0.55f + 1.5f * rnd.nextFloat(); Drop(sin(a) * r, cos(a) * r, rnd.nextFloat() * 5f, 0.012f + 0.016f * rnd.nextFloat()) }
    private var left = 0f
    private var clock = 0f
    private var back = -1f
    private var blank = true
    val busy get() = left > 0.4f

    init {
        fun dyn(m: MeshResource, mat: Material?, sort: Float) { if (mat != null) ctx.root.addChild(ModelEntity(m, mat).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(sort)) }) }
        dyn(fume.mesh, Shaders.params("Puff") { set("Drift", 0.12f) }?.material, -8f)
        // Light added to the dark of the basement, where the bill is always collected.
        dyn(veil.mesh, Shaders.params("FlowAdd") { set("Speed", 1.4f); set("Scale", 3.5f); set("Warp", 1.0f); set("Core", 0.15f); set("Ink", 0.4f) }?.material, -7f)
        dyn(core.mesh, Shaders.params("FlowAdd") { set("Speed", 2.2f); set("Scale", 5f); set("Warp", 0.7f); set("Core", 0.35f) }?.material, -6f)
        dyn(drops.mesh, Shaders.params("Mote") { set("Core", 0f) }?.material, -5f)
    }

    fun begin() { left = LONG }
    fun undo() { back = 0f }
    fun clear() { left = 0f; back = -1f }

    private fun hand(k: Int): Vector3 = ctx.jointPos[k * Joint.N + Joint.PALM] ?: run {
        // Hands that are not seen lie in the lap.
        val s = if (k == 0) -0.17f else 0.17f
        Vector3(ctx.eye.x + cos(ctx.yaw) * s - sin(ctx.yaw) * 0.32f, ctx.eye.y - 0.48f, ctx.eye.z - sin(ctx.yaw) * s - cos(ctx.yaw) * 0.32f)
    }

    /** One frame. [to]: where it all goes, or null if she is not there; [right]: where the right hand's go, if elsewhere. */
    fun update(dt: Float, to: Vector3?, right: Vector3? = to) {
        if (left <= 0f && back < 0f && blank) return
        clock += dt
        veil.begin(); core.begin(); fume.begin(); drops.begin()
        for (d in listOf(veil, core)) d.eye(ctx.eye)
        fume.eye(ctx.eye)
        if (left > 0f) { left = (left - dt).coerceAtLeast(0f); if (to != null && left > 0f) drain(to, right ?: to) }
        if (back >= 0f) { back += dt; rise(); if (back > 9f) back = -1f }
        veil.end(); core.end(); fume.end(); drops.end()
        blank = left <= 0f && back < 0f
    }

    private fun drain(to: Vector3, right: Vector3) {
        val age = LONG - left
        // It reaches her first, then runs, and lets go at the hand's end last.
        val reach = smooth(age / 0.7f); val go = smooth((age - 2.3f) / 1.1f)
        for (h in 0..1) {
            val a = hand(h)
            val end = lerp(a, if (h == 0) to else right, reach)
            for (i in 0 until THREADS) {
                val s = i * 0.37f + h * 0.19f
                val bow = Vector3(0.16f * sin(clock * 0.7f + i * 2f) * (if (h == 0) -1f else 1f), 0.10f + 0.10f * sin(clock * 0.9f + i * 1.3f), 0f)
                Ribbons.tendril(line, SEG, a, end, bow, 0.035f + 0.02f * i, 1.2f + 0.4f * i, clock * 1.6f + i * 2.1f)
                val eaten = Ribbons.Along { k -> (go * 2.1f - k).coerceIn(0f, 1f) }
                veil.color(0.70f, 0.015f, 0.02f, 0.55f)
                veil.ribbon(line, SEG, 0.075f, s, strength = { k -> 0.35f + 0.65f * k }, eaten = eaten)
                core.color(1f, 0.42f, 0.22f, 0.6f)
                core.ribbon(line, SEG, 0.020f, s + 0.5f, strength = { k -> 1f - 0.8f * k }, eaten = eaten)
            }
        }
        val heat = reach * (1f - go)
        for (i in 0 until 10) { val f = (clock * 0.5f + i / 10f) % 1f; fume.color(0.14f, 0.01f, 0.015f, 0.5f * heat * (1f - f)); fume.puff(to.x + 0.1f * sin(i * 2.4f), to.y + 0.25f * f, to.z + 0.05f, 0.20f + 0.25f * f, i * 0.23f, f, i + clock * 0.3f) }
    }

    /** Drops gather off the floor and fall upward. */
    private fun rise() {
        val fade = 1f - smooth((back - 7.2f) / 1.6f)
        for (d in rising) {
            val t = back - d.wait
            if (t < 0f) continue
            val y = 0.02f + 0.05f * t + 1.5f * t * t
            if (y > 2.35f) continue
            drops.color(0.20f, 0.002f, 0.006f, 0.95f * fade * smooth(t / 0.3f))
            val v = (0.05f + 3f * t) * 0.016f
            for (k in 0 until 2) drops.mote(ctx.eye.x + d.x, ctx.floor + y - v * k, ctx.eye.z + d.z, d.size * (1f - 0.3f * k), ctx.eye.x, ctx.eye.y, ctx.eye.z)
        }
    }

    private companion object {
        const val THREADS = 4
        const val SEG = 28
        const val DROPS = 340
        const val LONG = 3.6f
    }
}
