package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.resource.MeshIndexSizeType
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.MeshVertexAttribute
import com.pico.spatial.core.ecs.resource.MeshVertexAttributeType
import com.pico.spatial.core.ecs.resource.PrimitiveType
import com.pico.spatial.core.ecs.resource.RawMesh
import com.pico.spatial.core.ecs.resource.RawMeshDescriptorBuilder
import com.pico.spatial.core.ecs.resource.RawMeshStreamAttribute
import com.pico.spatial.core.ecs.resource.RawMeshStreamLayout
import com.pico.spatial.core.math.Vector3
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Dynamic meshes rewritten every frame (the BodyMesh technique, promoted from holotable/tesseract/bigboard, which each
 * had a copy). Every vertex has a colour (linear, multiplied by the material's colour: use a white material, `glow` or
 * `light`), so one mesh can hold many colours. Pattern: [Dyn.begin], add shapes, [Dyn.end] to upload; shapes not drawn
 * this time collapse to nothing. Keep an upload under ~1.5 MB a frame: 44 bytes a vertex.
 *
 * [centre] and [half] are the culling box in the entity's own frame: a dynamic mesh is culled by it, so make it cover
 * everywhere the shapes can go.
 */
abstract class Dyn(val cap: Int, private val quadsPerShape: Int, centre: Vector3, half: Vector3, private val name: String) {
    private val vPerShape = quadsPerShape * 4
    private val verts = cap * vPerShape
    private val indices = cap * quadsPerShape * 6
    val mesh: MeshResource
    protected val buf = FloatArray(verts * STRIDE)
    protected var n = 0
    /** The colour of the next shapes. */
    var r = 1f; var g = 1f; var b = 1f; var a = 1f

    init {
        require(verts <= 65535) { "too many vertices for a 16-bit index" }
        val desc = RawMeshDescriptorBuilder().use { bld ->
            bld.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = STRIDE * 4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3, recordByteOffset = 0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR, MeshVertexAttributeType.FLOAT4, recordByteOffset = 12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, recordByteOffset = 28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV1, MeshVertexAttributeType.FLOAT2, recordByteOffset = 36))
                .vertexCount(verts)
                .indexCount(indices)
                .indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true)
                .boundingBox(BoundingBox(center = centre, halfExtent = half))
                .addSubMesh(0, indices, 0, name, PrimitiveType.TRIANGLES)
                .build()
        }
        for (v in 0 until verts) { val o = v * STRIDE; buf[o + 3] = 1f; buf[o + 4] = 1f; buf[o + 5] = 1f; buf[o + 6] = 1f }
        mesh = desc.use { d ->
            RawMesh.create(d).use { raw ->
                check(raw.populateVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true }) { "vertex write refused" }
                check(raw.populateIndicesBuffer { bb -> quads(bb, cap * quadsPerShape); true }) { "index write refused" }
                MeshResource.createWithRawMesh(raw, name)
            }
        }
    }

    val count get() = n
    val full get() = n >= cap

    fun begin() { n = 0 }

    fun color(r: Float, g: Float, b: Float, a: Float = 1f) { this.r = r; this.g = g; this.b = b; this.a = a }
    fun color(c: com.pico.spatial.core.math.Color4) = color(c.red, c.green, c.blue, c.alpha)

    protected fun put(v: Int, x: Float, y: Float, z: Float) {
        val o = v * STRIDE
        buf[o] = x; buf[o + 1] = y; buf[o + 2] = z
        buf[o + 3] = r; buf[o + 4] = g; buf[o + 5] = b; buf[o + 6] = a
    }

    /** The uvs of vertex [v] (graphs read uv0 as texcoord 0 and uv1 as texcoord 1). */
    protected fun uv(v: Int, u0: Float, v0: Float, u1: Float = 0f, v1: Float = 0f) {
        val o = v * STRIDE + 7
        buf[o] = u0; buf[o + 1] = v0; buf[o + 2] = u1; buf[o + 3] = v1
    }

    /** Collapses what was drawn recently but not now, and uploads. False if the upload was refused. */
    fun end(): Boolean {
        // Shapes in use now or in any of the last four uploads are written (the rest of the buffer stays zero), so a
        // double- or triple-buffered vertex buffer never keeps a stale tail.
        var used = n
        for (h in hist) used = maxOf(used, h)
        if (used == 0) return true
        // The renderer has no room just now: what was drawn last stays a moment longer, and the game goes on.
        if (System.nanoTime() < waitUntil) return false
        // The first uploads write it all: the copies behind the first one may be memory another mesh has used, and what
        // is left in it shows as long coloured bars (Guardian, when its scene was built twice).
        val all = whole > 0
        if (all) { whole--; used = cap }
        for (s in n until used) for (k in 0 until vPerShape) { val o = (s * vPerShape + k) * STRIDE; buf[o] = 0f; buf[o + 1] = 0f; buf[o + 2] = 0f }
        val floats = used * vPerShape * STRIDE
        val t0 = System.nanoTime()
        val ok = runCatching { mesh.updateRawMeshVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf, 0, floats); true } }.getOrDefault(false)
        // A slot that is never freed blocks the caller 500 ms a time (the basement, December 2026): say which mesh.
        val ms = (System.nanoTime() - t0) / 1e6
        // While something big was loading, every mesh waited its 500 ms in every frame, and lesson 6 stood still for 14 s.
        // Now one that waits speaks for all: none is tried again for [hold], twice as long each time it happens again.
        if (ms > 100) {
            waitUntil = System.nanoTime() + hold * 1_000_000L
            android.util.Log.w(com.jamesashley.ouija.kit.Kit.TAG, "mesh %s: upload took %.0f ms; none for %d ms".format(name, ms, hold))
            hold = (hold * 2).coerceAtMost(4000L)
        } else if (ok) hold = 1500L
        if (ok) { hist[hi] = n; hi = (hi + 1) % hist.size } else if (all) whole++
        return ok
    }
    private val hist = IntArray(4)
    private var whole = 4
    private var hi = 0

    protected companion object {
        const val STRIDE = 11
        /** For every dynamic mesh together: when (nanoTime) the next upload may be tried, and how many ms to wait after a slow one. */
        private var waitUntil = 0L
        private var hold = 1500L
        fun quads(bb: java.nio.ByteBuffer, count: Int) {
            for (q in 0 until count) {
                val v = q * 4; val o = q * 6
                bb.putShort(o * 2, v.toShort()); bb.putShort((o + 1) * 2, (v + 1).toShort()); bb.putShort((o + 2) * 2, (v + 2).toShort())
                bb.putShort((o + 3) * 2, v.toShort()); bb.putShort((o + 4) * 2, (v + 2).toShort()); bb.putShort((o + 5) * 2, (v + 3).toShort())
            }
        }
    }
}

