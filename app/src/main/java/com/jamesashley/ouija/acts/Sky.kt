package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.breach.Breach
import com.jamesashley.ouija.core.Weather
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.card
import com.jamesashley.ouija.kit.scene.flat
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.floor
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * What is outside the attic's round window: a moon, then cloud over it, then a storm, then dust and locusts, as the demon
 * of the southwest wind draws near ([Weather]). It is a real opening, so the sky is far behind the frame.
 */
class Sky(parent: Entity, private val around: Around, private val gentle: () -> Boolean, private val at: () -> Vector3) {
    val weather = Weather()
    private val hole = Breach(parent, Vector3(0f, HIGH, -2.268f), Quat.identity(), 0.352f, 0, Breach.round())

    private class Layer(val e: Entity, val skin: UnlitMaterial)
    private var clear: Layer? = null
    private var storm: Layer? = null
    private var dust: Layer? = null
    private val rain = falling("sky-rain", 150, Color4(0.62f, 0.72f, 0.86f, 1f), -45f) { x, y, z, s -> val l = 0.09f + 0.10f * s; quad(Vector3(x, y, z), Vector3(x + 0.0035f, y, z), Vector3(x + 0.0035f + l * 0.22f, y + l, z), Vector3(x + l * 0.22f, y + l, z)) }
    private val locusts = falling("sky-locusts", 90, Color4(0.05f, 0.025f, 0.01f, 1f), -44f) { x, y, z, s -> val l = 0.010f + 0.014f * s; quad(Vector3(x, y, z), Vector3(x + l, y + l * 0.2f, z), Vector3(x + l * 1.1f, y + l * 0.5f, z), Vector3(x + l * 0.2f, y + l * 0.4f, z)) }
    private var clock = 0f
    private var thunder = -1f
    private var said = -1
    /** How bright the window's lightning is in the room just now, 0..1. */
    val flash get() = if (hole.open > 0.5f) weather.flash else 0f

    /** A square of small things, twice over, so that it can go round for ever. */
    private fun falling(name: String, n: Int, c: Color4, order: Float, one: com.jamesashley.ouija.kit.scene.MeshBuilder.(Float, Float, Float, Float) -> Unit): Layer {
        val skin = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColor(c); setOpacity(0f); setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false) }
        fun r(i: Int, k: Float) = (sin((i + 1) * k) * 43758.547f).let { it - floor(it) }
        val e = meshEntity(name, skin) {
            for (i in 0 until n) for (cx in 0..1) for (cy in 0..1)
                one(TILE * (r(i, 12.9898f) - 1f + cx), TILE * (r(i, 78.233f) - 1f + cy), -0.35f - 0.9f * r(i, 37.719f), r(i, 5.317f))
        }
        e.components.set(SortAsUIElementComponent(order)); hole.world.addChild(e)
        return Layer(e, skin)
    }

    private suspend fun picture(name: String): TextureResource? = withContext(Dispatchers.IO) { runCatching { TextureResource.load("sky/$name.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } } }
        .onFailure { Log.w(Kit.TAG, "sky: no $name ($it)") }.getOrNull()

    suspend fun load() {
        fun layer(name: String, t: TextureResource, w: Float, h: Float, z: Float, order: Float, solid: Boolean): Layer {
            val skin = if (solid) flat() else UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false); setOpacity(0f) }
            skin.setBaseColorTexture(t)
            val e = meshEntity("sky-$name", skin) { card(w, h) }
            if (!solid) e.components.set(SortAsUIElementComponent(order))
            hole.world.addChild(e); e.move(Vector3(0f, UP, z))
            return Layer(e, skin)
        }
        if (clear == null) clear = picture("clear")?.let { layer("clear", it, 2.8f, 2.8f, -1.70f, 0f, true) }?.also { it.e.move(Vector3(-0.24f, UP - 0.30f, -1.70f)) } // The moon stands clear of the beam that crosses the window.
        if (storm == null) storm = picture("storm")?.let { layer("storm", it, 5.2f, 2.3f, -1.60f, -47f, false) }
        if (dust == null) dust = picture("dust")?.let { layer("dust", it, 5.6f, 2.03f, -1.50f, -46f, false) }
    }

    fun open() = hole.open()
    fun close() { hole.close(); weather.set(Weather.CLEAR); thunder = -1f; said = -1 }

    /** [k] of the attic is there. */
    fun update(dt: Float, there: Boolean) {
        if (there) hole.open() else hole.close()
        hole.update(dt)
        if (hole.open < 0.01f) return
        clock += dt
        val w = weather; w.update(dt, gentle())
        // Cloud and dust go by, to and fro over a long time: the pictures have ends.
        val drift = sin(clock * (0.02f + 0.05f * w.wind))
        val f = w.flash
        clear?.skin?.setBaseColor((0.30f + 0.70f * w.moon).let { Color4(it, it, it, 1f) })
        storm?.let { it.skin.setOpacity(maxOf(w.cloud, if (w.now > 1f) 1f - w.dust else 0f).coerceIn(0f, 1f)); val b = 0.55f + 1.0f * f; it.skin.setBaseColor(Color4(b, b, b * 1.06f, 1f)); it.e.move(Vector3(1.3f * drift, UP, -1.60f)) }
        dust?.let { it.skin.setOpacity(w.dust); val b = 0.62f + 0.10f * sin(clock * 0.9f) + 0.5f * f; it.skin.setBaseColor(Color4(b, b, b, 1f)); it.e.move(Vector3(1.4f * sin(clock * 0.16f), UP, -1.50f)) }
        fun go(l: Layer, a: Float, vx: Float, vy: Float) {
            l.skin.setOpacity(a)
            if (a > 0.005f) l.e.move(Vector3(wrap(clock * vx), UP * 0.6f + wrap(clock * vy), 0f))
        }
        go(rain, 0.42f * w.rain, -0.55f, -2.6f)
        go(locusts, 0.92f * w.dust, 0.9f, 0.11f)
        if (w.struck) thunder = w.delay
        if (thunder >= 0f) { thunder -= dt; if (thunder < 0f) around.play("thunder", at(), if (gentle()) 0.4f else 0.9f) }
        // The gentle setting has the thunder without the light.
        if (w.rain > 0.15f) around.presence("rain", dt, listOf("rain"), 8.2f, 0.25f + 0.35f * w.rain, 0f, at)
        if (w.dust > 0.15f) around.presence("dust", dt, listOf("dust"), 3.2f, 0.3f + 0.4f * w.dust, 0f, at)
        val n = floor(w.now + 0.02f).toInt()
        if (n != said) { said = n; Log.i(Kit.TAG, "sky: ${listOf("a clear night", "cloud", "storm", "dust")[n.coerceIn(0, 3)]}") }
    }

    private fun wrap(v: Float) = v - TILE * floor(v / TILE)

    companion object {
        const val HIGH = 1.95f
        /** Seen from the chair, the line through the window goes upward. */
        private const val UP = 0.45f
        private const val TILE = 1.7f
    }
}
