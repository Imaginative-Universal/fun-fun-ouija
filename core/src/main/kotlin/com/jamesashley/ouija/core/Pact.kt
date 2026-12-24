package com.jamesashley.ouija.core

import java.time.LocalDateTime
import kotlin.random.Random

/** How she meets the player at the start of a session. */
enum class Greeting { FIRST, WELCOME, MISSED_YOU, LEFT_OPEN, LONG_OPEN }

/** Everything kept of one player between sessions, as plain strings so the app can put it in preferences. */
class Pact(val facts: MutableMap<String, String> = LinkedHashMap()) {
    var name: String
        get() = facts["name"].orEmpty()
        set(v) { facts["name"] = v }
    var lesson: Int
        get() = int("lesson")
        set(v) { facts["lesson"] = v.toString() }
    var beat: Int
        get() = int("beat")
        set(v) { facts["beat"] = v.toString() }
    /** Epoch seconds when the app was last alive. */
    var lastSeen: Long
        get() = facts["last"]?.toLongOrNull() ?: 0L
        set(v) { facts["last"] = v.toString() }
    /** The board is open: GOODBYE has not been said. */
    var open: Boolean
        get() = facts["open"] == "1"
        set(v) { facts["open"] = if (v) "1" else "" }
    /** How this playthrough ended: [PROMISED], [FREE], or empty while it has not. */
    var ended: String
        get() = facts["ended"].orEmpty()
        set(v) { facts["ended"] = v }

    /** How many playthroughs this player has finished, and which one they are in, 1 to [RUNS]. */
    val plays get() = int("plays")
    val run get() = (plays + 1).coerceAtMost(RUNS)
    /** A card has been filled and the next not begun: they are to be told that there is one, and that it is another game. */
    val nextWaits get() = plays in 1 until RUNS && lesson == 0 && beat == 0 && ended.isEmpty()
    /** What came through in earlier playthroughs and has not gone home. */
    val followers get() = DEMONS.take((plays - 1).coerceAtLeast(0))
    /** How often the card turns out to have been signed already: never only once, even the first time. */
    val signatures get() = 6 + plays

    /**
     * It begins again, and she has never seen the player before. Kept: who they are, how often they have played, and the
     * letter they promised, for whoever comes next.
     */
    fun again(random: Random = Random.Default) {
        val was = HashMap(facts)
        facts.clear()
        for (k in listOf("name", "last", "promise")) was[k]?.let { facts[k] = it }
        facts["known"] = "1"
        facts["plays"] = ((was["plays"]?.toIntOrNull() ?: 0) + 1).toString()
        facts.putAll(Deal.again(was, random))
    }

    /** Part way through a card: it can be started over. */
    val midway get() = name.isNotEmpty() && ended.isEmpty() && (lesson > 0 || beat > 0)
    /**
     * This card from its first lesson. Kept: who they are, the cards they have filled, what was dealt for this one, and who
     * sent them; everything done and answered on it is gone.
     */
    fun over() { facts.keys.retainAll(OVER + Deal.SLOTS.keys) }

    /** The name is known: does it begin with the letter that was promised? */
    fun meet() {
        facts.remove("letter")
        if (!facts["promised"].isNullOrEmpty() && name.startsWith(facts.getValue("promised"))) facts["letter"] = "1"
    }

    private fun int(k: String) = facts[k]?.toIntOrNull() ?: 0

    /** What each power cost, in order. */
    val tally: List<String> get() = facts["tally"].orEmpty().split('|').filter { it.isNotEmpty() }.map { RENAMED[run]?.get(it) ?: it }
    fun owe(what: String) { if (what !in tally) facts["tally"] = (tally + what).joinToString("|") }

    val stamps: Int get() = int("stamps")
    fun stamp(n: Int) { if (n > stamps) facts["stamps"] = n.coerceAtMost(STAMPS).toString() }

    fun greeting(now: Long): Greeting {
        // Played to the end and begun again, it is the first time: she has never met them.
        // Nor has she met somebody who has not yet given a name: a new game is saved as it goes, before they have one.
        if (lastSeen == 0L || name.isEmpty() || lesson == 0 && beat == 0) return Greeting.FIRST
        val away = now - lastSeen
        return when {
            open && away > DAY -> Greeting.LONG_OPEN
            open -> Greeting.LEFT_OPEN
            away > 3 * DAY -> Greeting.MISSED_YOU
            else -> Greeting.WELCOME
        }
    }

    companion object {
        const val DAY = 86_400L
        private val OVER = setOf("name", "last", "promise", "known", "plays", "sender", "promised", "letter")
        const val STAMPS = 7
        /** By playthrough: what a card begun before 23 December 2026 has on its list, and what is there in its place now. */
        private val RENAMED = mapOf(
            2 to mapOf("a quiet night" to "a good night's sleep", "one pin" to "one itch", "two pins" to "two itches", "three pins" to "three itches"),
            3 to mapOf("your reflection" to "the words to your favorite song"),
            4 to mapOf("the light in your window" to "the warmth of a fire"),
        )
        const val RUNS = 5
        /** The two ways a playthrough ends: forgotten for a promise, or, in the last, with her gone. */
        const val PROMISED = "pact"
        const val FREE = "free"
        /** Who comes through in the second, third and fourth playthroughs, and stays. */
        val DEMONS = listOf("pazuzu", "lilith", "buer")

        /** The hour of the ox, when the old curses were made: one to three in the morning. */
        fun oxHour(t: LocalDateTime) = t.hour in 1..2

        /** The quit button's words, by lesson (0 the first). It always quits. */
        fun quitLabel(lesson: Int) = when {
            lesson < 3 -> "Quit"
            lesson < 6 -> "Quit?"
            else -> "Leave the door open"
        }

        /** How she puts the time away. */
        fun away(s: Long) = when {
            s < 120 -> "a moment"
            s < 3600 -> "${s / 60} minutes"
            s < 2 * 3600 -> "an hour"
            s < DAY -> "${s / 3600} hours"
            s < 2 * DAY -> "a whole day"
            else -> "${s / DAY} days"
        }
    }
}
