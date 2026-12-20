package com.jamesashley.ouija.core

/**
 * Koko's book: everyone who has played on this headset, each with a [Pact] of their own, so that each is at a playthrough
 * of their own. A player is written in it once they have a name, and leaves it only by being struck out, which is what
 * the fifth playthrough is for.
 */
class Book {
    private val pages = LinkedHashMap<String, Pact>()

    /** Who is in it, the last to play first. */
    val names: List<String> get() = pages.entries.sortedByDescending { it.value.lastSeen }.map { it.key }
    val latest: Pact? get() = names.firstOrNull()?.let { pages[it] }

    operator fun get(name: String): Pact? = pages[name]

    /** Somebody new, not yet named. If a player before them promised somebody, it is taken to be them. */
    fun fresh(): Pact {
        val p = Pact()
        pages.values.filter { !it.facts["promise"].isNullOrEmpty() }.maxByOrNull { it.lastSeen }
            ?.let { p.facts["sender"] = it.name; p.facts["promised"] = it.facts.getValue("promise") }
        Deal.fill(p.facts)
        return p
    }

    /** Writes [p] in as [wanted], with a number after it if somebody else is here under that name. */
    fun enter(p: Pact, wanted: String): String {
        pages.entries.removeAll { it.value === p }
        var name = wanted; var n = 2
        while (name in pages) name = "$wanted ${n++}"
        p.name = name
        pages[name] = p
        p.meet()
        return name
    }

    fun strike(name: String) { pages.remove(name) }

    /**
     * [p] has begun to play: it is kept, so that it can be gone back to, even before it has a name. Somebody with no name
     * yet is kept under [NAMELESS], and only one: a new game in their place puts them out.
     */
    fun keep(p: Pact) {
        if (pages.values.any { it === p }) return
        pages[NAMELESS] = p
    }

    /** Whoever had reached an end when the app was last closed has forgotten it by now, or is free. */
    fun settle() {
        for (p in pages.values.toList()) when (p.ended) {
            "" -> {}
            Pact.FREE -> strike(p.name)
            else -> p.again()
        }
    }

    fun write(): String = Json.write(pages.mapValues { it.value.facts })

    companion object {
        /** The page of somebody who began and has not yet said who they are. */
        const val NAMELESS = ""

        fun read(text: String): Book {
            val b = Book()
            if (text.isBlank()) return b
            for ((name, facts) in Json.parse(text) as Map<*, *>) {
                val f = LinkedHashMap<String, String>()
                for ((k, v) in facts as Map<*, *>) f[k as String] = v as String
                Deal.fill(f)
                b.pages[name as String] = Pact(f)
            }
            return b
        }

        /** The save of the version with one player and one playthrough. Null if it knew nobody by name. */
        fun migrate(old: Map<String, String>): Book? {
            val f = LinkedHashMap(old)
            val name = old["name"].orEmpty().ifEmpty { old["keeper"].orEmpty() }
            if (name.isEmpty()) return null
            // However often it was played, it was the same playthrough each time.
            val plays = (old["plays"]?.toIntOrNull() ?: 0).coerceAtMost(1)
            for (k in listOf("plays", "ending", "keeper", "same", "letter", "choice")) f.remove(k)
            if (plays > 0) { f["plays"] = "1"; f["known"] = "1" }
            if (old["name"].isNullOrEmpty()) { f["lesson"] = "0"; f["beat"] = "0" }
            Deal.fill(f)
            return Book().also { it.enter(Pact(f), name); it.settle() }
        }
    }
}
