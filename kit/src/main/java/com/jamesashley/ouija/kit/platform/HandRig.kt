package com.jamesashley.ouija.kit.platform

import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Joint slots of one hand in `SceneContext.jointPos`, in `HandJoint.Index` order (checked against SDK 6.2.8 by
 * Gauntlet): PALM, WRIST, THUMB_METACARPAL..THUMB_TIP, then INDEX, MIDDLE, RING, LITTLE with METACARPAL, PROXIMAL,
 * INTERMEDIATE, DISTAL, TIP each. Hand k (0 left, 1 right) starts at k * [N].
 */
object Joint {
    const val PALM = 0
    const val WRIST = 1
    const val THUMB_META = 2
    const val THUMB_PROX = 3
    const val THUMB_DIST = 4
    const val THUMB_TIP = 5
    const val N = 26
    /** Finger f (0 index, 1 middle, 2 ring, 3 little): its METACARPAL; +1 PROXIMAL (knuckle), +2, +3, +4 TIP. */
    fun meta(f: Int) = 6 + f * 5
    fun prox(f: Int) = 7 + f * 5
    fun tip(f: Int) = 10 + f * 5
    /** The five fingertips, thumb first. */
    val TIPS = intArrayOf(THUMB_TIP, 10, 15, 20, 25)
}

/**
 * One pose of a synthetic hand (for the emulator, which has no hands): per-finger curl (0 open .. 1 fist), thumb curl,
 * where the wrist is and how it turns. Rotations: [pitch] about the hand's side axis (0 fingers ahead and palm down,
 * PI/2 fingers up and the palm facing ahead), [roll] about the forearm, [yaw] about up. Set them, or [mix] two poses.
 */
class FakePose {
    val curl = FloatArray(4)
    var thumb = 0f
    var pitch = 0f
    var roll = 0f
    var yaw = 0f
    /** Extra finger spread, 0 normal, 1 wide. */
    var spread = 0f
    var wrist = Vector3(0f, 1.2f, -0.4f)
    /** Which fingertip the thumb tip reaches for (0 index .. 3 little; -1 none), and how far ([touchK] 1 = touching):
     *  the only way to close a fake pinch fully, since the thumb's own curl path never meets a fingertip. */
    var touch = -1
    var touchK = 0f

    fun set(curl: Float, thumb: Float = curl): FakePose { this.curl.fill(curl); this.thumb = thumb; return this }
    fun copy(o: FakePose): FakePose { mix(o, o, 0f); return this }

    fun mix(a: FakePose, b: FakePose, k: Float): FakePose {
        for (f in 0 until 4) curl[f] = a.curl[f] + (b.curl[f] - a.curl[f]) * k
        thumb = a.thumb + (b.thumb - a.thumb) * k
        pitch = a.pitch + (b.pitch - a.pitch) * k
        roll = a.roll + (b.roll - a.roll) * k
        yaw = a.yaw + (b.yaw - a.yaw) * k
        spread = a.spread + (b.spread - a.spread) * k
        wrist = lerp(a.wrist, b.wrist, k)
        touch = if (b.touch >= 0 && (k > 0.5f || a.touch < 0)) b.touch else a.touch
        val ka = if (a.touch == touch) a.touchK else 0f; val kb = if (b.touch == touch) b.touchK else 0f
        touchK = ka + (kb - ka) * k
        return this
    }

    companion object {
        /** Ready-made shapes at [wrist]: open (fingers ahead, palm down), fist, point (index out), pinch (thumb to index),
         *  flat palm facing ahead (a "stop" hand), and an L (index up, thumb out) for the two-hand frame. */
        fun open(wrist: Vector3) = FakePose().also { it.wrist = wrist }
        fun fist(wrist: Vector3) = FakePose().set(1f).also { it.wrist = wrist }
        fun point(wrist: Vector3) = FakePose().set(1f).also { it.curl[0] = 0f; it.wrist = wrist }
        fun pinch(wrist: Vector3, finger: Int = 0) = FakePose().set(0.15f, 0.4f).also { it.curl[finger] = 0.55f; it.touch = finger; it.touchK = 1f; it.wrist = wrist }
        fun palm(wrist: Vector3) = FakePose().also { it.pitch = (PI / 2).toFloat(); it.wrist = wrist }
        fun ell(wrist: Vector3) = FakePose().set(1f, 0f).also { it.curl[0] = 0f; it.pitch = (PI / 2).toFloat(); it.wrist = wrist }
    }
}

