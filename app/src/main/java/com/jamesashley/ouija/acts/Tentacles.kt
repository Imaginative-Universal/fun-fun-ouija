package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.breach.tornBoards
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.Dyn
import com.jamesashley.ouija.kit.scene.MeshBuilder
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The ceiling breaks open over the table, green mist boils out of the hole and creeps along under the ceiling, and arms come
 * down out of it, wet, with suckers, feeling their way. They glow, a poisonous green: light runs down them from the hole to
 * the tips, falls on the table, and drips off them. One pats about
 * on the table. One finds the player: it comes to a hand's breadth or two from the face, and stops there, and tastes the air.
 * Then all of them are gone up the hole at once, and there is no hole. In the gentle setting there are three, none of them
 * comes near, and they leave as slowly as they came.
 */
class Tentacles(private val ctx: SceneContext, private val table: BoardSet, private val around: Around, private val gentle: () -> Boolean) : Act() {
    private val room = Arms(ARMS * (SEGS + 2 * SUCKERS), Vector3(0f, 1.4f, 0f), Vector3(6f, 4f, 6f), "tentacles")
    private val above = Arms(ARMS * INNER, Vector3(0f, 0f, -0.5f), Vector3(1f, 1f, 1f), "tentacles-above")
    /** Mist up in the hole, and what comes out of it; the shine round the arms, on the table and the ceiling, and the drops. */
    private val deep = Puffs(DEEP, Vector3(0f, 0f, -0.5f), Vector3(2f, 2f, 2f), "tentacles-deep")
    private val mist = Puffs(MIST, Vector3(0f, 1.4f, 0f), Vector3(6f, 4f, 6f), "tentacles-mist")
    private val glow = Motes(ARMS * (SEGS / 2 + 1) + 4 + DROPS * 2, Vector3(0f, 1.4f, 0f), Vector3(6f, 4f, 6f), "tentacles-glow")
    /** Drops: place, speed down, and seconds since it struck (below 0: still falling). */
    private val drop = FloatArray(DROPS * 5) { -9f }
    private var spill = 0f
    private var nextDrop = 0
    private val dark = Dimmer(ctx.root, 1.6f, Color4(0f, 0f, 0f, 1f))
    private var hole: Breach? = null

    private var t = -1f
    private var many = ARMS
    private var at = PARKED
    private var yaw = 0f
    private var blank = true
    val on get() = t >= 0f

    override fun began(l: Lesson) { clear(); if (l.beats.any { it.what == "tentacles" }) make2() }
    override fun busy(b: Beat) = b.what == "tentacles" && t >= 0f
    override fun redo(b: Beat) = b.what == "tentacles"

