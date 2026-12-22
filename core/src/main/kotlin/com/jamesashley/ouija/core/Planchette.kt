package com.jamesashley.ouija.core

import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin

/**
 * The planchette. It moves only while a hand rests on it. Guided ([spell]) it leads and the hand must follow; steered
 * ([steer]) it follows the hand, less and less as [influence] falls, and goes toward [lure] for the rest.
 */
class Planchette {
    var pos = Board.HOME
        private set
    var touching = false
        private set
    /** Seconds since the hand last left (0 while touching). */
    var untouched = 0f
        private set
    /** Times the hand was lifted while an answer was unfinished. */
    var broken = 0
        private set
    /** How much of a steered move is the player's: 1 all of it, 0 none. */
    var influence = 1f
    /** Where it wants to go while steered. */
    var lure: P2? = null
    var steering = false
        private set
    /** Guided speed, metres a second. */
    var speed = 0.13f

    private val path = ArrayDeque<Stop>()
    private var dwell = 0f
    private var away = 0f
    private var restGlyph: String? = null
    private var restTime = 0f
    private var armed = true

    private class Stop(val at: P2, val glyph: String?, val hold: Float)

    val busy get() = path.isNotEmpty()

    /** It is moving with nobody's hand on it: at the very end of the game, and when a name is refused (see [Refusal]). */
    var alone = false
        private set

    /** Goes to GOODBYE by itself, slowly, and stops there. */
    fun farewell() { clear(); alone = true; path += Stop(Board.glyphs.getValue(Board.GOODBYE), Board.GOODBYE, 1.2f) }

    /** Goes home by itself, out of the way of what is laid on the board. */
    fun aside() { clear(); alone = true; path += Stop(Board.HOME, null, 0f) }

    /** Metres a second it creeps toward its [lure] when no hand is on it; with one, it drags against the hand. */
    private var creep = 0f
    private var strain = 0f

    /** Steered still, but it wants to be at [glyph]: it can be fought, and does not stop when it is let go of. */
    fun tug(glyph: String) { lure = Board.glyphs.getValue(glyph); influence = 0.62f; if (!steering) steer(); creep = CREEP; strain = 0f }

    /** Goes to [glyph], hand or no hand, and names it. */
    fun take(glyph: String) { clear(); lure = null; influence = 1f; alone = true; path += Stop(Board.glyphs.getValue(glyph), glyph, 0.9f) }

    /** Goes to each letter of [text] in turn. A doubled letter is left and touched again. */
    fun spell(text: String, hold: Float = 0.55f) {
        steering = false; alone = false
        var last: String? = null
        for (g in Board.spell(text)) {
            val p = Board.glyphs.getValue(g)
            if (g == last) path += Stop(p + P2(0f, -0.022f), null, 0f)
            path += Stop(p, g, hold)
            last = g
        }
    }

    /** Slides home without naming anything. */
    fun home() { steering = false; path += Stop(Board.HOME, null, 0f) }

    /** A figure eight, the sign of something trying to leave the board. */
    fun eight(times: Int = 2) {
        steering = false
        val n = 24
        for (i in 0..n * times) {
            val a = (2 * PI * i / n).toFloat()
            path += Stop(P2(0.14f * sin(a), 0.02f + 0.065f * sin(2 * a)), null, 0f)
        }
    }

    /** Counts down, nine to zero. */
    fun countdown() = spell("9876543210", 0.25f)

    /** Gives the planchette to the player. A glyph it already stands on is not an answer until it is left. */
    fun steer() { path.clear(); dwell = 0f; steering = true; restGlyph = Board.at(pos); restTime = 0f; armed = restGlyph == null }

    fun clear() { path.clear(); steering = false; dwell = 0f; alone = false; creep = 0f }