/**
 * Up to [cap] glowing bars, each two crossed strips (8 vertices) so it reads from any side. [rod] draws one; [glowRod]
 * draws the kit's fake bloom: a thin bright core plus a 3.5x wider sleeve at a quarter brightness (two bars).
 */
class DynLines(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 2, centre, half, name) {
    fun rod(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, w: Float): Boolean {
        if (n >= cap) return false
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-6f) return false
        val ux = dx / l; val uy = dy / l; val uz = dz / l
        // p1 = d x (UP or X), p2 = d x p1, both w/2 long.
        var p1x: Float; var p1y: Float; var p1z: Float
        if (abs(uy) < 0.9f) { p1x = -uz; p1y = 0f; p1z = ux } else { p1x = 0f; p1y = uz; p1z = -uy }
        val l1 = sqrt(p1x * p1x + p1y * p1y + p1z * p1z); val h = w / 2
        p1x *= h / l1; p1y *= h / l1; p1z *= h / l1
        val p2x = uy * p1z - uz * p1y; val p2y = uz * p1x - ux * p1z; val p2z = ux * p1y - uy * p1x
        val v = n * 8
        put(v, ax - p1x, ay - p1y, az - p1z); put(v + 1, bx - p1x, by - p1y, bz - p1z)
        put(v + 2, bx + p1x, by + p1y, bz + p1z); put(v + 3, ax + p1x, ay + p1y, az + p1z)
        put(v + 4, ax - p2x, ay - p2y, az - p2z); put(v + 5, bx - p2x, by - p2y, bz - p2z)
        put(v + 6, bx + p2x, by + p2y, bz + p2z); put(v + 7, ax + p2x, ay + p2y, az + p2z)
        for (o in 0..4 step 4) { uv(v + o, 0f, 0f); uv(v + o + 1, 1f, 0f); uv(v + o + 2, 1f, 1f); uv(v + o + 3, 0f, 1f) }
        n++
        return true
    }

    fun rod(a: Vector3, b: Vector3, w: Float) = rod(a.x, a.y, a.z, b.x, b.y, b.z, w)

    /** Core [w] wide in the current colour, and a sleeve 3.5x wider at [sleeve] of its brightness. */
    fun glowRod(a: Vector3, b: Vector3, w: Float, sleeve: Float = 0.25f) {
        val r0 = r; val g0 = g; val b0 = this.b
        color(r0 * sleeve, g0 * sleeve, b0 * sleeve, a0())
        rod(a, b, w * 3.5f)
        color(r0, g0, b0, a0())
        rod(a, b, w)
    }
    private fun a0() = a

    /** A polyline through [xyz] (three floats a point, [count] points). */
    fun path(xyz: FloatArray, count: Int, w: Float, closed: Boolean = false) {
        for (i in 0 until count - 1) rod(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2], xyz[i * 3 + 3], xyz[i * 3 + 4], xyz[i * 3 + 5], w)
        if (closed && count > 2) { val l = (count - 1) * 3; rod(xyz[l], xyz[l + 1], xyz[l + 2], xyz[0], xyz[1], xyz[2], w) }
    }
}

/**
 * Up to [cap] flat quads in 3D: [quad] with four corners, or [billboard]s facing a direction (set [facing] before a
 * batch; from the eye: `facing = eye - centre`). Good for sparks, motes, particles and glyph cells.
 */