    /** The hole and the broken boards in it: a hitch, so at the start of the lesson. */
    private fun make2() {
        if (hole != null) return
        val h = Breach(ctx.root, PARKED, Quat.identity(), RADIUS, 77); hole = h
        h.world.addChild(meshEntity("tentacles-dark", flat().apply { setBaseColor(Color4(0.004f, 0.030f, 0.006f, 1f)) }) { card(5f, 5f, 0f, 0f, -1.6f) })
        h.world.addChild(ModelEntity(above.mesh, flat()).place(Vector3(0f, 0f, 0f)))
        ctx.root.addChild(ModelEntity(room.mesh, flat()).place(Vector3(0f, 0f, 0f)))
        fun fog() = Shaders.params("Puff") { set("Vein", Color4(0.45f, 1f, 0.12f, 1f)); set("VeinGain", 0.7f); set("Drift", 0.10f) }?.material
        fog()?.let { h.world.addChild(ModelEntity(deep.mesh, it).place(Vector3(0f, 0f, 0f))) }
        fog()?.let { m -> ctx.root.addChild(ModelEntity(mist.mesh, m).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-24f)) }) }
        Shaders.params("Spark") { set("Core", 0.15f) }?.material?.let { m -> ctx.root.addChild(ModelEntity(glow.mesh, m).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-23f)) }) }
        ctx.scope.launch {
            val wood = withContext(Dispatchers.IO) { runCatching { TextureResource.load("breach/plank.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
                .onFailure { Log.w(Kit.TAG, "tentacles: no plank ($it)") }.getOrNull()
            fun lit(k: Float) = UnlitMaterial.create().apply { wood?.let { setBaseColorTexture(it) }; setBaseColor(Color4(k * 0.62f, k, k * 0.52f, 1f)); setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false) }
            val rnd = kotlin.random.Random(77); val splinters = MeshBuilder()
            // Made for a hole twice as wide as this.
            val rim = Entity().place(Vector3(0f, 0f, 0f), scale = 0.5f)
            rim.addChild(meshEntity("tentacles-boards", lit(0.55f)) { tornBoards(this, splinters, rnd, -0.03f, 0.06f, 0.17f, false) }.place(Vector3(0f, 0f, 0f)))
            rim.addChild(meshEntity("tentacles-joists", lit(0.30f)) { tornBoards(this, splinters, rnd, -0.12f, 0.20f, 0.46f, true) }.place(Vector3(0f, 0f, 0f)))
            rim.addChild(meshEntity("tentacles-splinters", lit(0.90f), splinters).place(Vector3(0f, 0f, 0f)))
            h.world.addChild(rim)
        }
    }

    override fun perform(b: Beat): Boolean {
        if (b.what != "tentacles") return false
        clear(); make2()
        many = if (gentle()) 3 else ARMS
        val top = runCatching { ctx.walls.ceiling(ctx.root) }.getOrNull() ?: 2.4f
        yaw = table.yaw
        at = table.world(Vector3(0.16f, 0f, -0.95f)).let { Vector3(it.x, ctx.floor + top, it.z) }
        hole?.root?.move(at, yawQuat(yaw) * Quat(X_AXIS, PI.toFloat() / 2)); hole?.open()
        t = 0f; drop.fill(-9f); spill = 0f
        around.play("bend", at, if (gentle()) 0.5f else 1f)
        Log.i(Kit.TAG, "tentacles: $many out of the ceiling, %.2f m up".format(top))
        return true
    }

    override fun clear() { t = -1f; dark.level = 0f; hole?.let { it.close(); it.root.move(PARKED) } }

    /** Where arm [i]'s end wants to be [s] seconds in, into [out]. */
    private fun goal(i: Int, s: Float, out: FloatArray) {
        val soft = gentle()
        if (i == 0 && !soft) {
            // To the face, a little under the eyes, and there it wavers.
            val dx = at.x - ctx.eye.x; val dz = at.z - ctx.eye.z; val d = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
            val near = 1.15f + (NEAR - 1.15f) * smooth((s - 4.2f) / 2.2f)
            out[0] = ctx.eye.x + dx / d * near + 0.05f * sin(s * 1.9f); out[1] = ctx.eye.y - 0.06f + 0.05f * sin(s * 2.7f + 1f); out[2] = ctx.eye.z + dz / d * near + 0.05f * cos(s * 1.6f)
            return
        }
        val g = GOALS[i]
        // One pats the table: up and down, and on a little.
        val pat = if (i == 1) 0.10f * maxOf(0f, sin(s * 3.1f)) else 0.06f * sin(s * 1.3f + i)
        val p = table.world(Vector3(g[0] + 0.11f * sin(s * 0.8f + i * 2f), g[1] + pat + if (soft) 0.35f else 0f, g[2] + 0.09f * cos(s * 0.7f + i)))
        out[0] = p.x; out[1] = p.y; out[2] = p.z
    }

    private val end = FloatArray(3)
    private val path = FloatArray((SEGS + 1) * 3)
    private val wide = FloatArray(SEGS + 1)
    private val inner = FloatArray((INNER + 1) * 3)
    private val innerWide = FloatArray(INNER + 1)

    override fun update(dt: Float) {
        hole?.update(dt)
        if (t < 0f) { if (!blank) { for (d in listOf(room, above, deep, mist, glow)) { d.begin(); d.end() }; blank = true }; return }
        val was = t; t += dt; blank = false
        fun cue(at: Float) = was < at && t >= at
        val loud = if (gentle()) 0.45f else 1f
        val leave = if (gentle()) 2.6f else 0.42f
        if (cue(0.5f)) around.play("walls", at, 0.7f * loud)
        // What they belong to, up in the hole; the arms themselves, coming down with them; and later the one at the face.
        if (cue(0.9f)) around.play("gurgle", at, loud)
        if (cue(1.4f)) around.play("slime", at, loud, table.world(Vector3(-0.35f, 0.35f, -0.35f)))
        if (cue(4.6f)) around.play("taps", table.world(Vector3(GOALS[1][0], 0f, GOALS[1][2])), 0.8f * loud)
        if (cue(3.6f)) around.follow("slime", 0.9f * loud) { Vector3(end[0], end[1], end[2]) }
        if (cue(6.2f) && !gentle()) around.follow("wet", 1f) { Vector3(end[0], end[1], end[2]) }
        if (cue(GO)) around.play("slurp", table.world(Vector3(0f, 0.4f, -0.4f)), loud, at)
        if (cue(GO + leave)) { hole?.close(); around.play("bang", at, 0.7f * loud) }
        dark.follow(ctx.eye); dark.level = (if (gentle()) 0.42f else 0.62f) * smooth(t / 1.6f) * (1f - smooth((t - GO - leave) / 1.4f))
        if (t > GO + leave + 1.6f) { Log.i(Kit.TAG, "tentacles: gone"); clear(); return }

        room.begin(); above.begin(); glow.begin()
        val lively = smooth((t - 0.9f) / 2f) * (1f - smooth((t - GO - leave * 0.5f) / 1.2f))
        fog(smooth((t - 0.15f) / 1.4f) * (1f - smooth((t - GO - leave * 0.6f) / 1.7f)))
        // Their light on the table under them, and on the ceiling round the hole.
        val beat = 0.85f + 0.15f * sin(t * 2.3f)
        val low = table.world(Vector3(0.08f, 0.007f, -0.22f))
        glow.color(0.05f, 0.34f, 0.03f, 0.36f * lively * beat); glow.mote(low.x, low.y, low.z, 1.5f, low.x + 0.01f, low.y + 9f, low.z)
        glow.color(0.07f, 0.45f, 0.04f, 0.60f * lively * beat); glow.mote(at.x, at.y - 0.012f, at.z, 2.5f, at.x + 0.01f, at.y - 9f, at.z)
        val c = cos(yaw); val s = sin(yaw)
        for (i in many - 1 downTo 0) {
            val out = smooth((t - 1.1f - 0.45f * ((i * 3) % ARMS) * 0.6f) / 2.8f) * (1f - smooth((t - GO - 0.03f * i) / leave).let { it * it })
            if (out <= 0.004f) continue
            val a = TAU * i / ARMS + 0.5f; val r = RADIUS * 0.50f
            val bx = cos(a) * r; val by = sin(a) * r
            val x0 = at.x + bx * c + by * s; val z0 = at.z - bx * s + by * c; val y0 = at.y
            goal(i, t, end)
            val fat = FAT * (1f - 0.09f * (i % 3))
            curve(i, x0, y0, z0, out, fat)
            // The light of the table comes from below and from the player's side.
            room.lamp(table.at.x, table.at.y + 0.35f, table.at.z, ctx.eye)
            room.arm(path, wide, SEGS, ctx.eye, t, i, SUCKERS, y0)
            for (k in 1..SEGS step 2) {
                val u = along(k); val g = pulse(u, t, i); val o = k * 3
                glow.color(0.09f, 0.62f, 0.05f, (0.16f + 0.34f * g) * out)
                glow.mote(path[o], path[o + 1], path[o + 2], wide[k] * 6.5f + 0.03f, ctx.eye.x, ctx.eye.y, ctx.eye.z)
            }
            if (i == nextDrop % many && out > 0.7f && t < GO) { spill += dt; if (spill > 0.34f) { spill = 0f; let(path, (SEGS * (0.45f + 0.5f * hash(nextDrop))).toInt()) } }
            // The rest of it, up in the hole: seen only through that.
            for (k in 0..INNER) {
                val u = k / INNER.toFloat()
                inner[k * 3] = bx * (1f + 0.5f * u) + 0.05f * sin(t * 1.7f + i + u * 4f) * u; inner[k * 3 + 1] = by * (1f + 0.5f * u) + 0.05f * cos(t * 1.4f + i * 2f + u * 3f) * u; inner[k * 3 + 2] = 0.01f - 0.85f * u
                innerWide[k] = wide[0] * (1f + 0.35f * u)
            }
            above.lamp(0f, 0f, 1.2f, LOW)
            above.arm(inner, innerWide, INNER, LOW, t, i, 0, 0f, 0.75f)
        }
        drops(dt)
        room.end(); above.end(); glow.end()
    }

    /** Mist: thick and slow up in the hole; out of it, creeping away under the ceiling, and sinking down among the arms. */
    private fun fog(k: Float) {
        deep.begin(); deep.eye(LOW)
        for (n in 0 until DEEP) {
            val a = n * 2.4f + t * 0.16f * (if (n % 2 == 0) 1f else -1f); val r = RADIUS * 0.85f * hash(n + 3)
            deep.color(0.05f, 0.42f, 0.05f, 1f * k); deep.puff(cos(a) * r, sin(a) * r, -0.16f - 0.07f * n, 0.55f + 0.05f * n, hash(n) * 9f, 0.1f, a * 0.5f)
        }
        deep.end()
        mist.begin(); mist.eye(ctx.eye)
        for (n in 0 until MIST) {
            val f = (t / 5.5f + hash(n + 20)).let { it - floor(it) }; val a = n * 2.4f + 0.5f * f; val fade = smooth(f * 5f) * (1f - f) * k
            if (n % 3 != 0) {
                val r = RADIUS * 0.6f + 1.15f * f
                mist.color(0.07f, 0.46f, 0.06f, 0.95f * fade); mist.puff(at.x + cos(a) * r, at.y - 0.07f - 0.12f * f - 0.05f * hash(n), at.z + sin(a) * r, 0.42f + 0.55f * f, hash(n) * 9f, 0.1f + 0.5f * f, a + f)
            } else {
                val r = 0.22f + 0.25f * f
                mist.color(0.06f, 0.40f, 0.05f, 0.80f * fade); mist.puff(at.x + cos(a) * r, at.y - 0.1f - 1.5f * f, at.z + sin(a) * r, 0.32f + 0.40f * f, hash(n) * 9f, 0.15f + 0.6f * f, a + f)
            }
        }
        mist.end()
    }

    /** A drop comes off arm [p] at its joint [k]. */
    private fun let(p: FloatArray, k: Int) { val o = nextDrop++ % DROPS * 5; for (e in 0..2) drop[o + e] = p[k * 3 + e]; drop[o + 3] = 0f; drop[o + 4] = -1f }

    private fun drops(dt: Float) {
        for (n in 0 until DROPS) {
            val o = n * 5; if (drop[o + 4] < -2f) continue
            if (drop[o + 4] < 0f) {
                drop[o + 3] += 7f * dt; drop[o + 1] -= drop[o + 3] * dt
                val l = table.local(Vector3(drop[o], drop[o + 1], drop[o + 2]))
                val top = abs(l.x) < 0.62f && abs(l.z) < 0.42f && l.y > -0.15f
                if (top && l.y <= 0.008f || drop[o + 1] <= ctx.floor + 0.01f) { drop[o + 1] = if (top) table.at.y + 0.009f else ctx.floor + 0.01f; drop[o + 4] = 0f }
                glow.color(0.40f, 1f, 0.18f, 1f); glow.mote(drop[o], drop[o + 1], drop[o + 2], 0.017f, ctx.eye.x, ctx.eye.y, ctx.eye.z)
            } else {
                // Where it struck it spreads, and goes out.
                drop[o + 4] += dt; val s = drop[o + 4]; if (s > 2.2f) { drop[o + 4] = -9f; continue }
                glow.color(0.22f, 0.95f, 0.10f, 0.9f * (1f - s / 2.2f)); glow.mote(drop[o], drop[o + 1], drop[o + 2], 0.05f + 0.09f * smooth(s / 0.35f), drop[o] + 0.01f, drop[o + 1] + 9f, drop[o + 2])
            }
        }
    }

    /** Arm [i]'s middle line from its root to as far as it has come, [out] 0..1, with waves running down it and a curl at the end. */
    private fun curve(i: Int, x0: Float, y0: Float, z0: Float, out: Float, fat: Float) {
        val tx = x0 + (end[0] - x0) * out; val ty = y0 + (end[1] - y0) * out - 0.12f * sin(PI.toFloat() * out); val tz = z0 + (end[2] - z0) * out
        val drop = (y0 - ty).coerceAtLeast(0.05f); val far = sqrt((tx - x0) * (tx - x0) + (tz - z0) * (tz - z0))
        // Down out of the hole, under where it is going, and up to it from below.
        val ax = x0; val ay = y0 - 0.62f * drop; val az = z0
        val bx = tx + (x0 - tx) * 0.62f; val by = ty - 0.16f * far * out; val bz = tz + (z0 - tz) * 0.62f
        val turn = if (i % 2 == 0) 1f else -1f
        for (k in 0..SEGS) {
            val u = along(k); val v = 1f - u
            val p = v * v * v; val q = 3 * v * v * u; val w = 3 * v * u * u; val e = u * u * u
            val sway = 0.085f * out * sin(PI.toFloat() * u.pow(0.8f)); val ph = t * 2.1f - u * 7.5f + i * 1.9f
            // The last part winds round, tighter and tighter.
            val h = ((u - 0.62f) / 0.38f).coerceAtLeast(0f); val curl = 0.085f * h * out; val ca = h * h * (5.6f + 0.9f * sin(t * 1.7f + i))
            path[k * 3] = p * x0 + q * ax + w * bx + e * tx + sway * sin(ph) + curl * sin(ca) * turn
            path[k * 3 + 1] = p * y0 + q * ay + w * by + e * ty + 0.4f * sway * cos(ph * 0.8f) + curl * (1f - cos(ca))
            path[k * 3 + 2] = p * z0 + q * az + w * bz + e * tz + sway * cos(ph * 0.9f + 1f)
            wide[k] = (0.0055f + (fat - 0.0055f) * v.pow(0.85f)) * (1f + 0.07f * sin(u * 16f - t * 4f + i)) * (0.55f + 0.45f * out)
        }
    }

    /** Round, tapering limbs drawn segment by segment, each corner lit by hand: the material only shows the colour it is given. */
    private class Arms(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, SIDES, centre, half, name) {
        private var lx = 0f; private var ly = 0f; private var lz = 0f
        private var ex = 0f; private var ey = 0f; private var ez = 0f
        /** Two rings of corners: place, and colour. */
        private var ring = FloatArray(SIDES * 6); private var last = FloatArray(SIDES * 6)

        fun lamp(x: Float, y: Float, z: Float, eye: Vector3) { lx = x; ly = y; lz = z; ex = eye.x; ey = eye.y; ez = eye.z }

        private fun corner(v: Int, a: FloatArray, k: Int) { val o = k * 6; color(a[o + 3], a[o + 4], a[o + 5]); put(v, a[o], a[o + 1], a[o + 2]) }

        /** Light on a corner at (x, y, z) that faces (nx, ny, nz): soft all round, and a wet shine toward the eye. */
        private var shine = 0f
        private fun light(x: Float, y: Float, z: Float, nx: Float, ny: Float, nz: Float): Float {
            var dx = lx - x; var dy = ly - y; var dz = lz - z; var d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.01f); dx /= d; dy /= d; dz /= d
            var vx = ex - x; var vy = ey - y; var vz = ez - z; val e = sqrt(vx * vx + vy * vy + vz * vz).coerceAtLeast(0.01f); vx /= e; vy /= e; vz /= e
            val hx = dx + vx; val hy = dy + vy + 0.5f; val hz = dz + vz; val h = sqrt(hx * hx + hy * hy + hz * hz).coerceAtLeast(0.01f)
            shine = ((nx * hx + ny * hy + nz * hz) / h).coerceAtLeast(0f).pow(38)
            return 0.20f + 0.80f * (0.35f + 0.65f * (nx * dx + ny * dy + nz * dz)).coerceAtLeast(0f)
        }

        /**
         * Along [p], [segs] pieces of it, [wide] at each joint. Its pale side, with [suckers] in two rows, is turned to [toward].
         * It is dark near the height [top], where it comes out of the hole; [k] dims the whole.
         */
        fun arm(p: FloatArray, wide: FloatArray, segs: Int, toward: Vector3, t: Float, seed: Int, suckers: Int, top: Float, k: Float = 1f) {
            var next = 0
            for (i in 0..segs) {
                val o = i * 3; val x = p[o]; val y = p[o + 1]; val z = p[o + 2]
                val f = minOf(i + 1, segs) * 3; val g = maxOf(i - 1, 0) * 3
                var dx = p[f] - p[g]; var dy = p[f + 1] - p[g + 1]; var dz = p[f + 2] - p[g + 2]
                val d = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(1e-5f); dx /= d; dy /= d; dz /= d
                // The side toward the player, square to the way it runs; and the third way.
                var ux = toward.x - x; var uy = toward.y - y; var uz = toward.z - z; val q = ux * dx + uy * dy + uz * dz
                // Seen end on there is no such side: a little of straight down settles it.
                ux -= q * dx; uy -= q * dy + 0.12f; uz -= q * dz; val q2 = ux * dx + uy * dy + uz * dz; ux -= q2 * dx; uy -= q2 * dy; uz -= q2 * dz
                val ul = sqrt(ux * ux + uy * uy + uz * uz).coerceAtLeast(1e-5f); ux /= ul; uy /= ul; uz /= ul
                val sx = dy * uz - dz * uy; val sy = dz * ux - dx * uz; val sz = dx * uy - dy * ux
                val u = if (suckers > 0) along(i) else i / segs.toFloat(); val r0 = wide[i]
                // What shines from inside is not dimmed by the dark of the hole.
                val fire = k * if (suckers > 0) pulse(u, t, seed) else 0.35f; val own = k * if (suckers > 0) 1f else 0.6f
                val dim = k * if (suckers > 0) 0.10f + 0.90f * smooth((top - y) / 0.35f) else 1f - 0.85f * u
                for (j in 0 until SIDES) {
                    val a = TAU * j / SIDES; val ca = cos(a); val sa = sin(a)
                    val nx = ux * ca + sx * sa; val ny = uy * ca + sy * sa; val nz = uz * ca + sz * sa
                    // Lumpy on the back, smooth under, and drawn in at every few joints as if it were pulling itself along.
                    val r = r0 * (1f + (0.10f * sin(u * 47f + a * 4f + seed) + 0.07f * sin(u * 83f - a * 5f)) * (0.55f - 0.45f * ca) + 0.05f * sin(u * 60f - t * 3f))
                    val vx = x + nx * r; val vy = y + ny * r; val vz = z + nz * r
                    val l = light(vx, vy, vz, nx, ny, nz)
                    // Bruised above, pale under; blotched, and the blotches move.
                    val pale = smooth((ca - 0.30f) / 0.6f); val spot = 0.62f + 0.38f * sin(u * 31f + a * 3f + seed * 5f + t * 0.4f) * sin(u * 13f - a * 2f)
                    val c = j * 6
                    ring[c] = vx; ring[c + 1] = vy; ring[c + 2] = vz
                    // Black-green skin, and veins of light under it that crawl.
                    val vein = (1f - abs(sin(u * 21f + 1.7f * sin(a + seed) + t * 0.5f) + 0.5f * sin(a * 2f - u * 34f + seed))).coerceAtLeast(0f).let { it * it * it }
                    val e = own * (0.022f + 0.045f * pale + 0.80f * vein * (0.30f + 0.70f * fire) + 0.15f * fire)
                    ring[c + 3] = dim * (l * l * spot * (0.012f + 0.030f * pale) + 0.42f * shine) + e * (0.10f + 0.34f * fire)
                    ring[c + 4] = dim * (l * l * spot * (0.040f + 0.090f * pale) + 0.75f * shine) + e * 0.95f
                    ring[c + 5] = dim * (l * l * spot * (0.014f + 0.024f * pale) + 0.38f * shine) + e * 0.07f
                }
                if (i > 0 && n < cap) {
                    val v = n * SIDES * 4
                    for (j in 0 until SIDES) { val m = (j + 1) % SIDES; corner(v + j * 4, last, j); corner(v + j * 4 + 1, last, m); corner(v + j * 4 + 2, ring, m); corner(v + j * 4 + 3, ring, j) }
                    n++
                }
                val w = last; last = ring; ring = w
                // Two rows of suckers, larger toward the root, none at the very root or tip.
                if (suckers > 0 && i in 2 until segs && next < suckers) for (side in 0..1) {
                    if (n >= cap || next >= suckers) break
                    next++
                    val sa = (if (side == 0) 0.42f else -0.42f); val off = if (side == 0) 0f else 0.5f
                    val cx = ux * cos(sa) + sx * sin(sa); val cy = uy * cos(sa) + sy * sin(sa); val cz = uz * cos(sa) + sz * sin(sa)
                    // Across the sucker: along the arm, and square to that.
                    val wx = dy * cz - dz * cy; val wy = dz * cx - dx * cz; val wz = dx * cy - dy * cx
                    val step = off * d * 0.5f; val mx = x + dx * step + cx * r0 * 1.07f; val my = y + dy * step + cy * r0 * 1.07f; val mz = z + dz * step + cz * r0 * 1.07f
                    val big = r0 * 0.47f * (1f + 0.12f * sin(t * 3f + i + side * 2f)); val l = light(mx, my, mz, cx, cy, cz) * dim
                    val v = n * SIDES * 4
                    for (j in 0 until SIDES) {
                        // From the lip in to the dark middle, which lies a little deeper.
                        for (e in 0..1) {
                            val a = TAU * (j + e) / SIDES; val h = cos(a) * big; val b = sin(a) * big
                            color(0.10f * l + 0.3f * shine * dim + own * (0.20f + 0.36f * fire), 0.20f * l + 0.4f * shine * dim + own * (0.55f + 0.45f * fire), 0.06f * l + 0.2f * shine * dim + own * (0.05f + 0.10f * fire))
                            put(v + j * 4 + e, mx + dx * h + wx * b, my + dy * h + wy * b, mz + dz * h + wz * b)
                            color(0.02f * own, (0.09f + 0.12f * fire) * own, 0.02f * own)
                            put(v + j * 4 + 3 - e, mx + dx * h * 0.30f + wx * b * 0.30f, my + dy * h * 0.30f + wy * b * 0.30f, mz + dz * h * 0.30f + wz * b * 0.30f)
                        }
                    }
                    n++
                    // The hole in the middle of it.
                    if (n < cap) {
                        val v2 = n * SIDES * 4; color(0.003f * own, 0.020f * own, 0.004f * own)
                        for (j in 0 until SIDES) for (e in 0..3) {
                            val a = TAU * (j + if (e == 1) 1 else 0) / SIDES; val h = if (e < 2) 0.31f * big else 0f
                            put(v2 + j * 4 + e, mx + dx * cos(a) * h + wx * sin(a) * h, my + dy * cos(a) * h + wy * sin(a) * h, mz + dz * cos(a) * h + wz * sin(a) * h)
                        }
                        n++
                    }
                }
            }
        }
    }

    private companion object {
        const val ARMS = 6
        const val SEGS = 26
        const val INNER = 5
        const val SIDES = 9
        /** Suckers to an arm; each is two shapes, a lip and a middle. */
        const val SUCKERS = 44
        const val DEEP = 9
        const val MIST = 30
        const val DROPS = 12
        const val RADIUS = 0.44f
        /** How thick an arm is at its root (half across), and how near the face the first one stops. */
        const val FAT = 0.062f
        const val NEAR = 0.46f
        /** When they go. */
        const val GO = 9.0f
        /** How far along the arm joint [k] of [SEGS] is: closer together toward the tip, which curls. */
        fun along(k: Int) = 1f - (1f - k / SEGS.toFloat()).pow(1.4f)
        /** The light that runs down arm [i], at [u] of its length, 0..1. Slow: it swells, it does not flash. */
        fun pulse(u: Float, t: Float, i: Int): Float = (0.5f + 0.5f * sin(u * 9f - t * 2.6f + i * 1.9f)).let { it * it * it }
        fun hash(n: Int): Float = (sin(n * 12.9898f + 4.1f) * 43758.547f).let { it - floor(it) }
        val LOW = Vector3(0f, 0f, 1.4f)
        /** Where each of the others feels about, on the table's own axes. The first is the player's. */
        val GOALS = arrayOf(floatArrayOf(0f, 0.4f, 0.2f), floatArrayOf(0.30f, 0.03f, -0.14f), floatArrayOf(-0.52f, 0.42f, -0.42f), floatArrayOf(0.62f, 0.30f, -0.55f), floatArrayOf(-0.24f, 0.75f, -0.62f), floatArrayOf(0.34f, 0.62f, -0.85f))
    }
}