/**
 * A plausible hand made from a [FakePose] (Gauntlet's synthetic hand, promoted to the kit, now for both hands), written
 * as joint positions in the layout the kit fills from the real tracker, so a scene runs one code path for both.
 * Hand-local frame: wrist at the origin, fingers along -z, back of the hand +y, thumb on -x for the right hand (+x for
 * the left, the mirror image). Sizes are an adult hand's.
 */
object FakeHand {
    private val aimBuf = arrayOfNulls<Vector3>(Joint.N * 2)

    /**
     * Sets [p] so the hand reaches from about [from] and its forefinger points at [target], the tip [gap] metres short
     * of it (0 to touch it). Sets the wrist, yaw and pitch; leaves the finger curls to the caller (set a pointing or
     * flat pose first). For autoplay: a fake finger that must land on a button, a surface or a thing.
     */
    fun aim(p: FakePose, from: Vector3, target: Vector3, gap: Float = 0f, left: Boolean = false): FakePose {
        val dir = (target - from).normalized()
        val wantYaw = atan2(-dir.x, -dir.z); val wantPitch = kotlin.math.asin(dir.y.coerceIn(-1f, 1f))
        val base = if (left) 0 else Joint.N
        p.yaw = wantYaw; p.pitch = wantPitch; p.wrist = Vector3(0f, 0f, 0f)
        // The forefinger's line (knuckle to tip) is not the forearm's: correct twice.
        for (i in 0 until 2) {
            write(p, aimBuf, base, left)
            val tip = aimBuf[base + Joint.tip(0)] ?: break; val kn = aimBuf[base + Joint.prox(0)] ?: break
            val rd = (tip - kn).normalized()
            p.yaw += wantYaw - atan2(-rd.x, -rd.z)
            p.pitch += wantPitch - kotlin.math.asin(rd.y.coerceIn(-1f, 1f))
        }
        write(p, aimBuf, base, left)
        val off = aimBuf[base + Joint.tip(0)] ?: Vector3(0f, 0f, -0.17f)
        p.wrist = target - dir * gap - off
        return p
    }

    private val META = arrayOf(Vector3(-0.010f, 0.000f, -0.018f), Vector3(0.000f, 0.002f, -0.020f), Vector3(0.010f, 0.000f, -0.019f), Vector3(0.019f, -0.003f, -0.017f))
    private val PROX = arrayOf(Vector3(-0.024f, 0.000f, -0.088f), Vector3(-0.002f, 0.002f, -0.092f), Vector3(0.018f, 0.000f, -0.087f), Vector3(0.036f, -0.004f, -0.077f))
    private val BONES = arrayOf(floatArrayOf(0.040f, 0.024f, 0.021f), floatArrayOf(0.044f, 0.028f, 0.023f), floatArrayOf(0.041f, 0.026f, 0.022f), floatArrayOf(0.032f, 0.019f, 0.019f))
    private val SPREAD = floatArrayOf(-0.10f, -0.02f, 0.06f, 0.15f)
    private val FLEX = floatArrayOf(1.35f, 1.6f, 1.0f)
    private val T_META = Vector3(-0.018f, -0.008f, -0.012f)
    private val T_OPEN = arrayOf(Vector3(-0.040f, -0.012f, -0.040f), Vector3(-0.055f, -0.016f, -0.070f), Vector3(-0.064f, -0.018f, -0.094f))
    private val T_FIST = arrayOf(Vector3(-0.032f, -0.022f, -0.048f), Vector3(-0.018f, -0.040f, -0.072f), Vector3(0.002f, -0.044f, -0.080f))
    private val PALM_AT = Vector3(0.004f, -0.002f, -0.050f)

