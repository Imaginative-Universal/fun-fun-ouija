package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.platform.WallSpan
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.Dyn
import com.jamesashley.ouija.kit.scene.DynQuads
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * A crack opens in a real wall of the room, and spiders pour out of it: over the wall, down it, and across the floor to
 * the player's feet. Then the light goes, once, with the sound of them still in the dark; when it comes back they are gone
 * and so is the crack. With no wall known it is the floor that cracks. In the gentle setting there are fewer, they stop
 * well short, and the light goes slowly.
 */
class Spiders(private val ctx: SceneContext, private val around: Around, private val gentle: () -> Boolean) : Act() {
    private val centre = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(8f, 4f, 8f)
    private val swarm = Swarm(MANY, centre, half)
    private val crack = DynQuads(80, centre, half, "spider-crack")
    private val dark = Dimmer(ctx.root, 1.6f, Color4(0f, 0f, 0f, 1f))
    private val rnd = Random(System.nanoTime())

    /** One of them. On the wall [a] is metres along it and [b] metres up; on the floor they are x and z. [way] is its heading there. */
    private class One {
        var wall = false; var roams = false
        var a = 0f; var b = 0f; var way = 0f
        var size = 0.02f; var speed = 0.5f
        /** Seconds till it stops, or starts again: they run and stand, run and stand. */
        var turn = 0f; var runs = true
        var step = 0f; var near = 0.5f; var wobble = 0f
    }
    private val all = ArrayList<One>()
    private val fissure = ArrayList<FloatArray>()
    private var span: WallSpan? = null
    private var a0 = 0f
    private var b0 = 0f
    private var t = -1f
    private var many = MANY
    private var owed = 0f
    /** Across a large room they are larger, or they are only specks on the wall. */
    private var grown = 1f
    /** Nothing else should be seen in that dark. */
    val on get() = t >= 0f
    private var middle = Vector3(0f, 0f, 0f)
    private var blank = true

    init {
        ctx.root.addChild(ModelEntity(crack.mesh, flat()).place(Vector3(0f, 0f, 0f)))
        ctx.root.addChild(ModelEntity(swarm.mesh, flat()).place(Vector3(0f, 0f, 0f)))
    }

    override fun began(l: Lesson) = clear()
    override fun busy(b: Beat) = b.what == "spiders" && t >= 0f

    override fun perform(b: Beat): Boolean {
        if (b.what != "spiders") return false
        clear()
        many = if (gentle()) MANY / 3 else MANY
        find()
        grown = point(a0, b0, 0f).let { sqrt((it.x - ctx.eye.x) * (it.x - ctx.eye.x) + (it.z - ctx.eye.z) * (it.z - ctx.eye.z)) / 2.1f }.coerceIn(1f, 2f)
        split()
        t = 0f
        middle = point(a0, b0, 0.02f)
        around.play("walls", middle, if (gentle()) 0.4f else 0.8f)
        Log.i(Kit.TAG, "spiders: $many out of the ${if (span == null) "floor" else "wall"} at (%.2f, %.2f, %.2f)".format(middle.x, middle.y, middle.z))
        return true
    }

    /** The wall a little to one side of where the player looks, so that nothing on the table is in front of it. */
    private fun find() {
        val walls = runCatching { ctx.walls.spans(ctx.root) }.getOrDefault(emptyList())
        span = null
        for (off in floatArrayOf(0.42f, -0.42f, 0.28f, -0.28f, 0.60f, -0.60f, 0f, 0.85f, -0.85f)) {
            val h = ctx.yaw + off
            val dx = -sin(h); val dz = -cos(h)
            var best = REACH
            for (w in walls) {
                val across = dx * w.normal.x + dz * w.normal.z
                if (across > -0.25f || w.height < 1.2f) continue
                val d = ((w.base.x - ctx.eye.x) * w.normal.x + (w.base.z - ctx.eye.z) * w.normal.z) / across
                if (d < 1.1f || d >= best) continue
                val a = (ctx.eye.x + dx * d - w.base.x) * w.along.x + (ctx.eye.z + dz * d - w.base.z) * w.along.z
                if (abs(a) > w.width / 2 - 0.25f) continue
                best = d; span = w; a0 = a; b0 = (1.5f - w.base.y).coerceAtMost(w.height - 0.45f)
            }
            if (span != null) return
        }
        val h = ctx.yaw + 0.4f
        a0 = ctx.eye.x - sin(h) * 1.9f; b0 = ctx.eye.z - cos(h) * 1.9f
    }

