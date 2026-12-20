package com.jamesashley.ouija.kit.scene

import com.pico.spatial.core.ecs.CollisionComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.InteractableComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.PhysicsMaterialResource
import com.pico.spatial.core.ecs.resource.ShapeResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * Shared building blocks: the dimming dome, additive light, pick boxes, rings and discs of light, easing.
 *
 * Light on PICO: ADD draws nothing over a bare lit passthrough room (kusama-pico), so a scene that wants glowing
 * additive light puts up the [Dimmer] first; TRANSPARENT unlit ([glow]) shows over a lit room. There is no bloom:
 * a bright line is drawn twice, a thin bright core and a wide dim sleeve ([MeshBuilder.glowLine]).
 */

const val TAU = (2 * PI).toFloat()
val X_AXIS = Vector3(1f, 0f, 0f)
val Z_AXIS = Vector3(0f, 0f, 1f)

/** Additive unlit light: colour adds to what is behind; black draws nothing. Fade it by darkening [color]. */
fun light(color: Color4): UnlitMaterial = UnlitMaterial.create(BlendingMode.ADD).apply {
    setBaseColor(color); setCullingMode(MaterialCullingMode.NONE); setDepthWrite(false); setApplyToneMapping(false)
}

fun Color4.scaled(k: Float) = Color4(red * k, green * k, blue * k, alpha)
fun mix(a: Color4, b: Color4, k: Float) = Color4(a.red + (b.red - a.red) * k, a.green + (b.green - a.green) * k, a.blue + (b.blue - a.blue) * k, a.alpha + (b.alpha - a.alpha) * k)
/** An sRGB hex colour (0xRRGGBB) as a Color4. */
fun hex(rgb: Int, a: Float = 1f) = Color4(((rgb shr 16) and 255) / 255f, ((rgb shr 8) and 255) / 255f, (rgb and 255) / 255f, a)

fun ease(v: Float, to: Float, dt: Float, s: Float) = v + (to - v) * (dt / s).coerceAtMost(1f)
fun smooth(t: Float) = t.coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
fun Float.clamp01() = coerceIn(0f, 1f)

/**
 * A dark dome round the player (Hindsight's: a 2.8 m sphere drew on the emulator where an 8 m one did not), sorted
 * first so it is behind everything. [level] 0 is the bare room, 1 black.
 */
class Dimmer(root: Entity, eye: Float, private val tint: Color4 = Color4(0f, 0.004f, 0.012f, 1f), radius: Float = 2.8f) {
    private val mat = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply {
        setBaseColor(tint); setOpacity(0f); setDepthWrite(false); setCullingMode(MaterialCullingMode.NONE)
    }
    val entity: Entity = ModelEntity(MeshResource.createSphere(radius), mat).place(Vector3(0f, eye, 0f)).also {
        it.components.set(SortAsUIElementComponent(-1000f)); root.addChild(it)
    }
    var level = 0f
        set(v) { field = v.clamp01(); mat.setOpacity(field) }
    fun color(c: Color4) = mat.setBaseColor(c)
    fun follow(eye: Vector3) = entity.move(eye)
}

/** Makes [e] a target for taps and drags (gaze-and-pinch, or the mouse on the emulator), with a box [size] metres. */
fun pickable(e: Entity, size: Vector3) {
    e.components.set(InteractableComponent())
    e.components.set(CollisionComponent(collisionShape = listOf(ShapeResource.createBox(size)), physicsMaterial = PhysicsMaterialResource()))
}

/** A sphere of [radius] as a pick target. */
fun pickableSphere(e: Entity, radius: Float) {
    e.components.set(InteractableComponent())
    e.components.set(CollisionComponent(collisionShape = listOf(ShapeResource.createSphere(radius)), physicsMaterial = PhysicsMaterialResource()))
}

/** Rotation turning +y onto [dir]. */
fun upTo(dir: Vector3): Quat {
    val d = dir.normalized()
    val axis = UP.cross(d)
    val s = axis.len()
    val c = UP.x * d.x + UP.y * d.y + UP.z * d.z
    if (s < 1e-5f) return if (c > 0f) Quat.identity() else Quat(X_AXIS, PI.toFloat())
    return Quat(axis * (1f / s), kotlin.math.atan2(s, c))
}

/** Two perpendicular unit vectors across [n]. */
fun basis(n: Vector3): Pair<Vector3, Vector3> {
    val a = if (kotlin.math.abs(n.y) < 0.9f) UP else X_AXIS
    val u = a.cross(n).normalized()
    return u to n.cross(u).normalized()
}

/** A ring of rods: centre [c], normal [n], [r] radius, [w] width, [seg] segments, from angle [a0] over [arc]. */
fun MeshBuilder.ring(c: Vector3, n: Vector3, r: Float, w: Float, seg: Int = 48, a0: Float = 0f, arc: Float = TAU) {
    val (u, v) = basis(n)
    fun p(a: Float) = c + u * (r * cos(a)) + v * (r * sin(a))
    for (i in 0 until seg) rod(p(a0 + arc * i / seg), p(a0 + arc * (i + 1) / seg), w)
}

