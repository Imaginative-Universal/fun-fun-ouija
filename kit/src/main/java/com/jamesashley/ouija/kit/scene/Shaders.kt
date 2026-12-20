package com.jamesashley.ouija.kit.scene

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.resource.AssetBundle
import com.pico.spatial.core.ecs.resource.ShaderGraphMaterial
import com.pico.spatial.core.math.Color3
import com.pico.spatial.core.math.Color4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Agent Jones's Shader Graph materials, from the bundle tools/shaders/pack.ps1 writes (Hologram: the chapter 5
 * Vitruvian figure). The route is D:/Source/Repos/PICO-SHADER-GRAPH.md; this loader is off-the-page's.
 *
 * A loaded material can't be copied: [load] makes a new instance each call. The first load of a session takes a few
 * hundred milliseconds on the main thread, so it is done while the scene is built, never in the frame loop. A missing
 * bundle or material is logged and the effect is left out.
 */
object Shaders {
    /** The packed shader bundle in assets (tools/shaders/pack.ps1). */
    var BUNDLE = "asset://fuishaders.bundle"
    private var bundle: AssetBundle? = null
    private var failed = false
    /** The 6.2 Editor writes `Scenes/<scene>/Root/...`, the 6.1 Editor `<scene>/Root/...`: whichever answers is kept. */
    private var prefix: String? = null

    private fun bundle(): AssetBundle? {
        bundle?.let { return it }
        if (failed) return null
        val t0 = System.nanoTime()
        return runCatching { AssetBundle.load(BUNDLE) }
            .onSuccess { bundle = it; Log.i(Kit.TAG, "shaders: bundle open in %.0f ms".format((System.nanoTime() - t0) / 1e6)) }
            .onFailure { failed = true; Log.w(Kit.TAG, "shaders: no bundle: $it") }
            .getOrNull()
    }

    /** [load] wrapped in a [Params] with [init] set, or null. */
    fun params(name: String, init: Params.() -> Unit = {}): Params? = load(name)?.let { Params(it).apply(init) }

    /**
     * Loads each of [names] once, away from the main thread: a graph's first load takes 200 to 1,400 ms, its next about
     * none. Wait for it before loading anything else from here.
     */
    suspend fun warm(vararg names: String) = withContext(Dispatchers.IO) { for (n in names) load(n) }

    /** A new instance of the material called [name], or null. */
    fun load(name: String): ShaderGraphMaterial? {
        val b = bundle() ?: return null
        val scene = name.lowercase()
        val t0 = System.nanoTime()
        for (p in prefix?.let { listOf(it) } ?: listOf("Scenes/", "")) {
            val m = runCatching { ShaderGraphMaterial.loadFromAssetBundle(b, "$p$scene/Root/${name}Card/$name") }.getOrNull() ?: continue
            if (prefix == null) prefix = p
            // Kept when the thing that wears it is taken away: many are worn again by the next.
            m.toGlobal()
            Log.i(Kit.TAG, "shaders: $name in %.0f ms %s".format((System.nanoTime() - t0) / 1e6, runCatching { m.getParameterNames().toList() }.getOrDefault(emptyList())))
            return m
        }
        Log.w(Kit.TAG, "shaders: $name did not load")
        return null
    }
}

/**
 * A Shader Graph material whose parameters are set every frame: each value is sent only when it has changed, so a
 * frame that changes nothing costs nothing. Colours are sent as they are: a graph's unlit output reaches the display
 * without re-encoding (amber sent as linear came out red on the emulator, 16 December), so the game's palette values
 * look the same in a graph as on an UnlitMaterial. A Color3 parameter does not pass 1: put gains in floats.
 */
class Params(val material: ShaderGraphMaterial) {
    private val floats = HashMap<String, Float>()
    private val colours = HashMap<String, Color4>()

    fun set(name: String, v: Float, eps: Float = 0.003f) {
        val old = floats[name]
        if (old != null && kotlin.math.abs(old - v) <= eps) return
        floats[name] = v
        runCatching { material.setParameter(name, v) }
    }

    fun set(name: String, c: Color4) {
        val old = colours[name]
        if (old != null && old.red == c.red && old.green == c.green && old.blue == c.blue) return
        colours[name] = c
        runCatching { material.setParameter(name, Color3(c.red, c.green, c.blue)) }
    }
}
