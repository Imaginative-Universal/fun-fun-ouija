package com.jamesashley.ouija.acts

import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3

/**
 * One of the experiences that only some playthroughs have. The game asks every act about each beat before it does the
 * beat itself; an act answers for the beats it knows and leaves the rest alone.
 */
abstract class Act {
    /** Makes the many small parts, a few a frame: on the headset each shape costs about 11 ms. Done before it is first asked anything. */
    open suspend fun make() {}
    /** A lesson starts: put away what the last one left, and fetch what this one needs. */
    open fun began(l: Lesson) {}
    /** A "do" beat. True if this act did it. */
    open fun perform(b: Beat): Boolean = false
    /**
     * A lesson is taken up part way, and [b], a "do" or a "rite" gone by, had left something standing: put it there again as it
     * was, without the show. True if this act did it.
     */
    open fun redo(b: Beat): Boolean = b.kind == "do" && perform(b)
    /** What this lesson needs is still being fetched, and will be put in its place when it has come. */
    open val fetching: Boolean get() = false
    /** A "rite" beat, asked each frame: true when it is done, false while it is not, null if it is not this act's. */
    open fun rite(b: Beat, dt: Float): Boolean? = null
    /** A "do" beat this act took is still going on (or what it needs is still being fetched). */
    open fun busy(b: Beat): Boolean = false
    /** Does a rite for a run with no player. True if it is this act's. */
    open fun auto(b: Beat, dt: Float): Boolean = false
    /** The hands are at it: she does not hurry them. */
    open val atWork: Boolean get() = false
    /** Where what she owes is drawn to, if this act's demon is here to take it. */
    open val mouth: Vector3? get() = null
    /** Metres to the nearest walls, if this act has put its own round the player. */
    open val within: Float? get() = null
    /** What this act has put round the player hides the real room, and the real table with it: one of ours stands in its place. */
    open val hides: Boolean get() = within != null
    /** Something of this act's stands so near that her words, at [p], would be cut by it: what share of the way from the eye to [p] they may be at. */
    open fun clear(p: Vector3): Float = 1f
    /** Something of this act's stands on the table where her words would be: they go above it. */
    open val tall: Boolean get() = false
    /** Lesson [lesson] (0 first) of playthrough [run] is not far off: fetch what it will need, and return when it is here. */
    open suspend fun ahead(run: Int, lesson: Int) {}
    /** Something of this act's lies where Menu and Quit are: they move aside. */
    open val crowded: Boolean get() = false
    /** Something of this act's stands along the table's sides, where the list and the stamp card hang: they hang further out. */
    open val lined: Boolean get() = false
    open fun update(dt: Float) {}
    /** What plays in place of the lesson's own music; "": nothing does. */
    open val tune: String? get() = null
    /** Something is to be heard over the music, as speech is. */
    open val over: Boolean get() = false
    open fun pinch(e: Entity): Boolean = false
    /** The player is on the other side of a mirror: what is written there is back to front. */
    open val reversed: Boolean get() = false
    open fun clear() {}
}