    /** Writes the hand in [p] to out[base] .. out[base + 25]; [left] mirrors it. */
    fun write(p: FakePose, out: Array<Vector3?>, base: Int, left: Boolean) {
        fun put(j: Int, v: Vector3) { out[base + j] = place(p, if (left) Vector3(-v.x, v.y, v.z) else v) }
        put(Joint.WRIST, Vector3(0f, 0f, 0f))
        put(Joint.PALM, PALM_AT)
        put(Joint.THUMB_META, T_META)
        val thumbAt = Array(3) { lerp(T_OPEN[it], T_FIST[it], p.thumb) }
        for (f in 0 until 4) {
            val c = p.curl[f]
            val sp = SPREAD[f] * (1f + p.spread)
            val hx = sin(sp); val hz = -cos(sp)
            put(Joint.meta(f), META[f])
            var at = PROX[f]
            put(Joint.prox(f), at)
            var th = 0f
            for (s in 0 until 3) {
                th += c * FLEX[s]
                at = at + Vector3(hx * cos(th), -sin(th), hz * cos(th)) * BONES[f][s]
                put(Joint.prox(f) + 1 + s, at)
            }
            if (f == p.touch && p.touchK > 0f) {
                // Bend the thumb so its tip meets this fingertip (the proximal and distal joints follow part way).
                val d = at - thumbAt[2]
                for (k in 0 until 3) thumbAt[k] = thumbAt[k] + d * (p.touchK * (k + 1) / 3f)
            }
        }
        for (k in 0 until 3) put(Joint.THUMB_PROX + k, thumbAt[k])
    }

    private fun place(p: FakePose, v: Vector3): Vector3 {
        val a = rotZ(v, p.roll)
        val b = rotX(a, p.pitch)
        return rotY(b, p.yaw) + p.wrist
    }

    private fun rotX(v: Vector3, a: Float): Vector3 { val c = cos(a); val s = sin(a); return Vector3(v.x, v.y * c - v.z * s, v.y * s + v.z * c) }
    private fun rotY(v: Vector3, a: Float): Vector3 { val c = cos(a); val s = sin(a); return Vector3(v.x * c + v.z * s, v.y, -v.x * s + v.z * c) }
    private fun rotZ(v: Vector3, a: Float): Vector3 { val c = cos(a); val s = sin(a); return Vector3(v.x * c - v.y * s, v.x * s + v.y * c, v.z) }
}

/**
 * What one hand is doing, read from its joints each frame (the kit fills `SceneContext.poses` when `skeleton` is on;
 * from the real tracker on a headset, from `SceneContext.fake` on the emulator). Everything comes from positions, so
 * real and fake hands read the same. The thresholds are first guesses from hand geometry: each scene should log the
 * live values so they can be tuned on a headset.
 */
class HandPose(val left: Boolean) {
    var tracked = false
        private set
    /** Per finger (0 index .. 3 little): 0 straight .. 1 curled into the palm. */
    val curl = FloatArray(4)
    /** 0 thumb out .. 1 thumb across the palm. */
    var thumbCurl = 0f
        private set
    /** Per finger: 0 apart .. 1 that fingertip touching the thumb tip (1 at 1.5 cm, 0 at 6.5 cm). */
    val pinch = FloatArray(4)
    /** Mean curl of the four fingers: 0 open .. 1 fist. */
    var fist = 0f
        private set
    /** 1 when every finger is straight (the hand is a flat blade), falling to 0 as any finger bends. */
    var flat = 0f
        private set
    /** Index straight while the other three are curled. */
    var pointing = false
        private set
    var palm = Vector3(0f, 0f, 0f)
        private set
    var wrist = Vector3(0f, 0f, 0f)
        private set
    /** Unit vector out of the palm (the way the palm faces). */
    var normal = Vector3(0f, -1f, 0f)
        private set
    /** Unit vector from the wrist towards the middle knuckle. */
    var forward = Vector3(0f, 0f, -1f)
        private set
    /** Roll of the hand about [forward], radians: 0 palm down, +PI/2 palm turned to face the body's middle, PI palm up. */
    var twist = 0f
        private set
    /** [twist] unwrapped over time (turn the wrist twice and it reads about 4 PI): a dial. */
    var twistTotal = 0f
        private set
    /** Palm velocity, m/s, smoothed over about 60 ms. */
    var velocity = Vector3(0f, 0f, 0f)
        private set
    val tips = arrayOfNulls<Vector3>(5)

    fun tip(f: Int) = tips[f + 1]
    val indexTip get() = tips[1]
    val thumbTip get() = tips[0]

