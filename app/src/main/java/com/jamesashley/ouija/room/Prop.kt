package com.jamesashley.ouija.room

import android.graphics.BitmapFactory
import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureMipmapMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield

/** A model with its light baked into its picture: [parts] is every entity in it, the outermost first. */
class Prop(val root: Entity, val skin: UnlitMaterial, val parts: List<Entity>, private val picture: TextureResource? = null) {
    private val shadow by lazy { UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColor(Color4(0f, 0f, 0f, 1f)); setCullingMode(MaterialCullingMode.BACK); setApplyToneMapping(false); toGlobal() } }
    private var whole = true
    private val thin by lazy { UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { picture?.let { setBaseColorTexture(it) }; setCullingMode(MaterialCullingMode.BACK); setApplyToneMapping(false); toGlobal() } }
    private var full = true

    /** [k] 1: it is there. Below that it is seen through, as it is, to nothing at 0. */
    fun fade(k: Float) {
        val now = k >= 0.995f
        if (!now) thin.setOpacity(k.coerceIn(0f, 1f))
        if (now == full) return
        full = now; wear(if (now) skin else thin)
    }
    private fun wear(m: UnlitMaterial) { for (e in parts) e.components[ModelComponent::class.java]?.let { e.components.set(ModelComponent(it.mesh, m)) } }

    /**
     * [k] 1: it is solid, in its own [skin]. Below that it is a black shape, thinner to nothing at 0: so that it can come out of
     * the dark and go back into it. The skin should be black already when this leaves 1, or gets there.
     */
    fun solid(k: Float) {
        val now = k >= 0.995f
        if (!now) shadow.setOpacity(k.coerceIn(0f, 1f))
        if (now == whole) return
        whole = now
        wear(if (now) skin else shadow)
    }
}

/** Loads props/[name].glb and puts props/[name].jpg on all of it, or null. The caller gives it a place. */
suspend fun SceneContext.prop(name: String): Prop? {
    val t0 = System.nanoTime()
    val model = withContext(Dispatchers.IO) { runCatching { Entity.load(uriString = "asset://props/$name.glb") } }
        .onFailure { Log.w(Kit.TAG, "prop: no $name.glb", it) }.getOrNull() ?: return null
    val skin = UnlitMaterial.create().apply { setApplyToneMapping(false); setCullingMode(MaterialCullingMode.BACK); toGlobal() } // or it is freed while [Prop.solid] has it off
    val t1 = System.nanoTime()
    val picture = withContext(Dispatchers.IO) { runCatching {
        val b = context.assets.open("props/$name.jpg").use { BitmapFactory.decodeStream(it) }
        TextureResource.create(b, TextureCreateOption().apply { this.name = "props-$name"; mipmapMode = TextureMipmapMode.GENERATE_ALL }).apply { toGlobal() }.also { b.recycle() }
    } }.onSuccess { skin.setBaseColorTexture(it) }.onFailure { Log.w(Kit.TAG, "prop: no $name.jpg", it) }.getOrNull()
    val parts = ArrayList<Entity>()
    fun walk(e: Entity) {
        e.components[ModelComponent::class.java]?.let { e.components.set(ModelComponent(it.mesh, skin)) }
        parts += e
        e.getChildren().forEach { walk(it) }
    }
    walk(model)
    yield()
    Log.i(Kit.TAG, "prop: $name, model %d, picture %d ms".format((t1 - t0) / 1_000_000, (System.nanoTime() - t1) / 1_000_000))
    return Prop(model, skin, parts, picture)
}
