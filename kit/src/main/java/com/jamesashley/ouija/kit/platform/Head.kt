package com.jamesashley.ouija.kit.platform

import android.content.Context
import android.content.pm.PackageManager
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.eye.EyeTrackingProvider
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlin.math.atan2
import kotlin.math.hypot

/**
 * The head and the eyes, read every frame. [look] is where the player is looking: the eye-tracking gaze when the
 * headset gives one, else the face's forward direction. The eye provider is made only once [EYE_PERMISSION] is held, as
 * in [Hands], and retried every 2 s; until its first real sample the face is used. Used to light the card or node being looked at.
 *
 * The head, read every frame in a [frame] entity's space: where the eyes are and which way the face is turned (yaw,
 * radians, 0 = the frame's -z). Used to keep the menu button within reach when the player turns around.
 */
class Head(private val context: Context) {
    private val hmd = HMDTrackingProvider()
    private var eyes: EyeTrackingProvider? = null
    private var eyesRetryAt = 0L
    private var eyesSaid = ""
    private var running = false
    private var eyesOn = false
    /** Unit direction of the gaze in the frame's space. */
    var look: Vector3? = null
        private set
    /** Unit direction the face points, whatever the eyes do. */
    var face: Vector3? = null
        private set
    /** Whether [look] came from the eyes this frame. */
    var fromEyes = false
        private set
    var eye: Vector3? = null
        private set
    var yaw = 0f
        private set
    /** The eye and heading in the tracking space itself (not a frame's), for re-anchoring the root on a recenter. */
    var world: Vector3? = null
        private set
    var worldYaw = 0f
        private set

    fun start() {
        running = runCatching { hmd.start() }.onFailure { Log.w(Kit.TAG, "head: no head tracking ($it)") }.isSuccess
        startEyes()
    }

    private fun startEyes() {
        val now = System.nanoTime()
        if (eyesOn || now < eyesRetryAt) return
        eyesRetryAt = now + 2_000_000_000L
        val r = runCatching {
            if (context.checkSelfPermission(EYE_PERMISSION) != PackageManager.PERMISSION_GRANTED) "waiting for the permission"
            else {
                val e = eyes ?: EyeTrackingProvider().also { eyes = it }
                val s = e.start().toString()
                eyesOn = s == "SUCCESS"
                "$s (${e.supportState})"
            }
        }.getOrElse { "unavailable: $it" }
        if (r != eyesSaid) { eyesSaid = r; Log.i(Kit.TAG, "head: eyes $r") }
    }

    fun stop() {
        if (running) runCatching { hmd.stop() }
        if (eyesOn) runCatching { eyes?.stop() }
        running = false; eyesOn = false
    }

    /** Reads the latest pose; false if there is none. */
    fun read(frame: Entity): Boolean {
        if (!running) return false
        startEyes()
        val pose = runCatching { hmd.latestData.hmdPose }.getOrNull() ?: return false
        val p = pose.position ?: return false
        if (p.x == 0f && p.y == 0f && p.z == 0f) return false
        eye = frame.convertPositionFrom(p, null)
        world = Vector3(p.x, p.y, p.z)
        val wf = pose.rotation.rotateVector(Vector3(0f, 0f, -1f))
        if (hypot(wf.x, wf.z) > 1e-3f) worldYaw = atan2(-wf.x, -wf.z)
        val fwd = frame.convertRotationFrom(pose.rotation, null).rotateVector(Vector3(0f, 0f, -1f))
        if (hypot(fwd.x, fwd.z) > 1e-3f) yaw = atan2(-fwd.x, -fwd.z)
        val gaze = if (!eyesOn) null else runCatching {
            val r = eyes!!.latestData.eyePose.rotation
            // All zeros or exactly the identity: no sample yet (a real gaze is never exactly straight ahead).
            if (r.x == 0f && r.y == 0f && r.z == 0f) null
            else frame.convertRotationFrom(r, null).rotateVector(Vector3(0f, 0f, -1f))
        }.getOrNull()
        if (fromEyes != (gaze != null)) Log.i(Kit.TAG, "head: gaze now from the ${if (gaze != null) "eyes" else "head"}")
        fromEyes = gaze != null
        look = gaze ?: fwd; face = fwd
        return true
    }
}