    /** A point of the wall (or of the floor), [out] metres off it. */
    private fun point(a: Float, b: Float, out: Float, wall: Boolean = span != null): Vector3 {
        val w = span
        return if (wall && w != null) Vector3(w.base.x + w.along.x * a + w.normal.x * out, ctx.floor + w.base.y + b, w.base.z + w.along.z * a + w.normal.z * out)
        else Vector3(a, ctx.floor + out, b)
    }

    /** The crack's lines: (a, b, width) at each joint, from the middle outward. Widest where they come out. */
    private fun split() {
        fissure.clear()
        fun run(a: Float, b: Float, way: Float, far: Float, thick: Float) {
            val long = far * grown; val wide = thick * grown
            val n = 8; val f = FloatArray(n * 3); var x = a; var y = b; var h = way
            for (i in 0 until n) {
                f[i * 3] = x; f[i * 3 + 1] = y; f[i * 3 + 2] = wide * (1f - i / (n - 1f)) * (0.75f + 0.5f * rnd.nextFloat())
                h = way + (rnd.nextFloat() - 0.5f) * 1.5f
                x += sin(h) * long / n; y += cos(h) * long / n
            }
            fissure += f
        }
        run(a0, b0, 0.25f, 0.42f, 0.040f); run(a0, b0, PI.toFloat() + 0.2f, 0.55f, 0.040f)
        run(a0, b0 + 0.02f, 1.3f, 0.30f, 0.014f); run(a0, b0 - 0.03f, -1.2f, 0.34f, 0.016f)
        run(a0, b0 - 0.10f, 2.3f, 0.26f, 0.010f); run(a0, b0 + 0.08f, -0.7f, 0.24f, 0.010f)
    }

    private fun hatch() {
        val o = One(); val w = span
        val f = fissure[rnd.nextInt(2)]; val i = rnd.nextInt(4)
        o.a = f[i * 3]; o.b = f[i * 3 + 1]; o.wall = w != null
        o.roams = rnd.nextFloat() < 0.36f
        val big = rnd.nextFloat()
        o.size = (0.014f + 0.018f * big * big * big + 0.004f * rnd.nextFloat()) * (0.4f + 0.6f * grown)
        o.speed = (0.55f + 0.45f * rnd.nextFloat()) * (0.6f + 0.4f * grown)
        o.way = if (o.roams || w == null) rnd.nextFloat() * TAU else PI.toFloat() + (rnd.nextFloat() - 0.5f) * 1.6f
        o.turn = 0.3f + 0.6f * rnd.nextFloat(); o.wobble = rnd.nextFloat() * TAU
        o.near = (if (gentle()) 1.25f else 0.34f) + 0.55f * rnd.nextFloat()
        all += o
    }

    private fun move(o: One, dt: Float) {
        o.turn -= dt
        if (o.turn <= 0f) { o.runs = !o.runs; o.turn = if (o.runs) 0.35f + 0.9f * rnd.nextFloat() else 0.05f + 0.22f * rnd.nextFloat() }
        o.wobble += dt * 5f
        if (!o.runs) return
        val go = o.speed * dt
        val w = span
        if (o.wall && w != null) {
            if (!o.roams) o.way += (PI.toFloat() - o.way) * (dt * 1.4f).coerceAtMost(1f)
            val h = o.way + 0.55f * sin(o.wobble)
            o.a += sin(h) * go; o.b += cos(h) * go
            val edge = w.width / 2 - 0.03f
            if (abs(o.a) > edge) { o.a = o.a.coerceIn(-edge, edge); o.way = -o.way }
            if (o.b > w.height - 0.03f) { o.b = w.height - 0.03f; o.way = PI.toFloat() - o.way }
            if (o.b < 0.015f - w.base.y) {
                // Off the foot of the wall and on to the floor.
                val p = point(o.a, o.b, 0.02f)
                o.wall = false; o.a = p.x; o.b = p.z; o.way = atan2(w.normal.x, w.normal.z)
            }
            o.step += go
            return
        }
        val dx = ctx.eye.x - o.a; val dz = ctx.eye.z - o.b; val d = sqrt(dx * dx + dz * dz)
        // To the feet, and there round and round.
        val want = atan2(dx, dz) + if (d < o.near) 1.7f + (o.near - d) * 3f else 0f
        var off = want - o.way
        while (off > PI) off -= TAU
        while (off < -PI) off += TAU
        o.way += off * (dt * 4f).coerceAtMost(1f)
        val h = o.way + 0.5f * sin(o.wobble)
        o.a += sin(h) * go; o.b += cos(h) * go; o.step += go
    }

