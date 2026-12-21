package com.jamesashley.ouija.unseen

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.core.Apparition
import com.jamesashley.ouija.core.Closing
import com.jamesashley.ouija.core.Drift
import com.jamesashley.ouija.core.Haunt
import com.jamesashley.ouija.core.Pact
import com.jamesashley.ouija.core.SightRule
import com.jamesashley.ouija.core.UnseenDirector
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.pico.spatial.core.math.Vector3
import com.jamesashley.ouija.kit.scene.move
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * The things at the edge of vision: filmed figures ([Ghosts]) standing in the room, and a [Shade] that crawls on its walls,
 * shown by core's rules. [guide]: a
 * point of the root's frame they must not be seen behind (Koko is paper: whatever stood behind her showed through), or null.
 */
class Unseen(private val ctx: SceneContext, private val ghosts: Ghosts, private val around: Around, private val guide: () -> Vector3?) {
    private class Figure(val film: Ghosts.Film) { var life: Apparition? = null; var heading = 0f; var from = 0f; var said = 0; var speaks = 0f; var at = Vector3(0f, 1f, 0f); var close = false }

    private val rnd = Random(System.nanoTime())
    val director = UnseenDirector(rnd)
    var rule = SightRule.SHY
        set(v) { field = v; closing.clear() }
    private val closing = Closing()
    var gentle = false
        set(v) { field = v; skitter.gentle = v; reach.gentle = v }
    /** The playthrough: after the first, what comes unbidden is that playthrough's own ([Haunt.creatures]). */
    var run = 1
    /** Set by runs with no player: stands in for the line of sight. */
    var gaze: Vector3? = null
    /** Called as one comes or draws nearer, with its place, for its sound. */
    var stirs: (Vector3) -> Unit = {}

    // Made at the start: the first shader of a kind holds up the frames.
    private val figures = (0 until 3).mapNotNull { ghosts.film(1.85f, -30f - it)?.let { f -> f.stand(); Figure(f) } }
    init { for (f in figures) f.film.flickers = { other -> around.follow(Haunt.FLICKER, (if (other) 0.9f else 0.35f) * if (gentle) 0.4f else 1f) { f.at }; if (other) f.speaks = 0.7f } }
    private val look get() = gaze ?: ctx.look
    /** No wall is further than this: the basement's stones stand nearer than the room's walls. */
    var within = 4f
    private val shade = Shade(ctx, { h -> room(h, within) }, { h -> open(h, 1f) }) { look }
    /** In the basement: figures come nearer, sliding out to the edge of sight, each with its own sound ([Drift]). */
    var drifting = false
    /** Koko is speaking: nothing new is heard over her. */
    var hushed = false
    /** Something else is to be watched just now ([com.jamesashley.ouija.room.Door]): nothing comes by itself to stand in front of it. */
    var upstaged = false
    /** For stills on the emulator only (the "still" flag): what runs from being seen stays put, so it can be shot. */
    var blind = false
    private val skitter = Skitter(ctx, around) { p -> if (blind) 180f else angle(p) }
    private val reach = Reach(ctx, around) { p -> if (blind) 180f else angle(p) }
    private var since = 0
    /** What came through in this player's earlier playthroughs: only these of the demons are ever met out here. */
    var followers: List<String> = emptyList()
    private val common get() = ghosts.names.filter { it != "steps" && it !in Pact.DEMONS && (indoors || it !in Haunt.HERS) }
    /** She with the wet hair is in the house ([Haunt.indoors]): till then another comes when she is called. */
    var indoors = true

    /** Which side of the line of sight: with a stand-in for the eyes, the side the head is turned to, so that it is seen. */
    private fun side(): Float {
        val s = director.side().let { if (closing.side != 0f) abs(it) * closing.side else it } * PI.toFloat() / 180f
        val g = gaze ?: return s
        val over = g.x * ctx.look.z - g.z * ctx.look.x
        return if (over > 0f) -abs(s) else abs(s)
    }