    private var lastTwist = 0f
    private var hadTwist = false
    private var lastPalm: Vector3? = null

    fun update(jp: Array<Vector3?>, dt: Float) {
        val b = if (left) 0 else Joint.N
        val w = jp[b + Joint.WRIST]; val p = jp[b + Joint.PALM]
        val ip = jp[b + Joint.prox(0)]; val mp = jp[b + Joint.prox(1)]; val lp = jp[b + Joint.prox(3)]
        val tt = jp[b + Joint.THUMB_TIP]
        if (w == null || p == null || ip == null || mp == null || lp == null || tt == null) {
            tracked = false; hadTwist = false; lastPalm = null; return
        }
        tracked = true
        wrist = w; palm = p
        for (k in 0 until 5) tips[k] = jp[b + Joint.TIPS[k]]
        val n0 = (ip - w).cross(lp - w).normalized()
        normal = if (left) n0 * -1f else n0
        forward = (mp - w).normalized()
        var sum = 0f; var most = 0f
        for (f in 0 until 4) {
            val m = jp[b + Joint.meta(f)]; val k = jp[b + Joint.prox(f)]; val t = jp[b + Joint.tip(f)]
            curl[f] = if (m == null || k == null || t == null) 0f else (angle(k - m, t - k) / 2.4f).coerceIn(0f, 1f)
            pinch[f] = if (t == null) 0f else (1f - ((t - tt).len() - 0.015f) / 0.05f).coerceIn(0f, 1f)
            sum += curl[f]; most = max(most, curl[f])
        }
        fist = sum / 4f
        flat = (1f - most / 0.3f).coerceIn(0f, 1f)
        pointing = curl[0] < 0.3f && curl[1] > 0.5f && curl[2] > 0.5f && curl[3] > 0.45f
        thumbCurl = ((0.10f - (tt - lp).len()) / 0.05f).coerceIn(0f, 1f)
        // Twist: the back of the hand against "up", seen along the forearm.
        val back = normal * -1f
        var ref = UP - forward * dot(UP, forward)
        if (ref.len() < 0.2f) ref = Vector3(0f, 0f, -1f) - forward * dot(Vector3(0f, 0f, -1f), forward)
        ref = ref.normalized()
        val bp = (back - forward * dot(back, forward)).normalized()
        val s = dot(ref.cross(bp), forward)
        val tw = atan2(if (left) -s else s, dot(ref, bp))
        if (hadTwist) {
            var d = tw - lastTwist
            if (d > PI) d -= (2 * PI).toFloat(); if (d < -PI) d += (2 * PI).toFloat()
            twistTotal += d
        } else twistTotal = tw
        twist = tw; lastTwist = tw; hadTwist = true
        val lp0 = lastPalm
        if (lp0 != null && dt > 0f) {
            val v = (p - lp0) * (1f / dt)
            val k = min(1f, dt / 0.06f)
            velocity = velocity + (v - velocity) * k
        }
        lastPalm = p
    }

    companion object {
        fun dot(a: Vector3, b: Vector3) = a.x * b.x + a.y * b.y + a.z * b.z
        fun angle(a: Vector3, b: Vector3): Float {
            val la = a.len(); val lb = b.len()
            if (la < 1e-6f || lb < 1e-6f) return 0f
            return acos((dot(a, b) / (la * lb)).coerceIn(-1f, 1f))
        }
    }
}

/**
 * A stroke drawn in the air with a fingertip, and what it was: call [add] while drawing, then [finish]. A closed,
 * roughly round loop reads as a [Shape.CIRCLE] (with [centre], [radius], [axis] the way it faces); a straight run as a
 * [Shape.LINE]; anything else [Shape.SCRIBBLE]. [xyz] holds the points (for drawing the trail as it goes).
 */
class Stroke(private val max: Int = 256) {
    enum class Shape { NONE, CIRCLE, LINE, SCRIBBLE }
    val xyz = FloatArray(max * 3)
    var count = 0
        private set
    var shape = Shape.NONE
        private set
    var centre = Vector3(0f, 0f, 0f)
        private set
    var radius = 0f
        private set
    var axis = Vector3(0f, 0f, 1f)
        private set
    var length = 0f
        private set

