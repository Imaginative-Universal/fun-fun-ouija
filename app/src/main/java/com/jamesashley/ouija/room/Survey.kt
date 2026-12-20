package com.jamesashley.ouija.room

import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.dist
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin

/**
 * Something looks the room over before the game begins: a ring of light full of signs goes out from the player across
 * the floor, the walls and the tables; then the table it has chosen is drawn round in the same light, and stays so until
 * the board is on it.
 */
class Survey(private val ctx: SceneContext, private val table: BoardSet, private val around: Around) {
    private val wave: Params? = Shaders.params("Scan") { set("Gain", 0f) }
    private val line: Params? = Shaders.params("Edge") { set("Gain", 0f) }
    private var room: Entity? = null
    private var rim: Entity? = null
    private var length = 0f
    private var age = -1f
    private var settled = false
    private var flare = 0f
    private var fade = 1f
    /** The room is still being looked over. */
    val running get() = age in 0f..LONG

    fun begin() {
        clear()
        age = 0f; settled = false; fade = 1f
        val c = Vector3(ctx.eye.x, ctx.floor + 0.35f, ctx.eye.z)
        wave?.let { w -> room = meshEntity("survey", w.material) {
            // The floor, in squares, and what the room scan knows of the walls and the tops of things.
            val y = ctx.floor + 0.01f - c.y; val s = 1f
            for (i in -4 until 4) for (j in -4 until 4) face(Vector3(i * s, y, j * s + s), Vector3(s, 0f, 0f), Vector3(0f, 0f, -s), i * s, -j * s)
            for (p in ctx.walls.spans(ctx.root)) {
                val o = Vector3(p.base.x, ctx.floor + p.base.y, p.base.z) + p.normal * 0.015f - c
                face(o - p.along * (p.width / 2), p.along * p.width, Vector3(0f, p.height, 0f), 0f, 0f, p.width, p.height)
            }
            for (t in ctx.walls.tops(ctx.root)) for (i in 1 until t.outline.size - 1) {
                fun v(n: Int) = Vector3(t.outline[n].x - c.x, t.y + 0.008f - c.y, t.outline[n].z - c.z)
                fun uv(q: Vector3) = Vector2(q.x, -q.z)
                val a = v(0); val b = v(i); val d = v(i + 1)
                quadUv(a, b, d, a, uv(a), uv(b), uv(d), uv(a))
            }
        }.place(c).also { ctx.root.addChild(it) } }
        around.play("scan", c, 0.8f)
    }

    private fun com.jamesashley.ouija.kit.scene.MeshBuilder.face(o: Vector3, a: Vector3, b: Vector3, u: Float, v: Float, w: Float = 1f, h: Float = 1f) =
        quadUv(o, o + a, o + a + b, o + b, Vector2(u, v), Vector2(u + w, v), Vector2(u + w, v + h), Vector2(u, v + h))

    private fun outline() {
        val m = line ?: return
        val o = table.outline
        if (o.size < 3) return
        length = 0f
        rim = meshEntity("survey-rim", m.material) {
            for (i in o.indices) {
                val a = o[i] + Vector3(0f, 0.004f, 0f); val b = o[(i + 1) % o.size] + Vector3(0f, 0.004f, 0f)
                strip(a, b, 0.085f, UP, length)
                length += dist(a, b)
            }
        }.also { ctx.root.addChild(it) }
    }

    /** The light leaps up once: that one. */
    fun flare() { flare = 1f }

    fun clear() { age = -1f; room?.removeFromParent(); room = null; rim?.removeFromParent(); rim = null; wave?.set("Gain", 0f); line?.set("Gain", 0f) }

    fun update(dt: Float) {
        if (age < 0f) return
        age += dt
        wave?.set("Radius", 0.2f + 1.75f * age)
        wave?.set("Gain", 0.95f * smooth(age / 0.4f) * (1f - smooth((age - 2.9f) / 0.9f)))
        if (age > 4f && room != null) { room?.removeFromParent(); room = null }
        if (!settled && age > 1.3f) { settled = true; table.settle(); outline(); flare = 0.6f }
        if (!settled) return
        // It stays until the board is down on it, or a while, if this lesson has none.
        if (table.shown || age > 24f) fade = (fade - dt / 2.5f).coerceAtLeast(0f)
        flare = (flare - dt / 1.4f).coerceAtLeast(0f)
        line?.set("Drawn", length * 1.02f * smooth((age - 1.4f) / 2.2f) + 0.02f)
        line?.set("Gain", fade * (0.85f + 0.12f * sin(age * 2.2f) + 0.9f * flare))
        if (fade <= 0f) clear()
    }

    private companion object { const val LONG = 4.4f }
}
