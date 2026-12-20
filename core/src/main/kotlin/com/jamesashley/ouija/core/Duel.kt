package com.jamesashley.ouija.core

/** What Koko teaches in the fifth playthrough, and what is later done to her with it. */
enum class Spell { WARD, BOLT, SIGIL, SALT }

/**
 * A fight, without its pictures. The foe circles, gathers itself and strikes; a ward held up as it strikes turns it
 * aside and leaves it open. What hurts it depends on what it is doing. It can be won and not lost: when the player has
 * no strength left the foe has had enough for a while, and they get it back.
 * [needs]: the spell that ends each round, in order; the foe's strength is shared out evenly among them.
 */
class Duel(private val needs: List<Spell>, private val gentle: Boolean = false) {
    enum class Mood { CIRCLING, GATHERING, STRIKING, OPEN, RESTING, BEATEN }
    enum class Event { GATHERS, STRIKES, TURNED, HURT, STUNG, ROUND, NOTHING, SPENT, WON }

    init { require(needs.isNotEmpty()) { "a duel needs a round" } }

    var mood = Mood.CIRCLING
        private set
    /** Seconds in this mood. */
    var since = 0f
        private set
    /** The round, from 0. */
    var round = 0
        private set
    /** What is left of the foe in this round, 1 to 0. At 0 only the spell the round asks for will end it. */
    var foe = 1f
        private set
    /** What is left of the player, 1 to 0. */
    var you = 1f
        private set
    /** The ward is being held up. */
    var warded = false

    val won get() = mood == Mood.BEATEN
    /** The spell that ends this round. */
    val asks: Spell? get() = needs.getOrNull(round)
    /** The foe has nothing left but what the round's own spell must take. */
    val ready get() = !won && foe <= 0f
    /** What is left of the foe in the whole fight, 1 to 0. */
    val left get() = if (won) 0f else (needs.size - round - 1 + foe) / needs.size

    private fun go(m: Mood) { mood = m; since = 0f }

    /** Time passes. What happened, or null. */
    fun update(dt: Float): Event? {
        if (won) return null
        since += dt
        val slow = if (gentle) 1.6f else 1f
        return when (mood) {
            Mood.CIRCLING -> {
                you = (you + dt * 0.02f).coerceAtMost(1f)
                // With nothing left it does not strike again: the round waits for its spell.
                if (!ready && since > CIRCLE * slow) { go(Mood.GATHERING); Event.GATHERS } else null
            }
            // Long enough to see it and get a hand up.
            Mood.GATHERING -> if (since > GATHER * slow) { go(Mood.STRIKING); Event.STRIKES } else null
            Mood.STRIKING -> if (since <= STRIKE) null else if (warded) { go(Mood.OPEN); Event.TURNED } else {
                you = (you - if (gentle) 0.15f else 0.28f).coerceAtLeast(0f)
                if (you <= 0f) { go(Mood.RESTING); Event.SPENT } else { go(Mood.CIRCLING); Event.STUNG }
            }
            Mood.OPEN -> { if (since > OPEN * slow) go(Mood.CIRCLING); null }
            Mood.RESTING -> { you = (you + dt / REST).coerceAtMost(1f); if (you >= 1f) go(Mood.CIRCLING); null }
            Mood.BEATEN -> null
        }
    }

    /** [spell] lands on it. */
    fun cast(spell: Spell): Event {
        if (won) return Event.NOTHING
        if (ready) {
            if (spell != asks) return Event.NOTHING
            round++
            if (round >= needs.size) { go(Mood.BEATEN); return Event.WON }
            foe = 1f; go(Mood.CIRCLING)
            return Event.ROUND
        }
        val open = mood == Mood.OPEN
        val hurt = when (spell) {
            // It only turns things aside; holding it up is what counts.
            Spell.WARD -> 0f
            Spell.BOLT -> if (open) 0.40f else 0.16f
            Spell.SIGIL -> if (open) 0.55f else 0.22f
            // Salt stops a strike that is still being gathered.
            Spell.SALT -> if (mood == Mood.GATHERING) 0.30f else 0.12f
        }
        if (hurt == 0f) return Event.NOTHING
        foe = (foe - hurt * if (gentle) 1.4f else 1f).coerceAtLeast(0f)
        if (foe < 0.001f) foe = 0f
        if (ready || spell == Spell.SALT && mood == Mood.GATHERING) go(Mood.CIRCLING)
        return Event.HURT
    }

    companion object {
        /** Seconds it goes round, gathers, strikes, stays open after a ward, and leaves a beaten player alone. */
        const val CIRCLE = 3.5f
        const val GATHER = 1.8f
        const val STRIKE = 0.5f
        const val OPEN = 3.5f
        const val REST = 6f
        /** The Inugami, and then Koko, who taught them. */
        val DOG = listOf(Spell.BOLT, Spell.SIGIL, Spell.SALT)
        val KOKO = listOf(Spell.BOLT, Spell.SALT, Spell.WARD, Spell.SIGIL)
    }
}
