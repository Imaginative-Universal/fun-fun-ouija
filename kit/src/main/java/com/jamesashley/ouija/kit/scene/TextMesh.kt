package com.jamesashley.ouija.kit.scene

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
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
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector3

/**
 * Small 3D type that can show Chinese: every glyph it prints, painted once into one atlas (64 px cells, white on transparent,
 * the system monospace for Latin and the system face for Chinese), after the light table's atlas. [extra] lists every
 * non-ASCII character the scene prints (its Chinese labels and a few signs), so one texture covers both languages.
 */
class GlyphAtlas(extra: String) {
    private val chars: List<Char>
    private val uvs = HashMap<Char, FloatArray>()
    private val adv = HashMap<Char, Float>()

    init {
        val set = LinkedHashSet<Char>()
        for (c in 33..126) set.add(c.toChar())
        for (c in extra) if (c.code > 126) set.add(c)
        chars = set.toList()
    }

    /** Advance of [c] in em. */
    fun advance(c: Char): Float = if (c == ' ') 0.6f else adv[c] ?: 0.6f
    fun uv(c: Char): FloatArray? = uvs[c]

    fun paint(): TextureResource {
        val cols = 16
        val rows = (chars.size + cols - 1) / cols
        val w = cols * CELL
        var h = 64; while (h < rows * CELL) h *= 2
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val cv = Canvas(bmp)
        val mono = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = TS; textAlign = Paint.Align.CENTER }
        for ((i, c) in chars.withIndex()) {
            val x0 = (i % cols) * CELL; val y0 = (i / cols) * CELL
            val cjk = c.code >= 0x2E80
            p.typeface = if (cjk) Typeface.DEFAULT_BOLD else mono
            cv.drawText(c.toString(), x0 + CELL / 2f, y0 + BASE, p)
            adv[c] = if (cjk) 1.0f else (p.measureText(c.toString()) / TS).coerceIn(0.45f, 1f)
            uvs[c] = floatArrayOf((x0 + 1f) / w, 1f - (y0 + CELL - 1f) / h, (x0 + CELL - 1f) / w, 1f - (y0 + 1f) / h)
        }
        Log.i(Kit.TAG, "glyph atlas ${chars.size} glyphs, ${w}x$h")
        val tex = TextureResource.create(bmp, TextureCreateOption().apply { name = "kit-glyphs"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }
        bmp.recycle()
        return tex
    }

    companion object {
        const val CELL = 64
        const val TS = 44f
        const val BASE = 48f
        /** A cell's side in em. */
        const val SIDE = CELL / TS
        /** How far the cell reaches below the baseline, in em. */
        const val BELOW = (CELL - BASE) / TS
    }
}

/**
 * Up to [cap] glyph quads rewritten every frame (the rain's QuadMesh layout: position, colour, uv0, uv1), printed on
 * any plane: [text] writes a string with its baseline starting at a point, running along u and upright along v.
 * Use with a white `glow` material carrying the atlas texture; vertex colours tint the type.
 */
class TextMesh(private val atlas: GlyphAtlas, val cap: Int, name: String, centre: Vector3, half: Vector3) {
    private val buf = FloatArray(cap * 4 * STRIDE)
    val mesh: MeshResource
    private var n = 0
    private var lastN = 0

    init {
        require(cap * 4 <= 65535) { "too many glyphs for a 16-bit index" }
        for (i in 0 until cap * 4) { val o = i * STRIDE; buf[o + 3] = 1f; buf[o + 4] = 1f; buf[o + 5] = 1f; buf[o + 6] = 1f }
        val desc = RawMeshDescriptorBuilder().use { b ->
            b.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = STRIDE * 4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3, recordByteOffset = 0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR, MeshVertexAttributeType.FLOAT4, recordByteOffset = 12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, recordByteOffset = 28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV1, MeshVertexAttributeType.FLOAT2, recordByteOffset = 36))
                .vertexCount(cap * 4)
                .indexCount(cap * 6)
                .indexType(MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(true)
                .boundingBox(BoundingBox(center = centre, halfExtent = half))
                .addSubMesh(0, cap * 6, 0, name, PrimitiveType.TRIANGLES)
                .build()
        }
        mesh = desc.use { d ->
            RawMesh.create(d).use { raw ->
                check(raw.populateVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true }) { "vertex write refused" }
                check(raw.populateIndicesBuffer { bb ->
                    val order = intArrayOf(0, 1, 2, 0, 2, 3)
                    for (i in 0 until cap) for (k in 0 until 6) bb.putShort((i * 6 + k) * 2, (i * 4 + order[k]).toShort())
                    true
                }) { "index write refused" }
                MeshResource.createWithRawMesh(raw, name)
            }
        }
    }

    private var cr = 1f; private var cg = 1f; private var cb = 1f

    fun begin() { n = 0 }
    fun color(r: Float, g: Float, b: Float) { cr = r; cg = g; cb = b }

    private fun put(v: Int, x: Float, y: Float, z: Float, u: Float, w: Float) {
        val o = v * STRIDE
        buf[o] = x; buf[o + 1] = y; buf[o + 2] = z
        buf[o + 3] = cr; buf[o + 4] = cg; buf[o + 5] = cb; buf[o + 6] = 1f
        buf[o + 7] = u; buf[o + 8] = w
    }

    /** Width of [s] at size [size] (metres a em). */
    fun width(s: String, size: Float): Float { var a = 0f; for (c in s) a += atlas.advance(c); return a * size }

    /**
     * Prints [s] at [size] metres an em, its baseline starting at (x, y, z) along unit (ux, uy, uz) and upright along
     * unit (vx, vy, vz). [align] 0 left, 0.5 centred, 1 right. Returns false when the mesh is full.
     */
    fun text(s: String, x: Float, y: Float, z: Float, ux: Float, uy: Float, uz: Float, vx: Float, vy: Float, vz: Float,
             size: Float, align: Float = 0f): Boolean {
        var pen = -width(s, size) * align
        val side = GlyphAtlas.SIDE * size
        val below = GlyphAtlas.BELOW * size
        for (c in s) {
            val a = atlas.advance(c) * size
            val uv = atlas.uv(c)
            if (uv != null) {
                if (n >= cap) return false
                val xc = pen + a / 2f
                val l = xc - side / 2f; val r = xc + side / 2f
                val bt = -below; val tp = side - below
                val v = n * 4
                put(v, x + ux * l + vx * bt, y + uy * l + vy * bt, z + uz * l + vz * bt, uv[0], uv[1])
                put(v + 1, x + ux * r + vx * bt, y + uy * r + vy * bt, z + uz * r + vz * bt, uv[2], uv[1])
                put(v + 2, x + ux * r + vx * tp, y + uy * r + vy * tp, z + uz * r + vz * tp, uv[2], uv[3])
                put(v + 3, x + ux * l + vx * tp, y + uy * l + vy * tp, z + uz * l + vz * tp, uv[0], uv[3])
                n++
            }
            pen += a
        }
        return true
    }

    /** Collapses what was printed last time but not now, and uploads. */
    fun end(): Boolean {
        if (n == 0 && lastN == 0) return true
        for (q in n until lastN) for (k in 0 until 4) { val o = (q * 4 + k) * STRIDE; buf[o] = 0f; buf[o + 1] = 0f; buf[o + 2] = 0f }
        lastN = n
        return runCatching { mesh.updateRawMeshVertexBuffer(0) { bb -> bb.asFloatBuffer().put(buf); true } }.getOrDefault(false)
    }

    private companion object { const val STRIDE = 11 }
}
