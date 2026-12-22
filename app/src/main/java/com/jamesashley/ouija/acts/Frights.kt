package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * The later playthroughs' single moments, each used once in the whole game: hide and clap, the man in the corner of the
 * attic, the chair under a dust sheet, the boy under the table, the knock that is answered from nearer, the room that goes
 * dim, the one who walks through, what holds on to the ceiling, and the gardener with her shears, who is seen once and heard
 * once more, from close behind, with nobody there. All go by the same rule: what is shown straight on is
 * short; what stands still is gone, or has changed, when it is looked at again.
 *
 * It is asked before the other acts, since some of it ends with a beat that is theirs. [angle]: degrees of a point from
 * the line of sight.
 */
class Frights(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, private val ghosts: Ghosts,
              private val gentle: () -> Boolean, private val angle: (Vector3) -> Float) : Act() {
    /** Its figure: only one of these moments is ever on at a time. */
    private val film = ghosts.film(1f, -31f)?.also { it.stand(); it.hide() }
    private val dark = Dimmer(ctx.root, 1.6f, Color4(0f, 0f, 0f, 1f))

    private var on = ""
    private var chase = -1
    private val flicker = Flicker(ctx) { n -> around.play(if (n == CHASE.size - 1) "gasp" else "pound", Vector3(at.x, ctx.eye.y - 0.2f, at.z), if (n == CHASE.size - 1) 1f else 0.3f + 0.12f * n) }
    private var t = 0f
    private var stage = 0
    private var at = PARKED
    private var seen = 0f
    private var way = 0f
    private var held = 0f
    private var asked = 0f
    private var fake = 0f
    private var clock = 0f
    private var working = 0f
    private var armed = false
    private val high = FloatArray(2) { 1f }
    private var answers = -1f
    private var nth = 0
    private var snips = 0
    private var since = 0f

    override suspend fun ahead(run: Int, lesson: Int) { WANTED[run to lesson]?.let { ghosts.fetch(it) } }
    override fun began(l: Lesson) {
        clear()
        val need = l.beats.flatMap { PICTURES[it.what].orEmpty() }.distinct()
        if (need.isNotEmpty()) ctx.scope.launch { ghosts.fetch(need) }
    }
    override fun busy(b: Beat) = b.what == "dims" && on == "dims"
    override val atWork get() = working > 0f
    /** One of its figures is about. */
    val showing get() = on.isNotEmpty()

    private fun begin(what: String, figure: String? = null, tall: Float = 1f) {
        on = what; t = 0f; stage = 0; seen = 0f
        film?.let { f -> f.hide(); f.broken = false; f.others = emptyList(); f.soft = gentle(); f.gain = 0.85f; if (figure != null) { if (!ghosts.has(figure)) Log.w(Kit.TAG, "frights: no $figure"); f.wear(figure, tall) } }
    }
    private fun end() { Log.i(Kit.TAG, "frights: $on over"); on = ""; film?.hide(); dark.level = 0f; flicker.clear() }

    /** A place [aside] radians from the way the chair faces, [away] metres off. */
    private fun off(aside: Float, away: Float, up: Float = 0f) = (table.yaw + aside).let { h -> Vector3(ctx.eye.x - sin(h) * away, ctx.floor + up, ctx.eye.z - cos(h) * away) }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "clap" -> { around.play("claps", wall(), if (gentle()) 0.6f else 1f); Log.i(Kit.TAG, "frights: two claps") }
            "corner" -> { begin("corner", "back", 1.62f); at = table.world(Vector3(0.62f, 0f, -1.80f)).let { Vector3(it.x, ctx.floor, it.z) } }
            "sheet" -> { begin("sheet", "sheet1", 1.28f); at = off(-1.15f, 2.1f); around.play("creak", Vector3(at.x, at.y + 0.5f, at.z), 0.6f) }
            "boy" -> { begin("boy", "boy", 0.40f); around.play("bell", under(), 0.7f) }
            "dims" -> { begin("dims", "veil", 1.72f); way = 0.42f; chase = -1 }
            "walker" -> { begin("walker", if (ghosts.has("pace")) "pace" else "steps", 1.7f) }
            "cling" -> { begin("cling", "shroud", 0.72f); overhead() }
            "gardener" -> { begin("gardener", "shears", 1.78f); film?.seek(0f); at = off(-0.10f, if (gentle()) 3.6f else 2.7f) }
            // Much later: only the sound, and close.
            "snips" -> { snips = 0; since = 0f; snipBehind() }
            // Theirs, but each puts an end to one of these.
            "puff_out" -> { if (on == "corner") end(); return false }
            "house", "chart_out" -> { if (on == "walker") end(); return false }
            else -> return false
        }
        return true
    }

    /** A real wall behind the player, at a child's height, or the dark there. */
    private fun wall(): Vector3 {
        val h = table.yaw + PI.toFloat(); val bx = -sin(h); val bz = -cos(h)
        val w = runCatching { ctx.walls.spans(ctx.root) }.getOrDefault(emptyList()).maxByOrNull { w ->
            val dx = w.base.x - ctx.eye.x; val dz = w.base.z - ctx.eye.z; val d = hypot(dx, dz).coerceAtLeast(0.1f); (dx * bx + dz * bz) / d - 0.12f * d
        }
        return w?.let { Vector3(it.base.x, ctx.floor + 1.0f, it.base.z) } ?: off(PI.toFloat(), 2.2f, 1.0f)
    }

    /**
     * Three snips from behind the player's head, and three more, nearer. It stays where it was heard: whoever turns
     * round to it finds nobody, and the next is behind them again.
     */
    private fun snipBehind() {
        val near = if (gentle()) 1.3f else if (snips == 0) 0.85f else 0.36f
        val up = ctx.eye.y - ctx.floor - 0.04f; val way = PI.toFloat() * 0.94f
        around.circle("shears", if (gentle()) 0.45f else if (snips == 0) 0.8f else 1f, way, way, { near }, { up })
        Log.i(Kit.TAG, "frights: the shears behind, ${snips + 1}")
        snips++
    }

    private fun under() = Vector3(ctx.eye.x - sin(table.yaw) * 0.34f, ctx.floor + 0.30f, ctx.eye.z - cos(table.yaw) * 0.34f)

    private fun overhead() {
        val top = runCatching { ctx.walls.ceiling(ctx.root) }.getOrNull() ?: 2.4f
        val h = table.yaw + 2.35f; val dx = -sin(h); val dz = -cos(h)
        // Where that way meets a wall, if it is near enough; there it holds on to both.
        val far = runCatching { ctx.walls.spans(ctx.root) }.getOrDefault(emptyList()).mapNotNull { w ->
            val across = dx * w.normal.x + dz * w.normal.z; if (across > -0.2f) return@mapNotNull null
            val d = ((w.base.x - ctx.eye.x) * w.normal.x + (w.base.z - ctx.eye.z) * w.normal.z) / across
            val a = (ctx.eye.x + dx * d - w.base.x) * w.along.x + (ctx.eye.z + dz * d - w.base.z) * w.along.z
            d.takeIf { it > 0.9f && abs(a) < w.width / 2 }
        }.minOrNull()?.coerceAtMost(3.4f) ?: 2.2f
        at = Vector3(ctx.eye.x + dx * (far - 0.12f), ctx.floor + top, ctx.eye.z + dz * (far - 0.12f))
    }

    // ---------------------------------------------------------------- the hands
    override fun rite(b: Beat, dt: Float): Boolean? = when (b.what) { "cover" -> cover(b, dt); "rap" -> rap(b, dt); else -> null }

    /** A hand laid flat over the coin. */
    private fun cover(b: Beat, dt: Float): Boolean {
        val c = COIN
        // Whoever will not, or cannot, is not kept there.
        asked += dt
        if (asked > LEFT) { asked = 0f; held = 0f; Log.i(Kit.TAG, "frights: the coin was not covered"); return true }
        val there = (0..1).any { k -> ctx.jointPos[k * Joint.N + Joint.PALM]?.let { table.local(it) }?.let { p -> hypot(p.x - c.x, p.z - c.z) < 0.09f && p.y < 0.09f } == true }
        held = if (there) held + dt else (held - dt).coerceAtLeast(0f)
        if (there) working = 0.4f
        if (held < b.num("seconds", 2.5f)) return false
        held = 0f; fake = 0f; asked = 0f; return true
    }

    /** Knuckles, or fingers, brought down on the table, and answered: from the far wall, from behind, from under the table. */
    private fun rap(b: Beat, dt: Float): Boolean {
        asked += dt
        if (asked > WAIT) { asked = 0f; armed = false; Log.i(Kit.TAG, "frights: no knock came"); return true }
        for (k in 0..1) {
            var low = 1f
            for (f in 0 until 4) for (j in intArrayOf(Joint.prox(f), Joint.prox(f) + 1, Joint.tip(f))) ctx.jointPos[k * Joint.N + j]?.let { table.local(it) }?.let { p -> if (abs(p.x) < 0.7f && abs(p.z) < 0.5f) low = minOf(low, p.y) }
            if (low > 0.9f) { high[k] = 0f; continue }
            if (low < 0.12f) working = 0.4f
            // It has to come down from above the table, and quickly; a hand that lies there is not a knock.
            high[k] = maxOf(high[k] - dt * 0.12f, low)
            if (low < 0.022f && high[k] > 0.055f) { high[k] = 0f; return knocked(b.num("n", 1f).toInt()) }
            if (low < 0.022f) high[k] = 0f
        }
        return false
    }

    private fun knocked(n: Int): Boolean {
        asked = 0f; fake = 0f; ctx.fake[1] = null
        around.play("rap", table.world(Vector3(0.1f, 0f, 0f)), 0.35f)
        answers = 0.85f; nth = n
        return true
    }

    override fun auto(b: Beat, dt: Float): Boolean {
        fake += dt
        when (b.what) {
            "cover" -> table.fakeHandAt(Vector3(COIN.x - 0.044f, 0.02f, COIN.z - 0.115f))
            "rap" -> table.fakeHandAt(Vector3(0.12f, if (fake < 1.4f) 0.10f else (0.10f - (fake - 1.4f) * 0.9f).coerceAtLeast(0.004f), 0.02f))
            else -> return false
        }
        return true
    }

    override fun clear() {
        flicker.clear()
        on = ""; film?.hide(); dark.level = 0f; held = 0f; asked = 0f; fake = 0f; answers = -1f; snips = 0; working = 0f; high.fill(0f)
    }

    override fun update(dt: Float) {
        clock += dt; working -= dt
        if (answers > 0f) {
            answers -= dt
            if (answers <= 0f) {
                val from = when (nth) { 1 -> off(0.7f, 3.8f, 1.2f); 2 -> off(2.8f, 1.6f, 1.0f); else -> under() }
                around.play("rap", from, (if (nth == 3) 1f else 0.85f) * if (gentle()) 0.6f else 1f)
                Log.i(Kit.TAG, "frights: answered from ${listOf("the far wall", "behind", "under the table")[(nth - 1).coerceIn(0, 2)]}")
            }
        }
        if (snips in 1 until (if (gentle()) 1 else 2)) { since += dt; if (since > 3 * CYCLE + 0.9f) snipBehind() }
        flicker.update(dt)
        if (on.isEmpty()) return
        val f = film ?: return
        t += dt; f.update(dt)
        when (on) {
            // He never turns round. He is only there.
            "corner" -> { f.opacity = smooth(t / 1.5f); stand(at) }
            "sheet" -> sheet(dt)
            "boy" -> boy(dt)
            "dims" -> dims()
            "walker" -> walk()
            "cling" -> cling(dt)
            "gardener" -> gardener(dt)
        }
    }

    private fun facing(p: Vector3) = atan2(ctx.eye.x - p.x, ctx.eye.z - p.z)
    private fun stand(p: Vector3) = film?.entity?.move(p, yawQuat(facing(p)))

    /** The sheet is lower each time the player has looked away; when they have seen whose face it is, the chair is gone. */
    private fun sheet(dt: Float) {
        val f = film ?: return
        val a = angle(Vector3(at.x, at.y + 0.8f, at.z))
        f.opacity = if (stage == 0) smooth(t / 1.2f) else 1f
        if (a < 18f) seen += dt
        val still = if (stage == 2) 0.5f else 0.8f
        if (a > 40f && seen > still) {
            stage++; seen = 0f
            if (stage > 2) { around.play("creak", Vector3(at.x, at.y + 0.5f, at.z), 0.5f); end(); return }
            val tall = if (stage == 2) 1.40f else 1.28f
            f.wear("sheet${stage + 1}", tall)
            Log.i(Kit.TAG, "frights: the sheet, ${stage + 1} of 3")
        }
        stand(at)
    }

    /** Between the knees, looking up: only for somebody who looks down. For anybody else there is the bell, and fingers under the table. */
    private fun boy(dt: Float) {
        val f = film ?: return
        // On the player's side of the table's edge, or that hides him; never nearer the eyes than an arm's length.
        val ahead = ((table.local(ctx.eye).z - 0.30f) * 0.6f).coerceIn(0.07f, 0.17f)
        val p = Vector3(ctx.eye.x - sin(table.yaw) * ahead, minOf(ctx.floor + 0.62f, ctx.eye.y - 0.56f), ctx.eye.z - cos(table.yaw) * ahead)
        val a = angle(p)
        if (stage == 0) {
            if (!gentle() && t > 1.2f && a < 32f) { stage = 1; t = 0f; around.play("mew", p, 0.9f); Log.i(Kit.TAG, "frights: the boy looks up") }
            else if (t > 7f && t - dt <= 7f || t > 13f && t - dt <= 13f) around.play(if (gentle()) "bell" else "taps", p, 0.7f)
            else if (t > 24f) { end(); return }
            return
        }
        val up = smooth(t / 0.45f) * (1f - smooth((t - 1.9f) / 0.5f))
        f.opacity = up
        // [p] is the middle of his face, and that is turned up to theirs: he all but lies on his back.
        val lean = atan2(ctx.eye.y - p.y, ahead) * 0.90f
        val low = 0.26f + 0.14f * (1f - up)
        f.gain = 0.70f
        f.entity.move(Vector3(p.x + sin(table.yaw) * sin(lean) * low, p.y - cos(lean) * low - 0.10f * (1f - up), p.z + cos(table.yaw) * sin(lean) * low), yawQuat(facing(p)) * Quat(X_AXIS, -lean))
        if (t > 2.5f) end()
    }

    /** The room goes dim, slowly, and is light again; each time somebody stands in the dim part of it, a step nearer. Then it goes out, and comes back only in flashes. */
    private fun dims() {
        val f = film ?: return
        if (chase >= 0) { chased(); return }
        val n = (t / DIM).toInt()
        if (n >= 2) { if (gentle()) end() else { chase = 0; dark.level = 0f; f.opacity = 0f; at = off(way, CHASE[0].first); flicker.start(CHASE.size, 3); Log.i(Kit.TAG, "frights: the light goes") }; return }
        val u = t - n * DIM
        val k = smooth(u / 1.3f) * (1f - smooth((u - 2.3f) / 1.2f))
        dark.follow(ctx.eye); dark.level = (if (gentle()) 0.6f else 0.86f) * k
        f.opacity = smooth((k - 0.45f) / 0.5f); f.gain = 0.55f
        if (n != stage) { stage = n; Log.i(Kit.TAG, "frights: dim ${n + 1}") }
        val p = off(way, if (gentle()) 3.2f - 0.6f * n else 3.3f - 1.0f * n)
        stand(p)
    }

    /** Nearer in each flash, and never the same way up; in the last it is at the player's face. */
    private fun chased() {
        val f = film ?: return
        if (!flicker.on) { end(); return }
        val n = flicker.step
        if (n >= CHASE.size) { f.opacity = 0f; return }
        val (away, lean) = CHASE[n]
        at = off(way * (1f - n / (CHASE.size - 1f)) + 0.10f * sin(n * 2.4f) * away / 3f, away)
        val yaw = facing(at); val l = 1.72f * 0.92f
        // The head goes from where it stood to the height of their own.
        val y = at.y + l + (ctx.eye.y - at.y - l) * n / (CHASE.size - 1f)
        f.opacity = flicker.light; f.gain = 0.75f
        f.entity.move(Vector3(at.x + sin(lean) * cos(yaw) * l, y - cos(lean) * l, at.z - sin(lean) * sin(yaw) * l), yawQuat(yaw) * Quat(Vector3(0f, 0f, 1f), lean))
    }

    /** From one side of the room to the other while the hands are busy overhead. Half way there is one step that is wrong. */
    private fun walk() {
        val f = film ?: return
        // It stands for a moment on the wrong foot, and goes back half a step before it goes on.
        val gone = if (t < 4.2f) t else if (t < 5.3f) 4.2f else if (t < 5.6f) 4.2f - (t - 5.3f) * 1.4f else 3.78f + (t - 5.6f)
        val x = -2.3f + 0.42f * gone
        if (x > 2.4f) { end(); return }
        f.opacity = 0.85f * smooth((x + 2.3f) / 0.5f) * (1f - smooth((x - 1.9f) / 0.5f))
        f.seek(gone * 0.42f / STRIDE)
        val o = off(0f, 3.0f); val c = cos(table.yaw); val s = sin(table.yaw)
        val p = Vector3(o.x + c * x, o.y, o.z - s * x)
        f.entity.move(p, yawQuat(facing(p)))
    }

    /** Behind Koko, who says there is nobody. The shears go open and shut, open and shut, and the sixth time they shut she is gone. */
    private fun gardener(dt: Float) {
        val f = film ?: return
        val n = (t / CYCLE).toInt(); val u = t - n * CYCLE
        if (n < TURNS && n % 3 == 0 && (t - dt <= n * CYCLE || t == dt)) around.play("shears", Vector3(at.x, at.y + 1.15f, at.z), if (gentle()) 0.5f else 1f)
        // The frames of tools/art/shears.py on the times of tools/art/shears_sound.py.
        f.seek(when { u < 0.12f -> 0f; u < 0.85f -> 1f + 15.9f * (u - 0.12f) / 0.73f; u < MEET - 0.13f -> 18f; u < MEET -> 20.5f + 3.4f * (u - MEET + 0.13f) / 0.13f; else -> 0f } / 24f)
        val last = (TURNS - 1) * CYCLE + MEET
        val gone = if (gentle()) smooth((t - last) / 1.2f) else if (t > last + 0.10f) 1f else 0f
        f.opacity = smooth(t / 1.4f) * (1f - gone); f.gain = 0.8f
        dark.follow(ctx.eye); dark.level = (if (gentle()) 0.25f else 0.45f) * smooth(t / 1.6f) * (1f - smooth((t - last - 0.4f) / 1.5f))
        stand(at)
        if (t > last + 2f) end()
    }

    /** One tongue click from the top of the wall behind; and if the eyes go there, it is there, and then it is not. */
    private fun cling(dt: Float) {
        val f = film ?: return
        if (t > 1.2f && t - dt <= 1.2f) around.play("click", at, if (gentle()) 0.6f else 1f)
        val a = angle(Vector3(at.x, at.y - 0.35f, at.z))
        if (a < 24f) seen += dt
        f.opacity = if (gentle() || seen > 0.55f) 0f else smooth(t / 0.8f)
        // Head down, its hands and knees on the ceiling.
        f.entity.move(at, yawQuat(facing(at)) * Quat(Vector3(0f, 0f, 1f), PI.toFloat()))
        if (seen > 0.55f) { around.play("skitter", at, if (gentle()) 0.3f else 0.7f, Vector3(ctx.eye.x, at.y, ctx.eye.z)); end() } else if (t > 30f) end()
    }

    private companion object {
        /** Seconds the coin waits for a hand. */
        const val LEFT = 45f
        /** Where the coin lies on the table ([com.jamesashley.ouija.spell.SpellTable]). */
        val COIN = Vector3(0f, 0f, -0.17f)
        const val WAIT = 22f
        const val DIM = 4.4f
        /** In each flash: metres off, and how far it leans. */
        val CHASE = listOf(2.9f to 0f, 2.35f to 0.25f, 1.8f to -0.40f, 1.35f to 0.15f, 0.95f to -0.55f, 0.62f to 0.30f)
        /** Seconds of one turn of the shears, when in it the blades meet, and how many she is seen for: the sound has three in it. */
        const val CYCLE = 1.5f
        const val MEET = 1.2f
        const val TURNS = 6
        /** Metres walked in one turn of the walking picture. */
        const val STRIDE = 1.1f
        val PICTURES = mapOf("corner" to listOf("back"), "sheet" to listOf("sheet1", "sheet2", "sheet3"), "boy" to listOf("boy"), "dims" to listOf("veil"), "walker" to listOf("pace", "steps"), "cling" to listOf("shroud"), "gardener" to listOf("shears"))
        /** What to have ready, by playthrough and lesson (from 0). */
        val WANTED = mapOf((3 to 1) to listOf("shears"), (2 to 6) to listOf("back"), (3 to 5) to listOf("sheet1", "sheet2", "sheet3"), (3 to 6) to listOf("boy"), (4 to 2) to listOf("veil"), (4 to 4) to listOf("pace", "steps"), (5 to 5) to listOf("shroud"))
    }
}