    /** Brings [name], or any that is ready, out where it is not seen to arrive, or [aside] radians from the line of sight. */
    fun bring(name: String? = null, aside: Float? = null) {
        if (upstaged && name == null && aside == null) return
        // Later playthroughs: their own things, or a demon that followed the player here.
        val pick = name ?: if (run > 1) (Haunt.creatures(run) + followers.filter { ghosts.has(it) }).randomOrNull(rnd) else null
        if (pick == Haunt.SKITTER || pick == Haunt.REACH) {
            val by = pick == Haunt.SKITTER
            if (if (by) skitter.busy else reach.busy) return
            // Beside the chair or behind it, at the feet: under where the player is looking.
            val h = atan2(-look.x, -look.z) + (aside ?: ((1.5f + rnd.nextFloat() * 1.1f) * if (rnd.nextBoolean()) 1f else -1f))
            if (by) skitter.bring(h) else reach.bring(h)
            return
        }
        if (name == null && pick != null) { bring(pick, aside); return }
        // Soot is what it is called while it is still small.
        val black = name == "soot" || name == "shade" || name == null && aside == null && (since >= 2 || rnd.nextFloat() < 0.35f)
        if (black && !shade.busy) {
            since = 0
            val s = aside ?: side()
            shade.gentle = gentle
            shade.bring(open(atan2(-look.x, -look.z) + s, if (s < 0f) -1f else 1f), closing.looks, if (name == "soot") 0.55f else 0.85f + 0.35f * rnd.nextFloat())
            Log.i(Kit.TAG, "unseen: shade %.0f deg aside".format(s * 180f / PI.toFloat()))
            stirs(shade.middle)
            return
        }
        since++
        val f = figures.firstOrNull { it.life == null } ?: return
        val about = figures.mapNotNull { if (it.life != null) it.film.name else null }
        val n = name?.takeIf { ghosts.has(it) && (indoors || it !in Haunt.HERS) } ?: followers.filter { ghosts.has(it) && it !in about }.randomOrNull(rnd)?.takeIf { rnd.nextFloat() < 0.3f }
            ?: common.filter { it !in about }.randomOrNull(rnd) ?: return
        val drifts = drifting && aside == null
        val side = aside ?: side().let { if (drifts) (if (it < 0f) -1f else 1f) * Drift.FIRST * PI.toFloat() / 180f else it }
        f.heading = open(atan2(-look.x, -look.z) + side, if (side < 0f) -1f else 1f)
        // One that is brought out in plain view is there for a breath, no longer; the others are never looked at at all.
        val shown = aside != null && abs(aside) < 0.6f
        f.life = Apparition(n, if (shown) SightRule.SEEN else SightRule.SHY, closing.metres(room(f.heading, 2.2f + rnd.nextFloat() * 1.2f)), if (shown) SHOWN else 14f)
        f.from = if (drifts) f.life!!.distance else 0f; f.said = rnd.nextInt(2); f.speaks = 0.8f; f.close = false
        f.film.near = false; f.film.wear(n)
        f.film.soft = gentle
        // Out of the corner of the eye it only moves; as the lessons go on the picture itself begins to break.
        f.film.broken = rule != SightRule.SHY && n !in Pact.DEMONS
        f.film.others = if (rule == SightRule.SHY) emptyList() else common.filter { it != "crawl" && n != "crawl" }
        val p = place(f); f.at = Vector3(p.x, ctx.floor + 1.5f, p.z)
        Log.i(Kit.TAG, "unseen: $n %.0f deg aside, %.1f m".format(side * 180f / PI.toFloat(), f.life!!.distance))
        if (!drifts) stirs(p)
    }

    /** [heading], or the nearest one past Koko on the side [way] if it would put a figure behind her. */
    private fun open(heading: Float, way: Float): Float {
        val k = guide() ?: return heading
        val to = atan2(-(k.x - ctx.eye.x), -(k.z - ctx.eye.z))
        var d = heading - to
        while (d > PI) d -= 2 * PI.toFloat()
        while (d < -PI) d += 2 * PI.toFloat()
        return if (abs(d) >= BERTH) heading else to + BERTH * (if (abs(d) < 0.03f) way else if (d < 0f) -1f else 1f)
    }

    private fun place(f: Figure): Vector3 { val d = f.life!!.distance; return Vector3(ctx.eye.x - sin(f.heading) * d, ctx.floor, ctx.eye.z - cos(f.heading) * d) }

    /** [want] metres along [heading], or just short of the first real wall that way. */
    private fun room(heading: Float, want: Float): Float {
        val dx = -sin(heading); val dz = -cos(heading)
        var d = want
        for (w in ctx.walls.spans(ctx.root)) {
            val along = dx * w.normal.x + dz * w.normal.z
            if (abs(along) < 0.05f) continue
            val t = ((w.base.x - ctx.eye.x) * w.normal.x + (w.base.z - ctx.eye.z) * w.normal.z) / along
            if (t <= 0.3f) continue
            val u = (ctx.eye.x + dx * t - w.base.x) * w.along.x + (ctx.eye.z + dz * t - w.base.z) * w.along.z
            if (abs(u) < w.width / 2) d = minOf(d, t - 0.15f)
        }
        return d.coerceAtLeast(0.9f)
    }

