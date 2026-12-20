package com.jamesashley.ouija.kit.scene

import android.content.Context
import android.util.Log
import com.jamesashley.ouija.kit.Kit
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
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.sin

/**
 * Kevin at his desk as points (`assets/cloud/kevin.bin`, made by `tools/models/kevin_cloud.py`): [frames] poses of the
 * same [n] surface samples (a 4 s typing loop at [fps]), each sample's [shade] (its texture's brightness), and the set
 * (chair, desk, keyboard, mug, seedlings; [setFlag] 1 for the monitor). All in Kevin's own frame: x his right, y up from
 * the floor, z toward his screen. [webcam] is where the webcam sits in that frame; its picture spans [hfov] degrees
 * across at [aspect], looking [tilt] degrees down.
 */
class KevinCloud(
    val frames: Int, val n: Int, val fps: Float, val webcam: Vector3, val hfov: Float, val aspect: Float, val tilt: Float,
    val setXyz: FloatArray, val setShade: FloatArray, val setFlag: ByteArray, val shade: FloatArray, val pos: Array<FloatArray>,
    /** Each body point's colour in the webcam clip (`cloud/kevin_rgb.bin`, from `tools/models/kevin_colour.py`): r, g,
     *  b 0..1 and 1 where the webcam sees it, 0 where hidden (its colour is then whatever hides it). Null if missing. */
    val photo: FloatArray? = null,
) {
    val loopSeconds get() = frames / fps

    /** The sample [i] at time [t] (s) of the loop, eased between the two nearest frames, into [out] at [o]. */
    fun at(i: Int, t: Float, out: FloatArray, o: Int) {
        val f = ((t * fps) % frames + frames) % frames
        val a = f.toInt() % frames; val b = (a + 1) % frames; val k = f - f.toInt()
        val pa = pos[a]; val pb = pos[b]
        for (c in 0 until 3) out[o + c] = pa[i * 3 + c] + (pb[i * 3 + c] - pa[i * 3 + c]) * k
    }

    /** The middle of the head (frame 0): the average of the samples in the top 25 cm. */
    fun head(): Vector3 {
        val p = pos[0]
        var top = -1f
        for (i in 0 until n) top = maxOf(top, p[i * 3 + 1])
        var x = 0f; var y = 0f; var z = 0f; var c = 0
        for (i in 0 until n) if (p[i * 3 + 1] > top - 0.25f) { x += p[i * 3]; y += p[i * 3 + 1]; z += p[i * 3 + 2]; c++ }
        return if (c == 0) Vector3(0f, 1.2f, 0f) else Vector3(x / c, y / c - 0.05f, z / c)
    }

    companion object {
        /** Reads the flipbook, or null if it is missing or unreadable. Off the main thread. */
        fun load(context: Context): KevinCloud? = runCatching {
            val bytes = context.assets.open("cloud/kevin.bin").use { it.readBytes() }
            val b = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val magic = ByteArray(4).also { b.get(it) }
            check(String(magic) == "KVN1") { "not a Kevin file" }
            val frames = b.int; val n = b.int; val nSet = b.int; val fps = b.float
            val cam = Vector3(b.float, b.float, b.float); val hfov = b.float; val aspect = b.float; val tilt = b.float
            val setXyz = FloatArray(nSet * 3); val setShade = FloatArray(nSet); val setFlag = ByteArray(nSet)
            for (i in 0 until nSet) {
                for (c in 0 until 3) setXyz[i * 3 + c] = b.short / 1000f
                setShade[i] = (b.get().toInt() and 0xFF) / 255f
                setFlag[i] = b.get()
            }
            val shade = FloatArray(n) { (b.get().toInt() and 0xFF) / 255f }
            val pos = Array(frames) { FloatArray(n * 3).also { f -> for (k in f.indices) f[k] = b.short / 1000f } }
            Log.i(Kit.TAG, "kevin: $frames frames of $n points at $fps fps, $nSet set points, webcam (%.2f, %.2f, %.2f), %.0f deg".format(cam.x, cam.y, cam.z, hfov))
            val photo = runCatching {
                val pb = ByteBuffer.wrap(context.assets.open("cloud/kevin_rgb.bin").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
                val m = ByteArray(4).also { pb.get(it) }
                check(String(m) == "KRGB" && pb.int == n) { "not this Kevin's colours" }
                pb.int
                FloatArray(n * 4) { (pb.get().toInt() and 0xFF) / 255f }
            }.onFailure { Log.w(Kit.TAG, "kevin: no clip colours ($it)") }.getOrNull()
            KevinCloud(frames, n, fps, cam, hfov, aspect, tilt, setXyz, setShade, setFlag, shade, pos, photo)
        }.onFailure { Log.w(Kit.TAG, "kevin: no flipbook ($it); the stand-in sits in") }.getOrNull()
    }
}

/**
 * Kevin's body as one dynamic mesh of [n] points (a triangle each, all turned the same way: he is small enough that one
 * direction does), rewritten from the flipbook (the RealityKit LowLevelMesh technique, as in off-the-page's ScanMotes:
 * position, colour, uv0, uv1, updateRawMeshVertexBuffer). [rgb]: three floats a point, fixed.
 */
class BodyMesh(private val n: Int, private val rgb: FloatArray, centre: Vector3, private val r: Float) {
    val mesh: MeshResource
    private val buf = FloatArray(n * 3 * STRIDE)

    init {
        val desc = RawMeshDescriptorBuilder().use { b ->
            b.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = STRIDE * 4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3, recordByteOffset = 0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR, MeshVertexAttributeType.FLOAT4, recordByteOffset = 12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, recordByteOffset = 28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV1, MeshVertexAttributeType.FLOAT2, recordByteOffset = 36))
                .vertexCount(n * 3)
                .indexCount(n * 3)
                .indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true)
                // A dynamic mesh is culled by this box: it covers the chair and the desk round him.
                .boundingBox(BoundingBox(center = centre, halfExtent = Vector3(1.6f, 1.6f, 1.6f)))
                .addSubMesh(0, n * 3, 0, "kevin", PrimitiveType.TRIANGLES)
                .build()
        }
        for (i in 0 until n) for (k in 0 until 3) {
            val o = (i * 3 + k) * STRIDE
            buf[o + 3] = rgb[i * 3]; buf[o + 4] = rgb[i * 3 + 1]; buf[o + 5] = rgb[i * 3 + 2]; buf[o + 6] = 1f
        }
        mesh = desc.use { d ->
            RawMesh.create(d).use { raw ->
                check(raw.populateVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true }) { "vertex write refused" }
                check(raw.populateIndicesBuffer { bb -> for (i in 0 until n * 3) bb.putShort(i * 2, i.toShort()); true }) { "index write refused" }
                MeshResource.createWithRawMesh(raw, "kevin-body")
            }
        }
    }

    /**
     * Rewrites the points at [xyz] (root frame, three floats each), each a triangle facing [facing]; with [colours]
     * (three floats a point) their colours too.
     */
    fun update(xyz: FloatArray, facing: Vector3, colours: FloatArray? = null): Boolean {
        val any = if (kotlin.math.abs(facing.y) < 0.95f) UP else Vector3(1f, 0f, 0f)
        val u = facing.cross(any).normalized(); val v = facing.cross(u).normalized()
        val corner = Array(3) { k -> val a = Math.PI / 2 + k * 2 * Math.PI / 3; u * (r * cos(a).toFloat()) + v * (r * sin(a).toFloat()) }
        for (i in 0 until n) for (k in 0 until 3) {
            val o = (i * 3 + k) * STRIDE
            buf[o] = xyz[i * 3] + corner[k].x; buf[o + 1] = xyz[i * 3 + 1] + corner[k].y; buf[o + 2] = xyz[i * 3 + 2] + corner[k].z
            if (colours != null) { buf[o + 3] = colours[i * 3]; buf[o + 4] = colours[i * 3 + 1]; buf[o + 5] = colours[i * 3 + 2] }
        }
        return runCatching { mesh.updateRawMeshVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true } }.getOrDefault(false)
    }

    private companion object { const val STRIDE = 11 }
}