    /**
     * One frame. [hand]: the resting point of the hand over the board, or null; [height]: metres above the planchette.
     * Returns the glyph named this frame, or null.
     */
    fun update(dt: Float, hand: P2?, height: Float): String? {
        contact(dt, hand, height)
        if (alone) return guided(dt * SLOWLY).also { if (path.isEmpty()) alone = false }
        if (!touching) {
            val to = lure
            if (!steering || creep <= 0f || to == null) return null
            val d = to.dist(pos)
            if (d > 0.0015f) pos += (to - pos) * (min(d, creep * dt) / d)
            return rest(dt)
        }
        return if (steering) steered(dt, hand ?: pos) else guided(dt)
    }

    private fun contact(dt: Float, hand: P2?, height: Float) {
        val d = hand?.dist(pos) ?: Float.MAX_VALUE
        val on = if (touching) d < LEAVE && height in LOW..LIFT else d < REACH && height in LOW..REST
        if (on) { away = 0f; untouched = 0f; touching = true; return }
        untouched += dt
        if (!touching) return
        // Tracking drops out for a moment now and then: only a real lift counts.
        away += dt
        if (away > GRACE) { touching = false; away = 0f; if (busy) broken++ }
    }

    private fun guided(dt: Float): String? {
        val s = path.firstOrNull() ?: return null
        val d = s.at.dist(pos)
        if (d > 0.0015f) {
            // It slows into a letter, but not at every point of a drawn curve.
            val ease = if (s.hold > 0f) 0.35f + min(1f, d / 0.03f) * 0.65f else 1f
            pos += (s.at - pos) * (min(d, speed * dt * ease) / d)
            return null
        }
        dwell += dt
        if (dwell < s.hold) return null
        dwell = 0f
        path.removeFirst()
        return s.glyph
    }

    private fun steered(dt: Float, hand: P2): String? {
        val to = lure
        if (to != null && influence > 0.5f) {
            // A pull that can be beaten: it follows the hand, and the lure drags at it all the way at a steady speed.
            // (Blending the two places instead holds it near the lure however hard the hand pulls.)
            val lead = hand - pos; val back = to - pos
            // Tugged, it strains at the hand and lurches: it gives a few centimeters and is won back again.
            val pulls = creep > 0f
            if (pulls) strain += dt
            val go = lead * min(if (pulls) 2.4f else 10f, if (lead.len > 0f) PULL / lead.len else 0f)
            val drag = if (back.len > 0.004f) back * ((1f - influence) * PULL / back.len * if (pulls) 1f + 0.9f * sin(strain * 4.4f) else 1f) else P2(0f, 0f)
            pos += (go + drag) * dt
            return rest(dt)
        }
        val want = to?.let { it + (hand - it) * influence } ?: (pos + (hand - pos) * influence)
        val m = (want - pos) * min(1f, dt * 10f)
        // A lure draws it slowly enough for the hand to stay with it.
        val most = (if (lure != null) 0.12f else 0.35f) * dt
        pos += if (m.len > most) m * (most / m.len) else m
        return rest(dt)
    }

    /** The glyph chosen by resting on it, if any. */
    private fun rest(dt: Float): String? {
        pos = P2(pos.x.coerceIn(-Board.W / 2, Board.W / 2), pos.y.coerceIn(-Board.H / 2, Board.H / 2))
        val g = Board.at(pos)
        if (g != restGlyph) { restGlyph = g; restTime = 0f; armed = true; return null }
        if (g == null || !armed) return null
        restTime += dt
        if (restTime < PICK_S) return null
        armed = false
        return g
    }

    companion object {
        /** Reach to take hold, and the larger one that lets go. */
        const val REACH = 0.055f
        const val LEAVE = 0.085f
        const val LOW = -0.04f
        const val REST = 0.045f
        const val LIFT = 0.075f
        const val GRACE = 0.22f
        /** Rest this long on a glyph to choose it. */
        const val PICK_S = 0.9f
        /** The most a hand can move it against a lure, metres a second. */
        const val PULL = 0.12f
        /** Alone it goes at this share of its usual speed. */
        private const val SLOWLY = 0.55f
        private const val CREEP = 0.035f
    }
}