    fun update(dt: Float) {
        if (director.due(dt, figures.count { it.life != null } + (if (shade.busy) 1 else 0) + (if (skitter.busy) 1 else 0) + (if (reach.busy) 1 else 0))) bring()
        skitter.update(dt); reach.update(dt)
        if (shade.update(dt, angle(shade.middle))) looked(shade.middle)
        for (f in figures) {
            val a = f.life ?: continue
            // The table moves and so does the player: it keeps clear of her all the while.
            if (f.from > 0f) drift(f, a, dt)
            f.heading = open(f.heading, 1f)
            val p = place(f); f.at = Vector3(p.x, ctx.floor + if (f.film.name == "crawl") 0.25f else 1.5f, p.z)
            a.update(dt, angle(Vector3(p.x, ctx.floor + if (f.film.name == "crawl") 0.5f else 1.3f, p.z)))
            if (a.gone) {
                Log.i(Kit.TAG, "unseen: ${a.kind} gone after %.1f s%s".format(a.age, if (a.caught) ", looked at" else ""))
                f.life = null; f.film.hide(); f.film.update(0f); if (a.caught) looked(p); continue
            }
            f.film.entity.move(p, ctx.facing(p))
            f.film.opacity = a.opacity
            f.film.update(dt)
        }
    }

    /** Nearer, further round to the side, and heard: louder as it comes. */
    private fun drift(f: Figure, a: Apparition, dt: Float) {
        a.distance = Drift.metres(a.distance, dt, gentle).coerceAtMost(room(f.heading, within))
        var d = (f.heading - ctx.yaw) * 180f / PI.toFloat()
        while (d > 180f) d -= 360f; while (d < -180f) d += 360f
        f.heading = ctx.yaw + Drift.turn(d, Drift.aside(a.distance, f.from, gentle), dt) * PI.toFloat() / 180f
        f.film.near = a.distance < CLOSE
        f.speaks -= dt
        if (f.speaks > 0f || hushed || a.opacity < 0.05f) return
        val k = ((f.from - a.distance) / (f.from - Drift.nearest(gentle)).coerceAtLeast(0.1f)).coerceIn(0f, 1f)
        val s = Haunt.voice(f.film.name, f.said++)
        around.follow(s, (0.55f + 0.45f * k) * if (gentle) 0.5f else 1f) { f.at }
        // The nearer, the less time between.
        f.speaks = 5.5f - 2.2f * k
        Log.i(Kit.TAG, "unseen: ${f.film.name} $s at %.1f m, %.0f deg".format(a.distance, kotlin.math.abs(d)))
    }

    /** Something at [p] was looked at, and is gone. Once they are bold, what is heard next is on the other side. */
    private fun looked(p: Vector3) {
        if (rule == SightRule.SHY) return
        val side = if ((p.x - ctx.eye.x) * ctx.look.z - (p.z - ctx.eye.z) * ctx.look.x > 0f) 1f else -1f
        closing.looked(side)
        director.hurry(2.5f + 2f * rnd.nextFloat())
        // As far round as it was, the other way, and behind the shoulder.
        val h = atan2(-ctx.look.x, -ctx.look.z) - side * 2.4f
        stirs(Vector3(ctx.eye.x - sin(h) * 1.0f, ctx.eye.y - 0.1f, ctx.eye.z - cos(h) * 1.0f))
    }

    /** Degrees between the line of sight and the nearest part of a thing at [p]: level sight of its middle height counts. */
    fun angle(p: Vector3): Float {
        val x = p.x - ctx.eye.x; val y = p.y - ctx.eye.y; val z = p.z - ctx.eye.z
        val l = sqrt(x * x + y * y + z * z).coerceAtLeast(0.01f)
        val g = look
        return acos(((x * g.x + y * g.y + z * g.z) / l).coerceIn(-1f, 1f)) * 180f / PI.toFloat()
    }

    fun clear() { shade.clear(); skitter.clear(); reach.clear(); for (f in figures) { f.life = null; f.film.hide(); f.film.update(0f) } }

    private companion object {
        /** Radians kept between a figure and Koko, as the player sees them. */
        const val BERTH = 0.42f
        /** Metres at which the hair is out of her face. */
        const val CLOSE = 1.25f
        /** Seconds that one which is meant to be seen is there. */
        const val SHOWN = 2.4f
    }
}
