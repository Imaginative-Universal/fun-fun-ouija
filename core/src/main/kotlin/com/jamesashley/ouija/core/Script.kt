package com.jamesashley.ouija.core

/**
 * One step of a lesson. [kind] is what happens and its value is [what]; the app plays it and calls [Runner.done].
 *
 *  say      a voiced line: {"say": "l1_hello", "text": "...", "face": "happy"}; who (default koko)
 *  spell    the planchette answers: {"spell": "HELLO"}
 *  steer    the player moves it: {"steer": "name"}; the result is kept as that fact. With "answers": "YES|NO" the first
 *           of those it rests on is the result; "lure" and "influence" make it pull toward one of them
 *           With "letters": N it ends by itself after N letters.
 *  rite     a thing the player does with their hands: {"rite": "trace"}
 *  do       the stage changes: {"do": "breach", "where": "wall"}
 *  wait     seconds: {"wait": 2}
 *  label / goto   branching. Any beat may carry "if": "fact", "!fact" or "fact=value".
 */
class Beat(val kind: String, private val args: Map<String, Any?>) {
    val what get() = args[kind] as? String ?: ""
    fun text(key: String, default: String = "") = args[key] as? String ?: default
    fun num(key: String, default: Float = 0f) = (args[key] as? Double)?.toFloat() ?: default
    fun flag(key: String) = args[key] == true
    fun has(key: String) = key in args
    override fun toString() = args.toString()
}

class Lesson(
    val id: String, val title: String, val stage: Int, val music: String,
    val dread: Float, val rule: SightRule, val beats: List<Beat>,
) {
    /** The voiced lines; a line's id is its "say" value. */
    val lines get() = beats.filter { it.kind == "say" }

    private fun check() {
        val labels = beats.filter { it.kind == "label" }.map { it.what }
        require(labels.size == labels.toSet().size) { "$id: a label twice" }
        val ids = lines.map { it.what }
        require(ids.size == ids.toSet().size) { "$id: line ids twice: ${ids.groupBy { it }.filter { it.value.size > 1 }.keys}" }
        for (b in beats) when (b.kind) {
            "say" -> require(ID.matches(b.what) && b.text("text").isNotBlank()) { "$id: bad line $b" }
            "goto" -> require(b.what in labels) { "$id: no label for $b" }
            "spell" -> require('{' in b.what || Board.spell(b.what).isNotEmpty()) { "$id: nothing to spell in $b" }
            "steer" -> {
                require(b.what.isNotEmpty()) { "$id: empty $b" }
                for (g in b.text("answers").split('|') + b.text("lure")) require(g.isEmpty() || g in Board.glyphs) { "$id: $g is not on the board: $b" }
            }
            "wait" -> require(b.num("wait") > 0f) { "$id: bad wait $b" }
            else -> require(b.what.isNotEmpty()) { "$id: empty $b" }
        }
    }

    companion object {
        val KINDS = setOf("say", "spell", "steer", "rite", "do", "wait", "label", "goto")
        private val ID = Regex("[a-z0-9_]+")

        fun parse(json: String): Lesson {
            val m = Json.parse(json) as? Map<*, *> ?: throw IllegalArgumentException("a lesson is an object")
            fun need(k: String) = m[k] ?: throw IllegalArgumentException("lesson has no $k")
            val beats = (need("beats") as List<*>).mapIndexed { n, b ->
                @Suppress("UNCHECKED_CAST") val args = b as Map<String, Any?>
                val kind = args.keys.singleOrNull { it in KINDS } ?: throw IllegalArgumentException("beat $n needs one kind: $b")
                Beat(kind, args)
            }
            return Lesson(
                need("id") as String, need("title") as String, (need("stage") as Double).toInt(), need("music") as String,
                (need("dread") as Double).toFloat(), SightRule.valueOf((need("rule") as String).uppercase()), beats,
            ).also { it.check() }
        }
    }
}

/** Walks a lesson. [facts] is what is known of the player: name, answers, what they did. */
class Runner(val lesson: Lesson, val facts: MutableMap<String, String>, start: Int = 0) {
    var index = start.coerceIn(0, lesson.beats.size)
        private set

    val finished: Boolean get() { settle(); return index >= lesson.beats.size }
    val current: Beat? get() { settle(); return lesson.beats.getOrNull(index) }

    fun done() { if (!finished) index++ }

    private fun settle() {
        var hops = 0
        while (index < lesson.beats.size) {
            val b = lesson.beats[index]
            if (b.kind == "label" || !holds(b.text("if"))) { index++; continue }
            if (b.kind != "goto") return
            check(++hops < 100) { "${lesson.id}: goto never ends" }
            index = lesson.beats.indexOfFirst { it.kind == "label" && it.what == b.what }
        }
    }

    /**
     * The line that told the player what to do now, for her to say again when nothing happens: the one the current beat names
     * ("again", "" for none), or else the last one before it. Its id; null where there is none.
     */
    fun asked(): String? {
        val b = lesson.beats.getOrNull(index) ?: return null
        if (b.has("again")) return b.text("again").ifEmpty { null }
        return lesson.beats.take(index).lastOrNull { it.kind == "say" && holds(it.text("if")) }?.what
    }

    private fun holds(c: String) = holds(c, facts)

    /** Fills {name} and the like from [facts]. */
    fun fill(s: String) = FACT.replace(s) { facts[it.groupValues[1]] ?: "" }

    companion object {
        /**
         * Taken up at beat [at] of [lesson]: whether the "do" [on] or [off] came last before it (of those whose "if" holds
         * of [facts]): true for [on], false for [off], null if neither did. So a lesson taken up part way is set out as it was.
         */
        fun last(lesson: Lesson, at: Int, facts: Map<String, String>, on: String, off: String): Boolean? =
            lesson.beats.take(at.coerceIn(0, lesson.beats.size)).lastOrNull { it.kind == "do" && (it.what == on || it.what == off) && holds(it.text("if"), facts) }
                ?.let { it.what == on }

        private val FACT = Regex("\\{(\\w+)\\}")
        /** Whether the condition [c] ("fact", "!fact" or "fact=value"; empty: always) is true of [facts]. */
        fun holds(c: String, facts: Map<String, String>): Boolean {
            if (c.isEmpty()) return true
            if (c.startsWith("!")) return !holds(c.drop(1), facts)
            val v = facts[c.substringBefore('=')]
            return if ('=' in c) v == c.substringAfter('=') else !v.isNullOrEmpty()
        }
    }
}
