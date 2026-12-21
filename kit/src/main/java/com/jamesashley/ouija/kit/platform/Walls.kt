package com.jamesashley.ouija.kit.platform

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.base.SemanticLabelType
import com.pico.spatial.sense.plane.PlaneAnchor
import com.pico.spatial.sense.plane.PlaneOrientation
import com.pico.spatial.sense.plane.PlaneTrackingManager
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

const val SPATIAL_PERMISSION = "com.picovr.permission.SPATIAL_DATA"
const val HAND_PERMISSION = "com.picovr.permission.HAND_TRACKING"
const val EYE_PERMISSION = "com.picovr.permission.EYE_TRACKING"

/**
 * One flat wall to draw circuits on, in the root's frame: [base] the middle of its bottom edge, [along] its horizontal
 * direction, [normal] facing into the room (towards the player), [width] and [height] in metres.
 */
class WallSpan(val base: Vector3, val along: Vector3, val normal: Vector3, val width: Float, val height: Float) {
    /** A coarse fingerprint (10 cm), to tell a changed scan from the same one read again. */
    val key get() = listOf(base.x, base.y, base.z, width, height).joinToString(",") { "%.1f".format(it) }
}

/**
 * The real walls, from PICO plane detection (umber-pico's RoomSensing, cut down to walls). Planes need the
 * [SPATIAL_PERMISSION] runtime permission: started before it is granted, detection stays paused, so this waits for it
 * and checks again every 2 s. On the emulator there is no scene runtime: no plane ever arrives and the room keeps its
 * virtual walls.
 */
class Walls(private val context: Context) {
    private val anchors = ConcurrentHashMap<UUID, PlaneAnchor>()
    private var subscription: Cancellable? = null
    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var waitLogged = false
    private companion object { const val WAIT = 5000L }

