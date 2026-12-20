package com.jamesashley.ouija.kit.scene

import android.content.Context
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * A photographed place with depth, for the far side of a [Portal]: `tools/relief/make_relief.py` writes `<name>.relief`
 * (a grid of points in the portal's frame) and `<name>.jpg`; [load] makes the entity. Seen from the eye point the tool
 * was given it is the picture exactly; as the head moves, near things slide over far ones.
 */
class Relief(val nx: Int, val ny: Int, val xyz: FloatArray) {
    /** The surface at picture position ([u], [v]), 0..1 from the left and from the top. */
    fun at(u: Float, v: Float): Vector3 {
        val o = ((v * ny).toInt().coerceIn(1, ny - 1) * (nx + 1) + (u * nx).toInt().coerceIn(1, nx - 1)) * 3
        return Vector3(xyz[o], xyz[o + 1], xyz[o + 2])
    }

    private fun mesh(name: String): MeshResource? {
        val b = BakeMesh(); b.clear()
        val p = FloatArray(12); val uv = FloatArray(8)
        for (j in 0 until ny) for (i in 0 until nx) {
            for (k in 0 until 4) {
                val ii = i + if (k == 1 || k == 2) 1 else 0; val jj = j + if (k < 2) 1 else 0
                val o = (jj * (nx + 1) + ii) * 3
                for (t in 0 until 3) p[k * 3 + t] = xyz[o + t]
                uv[k * 2] = ii.toFloat() / nx; uv[k * 2 + 1] = 1f - jj.toFloat() / ny
            }
            b.quadUv(p, uv)
        }
        return b.build(name)
    }

    companion object {
        /** The grid alone, for a scene that draws it its own way. Off the main thread. */
        fun read(context: Context, path: String): Relief {
            val bb = ByteBuffer.wrap(context.assets.open("$path.relief").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            val nx = bb.getInt(); val ny = bb.getInt()
            val f = FloatArray((nx + 1) * (ny + 1) * 3); bb.asFloatBuffer().get(f)
            return Relief(nx, ny, f)
        }

        /** Reads the two files under assets/[path] off the main thread, then builds the mesh on it. */
        suspend fun load(context: Context, path: String): Pair<Relief, Entity>? = runCatching {
            val (r, tex) = withContext(Dispatchers.IO) {
                read(context, path) to TextureResource.load("$path.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() }
            }
            val e = Entity()
            r.mesh(path)?.let { e.addChild(ModelEntity(it, flat().apply { setBaseColorTexture(tex) }).place(Vector3(0f, 0f, 0f))) }
            r to e
        }.onFailure { android.util.Log.w(com.jamesashley.ouija.kit.Kit.TAG, "relief: $path: $it") }.getOrNull()
    }
}
