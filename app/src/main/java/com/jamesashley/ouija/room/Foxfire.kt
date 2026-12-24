package com.jamesashley.ouija.room

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.place
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.pico.spatial.core.ecs.ModelEntity
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.resource.Material
import com.pico.spatial.core.ecs.resource.MeshResource
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.random.Random

/**
 * The opening. The room goes dim round one small still light, and stays so while the game is being made ([go]); then foxfires (kitsune-bi, the lights that go before a fox) come one by one out of the
 * player's own floor, walls or ceiling, gather in a ring low before the player, lean to a hand held out, and rise together into the
 * game's name at the height of the eyes; then the light comes back. One of them stays at the side of the room, and goes out when it is looked at.
 * The first light and the ring are low on purpose: whoever looks at them looks toward their table, and the headset, which is scanning by then, sees it.
 */
class Foxfire(private val ctx: SceneContext, private val sounds: Sounds, private val angle: (Vector3) -> Float) {
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val motes = Motes(LETTERS + STRAY, c, half, "foxfire")
    private val tails = Ribbons(FIRES * TRAIL, c, half, "foxfire-tails")
    private val smoke = Puffs(FIRES * 2, c, half, "foxfire-smoke")
    private val dark = Dimmer(ctx.root, 1.6f)
    private val rnd = Random(8)
    private val seeds = FloatArray(LETTERS + STRAY) { rnd.nextFloat() }
    private val at = Array(FIRES) { Vector3(0f, -100f, 0f) }
    private val trail = Array(FIRES) { FloatArray(TRAIL * 3) }
    private val kept = IntArray(FIRES)
    private var from: List<Vector3> = emptyList()
    private var letters: List<Pair<Float, Float>> = emptyList()
    private var tint = TINTS[0]
    private var t = -1f
    private var lit = 0
    private var rung = false
    private var leaving = -1f
    private var stray = 0f
    private var step = 0f
    /** Seconds since the light went down; and since the fires were let go, negative while they are held. */
    private var dusk = 0f
    private var free = -1f
    private var brief = false
    private var emberAt = Vector3(0f, 0f, 0f)
    private var frames = 0
    private var worst = 0f
    private var told = false
    /** The fires wait: nothing here moves yet, so nothing can be seen to stumble. */
    val held get() = t >= 0f && free < 0f

    init {
        fun dyn(m: MeshResource, mat: Material?, sort: Float) { if (mat != null) ctx.root.addChild(ModelEntity(m, mat).place(Vector3(0f, 0f, 0f)).also { it.components.set(SortAsUIElementComponent(sort)) }) }
        dyn(smoke.mesh, Shaders.params("Puff") { set("Drift", 0.08f) }?.material, -62f)
        dyn(tails.mesh, Shaders.params("Flow") { set("Speed", 0.5f); set("Scale", 4f); set("Warp", 0.7f); set("Core", 0.4f) }?.material, -61f)
        dyn(motes.mesh, Shaders.params("Mote") { set("Core", 0.7f) }?.material, -60f)
    }

    /** The name has formed. */
    val done get() = t >= END

    /** [way] a, b or c: up from the floor, out of the walls, or down from the ceiling; [brief] starts near the end. */
    fun begin(words: String, way: String, brief: Boolean) {
        tint = TINTS["abc".indexOf(way).coerceAtLeast(0)]
        letters = spell(words)
        from = places(way)
        t = 0f; lit = 0
        this.brief = brief; dusk = 0f; free = -1f; frames = 0; worst = 0f; told = false
        rung = false; leaving = -1f; stray = 1f
        kept.fill(0)
    }

    /** Nothing heavy goes on any more: the fires come. */
    fun go() {
        if (!held) return
        // The room is dark already.
        free = 0f; t = if (brief) 5.6f else 0.6f; lit = if (brief) FIRES else 0
        if (brief) sounds.play("flame", 0.22f)
    }

    /** The name flies apart. */
    fun scatter() { if (t >= 0f && leaving < 0f) leaving = 0f }

