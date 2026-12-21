package com.jamesashley.ouija.core

/**
 * The rings on a mirror that gives like water: where something went through, how far its ring has run, and how strong it
 * still is. The Water and Wet graphs draw them; there are only [SLOTS] at a time, as those have numbers for no more.
 */
class Rings {
    val x = FloatArray(SLOTS); val y = FloatArray(SLOTS); private val age = FloatArray(SLOTS) { 9f }; private val hard = FloatArray(SLOTS)
    private var quiet = 9f

    /** Metres the front of ring [i] has run. */
    fun reach(i: Int) = age[i] * SPEED
    /** How strong it is, 0..1: up at once, then fading as it spreads. */
    fun strength(i: Int): Float { val t = age[i]; return if (t >= LIFE) 0f else { val k = 1f - t / LIFE; hard[i] * (t / RISE).coerceAtMost(1f) * k * k } }
    val calm get() = age.all { it >= LIFE }

    /** Something goes through at ([px], [py]), metres. A small stir ([k] under a half) waits for its turn and never cuts another ring short. */
    fun drop(px: Float, py: Float, k: Float) {
        val small = k < 0.5f
        if (small && quiet < GAP) return
        for (i in 0 until SLOTS) if (age[i] < 0.12f && (x[i] - px) * (x[i] - px) + (y[i] - py) * (y[i] - py) < NEAR * NEAR) { hard[i] = maxOf(hard[i], k); return }
        val i = (0 until SLOTS).firstOrNull { age[it] >= LIFE } ?: if (small) return else (0 until SLOTS).minByOrNull { strength(it) + if (age[it] < RISE) 1f else 0f }!!
        x[i] = px; y[i] = py; age[i] = 0f; hard[i] = k.coerceIn(0f, 1f); quiet = 0f
    }

    fun update(dt: Float) { quiet += dt; for (i in 0 until SLOTS) if (age[i] < LIFE) age[i] += dt }
    fun clear() = age.fill(9f)

    companion object {
        const val SLOTS = 8
        /** Metres a second, and how many seconds a ring lasts. */
        const val SPEED = 0.13f
        const val LIFE = 2.2f
        private const val RISE = 0.09f
        /** Seconds between small stirs; metres within which two fingers going in together make one ring. */
        private const val GAP = 0.28f
        private const val NEAR = 0.018f
    }
}
