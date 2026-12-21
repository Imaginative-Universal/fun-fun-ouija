package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/**
 * The ceiling torn open: a house above the house, and one above that, each with the same hole in its floor, turning a
 * little against the last, and at the top of them all something that opens. It bleeds into the room ([Blood]).
 */
class Throat(private val ctx: SceneContext, table: BoardSet, private val around: Around) {
    private val blood = Blood(ctx, table, around)
    private val hole = Breach(ctx.root, PARKED, Quat(X_AXIS, (PI / 2).toFloat()), 0.95f, 23)
    private val floors = ArrayList<Entity>()
    private val eye: Entity
    /** Black smoke that boils over the edge and hangs under the ceiling (Arcana Lab's Puff). */
    private val smoke = Puffs(26, Vector3(0f, 1.5f, 0f), Vector3(4f, 3f, 4f), "throat-smoke")
    private var over = Vector3(0f, 0f, 0f)
    private var age = -1f
    private var closing = false

    init {
        Shaders.params("Puff") { set("Drift", 0.06f); set("Vein", Color4(0.55f, 0.02f, 0.015f, 1f)); set("VeinGain", 0.30f) }?.let { p ->
            ctx.root.addChild(com.pico.spatial.core.ecs.ModelEntity(smoke.mesh, p.material).place(Vector3(0f, 0f, 0f)).also { it.components.set(com.pico.spatial.core.ecs.SortAsUIElementComponent(-41f)) })
        }
        // All the floors in one go. Built a floor a frame, every dynamic mesh's upload in between waited 500 ms for a
        // buffer slot, for as long as the building took: the game froze and the system offered to close it (lesson 7).
        ctx.scope.launch { yield(); val t0 = System.nanoTime(); for (i in 0 until FLOORS) {
            // Each is lamplit, and dimmer than the one below it, down to nothing.
            val d = 1f - i / FLOORS.toFloat()
            val lampIn = i % 3 == 1
            fun skin(r: Float, g: Float, b: Float) = UnlitMaterial.create().apply { setBaseColor(Color4(r * d * d, g * d * d, b * d * d, 1f)); setCullingMode(MaterialCullingMode.NONE) }
            val e = Entity().place(Vector3(0f, 0f, -0.25f - STEP * i), Quat(Z_AXIS, 0.13f * i))
            val h = HOLE; val o = 3.2f
            // The ceiling seen from under, with the hole broken through it, and the edge of the hole.
            e.addChild(meshEntity("throat-ceiling", skin(0.20f, 0.15f, 0.11f)) {
                for (k in 0 until 4) {
                    val a = TAU * (k + 0.5f) / 4; val b = TAU * (k + 1.5f) / 4; val s = 1.4142f
                    fun p(t: Float, r: Float, z: Float = 0f) = Vector3(cos(t) * r * s, sin(t) * r * s, z)
                    quad(p(a, h), p(a, o), p(b, o), p(b, h))
                }
            })
            e.addChild(meshEntity("throat-edge", skin(0.42f, 0.28f, 0.17f)) {
                for (k in 0 until 4) {
                    val a = TAU * (k + 0.5f) / 4; val b = TAU * (k + 1.5f) / 4; val s = 1.4142f
                    fun p(t: Float, r: Float, z: Float) = Vector3(cos(t) * r * s, sin(t) * r * s, z)
                    quad(p(a, h, 0f), p(b, h, 0f), p(b, h, -0.07f), p(a, h, -0.07f))
                }
            })
            // The walls of the room above, seen through the hole, one of them with a lit window.
            e.addChild(meshEntity("throat-walls", skin(0.13f, 0.12f, 0.11f)) {
                for (k in 0 until 4) {
                    val a = TAU * (k + 0.5f) / 4; val b = TAU * (k + 1.5f) / 4; val r = 1.05f * 1.4142f
                    quad(Vector3(cos(a) * r, sin(a) * r, -0.07f), Vector3(cos(b) * r, sin(b) * r, -0.07f), Vector3(cos(b) * r, sin(b) * r, -STEP), Vector3(cos(a) * r, sin(a) * r, -STEP))
                }
            })
            // The same table and the same chair at its edge, every time.
            e.addChild(meshEntity("throat-table", skin(0.30f, 0.17f, 0.09f)) {
                quad(Vector3(0.62f, -0.30f, -0.30f), Vector3(1.0f, -0.30f, -0.30f), Vector3(1.0f, 0.30f, -0.30f), Vector3(0.62f, 0.30f, -0.30f))
                for (y in listOf(-0.28f, 0.24f)) quad(Vector3(0.66f, y, -0.07f), Vector3(0.70f, y, -0.07f), Vector3(0.70f, y, -0.30f), Vector3(0.66f, y, -0.30f))
            })
            if (lampIn) e.addChild(meshEntity("throat-window", skin(0.95f, 0.55f, 0.22f)) {
                quad(Vector3(-1.04f, -0.16f, -0.16f), Vector3(-1.04f, 0.16f, -0.16f), Vector3(-1.04f, 0.16f, -0.42f), Vector3(-1.04f, -0.16f, -0.42f))
            })
            hole.world.addChild(e); floors += e
        }; Log.i(Kit.TAG, "throat: %d floors in %.0f ms".format(FLOORS, (System.nanoTime() - t0) / 1e6)) }
        val look = UnlitMaterial.create().apply { setCullingMode(MaterialCullingMode.NONE); setBaseColor(Color4(0.9f, 0.8f, 0.75f, 1f)) }
        ctx.scope.launch {
            withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/eye.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onSuccess { look.setBaseColorTexture(it) }.onFailure { Log.w(Kit.TAG, "throat: no eye ($it)") }
        }
        eye = meshEntity("throat-eye", look) {
            // Almond shaped: the lids are the edge of the mesh.
            val n = 32
            fun p(i: Int, s: Float): Vector3 { val x = -1f + 2f * i / n; return Vector3(x * 1.5f, s * 0.95f * cos(x * PI.toFloat() / 2), 0f) }
            fun uv(v: Vector3) = Vector2(0.5f + v.x * 0.31f, 0.5f + v.y * 0.31f)
            for (i in 0 until n) { val a = p(i, -1f); val b = p(i + 1, -1f); val c = p(i + 1, 1f); val d = p(i, 1f); quadUv(a, b, c, d, uv(a), uv(b), uv(c), uv(d)) }
        }.place(Vector3(0f, 0f, -0.4f - STEP * FLOORS), scale = 0.001f)
        hole.world.addChild(eye)
    }

