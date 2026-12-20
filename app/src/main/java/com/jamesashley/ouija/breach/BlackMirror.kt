package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.unseen.Ghosts
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.band
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3

/**
 * A black scrying mirror standing on the table. It shows no room and no player, only what stands behind them, a step
 * nearer after every time they look away. [watched]: whether a point in the root's frame is being looked at.
 */
class BlackMirror(private val table: BoardSet, private val watched: (Vector3) -> Boolean, private val film: Ghosts.Film) {
    private val glass = Breach(table.root, PARKED, Quat.identity(), RADIUS, 0, Breach.round())
    private val someone get() = film.entity
    private var step = 0
    private var seen = false
    private var still = 0f
    private var shown = false

    init {
        glass.world.addChild(someone.place(PARKED))
        glass.root.addChild(meshEntity("mirror-frame", PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.16f, 0.11f, 0.07f, 1f)); setRoughness(0.35f); setMetallic(0.6f); setCullingMode(MaterialCullingMode.NONE)
        }) { band(Vector3(0f, 0f, 0.006f), Z_AXIS, RADIUS - 0.004f, RADIUS + 0.018f, 48) })
    }

    fun show() {
        shown = true; step = 0; seen = false; still = 0f
        glass.root.move(Vector3(0.04f, RADIUS + 0.02f, -0.24f), Quat(X_AXIS, -0.16f))
        film.wear("veil"); film.broken = true; film.others = listOf("tall", "old", "bent"); film.opacity = 1f; film.gain = 0.9f
        glass.open(); stand()
    }

    fun hide() { shown = false; glass.close() }

    private fun stand() {
        val z = FAR[step]
        // The head, not the chest, comes up to the glass.
        someone.move(Vector3(0.18f * (1f - step / 3f), 0.10f - HEAD, z))
    }

    fun update(dt: Float) {
        glass.update(dt)
        if (shown || glass.open > 0f) film.update(dt)
        if (!shown) { if (glass.open <= 0f) glass.root.move(PARKED); return }
        val w = watched(table.world(Vector3(0.04f, RADIUS, -0.24f)))
        still += dt
        if (w) seen = true
        else if (seen && still > 1.2f && step < FAR.size - 1) { step++; seen = false; still = 0f; stand(); Log.i(Kit.TAG, "mirror: nearer, $step") }
    }

    companion object {
        private const val RADIUS = 0.12f
        /** From the figure's feet to its eyes. */
        private const val HEAD = 1.84f
        private val FAR = floatArrayOf(-2.6f, -1.6f, -0.9f, -0.42f)
    }
}
