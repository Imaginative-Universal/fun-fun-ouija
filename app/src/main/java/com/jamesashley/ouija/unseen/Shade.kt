package com.jamesashley.ouija.unseen

import com.jamesashley.ouija.core.Apparition
import com.jamesashley.ouija.core.Periphery
import com.jamesashley.ouija.core.SightRule
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.basis
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan
import kotlin.random.Random

/**
 * Something black that crawls over the walls at the edge of sight: boiling smoke with a front and a wake, and rags that
 * whip out of it and are drawn back. It creeps while nobody looks and is still when somebody does; what may not be looked
 * at pours away up the wall instead. The body is Arcana Lab's Umbra (apps/umbra, Body.kt), cut down to what is needed
 * here. In place of its lightning a dull ember swells and dies inside it, at least [REST] seconds apart: no strobing.
 *
 * [reach]: metres to the wall along a heading. [clear]: a heading moved off Koko. [look]: the line of sight.
 */
class Shade(private val ctx: SceneContext, private val reach: (Float) -> Float, private val clear: (Float) -> Float, private val look: () -> Vector3) {
    private val c = Vector3(0f, 1.4f, 0f)
    private val half = Vector3(5f, 3.5f, 5f)
    private val deep = Puffs(2 + DEEP, c, half, "shade-deep")
    private val glow = Puffs(2, c, half, "shade-glow")
    private val rags = Ribbons(STREAMS * (LONG - 1) + RAGS * (SHORT - 1), c, half, "shade-rags")
    private val bill = Puffs(SKIN + FLECKS, c, half, "shade-bill")

    var life: Apparition? = null
        private set
    var gentle = false
    private var rule = SightRule.SHY
    private var size = 1f
    private var mass = 0f
    private var leaving = false
    /** Where on the walls it is and is going: a heading and a height, both seen from the player. */
    private var a = 0f; private var e = 0.2f
    private var goA = 0f; private var goE = 0.2f
    private var wait = 0f
    private var walls = 2.4f
    private var feel = 0f
    private val rnd = Random(System.nanoTime())
    private val sp = FloatArray(N * 3)
    private val q = FloatArray(3)
    private val pts = FloatArray(LONG * 3)
    private var at = Vector3(0f, -100f, 0f)
    private var last = at
    private var back = Vector3(0f, 1f, 0f)
    private var clock = 0f
    private var eye = Vector3(0f, 1.6f, 0f)
    private var ember = 9f
    private var emberAt = 0.3f
    private var load = 0f
    private var thrift = 1f
    private var blank = true

    val busy get() = life != null || leaving
    /** The middle of it. */
    val middle get() = Vector3(sp[6], sp[7], sp[8])
    private val r get() = 0.34f * size * (0.35f + 0.65f * mass)

