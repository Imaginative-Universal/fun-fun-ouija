package com.jamesashley.ouija.kit.scene

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3

/**
 * The refresh's last two traits for the flat displays (chat, notes, the hack's console, the set pieces, the lapse
 * cards): depth and spill. Each display gets corner brackets of light 4 cm in front of its corners and a thin outline
 * 5 cm behind, a little larger, so a turn of the head shows the layers slide; and a faint pool of its colour on the
 * floor under it. Not in the library (paper) or on the noir desk (its own lamp); the Harness's panels keep their own.
 * A display's pieces are made the first time it shows, one display a frame (a mesh costs about 15 ms).
 */
class Lightwork(private val root: Entity) {
    private class Frame(val front: Entity, val back: Entity, val pool: Entity, val lit: UnlitMaterial, val dim: UnlitMaterial, val poolMat: UnlitMaterial) {
        var shown = 0f
        var at = Vector3(0f, 0f, 0f)
        var on = false
    }
    private val frames = HashMap<String, Frame>()
    private val sizes = HashMap<String, Pair<Float, Float>>()
    private val queue = ArrayDeque<String>()
    private var poolTex: TextureResource? = null

    /** This frame: the display [id], [w] x [h] metres, is up at [at] (or not). */
    fun want(id: String, on: Boolean, at: Vector3, w: Float, h: Float) {
        val f = frames[id]
        if (f == null) { if (on && id !in sizes) { sizes[id] = w to h; queue += id }; return }
        f.on = on
        if (on) f.at = at
    }

    private fun texture(): TextureResource = poolTex ?: run {
        val n = 128
        val bmp = Bitmap.createBitmap(n, n, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = 0xFFFFFFFF.toInt()
            shader = RadialGradient(n / 2f, n / 2f, n / 2f, intArrayOf(0xFFFFFFFF.toInt(), 0x66FFFFFF, 0x00FFFFFF), floatArrayOf(0f, 0.45f, 1f), Shader.TileMode.CLAMP)
        }
        Canvas(bmp).drawRect(0f, 0f, n.toFloat(), n.toFloat(), p)
        TextureResource.create(bmp, TextureCreateOption().apply { name = "lightwork-pool"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).also { poolTex = it }
    }

    private fun make(id: String) {
        val (w, h) = sizes[id] ?: return
        val hw = w / 2; val hh = h / 2
        val lit = glow(ICE, 0f); val dim = glow(ICE, 0f)
        // Front: an L at each corner, 6 cm a leg, standing 4 cm off the glass and 1.5 cm outside it.
        val front = meshEntity("lw-front-$id", lit) {
            val x = hw + 0.015f; val y = hh + 0.015f; val l = 0.06f; val z = 0.04f; val t = 0.0022f
            for (sx in listOf(-1f, 1f)) for (sy in listOf(-1f, 1f)) {
                val c = Vector3(sx * x, sy * y, z)
                rod(c, Vector3(c.x - sx * l, c.y, z), t); rod(c, Vector3(c.x, c.y - sy * l, z), t)
            }
        }.also { it.components.set(SortAsUIElementComponent(-80f)) }
        // Back: a hairline outline 5 cm behind, 3 cm larger all round, with a tick at the middle of each side.
        val back = meshEntity("lw-back-$id", dim) {
            val x = hw + 0.03f; val y = hh + 0.03f; val z = -0.05f; val t = 0.0012f
            val c = listOf(Vector3(-x, -y, z), Vector3(x, -y, z), Vector3(x, y, z), Vector3(-x, y, z))
            for (i in 0 until 4) rod(c[i], c[(i + 1) % 4], t)
            rod(Vector3(0f, y, z), Vector3(0f, y + 0.02f, z), t); rod(Vector3(0f, -y, z), Vector3(0f, -y - 0.02f, z), t)
            rod(Vector3(x, 0f, z), Vector3(x + 0.02f, 0f, z), t); rod(Vector3(-x, 0f, z), Vector3(-x - 0.02f, 0f, z), t)
        }.also { it.components.set(SortAsUIElementComponent(-470f)) }
        // The pool: an ellipse on the floor as wide as the display and a bit more, 0.9 m deep.
        val poolMat = glow(POOL, 0f).apply { setBaseColorTexture(texture()); setApplyToneMapping(false) }
        val pool = meshEntity("lw-pool-$id", poolMat) {
            val pw = w * 0.7f + 0.2f; val pd = 0.45f; val m0 = Vector2(0f, 0f)
            quadUv(Vector3(-pw, 0f, pd), Vector3(pw, 0f, pd), Vector3(pw, 0f, -pd), Vector3(-pw, 0f, -pd), m0, Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
        }.also { it.components.set(SortAsUIElementComponent(-490f)) }
        for (e in listOf(front, back, pool)) { e.place(PARKED); root.addChild(e) }
        frames[id] = Frame(front, back, pool, lit, dim, poolMat)
    }

    /**
     * One frame. [allowed]: the scene wants the frames at all; [floor]: the floor's height; [facing]: the rotation that
     * turns a display at a point to face the player.
     */
    fun update(dt: Float, allowed: Boolean, floor: Float, facing: (Vector3) -> com.pico.spatial.core.math.Quat) {
        queue.removeFirstOrNull()?.let { make(it) }
        for (f in frames.values) {
            val on = f.on && allowed
            f.shown = (f.shown + (if (on) dt / 0.6f else -dt / 0.3f)).coerceIn(0f, 1f)
            f.on = false
            if (f.shown <= 0f) { f.front.move(PARKED); f.back.move(PARKED); f.pool.move(PARKED); continue }
            val q = facing(f.at)
            f.front.move(f.at, q); f.back.move(f.at, q)
            f.pool.move(Vector3(f.at.x * 0.92f, floor + 0.004f, f.at.z * 0.92f), q)
            val k = f.shown * f.shown
            f.lit.setOpacity(0.7f * k); f.dim.setOpacity(0.22f * k); f.poolMat.setOpacity(0.16f * k)
        }
    }

    private companion object {
        val ICE = Color4(0.7f, 0.93f, 1f, 1f)
        val POOL = Color4(0.35f, 0.85f, 0.95f, 1f)
    }
}
