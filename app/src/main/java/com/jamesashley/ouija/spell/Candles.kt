package com.jamesashley.ouija.spell

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.scene.Params
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector2
import com.pico.spatial.core.math.Vector3
import kotlin.math.atan2
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The candles' models and pictures (tools/models/props.py), read once; [taper] makes one to stand on the table. */
class Candles {
    private val shapes = HashMap<String, MeshResource>()
    private var cold: TextureResource? = null
    private var warm: TextureResource? = null

    suspend fun load() {
        val model = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/candle.glb") } }.onFailure { Log.w(Kit.TAG, "candles: no model ($it)") }.getOrNull() ?: return
        fun walk(e: Entity, name: String) {
            val n = e.getName().takeIf { it == "ivory" || it == "blood" } ?: name
            e.components[ModelComponent::class.java]?.let { it.mesh.toGlobal(); shapes[n] = it.mesh }
            e.getChildren().forEach { walk(it, n) }
        }
        walk(model, "")
        val t = withContext(Dispatchers.IO) { listOf("candle", "candle_lit").map { n -> runCatching { TextureResource.load("props/$n.jpg", LoadType.FROM_ASSETS).also { it.toGlobal() } }.getOrNull() } }
        cold = t[0]; warm = t[1]
        Log.i(Kit.TAG, "candles: ${shapes.keys}")
    }

    /** [tall]: from its foot to the wick. [red]: it burns red. */
    fun taper(kind: String, tall: Float, seed: Float, red: Float = 0f) = Taper(kind, tall, seed, red)

    inner class Taper(kind: String, private val tall: Float, private val seed: Float, red: Float) {
        val root = Entity().place(com.jamesashley.ouija.kit.scene.PARKED)
        private val skin = UnlitMaterial.create().apply { setApplyToneMapping(false); cold?.let { setBaseColorTexture(it) }; setBaseColor(Color4(DIM, DIM, DIM, 1f)) }
        private val fire: Params? = Shaders.params("Flame") { set("Seed", seed); set("Red", red); set("Burn", 0f) }
        private val halo: Params? = Shaders.params("Soft") { set("Color", if (red > 0f) Color4(1f, 0.16f, 0.05f, 1f) else Color4(1f, 0.50f, 0.16f, 1f)); set("Gain", 0f) }
        private val flame = Entity().place(Vector3(0.0025f, tall, 0f)).also { root.addChild(it) }
        var lit = false
            private set
        var burn = 0f
            private set
        private var clock = seed * 3f

        init {
            shapes[kind]?.let { root.addChild(ModelEntity(it, skin).place(Vector3(0f, 0f, 0f))) }
            fun card(m: Params?, w: Float, y0: Float, h: Float, z: Float) = m?.let { flame.addChild(meshEntity("taper", it.material) {
                quadUv(Vector3(-w, y0, z), Vector3(w, y0, z), Vector3(w, y0 + h, z), Vector3(-w, y0 + h, z), Vector2(0f, 0f), Vector2(1f, 0f), Vector2(1f, 1f), Vector2(0f, 1f))
            }) }
            card(halo, 0.075f, -0.055f, 0.15f, -0.002f)
            card(fire, 0.021f, -0.004f, 0.062f, 0.001f)
        }

        fun light(on: Boolean) { if (on != lit) { lit = on; (if (on) warm else cold)?.let { skin.setBaseColorTexture(it) } } }

        /** One frame: [eye] in the frame the candle stands in, at [at]; [stand] 0..1 draws the flame up and redder; below 0, to -1, it gutters. */
        fun update(dt: Float, at: Vector3, eye: Vector3, stand: Float = 0f) {
            clock += dt
            burn = (burn + (if (lit) dt else -dt) * 2.5f).coerceIn(0f, 1f)
            val w = 0.97f + 0.02f * sin(clock * 7.1f) + 0.015f * sin(clock * 12.7f)
            val b = if (lit) (DIM + (1f - DIM) * burn) * w else DIM
            skin.setBaseColor(Color4(b, b, b, 1f))
            fire?.set("Burn", burn * (0.62f + 0.38f * stand)); fire?.set("Red", stand.coerceAtLeast(0f) * 0.8f)
            halo?.set("Gain", burn * (0.30f + 0.22f * stand) * w, 0.005f)
            flame.move(Vector3(0.0025f, tall, 0f), yawQuat(atan2(eye.x - at.x, eye.z - at.z)))
        }

        fun out() { light(false); burn = 0f }
    }

    private companion object { const val DIM = 0.62f }
}