    private var moan = 0f
    private var moans = 0
    var gentle = false

    /** Opens in the ceiling over [at], [height] above the floor. */
    fun open(at: Vector3, height: Float, yaw: Float) {
        hole.root.move(Vector3(at.x, ctx.floor + height, at.z), Quat(Vector3(0f, 1f, 0f), yaw) * Quat(X_AXIS, (PI / 2).toFloat()))
        moan = 1.6f; age = 0f; closing = false; over = Vector3(at.x, ctx.floor + height, at.z)
        blood.open(Vector3(at.x, ctx.floor + height, at.z))
        hole.open()
    }

    fun close() { closing = true; hole.close(); blood.close() }
    fun clear() { age = -1f; smoke.begin(); smoke.end(); blood.clear(); hole.close(); hole.root.move(PARKED) }

    private fun boil() {
        smoke.eye(ctx.eye); smoke.begin()
        val k = smooth(age / 5f) * hole.open
        if (k > 0.01f) for (i in 0 until 26) {
            val s = (i * 0.618f) % 1f; val f = (age * (0.05f + 0.03f * s) + s * 3f) % 1f
            val a = TAU * i / 26 + 0.5f * s + 0.10f * age * (s - 0.5f); val r = 0.72f + 0.85f * f
            smoke.color(0.030f, 0.012f, 0.014f, 0.85f * k * smooth(f / 0.15f) * (1f - f))
            smoke.puff(over.x + sin(a) * r, over.y - 0.07f - 0.16f * f * (0.4f + s), over.z + cos(a) * r, 0.42f + 0.40f * f, s * 5f, 0.75f * f, age * 0.12f * (s - 0.5f) + i)
        }
        smoke.end()
    }

    fun update(dt: Float) {
        hole.update(dt)
        if (age < 0f) return
        age += dt
        boil()
        // It moans, from as deep as it goes; one begins before the last has died away.
        moan -= dt
        if (!closing && moan <= 0f) { moan = 7.2f; around.play("maw${1 + moans++ % 3}", Vector3(over.x, over.y + 0.35f, over.z), if (gentle) 0.45f else 1f); Log.i(Kit.TAG, "throat: it moans") }
        // What has fallen lies a while after the ceiling is whole again.
        if (closing && hole.open <= 0f) { hole.root.move(PARKED); blood.update(dt); return }
        for ((i, f) in floors.withIndex()) f.move(Vector3(0f, 0f, -0.25f - STEP * i), Quat(Z_AXIS, 0.13f * i + 0.02f * i * sin(age * 0.23f)))
        // It is a while before it opens, and it opens once.
        val lid = smooth((age - 8f) / 2.6f)
        eye.components[TransformComponent::class.java]?.setScaleVector(Vector3(1f, lid.coerceAtLeast(0.004f), 1f))
        blood.update(dt)
    }

    private companion object {
        const val FLOORS = 8
        const val STEP = 0.55f
        const val HOLE = 0.55f
    }
}
