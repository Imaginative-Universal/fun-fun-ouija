package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.core.Rings
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynQuads
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A mirror's surface that gives like water (Cocteau's Orphée; Carpenter's Prince of Darkness): rings run out from where
 * a finger goes through (core's [Rings], drawn by the Water graph), what stands in the mirror bends with them (its film is
 * a wet one: [bend]), and what is past the surface is gone.
 *
 * The player's hand is the camera's picture, not ours, and whatever we draw lies over it. So while a mirror is up a
 * window the shape of the hand is kept open in everything drawn ([veil], the Hide graph), but only for the part of it
 * this side of the glass: the rest is behind the mirror's picture. The system's own cut-out of the hands, which would lay
 * them over the mirror whole, is off meanwhile ([SceneContext.ownHands]).
 *
 * [frame]: the mirror's entity, x right, y up, z out of the glass; [local] and [world] go into its space and out of it;
 * [hw], [hh]: half its size; [inside]: whether (x, y), metres, is glass.
 */
class Water(private val ctx: SceneContext, frame: Entity, name: String, private val hw: Float, private val hh: Float, sort: Float,
            private val inside: (Float, Float) -> Boolean, private val local: (Vector3) -> Vector3, private val world: (Vector3) -> Vector3) {
    private val rings = Rings()
    private val skin = Shaders.params("Water")
    /** The glass itself, its uv in metres. */
    private val face = skin?.let { p -> meshEntity("$name-water", p.material) {
        fun rim(i: Int): Vector3 { val a = TAU * i / 64; var lo = 0f; var hi = hw + hh; repeat(14) { val m = (lo + hi) / 2; if (inside(cos(a) * m, sin(a) * m)) lo = m else hi = m }; return Vector3(cos(a) * lo, sin(a) * lo, 0f) }
        val o = Vector3(0f, 0f, 0f); val uo = Vector2(0f, 0f)
        for (i in 0 until 64 step 2) { val a = rim(i); val b = rim(i + 1); val c = rim(i + 2); quadUv(o, a, b, c, uo, Vector2(a.x, a.y), Vector2(b.x, b.y), Vector2(c.x, c.y)) }
    } }
    private val veil = DynQuads(80, Vector3(0f, 1.2f, 0f), Vector3(3f, 3f, 3f), "$name-hands")
    private val lastX = FloatArray(2 * BONES.size); private val lastY = FloatArray(2 * BONES.size); private val since = FloatArray(2 * BONES.size) { 9f }
    private var on = false
    /** Metres the deepest fingertip is past the surface; 0: none is. */
    var depth = 0f
        private set
    /** Goes up by one each time a hand goes in. */
    var dips = 0
        private set
    init {
        face?.let { frame.addChild(it.place(PARKED)); it.components.set(SortAsUIElementComponent(sort)) }
        Shaders.load("Hide")?.let { ctx.root.addChild(ModelEntity(veil.mesh, it).place(Vector3(0f, 0f, 0f))) }
    }

    fun update(dt: Float, up: Boolean) {
        if (!up && !on) return
        if (up != on) { on = up; ctx.ownHands = up; rings.clear(); face?.move(PARKED); depth = 0f; since.fill(9f) }
        veil.begin()
        if (up) {
            var deep = 0f
            for (k in 0..1) deep = maxOf(deep, hand(k, dt))
            if (deep > 0.006f && depth <= 0.006f) { dips++; Log.i(Kit.TAG, "water: a hand goes in, $dips") }
            else if (deep <= 0f && depth > 0f) Log.i(Kit.TAG, "water: and comes out")
            depth = deep
            rings.update(dt)
            face?.move(if (rings.calm) PARKED else Vector3(0f, 0f, 0.009f))
            skin?.let { tell(it) }
        }
        veil.end()
    }

    /** One hand: the window for what is before the glass, waves for where it goes through. How deep its fingertips are. */
    private fun hand(k: Int, dt: Float): Float {
        fun joint(j: Int) = ctx.jointPos[k * Joint.N + j]
        val wrist = joint(Joint.WRIST) ?: return 0f; val mid = joint(12) ?: return 0f
        var deep = 0f
        for ((i, b) in BONES.withIndex()) {
            val o = k * BONES.size + i
            val a = joint(b[0]) ?: continue; var c = joint(b[1]) ?: continue
            // The skin goes on a little past the last joint.
            if (b[1] in Joint.TIPS) c = Vector3(c.x + (c.x - a.x) * 0.3f, c.y + (c.y - a.y) * 0.3f, c.z + (c.z - a.z) * 0.3f)
            val la = local(a); val lc = local(c)
            strip(a, la.z, c, lc.z, RADII[i])
            since[o] += dt
            if (la.z > 0f == lc.z > 0f) { if (since[o] < 1f && b[1] in Joint.TIPS && lc.z > 0f) { stir(lastX[o], lastY[o], 0.55f); since[o] = 9f }; if (lc.z <= 0f && la.z <= 0f && inside(lc.x, lc.y)) deep = maxOf(deep, -lc.z); continue }
            val t = la.z / (la.z - lc.z); val x = la.x + (lc.x - la.x) * t; val y = la.y + (lc.y - la.y) * t
            if (!inside(x, y)) continue
            deep = maxOf(deep, maxOf(-la.z, -lc.z))
            val moved = hypot(x - lastX[o], y - lastY[o])
            // Going in, moving about, and only being there: the pulse alone is enough to stir it.
            if (since[o] >= 9f) stir(x, y, 0.9f) else if (moved > 0.010f) stir(x, y, 0.30f) else if (since[o] > 0.8f && b[1] in LEAD) stir(x, y, 0.35f) else continue
            lastX[o] = x; lastY[o] = y; since[o] = 0f
        }
        // The palm between its bones, and the forearm.
        for (f in 0 until 3) palm(joint(6 + f * 5), joint(7 + f * 5), joint(11 + f * 5), joint(12 + f * 5))
        val dx = wrist.x - mid.x; val dy = wrist.y - mid.y; val dz = wrist.z - mid.z; val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.02f)
        val elbow = Vector3(wrist.x + dx / l * 0.26f, wrist.y + dy / l * 0.26f, wrist.z + dz / l * 0.26f)
        strip(wrist, local(wrist).z, elbow, local(elbow).z, 0.036f)
        return deep
    }

    private fun stir(x: Float, y: Float, k: Float) = rings.drop(x, y, k)

    private fun mix(a: Vector3, b: Vector3, t: Float) = Vector3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)

    /** A band [r] to each side of the bone, turned to the eye, as far as it is before the glass ([za], [zc]: how far out its ends are). */
    private fun strip(a: Vector3, za: Float, c: Vector3, zc: Float, r: Float) {
        if (za <= SKIN && zc <= SKIN) return
        val p = if (za < SKIN) mix(a, c, (SKIN - za) / (zc - za)) else a
        val q = if (zc < SKIN) mix(a, c, (SKIN - za) / (zc - za)) else c
        val dx = q.x - p.x; val dy = q.y - p.y; val dz = q.z - p.z; val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-4f) return
        val ex = ctx.eye.x - p.x; val ey = ctx.eye.y - p.y; val ez = ctx.eye.z - p.z
        var sx = dy * ez - dz * ey; var sy = dz * ex - dx * ez; var sz = dx * ey - dy * ex
        val s = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f); sx *= r / s; sy *= r / s; sz *= r / s
        // Rounded at a joint by running on a little, but never through the glass.
        val u = if (za < SKIN) 0f else r * 0.5f / l; val v = if (zc < SKIN) 0f else r * 0.5f / l
        val p1 = Vector3(p.x - dx * u, p.y - dy * u, p.z - dz * u); val q1 = Vector3(q.x + dx * v, q.y + dy * v, q.z + dz * v)
        veil.quad(Vector3(p1.x - sx, p1.y - sy, p1.z - sz), Vector3(q1.x - sx, q1.y - sy, q1.z - sz), Vector3(q1.x + sx, q1.y + sy, q1.z + sz), Vector3(p1.x + sx, p1.y + sy, p1.z + sz))
    }

    private fun palm(a: Vector3?, b: Vector3?, c: Vector3?, d: Vector3?) {
        if (a == null || b == null || c == null || d == null) return
        val za = local(a).z; val zb = local(b).z; val zc = local(c).z; val zd = local(d).z
        if (za <= SKIN && zb <= SKIN || zc <= SKIN && zd <= SKIN) return
        fun cut(p: Vector3, zp: Float, q: Vector3, zq: Float) = if (zp < SKIN) mix(p, q, (SKIN - zp) / (zq - zp)) else p
        veil.quad(cut(a, za, b, zb), cut(b, zb, a, za), cut(d, zd, c, zc), cut(c, zc, d, zd))
    }

    private fun tell(p: Params) {
        for (i in 0 until Rings.SLOTS) {
            val a = rings.strength(i)
            p.set(A[i], a, 0.001f)
            if (a > 0f) { p.set(X[i], rings.x[i], 0.0002f); p.set(Y[i], rings.y[i], 0.0002f); p.set(R[i], rings.reach(i), 0.0002f) }
        }
    }

    /**
     * What stands in the mirror, its feet at [at] of the mirror's space (z behind the glass), bends with the rings: each point
     * of it by the slope of the water where the eye's line to it goes through.
     */
    fun bend(film: Ghosts.Film, at: Vector3) {
        val p = film.skin; val e = local(ctx.eye)
        if (e.z < 0.05f || at.z > -0.05f) return
        val k = e.z / (e.z - at.z)
        p.set("PerU", film.wide * k, 0.0005f); p.set("PerV", film.high * k, 0.0005f)
        p.set("AtX", e.x + (at.x - film.wide / 2 - e.x) * k, 0.0005f); p.set("AtY", e.y + (at.y - e.y) * k, 0.0005f)
        p.set("Bend", BEND, 0.0001f); tell(p)
    }

    /** How high (metres, the mirror's space) something [behind] the glass must be for the eye to see it at [y] of the glass. */
    fun seenAt(y: Float, behind: Float): Float { val e = local(ctx.eye); val z = e.z.coerceAtLeast(0.25f); return e.y + (y - e.y) * (z + behind) / z }

    private companion object {
        /** Metres before the frame's origin where the mirror's picture lies. */
        const val SKIN = 0.004f
        /** Metres on the glass the picture is thrown aside where a ring is steepest. */
        const val BEND = 0.011f
        val X = Array(Rings.SLOTS) { "X$it" }; val Y = Array(Rings.SLOTS) { "Y$it" }; val R = Array(Rings.SLOTS) { "R$it" }; val A = Array(Rings.SLOTS) { "A$it" }
        /** Of a hand that is only held there, the fingers whose pulse stirs it. */
        val LEAD = intArrayOf(9, 10, 14, 15)
        /** The joints at the two ends of each bone, and how thick the flesh is on it (metres). */
        val BONES = arrayOf(
            intArrayOf(Joint.THUMB_META, Joint.THUMB_PROX), intArrayOf(Joint.THUMB_PROX, Joint.THUMB_DIST), intArrayOf(Joint.THUMB_DIST, Joint.THUMB_TIP), intArrayOf(Joint.WRIST, Joint.THUMB_META),
            *(0..3).flatMap { f -> val m = 6 + f * 5; listOf(intArrayOf(Joint.WRIST, m), intArrayOf(m, m + 1), intArrayOf(m + 1, m + 2), intArrayOf(m + 2, m + 3), intArrayOf(m + 3, m + 4)) }.toTypedArray(),
        )
        val RADII = floatArrayOf(0.014f, 0.012f, 0.011f, 0.016f, *(0..3).flatMap { listOf(0.015f, 0.013f, 0.011f, 0.010f, 0.0095f) }.toFloatArray())
    }
}