    fun clear() { count = 0; shape = Shape.NONE; length = 0f }

    /** Adds [p] if it is at least [step] metres from the last point. */
    fun add(p: Vector3, step: Float = 0.008f) {
        if (count > 0) {
            val o = (count - 1) * 3
            val dx = p.x - xyz[o]; val dy = p.y - xyz[o + 1]; val dz = p.z - xyz[o + 2]
            val d = sqrt(dx * dx + dy * dy + dz * dz)
            if (d < step) return
            length += d
        }
        if (count >= max) return
        xyz[count * 3] = p.x; xyz[count * 3 + 1] = p.y; xyz[count * 3 + 2] = p.z
        count++
    }

    fun point(i: Int) = Vector3(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2])

    fun finish(): Shape {
        if (count < 8 || length < 0.08f) { shape = Shape.NONE; return shape }
        var cx = 0f; var cy = 0f; var cz = 0f
        for (i in 0 until count) { cx += xyz[i * 3]; cy += xyz[i * 3 + 1]; cz += xyz[i * 3 + 2] }
        val c = Vector3(cx / count, cy / count, cz / count)
        var rs = 0f; var rs2 = 0f
        for (i in 0 until count) { val r = (point(i) - c).len(); rs += r; rs2 += r * r }
        val mean = rs / count
        val sd = sqrt(max(0f, rs2 / count - mean * mean))
        val gap = (point(count - 1) - point(0)).len()
        // The loop's facing: sum of the cross products of successive radii.
        var ax = Vector3(0f, 0f, 0f)
        for (i in 1 until count) ax = ax + (point(i - 1) - c).cross(point(i) - c)
        val chord = (point(count - 1) - point(0)).len()
        when {
            mean > 0.04f && sd / mean < 0.3f && gap < mean * 0.9f && length > mean * 4.5f -> {
                shape = Shape.CIRCLE; centre = c; radius = mean; axis = ax.normalized()
            }
            chord > length * 0.85f -> { shape = Shape.LINE; centre = c; radius = chord / 2; axis = (point(count - 1) - point(0)).normalized() }
            else -> { shape = Shape.SCRIBBLE; centre = c; radius = mean }
        }
        return shape
    }
}

/**
 * The two-hand frame: thumbs and forefingers held out as two L shapes, like framing a photograph. [update] each frame
 * with both poses and the eye; while [active], the frame is the rectangle with the two thumb-forefinger webs at opposite
 * corners, facing the eye: [centre], unit axes [u] (right) and [v] (up), [n] (towards the eye), size [w] x [h].
 */
class FrameGesture {
    var active = false
        private set
    /** Seconds the frame has been held. */
    var held = 0f
        private set
    var centre = Vector3(0f, 0f, 0f); var u = Vector3(1f, 0f, 0f); var v = Vector3(0f, 1f, 0f); var n = Vector3(0f, 0f, 1f)
    var w = 0f; var h = 0f

    fun update(l: HandPose, r: HandPose, eye: Vector3, dt: Float) {
        val ok = l.tracked && r.tracked && l.curl[0] < 0.35f && r.curl[0] < 0.35f && l.thumbCurl < 0.5f && r.thumbCurl < 0.5f &&
            l.pinch[0] < 0.4f && r.pinch[0] < 0.4f
        if (!ok) { active = false; held = 0f; return }
        val a = web(l) ?: run { active = false; return }
        val b = web(r) ?: run { active = false; return }
        val d = (b - a).len()
        if (d !in 0.12f..0.9f) { active = false; held = 0f; return }
        centre = (a + b) * 0.5f
        n = (eye - centre).normalized()
        u = UP.cross(n).normalized(); v = n.cross(u).normalized()
        val diag = b - a
        w = kotlin.math.abs(HandPose.dot(diag, u)); h = kotlin.math.abs(HandPose.dot(diag, v))
        if (w < 0.06f || h < 0.04f) { active = false; held = 0f; return }
        active = true; held += dt
    }

    private fun web(p: HandPose): Vector3? {
        val t = p.thumbTip ?: return null; val i = p.indexTip ?: return null
        // The corner of the L: where the thumb and forefinger meet, about the palm side of the index knuckle.
        return (p.palm * 0.5f) + ((t + i) * 0.25f)
    }
}
