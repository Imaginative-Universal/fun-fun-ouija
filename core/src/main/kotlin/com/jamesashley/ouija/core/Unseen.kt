package com.jamesashley.ouija.core

import kotlin.random.Random

/** Which rule the things at the edge of vision live by. */
enum class SightRule {
    /** Gone as soon as you look. */
    SHY,
    /** Gone as soon as you look, too; but the next is not long in coming, on the other side and nearer ([Closing]). */
    SEEN,
    /** As [SEEN], in the last lessons. For one that is meant to be looked at, it stands still while it is, and nearer each time it was not. */
    STALK,
}

object Periphery {
    /** Degrees from the line of sight within which a thing is being looked at, and beyond which it is safe. */
    const val LOOKED = 28f
    const val SAFE = 50f
    /** Past this the headset shows nothing: a thing may appear, vanish or move without being seen to. */
    const val BLIND = 62f

    /**
     * What hides from the eyes is gone by here. Wider than [LOOKED]: the gaze is the head's, and the eyes run ahead of it.
     * Testers of the first playthrough lost their fear of the shadows once they had got a proper look at one.
     */
    const val GLANCE = 36f

    /** How visible a shy thing is at [deg] from the gaze: 0 when nearly looked at, 1 out at the edge. */
    fun shyOpacity(deg: Float): Float = ((deg - GLANCE) / (SAFE - GLANCE)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
}

/**
 * One apparition's life. The app gives it its angle from the gaze each frame and draws [opacity] and [distance]. [stay]: seconds
 * a shy one goes on standing there once it is looked at ([Haunt.linger]).
 */
class Apparition(val kind: String, private val rule: SightRule, var distance: Float = 3f, private val life: Float = 14f, private val stay: Float = 0f) {
    var opacity = 0f
        private set
    /** Looked at directly at least once. */
    var caught = false
        private set
    var age = 0f
        private set
    /** Steps taken toward the player. */
    var steps = 0
        private set
    private var wasSeen = false
    private val linger = Linger(stay = stay)
    /** How near it may come by itself. */
    var nearest = NEAREST

    val gone get() = opacity <= 0.01f && when (rule) {
        SightRule.SHY -> caught || age > life
        SightRule.SEEN -> age > life
        SightRule.STALK -> false
    }

    /** One frame: [deg] from the line of sight, and whether the head is turning by [slow] stealth ([Stealth]): then a shy one has not noticed yet. */
    fun update(dt: Float, deg: Float, slow: Boolean = false) {
        age += dt
        val seen = deg < Periphery.BLIND
        if (rule == SightRule.SHY) { if (linger.goes(dt, deg < Periphery.GLANCE, slow)) caught = true } else if (deg < Periphery.LOOKED) caught = true
        val want = when (rule) {
            SightRule.SHY -> if (caught || age > life) 0f else if ((slow || stay > 0f) && opacity > 0.05f) maxOf(opacity, Periphery.shyOpacity(deg)) else Periphery.shyOpacity(deg)
            SightRule.SEEN -> if (age > life) 0f else 1f
            SightRule.STALK -> 1f
        }
        val rate = if (want < opacity) 6f else 0.8f
        opacity += (want - opacity).coerceIn(-rate * dt, rate * dt)
        if (rule == SightRule.STALK && wasSeen && !seen && distance > nearest) {
            // Each time the player looks away it has come closer; never within arm's length.
            distance = (distance * 0.72f).coerceAtLeast(nearest)
            steps++
        }
        wasSeen = seen
    }

    companion object { const val NEAREST = 0.9f }
}

/**
 * How the things at the edge of sight close in on a player who keeps looking for them: each one looked at is gone, and the
 * next stands on the other side, nearer, and comes sooner. Nothing is ever got a good look at; it is only always closer.
 */
class Closing {
    var looks = 0
        private set
    /** The side the next one comes on, -1 or 1; 0: either. */
    var side = 0f
        private set
    /** One on [side] (-1 or 1) was looked at. */
    fun looked(side: Float) { looks++; this.side = -side }
    fun clear() { looks = 0; side = 0f }
    /** Metres off the next one stands, that would have stood at [far]. */
    fun metres(far: Float): Float { var d = far; repeat(looks) { d *= 0.8f }; return maxOf(d, minOf(far, NEAR)) }
    companion object { const val NEAR = 1.1f }
}

/** The last bill: each time she takes something she hauls herself nearer, and she does not need you to look away. */
object Approach {
    const val TIMES = 5
    private val metres = floatArrayOf(1.90f, 1.70f, 1.52f, 1.37f, 1.25f, 1.15f)
    /** How far off she stands when she has taken [times] things; [gentle] keeps her further back. */
    fun metres(times: Int, gentle: Boolean): Float = metres[times.coerceIn(0, TIMES)].let { if (gentle) 1.45f + (it - 1.15f) * 0.6f else it }
    /** How far to the side, radians: she swings clear of the board as she comes. */
    fun aside(times: Int): Float = 0.35f + 0.25f * times.coerceIn(0, TIMES) / TIMES
}

/** Decides when the next apparition comes. [dread] 0..1 shortens the gaps; [gentle] (the comfort setting) lengthens them. */
class UnseenDirector(private val random: Random, var dread: Float = 0f, var gentle: Boolean = false) {
    private var wait = 12f
    var enabled = true
    /** How many more may come, or null for no end of them; and how many times longer it waits between them. */
    var left: Int? = null
    var slow = 1f

    /** The next one is no more than [seconds] off. */
    fun hurry(seconds: Float) { wait = minOf(wait, seconds * (if (gentle) 1.8f else 1f)) }

    /** True when one should appear now. [alive] is how many there are. */
    fun due(dt: Float, alive: Int): Boolean {
        if (!enabled || left == 0) return false
        val most = if (dread > 0.6f) 3 else if (dread > 0.25f) 2 else 1
        if (alive >= most) return false
        wait -= dt
        if (wait > 0f) return false
        val mean = 26f - 18f * dread.coerceIn(0f, 1f)
        wait = mean * (0.6f + random.nextFloat() * 0.8f) * (if (gentle) 1.8f else 1f) * slow
        left = left?.minus(1)
        return true
    }

    /** A heading in degrees from the gaze, out where it is not seen to arrive. */
    fun side(): Float = (Periphery.BLIND + 4f + random.nextFloat() * 22f) * (if (random.nextBoolean()) 1f else -1f)
}
