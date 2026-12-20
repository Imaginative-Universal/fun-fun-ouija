package com.jamesashley.ouija.kit.platform

import android.content.Context
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.lifecycle.Cancellable
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.sense.base.AnchorUpdate
import com.pico.spatial.sense.mesh.MeshAnchor
import com.pico.spatial.sense.mesh.MeshTrackingManager
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

/**
 * The headset's mesh of the room (MeshTrackingManager), for "Outside"'s point cloud. Modelled on monsters-pico's
 * RoomMesh (proven on a PICO 4 Ultra by off-the-page, 2026-12-04; the emulator eyrie_62 gives its virtual bedroom as
 * about 67,500 triangles). Waits for [SPATIAL_PERMISSION] the way [Walls] does. Only collects anchors; [triangles]
 * reads them when asked.
 */
class RoomScan(private val context: Context) {
    private val anchors = ConcurrentHashMap<UUID, MeshAnchor>()
    private var sub: Cancellable? = null
    private val main = Handler(Looper.getMainLooper())
    private var started = false
    private var heard = false

    val pieces get() = anchors.size

    fun start() {
        if (started) return
        if (context.checkSelfPermission(SPATIAL_PERMISSION) != PackageManager.PERMISSION_GRANTED) {
            main.postDelayed({ start() }, 2000)
            return
        }
        started = true
        runCatching {
            // Subscribe first, then start: updates before start can be lost.
            sub = MeshTrackingManager.subscribeAnchorUpdate { u ->
                if (u.event == AnchorUpdate.Event.REMOVED) anchors.remove(u.anchor.anchorUUID) else anchors[u.anchor.anchorUUID] = u.anchor
                if (!heard) { heard = true; Log.i(Kit.TAG, "room scan: the first mesh piece has arrived (${u.event})") }
            }
            MeshTrackingManager.start()
        }.onSuccess { Log.i(Kit.TAG, "room scan: mesh tracking ${runCatching { MeshTrackingManager.state }.getOrNull()}") }
            .onFailure { Log.w(Kit.TAG, "room scan: no mesh tracking ($it)") }
    }

    fun stop() {
        main.removeCallbacksAndMessages(null)
        sub?.cancel(); sub = null
        if (started) runCatching { MeshTrackingManager.stop() }
        started = false
    }

    /** One piece of the mesh, its pose already in the root's frame: [triangles] is pure and safe off the main thread. */
    class Piece(private val o: Vector3, private val q: Quat, private val verts: List<Vector3>, private val idx: IntArray) {
        fun triangles(): FloatArray {
            if (verts.isEmpty() || idx.size < 3) return FloatArray(0)
            val pos = FloatArray(verts.size * 3)
            for ((i, v) in verts.withIndex()) {
                val r = q.rotateVector(v)
                pos[i * 3] = o.x + r.x; pos[i * 3 + 1] = o.y + r.y; pos[i * 3 + 2] = o.z + r.z
            }
            val out = FloatArray(idx.size / 3 * 9)
            var k = 0
            for (t in 0 until idx.size / 3) {
                val ia = idx[t * 3]; val ib = idx[t * 3 + 1]; val ic = idx[t * 3 + 2]
                if (ia !in verts.indices || ib !in verts.indices || ic !in verts.indices) continue
                for (i in intArrayOf(ia, ib, ic)) { out[k++] = pos[i * 3]; out[k++] = pos[i * 3 + 1]; out[k++] = pos[i * 3 + 2] }
            }
            return out.copyOf(k)
        }
    }

    /**
     * The mesh's pieces now, each anchor's pose converted into [frame] (the root) once (monsters-pico's RoomMesh does
     * the same: anchor-local vertices, turned by the anchor's rotation, moved to its position). Main thread.
     */
    fun snapshot(frame: Entity): List<Piece> = anchors.values.toList().mapNotNull { a ->
        runCatching {
            val pose = a.transform
            Piece(frame.convertPositionFrom(pose.position, null), frame.convertRotationFrom(pose.quaternion, null),
                a.vertices.toList(), a.indices.toList().toIntArray())
        }.onFailure { Log.w(Kit.TAG, "room scan: a piece unreadable: $it") }.getOrNull()
    }

    companion object {
        /** All the pieces' triangles in one array, nine floats each. Pure. */
        fun triangles(pieces: List<Piece>): FloatArray {
            val parts = pieces.map { it.triangles() }
            val all = FloatArray(parts.sumOf { it.size })
            var o = 0
            for (t in parts) { t.copyInto(all, o); o += t.size }
            return all
        }
    }
}
