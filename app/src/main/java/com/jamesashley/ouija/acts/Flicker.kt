package com.jamesashley.ouija.acts

import com.jamesashley.ouija.core.Flashes
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.smooth
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The lights go, and come back for an instant at a time ([Flashes]: slow and uneven, never a true strobe). A black veil
 * close round the eyes, over everything there is. Never used in the gentle setting: whoever starts it sees to that.
 */
class Flicker(private val ctx: SceneContext, private val onFlash: (Int) -> Unit = {}) {
    private val skin = UnlitMaterial.create(BlendingMode.TRANSPARENT).apply { setBaseColor(Color4(0f, 0f, 0f, 1f)); setOpacity(0f); setDepthWrite(false); setCullingMode(MaterialCullingMode.NONE); setApplyToneMapping(false) }
    private val veil: Entity = ModelEntity(MeshResource.createSphere(0.40f), skin).place(PARKED).also { it.components.set(SortAsUIElementComponent(LAST)); ctx.root.addChild(it) }
    private var plan: Flashes? = null
    private var t = 0f
    private var shown = -1

    val on get() = plan != null
    /** Which flash is next, or is being shown; [Flashes.count] when the last is over and the light is coming back. */
    val step get() = plan?.step(t) ?: 0
    val last get() = plan?.let { step >= it.count } ?: true

    /** How much can be seen, 1 all of it: what shows itself goes out with the room, whatever is drawn over what. */
    val light get() = 1f - (plan?.darkness(t) ?: 0f)

    fun start(n: Int, seed: Int) { plan = Flashes(n, seed); t = 0f; shown = -1 }
    fun clear() { if (plan == null) return; plan = null; skin.setOpacity(0f); veil.move(PARKED) }

    fun update(dt: Float) {
        val p = plan ?: return
        t += dt
        if (t >= p.length) { clear(); return }
        val s = p.step(t)
        if (s != shown && s < p.count && t >= p.at[s]) { shown = s; onFlash(s) }
        veil.move(ctx.eye); skin.setOpacity(0.97f * p.darkness(t))
    }

    companion object {
        /**
         * Over everything else. The emulator sorts by the size of the bias, whatever its sign (+60 hid what is at -70 and not
         * what is at -30; +1000 hid nothing): the nearer to nought, the later. Koko's face is at -9.
         */
        const val LAST = 5f
        /** What burns on in the dark. */
        const val OVER = 1.5f
    }
}

/**
 * How a thing that is looked at gets from one place to another: black smoke closes over it, goes across with it, and thins
 * again. Nothing is cut and the light stays on. Times only; [Shroud] draws it, with [cover].
 */
class Pour(private val gentle: () -> Boolean) {
    private var way = 0f
    private var t = -1f

    val on get() = t >= 0f
    /** Seconds since it was quite covered; negative: not yet. */
    val since get() = t - GATHER
    /** 0..1 of the smoke there is over it. */
    val cover get() = if (!on) 0f else if (t < GATHER + way) smooth((t / GATHER).coerceIn(0f, 1f)) else 1f - smooth(((t - GATHER - way) / THIN).coerceIn(0f, 1f))
    /** It is still gathering or going across. */
    val going get() = on && t < GATHER + way + 1f

    /** It takes [seconds] to go across. */
    fun start(seconds: Float) { way = seconds * (if (gentle()) 1.3f else 1f); t = 0f }
    val span get() = way
    fun clear() { t = -1f }
    fun update(dt: Float) { if (on) { t += dt; if (t >= GATHER + way + THIN) t = -1f } }

    private companion object { const val GATHER = 1.8f; const val THIN = 3.2f }
}

/**
 * What stands about anything that is shown straight on and stays: a darkness at its back, mist about its feet, and shreds of
 * the dark drawn across it, so that it is never quite seen. [parent]: whose frame it is drawn in, a mirror's own, or the root's.
 */
class Shroud(private val ctx: SceneContext, name: String, back: Float, front: Float, parent: Entity = ctx.root) {
    private val behind = Puffs(BEHIND, Vector3(0f, 1.2f, 0f), Vector3(5f, 4f, 5f), "$name-behind")
    private val before = Puffs(LOW + SHREDS + COVER, Vector3(0f, 1.2f, 0f), Vector3(5f, 4f, 5f), "$name-before")
    private var clock = 0f
    private var blank = true

