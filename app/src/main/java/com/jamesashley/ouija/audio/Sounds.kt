package com.jamesashley.ouija.audio

import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.audio.Sfx
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** The game's short sounds. [at] places one left or right of where the player faces. */
class Sounds(private val ctx: SceneContext) {
    private val sfx: Sfx = ctx.sfx
    private val ids = listOf("crack", "bell", "knock", "whisper", "card", "flame", "thump", "creak", "stone", "page", "tear", "breath", "rewind").associateWith { sfx.asset("sfx/$it.ogg") }
    private val slide = sfx.asset("sfx/slide.ogg")
    private val tick = sfx.synth("tick", 0.09f) { t, _ -> 0.6f * exp(-t * 60f) * sin(2 * PI.toFloat() * 1150f * t) }
    private var slideStream = 0
    private var slideVolume = 0f

    /** Things are being put back where they were: nothing is heard of it. */
    var muted = false

    fun play(name: String, volume: Float = 0.6f, at: Vector3? = null) {
        if (muted) return
        sfx.play(ids[name] ?: 0, volume, at?.let { pan(it) } ?: 0f)
    }

    private val grease = sfx.asset("sfx/grease.ogg")
    private var greaseStream = 0
    private var greaseVolume = 0f
    private var greaseRate = 1f

    /** A grease pencil squeaking over the table as a line is drawn: [speed] of the finger, metres a second; it is silent when that is 0. */
    fun grease(speed: Float, dt: Float, at: Vector3? = null) {
        val k = (speed / 0.22f).coerceIn(0f, 1f)
        greaseVolume += ((if (speed > 0.012f) 0.16f + 0.40f * k else 0f) - greaseVolume) * (dt * 14f).coerceAtMost(1f)
        // A quicker stroke squeaks higher.
        greaseRate += (0.82f + 0.38f * k - greaseRate) * (dt * 7f).coerceAtMost(1f)
        if (greaseStream == 0 && greaseVolume > 0.03f) { greaseStream = sfx.play(grease, greaseVolume, rate = greaseRate, loop = true, priority = 2); android.util.Log.i(com.jamesashley.ouija.kit.Kit.TAG, "pencil: stream $greaseStream, %.2f m/s".format(speed)) }
        if (greaseStream != 0 && greaseVolume < 0.006f) { sfx.stop(greaseStream); greaseStream = 0 }
        sfx.setVolume(greaseStream, greaseVolume, at?.let { pan(it) } ?: 0f); sfx.setRate(greaseStream, greaseRate)
    }

    private val chime = sfx.synth("glint", 0.25f) { t, _ -> 0.35f * exp(-t * 18f) * (sin(2 * PI.toFloat() * 1760f * t) + 0.5f * sin(2 * PI.toFloat() * 2637f * t)) }
    /** A finger passing along a lit line. */
    fun glint() { sfx.play(chime, 0.16f, minGapMs = 70) }

    fun tick() { sfx.play(tick, 0.35f) }

    /** The planchette's rub on the board; [speed] in metres a second. */
    fun slide(speed: Float, dt: Float) {
        slideVolume += ((speed / 0.13f).coerceIn(0f, 1f) * 0.4f - slideVolume) * (dt * 9f).coerceAtMost(1f)
        if (slideStream == 0 && slideVolume > 0.02f) slideStream = sfx.play(slide, slideVolume, loop = true, priority = 2)
        if (slideStream != 0 && slideVolume < 0.005f) { sfx.stop(slideStream); slideStream = 0 }
        sfx.setVolume(slideStream, slideVolume)
    }

    private fun pan(p: Vector3): Float {
        val x = p.x - ctx.eye.x; val z = p.z - ctx.eye.z
        val l = kotlin.math.sqrt(x * x + z * z).coerceAtLeast(0.01f)
        // The right hand of a line of sight (lx, lz) is (-lz, lx).
        return ((x * -ctx.look.z + z * ctx.look.x) / l * 0.8f).coerceIn(-0.8f, 0.8f)
    }

    fun quiet() { if (slideStream != 0) sfx.stop(slideStream); slideStream = 0; slideVolume = 0f; if (greaseStream != 0) sfx.stop(greaseStream); greaseStream = 0; greaseVolume = 0f }
}
