package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.math.Vector3
import kotlin.math.sqrt

/**
 * Where the player is looking (content-root space), written each frame by the screen from [com.jamesashley.ouija.kit.platform.Head].
 * Boards ask [pick] which of their things lies closest to the line of sight, so the card or node being looked at
 * lights up before it is pinched.
 */
object Gaze {
    var eye: Vector3? = null
    var dir: Vector3? = null
    /** Which way the face is turned (radians, 0 = -z), when the head is tracked ([eye] not null). */
    var yaw = 0f
    private var said = ""

    /** Logs what is looked at when it changes (to check the highlight on the emulator, where there are no eyes). */
    fun note(what: String) { if (what != said) { said = what; android.util.Log.i(com.jamesashley.ouija.kit.Kit.TAG, "gaze: $what") } }

    /** Cosine of the widest angle that still counts as looking at a thing (about 7 degrees). */
    private const val COS_MAX = 0.9925f

    /** The index of the point in [points] nearest the line of sight within the cone, or -1. Null points are skipped. */
    fun pick(points: List<Vector3?>): Int {
        val e = eye ?: return -1
        val d = dir ?: return -1
        var best = -1; var bestCos = COS_MAX
        for ((i, p) in points.withIndex()) {
            if (p == null) continue
            val vx = p.x - e.x; val vy = p.y - e.y; val vz = p.z - e.z
            val l = sqrt(vx * vx + vy * vy + vz * vz)
            if (l < 1e-3f) continue
            val c = (vx * d.x + vy * d.y + vz * d.z) / l
            if (c > bestCos) { bestCos = c; best = i }
        }
        return best
    }
}

/** Distance between two points. */
fun dist(a: Vector3, b: Vector3): Float { val x = a.x - b.x; val y = a.y - b.y; val z = a.z - b.z; return kotlin.math.sqrt(x * x + y * y + z * z) }
