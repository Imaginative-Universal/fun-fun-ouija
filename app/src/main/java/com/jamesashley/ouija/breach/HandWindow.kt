package com.jamesashley.ouija.breach

import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.DynQuads
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.place
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A window the shape of the player's hands, kept open in everything we draw (the Hide graph: depth and nothing else), so
 * that the camera's picture of the real hand shows there. Made from the joints: bands along the bones, the palm, the
 * forearm. It cannot choose what it hides: whatever is behind the hand goes, as it does behind a real one.
 *
 * [near]: metres it is pulled toward the eye, its outline unchanged. A hand that lies on a thing is tracked a centimetre
 * too low as often as not, and would then be under it. [front]: how far (metres) a point is before a surface that the
 * hand may go through; what is past it gets no window. [arm]: the forearm too, or only the hand.
 */
class HandWindow(private val ctx: SceneContext, name: String, private val near: Float = 0f, private val arm: Boolean = true, private val front: (Vector3) -> Float = { 9f }) {
    private val veil = DynQuads(300, Vector3(0f, 1.2f, 0f), Vector3(3f, 3f, 3f), name)
    /** Empty pictures still to be sent before it is surely shut: one can be refused while something big loads, and the hand would stay cut out. */
    private var open = 0

    init { Shaders.load("Hide")?.let { ctx.root.addChild(ModelEntity(veil.mesh, it).place(Vector3(0f, 0f, 0f))) } }

    /** Every frame while it is [on], and after that until it is shut. */
    fun draw(on: Boolean) = draw(on, on)

    /** The same for the [left] and the [right] hand. The window follows the tracking, which trails a quick hand: the system's own picture is better there. */
    fun draw(left: Boolean, right: Boolean) {
        val on = left || right
        if (!on && open == 0) return
        if (on) open = 4
        veil.begin()
        if (left) hand(0)
        if (right) hand(1)
        if (veil.end() && !on) open--
    }

    private fun hand(k: Int) {
        fun joint(j: Int) = ctx.jointPos[k * Joint.N + j]
        val wrist = joint(Joint.WRIST) ?: return; val mid = joint(12) ?: return
        for (b in BONES) {
            val a = joint(b[0]) ?: continue; val c = joint(b[1]) ?: continue
            strip(a, front(a), c, front(c), FLESH[b[0]], FLESH[b[1]]); round(c, front(c), FLESH[b[1]], if (b[1] in Joint.TIPS) 12 else 8)
        }
        // The palm between its bones, the skin between the roots of the fingers and beside the thumb, and the forearm.
        for (f in 0 until 3) {
            val m = joint(Joint.meta(f)); val p = joint(Joint.prox(f)); val m2 = joint(Joint.meta(f + 1)); val p2 = joint(Joint.prox(f + 1))
            palm(m, p, p2, m2)
            val q = joint(Joint.prox(f) + 1); val q2 = joint(Joint.prox(f + 1) + 1)
            if (p != null && p2 != null && q != null && q2 != null) palm(p, mix(p, q, WEB), mix(p2, q2, WEB), p2)
        }
        palm(joint(Joint.THUMB_META), joint(Joint.THUMB_PROX), joint(Joint.prox(0)), joint(Joint.meta(0)))
        // The heel of the hand: the bones fan out from the wrist, and leave gaps.
        round(wrist, front(wrist), 0.027f, 12)
        palm(wrist, joint(Joint.THUMB_META), joint(Joint.meta(0)), wrist)
        for (f in 0 until 3) palm(wrist, joint(Joint.meta(f)), joint(Joint.meta(f + 1)), wrist)
        if (!arm) return
        val dx = wrist.x - mid.x; val dy = wrist.y - mid.y; val dz = wrist.z - mid.z; val l = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(0.02f)
        val elbow = Vector3(wrist.x + dx / l * 0.26f, wrist.y + dy / l * 0.26f, wrist.z + dz / l * 0.26f)
        strip(wrist, front(wrist), elbow, front(elbow), 0.027f, 0.036f)
    }

