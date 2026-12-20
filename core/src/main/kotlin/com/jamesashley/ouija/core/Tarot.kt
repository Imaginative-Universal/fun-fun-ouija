package com.jamesashley.ouija.core

/** The twenty-two trumps and the one that belongs to no deck. */
enum class Card(val title: String) {
    FOOL("The Fool"), MAGICIAN("The Magician"), PRIESTESS("The High Priestess"), EMPRESS("The Empress"),
    EMPEROR("The Emperor"), HIEROPHANT("The Hierophant"), LOVERS("The Lovers"), CHARIOT("The Chariot"),
    STRENGTH("Strength"), HERMIT("The Hermit"), WHEEL("Wheel of Fortune"), JUSTICE("Justice"),
    HANGED("The Hanged Man"), DEATH("Death"), TEMPERANCE("Temperance"), DEVIL("The Devil"), TOWER("The Tower"),
    STAR("The Star"), MOON("The Moon"), SUN("The Sun"), JUDGEMENT("Judgement"), WORLD("The World"),
    GUEST("The Guest");

    val art get() = "tarot/${ordinal.toString().padStart(2, '0')}.jpg"
}

/** A deck that deals what it has decided to, whichever card the player touches. */
class Deck(fixed: List<Card>) {
    private val left = ArrayDeque(fixed)
    val dealt = ArrayList<Card>()
    fun draw(): Card? = left.removeFirstOrNull()?.also { dealt += it }

    companion object {
        /** What was, is and will be. The first is the one that turns into something else; [past] says which it is. */
        fun three(past: String?) = listOf(when (past) { "b" -> Card.LOVERS; "c" -> Card.STAR; else -> Card.SUN }, Card.FOOL, Card.PRIESTESS)
        /** You, what crosses you, beneath, behind, above, before. */
        val CROSS = listOf(Card.FOOL, Card.PRIESTESS, Card.MOON, Card.DEVIL, Card.TOWER, Card.DEATH)

        /** What a face-up card has become while nobody was looking at it. */
        fun turned(c: Card) = when (c) {
            Card.SUN -> Card.MOON
            Card.LOVERS -> Card.DEVIL
            Card.STAR -> Card.TOWER
            else -> c
        }
    }
}
