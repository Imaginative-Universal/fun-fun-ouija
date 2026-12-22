package com.jamesashley.ouija.core

/** How she behaves behind the player's chair, and the one look they get at her (app: AtBack). */
object Nape {
    /** Degrees from the line of sight at which her fingers are gone: wider than [Periphery.GLANCE], they are close and pale. */
    const val SEEN = 42f

    /** Metres behind the head she breathes, when she has drawn closer [grip] times. */
    fun metres(grip: Int): Float = (0.75f - 0.10f * grip).coerceAtLeast(0.22f)
    fun loud(grip: Int): Float = (0.5f + 0.1f * grip).coerceAtMost(1f)
    /** Seconds from one breath to the next. */
    fun breath(grip: Int): Float = (9f - 0.7f * grip).coerceAtLeast(5f)
    /** Metres forward of the eyes that her fingers come: never far enough to be looked straight at. */
    fun reach(grip: Int): Float = (0.10f + 0.035f * grip).coerceAtMost(0.27f)

    // The strike, in seconds: a shape in the dark, then the face, then nothing.
    const val DIM = 4.6f
    const val LUNGE = 6.4f
    /** Dead silence before it. */
    const val HUSH = 0.28f
    /** How long it takes to reach the player once it moves. */
    const val RUSH = 0.42f
    const val GONE = 7.8f
    /** Dark and silent until here. */
    const val OVER = 10.1f

    /** How far through its rush the face is, 0..1, [t] seconds after it moved: slow for an instant, and fastest as it arrives. */
    fun rush(t: Float): Float { val k = (t / RUSH).coerceIn(0f, 1f); return k * k }
    /** How much light it has, [go] of the way: a shape in the dark, until it is nearly there. */
    fun lit(go: Float): Float = 0.07f + 0.93f * go * go
    /** Metres from the eyes to the face, [go] of the way through its rush. Gentle, it stays where it is. */
    fun away(gentle: Boolean, go: Float): Float = if (gentle) 1.15f else 1.70f - 1.28f * go
}
