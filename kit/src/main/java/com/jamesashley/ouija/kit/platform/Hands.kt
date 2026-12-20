package com.jamesashley.ouija.kit.platform

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hand.HandJoint
import com.pico.spatial.tracking.hand.HandPinch
import com.pico.spatial.tracking.hand.HandTrackingProvider

/**
 * The hands, for the direct grab: a pinch closed right at a card, letter, orb or node takes it, the way the
 * gaze-and-pinch does from afar (the screen decides what is under the pinch). Each frame [read] gives, per hand,
 * the pinch point in a frame's space and whether the pinch is closed (with hysteresis: closes above 0.85, opens
 * below 0.5).
 *
 * The provider is made only once the hand-tracking permission is held (a provider made before stays refused for the
 * life of the process, found in Sister-pico), retried every 2 s. Headset only: the emulator has no hands.
 */
class Hands(private val context: Context) {
    /** [firm]: the pinch is fully closed (above 0.75), not on its way open; a carried thing follows only a firm pinch. */
    class Pinch(val point: Vector3, val closed: Boolean, val firm: Boolean = closed)

    /** The index fingertips this frame (left, right) in the frame [read] was given; null: not tracked. */
    val tips: Array<Vector3?> = arrayOf(null, null)
    /**
     * The whole of each hand this frame, as [WHOLE] points a hand (five fingertips and the palm; left hand first), in
     * the frame [read] was given; null where not tracked. For things a hand sweeps through (Kevin's points).
     */
    val whole: Array<Vector3?> = arrayOfNulls(2 * WHOLE)
    private val wholeJoints = listOf(HandJoint.Index.INDEX_TIP, HandJoint.Index.MIDDLE_TIP, HandJoint.Index.RING_TIP,
        HandJoint.Index.LITTLE_TIP, HandJoint.Index.THUMB_TIP, HandJoint.Index.PALM)

    /**
     * Every joint of each hand when [skeleton] is on: [JOINTS] a hand (left first), indexed by
     * `HandJoint.Index.ordinal` (PALM, WRIST, THUMB_METACARPAL..THUMB_TIP, INDEX_METACARPAL..INDEX_TIP, MIDDLE.., RING..,
     * LITTLE..), position and rotation in the frame [read] was given; null where not tracked. Off by default (52
     * conversions a frame).
     */
    var skeleton = false
    val jointPos: Array<Vector3?> = arrayOfNulls(2 * JOINTS)
    val jointRot: Array<Quat?> = arrayOfNulls(2 * JOINTS)
    private val allJoints = HandJoint.Index.values()

    private var provider: HandTrackingProvider? = null
    private var started = false
    private var retryAt = 0f
    private var clock = 0f
    private var said = ""
    private val closed = booleanArrayOf(false, false)

    private fun tryStart() {
        if (started || clock < retryAt) return
        retryAt = clock + 2f
        val r = runCatching {
            if (context.checkSelfPermission(HAND_PERMISSION) != PackageManager.PERMISSION_GRANTED) "waiting for the permission"
            else {
                val h = provider ?: HandTrackingProvider().also { provider = it }
                val s = h.start().toString()
                started = s == "SUCCESS"
                "$s (${h.supportState})"
            }
        }.getOrElse { "unavailable: $it" }
        if (r != said) { said = r; Log.i(Kit.TAG, "hands: $r") }
    }

    fun stop() { runCatching { provider?.stop() }; started = false }

    /** Left and right pinches this frame, in [frame]'s space; null for a hand that is not tracked. */
    fun read(frame: Entity, dt: Float): List<Pinch?> {
        clock += dt
        tryStart()
        tips[0] = null; tips[1] = null
        whole.fill(null)
        jointPos.fill(null); jointRot.fill(null)
        if (!started) return listOf(null, null)
        val data = runCatching { provider?.latestData }.getOrNull() ?: return listOf(null, null)
        listOf(data.left, data.right).forEachIndexed { k, pose ->
            tips[k] = runCatching { pose?.joint(HandJoint.Index.INDEX_TIP)?.position }.getOrNull()
                ?.takeIf { it.x != 0f || it.y != 0f || it.z != 0f }?.let { frame.convertPositionFrom(it, null) }
            if (skeleton && pose != null) for (j in allJoints.indices) {
                val jt = runCatching { pose.joint(allJoints[j]) }.getOrNull() ?: continue
                val p = jt.position
                if (p.x == 0f && p.y == 0f && p.z == 0f) continue
                jointPos[k * JOINTS + j] = frame.convertPositionFrom(p, null)
                jointRot[k * JOINTS + j] = frame.convertRotationFrom(jt.rotation, null)
            }
            wholeJoints.forEachIndexed { j, joint ->
                whole[k * WHOLE + j] = runCatching { pose?.joint(joint)?.position }.getOrNull()
                    ?.takeIf { it.x != 0f || it.y != 0f || it.z != 0f }?.let { frame.convertPositionFrom(it, null) }
            }
        }
        return listOf(data.leftPinch, data.rightPinch).mapIndexed { k, p -> one(frame, k, p) }
    }

    private fun one(frame: Entity, k: Int, p: HandPinch?): Pinch? {
        if (p == null || !p.isReady) { closed[k] = false; return null }
        val at = p.pinchPose.position
        if (at.x == 0f && at.y == 0f && at.z == 0f) { closed[k] = false; return null }
        closed[k] = if (closed[k]) p.pinchValue > 0.5f else p.pinchValue > 0.85f
        return Pinch(frame.convertPositionFrom(at, null), closed[k], closed[k] && p.pinchValue > 0.75f)
    }
    companion object { const val WHOLE = 6; const val JOINTS = 26 }
}