    override fun update(dt: Float) {
        if (t < 0f) { if (!blank) { swarm.begin(); swarm.end(); crack.begin(); crack.end(); blank = true }; return }
        val was = t; t += dt; blank = false
        if (was < OUT && t >= OUT) around.follow("spiders", if (gentle()) 0.45f else 1f) { middle }
        // The light: once out, once on. Never quicker than an eye can follow in the gentle setting.
        val fall = if (gentle()) 0.9f else 0.16f; val lift = if (gentle()) 1.2f else 0.4f
        dark.follow(ctx.eye)
        dark.level = if (t < NIGHT) 0f else if (t < DAY) smooth((t - NIGHT) / fall) else 1f - smooth((t - DAY) / lift)
        val gone = t > NIGHT + fall
        if (gone) all.clear()
        if (t > DAY + lift) { Log.i(Kit.TAG, "spiders: gone"); clear(); return }
        swarm.begin(); crack.begin()
        if (!gone) {
            if (t > OUT && all.size < many) { owed += dt * many / POUR; while (owed >= 1f && all.size < many) { owed -= 1f; hatch() } }
            crack.color(0.004f, 0.003f, 0.003f)
            val open = smooth(t / OUT)
            for (f in fissure) for (i in 0 until f.size / 3 - 1) {
                val k = ((open * 1.3f - i / 7f) * 4f).coerceIn(0f, 1f); if (k <= 0f) break
                val x0 = f[i * 3]; val y0 = f[i * 3 + 1]; val x1 = x0 + (f[i * 3 + 3] - x0) * k; val y1 = y0 + (f[i * 3 + 4] - y0) * k
                val l = sqrt((x1 - x0) * (x1 - x0) + (y1 - y0) * (y1 - y0)).coerceAtLeast(1e-4f)
                val nx = (y1 - y0) / l; val ny = -(x1 - x0) / l; val u = f[i * 3 + 2] / 2 * open; val v = f[i * 3 + 5] / 2 * open
                crack.quad(point(x0 - nx * u, y0 - ny * u, 0.003f), point(x1 - nx * v, y1 - ny * v, 0.003f), point(x1 + nx * v, y1 + ny * v, 0.003f), point(x0 + nx * u, y0 + ny * u, 0.003f))
            }
            var sx = 0f; var sy = 0f; var sz = 0f
            val w = span
            for (o in all) {
                move(o, dt)
                val h = o.way + 0.5f * sin(o.wobble); val sn = sin(h); val cs = cos(h)
                val p = point(o.a, o.b, 0.002f, o.wall)
                if (o.wall && w != null) swarm.spider(p, Vector3(w.along.x * sn, cs, w.along.z * sn), w.normal, o.size, o.step)
                else swarm.spider(p, Vector3(sn, 0f, cs), UP, o.size, o.step)
                sx += p.x; sy += p.y; sz += p.z
            }
            if (all.isNotEmpty()) middle = Vector3(sx / all.size, sy / all.size, sz / all.size)
        }
        swarm.end(); crack.end()
    }

    override fun clear() { t = -1f; all.clear(); fissure.clear(); owed = 0f; dark.level = 0f }

