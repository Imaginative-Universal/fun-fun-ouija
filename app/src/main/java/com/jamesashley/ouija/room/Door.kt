package com.jamesashley.ouija.room

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.glow
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.spell.Cards
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The barred door in the basement's far wall, and what tries it before it takes the stairs: blows, a long lean that
 * bows the planks into the room with the marks of a head and two hands in them, one last blow, and then nothing.
 * [levels] are the same door, bent further and further (tools/models/door.py). [plain]: the door as it stands.
 */
class Door(private val ctx: SceneContext, private val around: Around, private val levels: List<Entity>, private val plain: Entity, private val at: Vector3, root: Entity, private val world: (Vector3) -> Vector3) {
    private var t = -1f
    private var next = 0
    private var hit = 0f
    private var shown = -1
    private var clock = 0f
    /** Light and shadow over the bent planks: their picture is baked, and seen from straight ahead a bend alone does not show. */
    private val shade = Cards((NX - 1) * (NY - 1), Vector3(0.55f, 1f, -2f), Vector3(0.6f, 1.2f, 0.4f), "door-shade")
    private val deep = FloatArray(NX * NY) { n -> push(gx(n % NX), gy(n / NX)) }
    private val dust = Puffs(SPECKS, Vector3(0f, 1.2f, 0f), Vector3(4f, 3f, 4f), "door-dust")
    private class Speck { var x = 0f; var y = 0f; var z = 0f; var vx = 0f; var vy = 0f; var vz = 0f; var age = 9f; var s = 0.1f }
    private val specks = List(SPECKS) { Speck() }
    private val rnd = Random(5)

