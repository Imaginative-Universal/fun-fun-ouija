package com.jamesashley.ouija.kit.platform

import com.pico.spatial.core.math.Vector3
import kotlin.math.cbrt
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import kotlin.random.Random

/** Triangles, nine floats each, in a growable array: the stand-in room's walls and furniture. */
class Soup {
    private var v = FloatArray(9 * 256)
    private var n = 0

    fun tri(a: Vector3, b: Vector3, c: Vector3) {
        if (n + 9 > v.size) v = v.copyOf(v.size * 2)
        v[n] = a.x; v[n + 1] = a.y; v[n + 2] = a.z
        v[n + 3] = b.x; v[n + 4] = b.y; v[n + 5] = b.z
        v[n + 6] = c.x; v[n + 7] = c.y; v[n + 8] = c.z
        n += 9
    }

    fun quad(a: Vector3, b: Vector3, c: Vector3, d: Vector3) { tri(a, b, c); tri(a, c, d) }

    /** A box standing on y = [y0], centred on ([cx], [cz]), half-sizes [hx] and [hz], [h] tall (five faces: no bottom). */
    fun box(cx: Float, y0: Float, cz: Float, hx: Float, h: Float, hz: Float) {
        val x0 = cx - hx; val x1 = cx + hx; val z0 = cz - hz; val z1 = cz + hz; val y1 = y0 + h
        fun p(x: Float, y: Float, z: Float) = Vector3(x, y, z)
        quad(p(x0, y0, z0), p(x1, y0, z0), p(x1, y1, z0), p(x0, y1, z0))
        quad(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1))
        quad(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0))
        quad(p(x1, y0, z0), p(x1, y0, z1), p(x1, y1, z1), p(x1, y1, z0))
        quad(p(x0, y1, z0), p(x1, y1, z0), p(x1, y1, z1), p(x0, y1, z1))
    }

    fun result(): FloatArray = v.copyOf(n)
}

/** The three ways to get a room's triangles when there is no scan mesh. */
object Rooms {
    /** A 4 x 4 x 2.6 m room round the player (x and z from -2 to 2) with a sofa, a table, a shelf and a crate. */
    fun virtual(): FloatArray {
        val s = Soup()
        fun p(x: Float, y: Float, z: Float) = Vector3(x, y, z)
        val h = 2.6f
        s.quad(p(-2f, 0f, -2f), p(2f, 0f, -2f), p(2f, 0f, 2f), p(-2f, 0f, 2f))
        s.quad(p(-2f, h, -2f), p(2f, h, -2f), p(2f, h, 2f), p(-2f, h, 2f))
        s.quad(p(-2f, 0f, -2f), p(2f, 0f, -2f), p(2f, h, -2f), p(-2f, h, -2f))
        s.quad(p(-2f, 0f, 2f), p(2f, 0f, 2f), p(2f, h, 2f), p(-2f, h, 2f))
        s.quad(p(-2f, 0f, -2f), p(-2f, 0f, 2f), p(-2f, h, 2f), p(-2f, h, -2f))
        s.quad(p(2f, 0f, -2f), p(2f, 0f, 2f), p(2f, h, 2f), p(2f, h, -2f))
        s.box(0.3f, 0f, 1.5f, 0.9f, 0.8f, 0.4f)     // sofa behind the player
        s.box(1.35f, 0f, -1.2f, 0.45f, 0.75f, 0.3f) // table
        s.box(-1.8f, 0f, -0.8f, 0.2f, 1.9f, 0.45f)  // shelf on the left wall
        s.box(-1.1f, 0f, -1.5f, 0.25f, 0.5f, 0.25f) // crate
        return s.result()
    }

