package com.jamesashley.ouija.core

import kotlin.math.abs

/** Finds how high a table is from a hand laid flat and still on it. One for each hand. */
class HandLevel {
    private var held = 0f
    private var sum = 0f
    private var at = P2(0f, 0f)
    private var first = 0f
    /** 0..1: how nearly it is done. */
    val progress get() = (held / HOLD).coerceIn(0f, 1f)

    fun clear() { held = 0f; sum = 0f }

    /**
     * [tips] are the heights of the four fingertips and [place] where the hand is, seen from above; [near] is the height
     * it is thought to be. Returns the table's height once the hand has lain still long enough, else null.
     */
    fun update(dt: Float, tips: List<Float>, place: P2, near: Float): Float? {
        if (tips.size < 4 || tips.max() - tips.min() > FLAT) { clear(); return null }
        val h = tips.sorted().let { (it[1] + it[2]) / 2 }
        if (abs(h - near) > REACH) { clear(); return null }
        if (held == 0f || abs(h - first) > STILL || place.dist(at) > STILL * 2) { clear(); first = h; at = place }
        held += dt; sum += h * dt
        if (held < HOLD) return null
        return (sum / held - SKIN).also { clear() }
    }

    companion object {
        const val HOLD = 1.2f
        /** From the tracked point inside a fingertip to the skin under it. */
        const val SKIN = 0.008f
        private const val FLAT = 0.022f
        private const val STILL = 0.007f
        private const val REACH = 0.30f
    }
}