/** A flat band (an annulus) of [r0]..[r1] facing [n]. */
fun MeshBuilder.band(c: Vector3, n: Vector3, r0: Float, r1: Float, seg: Int = 48, a0: Float = 0f, arc: Float = TAU) {
    val (u, v) = basis(n)
    fun p(a: Float, r: Float) = c + u * (r * cos(a)) + v * (r * sin(a))
    for (i in 0 until seg) {
        val a = a0 + arc * i / seg; val b = a0 + arc * (i + 1) / seg
        quad(p(a, r0), p(b, r0), p(b, r1), p(a, r1))
    }
}

/** Tick marks round a ring: [count] ticks from [r0] to [r1], every [major]th one longer by [extra]. */
fun MeshBuilder.ticks(c: Vector3, n: Vector3, r0: Float, r1: Float, count: Int, w: Float, major: Int = 0, extra: Float = 0f) {
    val (u, v) = basis(n)
    for (i in 0 until count) {
        val a = TAU * i / count
        val d = u * cos(a) + v * sin(a)
        val out = if (major > 0 && i % major == 0) r1 + extra else r1
        rod(c + d * r0, c + d * out, w)
    }
}

/** An open cylinder's wire: [rings] rings and [ribs] lines along it, axis [n], from [c] up [h]. */
fun MeshBuilder.cage(c: Vector3, n: Vector3, r: Float, h: Float, w: Float, rings: Int = 3, ribs: Int = 12) {
    val (u, v) = basis(n)
    for (k in 0 until rings) ring(c + n * (h * k / (rings - 1).coerceAtLeast(1)), n, r, w, 40)
    for (i in 0 until ribs) {
        val a = TAU * i / ribs
        val d = u * (r * cos(a)) + v * (r * sin(a))
        rod(c + d, c + d + n * h, w)
    }
}

/** A line of light without bloom: a thin core and a wider, dimmer sleeve (draw it with a second, dim material). */
fun MeshBuilder.glowLine(a: Vector3, b: Vector3, core: Float) = rod(a, b, core)

/** A disc facing [n] made of [seg] wedges. */
fun MeshBuilder.disc(c: Vector3, n: Vector3, r: Float, seg: Int = 48) = band(c, n, 0f, r, seg)

/** A box's twelve edges as rods. */
fun MeshBuilder.wireBox(c: Vector3, h: Vector3, w: Float) {
    fun p(x: Int, y: Int, z: Int) = Vector3(c.x + x * h.x, c.y + y * h.y, c.z + z * h.z)
    for (a in listOf(-1, 1)) for (b in listOf(-1, 1)) {
        rod(p(-1, a, b), p(1, a, b), w); rod(p(a, -1, b), p(a, 1, b), w); rod(p(a, b, -1), p(a, b, 1), w)
    }
}

/** Opaque, unlit, coloured by its vertices (linear): baked scenery, such as the land behind a [Portal]. */
fun flat(): UnlitMaterial = UnlitMaterial.create().apply {
    setBaseColor(Color4(1f, 1f, 1f, 1f)); setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false)
}

/** A flat ring facing +z, [r0] inside to [r1] outside, for the `Rim` graph: uv u round it (0..1), v 0 at [r0] .. 1 at [r1]. */
fun MeshBuilder.rimBand(r0: Float, r1: Float, seg: Int = 96) {
    fun p(i: Int, r: Float) = TAU.let { val a = it * i / seg; Vector3(r * cos(a), r * sin(a), 0f) }
    for (i in 0 until seg) {
        val a = i.toFloat() / seg; val b = (i + 1f) / seg
        quadUv(p(i, r0), p(i + 1, r0), p(i + 1, r1), p(i, r1),
            com.pico.spatial.core.math.Vector2(a, 0f), com.pico.spatial.core.math.Vector2(b, 0f),
            com.pico.spatial.core.math.Vector2(b, 1f), com.pico.spatial.core.math.Vector2(a, 1f))
    }
}

/** A quad facing +z centred on ([x], [y]), [w] x [h], uv 0..1. */
fun MeshBuilder.card(w: Float, h: Float, x: Float = 0f, y: Float = 0f, z: Float = 0f) {
    val v = { a: Float, b: Float -> com.pico.spatial.core.math.Vector2(a, b) }
    quadUv(Vector3(x - w / 2, y - h / 2, z), Vector3(x + w / 2, y - h / 2, z), Vector3(x + w / 2, y + h / 2, z), Vector3(x - w / 2, y + h / 2, z),
        v(0f, 0f), v(1f, 0f), v(1f, 1f), v(0f, 1f))
}