    private fun places(way: String): List<Vector3> {
        val walls = if (way == "b") ctx.walls.spans(ctx.root).filter { it.width > 0.5f } else emptyList()
        return List(FIRES) { i ->
            val a = TAU * (i * 0.618f % 1f); val r = 1.25f + 0.5f * ((i * 5) % FIRES) / FIRES
            val x = ctx.eye.x - sin(a) * r; val z = ctx.eye.z - cos(a) * r
            walls.getOrNull(i % walls.size.coerceAtLeast(1))?.let { w ->
                val u = (rnd.nextFloat() - 0.5f) * w.width * 0.8f
                val p = Vector3(w.base.x + w.along.x * u, ctx.floor + 0.5f + 1.3f * rnd.nextFloat(), w.base.z + w.along.z * u)
                // A far wall is out of reach of the dark: come in along the line of sight.
                val d = hypot(p.x - ctx.eye.x, p.z - ctx.eye.z); val k = if (d > 2.3f) 2.3f / d else 1f
                return@List Vector3(ctx.eye.x + (p.x - ctx.eye.x) * k, p.y, ctx.eye.z + (p.z - ctx.eye.z) * k)
            }
            Vector3(x, if (way == "c") ctx.floor + 2.25f else ctx.floor + 0.04f, z)
        }
    }