    val granted get() = context.checkSelfPermission(SPATIAL_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun start() {
        if (started) return
        if (!granted) {
            if (!waitLogged) { waitLogged = true; Log.i(Kit.TAG, "walls: waiting for $SPATIAL_PERMISSION") }
            main.postDelayed({ start() }, 2000)
            return
        }
        started = true
        runCatching {
            subscription = PlaneTrackingManager.subscribeAnchorUpdate { u ->
                when (u.event) {
                    AnchorUpdate.Event.ADDED, AnchorUpdate.Event.UPDATED, AnchorUpdate.Event.LOADED -> anchors[u.anchor.anchorUUID] = u.anchor
                    AnchorUpdate.Event.REMOVED -> anchors.remove(u.anchor.anchorUUID)
                    else -> {}
                }
            }
            PlaneTrackingManager.start()
        }.onSuccess { Log.i(Kit.TAG, "walls: plane detection ${PlaneTrackingManager.state}") }
            .onFailure { Log.w(Kit.TAG, "walls: no plane detection ($it)") }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        subscription?.cancel(); subscription = null
        if (started) runCatching { PlaneTrackingManager.stop() }
        started = false
    }

    /**
     * Forgets every plane and starts detection again, so that only what the headset reports from now on counts. There is
     * no public call that makes the headset itself forget: it may well report the same planes. If it reports none within
     * [WAIT] ms, the old ones are taken back.
     */
    fun again() {
        if (!started) return
        val old = HashMap(anchors)
        stop(); anchors.clear(); start()
        Log.i(Kit.TAG, "walls: looking again, ${old.size} planes forgotten")
        main.postDelayed({ Log.i(Kit.TAG, "walls: ${anchors.size} planes since"); if (anchors.isEmpty()) anchors.putAll(old) }, WAIT)
    }

    private fun world(frame: Entity, a: PlaneAnchor, v: Vector3): Vector3 {
        val t = a.transform
        val r = t.quaternion.rotateVector(v)
        return frame.convertPositionFrom(Vector3(t.position.x + r.x, t.position.y + r.y, t.position.z + r.z), null)
    }

    /**
     * The walls in [frame] (the root: the player's floor point at the origin). Vertical planes labelled wall, or
     * unlabelled ones at least 1.2 m square; doors and windows are left bare. Heights are taken from the floor plane
     * under the player when there is one (on the emulator plane heights carried an offset from the Stage).
     */
    fun spans(frame: Entity): List<WallSpan> {
        val all = anchors.values.toList()
        if (all.isEmpty()) return emptyList()
        val floor = all.filter { it.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD && it.semantics == SemanticLabelType.FLOOR }
            .map { world(frame, it, Vector3(0f, 0f, 0f)).y }.filter { kotlin.math.abs(it) < 1.2f }.minByOrNull { kotlin.math.abs(it) } ?: 0f
        val out = ArrayList<WallSpan>()
        for (a in all) {
            if (a.planeOrientation != PlaneOrientation.VERTICAL) continue
            if (a.semantics == SemanticLabelType.DOOR || a.semantics == SemanticLabelType.WINDOW) continue
            val pts = runCatching { a.vertices.map { world(frame, a, it) - Vector3(0f, floor, 0f) } }.getOrNull() ?: continue
            if (pts.size < 3) continue
            val c = pts.fold(Vector3(0f, 0f, 0f)) { s, p -> s + p } * (1f / pts.size)
            val far = pts.maxBy { Vector3(it.x - c.x, 0f, it.z - c.z).len() }
            var along = Vector3(far.x - c.x, 0f, far.z - c.z)
            if (along.len() < 0.05f) continue
            along = along.normalized()
            var n = Vector3(-along.z, 0f, along.x)
            // Facing the player, who stands at the origin.
            if (n.x * -c.x + n.z * -c.z < 0f) n = n * -1f
            along = UP.cross(n).normalized()
            val us = pts.map { (it - c).let { d -> d.x * along.x + d.z * along.z } }
            val lo = pts.minOf { it.y }.coerceAtLeast(0f); val hi = pts.maxOf { it.y }.coerceAtMost(3.2f)
            val w = us.max() - us.min(); val h = hi - lo
            val labelled = a.semantics == SemanticLabelType.WALL
            if (h < 0.6f || w < 0.6f || (!labelled && (w < 1.2f || h < 1.2f))) continue
            if (Vector3(c.x, 0f, c.z).len() > 7f) continue
            val mid = (us.max() + us.min()) / 2
            out += WallSpan(Vector3(c.x, lo, c.z) + along * mid, along, n, w, h)
        }
        return out
    }

    /**
     * The top of a real table near the player, in [frame] (height above the floor, and its centre): a horizontal
     * plane labelled table, 0.5 to 1.15 m up, its centre within 1.6 m. The nearest wins; null if there is none.
     */
    fun table(frame: Entity): Vector3? = tables(frame)
        .filter { it.y in 0.5f..1.15f && Vector3(it.x, 0f, it.z).len() < 1.6f }
        .minByOrNull { Vector3(it.x, 0f, it.z).len() }

    /** Every table top's centre in [frame], height above the floor (for the log). */
    fun tables(frame: Entity): List<Vector3> {
        val all = anchors.values.toList()
        val floor = all.filter { it.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD && it.semantics == SemanticLabelType.FLOOR }
            .map { world(frame, it, Vector3(0f, 0f, 0f)).y }.filter { kotlin.math.abs(it) < 1.2f }.minByOrNull { kotlin.math.abs(it) } ?: 0f
        return all.filter { it.semantics == SemanticLabelType.TABLE && it.planeOrientation != PlaneOrientation.VERTICAL }
            .mapNotNull { a -> runCatching { world(frame, a, Vector3(0f, 0f, 0f)) - Vector3(0f, floor, 0f) }.getOrNull() }
    }

    /** A level top: its height, its outline (the convex hull of the plane), both in the frame asked for, and the scan's name for it. */
    class Top(val y: Float, val outline: List<Vector3>, val label: SemanticLabelType, val points: List<Vector3>, val facing: PlaneOrientation) { val table get() = label == SemanticLabelType.TABLE }

    /** Every real table top. A plane whose points do not lie level (some arrive as the table's side) is left out. */
    fun tops(frame: Entity): List<Top> = read(frame) { it.semantics == SemanticLabelType.TABLE && it.planeOrientation != PlaneOrientation.VERTICAL }
        .filter { t -> t.points.maxOf { it.y } - t.points.minOf { it.y } <= 0.06f }

    /** Those, and everything else that faces up, whatever the scan calls it, just as it came: some lie aslant, and a table can be called a floor. */
    fun surfaces(frame: Entity): List<Top> = read(frame) {
        it.semantics == SemanticLabelType.TABLE && it.planeOrientation != PlaneOrientation.VERTICAL ||
            it.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD
    }

    private fun read(frame: Entity, wanted: (PlaneAnchor) -> Boolean): List<Top> = anchors.values.toList()
        .filter(wanted)
        .mapNotNull { a ->
            val pts = runCatching { a.vertices.map { world(frame, a, it) } }.onFailure { Log.w(Kit.TAG, "walls: a ${a.semantics} plane cannot be read ($it)") }.getOrNull() ?: return@mapNotNull null
            if (pts.size < 3) { Log.i(Kit.TAG, "walls: a ${a.semantics} plane has only ${pts.size} points"); return@mapNotNull null }
            Top(pts.map { it.y }.average().toFloat(), hull(pts), a.semantics, pts, a.planeOrientation)
        }

    private fun hull(pts: List<Vector3>): List<Vector3> {
        val p = pts.sortedWith(compareBy({ it.x }, { it.z }))
        fun half(l: List<Vector3>): List<Vector3> {
            val h = ArrayList<Vector3>()
            for (c in l) {
                while (h.size >= 2) {
                    val a = h[h.size - 2]; val b = h[h.size - 1]
                    if ((b.x - a.x) * (c.z - a.z) - (b.z - a.z) * (c.x - a.x) > 0f) break
                    h.removeAt(h.size - 1)
                }
                h += c
            }
            return h.dropLast(1)
        }
        return half(p) + half(p.reversed())
    }

    /** The ceiling's height above the floor in [frame], from the planes the scan calls ceiling; null when there are none. */
    fun ceiling(frame: Entity): Float? {
        val all = anchors.values.toList()
        val floor = floor(frame) ?: 0f
        val ys = all.filter { it.semantics == SemanticLabelType.CEILING }
            .mapNotNull { a -> runCatching { a.vertices.map { world(frame, a, it).y } }.getOrNull()?.takeIf { it.size >= 3 && it.max() - it.min() < 0.1f }?.average()?.toFloat() }
            .map { it - floor }.filter { it in 1.9f..3.6f }.sorted()
        return ys.getOrNull(ys.size / 2)
    }

    /**
     * Somewhere to sit: the seat of a chair or sofa in [frame], [at] its middle (y in the frame, not above the floor),
     * [height] above the floor, [wide] its longer side, and [facing] the flat way a sitter on it looks, when a back to it
     * was found (a standing plane of the same name close behind it), else null.
     */
    class Seat(val at: Vector3, val height: Float, val wide: Float, val facing: Vector3?, val label: SemanticLabelType)

    /** Every chair and sofa seat in [frame], 0.25 to 0.75 m up. */
    fun seats(frame: Entity): List<Seat> {
        val all = anchors.values.toList()
        val floor = floor(frame) ?: 0f
        val kinds = setOf(SemanticLabelType.CHAIR, SemanticLabelType.SOFA)
        val backs = all.filter { it.semantics in kinds && it.planeOrientation == PlaneOrientation.VERTICAL }
            .mapNotNull { a -> runCatching { a.vertices.map { world(frame, a, it) } }.getOrNull()?.takeIf { it.size >= 3 }?.let { pts -> a.semantics to pts.fold(Vector3(0f, 0f, 0f)) { s, p -> s + p } * (1f / pts.size) } }
        return all.filter { it.semantics in kinds && it.planeOrientation != PlaneOrientation.VERTICAL }.mapNotNull { a ->
            val pts = runCatching { a.vertices.map { world(frame, a, it) } }.getOrNull()?.takeIf { it.size >= 3 } ?: return@mapNotNull null
            if (pts.maxOf { it.y } - pts.minOf { it.y } > 0.08f) return@mapNotNull null
            val c = pts.fold(Vector3(0f, 0f, 0f)) { s, p -> s + p } * (1f / pts.size)
            val h = c.y - floor
            if (h !in 0.25f..0.75f) return@mapNotNull null
            val wide = runCatching { a.boundingBoxSize.let { maxOf(it.x, it.y) } }.getOrDefault(0.5f)
            val back = backs.filter { it.first == a.semantics }.map { it.second }
                .minByOrNull { Vector3(it.x - c.x, 0f, it.z - c.z).len() }?.takeIf { Vector3(it.x - c.x, 0f, it.z - c.z).len() < 0.9f }
            Seat(c, h, wide, back?.let { Vector3(c.x - it.x, 0f, c.z - it.z).normalized() }, a.semantics)
        }
    }

    /** The floor plane's height in [frame] (the Stage's y = 0 is not always the floor), or null when none is found. */
    fun floor(frame: Entity): Float? = anchors.values.toList()
        .filter { it.planeOrientation == PlaneOrientation.HORIZONTAL_UPWARD && it.semantics == SemanticLabelType.FLOOR }
        .mapNotNull { runCatching { world(frame, it, Vector3(0f, 0f, 0f)).y }.getOrNull() }.filter { kotlin.math.abs(it) < 1.2f }
        .minByOrNull { kotlin.math.abs(it) }

    fun describe(): String =
        "${anchors.size} planes (${anchors.values.groupBy { "${it.planeOrientation}/${it.semantics}" }.mapValues { it.value.size }})"
}
