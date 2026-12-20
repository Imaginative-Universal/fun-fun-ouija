package com.jamesashley.ouija.kit.scene

import android.util.Log
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.core.ecs.DirectionalLightComponent
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ImageBasedLightSource
import com.pico.spatial.core.ecs.LoadType
import com.pico.spatial.core.ecs.StageEnvironmentLightingComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.TextureCreateOption
import com.pico.spatial.core.ecs.resource.TextureEncoding
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.acos
import kotlin.math.sqrt

/**
 * Light for the props (the only lit, PBR things in the game; everything else is unlit): a warm key from above and
 * behind, a cool fill, and the SDK's neutral environment map, so the props do not depend on the real room's light.
 * Taken from monsters-pico's StageLighting (a directional light's unit is lux).
 */
object Lighting {
    suspend fun attach(root: Entity) {
        root.addChild(light(Vector3(0.25f, -1f, -0.8f), Color4(1f, 0.94f, 0.84f, 1f), 800f))
        root.addChild(light(Vector3(-0.5f, -0.35f, 0.8f), Color4(0.75f, 0.84f, 1f, 1f), 250f))
        val tex = withContext(Dispatchers.IO) {
            runCatching {
                TextureResource.load("ibl/system_ibl.ktx", LoadType.FROM_ASSETS, TextureCreateOption().apply { textureEncoding = TextureEncoding.LINEAR })
            }.onFailure { Log.w(Kit.TAG, "light: no environment map", it) }.getOrNull()
        }
        if (tex != null) root.addChild(Entity().apply { components.set(StageEnvironmentLightingComponent(ImageBasedLightSource.Single(tex), 0.55f)) })
        Log.i(Kit.TAG, "light: key, fill, environment ${tex != null}")
    }

    private fun light(dir: Vector3, color: Color4, lux: Float) = Entity().apply {
        components.set(TransformComponent(Vector3(0f, 2.5f, 0f), lookAlong(dir), Vector3(1f)))
        components.set(DirectionalLightComponent(color, lux, false))
    }

    /** The rotation that turns -Z onto [dir]. */
    private fun lookAlong(dir: Vector3): Quat {
        val l = sqrt(dir.x * dir.x + dir.y * dir.y + dir.z * dir.z)
        val dx = dir.x / l; val dy = dir.y / l; val dz = dir.z / l
        val c = (-dz).coerceIn(-1f, 1f)
        if (c > 0.9999f) return Quat.identity()
        if (c < -0.9999f) return Quat(Vector3(0f, 1f, 0f), Math.PI.toFloat())
        val ax = dy; val ay = -dx
        val al = sqrt(ax * ax + ay * ay)
        return Quat(Vector3(ax / al, ay / al, 0f), acos(c))
    }
}
