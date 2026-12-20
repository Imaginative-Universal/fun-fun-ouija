package com.jamesashley.ouija.core

import kotlin.random.Random

/**
 * What differs from one playing to the next. Each slot is a fact the scripts ask about ("if": "food=b"). The first
 * playing gets every "a"; each one after it gets, in every slot, something other than what the last one had.
 */
object Deal {
    val SLOTS = linkedMapOf(
        "food" to "abc",    // lesson 1: the silly question
        "ask" to "ab",      // lesson 2: what the board asks the player
        "behind" to "abc",  // lesson 2: what is behind them
        "want" to "abc",    // lesson 3: what it wants
        "hole" to "ab",     // lesson 3: the eye in the wall, or the dead channel
        "past" to "abc",    // lesson 4: the first card
        "memory" to "abc",  // lesson 5: what the candle costs
        "fire" to "abc",    // the opening: where the foxfires come from, and their colour
    )

    /** Gives every slot that has nothing its first choice. */
    fun fill(facts: MutableMap<String, String>) { for (s in SLOTS.keys) if (facts[s].isNullOrEmpty()) facts[s] = "a" }

    fun again(last: Map<String, String>, random: Random): Map<String, String> =
        SLOTS.mapValues { (s, all) -> all.filter { it.toString() != (last[s] ?: "a") }.random(random).toString() }
}