    init {
        fun dyn(m: MeshResource, mat: Material?, sort: Float) { if (mat != null) ctx.root.addChild(ModelEntity(m, mat).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(sort)) }) }
        dyn(deep.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.08f); set("Gain", 1.3f) }?.material, -38f)
        dyn(glow.mesh, Shaders.params("Puff") { set("Vein", Color4(1f, 0.30f, 0.24f, 1f)); set("VeinGain", 0f); set("Drift", 0.2f); set("Scale", 0.7f) }?.material, -37f)
        dyn(rags.mesh, Shaders.params("Flow") { set("Speed", 0.25f); set("Scale", 2.2f); set("Warp", 0.6f); set("Core", 0f); set("Gain", 1.6f) }?.material, -36f)
        dyn(bill.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.14f); set("Scale", 0.55f); set("Gain", 1.15f) }?.material, -35f)
    }

    /** Comes at [heading], [big] 1 for a body about a metre long. */
    fun bring(heading: Float, rule: SightRule, big: Float) {
        this.rule = rule; size = big; mass = 0f; leaving = false
        a = heading; e = 0.55f; goA = a; goE = 0.15f + 0.3f * rnd.nextFloat(); wait = 1.5f; feel = 0f; walls = reach(a); ember = 0f
        life = Apparition("shade", rule, walls, if (rule == SightRule.SHY) 22f else 30f)
        at = spot(); last = at
        for (j in 0 until N) { sp[j * 3] = at.x; sp[j * 3 + 1] = at.y + 0.02f * j; sp[j * 3 + 2] = at.z }
    }

    fun clear() { life = null; leaving = false; mass = 0f }

    /** Its place just off the wall, or under the ceiling where the line runs into that first. */
    private fun spot(): Vector3 {
        var d = min(walls, life?.distance?.takeIf { rule == SightRule.STALK } ?: walls) - 0.28f * size
        val top = ctx.floor + CEILING - 0.22f * size
        if (e > 0.05f && ctx.eye.y + tan(e) * d > top) d = (top - ctx.eye.y) / tan(e)
        d = d.coerceAtLeast(NEAR)
        return Vector3(ctx.eye.x - sin(a) * d, min(top, ctx.eye.y + tan(e) * d), ctx.eye.z - cos(a) * d)
    }

    private fun turn(from: Float, to: Float): Float { val d = to - from; return d - TAU * floor(d / TAU + 0.5f) }

    /** One frame; [deg]: its angle from the line of sight. True when it has just drawn nearer. */
    fun update(dt: Float, deg: Float): Boolean {
        var nearer = false
        val l = life
        if (l != null) {
            val was = l.steps
            l.update(dt, deg)
            nearer = l.steps != was
            if (l.gone || rule == SightRule.SHY && l.caught) { life = null; leaving = mass > 0.02f }
        }
        if (life == null && !leaving) { if (!blank) draw(); blank = true; return false }
        blank = false
        move(dt, deg)
        step(dt)
        draw()
        if (leaving && mass <= 0.02f) { leaving = false; mass = 0f }
        return nearer
    }

    private fun move(dt: Float, deg: Float) {
        val l = life
        feel -= dt
        if (feel <= 0f) { feel = 0.25f; walls += (reach(a) - walls) * 0.5f }
        if (leaving) {
            // Up the wall and off, away from the eyes.
            val g = look(); val away = if (turn(atan2(-g.x, -g.z), a) < 0f) -1f else 1f
            a += away * 0.9f * dt; e = min(1.1f, e + 0.8f * dt)
            mass = (mass - dt / 0.9f).coerceAtLeast(0f)
        } else if (l != null) {
            mass += (l.opacity - mass).coerceIn(-1.2f * dt, 0.6f * dt)
            // Looked at, it is still. What is shy has not been seen yet, and need not be.
            if (rule == SightRule.SHY || deg > Periphery.LOOKED) {
                wait -= dt
                if (wait <= 0f) {
                    wait = 1.2f + 2.2f * rnd.nextFloat()
                    val g = look(); val mid = atan2(-g.x, -g.z); val side = if (turn(mid, a) < 0f) -1f else 1f
                    goA = clear(mid + side * (if (rule == SightRule.SHY) 0.92f + 0.25f * rnd.nextFloat() else 0.45f + 0.8f * rnd.nextFloat()))
                    goE = if (rnd.nextFloat() < 0.3f) 0.75f else -0.12f + 0.5f * rnd.nextFloat()
                }
                // In short runs, as an insect goes.
                val run = 0.10f + 0.75f * smooth((sin(clock * 2.1f) + 0.2f) / 0.8f)
                a += turn(a, goA).coerceIn(-run * dt, run * dt); e += (goE - e).coerceIn(-0.5f * run * dt, 0.5f * run * dt)
            }
        }
        val to = spot()
        at = at + (to - at) * min(1f, dt * 5f)
    }

    // ---- the body -------------------------------------------------------------------------------------------------

    private fun step(dt: Float) {
        eye = ctx.eye
        clock += dt * 0.95f; ember += dt
        if (!gentle && ember > REST + 2f * emberAt && mass > 0.6f) { ember = 0f; emberAt = rnd.nextFloat() }
        val v = (at - last) * (1f / max(dt, 0.004f)); last = at
        val go = min(1f, v.len() / 0.35f)
        val idle = Vector3(0.75f * sin(clock * 0.23f + 0.8f), 0.5f + 0.2f * sin(clock * 0.31f), 0.2f * cos(clock * 0.19f))
        val want = (v.normalized() * -go + idle * (1f - 0.8f * go)).normalized()
        back = (back + (want - back) * min(1f, dt * 2.2f)).normalized()
        val swing = 0.30f * r
        sp[0] = at.x + swing * sin(clock * 1.1f); sp[1] = at.y + swing * 0.7f * sin(clock * 1.43f + 1f); sp[2] = at.z + swing * 0.5f * cos(clock * 0.9f)
        val l = 0.40f * r; val (u, w) = basis(back)
        for (j in 1 until N) {
            val o = j * 3; val x = sin(clock * 1.7f - j * 0.85f) * 0.55f * l; val y = cos(clock * 1.3f - j * 0.7f) * 0.45f * l; val k = min(1f, dt * (4.5f - 0.35f * j))
            sp[o] += (sp[o - 3] + back.x * l + u.x * x + w.x * y - sp[o]) * k
            sp[o + 1] += (sp[o - 2] + back.y * l + u.y * x + w.y * y - sp[o + 1]) * k
            sp[o + 2] += (sp[o - 1] + back.z * l + u.z * x + w.z * y - sp[o + 2]) * k
            val dx = sp[o] - sp[o - 3]; val dy = sp[o + 1] - sp[o - 2]; val dz = sp[o + 2] - sp[o - 1]; val d = sqrt(dx * dx + dy * dy + dz * dz); val most = 1.7f * l
            if (d > most && d > 1e-5f) { val m = most / d; sp[o] = sp[o - 3] + dx * m; sp[o + 1] = sp[o - 2] + dy * m; sp[o + 2] = sp[o - 1] + dz * m }
        }
    }

    /** The place [k] (0 front, 1 tail, and a little beyond) along the spine, into [q]. */
    private fun spine(k: Float) {
        val x = k.coerceIn(0f, 1f) * (N - 1); val i = min(N - 2, x.toInt()); val t = x - i; val over = max(0f, k - 1f) * (N - 1)
        for (n in 0..2) {
            val p1 = sp[i * 3 + n]; val p2 = sp[i * 3 + 3 + n]
            val p0 = if (i > 0) sp[i * 3 - 3 + n] else 2f * p1 - p2; val p3 = if (i < N - 2) sp[i * 3 + 6 + n] else 2f * p2 - p1
            q[n] = 0.5f * (2f * p1 + (p2 - p0) * t + (2f * p0 - 5f * p1 + 4f * p2 - p3) * t * t + (3f * p1 - p0 - 3f * p2 + p3) * t * t * t) + over * (p2 - p1)
        }
    }
    private fun thick(k: Float) = smooth((k + 0.24f) / 0.42f) * (1f - 0.66f * k)

    /** One puff, held to what may be spent on see-through quads. */
    private fun puff(into: Puffs, x: Float, y: Float, z: Float, s0: Float, seed: Float, age: Float, spin: Float) {
        val s = s0 * thrift; val fx = x - eye.x; val fy = y - eye.y; val fz = z - eye.z
        load += s * s / (fx * fx + fy * fy + fz * fz).coerceAtLeast(0.09f)
        into.puff(x, y, z, s, seed, age.coerceIn(0f, 1f), spin)
    }

    private fun draw() {
        val whole = load / (thrift * thrift)
        thrift += (min(1f, sqrt(BUDGET / max(0.01f, whole))) - thrift) * 0.1f; load = 0f
        for (d in listOf(deep, glow, bill)) { d.eye(ctx.eye); d.begin() }
        rags.eye(ctx.eye); rags.begin()
        if (mass > 0.01f) { val on = smooth(mass * 2f); haze(on); boil(on); wake(on); whips(on); heat(on); flecks(on) }
        deep.end(); glow.end(); rags.end(); bill.end()
    }

    /** Paler air behind it: what the black is seen against in a dark room. */
    private fun haze(on: Float) {
        for (i in 0 until 2) {
            spine(0.15f + 0.45f * i); deep.color(0.110f, 0.120f, 0.145f, 0.22f * on)
            puff(deep, q[0], q[1] + 0.1f * r, q[2], r * (3.0f - 0.5f * i), 0.31f * i + 0.2f, 0.12f, clock * 0.12f * (if (i == 1) -1f else 1f) + i)
        }
    }

    /** Each puff is born in the middle, swells outward and breaks up, and is born somewhere else. */
    private fun boil(on: Float) {
        for (i in 0 until DEEP + SKIN) {
            val inner = i < DEEP; val ph = clock * (0.24f + 0.16f * hash(i, 3)) + hash(i, 5); val cyc = floor(ph).toInt(); val f = ph - cyc; val id = i * 31 + cyc * 7
            val k = hash(id, 1).pow(if (inner) 1.5f else 1.15f) * 0.95f; spine(k)
            val th = r * thick(k); val out = th * (0.08f + 0.80f * sqrt(f)) * (if (inner) 0.45f else 1.1f)
            val oy0 = hash(id, 2) * 2f - 1f; val an = hash(id, 4) * TAU; val ring = sqrt(1f - oy0 * oy0)
            var ox = cos(an) * ring; var oy = oy0; var oz = sin(an) * ring
            // Flat towards the player, as it lies against a wall.
            val tx = eye.x - q[0]; val ty = eye.y - q[1]; val tz = eye.z - q[2]; val td = max(0.1f, sqrt(tx * tx + ty * ty + tz * tz)); val m = 0.5f * (ox * tx + oy * ty + oz * tz) / td
            ox -= m * tx / td; oy -= m * ty / td; oz -= m * tz / td
            val drag = 0.5f * th * f
            val here = smooth(f * 5f) * (1f - smooth((f - 0.5f) / 0.5f)) * on
            val s = th * (if (inner) 1.75f + 0.5f * f else 1.0f + 0.95f * f) * (0.8f + 0.45f * hash(id, 6))
            val g = if (inner) 0.002f else 0.004f + 0.020f * hash(id, 7) * hash(id, 7)
            val layer = if (inner) deep else bill
            layer.color(g, g * 0.97f, g * 1.2f, (if (inner) 0.97f else 0.85f) * here)
            puff(layer, q[0] + ox * out + back.x * drag, q[1] + oy * out + back.y * drag, q[2] + oz * out + back.z * drag, s, hash(id, 8), 0.04f + 0.7f * f * f, (hash(id, 9) - 0.5f) * 2.4f * f + an)
        }
    }

    /** Long dark cloth lying along it and running out behind. */
    private fun wake(on: Float) {
        val (u, w) = basis(back)
        for (i in 0 until STREAMS) {
            val far = 0.95f + 0.45f * hash(i, 21)
            for (j in 0 until LONG) {
                val t = j / (LONG - 1f); val k = t * far; spine(k)
                val an = i * 1.256f + 3.2f * k + 0.8f * sin(i * 2.3f) - clock * (0.7f + 0.25f * hash(i, 22)); val rr = r * (thick(min(1f, k)) * (0.45f + 0.4f * hash(i, 23)) + 0.22f * t * t)
                val ca = cos(an) * rr; val sa = sin(an) * rr
                pts[j * 3] = q[0] + u.x * ca + w.x * sa; pts[j * 3 + 1] = q[1] + u.y * ca + w.y * sa; pts[j * 3 + 2] = q[2] + u.z * ca + w.z * sa
            }
            rags.color(0.003f, 0.003f, 0.005f, 0.92f * on)
            rags.ribbon(pts, LONG, (0.50f + 0.35f * hash(i, 24)) * r, 0.171f * i + 0.05f, u0 = clock * 0.03f, taper = CLOTH) { x -> min(1f, 0.10f + 0.62f * x * x) }
        }
    }

    /** Rags thrown out fast, curling as they go, and drawn back in. */
    private fun whips(on: Float) {
        for (i in 0 until RAGS) {
            val ph = clock * (0.30f + 0.28f * hash(i, 31)) + hash(i, 32); val cyc = floor(ph).toInt(); val f = ph - cyc; val id = i * 17 + cyc * 5
            val ext = if (f < 0.24f) smooth(f / 0.24f) else 1f - smooth((f - 0.24f) / 0.76f); if (ext < 0.03f) continue
            spine(0.8f * hash(id, 33)); val rx = q[0]; val ry = q[1]; val rz = q[2]
            val dy = hash(id, 34) * 2f - 1f; val an = hash(id, 35) * TAU; val ring = sqrt(1f - dy * dy)
            var d = Vector3(cos(an) * ring, dy, sin(an) * ring) + back * 0.7f
            val to = Vector3(eye.x - rx, eye.y - ry, eye.z - rz).normalized(); d = (d - to * (0.8f * (d.x * to.x + d.y * to.y + d.z * to.z))).normalized()
            val (u, w) = basis(d); val long = r * (1.1f + 1.0f * hash(id, 36)) * ext
            val way = if (hash(id, 37) < 0.5f) -1f else 1f; val curl = 0.8f + 1.8f * hash(id, 38)
            for (j in 0 until SHORT) {
                val t = j / (SHORT - 1f); val b = way * (curl * t * 3.1f + clock * 1.6f - 2.5f * t) + i; val m = long * 0.30f * t.pow(1.3f)
                pts[j * 3] = rx + d.x * long * t + (u.x * cos(b) + w.x * sin(b)) * m
                pts[j * 3 + 1] = ry + d.y * long * t + (u.y * cos(b) + w.y * sin(b)) * m
                pts[j * 3 + 2] = rz + d.z * long * t + (u.z * cos(b) + w.z * sin(b)) * m
            }
            rags.color(0.003f, 0.003f, 0.005f, 0.95f * on * min(1f, ext * 3f))
            rags.ribbon(pts, SHORT, r * (0.42f + 0.40f * hash(id, 39)), hash(id, 40), taper = CLOTH) { t -> min(1f, 0.06f + 0.25f * (1f - ext) + 0.6f * t * t) }
        }
    }

    /** The ember: a second and a half from dark to dark. */
    private fun heat(on: Float) {
        if (gentle || ember > 1.5f) return
        val k = sin(ember / 1.5f * 3.14159f).coerceAtLeast(0f) * on
        spine(0.05f + 0.5f * emberAt)
        glow.color(0.36f, 0.003f, 0.008f, 0.55f * k); puff(glow, q[0], q[1], q[2], 2.0f * r, emberAt, 0.02f, emberAt * 6f)
        glow.color(0.80f, 0.035f, 0.02f, 0.60f * k); puff(glow, q[0], q[1], q[2], 0.9f * r, emberAt + 0.3f, 0.05f, emberAt * 9f)
    }

    private fun flecks(on: Float) {
        for (i in 0 until FLECKS) {
            val ph = clock * (0.14f + 0.1f * hash(i, 51)) + hash(i, 52); val cyc = floor(ph).toInt(); val f = ph - cyc; val id = i * 13 + cyc * 3
            spine(hash(id, 53)); val an = hash(id, 54) * TAU + 0.8f * f; val rr = r * (0.8f + 0.9f * hash(id, 55) * f + 0.3f * f); val y = (hash(id, 56) - 0.4f) * 1.5f * r - 0.4f * r * f * f
            bill.color(0.004f, 0.004f, 0.006f, 0.9f * on * smooth(f * 6f) * (1f - smooth((f - 0.6f) / 0.4f)))
            puff(bill, q[0] + cos(an) * rr + back.x * r * f, q[1] + y, q[2] + sin(an) * rr * 0.6f + back.z * r * f, r * (0.07f + 0.12f * hash(id, 57)), hash(id, 58), 0.1f, clock * 0.4f + i)
        }
    }

    private companion object {
        const val N = 9
        const val DEEP = 9; const val SKIN = 11; const val FLECKS = 8
        const val STREAMS = 5; const val LONG = 22; const val RAGS = 8; const val SHORT = 16
        /** Metres from the eye it keeps, and how high a ceiling is taken to be. */
        const val NEAR = 1.1f; const val CEILING = 2.45f
        /** Seconds from one ember to the next, at the least. */
        const val REST = 3.5f
        /** See-through quads it may lay over the view, in steradians added up. */
        const val BUDGET = 2.2f
        val CLOTH = Ribbons.Along { k -> (0.45f + 0.55f * smooth(k * 3f)) * sqrt(max(0f, 1f - k)) }
        /** A steady random number in 0..1 for [i], of kind [k]. */
        fun hash(i: Int, k: Int): Float { val v = abs(sin(i * 1.2913f + k * 7.823f) * 4375.85f); return v - floor(v) }
    }
}
