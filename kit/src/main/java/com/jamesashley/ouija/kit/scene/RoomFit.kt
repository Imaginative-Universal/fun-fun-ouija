package com.jamesashley.ouija.kit.scene

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.platform.WallSpan
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Keeping things inside the real room. [walls] is the latest scan (root frame, set by the screen once a second; empty
 * on the emulator and before the scan is allowed). Heights are ignored: everything here is about the floor plan.
 */
object RoomFit {
    @Volatile var walls: List<WallSpan> = emptyList()

    /**
     * How far [p] stands inside wall [w] (metres; negative: beyond it), or null when [p] is past the wall's ends (with
     * a 30 cm allowance, so a corner still counts). The scan's normals face the root's origin, the player's side.
     */
    fun clearance(w: WallSpan, p: Vector3): Float? {
        val dx = p.x - w.base.x; val dz = p.z - w.base.z
        val u = dx * w.along.x + dz * w.along.z
        if (abs(u) > w.width / 2 + 0.3f) return null
        return dx * w.normal.x + dz * w.normal.z
    }

    /** The nearest wall's clearance at [p], or null with no wall about. */
    fun clearance(p: Vector3, ws: List<WallSpan> = walls): Float? = ws.mapNotNull { clearance(it, p) }.minOrNull()

    /** How far one can go from [from] toward heading [yaw] (radians, 0 = -Z) and stay [margin] clear of every wall, up to [max]. */
    fun reach(from: Vector3, yaw: Float, max: Float, margin: Float, ws: List<WallSpan> = walls): Float {
        if (ws.isEmpty()) return max
        val dx = -sin(yaw); val dz = -cos(yaw)
        var d = 0.1f
        while (d < max) {
            val c = clearance(Vector3(from.x + dx * d, from.y, from.z + dz * d), ws)
            if (c != null && c < margin) return (d - 0.05f).coerceAtLeast(0.3f)
            d += 0.05f
        }
        return max
    }

    /**
     * Fits a layout into the room. [local] are points relative to the player's feet and heading (x right, y up from
     * the eye, -z ahead), [anchor] the player's floor point and [yaw] their heading, both in the root frame. Tries the
     * layout at full size and slightly turned, then smaller, until every point is [margin] inside every wall; any point
     * still too close is pushed in along the wall's normal. Heights are clamped to [low]..[high] around [eye].
     * Without walls the layout only keeps within [radius] of the player.
     */
    fun fit(local: List<Vector3>, anchor: Vector3, yaw: Float, eye: Float, margin: Float = 0.25f, radius: Float = 1.2f,
            low: Float = -0.5f, high: Float = 0.3f, ws: List<WallSpan> = walls): List<Vector3> {
        fun place(s: Float, turn: Float): List<Vector3> {
            val c = cos(yaw + turn); val sn = sin(yaw + turn)
            return local.map { p ->
                val x = p.x * s; val z = p.z * s
                // Turning (x, z) by the heading: forward (0, -1) goes to (-sin, -cos).
                Vector3(anchor.x + c * x + sn * z, eye + p.y.coerceIn(low, high), anchor.z - sn * x + c * z)
            }
        }
        val widest = local.maxOfOrNull { hypot(it.x, it.z) } ?: 0f
        val cap = if (widest > radius) radius / widest else 1f
        if (ws.isEmpty()) return place(cap, 0f)
        val turns = listOf(0f, 0.35f, -0.35f, 0.7f, -0.7f)
        var s = cap
        while (s >= 0.5f) {
            for (t in turns) {
                val pts = place(s, t)
                if (pts.all { (clearance(it, ws) ?: 99f) >= margin }) {
                    Log.i(Kit.TAG, "fit: %d points at scale %.2f, turned %.0f deg".format(pts.size, s, Math.toDegrees(t.toDouble())))
                    return pts
                }
            }
            s -= 0.05f
        }
        // Still no room: the smallest layout, each point that is too close pushed in from its nearest wall.
        val pts = place(0.5f, 0f).map { p ->
            var q = p
            repeat(3) {
                val w = ws.mapNotNull { w -> clearance(w, q)?.let { w to it } }.minByOrNull { it.second } ?: return@repeat
                if (w.second >= margin) return@repeat
                val push = margin - w.second
                q = Vector3(q.x + w.first.normal.x * push, q.y, q.z + w.first.normal.z * push)
            }
            q
        }
        Log.i(Kit.TAG, "fit: %d points squeezed in at scale 0.50".format(pts.size))
        return pts
    }
}