    init {
        for ((m, sort) in listOf(behind to back, before to front)) Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.10f) }?.material?.let {
            parent.addChild(ModelEntity(m.mesh, it).place(Vector3(0f, 0f, 0f)).also { e -> e.components.set(SortAsUIElementComponent(sort)) })
        }
    }

    /** One frame of it, [k] 0..1 of it and up to [gloom] 1 darker in front, about what stands at [foot], [tall] metres high, its face at [face] of that; [cover] 0..1: the dark closes over the front of it. */
    fun draw(dt: Float, eye: Vector3, foot: Vector3, tall: Float, k: Float, face: Float = 0.88f, gloom: Float = 0f, cover: Float = 0f) {
        clock += dt
        if (k < 0.01f) { if (!blank) { behind.begin(); behind.end(); before.begin(); before.end(); blank = true }; return }
        blank = false
        val dx = foot.x - eye.x; val dz = foot.z - eye.z; val d = hypot(dx, dz).coerceAtLeast(0.05f); val bx = dx / d; val bz = dz / d
        fun Puffs.at(aside: Float, up: Float, deep: Float, s: Float, i: Int, age: Float) = puff(foot.x - bz * aside + bx * deep, foot.y + up, foot.z + bx * aside + bz * deep, s, i * 0.17f, age, i * 1.3f + clock * 0.05f)
        fun swell(t: Float) = sin(PI.toFloat() * t)
        behind.begin(); behind.eye(eye); before.begin(); before.eye(eye)
        for (i in 0 until BEHIND) {
            val t = (clock * 0.06f + i * 0.618f) % 1f; val h = (i * 0.381f) % 1f
            // Black nearest to it, and further out the grey it stands out against.
            val grey = if (i % 3 == 0) 0.085f else 0.012f
            behind.color(grey, grey * 1.06f, grey * 1.12f, (if (i % 3 == 0) 0.45f else 0.72f) * k * swell(t))
            behind.at(tall * (0.30f * sin(i * 2.4f) + 0.08f * sin(clock * 0.2f + i)), tall * (0.08f + 0.92f * h + 0.08f * t), 0.10f + 0.12f * tall * h, tall * (0.50f + 0.25f * t), i, 0.4f * t)
        }
        for (i in 0 until LOW) {
            val t = (clock * 0.07f + i * 0.618f) % 1f
            before.color(0.075f - 0.055f * gloom, 0.082f - 0.060f * gloom, 0.088f - 0.064f * gloom, (0.62f + 0.2f * gloom) * k * swell(t))
            before.at(tall * 0.42f * sin(i * 2.4f + 0.12f * clock), tall * (0.02f + 0.20f * ((i * 0.27f) % 1f)), -0.10f - 0.05f * cos(i * 1.7f), tall * (0.30f + 0.18f * t), i, 0.5f * t)
        }
        for (i in 0 until SHREDS) {
            val t = (clock * 0.045f + i / SHREDS.toFloat()) % 1f; val h = 0.25f + 0.70f * ((i * 0.618f) % 1f)
            // Thinner where the face is: it is dim, not hidden.
            val thin = if (abs(h - face) < 0.16f) 0.22f + 0.38f * gloom else 0.50f + 0.35f * gloom
            before.color(0.010f, 0.011f, 0.013f, thin * k * smooth(swell(t)))
            before.at(tall * 0.55f * (2f * t - 1f) * (if (i % 2 == 0) 1f else -1f), tall * h, -0.12f, tall * 0.38f, i + 40, 0.3f + 0.4f * t)
        }
        if (cover > 0.01f) for (i in 0 until COVER) {
            val h = (i + 0.5f) / COVER; val sway = 0.05f * sin(clock * 0.7f + i * 2.1f)
            before.color(0.008f, 0.009f, 0.011f, 0.97f * cover)
            before.at(tall * (0.27f * sin(i * 2.4f) + sway), tall * (0.04f + 0.94f * h), -0.30f * tall, tall * (0.62f + sway), i + 60, 0.25f + 0.1f * sin(clock * 0.3f + i))
        }
        behind.end(); before.end()
    }

    private companion object { const val BEHIND = 18; const val LOW = 11; const val SHREDS = 7; const val COVER = 16 }
}
