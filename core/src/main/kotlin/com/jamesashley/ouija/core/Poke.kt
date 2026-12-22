package com.jamesashley.ouija.core

/**
 * A pinch at a thing, told by the system at any moment, for a rite that asks for it once a frame. It counts only if it was
 * made just now. Kept longer, one made while Koko was still speaking did the next rite by itself, and a finger on the deck,
 * which the system may also tell as a pinch, drew two cards.
 */
class Poke(private val now: () -> Long = System::nanoTime) {
    private var at: Long? = null
    fun set() { at = now() }
    fun clear() { at = null }
    /** Whether there was one just now; it is used up. */
    fun take(): Boolean { val a = at ?: return false; at = null; return now() - a < FRESH }
    companion object { const val FRESH = 300_000_000L }
}