    private fun quad(a: Vector3, b: Vector3, c: Vector3, d: Vector3) { veil.quad(pull(a), pull(b), pull(c), pull(d)) }

    private fun pull(p: Vector3): Vector3 {
        if (near <= 0f) return p
        val e = ctx.eye; val dx = e.x - p.x; val dy = e.y - p.y; val dz = e.z - p.z
        val t = near / sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(near * 3f)
        return Vector3(p.x + dx * t, p.y + dy * t, p.z + dz * t)
    }

    private fun mix(a: Vector3, b: Vector3, t: Float) = Vector3(a.x + (b.x - a.x) * t, a.y + (b.y - a.y) * t, a.z + (b.z - a.z) * t)

    /** The end of a bone: a disc of [n] sides turned to the eye, as much of it as is in front. */
    private fun round(o: Vector3, zo: Float, r: Float, n: Int) {
        if (zo <= 0f) return
        val f = Vector3(ctx.eye.x - o.x, ctx.eye.y - o.y, ctx.eye.z - o.z).normalized()
        val u = (if (abs(f.y) < 0.95f) Vector3(0f, 1f, 0f) else Vector3(1f, 0f, 0f)).cross(f).normalized(); val v = f.cross(u).normalized()
        fun rim(i: Int): Vector3 {
            val a = TAU * i / n; val c = cos(a) * r; val s = sin(a) * r
            val p = Vector3(o.x + u.x * c + v.x * s, o.y + u.y * c + v.y * s, o.z + u.z * c + v.z * s)
            if (zo > r + 0f) return p
            val z = front(p)
            return if (z < 0f) mix(o, p, (0f - zo) / (z - zo)) else p
        }
        var a = rim(0)
        for (i in 0 until n step 2) { val c = rim(i + 2); quad(o, a, rim(i + 1), c); a = c }
    }

    /** A band from [ra] to [rc] wide each side of the bone, turned to the eye, as far as it is in front ([za], [zc]: how far out its ends are). */
    private fun strip(a: Vector3, za: Float, c: Vector3, zc: Float, ra: Float, rc: Float) {
        if (za <= 0f && zc <= 0f) return
        val k = (0f - za) / (if (zc == za) 1f else zc - za); val cut = ra + (rc - ra) * k
        val p = if (za < 0f) mix(a, c, k) else a; val rp = if (za < 0f) cut else ra
        val q = if (zc < 0f) mix(a, c, k) else c; val rq = if (zc < 0f) cut else rc
        val dx = q.x - p.x; val dy = q.y - p.y; val dz = q.z - p.z; val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-4f) return
        val ex = ctx.eye.x - p.x; val ey = ctx.eye.y - p.y; val ez = ctx.eye.z - p.z
        var sx = dy * ez - dz * ey; var sy = dz * ex - dx * ez; var sz = dx * ey - dy * ex
        val s = sqrt(sx * sx + sy * sy + sz * sz).coerceAtLeast(1e-6f); sx /= s; sy /= s; sz /= s
        quad(Vector3(p.x - sx * rp, p.y - sy * rp, p.z - sz * rp), Vector3(q.x - sx * rq, q.y - sy * rq, q.z - sz * rq),
            Vector3(q.x + sx * rq, q.y + sy * rq, q.z + sz * rq), Vector3(p.x + sx * rp, p.y + sy * rp, p.z + sz * rp))
    }

    private fun palm(a: Vector3?, b: Vector3?, c: Vector3?, d: Vector3?) {
        if (a == null || b == null || c == null || d == null) return
        val za = front(a); val zb = front(b); val zc = front(c); val zd = front(d)
        if (za <= 0f && zb <= 0f || zc <= 0f && zd <= 0f) return
        fun cut(p: Vector3, zp: Float, q: Vector3, zq: Float) = if (zp < 0f) mix(p, q, (0f - zp) / (zq - zp)) else p
        quad(cut(a, za, b, zb), cut(b, zb, a, za), cut(d, zd, c, zc), cut(c, zc, d, zd))
    }

    companion object {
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
