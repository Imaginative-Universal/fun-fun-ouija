package com.jamesashley.ouija.core

/**
 * What haunts the room in each playthrough, so that a player who comes back does not meet the same things again: the
 * sounds that come out of the room as dread rises, the creatures at the edge of sight, and how hard all of it comes.
 * The first playthrough is the game as it was. Each later one has its own, after its demon, and comes harder.
 *
 * Borrowed (docs/LORE.md): the two claps from The Conjuring; the tongue click from Hereditary; the ball that rolls to
 * the feet from The Changeling; steps overhead and the slam from Paranormal Activity; the three knocks from The
 * Babadook; the clicking in the throat from A Quiet Place; the music box from Insidious; the humming from Mama; nails on the window from Salem's Lot.
 */
object Haunt {
    /** A sound of the room: [name], from what dread on, and how many shares of the draw it has. */
    data class Sound(val name: String, val from: Float, val shares: Int = 1)

    /** The figures, the crawling shade and the soot of the first playthrough. */
    val FIRST = listOf(FIGURE, "shade")
    /** Any of the filmed figures. */
    const val FIGURE = "ghost"
    /** What crawls about the floor at the player's feet, and what reaches up from under the chair. */
    const val SKITTER = "skitter"
    const val REACH = "reach"
    /** What goes by right behind the player, from one ear to the other: in every playthrough. */
    val BEHIND = listOf("pass", "run")

    /** The woman with the wet hair, whose face it covers. */
    val HERS = listOf("tall", "crawl")
    /** The figures that go on hands and knees: hers, and two that are not. */
    val LOW = listOf("crawl", "creep", "shroud")
    /** She who hangs in the air over the player and leans down: above the line of sight, where nobody looks for anything. */
    const val ABOVE = "witch"
    /** Four more women, kept back until the fifth lesson of the first playthrough. None of them is the one with the wet hair. */
    val WOMEN = listOf("widow", "bride", "hands", "sewn")
    /** Which come in the first playthrough: three, two of them never met before, in any order. */
    fun three(random: kotlin.random.Random): List<String> = WOMEN.shuffled(random).let { it.take(2) + (it.drop(2) + listOf("veil", "bent")).random(random) }.shuffled(random)
    /** Pictures made for one moment only: never met about the room. */
    val STAGED = listOf("squat", "shears", "pace", "steps", "sit", "boy", "back", "floats", "sheet1", "sheet2", "sheet3")

    /**
     * Whether she may be met in the room, in [lesson] (from 0). In the first playthrough she is outside: at the window, at the
     * barred door, and then on the stairs of lesson 7. Until she has come down those nobody like her is in the house.
     */
    fun indoors(run: Int, lesson: Int): Boolean = run > 1 || lesson >= 7

    /** Who has a sound of their own, made for their picture (tools/art/calls.py): two takes of each. */
    val CALLS = listOf("tall", "crawl", "bent", "old", "veil", "widow", "bride", "hands", "sewn", "creep", "shroud", ABOVE, "sit", "lilith", "pazuzu")
    /** What each figure is heard by, from where it stands: the [n]th time. She on the stairs is the tall one. */
    fun voice(figure: String, n: Int): String = (if (figure == "steps") "tall" else figure).let { if (it in CALLS) "call_$it${1 + n % 2}" else "rattle" }
    /** How often one at the edge of sight calls before it is looked at: before the fifth lesson once only, and then as long as it stands there. */
    fun calls(early: Boolean): Int = if (early) 1 else Int.MAX_VALUE
    /** One figure becoming another. */
    const val FLICKER = "flicker"

    fun sounds(run: Int): List<Sound> = when (run.coerceIn(1, Pact.RUNS)) {
        1 -> listOf(Sound("board", 0f), Sound("steps", 0.15f), Sound("voices", 0.15f), Sound("scratch", 0.3f), Sound("steps", 0.3f),
            Sound("weep", 0.45f), Sound("voices", 0.45f), Sound("rattle", 0.6f), Sound("scratch", 0.6f), Sound("pass", 0.25f, 2), Sound("run", 0.55f))
        // The roof: the hatch, wings, and something heavy that walks about up there.
        2 -> listOf(Sound("board", 0f), Sound("above", 0.1f, 2), Sound("creak", 0.1f), Sound("wings", 0.2f), Sound("knock", 0.25f),
            Sound("walls", 0.3f), Sound("ball", 0.35f), Sound("bang", 0.4f), Sound("skitter", 0.4f), Sound("approach", 0.55f), Sound("pass", 0.2f, 2), Sound("run", 0.5f))
        // Glass: who taps on it, hums to herself, and clicks her tongue.
        3 -> listOf(Sound("glass", 0.05f, 2), Sound("hum", 0.1f), Sound("click", 0.2f), Sound("musicbox", 0.25f), Sound("clap", 0.3f),
            Sound("weep", 0.35f), Sound("approach", 0.4f), Sound("slither", 0.45f), Sound("bang", 0.5f), Sound("walls", 0.55f), Sound("pass", 0.15f, 2), Sound("run", 0.45f))
        // The wheel of legs: things that roll and run, and a count kept on the door.
        4 -> listOf(Sound("skitter", 0.05f, 2), Sound("knock", 0.1f), Sound("ball", 0.15f), Sound("walls", 0.2f), Sound("click", 0.3f),
            Sound("approach", 0.35f), Sound("slither", 0.4f), Sound("above", 0.45f), Sound("bang", 0.5f), Sound("clap", 0.55f), Sound("run", 0.2f, 2), Sound("pass", 0.3f))
        // The dog: in the walls, under the chair, behind it, and everything that came before it all at once.
        else -> listOf(Sound("walls", 0.05f, 2), Sound("growl", 0.1f), Sound("pant", 0.15f), Sound("skitter", 0.2f), Sound("approach", 0.25f, 2),
            Sound("slither", 0.3f), Sound("bang", 0.35f), Sound("knock", 0.4f), Sound("clap", 0.45f), Sound("above", 0.5f), Sound("glass", 0.55f), Sound("pass", 0.15f, 2), Sound("run", 0.3f))
    }

