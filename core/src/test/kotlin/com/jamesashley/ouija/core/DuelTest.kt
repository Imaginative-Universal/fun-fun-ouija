package com.jamesashley.ouija.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DuelTest {
    private val dt = 1f / 60

    /** Plays as someone who has understood it; seconds taken. */
    private fun play(d: Duel, most: Float = 600f): Float {
        var t = 0f; var next = 0f
        while (!d.won && t < most) {
            t += dt
            d.warded = d.mood == Duel.Mood.GATHERING || d.mood == Duel.Mood.STRIKING
            d.update(dt)
            if (t > next) { next = t + 1.2f; d.cast(if (d.ready) d.asks!! else Spell.BOLT) }
        }
        return t
    }

    @Test fun bothFightsCanBeWon() {
        for (gentle in listOf(false, true)) for (needs in listOf(Duel.DOG, Duel.KOKO)) {
            val d = Duel(needs, gentle)
            play(d)
            assertTrue(d.won); assertEquals(0f, d.left, 0f)
            assertEquals(Duel.Event.NOTHING, d.cast(Spell.BOLT))
        }
    }

    @Test fun doingNothingNeverLosesIt() {
        for (gentle in listOf(false, true)) {
            val d = Duel(Duel.DOG, gentle)
            var spent = 0; var back = 0; var was = d.mood
            repeat(60 * 600) {
                if (d.update(dt) == Duel.Event.SPENT) spent++
                if (was == Duel.Mood.RESTING && d.mood == Duel.Mood.CIRCLING) { back++; assertEquals(1f, d.you, 0.001f) }
                was = d.mood
                assertTrue(d.you in 0f..1f)
            }
            assertTrue("spent $spent back $back", spent > 1 && back >= spent - 1)
            assertFalse(d.won)
            play(d); assertTrue(d.won)
        }
    }

    @Test fun aWardTurnsTheStrikeAndOpensIt() {
        val d = Duel(Duel.DOG)
        while (d.update(dt) != Duel.Event.GATHERS) Unit
        d.warded = true
        var e: Duel.Event? = null
        while (e != Duel.Event.TURNED) { e = d.update(dt); assertFalse(e == Duel.Event.STUNG) }
        assertEquals(1f, d.you, 0.001f); assertEquals(Duel.Mood.OPEN, d.mood)
        d.cast(Spell.BOLT); val open = 1f - d.foe
        val other = Duel(Duel.DOG); other.cast(Spell.BOLT)
        assertTrue(open > 1f - other.foe)
    }

    @Test fun onlyTheRightSpellEndsARound() {
        val d = Duel(Duel.KOKO)
        for (n in Duel.KOKO.indices) {
            assertEquals(n, d.round)
            while (!d.ready) d.cast(Spell.SIGIL)
            for (s in Spell.entries) if (s != d.asks) assertEquals(Duel.Event.NOTHING, d.cast(s))
            // It waits for the spell, however long that takes, and does not strike meanwhile.
            repeat(60 * 60) { assertEquals(null, d.update(dt)) }
            assertEquals(if (n == Duel.KOKO.lastIndex) Duel.Event.WON else Duel.Event.ROUND, d.cast(d.asks!!))
        }
    }
}