    /** The real walls ([WallSpan], heights above the floor) with a floor and a ceiling closed over their footprint; null if too small. */
    fun fromSpans(spans: List<WallSpan>, floorY: Float): FloatArray? {
        if (spans.isEmpty()) return null
        val s = Soup()
        var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var z0 = Float.MAX_VALUE; var z1 = -Float.MAX_VALUE
        var top = floorY + 2.2f
        for (w in spans) {
            val hw = w.width / 2
            val ax = w.along.x * hw; val az = w.along.z * hw
            val y0 = w.base.y + floorY
            val a = Vector3(w.base.x - ax, y0, w.base.z - az); val b = Vector3(w.base.x + ax, y0, w.base.z + az)
            s.quad(a, b, Vector3(b.x, y0 + w.height, b.z), Vector3(a.x, y0 + w.height, a.z))
            x0 = min(x0, min(a.x, b.x)); x1 = max(x1, max(a.x, b.x)); z0 = min(z0, min(a.z, b.z)); z1 = max(z1, max(a.z, b.z))
            top = max(top, y0 + w.height)
        }
        if (x1 - x0 < 1.5f || z1 - z0 < 1.5f) return null
        s.quad(Vector3(x0, floorY, z0), Vector3(x1, floorY, z0), Vector3(x1, floorY, z1), Vector3(x0, floorY, z1))
        s.quad(Vector3(x0, top, z0), Vector3(x1, top, z0), Vector3(x1, top, z1), Vector3(x0, top, z1))
        return s.result()
    }
}

/**
 * The room as surface samples: [n] points with normals, area-weighted over the triangles ([tris], nine floats each),
 * and a coarse grid (cells about [cs] metres) for asking what lies near a spot. Built off the main thread (pure).
 * [source] says where the triangles came from ("scan mesh", "wall planes", "virtual room").
 */
class RoomData(val tris: FloatArray, val source: String, val n: Int = 40000) {
    val pos = FloatArray(n * 3)
    val nrm = FloatArray(n * 3)
    val triangleCount = tris.size / 9

    // Bounds of everything, and the "usual" extent (outliers cut) the probes may fly in.
    var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
    var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
    var loX = 0f; var hiX = 0f; var loZ = 0f; var hiZ = 0f
    var floorY = 0f; var ceilY = 2.6f
    var area = 0f

    // The grid.
    var cs = 0.4f
    var nx = 1; var ny = 1; var nz = 1
    private var ox = 0f; private var oy = 0f; private var oz = 0f
    lateinit var cellStart: IntArray
    lateinit var cellIds: IntArray
    /** The distance [nearest] found. */
    var lastD = 0f

    init {
        sample(tris)
        bounds()
        grid()
    }

    private fun sample(t: FloatArray) {
        val count = t.size / 9
        val cum = DoubleArray(count)
        var total = 0.0
        for (i in 0 until count) {
            val o = i * 9
            val ux = t[o + 3] - t[o]; val uy = t[o + 4] - t[o + 1]; val uz = t[o + 5] - t[o + 2]
            val vx = t[o + 6] - t[o]; val vy = t[o + 7] - t[o + 1]; val vz = t[o + 8] - t[o + 2]
            val cx = uy * vz - uz * vy; val cy = uz * vx - ux * vz; val cz = ux * vy - uy * vx
            val a = 0.5 * sqrt((cx * cx + cy * cy + cz * cz).toDouble())
            total += if (a.isFinite()) a else 0.0
            cum[i] = total
        }
        area = total.toFloat()
        require(count > 0 && total > 0.5) { "no surface" }
        val rnd = Random(11)
        for (i in 0 until n) {
            val r = rnd.nextDouble() * total
            var lo = 0; var hi = count - 1
            while (lo < hi) { val mid = (lo + hi) ushr 1; if (cum[mid] < r) lo = mid + 1 else hi = mid }
            val o = lo * 9
            var a = rnd.nextFloat(); var b = rnd.nextFloat()
            if (a + b > 1f) { a = 1f - a; b = 1f - b }
            val c = 1f - a - b
            pos[i * 3] = t[o] * c + t[o + 3] * a + t[o + 6] * b
            pos[i * 3 + 1] = t[o + 1] * c + t[o + 4] * a + t[o + 7] * b
            pos[i * 3 + 2] = t[o + 2] * c + t[o + 5] * a + t[o + 8] * b
            val ux = t[o + 3] - t[o]; val uy = t[o + 4] - t[o + 1]; val uz = t[o + 5] - t[o + 2]
            val vx = t[o + 6] - t[o]; val vy = t[o + 7] - t[o + 1]; val vz = t[o + 8] - t[o + 2]
            var nx0 = uy * vz - uz * vy; var ny0 = uz * vx - ux * vz; var nz0 = ux * vy - uy * vx
            val l = sqrt(nx0 * nx0 + ny0 * ny0 + nz0 * nz0)
            if (l < 1e-9f) { nx0 = 0f; ny0 = 1f; nz0 = 0f } else { nx0 /= l; ny0 /= l; nz0 /= l }
            nrm[i * 3] = nx0; nrm[i * 3 + 1] = ny0; nrm[i * 3 + 2] = nz0
        }
    }

