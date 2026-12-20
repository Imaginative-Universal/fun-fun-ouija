package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshIndexSizeType
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.MeshVertexAttribute
import com.pico.spatial.core.ecs.resource.MeshVertexAttributeType
import com.pico.spatial.core.ecs.resource.PrimitiveType
import com.pico.spatial.core.ecs.resource.RawMesh
import com.pico.spatial.core.ecs.resource.RawMeshDescriptorBuilder
import com.pico.spatial.core.ecs.resource.RawMeshStreamAttribute
import com.pico.spatial.core.ecs.resource.RawMeshStreamLayout
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.sqrt

/**
 * A mesh of [count] sheets, each a grid of [rows] by [cols] points, rewritten every frame with its normals: for things
 * that are wet, or lie on the skin. Write points with [set], then [end]. A sheet not written since [begin] is drawn as
 * nothing. uv0 is the sheet's own (u along a row, v up the rows) unless [uv] says otherwise.
 */
class DynSkin(private val count: Int, private val rows: Int, private val cols: Int, centre: Vector3, half: Vector3, name: String, uv: (Int, Int, Int) -> Vector2 = { _, i, j -> Vector2(j / (cols - 1f), i / (rows - 1f)) }) {
    private val per = rows * cols
    private val verts = count * per
    private val indices = count * (rows - 1) * (cols - 1) * 6
    private val buf = FloatArray(verts * STRIDE)
    private val used = BooleanArray(count)
    val mesh: MeshResource

    init {
        require(verts <= 65535) { "too many vertices for a 16-bit index" }
        for (s in 0 until count) for (i in 0 until rows) for (j in 0 until cols) { val t = uv(s, i, j); val o = (s * per + i * cols + j) * STRIDE; buf[o + 4] = 1f; buf[o + 6] = t.x; buf[o + 7] = t.y }
        val desc = RawMeshDescriptorBuilder().use { b ->
            b.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = STRIDE * 4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3, recordByteOffset = 0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.NORMAL, MeshVertexAttributeType.FLOAT3, recordByteOffset = 12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, recordByteOffset = 24))
                .vertexCount(verts).indexCount(indices).indexType(MeshIndexSizeType.UNSIGNED_SHORT).isDynamic(true)
                .boundingBox(BoundingBox(center = centre, halfExtent = half))
                .addSubMesh(0, indices, 0, name, PrimitiveType.TRIANGLES).build()
        }
        mesh = desc.use { d -> RawMesh.create(d).use { raw ->
            check(raw.populateVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true }) { "vertex write refused" }
            check(raw.populateIndicesBuffer { bb ->
                val sb = bb.asShortBuffer()
                for (s in 0 until count) for (i in 0 until rows - 1) for (j in 0 until cols - 1) {
                    val a = s * per + i * cols + j; val c = a + cols
                    for (k in intArrayOf(a, a + 1, c + 1, a, c + 1, c)) sb.put(k.toShort())
                }
                true
            }) { "index write refused" }
            MeshResource.createWithRawMesh(raw, name)
        } }
    }

    fun begin() { used.fill(false) }

    fun set(s: Int, i: Int, j: Int, x: Float, y: Float, z: Float) {
        used[s] = true
        val o = (s * per + i * cols + j) * STRIDE
        buf[o] = x; buf[o + 1] = y; buf[o + 2] = z
    }

    /** Works out the normals from the grid ([closed]: the last column meets the first, as round a drop) and sends it all. */
    fun end(closed: Boolean = false) {
        for (s in 0 until count) {
            val base = s * per
            if (!used[s]) { for (k in 0 until per) { val o = (base + k) * STRIDE; buf[o] = 0f; buf[o + 1] = 0f; buf[o + 2] = 0f }; continue }
            for (i in 0 until rows) for (j in 0 until cols) {
                val l = if (closed && j == 0) cols - 2 else (j - 1).coerceAtLeast(0); val r = if (closed && j == cols - 1) 1 else (j + 1).coerceAtMost(cols - 1)
                val a = (base + i * cols + l) * STRIDE; val b = (base + i * cols + r) * STRIDE
                val c = (base + (i - 1).coerceAtLeast(0) * cols + j) * STRIDE; val d = (base + (i + 1).coerceAtMost(rows - 1) * cols + j) * STRIDE
                val ux = buf[b] - buf[a]; val uy = buf[b + 1] - buf[a + 1]; val uz = buf[b + 2] - buf[a + 2]
                val vx = buf[d] - buf[c]; val vy = buf[d + 1] - buf[c + 1]; val vz = buf[d + 2] - buf[c + 2]
                val nx = uy * vz - uz * vy; val ny = uz * vx - ux * vz; val nz = ux * vy - uy * vx
                val n = sqrt(nx * nx + ny * ny + nz * nz)
                val o = (base + i * cols + j) * STRIDE
                // At a point, where a row shrinks to nothing, the last good normal is kept.
                if (n > 1e-12f) { buf[o + 3] = nx / n; buf[o + 4] = ny / n; buf[o + 5] = nz / n }
            }
        }
        runCatching { mesh.updateRawMeshVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true } }
    }

    private companion object { const val STRIDE = 8 }
}

/** A still, smoothly shaded sheet of [rows] by [cols] points, [p] giving each from (row, column) in 0..1 and [uvs] its place in the picture. It faces where column x row points. */
fun sheetEntity(name: String, material: Material, rows: Int, cols: Int, uvs: (Float, Float) -> Vector2 = { i, j -> Vector2(j, i) }, p: (Float, Float) -> Vector3): Entity {
    val at = List(rows * cols) { k -> p((k / cols) / (rows - 1f), (k % cols) / (cols - 1f)) }
    fun q(i: Int, j: Int) = at[i.coerceIn(0, rows - 1) * cols + j.coerceIn(0, cols - 1)]
    val normals = List(at.size) { k -> val i = k / cols; val j = k % cols; (q(i, j + 1) - q(i, j - 1)).cross(q(i + 1, j) - q(i - 1, j)).let { if (it.len() < 1e-9f) UP else it * (1f / it.len()) } }
    val uv = List(at.size) { k -> uvs((k / cols) / (rows - 1f), (k % cols) / (cols - 1f)) }
    val idx = ArrayList<Int>()
    for (i in 0 until rows - 1) for (j in 0 until cols - 1) { val a = i * cols + j; idx += listOf(a, a + 1, a + cols + 1, a, a + cols + 1, a + cols) }
    val min = Vector3(at.minOf { it.x }, at.minOf { it.y }, at.minOf { it.z }); val max = Vector3(at.maxOf { it.x }, at.maxOf { it.y }, at.maxOf { it.z })
    return ModelEntity(MeshResource.createWithMeshModel(MeshModel(at, idx, normals, emptyList(), uv), BoundingBox(center = (min + max) * 0.5f, halfExtent = (max - min) * 0.5f), name), material)
}
