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
 * A static mesh of bars and quads with a colour on every vertex (the kit PointCloud layout: position, colour, uv0,
 * uv1; `isDynamic(false)`), for baking a settled cell of growth into one draw. [rod] matches `DynLines.rod` exactly.
 */
class BakeMesh {
    private var buf = FloatArray(STRIDE * 8192)
    var verts = 0
        private set
    private var minX = 0f; private var minY = 0f; private var minZ = 0f
    private var maxX = 0f; private var maxY = 0f; private var maxZ = 0f

    fun clear() {
        verts = 0
        minX = Float.MAX_VALUE; minY = Float.MAX_VALUE; minZ = Float.MAX_VALUE
        maxX = -Float.MAX_VALUE; maxY = -Float.MAX_VALUE; maxZ = -Float.MAX_VALUE
    }

    private fun put(x: Float, y: Float, z: Float, r: Float, g: Float, b: Float) {
        if ((verts + 1) * STRIDE > buf.size) buf = buf.copyOf(buf.size * 2)
        val o = verts * STRIDE
        buf[o] = x; buf[o + 1] = y; buf[o + 2] = z
        buf[o + 3] = r; buf[o + 4] = g; buf[o + 5] = b; buf[o + 6] = 1f
        buf[o + 7] = 0f; buf[o + 8] = 0f; buf[o + 9] = 0f; buf[o + 10] = 0f
        verts++
        if (x < minX) minX = x; if (y < minY) minY = y; if (z < minZ) minZ = z
        if (x > maxX) maxX = x; if (y > maxY) maxY = y; if (z > maxZ) maxZ = z
    }

    fun rod(ax: Float, ay: Float, az: Float, bx: Float, by: Float, bz: Float, w: Float, r: Float, g: Float, b: Float) {
        val dx = bx - ax; val dy = by - ay; val dz = bz - az
        val l = sqrt(dx * dx + dy * dy + dz * dz)
        if (l < 1e-6f) return
        val ux = dx / l; val uy = dy / l; val uz = dz / l
        var p1x: Float; var p1y: Float; var p1z: Float
        if (abs(uy) < 0.9f) { p1x = -uz; p1y = 0f; p1z = ux } else { p1x = 0f; p1y = uz; p1z = -uy }
        val l1 = sqrt(p1x * p1x + p1y * p1y + p1z * p1z); val h = w / 2
        p1x *= h / l1; p1y *= h / l1; p1z *= h / l1
        val p2x = uy * p1z - uz * p1y; val p2y = uz * p1x - ux * p1z; val p2z = ux * p1y - uy * p1x
        put(ax - p1x, ay - p1y, az - p1z, r, g, b); put(bx - p1x, by - p1y, bz - p1z, r, g, b)
        put(bx + p1x, by + p1y, bz + p1z, r, g, b); put(ax + p1x, ay + p1y, az + p1z, r, g, b)
        put(ax - p2x, ay - p2y, az - p2z, r, g, b); put(bx - p2x, by - p2y, bz - p2z, r, g, b)
        put(bx + p2x, by + p2y, bz + p2z, r, g, b); put(ax + p2x, ay + p2y, az + p2z, r, g, b)
    }

    fun quad(q: FloatArray, o: Int, r: Float, g: Float, b: Float) {
        put(q[o], q[o + 1], q[o + 2], r, g, b); put(q[o + 3], q[o + 4], q[o + 5], r, g, b)
        put(q[o + 6], q[o + 7], q[o + 8], r, g, b); put(q[o + 9], q[o + 10], q[o + 11], r, g, b)
    }

