package com.jamesashley.ouija.core

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin

/**
 * The sky in the attic's window. It turns as the demon of the southwest wind draws near: a clear night with a moon ([CLEAR]),
 * then cloud ([CLOUD]), then storm with rain and lightning ([STORM]), then dust and locusts ([DUST]). It is always on its way
 * from one to the next and never jumps. Lightning is a flash, so it keeps [Flashes]' rule and is left out in the gentle setting.
 */
class Weather(private val seed: Int = 5) {
    var now = CLEAR
        private set
    private var goal = CLEAR
    private var wait = 5f
    private var bolts = 0
    private var lit = 99f
    /** Lightning struck this frame: thunder comes [delay] seconds after. */
    var struck = false
        private set
    var delay = 0f
        private set

    fun toward(to: Float) { goal = to.coerceIn(CLEAR, DUST) }
    fun set(to: Float) { goal = to.coerceIn(CLEAR, DUST); now = goal; lit = 99f; wait = 5f }

    val moon get() = 1f - ramp(0.2f, 1.1f)
    val cloud get() = ramp(0.1f, 1.2f) * (1f - dust)
    val rain get() = ramp(1.2f, 1.9f) * (1f - ramp(2.1f, 2.6f))
    val dust get() = ramp(2.1f, 2.9f)
    /** How hard it blows, 0..1. */
    val wind get() = 0.12f + 0.88f * ramp(0f, 2.6f)
    /** How bright the lightning is just now, 0..1. */
    val flash get() = if (lit < LIT) 1f else (1f - (lit - LIT) / FADE).coerceIn(0f, 1f)

    private fun ramp(a: Float, b: Float) = ((now - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

    fun update(dt: Float, gentle: Boolean) {
        now += (goal - now).coerceIn(-dt / BACK, dt / STAGE)
        lit += dt; struck = false
        if (gentle || now < 1.35f) return
        wait -= dt
        if (wait > 0f) return
        val h = abs(sin((seed * 31 + bolts++) * 12.9898f) * 43758.547f).let { it - floor(it) }
        struck = true; lit = 0f; delay = 0.7f + 1.8f * h
        // Now and then a second one close behind the first, but never so close that it flickers.
        wait = if (h > 0.6f && bolts % 2 == 1) Flashes.LEAST + 0.25f else 7f + 9f * h
    }

    companion object {
        const val CLEAR = 0f
        const val CLOUD = 1f
        const val STORM = 2f
        const val DUST = 3f
        /** Seconds from one kind of weather to the next, and back when it is over. */
        const val STAGE = 32f
        const val BACK = 5f
        private const val LIT = 0.12f
        private const val FADE = 0.45f
    }
}
