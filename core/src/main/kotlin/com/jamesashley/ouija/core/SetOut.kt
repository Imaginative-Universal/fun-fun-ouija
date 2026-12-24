package com.jamesashley.ouija.core

/**
 * What a lesson has put before the player by a given beat. A lesson taken up part way has to put it all out again, or the
 * next thing asked of the hands cannot be done: there is no deck to touch, no wick to light. Passing things (a knock, a
 * shadow, a sound) are not among it, nor what the pact remembers by itself (stamps, debts).
 */
object SetOut {
    /** The "do" and "rite" beats that leave something behind. */
    private val LASTING = setOf(
        "deck_in", "spread", "draw", "turn", "sight", "candle", "light", "coin", "pull", "mirror", "mark", "breach", "flick",
        "trapdoor", "punch", "book", "open", "leaf", "points", "wake", "trace", "call", "small_turn", "climb", "ceiling", "circle", "triangle", "collect",
        "hatch", "rise", "trunk", "unlid", "statue", "grow", "gutter", "wake_him", "sky",
        "seance", "kindle", "souls", "souls_near", "lift",
        "glass_in", "glass", "glass_crack", "glass_burst", "tall_glass", "through", "look_away", "her_near", "her_wake",
        "leaves", "lay", "door_open", "plain", "wheel", "wake_buer",
        "chart_in", "star", "house", "wrong_star", "star_near",
        "arms", "practice", "openings", "attend", "foe", "fight", "give_back", "koko_burn",
        "box_in", "reflect", "doll_in", "doll_face", "pin", "doll_turn",
    )
    /** What each of these does away with, of all that came before it. */
    private val ENDS = mapOf(
        "cards_out" to setOf("deck_in", "spread", "draw", "turn"), "spread" to setOf("spread", "draw", "turn"),
        "mirror_out" to setOf("mirror"), "spells_out" to setOf("candle", "light", "coin", "pull"), "clap" to setOf("coin"),
        "breach_close" to setOf("breach", "flick"), "ceiling_close" to setOf("ceiling"), "climb" to setOf("breach", "flick"),
        "snuff" to setOf("points", "wake"), "punch" to setOf("trapdoor", "punch"), "book_away" to setOf("book", "open", "leaf"),
        "strike" to setOf("circle", "triangle", "collect"),
        "rise" to setOf("hatch", "rise"), "grow" to setOf("grow"), "gutter" to setOf("grow", "gutter"),
        "sky" to setOf("sky"), "seance" to setOf("kindle"), "puff_out" to setOf("kindle"), "settle" to setOf("lift"), "souls_up" to setOf("souls", "souls_near"),
        "seance_out" to setOf("seance", "kindle", "souls", "souls_near", "lift"),
        "through" to setOf("through"), "plain" to setOf("plain"), "wheel" to setOf("wheel"),
        "chart_out" to setOf("chart_in", "star", "house", "wrong_star", "star_near"),
        "arms_out" to setOf("arms"), "practice_out" to setOf("practice"), "foe_out" to setOf("foe", "fight"),
        "doll_out" to setOf("doll_in", "doll_face", "pin", "doll_turn"), "box_out" to setOf("box_in", "reflect"),
        "openings" to setOf("openings"), "openings_close" to setOf("openings", "attend"), "flee" to setOf("attend"), "koko_burn" to setOf("foe", "fight", "give_back"),
        // All of it undone: only the toy is left.
        "forget" to LASTING,
    )

    /** The beats of [lesson] before [at], in their order, whose work still stands there, of those whose "if" holds of [facts]. */
    fun before(lesson: Lesson, at: Int, facts: Map<String, String>): List<Beat> {
        val out = ArrayList<Beat>()
        for (b in lesson.beats.take(at.coerceIn(0, lesson.beats.size))) {
            if (b.kind != "do" && b.kind != "rite" || !Runner.holds(b.text("if"), facts)) continue
            ENDS[b.what]?.let { gone -> out.removeAll { it.what in gone } }
            if (b.what in LASTING) out += b
        }
        return out
    }
}
