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
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.Z_AXIS
import com.jamesashley.ouija.kit.scene.yawQuat
import com.pico.spatial.core.math.Quat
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
    /** How a figure is put in the room: standing; low, crawling on the floor; sitting on a real seat; or hanging in the air above the player, leaning down. */
    enum class Pose { STAND, LOW, SIT, ABOVE }
    private class Figure(val film: Ghosts.Film) { var life: Apparition? = null; var heading = 0f; var from = 0f; var said = 0; var called = 0; var speaks = 0f; var at = Vector3(0f, 1f, 0f); var close = false; var shown = false; var stays = false
        var pose = Pose.STAND; var seat: com.jamesashley.ouija.kit.platform.Walls.Seat? = null }

    private val rnd = Random(System.nanoTime())
    val director = UnseenDirector(rnd)
    /** Seconds they stay once looked at ([Haunt.linger]). */
    var linger = 0f
        set(v) { field = v; shade.linger = v }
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
    /**
     * Something big is being fetched and the picture stands still for moments at a time: a figure caught in that could be looked
     * at as long as one likes. Nobody is there until it is over.
     */
    var still = false
        set(v) { if (v && !field) { clear(); Log.i(Kit.TAG, "unseen: nobody, while things are fetched") }; field = v }
    /** For stills on the emulator only (the "still" flag): what runs from being seen stays put, so it can be shot. */
    var blind = false
    private val skitter = Skitter(ctx, around) { p -> if (blind) 180f else angle(p) }
    private val reach = Reach(ctx, around) { p -> if (blind) 180f else angle(p) }
    private var since = 0
    /** What came last, how many since she who hangs above, and who has been met: none of them comes again until all have. */
    private var last: String? = null
    private var apart = 0
    /** Whether she who hangs above may come in this lesson ([Haunt.overhead]), and told when she does. */
    var overhead: () -> Boolean = { true }
    var came: () -> Unit = {}
    private val met = Haunt.Deck(rnd)
    /** What came through in this player's earlier playthroughs: only these of the demons are ever met out here. */
    var followers: List<String> = emptyList()
    /** Those of them that have come in this lesson: each comes once ([Haunt.due]). */
    private val followed = HashSet<String>()
    fun lesson() { followed.clear() }
    private fun due() = Haunt.due(followers.filter { ghosts.has(it) }, followed)
    /** In the first playthrough until the Sight: few come, and unbidden only smoke ([Shade]); and none of the women it will show. */
    val early get() = run == 1 && rule == SightRule.SHY
    private val common get() = ghosts.names.filter { it !in Haunt.STAGED && !(early && it in Haunt.WOMEN) && it != Haunt.ABOVE && it !in Pact.DEMONS && (indoors || it !in Haunt.HERS) }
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
    /** Who the Sight will show ([Haunt.three]): chosen beforehand, so that their pictures are here. */
    val three = Haunt.three(rnd)
    /**
     * The Sight: three women standing in front of the player, to be looked at. They stay until Koko explains them, and then go
     * one after another.
     */
    fun sight() {
        val here = three.filter { ghosts.has(it) }.let { it + listOf("veil", "bent").filter { n -> n !in it && ghosts.has(n) } }.take(3)
        // In front of where the player really looks, not where a run without one pretends to.
        gaze = null
        for ((i, n) in here.withIndex()) bring(n, PLACES[i].first, Pose.STAND, away = PLACES[i].second, stays = LINGER + 0.8f * i)
    }

    /** Seats in reach that face the player, or whose way is not known, nearest first. */
    private fun seats() = runCatching { ctx.walls.seats(ctx.root) }.getOrDefault(emptyList()).filter { s ->
        val dx = ctx.eye.x - s.at.x; val dz = ctx.eye.z - s.at.z; val d = sqrt(dx * dx + dz * dz)
        d in 1.0f..4.5f && (s.facing == null || (s.facing!!.x * dx + s.facing!!.z * dz) / d > 0.3f)
    }.sortedBy { (it.at.x - ctx.eye.x) * (it.at.x - ctx.eye.x) + (it.at.z - ctx.eye.z) * (it.at.z - ctx.eye.z) }

    private fun sit(seat: com.jamesashley.ouija.kit.platform.Walls.Seat) {
        if (figures.any { it.life != null && it.seat === seat }) return
        val h = atan2(-(seat.at.x - ctx.eye.x), -(seat.at.z - ctx.eye.z))
        var a = h - atan2(-look.x, -look.z)
        while (a > PI) a -= 2 * PI.toFloat()
        while (a < -PI) a += 2 * PI.toFloat()
        Log.i(Kit.TAG, "unseen: a ${seat.label} seat %.2f m up, %.2f m wide, at (%.2f, %.2f, %.2f), %s".format(seat.height, seat.wide, seat.at.x, seat.at.y, seat.at.z, seat.facing?.let { "facing (%.2f, %.2f)".format(it.x, it.z) } ?: "no back found"))
        bring(SIT, a, Pose.SIT, seat)
    }

    fun bring(name: String? = null, aside: Float? = null, pose: Pose? = null, seat: com.jamesashley.ouija.kit.platform.Walls.Seat? = null, away: Float? = null, stays: Float? = null) {
        if (still || upstaged && name == null && aside == null) return
        // Now and then, one sits down in the room, if there is anywhere to sit.
        if (name == null && aside == null && !early && ghosts.has(SIT) && rnd.nextFloat() < (if (run == 1) 0.2f else 0.1f)) seats().firstOrNull()?.let { sit(it); return }
        // And now and then one is not beside the player but above: up there nobody expects anything.
        if (name == null && aside == null && !early && !drifting && !blind && apart >= Haunt.APART && ghosts.has(Haunt.ABOVE) && overhead() && figures.any { it.life == null } && rnd.nextFloat() < 0.35f) { apart = 0; came(); bring(Haunt.ABOVE); return }
        // Later playthroughs: their own things, or a demon that followed the player here.
        val pick = name ?: if (run > 1) Haunt.next(run, last, due(), rnd).also { last = it; apart++ }.takeIf { it != Haunt.FIGURE } else { apart++; null }
        if (pick == Haunt.SKITTER || pick == Haunt.REACH) {
            val by = pick == Haunt.SKITTER
            if (if (by) skitter.busy else reach.busy) return
            // Beside the chair or behind it, at the feet: under where the player is looking.
            val h = atan2(-look.x, -look.z) + (aside ?: ((1.5f + rnd.nextFloat() * 1.1f) * if (rnd.nextBoolean()) 1f else -1f))
            if (by) skitter.bring(h) else reach.bring(h)
            return
        }
        if (name == null && pick != null) { bring(pick, aside, pose, seat); return }
        // Soot is what it is called while it is still small.
        // Before the Sight, in the first playthrough, whatever comes unbidden is smoke, one at a time: nobody is looking for ghosts yet. Figures come only where the lesson brings them.
        val smoke = early && name == null && aside == null
        // Smoke that is called for and is there already does not become a figure.
        val called = name == "soot" || name == "shade"
        if ((smoke || called) && shade.busy) return
        val black = smoke || called || name == null && aside == null && run == 1 && (since >= 2 || rnd.nextFloat() < 0.35f)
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
        val n = name?.takeIf { ghosts.has(it) && (indoors || it !in Haunt.HERS) } ?: due().filter { it !in about }.randomOrNull(rnd)?.takeIf { rnd.nextFloat() < 0.3f }
            ?: common.filter { it !in about }.takeIf { it.isNotEmpty() }?.let { met.draw(it) } ?: return
        if (n in followers) followed += n
        val drifts = drifting && aside == null
        val side = aside ?: if (n == Haunt.ABOVE) (if (side() < 0f) -1f else 1f) * OVER else side().let { if (drifts) (if (it < 0f) -1f else 1f) * Drift.FIRST * PI.toFloat() / 180f else it }
        f.pose = when {
            n == SIT -> if (seat == null) return else Pose.SIT
            n in Haunt.LOW -> Pose.LOW
            n == Haunt.ABOVE -> Pose.ABOVE
            else -> Pose.STAND
        }
        f.seat = if (f.pose == Pose.SIT) seat else null
        if (f.pose == Pose.ABOVE) ceiling = runCatching { ctx.walls.ceiling(ctx.root) }.getOrNull() ?: 2.5f
        f.heading = if (f.pose == Pose.SIT) atan2(-look.x, -look.z) + side else open(atan2(-look.x, -look.z) + side, if (side < 0f) -1f else 1f)
        // One that is brought out in plain view is there for a breath, no longer; the others are never looked at at all.
        val shown = aside != null && abs(aside) < 0.6f
        // She who sits is there to be found: she stays when she is looked at.
        val sits = f.pose == Pose.SIT
        val far = f.seat?.let { sqrt((it.at.x - ctx.eye.x) * (it.at.x - ctx.eye.x) + (it.at.z - ctx.eye.z) * (it.at.z - ctx.eye.z)) }
        f.life = Apparition(n, if (shown || sits || blind) SightRule.SEEN else SightRule.SHY, far ?: (if (f.pose == Pose.ABOVE) room(f.heading, 1.45f) else null) ?: away?.let { room(f.heading, it) } ?: closing.metres(room(f.heading, 2.2f + rnd.nextFloat() * 1.2f)), stays ?: if (blind) 60f else if (sits) SITS else if (shown) SHOWN else 14f, linger)
        f.from = if (drifts && !sits) f.life!!.distance else 0f; f.said = rnd.nextInt(2); f.called = 0; f.speaks = 0.8f + (if (stays != null) 2.5f * rnd.nextFloat() else 0f); f.close = false; f.shown = shown; f.stays = stays != null
        f.film.near = false; f.film.wear(n, if (f.pose == Pose.ABOVE) HANGS else f.seat?.let { (it.height / SEATED).coerceIn(1.15f, 1.38f) })
        f.film.soft = gentle
        // Out of the corner of the eye it only moves; as the lessons go on the picture itself begins to break.
        f.film.broken = rule != SightRule.SHY && n !in Pact.DEMONS
        f.film.others = if (stays != null || rule == SightRule.SHY || f.pose != Pose.STAND) emptyList() else common.filter { it !in Haunt.LOW }
        val p = place(f); f.at = Vector3(p.x, middle(f), p.z)
        Log.i(Kit.TAG, "unseen: $n ${f.pose.name.lowercase()} %.0f deg aside, %.1f m".format(side * 180f / PI.toFloat(), f.life!!.distance))
    }

    /** The ceiling, above the floor: the scan's, or a usual one. */
    private var ceiling = 2.5f

    /** [heading], or the nearest one past Koko on the side [way] if it would put a figure behind her. */
    private fun open(heading: Float, way: Float): Float {
        val k = guide() ?: return heading
        val to = atan2(-(k.x - ctx.eye.x), -(k.z - ctx.eye.z))
        var d = heading - to
        while (d > PI) d -= 2 * PI.toFloat()
        while (d < -PI) d += 2 * PI.toFloat()
        return if (abs(d) >= BERTH) heading else to + BERTH * (if (abs(d) < 0.03f) way else if (d < 0f) -1f else 1f)
    }

    private fun place(f: Figure): Vector3 {
        f.seat?.let { s ->
            // On its front edge, on the player's side: the picture's knees come forward over the edge.
            val dx = ctx.eye.x - s.at.x; val dz = ctx.eye.z - s.at.z; val d = sqrt(dx * dx + dz * dz).coerceAtLeast(0.01f)
            val toward = s.facing ?: Vector3(dx / d, 0f, dz / d)
            return Vector3(s.at.x + toward.x * 0.12f, ctx.floor, s.at.z + toward.z * 0.12f)
        }
        val d = f.life!!.distance; return Vector3(ctx.eye.x - sin(f.heading) * d, ctx.floor, ctx.eye.z - cos(f.heading) * d)
    }

    /** The height of the part of [f] that is looked at and heard. */
    private fun middle(f: Figure): Float = ctx.floor + when (f.pose) {
        Pose.LOW -> 0.35f
        Pose.SIT -> (f.seat?.height ?: 0.45f) + 0.35f
        // Her face: as far up as it can be and still be caught at the upper edge of the view.
        Pose.ABOVE -> minOf(ctx.eye.y - ctx.floor + 0.95f, ceiling - 0.22f)
        Pose.STAND -> 1.4f
    }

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
        if (!still && director.due(dt, figures.count { it.life != null } + (if (shade.busy) 1 else 0) + (if (skitter.busy) 1 else 0) + (if (reach.busy) 1 else 0))) bring()
        skitter.update(dt); reach.update(dt)
        if (shade.update(dt, angle(shade.middle), ctx.slow)) looked(shade.middle)
        for (f in figures) {
            val a = f.life ?: continue
            // The table moves and so does the player: it keeps clear of her all the while.
            if (f.pose != Pose.SIT) {
                if (f.from > 0f) drift(f, a, dt)
                f.heading = open(f.heading, 1f)
            }
            val p = place(f); f.at = Vector3(p.x, middle(f), p.z)
            a.update(dt, angle(f.at), ctx.slow)
            // Each is heard by its own sound, from where it is: those out at the edge call, to be looked for; those that are looked at straight go on.
            if (f.from <= 0f && a.opacity > 0.3f && !hushed && (f.pose == Pose.SIT || f.shown || f.stays || f.called < Haunt.calls(early))) { f.speaks -= dt; if (f.speaks <= 0f) { f.speaks = (if (f.stays) 5.5f else 4.8f) + 2f * rnd.nextFloat(); f.called++; val s = Haunt.voice(f.film.name, f.said++); around.follow(s, if (gentle) 0.35f else 0.85f) { f.at }; Log.i(Kit.TAG, "unseen: ${f.film.name} calls, $s, %.0f deg".format(angle(f.at))) } }
            if (a.gone) {
                Log.i(Kit.TAG, "unseen: ${a.kind} gone after %.1f s%s".format(a.age, if (a.caught) ", looked at" else ""))
                f.life = null; f.film.hide(); f.film.update(0f); if (a.caught) looked(p); continue
            }
            if (f.pose == Pose.ABOVE) {
                // She leans down over the player: her picture is hung by its face and tipped to look at them, and it stirs.
                val tip = atan2(f.at.y - ctx.eye.y, a.distance); val yaw = atan2(ctx.eye.x - p.x, ctx.eye.z - p.z)
                // In the picture she comes from the right: turned, she hangs head down out of the ceiling.
                val roll = ROLL + 0.05f * sin(a.age * 0.9f)
                val fx = f.film.wide * FACE_X; val fy = f.film.high * FACE_AT
                val rx = fx * cos(roll) - fy * sin(roll); val ry = fx * sin(roll) + fy * cos(roll)
                f.film.entity.move(Vector3(f.at.x - cos(yaw) * rx - sin(yaw) * sin(tip) * ry, f.at.y - cos(tip) * ry + 0.02f * sin(a.age * 1.3f), f.at.z + sin(yaw) * rx - cos(yaw) * sin(tip) * ry), yawQuat(yaw) * Quat(X_AXIS, tip) * Quat(Z_AXIS, roll))
            } else f.film.entity.move(p, ctx.facing(p))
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
        /** The one who sits ("sit"): her seat is this much of her height above her feet (tools/art/atlas.py's sheet). */
        const val SEATED = 0.37f
        const val SIT = "sit"
        /** She who hangs above: radians aside, metres her picture is high, and where in it her face is (from its middle, and up); and how far the picture is turned. */
        const val OVER = 0.66f
        const val HANGS = 1.15f
        const val FACE_X = -0.22f
        const val FACE_AT = 0.65f
        const val ROLL = 0.95f
        /** Seconds the first of the three stays; and where they stand, radians aside (left is positive) and metres off. */
        const val LINGER = 8f
        val PLACES = listOf(0.58f to 2.5f, -0.16f to 2.3f, -0.55f to 2.7f)
        /** Seconds she sits there. */
        const val SITS = 12f
        /** Metres at which the hair is out of her face. */
        const val CLOSE = 1.25f
        /** Seconds that one which is meant to be seen is there. */
        const val SHOWN = 2.4f
    }
}