    private fun bounds() {
        for (i in 0 until n) {
            val x = pos[i * 3]; val y = pos[i * 3 + 1]; val z = pos[i * 3 + 2]
            if (x < minX) minX = x; if (x > maxX) maxX = x
            if (y < minY) minY = y; if (y > maxY) maxY = y
            if (z < minZ) minZ = z; if (z > maxZ) maxZ = z
        }
        fun pct(off: Int, q: Float): Float {
            val a = FloatArray(n) { pos[it * 3 + off] }
            a.sort()
            return a[(q * (n - 1)).toInt().coerceIn(0, n - 1)]
        }
        loX = pct(0, 0.01f); hiX = pct(0, 0.99f); loZ = pct(2, 0.01f); hiZ = pct(2, 0.99f)
        floorY = pct(1, 0.02f); ceilY = pct(1, 0.98f)
        if (ceilY - floorY < 1.6f) ceilY = floorY + 2.4f
    }

    private fun grid() {
        var c = 0.4f
        val w = maxX - minX + 0.02f; val h = maxY - minY + 0.02f; val d = maxZ - minZ + 0.02f
        while ((w / c + 1) * (h / c + 1) * (d / c + 1) > 250_000f) c *= 1.25f
        cs = c
        ox = minX - 0.01f; oy = minY - 0.01f; oz = minZ - 0.01f
        nx = (w / c).toInt() + 1; ny = (h / c).toInt() + 1; nz = (d / c).toInt() + 1
        val cells = nx * ny * nz
        val start = IntArray(cells + 1)
        val of = IntArray(n)
        for (i in 0 until n) {
            val cell = cellOf(pos[i * 3], pos[i * 3 + 1], pos[i * 3 + 2])
            of[i] = cell; start[cell + 1]++
        }
        for (k in 0 until cells) start[k + 1] += start[k]
        val fill = start.copyOf(cells)
        val ids = IntArray(n)
        for (i in 0 until n) ids[fill[of[i]]++] = i
        cellStart = start; cellIds = ids
    }

    fun cx(x: Float) = ((x - ox) / cs).toInt().coerceIn(0, nx - 1)
    fun cy(y: Float) = ((y - oy) / cs).toInt().coerceIn(0, ny - 1)
    fun cz(z: Float) = ((z - oz) / cs).toInt().coerceIn(0, nz - 1)
    private fun cellOf(x: Float, y: Float, z: Float) = (cz(z) * ny + cy(y)) * nx + cx(x)

    /** Calls [f] with the id of every sample in the grid cells that touch the cube of half-size [r] round the spot. */
    inline fun forNear(x: Float, y: Float, z: Float, r: Float, f: (Int) -> Unit) {
        val x0 = cx(x - r); val x1 = cx(x + r); val y0 = cy(y - r); val y1 = cy(y + r); val z0 = cz(z - r); val z1 = cz(z + r)
        for (iz in z0..z1) for (iy in y0..y1) for (ix in x0..x1) {
            val cell = (iz * ny + iy) * nx + ix
            for (k in cellStart[cell] until cellStart[cell + 1]) f(cellIds[k])
        }
    }

    /** The nearest sample within [r] of the spot (its distance in [lastD]), or -1. */
    fun nearest(x: Float, y: Float, z: Float, r: Float): Int {
        var best = -1; var bd = r * r
        forNear(x, y, z, r) { id ->
            val dx = pos[id * 3] - x; val dy = pos[id * 3 + 1] - y; val dz = pos[id * 3 + 2] - z
            val d = dx * dx + dy * dy + dz * dz
            if (d < bd) { bd = d; best = id }
        }
        lastD = sqrt(bd)
        return best
    }

    fun hasPointWithin(x: Float, y: Float, z: Float, r: Float): Boolean = nearest(x, y, z, r) >= 0