    /** What may come at the edge of sight unbidden. Demons that followed the player are added to it elsewhere. */
    fun creatures(run: Int): List<String> = when (run.coerceIn(1, Pact.RUNS)) {
        1 -> FIRST
        2 -> listOf(FIGURE, FIGURE, FIGURE, SKITTER)
        3 -> listOf(FIGURE, FIGURE, REACH, SKITTER)
        4 -> listOf(FIGURE, FIGURE, FIGURE, SKITTER, SKITTER, REACH)
        else -> listOf(FIGURE, FIGURE, REACH, REACH, SKITTER)
    }

    /** What comes next in [run], after [last]: what crawls or reaches is never followed by the same again. */
    fun next(run: Int, last: String?, followers: List<String>, random: kotlin.random.Random): String =
        (creatures(run) + followers).let { all -> all.filter { it != last || it == FIGURE }.ifEmpty { all } }.random(random)

    /**
     * Which of the demons that [followed] the player may still come unbidden in this lesson, after those that [came]: each once a
     * lesson at most. In the third playthrough Pazuzu was one draw in three, and came fifteen times in seven lessons.
     */
    fun due(followed: List<String>, came: Set<String>): List<String> = followed.filter { it !in came }

    /**
     * Which of the [followers] may come unbidden in a lesson of these [beats]: none where they are called to look on ("attend"),
     * before it or after it. Pazuzu stood in the room and at the edge of sight at once.
     */
    fun unbidden(followers: List<String>, beats: List<Beat>): List<String> = if (beats.any { it.what == "attend" }) emptyList() else followers

    /** The one [ABOVE] does not come again until this many others have. */
    const val APART = 4
    /** Where a player's facts keep the lesson she last came in. */
    const val CAME = "witch"
    /** Whether she may come in [lesson], having [last] come in that one (null: not in this playthrough): once a lesson at most, never two lessons running. */
    fun overhead(lesson: Int, last: Int?): Boolean = last == null || lesson !in last..last + 1

    /** The sounds' dread in [run], from the lesson's own [dread]: later playthroughs start sooner and come on stronger. */
    fun dread(run: Int, dread: Float): Float = if (dread <= 0f) 0f else (dread + 0.07f * (run.coerceIn(1, Pact.RUNS) - 1)).coerceAtMost(1f)

    /** Of the waits between things, what share is waited in [run]. */
    fun pace(run: Int): Float = 1f - 0.11f * (run.coerceIn(1, Pact.RUNS) - 1)

    /** Of the sounds the room would make, what share is heard: a new player has half of them between the first stamp and the second. */
    fun share(run: Int, stamps: Int): Float = if (run <= 1 && stamps == 1) 0.5f else 1f

    /**
     * Seconds that a figure at the edge of sight goes on standing there once it is looked at. From the third playthrough on a
     * quarter of a second for each stamp on the card; before that it is gone at a glance.
     */
    fun linger(run: Int, stamps: Int): Float = if (run >= 3) 0.25f * stamps else 0f

    /**
     * Until the fifth lesson a new player should wonder whether there was anything at all. How many may come unbidden in the
     * lesson with [stamps] stamps on the card (from 0), besides those the lesson itself brings; and how much longer the waits are.
     */
    fun few(stamps: Int): Int = if (stamps <= 1) 1 else 2
    const val EARLY = 2.5f

    /** Draws the room's sounds like cards: none comes again until every other that may be heard has been. */
    class Deck(private val random: kotlin.random.Random) {
        private val heard = LinkedHashSet<String>()
        /** One of [may], where a name that stands there twice is twice as likely. */
        fun draw(may: List<String>): String {
            val fresh = may.filter { it !in heard }
            // All of them have been heard: again from the start, but not with the one just heard.
            val from = fresh.ifEmpty { val last = heard.lastOrNull(); heard.removeAll(may.toSet()); may.filter { it != last }.ifEmpty { may } }
            return from.random(random).also { heard.remove(it); heard.add(it) }
        }
    }

    /** Which of the room's sounds are heard when only a share of them is: evenly spread, the first left out. */
    class Sparing {
        private var owed = 0f
        fun next(share: Float): Boolean { owed += share; if (owed < 1f) return false; owed -= 1f; return true }
    }

    /** How much louder the room is in [run]. */
    fun loud(run: Int): Float = 1f + 0.08f * (run.coerceIn(1, Pact.RUNS) - 1)

    /** Every sound any playthrough may make: each must be a file in assets/sfx3d. */
    val ALL: Set<String> get() = (1..Pact.RUNS).flatMap { r -> sounds(r).map { it.name } }.toSet() + CALLS.flatMap { listOf(voice(it, 0), voice(it, 1)) } + (1..3).map { "stair$it" } + listOf("tick", "wet", "wheeze", "moan", "drag", "tread1", "tread2", "sleeve1", "sleeve2", "rush1", "rush2", "rush3", "robe1", "robe2", "lion1", "lion2", "lion3", "lion_roar", "lion_roar2", "lion_roar3", "hoof1", "hoof2", "hoof3", "hoof4", "rattle", FLICKER, "pound", "bend", "riser")
}
