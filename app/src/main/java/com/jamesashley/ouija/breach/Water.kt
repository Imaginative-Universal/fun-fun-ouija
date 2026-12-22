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
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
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
 * this side of the glass: the rest is behind the mirror's picture. The system's own cut-out of the hands follows them
 * better than any made from joints, but would lay them over the mirror whole: it is off only while a hand is all but in
 * the glass ([touching], [SceneContext.ownHands]), and only then is there a window of ours.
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
    private val veil = DynQuads(300, Vector3(0f, 1.2f, 0f), Vector3(3f, 3f, 3f), "$name-hands")
    private val lastX = FloatArray(2 * BONES.size); private val lastY = FloatArray(2 * BONES.size); private val since = FloatArray(2 * BONES.size) { 9f }
    private var on = false
    /** The hands are ours to cut out: one is in the glass, or about to be. */
    private var ours = false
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
        if (up != on) { on = up; ours = false; ctx.ownHands = false; rings.clear(); face?.move(PARKED); depth = 0f; since.fill(9f) }
        veil.begin()
        if (up) {
            val near = touching(if (ours) LEAVE else REACH)
            if (near != ours) { ours = near; ctx.ownHands = near }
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

    /** Whether any part of a hand is in the glass, or nearer to it than [reach] metres. */
    private fun touching(reach: Float): Boolean {
        for (j in ctx.jointPos) { val l = local(j ?: continue); if (l.z < reach && l.z > -0.45f && inside(l.x, l.y)) return true }
        return false
    }

    /** One hand: the window for what is before the glass, waves for where it goes through. How deep its fingertips are. */
    private fun hand(k: Int, dt: Float): Float {
        fun joint(j: Int) = ctx.jointPos[k * Joint.N + j]
        val wrist = joint(Joint.WRIST) ?: return 0f; val mid = joint(12) ?: return 0f
        var deep = 0f
        for ((i, b) in BONES.withIndex()) {
            val o = k * BONES.size + i
            val a = joint(b[0]) ?: continue; val c = joint(b[1]) ?: continue
            val la = local(a); val lc = local(c)
            if (ours) { strip(a, la.z, c, lc.z, FLESH[b[0]], FLESH[b[1]]); round(c, lc.z, FLESH[b[1]], if (b[1] in Joint.TIPS) 12 else 8) }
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
        if (!ours) return deep
        // The palm between its bones, the skin between the roots of the fingers and beside the thumb, and the forearm.
        for (f in 0 until 3) {
            val m = joint(Joint.meta(f)); val p = joint(Joint.prox(f)); val m2 = joint(Joint.meta(f + 1)); val p2 = joint(Joint.prox(f + 1))
            palm(m, p, p2, m2)
            val q = joint(Joint.prox(f) + 1); val q2 = joint(Joint.prox(f + 1) + 1)
            if (p != null && p2 != null && q != null && q2 != null) palm(p, mix(p, q, WEB), mix(p2, q2, WEB), p2)
        }
        palm(joint(Joint.THUMB_META), joint(Joint.THUMB_PROX), joint(Joint.prox(0)), joint(Joint.meta(0)))
        val dx = wrist.x - mid.x; val dy = wrist.y - mid.y; val dz = wrist.z - mid.z; val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.02f)
        val elbow = Vector3(wrist.x + dx / l * 0.26f, wrist.y + dy / l * 0.26f, wrist.z + dz / l * 0.26f)
        strip(wrist, local(wrist).z, elbow, local(elbow).z, 0.027f, 0.036f); round(wrist, local(wrist).z, 0.027f, 12)
        return deep
    }

    private fun stir(x: Float, y: Float, k: Float) = rings.drop(x, y, k)

    private fun mix(a: Vector3, b: Vector3, t: Float) = Vector3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)

    /** The end of a bone: a disc of [n] sides turned to the eye, as much of it as is before the glass. */
    private fun round(o: Vector3, zo: Float, r: Float, n: Int) {
        if (zo <= SKIN) return
        val f = Vector3(ctx.eye.x - o.x, ctx.eye.y - o.y, ctx.eye.z - o.z).normalized()
        val u = (if (abs(f.y) < 0.95f) Vector3(0f, 1f, 0f) else Vector3(1f, 0f, 0f)).cross(f).normalized(); val v = f.cross(u).normalized()
        fun rim(i: Int): Vector3 {
            val a = TAU * i / n; val c = cos(a) * r; val s = sin(a) * r
            val p = Vector3(o.x + u.x * c + v.x * s, o.y + u.y * c + v.y * s, o.z + u.z * c + v.z * s)
            if (zo > r + SKIN) return p
            val z = local(p).z
            return if (z < SKIN) mix(o, p, (SKIN - zo) / (z - zo)) else p
        }
        var a = rim(0)
        for (i in 0 until n step 2) { val c = rim(i + 2); veil.quad(o, a, rim(i + 1), c); a = c }
    }

    /** A band from [ra] to [rc] wide each side of the bone, turned to the eye, as far as it is before the glass ([za], [zc]: how far out its ends are). */
    private fun strip(a: Vector3, za: Float, c: Vector3, zc: Float, ra: Float, rc: Float) {
        if (za <= SKIN && zc <= SKIN) return
        val k = (SKIN - za) / (if (zc == za) 1f else zc - za); val cut = ra + (rc - ra) * k
        val p = if (za < SKIN) mix(a, c, k) else a; val rp = if (za < SKIN) cut else ra
        val q = if (zc < SKIN) mix(a, c, k) else c; val rq = if (zc < SKIN) cut else rc
        val dx = q.x - p.x; val dy = q.y - p.y; val dz = q.z - p.z; val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-4f) return
        val ex = ctx.eye.x - p.x; val ey = ctx.eye.y - p.y; val ez = ctx.eye.z - p.z
        var sx = dy * ez - dz * ey; var sy = dz * ex - dx * ez; var sz = dx * ey - dy * ex
        val s = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f); sx /= s; sy /= s; sz /= s
        veil.quad(Vector3(p.x - sx * rp, p.y - sy * rp, p.z - sz * rp), Vector3(q.x - sx * rq, q.y - sy * rq, q.z - sz * rq),
            Vector3(q.x + sx * rq, q.y + sy * rq, q.z + sz * rq), Vector3(p.x + sx * rp, p.y + sy * rp, p.z + sz * rp))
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
        /** Metres from the glass at which the hands become ours to cut out, and at which they are the system's again. */
        const val REACH = 0.025f
        const val LEAVE = 0.05f
        /** How far up the first bone of a finger the skin between two of them goes. */
        const val WEB = 0.42f
        /** The joints at the two ends of each bone. */
        val BONES = arrayOf(
            intArrayOf(Joint.THUMB_META, Joint.THUMB_PROX), intArrayOf(Joint.THUMB_PROX, Joint.THUMB_DIST), intArrayOf(Joint.THUMB_DIST, Joint.THUMB_TIP), intArrayOf(Joint.WRIST, Joint.THUMB_META),
            *(0..3).flatMap { f -> val m = 6 + f * 5; listOf(intArrayOf(Joint.WRIST, m), intArrayOf(m, m + 1), intArrayOf(m + 1, m + 2), intArrayOf(m + 2, m + 3), intArrayOf(m + 3, m + 4)) }.toTypedArray(),
        )
        /** How thick the flesh is at each joint (metres from the bone): a grown hand's, on the narrow side, since what is too much shows as a rim of the room. */
        val FLESH = FloatArray(Joint.N) { j -> when (j) {
            Joint.PALM, Joint.WRIST -> 0.024f; Joint.THUMB_META -> 0.015f; Joint.THUMB_PROX -> 0.0125f; Joint.THUMB_DIST -> 0.0105f; Joint.THUMB_TIP -> 0.0085f
            else -> floatArrayOf(0.013f, 0.0115f, 0.0095f, 0.0082f, 0.0072f)[(j - 6) % 5] * if (j >= 21) 0.88f else 1f
        } }
    }
}
