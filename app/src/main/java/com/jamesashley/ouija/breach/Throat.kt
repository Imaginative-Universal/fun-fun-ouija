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
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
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
 * The ceiling torn open: broken boards, and above them a gullet that climbs out of sight, ringed with teeth that turn,
 * and at the top of it the [Eye] from behind the wall, asleep, then looking for somebody. It bleeds into the room ([Blood]).
 */
class Throat(private val ctx: SceneContext, table: BoardSet, private val around: Around) {
    private val blood = Blood(ctx, table, around)
    private val hole = Breach(ctx.root, PARKED, Quat(X_AXIS, (PI / 2).toFloat()), 0.95f, 23)
    /** The rings of teeth, each turning its own way. */
    private val rings = ArrayList<Entity>()
    private val eye = Eye()
    /** Black smoke that boils over the edge and hangs under the ceiling (Arcana Lab's Puff). */
    private val smoke = Puffs(26, Vector3(0f, 1.5f, 0f), Vector3(4f, 3f, 4f), "throat-smoke")
    private var over = Vector3(0f, 0f, 0f)
    private var age = -1f
    private var closing = false

    init {
        Shaders.params("Puff") { set("Drift", 0.06f); set("Vein", Color4(0.55f, 0.02f, 0.015f, 1f)); set("VeinGain", 0.30f) }?.let { p ->
            ctx.root.addChild(com.pico.spatial.core.ecs.ModelEntity(smoke.mesh, p.material).place(Vector3(0f, 0f, 0f)).also { it.components.set(com.pico.spatial.core.ecs.SortAsUIElementComponent(-41f)) })
        }
        // Everything in one go. Built a piece a frame, every dynamic mesh's upload in between waited 500 ms for a
        // buffer slot, for as long as the building took: the game froze and the system offered to close it (lesson 7).
        fun lit(r: Float, g: Float, b: Float) = UnlitMaterial.create().apply { setBaseColor(Color4(r, g, b, 1f)); setCullingMode(MaterialCullingMode.NONE) }
        val wood = lit(0.62f, 0.55f, 0.50f); val fresh = lit(1.0f, 0.86f, 0.70f); val beam = lit(0.36f, 0.31f, 0.28f)
        val flesh = lit(1f, 1f, 1f)
        val teeth = List(RINGS) { k -> val d = 0.72f * (1f - 1.1f * ringAt(k)).coerceAtLeast(0.04f).let { it * it }; lit(d, d * 0.93f, d * 0.80f) }
        textures("breach/plank.jpg", wood, fresh, beam); textures("breach/flesh.jpg", flesh); textures("breach/tooth.jpg", *teeth.toTypedArray())
        ctx.scope.launch { yield(); val t0 = System.nanoTime()
            val rnd = kotlin.random.Random(31)
            hole.world.addChild(meshEntity("throat-flesh", flesh) { gullet(this) }.place(Vector3(0f, 0f, 0f)))
            val splinters = com.jamesashley.ouija.kit.scene.MeshBuilder()
            hole.world.addChild(meshEntity("throat-boards", wood) { tornBoards(this, splinters, rnd, -0.10f, 0.045f, 0.15f, false) }.place(Vector3(0f, 0f, 0f)))
            hole.world.addChild(meshEntity("throat-joists", beam) { tornBoards(this, splinters, rnd, -0.17f, 0.13f, 0.40f, true) }.place(Vector3(0f, 0f, 0f)))
            hole.world.addChild(com.jamesashley.ouija.kit.scene.meshEntity("throat-splinters", fresh, splinters).place(Vector3(0f, 0f, 0f)))
            for (k in 0 until RINGS) {
                val s = ringAt(k)
                val e = meshEntity("throat-teeth$k", teeth[k]) { ring(this, rnd, k, s) }.place(centre(s))
                hole.world.addChild(e); rings += e
            }
            Log.i(Kit.TAG, "throat: gullet, boards and %d rings of teeth in %.0f ms".format(RINGS, (System.nanoTime() - t0) / 1e6))
        }
        // The very eye that looked through the wall in lesson 3. It fills the end of the gullet, facing down it; what is round it is skin.
        ctx.scope.launch { Eye.load(); eye.whole() }
        eye.root.place(eyeAt(), Quat(X_AXIS, -TILT), FILL)
        hole.world.addChild(eye.root)
    }