    /** Points spread evenly over the letters of [words], -0.5..0.5 across, y up in the same unit. */
    private fun spell(words: String): List<Pair<Float, Float>> {
        val w = 1024; val h = 220
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; typeface = Typeface.create("sans-serif-medium", Typeface.BOLD); textAlign = Paint.Align.CENTER; textSize = 160f }
        p.textSize *= (w * 0.97f / p.measureText(words)).coerceAtMost(1f)
        Canvas(b).drawText(words, w / 2f, h * 0.68f, p)
        val px = IntArray(w * h); b.getPixels(px, 0, w, 0, 0, w, h); b.recycle()
        val on = px.indices.filter { (px[it] ushr 24) > 140 }
        if (on.isEmpty()) return List(LETTERS) { 0f to 0f }
        // Each new point is the one of a few picks that lies furthest from the points near it: even, with no grid to see.
        val cell = HashMap<Int, ArrayList<Int>>(); val out = ArrayList<Pair<Float, Float>>()
        val s = 14
        repeat(LETTERS) {
            var best = on[0]; var far = -1
            repeat(6) {
                val q = on[rnd.nextInt(on.size)]; val x = q % w; val y = q / w
                var near = 9999
                for (i in -1..1) for (j in -1..1) cell[(y / s + j) * 1000 + x / s + i]?.forEach { o -> val dx = o % w - x; val dy = o / w - y; near = minOf(near, dx * dx + dy * dy) }
                if (near > far) { far = near; best = q }
            }
            cell.getOrPut((best / w / s) * 1000 + best % w / s) { ArrayList() } += best
            out += ((best % w) / w.toFloat() - 0.5f) to ((h / 2 - best / w) / w.toFloat())
        }
        return out
    }

    private fun wander(i: Int): Vector3 {
        val start = from[i]
        val bob = Vector3(0.05f * sin(t * 0.9f + i * 2.1f), 0.06f * sin(t * 1.3f + i) + 0.30f * smooth((t - 0.7f - i * GAP) / 3f) * (if (start.y > ctx.eye.y) -1f else 1f), 0.05f * cos(t * 0.8f + i * 1.7f))
        val a = TAU * i / FIRES + (t - 3.6f) * 0.95f; val r = 0.34f + 0.06f * sin(i * 2.4f)
        val round = Vector3(emberAt.x - sin(a) * r, emberAt.y + 0.05f + 0.05f * sin(a * 2f + i), emberAt.z - cos(a) * r)
        val ahead = ctx.ahead(1.3f, ctx.eyeHeight + 0.05f) + Vector3(0.45f * sin(i * 1.9f), 0.12f * cos(i * 2.7f), 0f)
        var p = lerp(lerp(start + bob, round, smooth((t - 3.6f - i * 0.06f) / 1.8f)), ahead, smooth((t - 7.0f - i * 0.05f) / 1.5f))
        // They lean to a hand held out to them.
        for (k in 0..1) ctx.jointPos[k * Joint.N + Joint.PALM]?.let { h ->
            val to = h + Vector3(0f, 0.10f, 0f); val d = (to - p).len()
            p = p + (to - p) * (0.75f * exp(-d * d / 0.16f) * (1f - smooth((t - 7f) / 0.6f)))
        }
        // Never in the face.
        val d = p - ctx.eye; val l = d.len()
        return if (l < 0.45f && l > 1e-3f) ctx.eye + d * (0.45f / l) else p
    }

    fun update(dt: Float) {
        if (t < 0f) return
        if (dusk == 0f) { emberAt = ctx.ahead(LOW_AT, ctx.eyeHeight - LOW); sounds.play("flame", 0.18f) }
        dusk += dt
        dark.follow(ctx.eye)
        dark.level = 0.80f * smooth(dusk / 1.8f) * (1f - smooth((t - 9.6f) / 2.2f))
        if (held) { motes.begin(); tails.begin(); smoke.begin(); smoke.eye(ctx.eye); ember(smooth(dusk / 1.2f)); motes.end(); tails.end(); smoke.end(); return }
        free += dt
        t += if (t < END) dt * PACE else dt
        if (t < END) { frames++; worst = maxOf(worst, dt) } else if (!told) { told = true; android.util.Log.i(com.jamesashley.ouija.kit.Kit.TAG, "opening: the fires flew %.1f s, %d frames, the longest %.0f ms".format(free, frames, worst * 1000)) }
        while (lit < FIRES && t > 0.7f + lit * GAP) { if (lit % 3 == 0) sounds.play("flame", 0.22f, from[lit]); sounds.glint(); lit++ }
        if (!rung && t > 9.3f) { rung = true; sounds.play("bell", 0.6f) }
        if (leaving >= 0f) { leaving += dt; if (leaving > 1.5f && stray <= 0f) { t = -1f; leaving = -1f } }
        for (i in 0 until FIRES) at[i] = wander(i)
        step += dt
        if (step > 0.05f) { step = 0f; for (i in 0 until FIRES) { System.arraycopy(trail[i], 0, trail[i], 3, (TRAIL - 1) * 3); kept[i] = minOf(TRAIL, kept[i] + 1) } }
        for (i in 0 until FIRES) { trail[i][0] = at[i].x; trail[i][1] = at[i].y; trail[i][2] = at[i].z }
        paint()
    }

    /** Those of a short opening are all there at once, but fade in. */
    private fun born(i: Int) = smooth((t - 0.7f - i * GAP) / 0.8f) * if (brief) smooth(free / 0.9f) else 1f

    /** The first light, which only stands there: a small flame drawn the same each frame; what stirs in its glow stirs in the shader. */
    private fun ember(k: Float) {
        if (k <= 0.01f) return
        val e = ctx.eye; val p = emberAt
        smoke.color(tint.red * 0.30f + 0.06f, tint.green * 0.30f + 0.06f, tint.blue * 0.30f + 0.06f, 0.30f * k)
        smoke.puff(p.x, p.y + 0.02f, p.z, 0.30f, 0.4f, 0.2f, 0.7f)
        for (m in 0 until STRAY) {
            val s = seeds[LETTERS + m]; val f = m / STRAY.toFloat()
            val r = 0.016f * (1f - f) * sin(f * 3.14f + 0.35f); val a = TAU * (s * 13f % 1f)
            motes.color(tint.red, tint.green, tint.blue, k * (1f - 0.75f * f))
            motes.mote(p.x + cos(a) * r, p.y - 0.03f + 0.085f * f, p.z + sin(a) * r, 0.024f * (1f - 0.55f * f), e.x, e.y, e.z)
        }
    }

    private fun paint() {
        motes.begin(); tails.begin(); smoke.begin()
        if (t >= 0f) { flames(); stay(); if (free < 1.2f) { smoke.eye(ctx.eye); ember(1f - smooth(free / 1.2f)) } }
        motes.end(); tails.end(); smoke.end()
    }

    private fun flames() {
        val e = ctx.eye
        tails.eye(e); smoke.eye(e)
        val going = 1f - smooth((t - 8.6f) / 1.2f)
        if (going > 0f) for (i in 0 until FIRES) {
            val b = born(i) * going
            if (b <= 0.01f) continue
            tails.color(tint.red, tint.green, tint.blue, 0.75f * b)
            tails.ribbon(trail[i], kept[i], 0.075f, i * 0.37f, taper = Ribbons.TAIL, strength = Ribbons.TAIL, eaten = { k -> k * 0.8f })
            smoke.color(tint.red * 0.30f + 0.06f, tint.green * 0.30f + 0.06f, tint.blue * 0.30f + 0.06f, 0.22f * b)
            smoke.puff(at[i].x, at[i].y + 0.09f, at[i].z, 0.34f, i * 0.31f, 0.2f, t * 0.2f + i)
        }
        // The name hangs before the player, then goes up over the title's panel.
        val up = smooth((t - 10.4f) / 1.6f)
        val o = ctx.ahead(1.3f - 0.2f * up, ctx.eyeHeight + 0.05f + 0.40f * up)
        val wide = 1.12f - 0.20f * up
        val fly = leaving.coerceAtLeast(0f)
        if (fly < 1.5f) for (m in 0 until LETTERS) {
            val i = m % FIRES; val s = seeds[m]; val q = (s * 7.31f) % 1f
            val b = born(i)
            if (b <= 0.01f) continue
            // In the fire: born at its heart, rising and thinning as a flame does.
            val f = (t * (0.7f + 0.5f * q) + s * 9f) % 1f
            val r = 0.030f * (1f - f) * sin(f * 3.14f + 0.35f); val a = TAU * (s * 13f % 1f) + t * 1.5f
            val fx = at[i].x + cos(a) * r; val fy = at[i].y - 0.03f + f * (0.09f + 0.05f * q); val fz = at[i].z + sin(a) * r
            val (lx, ly) = letters[m]
            val k = smooth((t - 8.0f - 1.1f * s) / 1.1f)
            val sw = sin(k * 3.14f) * 0.14f
            var x = fx + (o.x + lx * wide + 0.0022f * sin(t * 2.1f + s * 40f) - fx) * k + sw * cos(s * 50f)
            var y = fy + (o.y + ly * wide + 0.0022f * cos(t * 1.7f + s * 60f) - fy) * k + sw * sin(s * 50f)
            var z = fz + (o.z - fz) * k
            if (fly > 0f) { val v = fly * (0.6f + 1.4f * q); x += cos(s * 90f) * v; y += sin(s * 90f) * v * 0.8f - 0.2f * fly * fly; z += (q - 0.3f) * v }
            val shine = 0.80f + 0.20f * sin(t * (2f + 3f * q) + s * 30f)
            val w = 0.35f * k * (if (s > 0.8f) 1f else 0.3f)
            motes.color(tint.red + (1f - tint.red) * w, tint.green + (1f - tint.green) * w, tint.blue + (1f - tint.blue) * w,
                b * (0.95f * k + (1f - k) * (1f - f * 0.8f)) * shine * (1f - smooth(fly / 1.4f)))
            motes.mote(x, y, z, 0.026f * (1f - k) * (1f - 0.5f * f) + (0.0165f + 0.006f * q) * k, e.x, e.y, e.z)
        }
    }

    /** The one that did not go with the rest. */
    private fun stay() {
        if (t < 9f || stray <= 0f) return
        val e = ctx.eye
        val p = Vector3(e.x - sin(1.25f) * 1.75f, ctx.eyeHeight - 0.25f + 0.05f * sin(t * 0.8f), e.z - cos(1.25f) * 1.75f)
        if (angle(p) < 24f || t > 70f || leaving > 20f) stray = (stray - 0.05f).coerceAtLeast(0f)
        for (m in 0 until STRAY) {
            val s = seeds[LETTERS + m]; val f = (t * 0.8f + s * 9f) % 1f
            val r = 0.03f * (1f - f); val a = TAU * (s * 13f % 1f) + t
            motes.color(tint.red, tint.green, tint.blue, smooth((t - 9f) / 1.5f) * stray * (1f - 0.8f * f))
            motes.mote(p.x + cos(a) * r, p.y + f * 0.13f, p.z + sin(a) * r, 0.028f * (1f - 0.5f * f), e.x, e.y, e.z)
        }
    }

    private companion object {
        const val FIRES = 12
        const val LETTERS = 1080
        const val STRAY = 36
        const val TRAIL = 14
        const val GAP = 0.24f
        const val END = 11.2f
        /** Where the first light stands and the fires gather: metres ahead, and below the eyes. Thirty degrees down. */
        const val LOW_AT = 0.9f
        const val LOW = 0.52f
        /** How fast the opening runs: the times above are for 1. */
        const val PACE = 1.35f
        /** Aqua, lantern, wisteria. */
        val TINTS = listOf(Color4(0.10f, 0.95f, 0.74f, 1f), Color4(1f, 0.56f, 0.16f, 1f), Color4(0.62f, 0.38f, 1f, 1f))
    }
}
