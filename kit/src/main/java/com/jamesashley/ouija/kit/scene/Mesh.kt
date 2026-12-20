package com.jamesashley.ouija.kit.scene

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.BoundingBox
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.OpacityControllerComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshModel
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import com.pico.spatial.tracking.hmd.HMDTrackingProvider
import kotlinx.coroutines.delay
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.sqrt

operator fun Vector3.plus(o: Vector3) = Vector3(x + o.x, y + o.y, z + o.z)
operator fun Vector3.minus(o: Vector3) = Vector3(x - o.x, y - o.y, z - o.z)
operator fun Vector3.times(s: Float) = Vector3(x * s, y * s, z * s)
fun Vector3.cross(o: Vector3) = Vector3(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
fun Vector3.len() = sqrt(x * x + y * y + z * z)
fun Vector3.normalized(): Vector3 = len().let { if (it < 1e-6f) this else this * (1f / it) }
fun lerp(a: Vector3, b: Vector3, t: Float) = a + (b - a) * t

val UP = Vector3(0f, 1f, 0f)

/** A turn of [yaw] radians about +Y. */
fun yawQuat(yaw: Float) = Quat(UP, yaw)

/** Collects flat quads into one mesh: one draw call for a whole wall of traces or a whole cloud. */
class MeshBuilder {
    private val positions = ArrayList<Vector3>()
    private val normals = ArrayList<Vector3>()
    private val uvs = ArrayList<Vector2>()
    private val indices = ArrayList<Int>()
    private var min = Vector3(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
    private var max = Vector3(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)

    val isEmpty get() = indices.isEmpty()
    val quads get() = indices.size / 6

    private fun vertex(p: Vector3, n: Vector3, uv: Vector2 = Vector2(0f, 0f)): Int {
        positions += p; normals += n; uvs += uv
        min = Vector3(minOf(min.x, p.x), minOf(min.y, p.y), minOf(min.z, p.z))
        max = Vector3(maxOf(max.x, p.x), maxOf(max.y, p.y), maxOf(max.z, p.z))
        return positions.size - 1
    }

    /** A flat quad a-b-c-d. Drawn from both sides (the materials here never cull). */
    fun quad(a: Vector3, b: Vector3, c: Vector3, d: Vector3) {
        val n = (b - a).cross(c - a).normalized()
        val i = vertex(a, n); vertex(b, n); vertex(c, n); vertex(d, n)
        indices += i; indices += i + 1; indices += i + 2
        indices += i; indices += i + 2; indices += i + 3
    }

    /**
     * A label: a [w] x [h] quad centred on [c], its text running along [u] and upright along [v] (unit vectors), showing
     * the atlas rectangle [uv] (u0, v0 at the bottom left, u1, v1 at the top right).
     */
    fun label(c: Vector3, u: Vector3, v: Vector3, w: Float, h: Float, uv: FloatArray) {
        val a = c - u * (w / 2) - v * (h / 2); val b = c + u * (w / 2) - v * (h / 2)
        val cc = c + u * (w / 2) + v * (h / 2); val d = c - u * (w / 2) + v * (h / 2)
        val n = u.cross(v).normalized()
        val i = vertex(a, n, Vector2(uv[0], uv[1])); vertex(b, n, Vector2(uv[2], uv[1]))
        vertex(cc, n, Vector2(uv[2], uv[3])); vertex(d, n, Vector2(uv[0], uv[3]))
        indices += i; indices += i + 1; indices += i + 2
        indices += i; indices += i + 2; indices += i + 3
    }

    /**
     * A strip [width] wide from [a] to [b], lying in the plane whose normal is [n]. Its uv runs u along it in metres
     * (from [u0]) and v across it, 0 to 1: the `Tube` graph draws a line of light from them.
     */
    fun strip(a: Vector3, b: Vector3, width: Float, n: Vector3, u0: Float = 0f) {
        val d = b - a
        val l = d.len()
        if (l < 1e-6f) return
        val side = d.cross(n).normalized() * (width / 2)
        quadUv(a - side, b - side, b + side, a + side, Vector2(u0, 0f), Vector2(u0 + l, 0f), Vector2(u0 + l, 1f), Vector2(u0, 1f))
    }

    /**
     * A flat rectangular frame in the horizontal plane at height [y], centred on ([cx], [cz]): outer half-sizes
     * [hw] by [hd], [w] wide. Four mitred pieces that meet cleanly at the corners.
     */
    fun frame(cx: Float, y: Float, cz: Float, hw: Float, hd: Float, w: Float) {
        fun p(x: Float, z: Float) = Vector3(cx + x, y, cz + z)
        val iw = hw - w; val id = hd - w
        quad(p(-hw, hd), p(hw, hd), p(iw, id), p(-iw, id))
        quad(p(hw, -hd), p(-hw, -hd), p(-iw, -id), p(iw, -id))
        quad(p(-hw, -hd), p(-hw, hd), p(-iw, id), p(-iw, -id))
        quad(p(hw, hd), p(hw, -hd), p(iw, -id), p(iw, id))
    }

    /**
     * A rounded-rectangle outline centred on [c] in the plane spanned by [u] and [v] (unit vectors): outer half-sizes
     * [hw] by [hh], [w] wide, corner radius [r]. One unbroken band with no overlaps, so a see-through material shows
     * no bright corners.
     */
    fun outline(c: Vector3, u: Vector3, v: Vector3, hw: Float, hh: Float, w: Float, r: Float, seg: Int = 8) {
        val rr = r.coerceIn(w, minOf(hw, hh))
        val centres = listOf(Vector2(hw - rr, hh - rr), Vector2(-(hw - rr), hh - rr), Vector2(-(hw - rr), -(hh - rr)), Vector2(hw - rr, -(hh - rr)))
        val outer = ArrayList<Vector3>(); val inner = ArrayList<Vector3>()
        for (k in 0 until 4) for (s in 0..seg) {
            val a = (k + s.toFloat() / seg) * (Math.PI.toFloat() / 2)
            val dx = kotlin.math.cos(a); val dy = kotlin.math.sin(a)
            val o = centres[k]
            outer += c + u * (o.x + dx * rr) + v * (o.y + dy * rr)
            inner += c + u * (o.x + dx * (rr - w)) + v * (o.y + dy * (rr - w))
        }
        for (i in outer.indices) {
            val j = (i + 1) % outer.size
            quad(outer[i], outer[j], inner[j], inner[i])
        }
    }

    /** A quad a-b-c-d with its own uv at each corner (for Shader Graph materials that read uv 0). */
    fun quadUv(a: Vector3, b: Vector3, c: Vector3, d: Vector3, ua: Vector2, ub: Vector2, uc: Vector2, ud: Vector2) {
        val n = (b - a).cross(c - a).normalized()
        val i = vertex(a, n, ua); vertex(b, n, ub); vertex(c, n, uc); vertex(d, n, ud)
        indices += i; indices += i + 1; indices += i + 2
        indices += i; indices += i + 2; indices += i + 3
    }

    /** A bar from [a] to [b] seen from any side but end-on: two strips [width] wide, crossed at right angles. */
    fun rod(a: Vector3, b: Vector3, width: Float) {
        val d = (b - a).normalized()
        val any = if (kotlin.math.abs(d.y) < 0.9f) UP else Vector3(1f, 0f, 0f)
        val n1 = d.cross(any).normalized()
        strip(a, b, width, n1)
        strip(a, b, width, d.cross(n1).normalized())
    }

    /**
     * A square [size] across centred on [c], in the plane spanned by [u] and [v] (unit vectors). Its uv is v 0.5 all
     * over, the middle of a line of light (the Tube graph), so a pad on a lit trace shows solid.
     */
    fun square(c: Vector3, size: Float, u: Vector3, v: Vector3) {
        val h = size / 2
        val m = Vector2(0f, 0.5f)
        quadUv(c - u * h - v * h, c + u * h - v * h, c + u * h + v * h, c - u * h + v * h, m, m, m, m)
    }

    /** A small cube centred on [c]: a point of the cloud, seen from any side. */
    fun cube(c: Vector3, size: Float) {
        val h = size / 2
        val x = Vector3(h, 0f, 0f); val y = Vector3(0f, h, 0f); val z = Vector3(0f, 0f, h)
        for ((n, u, v) in listOf(Triple(x, y, z), Triple(y, z, x), Triple(z, x, y))) {
            for (s in listOf(1f, -1f)) {
                val f = c + n * s
                quad(f - u - v, f + u - v, f + u + v, f - u + v)
            }
        }
    }

    /** The box is a centre and half a size, not two corners: given corners, a mesh is left out of some views it should be in. */
    fun build(name: String): MeshResource =
        MeshResource.createWithMeshModel(MeshModel(positions, indices, normals, emptyList(), uvs), BoundingBox(center = (min + max) * 0.5f, halfExtent = (max - min) * 0.5f + Vector3(0.001f, 0.001f, 0.001f)), name)
}

/** An unlit see-through colour that draws over the dome and never writes depth. */
fun glow(color: Color4, opacity: Float = 1f): UnlitMaterial = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
    setBaseColor(color)
    setOpacity(opacity)
    setDepthWrite(false)
    setCullingMode(MaterialCullingMode.NONE)
}

fun meshEntity(name: String, material: Material, build: MeshBuilder.() -> Unit): Entity =
    meshEntity(name, material, MeshBuilder().apply(build))

fun meshEntity(name: String, material: Material, b: MeshBuilder): Entity {
    Log.i(Kit.TAG, "mesh $name: ${b.quads} quads")
    return ModelEntity(b.build(name), material)
}

fun Entity.place(position: Vector3, rotation: Quat = Quat.identity(), scale: Float = 1f): Entity {
    val s = Vector3(scale, scale, scale)
    components[TransformComponent::class.java]?.let {
        it.setPosition(position); it.quaternion = rotation; it.setScaleVector(s)
        components.set(it)
    } ?: components.set(TransformComponent(position, rotation, s))
    return this
}

/** Moves an entity every frame (no components.set: that round trip is only needed once). */
fun Entity.move(position: Vector3, rotation: Quat? = null, scale: Float? = null) {
    components[TransformComponent::class.java]?.apply {
        setPosition(position)
        rotation?.let { quaternion = it }
        scale?.let { setScaleVector(Vector3(it, it, it)) }
    }
}

/** Fades an entity: the first call below full adds an opacity controller, later ones set it in place. */
fun Entity.fade(opacity: Float) {
    val c = components[OpacityControllerComponent::class.java]
    if (c == null) {
        if (opacity < 0.999f) components.set(OpacityControllerComponent(opacity))
    } else if (kotlin.math.abs(c.opacity - opacity) > 0.002f) c.opacity = opacity
}

/** Where things go when they are not in the scene. */
val PARKED = Vector3(0f, -100f, 0f)

/** Where the head was at launch, in the root's frame: eye position and flat heading. */
class LaunchHead(val eye: Vector3, val yaw: Float)

/**
 * (Hindsight's LaunchHead.) Reads the head pose once tracking settles, converted into [frame] (an untransformed entity
 * at the SpatialView's root). [LaunchHead.yaw] turns -Z onto the head's flat forward. Null if no pose came in time.
 */
suspend fun readLaunchHead(frame: Entity, timeoutMs: Long = 3000L): LaunchHead? {
    val hmd = HMDTrackingProvider()
    runCatching { hmd.start() }.onFailure {
        Log.w(Kit.TAG, "launch head: no head tracking ($it)")
        return null
    }
    try {
        var waited = 0L
        while (waited <= timeoutMs) {
            val pose = runCatching { hmd.latestData.hmdPose }.getOrNull()
            val p = pose?.position
            if (pose != null && p != null && (p.x != 0f || p.y != 0f || p.z != 0f)) {
                val eye = frame.convertPositionFrom(p, null)
                val fwd = frame.convertRotationFrom(pose.rotation, null).rotateVector(Vector3(0f, 0f, -1f))
                val yaw = if (hypot(fwd.x, fwd.z) < 1e-3f) 0f else atan2(-fwd.x, -fwd.z)
                Log.i(Kit.TAG, "launch head: eye (%.2f, %.2f, %.2f) yaw %.0f deg".format(eye.x, eye.y, eye.z, Math.toDegrees(yaw.toDouble())))
                return LaunchHead(eye, yaw)
            }
            delay(100)
            waited += 100
        }
        Log.w(Kit.TAG, "launch head: no pose within $timeoutMs ms")
        return null
    } finally {
        runCatching { hmd.stop() }
    }
}