    private fun textures(path: String, vararg m: UnlitMaterial) {
        ctx.scope.launch {
            withContext(Dispatchers.IO) { runCatching { TextureResource.load(path, LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onSuccess { t -> m.forEach { it.setBaseColorTexture(t) } }.onFailure { Log.w(Kit.TAG, "throat: no $path ($it)") }
        }
    }

    /**
     * Where the gullet's middle is, [s] of the way up it (0 at the boards, 1 at the eye). It leans away from the player
     * (+y here is towards them) along their own line of sight through the hole, or all they would see is its near wall.
     */
    private fun centre(s: Float): Vector3 { val z = BOTTOM + (TOP - BOTTOM) * s; return Vector3(0.10f * s * sin(1.7f * PI.toFloat() * s), LEAN * z + 0.08f * s * sin(2.3f * PI.toFloat() * s), z) }

    private fun eyeAt() = centre(EYE_AT)

    /** It has been looking about: now it has the player. */
    fun find() { if (age > 0f && eye.finds != age - ASLEEP) { eye.finds = age - ASLEEP; Log.i(Kit.TAG, "throat: the eye finds the player after %.1f s".format(age)) } }

    /** How wide it is there, before its folds: a funnel that narrows to the eye. */
    private fun width(s: Float) = 1.08f - 0.56f * Math.pow(s.toDouble(), 0.75).toFloat()

    /** Its wall, [a] round and [s] up: ribbed, and lumpy round its way. */
    private fun wall(a: Float, s: Float): Vector3 {
        val rib = 1f - 0.07f * kotlin.math.abs(cos(PI.toFloat() * s * RIBS))
        val r = width(s) * rib * (1f + 0.06f * sin(3f * a + 5f * s) + 0.04f * sin(7f * a - 9f * s))
        return centre(s) + Vector3(cos(a) * r, sin(a) * r, 0f)
    }

    private fun ringAt(k: Int) = 0.07f + k * 0.11f

    // Texture v runs up the picture: row 0 of an image file is v = 1.
    private fun gullet(m: com.jamesashley.ouija.kit.scene.MeshBuilder) {
        val na = 40; val ns = 90
        for (j in 0 until ns) for (i in 0 until na) {
            val s0 = j / ns.toFloat(); val s1 = (j + 1) / ns.toFloat(); val a0 = TAU * i / na; val a1 = TAU * (i + 1) / na
            val u0 = i / na.toFloat(); val u1 = (i + 1) / na.toFloat()
            m.quadUv(wall(a0, s0), wall(a1, s0), wall(a1, s1), wall(a0, s1), Vector2(u0, 1f - s0), Vector2(u1, 1f - s0), Vector2(u1, 1f - s1), Vector2(u0, 1f - s1))
        }
        // A wet dark end behind the eye, so nothing shows past it.
        val c = centre(1f) + Vector3(0f, 0f, -0.02f)
        for (i in 0 until na) {
            val a0 = TAU * i / na; val a1 = TAU * (i + 1) / na
            m.quadUv(c, c, wall(a1, 1f), wall(a0, 1f), Vector2(0.5f, 0f), Vector2(0.5f, 0f), Vector2(0.5f, 0f), Vector2(0.5f, 0f))
        }
    }

    /**
     * One ring of teeth, round [centre] of [s]: cones rooted in the wall, leaning in and down at whoever is below, each
     * a little crooked. The nearest ring is the biggest.
     */
    private fun ring(m: com.jamesashley.ouija.kit.scene.MeshBuilder, rnd: kotlin.random.Random, k: Int, s: Float) {
        val n = 22 - 2 * k; val c = centre(s); val sides = 5
        for (t in 0 until n) {
            val a = TAU * (t + 0.5f * (k % 2) + 0.3f * (rnd.nextFloat() - 0.5f)) / n
            val root = wall(a, s) - c; val out = Vector3(cos(a), sin(a), 0f)
            val long = width(s) * (0.34f + 0.22f * rnd.nextFloat()) * (if (t % 4 == 0) 1.25f else 1f)
            val fat = long * (0.10f + 0.04f * rnd.nextFloat())
            // In across the gullet, and curving down it at the player. Pointed straight at them a fang is only its blunt end.
            val side = Vector3(-sin(a), cos(a), 0f); val skew = 0.24f * (rnd.nextFloat() - 0.5f)
            fun way(k: Float) = (out * (-0.90f + 0.22f * k) + DOWN * (0.42f + 0.34f * k) + side * (skew * k)).normalized()
            val up = way(0f).cross(side).normalized()
            // Where it is and how thick, at each joint from the root to the tip.
            val at = ArrayList<Vector3>().apply { add(root); for (j in 0 until JOINTS) add(last() + way(j / (JOINTS - 1f)) * (long / JOINTS)) }
            fun thick(j: Int) = fat * (1f - Math.pow(j / JOINTS.toDouble(), 1.35).toFloat())
            fun around(j: Int, q: Int): Vector3 { val b = TAU * q / sides; val r = thick(j); return at[j] + side * (cos(b) * r) + up * (sin(b) * r * 0.8f) }
            for (j in 0 until JOINTS) for (q in 0 until sides) {
                val u0 = q / sides.toFloat(); val u1 = (q + 1) / sides.toFloat(); val v0 = 1f - j / JOINTS.toFloat(); val v1 = 1f - (j + 1) / JOINTS.toFloat()
                m.quadUv(around(j, q), around(j, q + 1), around(j + 1, q + 1), around(j + 1, q), Vector2(u0, v0), Vector2(u1, v0), Vector2(u1, v1), Vector2(u0, v1))
            }
        }
    }

    private var moan = 0f
    private var turn = 0f
    private var moans = 0
    var gentle = false

    /** Opens in the ceiling over [at], [height] above the floor. */
    fun open(at: Vector3, height: Float, yaw: Float) {
        hole.root.move(Vector3(at.x, ctx.floor + height, at.z), Quat(Vector3(0f, 1f, 0f), yaw) * Quat(X_AXIS, (PI / 2).toFloat()))
        eye.finds = NEVER; eye.gentle = gentle; turn = yaw; moan = 1.6f; age = 0f; closing = false; over = Vector3(at.x, ctx.floor + height, at.z)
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
        // The rings grind, each against the next, and tighten and slacken like something swallowing. (Their teeth lean at the
        // player, so they rock and never go round.)
        for ((k, r) in rings.withIndex()) {
            val way = if (k % 2 == 0) 1f else -1f
            val squeeze = 1f + (if (gentle) 0.02f else 0.05f) * sin(age * 1.1f - k * 0.7f)
            r.move(centre(ringAt(k)), Quat(Z_AXIS, way * 0.13f * sin(age * 0.5f + k)), squeeze)
        }
        // Where the player is, from the eye: into the hole's frame (its y is towards them, its z down), and then into the eye's.
        val dx = ctx.eye.x - over.x; val dy = ctx.eye.y - over.y; val dz = ctx.eye.z - over.z; val c = cos(turn); val s = sin(turn)
        val o = eyeAt(); val x = dx * c - dz * s - o.x; val y = dx * s + dz * c - o.y; val z = -dy - o.z
        eye.update(dt, age - ASLEEP, x, y * cos(TILT) - z * sin(TILT), y * sin(TILT) + z * cos(TILT))
        blood.update(dt)
    }

    private companion object {
        const val RINGS = 7
        /** How far up the gullet the eye is, and how much bigger than behind the wall: it fills it from side to side. */
        const val EYE_AT = 0.90f
        const val FILL = 1.30f
        /** Seconds before it stirs, and no time at all: it finds the player when Koko says so ([find]). */
        const val ASLEEP = 7f
        const val NEVER = 1e6f
        /** Metres it goes away from the player for each metre up: from a chair, through a hole 1.3 m off and 0.7 to 1.1 m overhead. */
        const val LEAN = 1.3f
        /** The gullet's lean, as an angle. */
        val TILT = kotlin.math.atan(LEAN)
        /** Lengths a tooth is made of. */
        const val JOINTS = 4
        /** Down the gullet, out at the player. */
        val DOWN = Vector3(0f, LEAN, 1f).normalized()
        const val RIBS = 13
        const val BOTTOM = -0.22f
        const val TOP = -3.0f
    }
}

/**
 * The house's own wood round the hole, [z] up and [thick] deep: boards [pitch] apart (or joists, running the other
 * way, when [across]), each snapped off where the hole begins, with splinters ([splinters]) hanging off the break.
 */
internal fun tornBoards(m: com.jamesashley.ouija.kit.scene.MeshBuilder, splinters: com.jamesashley.ouija.kit.scene.MeshBuilder, rnd: kotlin.random.Random, z: Float, thick: Float, pitch: Float, across: Boolean) {
    val wide = if (across) 0.075f else pitch - 0.008f; val far = 1.7f
    fun at(along: Float, off: Float, h: Float) = if (across) Vector3(off, along, h) else Vector3(along, off, h)
    var off = -far + pitch * 0.5f + (if (across) 0.13f else 0f)
    while (off < far) {
        val y0 = off - wide / 2; val y1 = off + wide / 2
        val r = 0.70f + 0.22f * rnd.nextFloat()
        val open = kotlin.math.abs(off) < r
        val cut = if (open) kotlin.math.sqrt(r * r - off * off) else 0f
        for (sgn in if (open) listOf(-1f, 1f) else listOf(1f)) {
            val inner = if (open) sgn * cut else -far; val outer = sgn * far
            val lo = minOf(inner, outer); val hi = maxOf(inner, outer); val len = (hi - lo) / (2 * far)
            val bottom = z + thick * 0.0f; val top = z - thick
            // Underside (what is seen from the room), and the two long sides.
            m.quadUv(at(lo, y0, bottom), at(hi, y0, bottom), at(hi, y1, bottom), at(lo, y1, bottom), Vector2(0f, 0f), Vector2(len, 0f), Vector2(len, 1f), Vector2(0f, 1f))
            m.quadUv(at(lo, y0, bottom), at(hi, y0, bottom), at(hi, y0, top), at(lo, y0, top), Vector2(0f, 0f), Vector2(len, 0f), Vector2(len, 0.2f), Vector2(0f, 0.2f))
            m.quadUv(at(lo, y1, bottom), at(hi, y1, bottom), at(hi, y1, top), at(lo, y1, top), Vector2(0f, 0.8f), Vector2(len, 0.8f), Vector2(len, 1f), Vector2(0f, 1f))
            if (!open) continue
            // The raw end, and the splinters torn out of it, hanging down into the hole.
            splinters.quadUv(at(inner, y0, bottom), at(inner, y1, bottom), at(inner, y1, top), at(inner, y0, top), Vector2(0.1f, 0f), Vector2(0.1f, 1f), Vector2(0.15f, 1f), Vector2(0.15f, 0f))
            val n = if (across) 2 else 3 + rnd.nextInt(2)
            for (q in 0 until n) {
                val a = y0 + wide * q / n; val b = y0 + wide * (q + 1) / n
                val reach = (0.04f + 0.20f * rnd.nextFloat() * rnd.nextFloat()) * -sgn
                val droop = (-z - 0.012f) * (0.2f + 0.8f * rnd.nextFloat())
                val tip = at(inner + reach, (a + b) / 2 + (rnd.nextFloat() - 0.5f) * 0.03f, bottom + droop)
                val mid = at(inner, (a + b) / 2, top + thick * 0.4f)
                splinters.quadUv(at(inner, a, bottom), at(inner, b, bottom), tip, tip, Vector2(0.1f, 0.3f), Vector2(0.1f, 0.6f), Vector2(0.4f, 0.5f), Vector2(0.4f, 0.5f))
                splinters.quadUv(at(inner, a, bottom), mid, tip, tip, Vector2(0.1f, 0.3f), Vector2(0.15f, 0.5f), Vector2(0.4f, 0.5f), Vector2(0.4f, 0.5f))
                splinters.quadUv(mid, at(inner, b, bottom), tip, tip, Vector2(0.15f, 0.5f), Vector2(0.1f, 0.6f), Vector2(0.4f, 0.5f), Vector2(0.4f, 0.5f))
            }
        }
        off += pitch
    }
}