    /** A quad with a colour at each corner: [p] twelve floats (four points), [c] twelve floats (their linear rgb). */
    fun quadC(p: FloatArray, c: FloatArray) {
        for (i in 0 until 4) put(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], c[i * 3], c[i * 3 + 1], c[i * 3 + 2])
    }

    /** A white quad with texture coordinates: [p] twelve floats, [uv] eight. */
    fun quadUv(p: FloatArray, uv: FloatArray) {
        for (i in 0 until 4) {
            put(p[i * 3], p[i * 3 + 1], p[i * 3 + 2], 1f, 1f, 1f)
            val o = (verts - 1) * STRIDE + 7; buf[o] = uv[i * 2]; buf[o + 1] = uv[i * 2 + 1]
        }
    }

    /**
     * A wall for the `Phosphor` graph in its own plane (x 0..[w], y 0..[h], z 0): uv0 in metres, uv1 0..1 over it.
     * A static mesh on purpose: a dynamic one uploaded only once may never show.
     */
    fun wall(w: Float, h: Float) {
        for (k in 0 until 4) {
            val x = if (k == 1 || k == 2) 1f else 0f; val y = if (k >= 2) 1f else 0f
            put(x * w, y * h, 0f, 1f, 1f, 1f)
            val o = (verts - 1) * STRIDE + 7
            buf[o] = x * w; buf[o + 1] = y * h; buf[o + 2] = x; buf[o + 3] = y
        }
    }

    /**
     * The ring of the `Wheel` graph, radius 1, from [r0] to [r1]. Each point knows which tangent line of the ring runs
     * through it (uv0.x, in turns) and how far along that line it is (uv0.y), so sparks can fly straight off the rim.
     */
    fun wheel(r0: Float = 0.82f, r1: Float = 2.25f, seg: Int = 160, rings: Int = 30) {
        for (j in 0 until rings) for (i in 0 until seg) for (k in 0 until 4) {
            val u = (i + if (k == 1 || k == 2) 1 else 0).toFloat() / seg
            val f = (j + if (k >= 2) 1 else 0).toFloat() / rings
            // Rows close together at the rim, where the lines bend most.
            val r = if (f < 0.2f) r0 + (1f - r0) * (f / 0.2f) else { val q = (f - 0.2f) / 0.8f; 1f + (r1 - 1f) * q * q }
            val a = u * TAU
            put(kotlin.math.cos(a) * r, kotlin.math.sin(a) * r, 0f, 1f, 1f, 1f)
            val along = sqrt((r * r - 1f).coerceAtLeast(0f))
            val o = (verts - 1) * STRIDE + 7
            buf[o] = u - kotlin.math.atan(along) / TAU; buf[o + 1] = if (r < 1f) r - 1f else along; buf[o + 2] = u; buf[o + 3] = r - 1f
        }
    }

    /** The mesh (main thread), or null if nothing was added. */
    fun build(name: String): MeshResource? {
        val nv = verts
        if (nv == 0) return null
        val nq = nv / 4
        val ni = nq * 6
        val wide = nv > 65535
        val centre = Vector3((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2)
        val half = Vector3((maxX - minX) / 2 + 0.02f, (maxY - minY) / 2 + 0.02f, (maxZ - minZ) / 2 + 0.02f)
        val descriptor = RawMeshDescriptorBuilder().use { b ->
            b.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = STRIDE * 4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3, recordByteOffset = 0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR, MeshVertexAttributeType.FLOAT4, recordByteOffset = 12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, recordByteOffset = 28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV1, MeshVertexAttributeType.FLOAT2, recordByteOffset = 36))
                .vertexCount(nv)
                .indexCount(ni)
                .indexType(if (wide) MeshIndexSizeType.UNSIGNED_INT else MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(false)
                .boundingBox(BoundingBox(center = centre, halfExtent = half))
                .addSubMesh(0, ni, 0, name, PrimitiveType.TRIANGLES)
                .build()
        }
        return descriptor.use { desc ->
            RawMesh.create(desc).use { raw ->
                check(raw.populateVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf, 0, nv * STRIDE); true }) { "vertex write refused" }
                check(raw.populateIndicesBuffer { bb ->
                    val order = intArrayOf(0, 1, 2, 0, 2, 3)
                    for (q in 0 until nq) for (k in 0 until 6) {
                        val idx = q * 4 + order[k]; val at = q * 6 + k
                        if (wide) bb.putInt(at * 4, idx) else bb.putShort(at * 2, idx.toShort())
                    }
                    true
                }) { "index write refused" }
                MeshResource.createWithRawMesh(raw, name)
            }
        }
    }

    private companion object { const val STRIDE = 11 }
}
