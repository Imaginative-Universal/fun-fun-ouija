package com.jamesashley.ouija.core

import kotlin.random.Random

/**
 * What comes of not giving a name when one is asked for. Refused once (NO, GOODBYE, or nothing said for [FIRST] seconds)
 * she leans in; again, and the planchette goes looking for [letter] by itself, against the hand; and if the hand holds out
 * for [FIGHT] seconds it is taken there. Any other letter given on the way is an answer like any other.
 */
class Refusal(val letter: String) {
    enum class Step { LEAN, PULL, TAKE }

    /** How far it has gone: 0 only asked, 1 leaned in, 2 pulling, 3 taken. */
    var stage = 0
        private set
    private var clock = 0f

    /** One frame. [glyph]: what was named, if anything; [talking]: she is speaking, and waits for no one meanwhile; [moving]: the player is steering, and may be on the way to a letter. */
    fun update(dt: Float, glyph: String?, talking: Boolean, moving: Boolean): Step? {
        if (!talking) clock += if (moving && stage < 2) dt * 0.5f else dt
        val no = glyph == Board.NO || glyph == Board.GOODBYE
        val on = when (stage) { 0 -> no || clock >= FIRST; 1 -> no || clock >= SECOND; 2 -> clock >= FIGHT; else -> false }
        if (!on) return null
        clock = 0f
        return Step.entries[stage++]
    }

    companion object {
        const val FIRST = 15f
        const val SECOND = 11f
        const val FIGHT = 11f
        /** First letters that many names have, so that it is likely to be somebody's. */
        private const val COMMON = "JMASDKLRCE"

        /** Not the first letter of [own] name: it is somebody else she wants. */
        fun forPlayer(own: String, random: Random = Random): Refusal =
            Refusal(COMMON.filter { it != own.firstOrNull()?.uppercaseChar() }.random(random).toString())
    }
}
