package com.jamesashley.ouija.room

import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.UP
import com.jamesashley.ouija.kit.scene.cross
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/** The player's name, burning into the walls of their own room as often as they have signed it (Arcana Lab's Dissolve). */
class Names(private val ctx: SceneContext) {
    // Three hands of it, so that they do not all burn together.
    private val fires: List<Params> = (0 until 3).mapNotNull { Shaders.params("Dissolve") { set("Sweep", 1f); set("Amount", 0f); set("Gain", 0f); set("Flicker", 0.5f); set("Color", Color4(0.85f, 0.035f, 0.01f, 1f)); set("Hot", Color4(1f, 0.55f, 0.16f, 1f)) } }
    private val up = ArrayList<Entity>()
    private var age = -1f
    private var going = -1f

    fun show(name: String, count: Int) {
        clear()
        if (fires.isEmpty() || name.isEmpty()) return
        val t = paint(name) ?: return
        // A short name fills little of its picture: that is drawn larger.
        val grow = (6.5f / name.length).coerceIn(1f, 1.9f)
        for (f in fires) runCatching { f.material.setParameter("Mask", t) }.onFailure { Log.w(Kit.TAG, "names: no mask ($it)") }
        val rnd = Random(count)
        for ((i, p) in spots(count, rnd).withIndex()) {
            val (at, normal) = p
            val right = UP.cross(normal).normalized(); val w = (0.75f + 0.5f * rnd.nextFloat()) * grow; val tilt = (rnd.nextFloat() - 0.5f) * 0.24f
            val a = right * (w * cos(tilt)) + UP * (w * sin(tilt)); val b = (UP * cos(tilt) - right * sin(tilt)) * (w / 4f)
            val o = at - a * 0.5f - b * 0.5f
            up += meshEntity("name", fires[i % fires.size].material) { quadUv(o, o + a, o + a + b, o + b, Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f)) }
                .place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(-40f)); ctx.root.addChild(it) }
        }
        age = 0f; going = -1f
        Log.i(Kit.TAG, "names: ${up.size} on the walls")
    }

    /** Places on the real walls ahead of the player and at their sides, nearest the middle first; in the air where there are none. */
    private fun spots(n: Int, rnd: Random): List<Pair<Vector3, Vector3>> {
        val out = ArrayList<Pair<Vector3, Vector3>>()
        val walls = ctx.walls.spans(ctx.root).filter { it.width > 1f && it.height > 1.4f }
        if (walls.isNotEmpty()) repeat(400) {
            if (out.size >= n) return@repeat
            val w = walls.random(rnd)
            val q = w.base + w.along * ((rnd.nextFloat() - 0.5f) * (w.width - 0.9f).coerceAtLeast(0.1f)) + w.normal * 0.02f
            val p = Vector3(q.x, ctx.floor + w.base.y + 0.7f + rnd.nextFloat() * (w.height - 1.0f).coerceAtMost(1.5f), q.z)
            val dx = p.x - ctx.eye.x; val dz = p.z - ctx.eye.z; val d = hypot(dx, dz)
            if (d !in 0.7f..6f || (dx * ctx.look.x + dz * ctx.look.z) / d < 0.1f) return@repeat
            if (out.any { (o, _) -> kotlin.math.abs(o.y - p.y) < 0.26f && hypot(o.x - p.x, o.z - p.z) < 1.0f }) return@repeat
            out += p to w.normal
        }
        while (out.size < n && walls.isEmpty()) {
            val i = out.size; val a = ctx.yaw + (i % 5 - 2) * 0.5f; val y = ctx.eyeHeight - 0.35f + 0.33f * (i / 5) + 0.1f * (i % 2)
            out += Vector3(ctx.eye.x - sin(a) * 2.1f, y, ctx.eye.z - cos(a) * 2.1f) to Vector3(sin(a), 0f, cos(a))
        }
        return out
    }

    private fun paint(name: String): TextureResource? = runCatching {
        val b = Bitmap.createBitmap(1024, 256, Bitmap.Config.ARGB_8888)
        val k = Canvas(b); k.drawColor(Color.BLACK)
        val who = name.lowercase().replaceFirstChar { it.uppercase() }
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("cursive", Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = 190f }
        p.textSize *= (900f / p.measureText(who)).coerceAtMost(1f)
        // A soft edge round the stroke, and a full heart: the graph burns the one redder and the other whiter.
        p.alpha = 150; p.maskFilter = BlurMaskFilter(12f, BlurMaskFilter.Blur.NORMAL); k.drawText(who, 512f, 178f, p)
        p.alpha = 255; p.maskFilter = null; k.drawText(who, 512f, 178f, p)
        TextureResource.create(b, TextureCreateOption().apply { this.name = "signed"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }.also { b.recycle() }
    }.onFailure { Log.w(Kit.TAG, "names: $it") }.getOrNull()

    fun out() { if (age >= 0f) going = 0f }
    fun clear() { for (e in up) e.removeFromParent(); up.clear(); age = -1f; going = -1f }

    fun update(dt: Float) {
        if (age < 0f) return
        age += dt
        if (going >= 0f) { going += dt; if (going > 1.6f) { clear(); return } }
        for ((i, f) in fires.withIndex()) { f.set("Amount", smooth((age - 1.3f * i) / 2.6f)); f.set("Gain", 1.2f * (1f - smooth(going / 1.5f))) }
    }
}