    /** Whether the straight line a to b keeps [r] clear of every sample. */
    fun segmentClear(a: Vector3, b: Vector3, r: Float): Boolean {
        val dx = b.x - a.x; val dy = b.y - a.y; val dz = b.z - a.z
        val len = sqrt(dx * dx + dy * dy + dz * dz)
        val steps = max(2, (len / 0.15f).toInt())
        for (i in 1..steps) {
            val k = i.toFloat() / steps
            if (hasPointWithin(a.x + dx * k, a.y + dy * k, a.z + dz * k, r)) return false
        }
        return true
    }

    val extent get() = max(hiX - loX, hiZ - loZ)
    fun volumeCell() = cbrt((nx * ny * nz).toFloat())
}

/**
 * The best room available, upgraded as better data arrives: the scan mesh beats the wall planes beats the made-up
 * room (Mapping Probes' logic, moved into the kit). The emulator's virtual bedroom gives a scan mesh of about 67,500
 * triangles; a headset gives the player's own room once it is scanned. Call [start] in build() and [poll] each frame:
 * it returns true on the frame [room] changes ([version] counts the changes). Heavy work runs on a worker thread.
 */
class RoomSource(private val ctx: com.jamesashley.ouija.kit.SceneContext, private val samples: Int = 40000) {
    lateinit var room: RoomData
        private set
    var version = 0
        private set
    private val scan = RoomScan(ctx.context)
    @Volatile private var pending: RoomData? = null
    @Volatile private var building = false
    private var lastPieces = -1
    private var meshBuilds = 0
    private var meshTris = 0
    private var clock = 0f

    /** Starts the scan and makes the first room at once (the wall planes if there are any, else the made-up room). */
    fun start() {
        scan.start()
        val spans = runCatching { ctx.walls.spans(ctx.root) }.getOrDefault(emptyList())
        val tris = if (spans.isNotEmpty()) Rooms.fromSpans(spans, ctx.floor) else null
        room = if (tris != null) RoomData(tris, "wall planes", samples) else RoomData(Rooms.virtual(), "virtual room", samples)
        android.util.Log.i(com.jamesashley.ouija.kit.Kit.TAG, "room: first from ${room.source} (${room.triangleCount} triangles)")
    }

    fun stop() = scan.stop()

    /** True on the frame a better room is adopted. Looks for one every half second. */
    fun poll(dt: Float): Boolean {
        pending?.let { r ->
            pending = null; room = r; version++
            if (r.source == "scan mesh") meshTris = r.triangleCount
            android.util.Log.i(com.jamesashley.ouija.kit.Kit.TAG, "room: now from ${r.source} (${r.triangleCount} triangles, floor %.2f, ceiling %.2f)".format(r.floorY, r.ceilY))
            return true
        }
        clock += dt
        if (clock < 0.5f || building) return false
        clock = 0f
        val pieces = scan.pieces
        if (pieces > 0 && (room.source != "scan mesh" || (pieces != lastPieces && meshBuilds < 4))) {
            lastPieces = pieces
            val snap = runCatching { scan.snapshot(ctx.root) }.getOrNull() ?: return false
            building = true; meshBuilds++
            val have = meshTris
            Thread {
                try {
                    val tris = RoomScan.triangles(snap)
                    val count = tris.size / 9
                    if (count >= 300 && count > have * 1.3f) pending = RoomData(tris, "scan mesh", samples)
                } catch (e: Throwable) {
                    android.util.Log.w(com.jamesashley.ouija.kit.Kit.TAG, "room: scan mesh unusable ($e)")
                } finally { building = false }
            }.start()
            return false
        }
        if (room.source == "virtual room") {
            val spans = runCatching { ctx.walls.spans(ctx.root) }.getOrDefault(emptyList())
            val tris = if (spans.isNotEmpty()) Rooms.fromSpans(spans, ctx.floor) else null
            if (tris != null) {
                building = true
                Thread {
                    try { pending = RoomData(tris, "wall planes", samples) } catch (e: Throwable) { android.util.Log.w(com.jamesashley.ouija.kit.Kit.TAG, "room: walls unusable ($e)") } finally { building = false }
                }.start()
            }
        }
        return false
    }
}
