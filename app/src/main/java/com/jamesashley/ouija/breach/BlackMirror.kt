package com.jamesashley.ouija.breach

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Haunt
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.unseen.Ghosts
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.band
import com.jamesashley.ouija.kit.scene.meshEntity
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin

/**
 * A black scrying mirror standing on the table. It shows no room and no player, only what stands behind them, a step
 * nearer after every time they look away, and nearer again under cover of the rings when a finger goes in ([Water]). [watched]: whether a point in the root's frame is being looked at.
 */
class BlackMirror(private val ctx: SceneContext, private val around: Around, private val table: BoardSet, private val watched: (Vector3) -> Boolean, private val film: Ghosts.Film) {
    private val glass = Breach(table.root, PARKED, Quat.identity(), RADIUS, 0, Breach.round())
    private val someone get() = film.entity
    private var step = 0
    private var set = -1
    private var head = 0f
    private var seen = false
    private var still = 0f
    private var shown = false
    private val water = Water(ctx, glass.root, "mirror", RADIUS, RADIUS, -12f, { x, y -> x * x + y * y < RADIUS * RADIUS }, ::local, ::world)
    private var dips = 0
    /** Seconds since she said it could be touched; negative: she has not. */
    private var asked = -1f

    init {
        glass.world.addChild(someone.place(PARKED))
        glass.root.addChild(meshEntity("mirror-frame", PhysicallyBasedMaterial.create(BlendingMode.OPAQUE).apply {
            setBaseColor(Color4(0.16f, 0.11f, 0.07f, 1f)); setRoughness(0.35f); setMetallic(0.6f); setCullingMode(MaterialCullingMode.NONE)
        }) { band(Vector3(0f, 0f, 0.006f), Z_AXIS, RADIUS - 0.004f, RADIUS + 0.018f, 48) })
    }

    fun show() {
        shown = true; asked = -1f; dips = water.dips; step = 0; set = -1; seen = false; still = 0f
        glass.root.move(AT, Quat(X_AXIS, LEAN))
        film.flickers = { other -> around.follow(Haunt.FLICKER, if (other) 0.5f else 0.2f) { table.world(AT) } }
        film.wear("veil"); film.broken = true; film.others = listOf("tall", "old", "bent"); film.opacity = 1f; film.gain = 0.9f
        glass.open(); stand()
    }

    fun hide() { shown = false; glass.close() }

    /** The player may put a finger in. */
    fun ask() { asked = 0f }

    /** [p] of the root's frame in the mirror's (x right, y up, z out of the glass); and back. */
    private fun local(p: Vector3): Vector3 { val q = table.local(p); val y = q.y - AT.y; val z = q.z - AT.z; val k = cos(LEAN); val s = sin(LEAN); return Vector3(q.x - AT.x, y * k + z * s, z * k - y * s) }
    private fun world(p: Vector3): Vector3 { val k = cos(LEAN); val s = sin(LEAN); return table.world(Vector3(AT.x + p.x, AT.y + p.y * k - p.z * s, AT.z + p.y * s + p.z * k)) }

    private fun stand() {
        val z = FAR[step]
        // Her head in the upper half of the glass from where the player sits, found anew only when she has moved.
        if (set != step) { set = step; head = water.seenAt(HIGH[step], -z).coerceIn(-1.6f, 0.4f) }
        val p = Vector3(0.18f * (1f - step / 3f), head - HEAD, z)
        someone.move(p); water.bend(film, p)
    }

    fun update(dt: Float) {
        glass.update(dt)
        if (asked >= 0f && shown) {
            asked += dt
            // With no player: a hand goes in, waits, and comes out.
            if (ctx.autoplay && asked in 1.5f..9f) table.fakeHandAt(table.local(world(Vector3(0.012f * sin(asked), -0.01f, 0.09f - 0.16f * smooth((asked - 1.5f) / 2f) + 0.16f * smooth((asked - 7f) / 1.5f)))))
        }
        water.update(dt, shown && glass.open > 0.9f)
        if (water.dips != dips) {
            dips = water.dips
            around.play("slither", world(Vector3(0f, 0f, 0f)), 0.5f)
            // Nobody sees her come through the rings; only that she has.
            if (shown && step < FAR.size - 1) { step++; seen = false; still = 0f; Log.i(Kit.TAG, "mirror: nearer, $step, touched") }
        }
        // Only when she is right behind the glass is the hair out of her face.
        film.near = shown && step >= FAR.size - 1
        if (shown) stand()
        if (shown || glass.open > 0f) film.update(dt)
        if (!shown) { if (glass.open <= 0f) glass.root.move(PARKED); return }
        val w = watched(table.world(AT))
        still += dt
        if (w) seen = true
        else if (seen && still > 1.2f && step < FAR.size - 1) { step++; seen = false; still = 0f; stand(); Log.i(Kit.TAG, "mirror: nearer, $step") }
    }

    companion object {
        private const val RADIUS = 0.12f
        private const val LEAN = -0.16f
        private val AT = Vector3(0.04f, RADIUS + 0.02f, -0.24f)
        /** From the figure's feet to its eyes. */
        private const val HEAD = 1.84f
        /** Where in the glass her eyes are at each step, metres above its middle. */
        private val HIGH = floatArrayOf(0.055f, 0.05f, 0.045f, 0.025f)
        private val FAR = floatArrayOf(-2.6f, -1.6f, -0.9f, -0.42f)
    }
}