    init {
        root.addChild(ModelEntity(shade.mesh, glow(Color4(1f, 1f, 1f, 1f)).apply { setApplyToneMapping(false) }).place(home()).also { it.components.set(SortAsUIElementComponent(-34f)) })
        ctx.root.addChild(ModelEntity(dust.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0f) }?.material ?: glow(Color4(1f, 1f, 1f, 0f))).place(home()).also { it.components.set(SortAsUIElementComponent(-33f)) })
    }

    private fun home() = Vector3(0f, 0f, 0f)
    private fun gx(i: Int) = -0.42f + 0.84f * i / (NX - 1)
    private fun gy(j: Int) = 0.05f + 1.93f * j / (NY - 1)
    var gentle = false
    val busy get() = t >= 0f

    /** Seconds before it starts: whoever it is has to get there. */
    private var hold = 0f
    /** The last blow has fallen, and the silence after it. */
    val quiet get() = t < 0f || t > LAST + HUSH

    fun begin(after: Float = 0f) { hold = after; t = 0f; next = 0; hit = 0f; Log.i(Kit.TAG, "door: it tries the door") }
    fun clear() { t = -1f; bend(0f); for (s in specks) s.age = 9f; draw(0f, 0f) }

    /** Dust out of the lintel and the joints, more for a harder blow. */
    private fun shed(n: Int) = repeat(n) {
        val s = specks.maxByOrNull { it.age } ?: return
        s.x = 0.55f + (rnd.nextFloat() - 0.5f) * 0.95f; s.y = if (it % 3 == 0) 0.3f + 1.6f * rnd.nextFloat() else 2.0f; s.z = -2.08f
        s.vx = (rnd.nextFloat() - 0.5f) * 0.12f; s.vy = -0.05f - 0.25f * rnd.nextFloat(); s.vz = 0.05f + 0.22f * rnd.nextFloat(); s.s = 0.07f + 0.14f * rnd.nextFloat(); s.age = 0f
    }

    private fun draw(k: Float, dt: Float) {
        shade.begin(); dust.begin(); dust.eye(ctx.eye)
        if (k > 0.02f) {
            val d = k * DEEP.last()
            fun corner(v: Int, i: Int, j: Int) {
                val a = (deep[j * NX + minOf(i + 1, NX - 1)] - deep[j * NX + maxOf(i - 1, 0)]) * d / (1.68f / (NX - 1))
                val b = (deep[minOf(j + 1, NY - 1) * NX + i] - deep[maxOf(j - 1, 0) * NX + i]) * d / (3.86f / (NY - 1))
                // Lit from the candles, low on the right.
                val l = (-a * 0.55f + b * 0.40f + 0.73f) / (0.73f * sqrt(a * a + b * b + 1f)) - 1f
                val p = Vector3(0.55f + gx(i), gy(j), FRONT + d * deep[j * NX + i])
                if (l > 0f) shade.at(v, p, 0f, 0f, 0.105f, 0.045f, 0.014f, (l * 1.3f).coerceAtMost(0.6f)) else shade.at(v, p, 0f, 0f, 0f, 0f, 0f, (-l * 1.9f).coerceAtMost(0.93f))
            }
            for (j in 0 until NY - 1) for (i in 0 until NX - 1) {
                val v = shade.open(); if (v < 0) break
                corner(v, i, j); corner(v + 1, i + 1, j); corner(v + 2, i + 1, j + 1); corner(v + 3, i, j + 1)
            }
        }
        for ((i, s) in specks.withIndex()) {
            if (s.age > DUST) continue
            s.age += dt; s.vy -= 0.35f * dt; s.x += s.vx * dt; s.y += s.vy * dt; s.z += s.vz * dt
            val p = world(Vector3(s.x, s.y, s.z)); val u = (s.age / DUST).coerceAtMost(1f)
            dust.color(0.34f, 0.27f, 0.19f, 0.5f * smooth(s.age / 0.15f) * (1f - u)); dust.puff(p.x, p.y, p.z, s.s * (1f + 1.4f * u), i * 0.137f, u * 0.6f, i.toFloat())
        }
        shade.end(); dust.end()
    }

    /** How far the planks are bent, 0..1, at the moment. */
    private fun bent(): Float {
        // It leans on it, breathing, and lets go.
        val lean = if (t in LEAN..LAST) smooth((t - LEAN) / 1.6f) * (0.72f + 0.12f * sin((t - LEAN) * 2.6f)) * smooth((LAST - t) / 0.12f) else 0f
        // A blow is in at once and springs back, with a shiver.
        val blow = if (hit > 0f) (1f - (1f - hit / RING)).let { it * it } * (0.72f + 0.28f * sin(hit / RING * 5f * PI.toFloat())) * if (next >= BLOWS.size) 1f else 0.62f else 0f
        return maxOf(lean, blow).coerceIn(0f, 1f) * if (gentle) 0.5f else 1f
    }

    private fun bend(k: Float) {
        val i = if (k <= 0.02f) 0 else (1 until levels.size).firstOrNull { DEEP[it] >= k * DEEP.last() } ?: levels.lastIndex
        if (i != shown) {
            shown = i
            for ((j, e) in levels.withIndex()) e.move(if (i > 0 && j == i) home() else AWAY)
            plain.move(if (i > 0) AWAY else at)
        }
        // Between one bend and the next: drawn in toward the wall a little.
        if (i > 0) { val s = (k * DEEP.last() / DEEP[i]).coerceIn(0.85f, 1f); val jolt = 0.012f * hit / RING * sin(clock * 70f); levels[i].components[com.pico.spatial.core.ecs.TransformComponent::class.java]?.let { it.setScaleVector(Vector3(1f, 1f, s)); it.setPosition(Vector3(jolt, 0f, WALL * (1f - s))) } }
    }

    fun update(dt: Float) {
        if (t < 0f) return
        if (hold > 0f) { hold -= dt; return }
        val was = t; t += dt; clock += dt; hit = (hit - dt).coerceAtLeast(0f)
        val v = if (gentle) 0.4f else 1f
        // As loud as if it were half as far away.
        fun heard(p: Vector3) = world(p).let { Vector3(ctx.eye.x + (it.x - ctx.eye.x) * NEAR, ctx.eye.y + (it.y - ctx.eye.y) * NEAR, ctx.eye.z + (it.z - ctx.eye.z) * NEAR) }
        while (next < BLOWS.size && t >= BLOWS[next]) {
            hit = RING; next++; shed(if (next == BLOWS.size) 26 else 11)
            around.play("pound", heard(MIDDLE), v)
            Log.i(Kit.TAG, "door: blow $next")
        }
        if (was < LEAN && t >= LEAN) { around.play("bend", heard(MIDDLE), v); around.play("wet", heard(FACE), v * 0.9f); Log.i(Kit.TAG, "door: it leans") }
        if (was < LEAN + 2.3f && t >= LEAN + 2.3f) around.play("tick", heard(FACE), v)
        val k = bent(); bend(k); draw(k, dt)
        if (t > LAST + DUST) { clear(); Log.i(Kit.TAG, "door: it gives up") }
    }

    companion object {
        /** Seconds from the start: slow blows and quick ones while Koko talks over them, then the lean, and the last. */
        private const val LEAN = 6.4f
        private const val NEAR = 0.45f
        private const val LAST = 11.0f
        private const val HUSH = 1.3f
        private val BLOWS = floatArrayOf(0.3f, 1.2f, 2.6f, 3.1f, 5.4f, LAST)
        /** Seconds a blow is seen in the wood. */
        private const val RING = 0.45f
        /** Metres each level is bent, as door.py makes them, and where the wall is. */
        private val DEEP = floatArrayOf(0f, 0.035f, 0.07f, 0.115f, 0.16f, 0.215f, 0.27f)
        private const val WALL = -2.3f
        private const val FRONT = -2.10f
        private const val NX = 25
        private const val NY = 56
        private const val SPECKS = 40
        /** Seconds a puff of dust hangs. */
        private const val DUST = 2.2f

        /** How far a point of the door gives, 0 at the frame; [x] from its middle, [y] from the floor: as in door.py. */
        private fun push(x: Float, y: Float): Float {
            fun dome(d: Float) = exp(-d * d)
            val side = (1f - (abs(x) / 0.45f).pow(2)).coerceAtLeast(0f).pow(0.8f)
            val end = (y / 0.45f).coerceIn(0f, 1f) * ((2f - y) / 0.40f).coerceIn(0f, 1f)
            return side * end * (0.62f * dome(hypot(x / 0.34f, (y - 1.05f) / 0.62f)) + 0.55f * dome(hypot((x - 0.02f) / 0.115f, (y - 1.62f) / 0.15f)) +
                0.50f * (dome(hypot((x + 0.25f) / 0.075f, (y - 1.36f) / 0.10f)) + dome(hypot((x - 0.25f) / 0.075f, (y - 1.47f) / 0.10f))))
        }
        private val AWAY = Vector3(0f, -60f, 0f)
        private val MIDDLE = Vector3(0.55f, 1.1f, -2.2f)
        private val FACE = Vector3(0.55f, 1.6f, -2.2f)
    }
}