    /** Up to [cap] spiders, each a waist, a body and eight legs with knees, black against whatever they walk on. */
    private class Swarm(cap: Int, centre: Vector3, half: Vector3) : Dyn(cap, QUADS, centre, half, "spiders") {
        private var p = Vector3(0f, 0f, 0f); private var f = Vector3(0f, 0f, 1f); private var s = Vector3(1f, 0f, 0f); private var u = UP
        private var v = 0

        private fun at(x: Float, y: Float, h: Float) {
            put(v++, p.x + s.x * x + f.x * y + u.x * h, p.y + s.y * x + f.y * y + u.y * h, p.z + s.z * x + f.z * y + u.z * h)
        }

        private fun strip(x0: Float, y0: Float, h0: Float, x1: Float, y1: Float, h1: Float, w: Float) {
            val dx = x1 - x0; val dy = y1 - y0; val l = sqrt(dx * dx + dy * dy).coerceAtLeast(1e-5f)
            val nx = -dy / l * w; val ny = dx / l * w
            at(x0 - nx, y0 - ny, h0); at(x1 - nx * 0.6f, y1 - ny * 0.6f, h1); at(x1 + nx * 0.6f, y1 + ny * 0.6f, h1); at(x0 + nx, y0 + ny, h0)
        }

        /** Two quads: a six-sided body [w] and [l] half across, its middle at [y], [h] off the ground. */
        private fun body(y: Float, w: Float, l: Float, h: Float) {
            at(-w, y - l * 0.35f, h); at(-w * 0.45f, y - l, h * 0.8f); at(w * 0.45f, y - l, h * 0.8f); at(w, y - l * 0.35f, h)
            at(-w, y - l * 0.35f, h); at(w, y - l * 0.35f, h); at(w * 0.55f, y + l, h); at(-w * 0.55f, y + l, h)
        }

        /** At [at], heading [ahead] over ground that faces [up]; its body [size] long, having walked [gone] metres. */
        fun spider(at: Vector3, ahead: Vector3, up: Vector3, size: Float, gone: Float) {
            if (n >= cap) return
            p = at; f = ahead; u = up; s = up.cross(ahead)
            v = n * QUADS * 4
            color(0.010f, 0.007f, 0.006f)
            body(-size * 0.38f, size * 0.34f, size * 0.46f, size * 0.42f)
            body(size * 0.26f, size * 0.20f, size * 0.24f, size * 0.34f)
            // A dull shine along the back, or it is only a hole.
            color(0.055f, 0.042f, 0.036f)
            strip(-size * 0.07f, -size * 0.62f, size * 0.44f, -size * 0.05f, -size * 0.18f, size * 0.46f, size * 0.05f)
            color(0.006f, 0.004f, 0.004f)
            val stride = gone / (size * 1.1f) * PI.toFloat()
            for (i in 0 until 8) {
                val side = if (i < 4) -1f else 1f; val k = i % 4
                val swing = sin(stride + if ((k + i / 4) % 2 == 0) 0f else PI.toFloat())
                val a = SPLAY[k] + 0.26f * swing
                val x = cos(a) * side; val y = sin(a)
                val hip = size * (0.36f - 0.11f * k); val long = size * LONG[k]
                val lift = size * 0.16f * (0.5f + 0.5f * cos(stride + if ((k + i / 4) % 2 == 0) 0f else PI.toFloat()))
                strip(x * size * 0.12f, hip, size * 0.30f, x * long * 0.48f, hip + y * long * 0.48f, size * 0.72f, size * 0.045f)
                strip(x * long * 0.48f, hip + y * long * 0.48f, size * 0.72f, x * long, hip + y * long, lift, size * 0.032f)
            }
            n++
        }

        private companion object {
            const val QUADS = 21
            val SPLAY = floatArrayOf(0.95f, 0.32f, -0.30f, -0.88f)
            val LONG = floatArrayOf(1.65f, 1.35f, 1.30f, 1.75f)
        }
    }

    private companion object {
        const val MANY = 250
        const val REACH = 5.5f
        /** Seconds: when they begin to come out, over how long, when the light goes, and when it is back. */
        const val OUT = 1.1f
        const val POUR = 4.2f
        const val NIGHT = 9.0f
        const val DAY = 11.0f
    }
}
