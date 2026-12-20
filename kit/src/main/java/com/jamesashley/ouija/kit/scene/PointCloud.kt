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
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * Points for "Outside"'s lidar look, kept as flat arrays (x, y, z, then r, g, b per point: [Points]). Sampling is pure
 * and safe off the main thread; [mesh] (main thread) turns a set into a static raw mesh, each point one small triangle
 * turned to face a given direction (off-the-page's proven layout: position, colour, uv0, uv1).
 */
object PointCloud {
    /** A set of points: [xyz] three floats each, [rgb] three floats each. */
    class Points(val xyz: FloatArray, val rgb: FloatArray) {
        val size get() = xyz.size / 3
        fun at(i: Int) = Vector3(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2])
    }

    /** Grows a list of points: positions, normals (for the floor finder), colours later. */
    class Bag {
        var xyz = FloatArray(3 * 1024); var nrm = FloatArray(3 * 1024); var n = 0
        fun add(p: Vector3, nm: Vector3) {
            if ((n + 1) * 3 > xyz.size) { xyz = xyz.copyOf(xyz.size * 2); nrm = nrm.copyOf(nrm.size * 2) }
            xyz[n * 3] = p.x; xyz[n * 3 + 1] = p.y; xyz[n * 3 + 2] = p.z
            nrm[n * 3] = nm.x; nrm[n * 3 + 1] = nm.y; nrm[n * 3 + 2] = nm.z
            n++
        }
        fun at(i: Int) = Vector3(xyz[i * 3], xyz[i * 3 + 1], xyz[i * 3 + 2])
        fun normal(i: Int) = Vector3(nrm[i * 3], nrm[i * 3 + 1], nrm[i * 3 + 2])
    }

    /** [count] points spread over triangles [tris] (nine floats each) by area. */
    fun sample(tris: FloatArray, count: Int, rnd: Random, into: Bag = Bag()): Bag {
        val t = tris.size / 9
        if (t == 0) return into
        val cum = DoubleArray(t)
        var total = 0.0
        for (i in 0 until t) {
            total += area(tris, i).toDouble()
            cum[i] = total
        }
        if (total <= 0.0) return into
        repeat(count) {
            val x = rnd.nextDouble() * total
            var lo = 0; var hi = t - 1
            while (lo < hi) { val mid = (lo + hi) / 2; if (cum[mid] < x) lo = mid + 1 else hi = mid }
            val o = lo * 9
            val a = Vector3(tris[o], tris[o + 1], tris[o + 2]); val b = Vector3(tris[o + 3], tris[o + 4], tris[o + 5]); val c = Vector3(tris[o + 6], tris[o + 7], tris[o + 8])
            var u = rnd.nextFloat(); var v = rnd.nextFloat()
            if (u + v > 1f) { u = 1f - u; v = 1f - v }
            into.add(a + (b - a) * u + (c - a) * v, (b - a).cross(c - a).normalized())
        }
        return into
    }

    private fun area(t: FloatArray, i: Int): Float {
        val o = i * 9
        val ux = t[o + 3] - t[o]; val uy = t[o + 4] - t[o + 1]; val uz = t[o + 5] - t[o + 2]
        val vx = t[o + 6] - t[o]; val vy = t[o + 7] - t[o + 1]; val vz = t[o + 8] - t[o + 2]
        val cx = uy * vz - uz * vy; val cy = uz * vx - ux * vz; val cz = ux * vy - uy * vx
        return 0.5f * sqrt(cx * cx + cy * cy + cz * cz)
    }

    /**
     * Shapes for the code-drawn set (Kevin, his chair and desk), as triangles in a local frame: [Shapes.tris] grows as
     * boxes, ellipsoids and capsules are added, ready for [sample].
     */
    class Shapes {
        private var t = FloatArray(9 * 256); private var n = 0
        val tris get() = t.copyOf(n * 9)
        fun tri(a: Vector3, b: Vector3, c: Vector3) {
            if ((n + 1) * 9 > t.size) t = t.copyOf(t.size * 2)
            val o = n * 9
            t[o] = a.x; t[o + 1] = a.y; t[o + 2] = a.z; t[o + 3] = b.x; t[o + 4] = b.y; t[o + 5] = b.z; t[o + 6] = c.x; t[o + 7] = c.y; t[o + 8] = c.z
            n++
        }
        private fun quad(a: Vector3, b: Vector3, c: Vector3, d: Vector3) { tri(a, b, c); tri(a, c, d) }

        /** An axis-aligned box centred on [c], [size] across (x, y, z). */
        fun box(c: Vector3, size: Vector3) {
            val h = size * 0.5f
            fun p(sx: Int, sy: Int, sz: Int) = Vector3(c.x + sx * h.x, c.y + sy * h.y, c.z + sz * h.z)
            quad(p(-1, -1, 1), p(1, -1, 1), p(1, 1, 1), p(-1, 1, 1)); quad(p(1, -1, -1), p(-1, -1, -1), p(-1, 1, -1), p(1, 1, -1))
            quad(p(-1, 1, 1), p(1, 1, 1), p(1, 1, -1), p(-1, 1, -1)); quad(p(-1, -1, -1), p(1, -1, -1), p(1, -1, 1), p(-1, -1, 1))
            quad(p(1, -1, 1), p(1, -1, -1), p(1, 1, -1), p(1, 1, 1)); quad(p(-1, -1, -1), p(-1, -1, 1), p(-1, 1, 1), p(-1, 1, -1))
        }

        /** An ellipsoid centred on [c] with radii [r]. */
        fun ellipsoid(c: Vector3, r: Vector3, seg: Int = 12) {
            fun p(i: Int, j: Int): Vector3 {
                val th = Math.PI * i / seg; val ph = 2 * Math.PI * j / seg
                return Vector3(c.x + r.x * (sin(th) * cos(ph)).toFloat(), c.y + r.y * cos(th).toFloat(), c.z + r.z * (sin(th) * sin(ph)).toFloat())
            }
            for (i in 0 until seg) for (j in 0 until seg) quad(p(i, j), p(i + 1, j), p(i + 1, j + 1), p(i, j + 1))
        }

        /** A rounded limb from [a] to [b], radius [r] (a tube with ball ends). */
        fun capsule(a: Vector3, b: Vector3, r: Float, seg: Int = 10) {
            val d = (b - a).normalized()
            val any = if (kotlin.math.abs(d.y) < 0.9f) UP else Vector3(1f, 0f, 0f)
            val u = d.cross(any).normalized(); val v = d.cross(u).normalized()
            fun ring(p: Vector3, k: Int) = p + u * (r * cos(2 * Math.PI * k / seg).toFloat()) + v * (r * sin(2 * Math.PI * k / seg).toFloat())
            for (k in 0 until seg) quad(ring(a, k), ring(b, k), ring(b, k + 1), ring(a, k + 1))
            ellipsoid(a, Vector3(r, r, r), 6); ellipsoid(b, Vector3(r, r, r), 6)
        }

        /** An upright cylinder (no ends) centred on [c]: a mug, a desk leg. */
        fun cylinder(c: Vector3, r: Float, h: Float, seg: Int = 12) {
            for (k in 0 until seg) {
                val a0 = 2 * Math.PI * k / seg; val a1 = 2 * Math.PI * (k + 1) / seg
                val p0 = Vector3(c.x + r * cos(a0).toFloat(), c.y - h / 2, c.z + r * sin(a0).toFloat())
                val p1 = Vector3(c.x + r * cos(a1).toFloat(), c.y - h / 2, c.z + r * sin(a1).toFloat())
                quad(p0, p1, p1 + UP * h, p0 + UP * h)
            }
        }
    }

    /** A lidar ramp (Turbo, polynomial fit) for [x] 0..1: blue low, green, yellow, red high. */
    fun turbo(x0: Float): Triple<Float, Float, Float> {
        val x = x0.coerceIn(0f, 1f)
        fun poly(vararg c: Float): Float { var s = 0f; var p = 1f; for (k in c) { s += k * p; p *= x }; return s.coerceIn(0f, 1f) }
        return Triple(
            poly(0.13572138f, 4.61539260f, -42.66032258f, 132.13108234f, -152.94239396f, 59.28637943f),
            poly(0.09140261f, 2.19418839f, 4.84296658f, -14.18503333f, 4.27729857f, 2.82956604f),
            poly(0.10667330f, 12.64194608f, -60.58204836f, 110.36276771f, -89.90310912f, 27.34824973f),
        )
    }

    /** Plasma (polynomial fit, checked against matplotlib to 0.02) for [x0] 0..1: deep violet, magenta, orange, yellow. */
    fun plasma(x0: Float): Triple<Float, Float, Float> {
        val x = x0.coerceIn(0f, 1f)
        fun poly(vararg c: Float): Float { var s = 0f; var p = 1f; for (k in c) { s += k * p; p *= x }; return s.coerceIn(0f, 1f) }
        return Triple(
            poly(0.05873234f, 2.17651463f, -2.68946048f, 6.13034835f, -11.10743619f, 10.02306558f, -3.65871384f),
            poly(0.02333671f, 0.23838342f, -7.45585114f, 42.34618815f, -82.66631109f, 71.41361770f, -22.93153465f),
            poly(0.54334018f, 0.75396046f, 3.11079994f, -28.51885465f, 60.13984767f, -54.07218656f, 18.19190779f),
        )
    }

    /** What one scan from a point keeps: [bag] its points, [intensity] each one's return 0..1, [seen] the share of the
     *  surface it could see (low when it stands in a wall). */
    class Scan(val bag: Bag, val intensity: FloatArray, val seen: Float)
    // (A [count] of 0 only measures [Scan.seen].)

    /**
     * A spinning lidar's view of a surface sampled densely as [dense], from [from]: what real scans look like (Ouster
     * and terrestrial-laser images, 16 Dec), not an even dusting. Its beams are cones [BEAM_STEP] apart in elevation, so
     * points lie on lines (rings on the floor round the scanner, lines along the walls) that spread with range; it sees
     * only the nearest surface along each ray, so things cast shadows of no points behind them ([occluders], three
     * floats each, add to that: Kevin and his set); points thin with range; and each return's strength is how square
     * the surface faced the beam, fading with distance. At most [count] points. Pure; off the main thread.
     */
    fun scan(dense: Bag, from: Vector3, occluders: FloatArray, count: Int, rnd: Random): Scan {
        val near = FloatArray(AZ_CELLS * EL_CELLS) { Float.MAX_VALUE }
        fun cell(dx: Float, dy: Float, dz: Float, r: Float): Int {
            val az = ((kotlin.math.atan2(dx, dz) / (2 * Math.PI.toFloat()) + 0.5f) * AZ_CELLS).toInt().coerceIn(0, AZ_CELLS - 1)
            val el = ((kotlin.math.asin((dy / r).coerceIn(-1f, 1f)) / Math.PI.toFloat() + 0.5f) * EL_CELLS).toInt().coerceIn(0, EL_CELLS - 1)
            return el * AZ_CELLS + az
        }
        for (i in 0 until dense.n) {
            val dx = dense.xyz[i * 3] - from.x; val dy = dense.xyz[i * 3 + 1] - from.y; val dz = dense.xyz[i * 3 + 2] - from.z
            val r = sqrt(dx * dx + dy * dy + dz * dz)
            if (r < MIN_RANGE) continue
            val c = cell(dx, dy, dz, r)
            if (r < near[c]) near[c] = r
        }
        // Occluders are sparse: each one blocks its cell and the cells round it.
        for (i in 0 until occluders.size / 3) {
            val dx = occluders[i * 3] - from.x; val dy = occluders[i * 3 + 1] - from.y; val dz = occluders[i * 3 + 2] - from.z
            val r = sqrt(dx * dx + dy * dy + dz * dz)
            if (r < MIN_RANGE) continue
            val c = cell(dx, dy, dz, r)
            val el = c / AZ_CELLS; val az = c % AZ_CELLS
            for (de in -1..1) for (da in -1..1) {
                val e = el + de; if (e < 0 || e >= EL_CELLS) continue
                val k = e * AZ_CELLS + (az + da + AZ_CELLS) % AZ_CELLS
                if (r < near[k]) near[k] = r
            }
        }
        val out = Bag(); val inten = ArrayList<Float>()
        var visible = 0
        for (i in 0 until dense.n) {
            val dx = dense.xyz[i * 3] - from.x; val dy = dense.xyz[i * 3 + 1] - from.y; val dz = dense.xyz[i * 3 + 2] - from.z
            val r = sqrt(dx * dx + dy * dy + dz * dz)
            if (r < MIN_RANGE) continue
            if (r > near[cell(dx, dy, dz, r)] + 0.04f + 0.03f * r) continue
            visible++
            if (count == 0) continue
            val beam = kotlin.math.asin((dy / r).coerceIn(-1f, 1f)) / BEAM_STEP
            if (kotlin.math.abs(beam - kotlin.math.round(beam)) > BEAM_BAND) continue
            if (rnd.nextFloat() > (THIN_AT / r).coerceAtMost(1f)) continue
            val nx = dense.nrm[i * 3]; val ny = dense.nrm[i * 3 + 1]; val nz = dense.nrm[i * 3 + 2]
            val facing = kotlin.math.abs(nx * dx + ny * dy + nz * dz) / r
            val strength = (0.12f + 0.88f * facing) / (1f + (r / 5f) * (r / 5f)) * (0.85f + 0.3f * rnd.nextFloat())
            out.add(dense.at(i), dense.normal(i)); inten += strength.coerceIn(0f, 1f)
        }
        // Too many: keep a random [count] of them.
        var kept = out
        var ki = inten.toFloatArray()
        if (out.n > count) {
            val idx = (0 until out.n).shuffled(rnd).take(count)
            kept = Bag(); val k2 = FloatArray(count)
            for ((j, i) in idx.withIndex()) { kept.add(out.at(i), out.normal(i)); k2[j] = ki[i] }
            ki = k2
        }
        return Scan(kept, ki, if (dense.n == 0) 0f else visible / dense.n.toFloat())
    }

    private const val AZ_CELLS = 720
    private const val EL_CELLS = 360
    private const val MIN_RANGE = 0.3f
    /** Beam spacing in elevation (an OS1-64's is 0.7 degrees over 45; a room wants more beams, so a little wider). */
    private const val BEAM_STEP = 0.9f * Math.PI.toFloat() / 180f
    /** How far off a beam, in beam steps, a point may lie and still be on its line. */
    private const val BEAM_BAND = 0.08f
    /** Range out to which no point is thinned; past it, kept in proportion. */
    private const val THIN_AT = 3f

    /** Position 3, colour 4, uv0 2, uv1 2 (off-the-page's ScanMotes layout, shown on a headset). */
    private const val STRIDE = 11

    /**
     * One static mesh of [p]'s points from [from] (inclusive) to [to], each a triangle of circumradius [r] facing
     * [facing] (a function of the point: the direction it should face). Main thread.
     */
    fun mesh(name: String, p: Points, from: Int, to: Int, r: Float, facing: (Vector3) -> Vector3): MeshResource? {
        val pts = to - from
        if (pts <= 0) return null
        val verts = pts * 3
        val buf = FloatArray(verts * STRIDE)
        var minX = Float.MAX_VALUE; var minY = Float.MAX_VALUE; var minZ = Float.MAX_VALUE
        var maxX = -Float.MAX_VALUE; var maxY = -Float.MAX_VALUE; var maxZ = -Float.MAX_VALUE
        var o = 0
        for (i in from until to) {
            val c = p.at(i)
            val d = facing(c)
            val any = if (kotlin.math.abs(d.y) < 0.95f) UP else Vector3(1f, 0f, 0f)
            val u = d.cross(any).normalized(); val v = d.cross(u).normalized()
            for (k in 0 until 3) {
                val a = (Math.PI / 2 + k * 2 * Math.PI / 3)
                val q = c + u * (r * cos(a).toFloat()) + v * (r * sin(a).toFloat())
                buf[o] = q.x; buf[o + 1] = q.y; buf[o + 2] = q.z
                buf[o + 3] = p.rgb[i * 3]; buf[o + 4] = p.rgb[i * 3 + 1]; buf[o + 5] = p.rgb[i * 3 + 2]; buf[o + 6] = 1f
                o += STRIDE
                if (q.x < minX) minX = q.x; if (q.y < minY) minY = q.y; if (q.z < minZ) minZ = q.z
                if (q.x > maxX) maxX = q.x; if (q.y > maxY) maxY = q.y; if (q.z > maxZ) maxZ = q.z
            }
        }
        val center = Vector3((minX + maxX) / 2, (minY + maxY) / 2, (minZ + maxZ) / 2)
        val half = Vector3((maxX - minX) / 2 + 0.05f, (maxY - minY) / 2 + 0.05f, (maxZ - minZ) / 2 + 0.05f)
        val wide = verts > 65535
        val descriptor = RawMeshDescriptorBuilder().use { b ->
            b.streamLayout(RawMeshStreamLayout(bufferSlot = 0, stride = STRIDE * 4))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.POSITION, MeshVertexAttributeType.FLOAT3, recordByteOffset = 0))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.COLOR, MeshVertexAttributeType.FLOAT4, recordByteOffset = 12))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV0, MeshVertexAttributeType.FLOAT2, recordByteOffset = 28))
                .streamAttribute(RawMeshStreamAttribute(MeshVertexAttribute.UV1, MeshVertexAttributeType.FLOAT2, recordByteOffset = 36))
                .vertexCount(verts)
                .indexCount(verts)
                .indexType(if (wide) MeshIndexSizeType.UNSIGNED_INT else MeshIndexSizeType.UNSIGNED_SHORT)
                .isDynamic(false)
                .boundingBox(BoundingBox(center = center, halfExtent = half))
                .addSubMesh(0, verts, 0, "points", PrimitiveType.TRIANGLES)
                .build()
        }
        return descriptor.use { desc ->
            RawMesh.create(desc).use { raw ->
                check(raw.populateVertexBuffer(0) { b -> b.asFloatBuffer().put(buf); true }) { "vertex write refused" }
                check(raw.populateIndicesBuffer { b ->
                    for (i in 0 until verts) if (wide) b.putInt(i * 4, i) else b.putShort(i * 2, i.toShort())
                    true
                }) { "index write refused" }
                MeshResource.createWithRawMesh(raw, "cloud-$name")
            }
        }
    }
}
