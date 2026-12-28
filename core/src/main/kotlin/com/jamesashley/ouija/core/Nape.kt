package com.jamesashley.ouija.core

/** How she behaves behind the player's chair (app: AtBack). */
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
}