class DynQuads(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 1, centre, half, name) {
    private var ux = 1f; private var uy = 0f; private var uz = 0f
    private var vx = 0f; private var vy = 1f; private var vz = 0f

    /** The direction billboards face (towards the viewer). */
    fun facing(f: Vector3) {
        val fn = f.normalized()
        val any = if (abs(fn.y) < 0.95f) UP else Vector3(1f, 0f, 0f)
        val u = any.cross(fn).normalized(); val v = fn.cross(u).normalized()
        ux = u.x; uy = u.y; uz = u.z; vx = v.x; vy = v.y; vz = v.z
    }

    fun quad(a: Vector3, b: Vector3, c: Vector3, d: Vector3): Boolean {
        if (n >= cap) return false
        val v = n * 4
        put(v, a.x, a.y, a.z); put(v + 1, b.x, b.y, b.z); put(v + 2, c.x, c.y, c.z); put(v + 3, d.x, d.y, d.z)
        n++
        return true
    }

    /** A square [s] across centred on (x, y, z), turned to [facing]. */
    fun billboard(x: Float, y: Float, z: Float, s: Float): Boolean {
        if (n >= cap) return false
        val h = s / 2
        val ax = (ux + vx) * h; val ay = (uy + vy) * h; val az = (uz + vz) * h
        val bx = (ux - vx) * h; val by = (uy - vy) * h; val bz = (uz - vz) * h
        val v = n * 4
        put(v, x - ax, y - ay, z - az); put(v + 1, x + bx, y + by, z + bz)
        put(v + 2, x + ax, y + ay, z + az); put(v + 3, x - bx, y - by, z - bz)
        uv(v, 0f, 0f); uv(v + 1, 1f, 0f); uv(v + 2, 1f, 1f); uv(v + 3, 0f, 1f)
        n++
        return true
    }
}

/**
 * Draws hand [k] (0 left, 1 right) from [jp] (SceneContext.jointPos) as glowing bones in the current colour: palm
 * fan, finger chains, a joint dot at each knuckle. 24 bars a hand (48 with [glow]). Use it so the fake hands of the
 * emulator's autoplay show in clips, and as the scene's own hand look on a headset.
 */
fun DynLines.hand(jp: Array<Vector3?>, k: Int, w: Float = 0.004f, glow: Boolean = true) {
    val b = k * com.jamesashley.ouija.kit.platform.Joint.N
    fun bone(i: Int, j: Int) {
        val p = jp[b + i] ?: return; val q = jp[b + j] ?: return
        if (glow) glowRod(p, q, w) else rod(p, q, w)
    }
    val J = com.jamesashley.ouija.kit.platform.Joint
    bone(J.WRIST, J.THUMB_META); bone(J.THUMB_META, J.THUMB_PROX); bone(J.THUMB_PROX, J.THUMB_DIST); bone(J.THUMB_DIST, J.THUMB_TIP)
    for (f in 0 until 4) {
        bone(J.WRIST, J.meta(f)); bone(J.meta(f), J.prox(f))
        for (s in 0 until 3) bone(J.prox(f) + s, J.prox(f) + s + 1)
    }
    for (f in 0 until 3) bone(J.prox(f), J.prox(f + 1))
}

/**
 * Up to [cap] tiny squares, each turned to face the eye on its own (DynQuads turns a whole batch one way, which leaves
 * motes beside or behind you edge-on), without allocating: the dust, the disk particles, photons and sparks.
 */
class Motes(cap: Int, centre: Vector3, half: Vector3, name: String) : Dyn(cap, 1, centre, half, name) {
    /** A square [s] across at (x, y, z) facing ([ex], [ey], [ez]), in the current colour. */
    fun mote(x: Float, y: Float, z: Float, s: Float, ex: Float, ey: Float, ez: Float): Boolean {
        if (n >= cap) return false
        val fx = ex - x; val fy = ey - y; val fz = ez - z
        val fl = sqrt(fx * fx + fy * fy + fz * fz)
        val hl = sqrt(fx * fx + fz * fz)
        if (fl < 1e-4f || hl < 1e-5f) return false
        // u = UP x f (level, across the view), v = f x u (up the view), both unit.
        val ux = fz / hl; val uz = -fx / hl
        val vx = (fy * uz) / fl; val vy = (fz * ux - fx * uz) / fl; val vz = (-fy * ux) / fl
        val h = s / 2
        val ax = (ux + vx) * h; val ay = vy * h; val az = (uz + vz) * h
        val bx = (ux - vx) * h; val by = -vy * h; val bz = (uz - vz) * h
        val v = n * 4
        put(v, x - ax, y - ay, z - az); put(v + 1, x + bx, y + by, z + bz)
        put(v + 2, x + ax, y + ay, z + az); put(v + 3, x - bx, y - by, z - bz)
        uv(v, 0f, 0f); uv(v + 1, 1f, 0f); uv(v + 2, 1f, 1f); uv(v + 3, 0f, 1f)
        n++
        return true
    }
}
