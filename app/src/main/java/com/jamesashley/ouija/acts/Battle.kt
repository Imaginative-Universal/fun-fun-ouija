package com.jamesashley.ouija.acts

import android.util.Log
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Duel
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.core.Spell
import com.jamesashley.ouija.guide.Koko
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.SceneContext
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.Dimmer
import com.jamesashley.ouija.kit.scene.Motes
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * The fifth playthrough's own: the lessons in [Arms], the two fights (core's [Duel] keeps the score), and how it all ends.
 * [cry]: she calls out a line of common.json by its id. [alone]: nobody else should be about.
 */
class Battle(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, ghosts: Ghosts, private val koko: Koko,
             private val gentle: () -> Boolean, private val run: () -> Int, angle: (Vector3) -> Float, private val cry: (String) -> Unit, private val herself: (Boolean) -> Unit, private val alone: () -> Unit) : Act() {
    private val openings = Openings(ctx, table, sounds, around, ghosts, gentle, angle)
    private val arms = Arms(ctx, table, sounds, around, ::target, ::landed)
    private val beast = Inugami(ctx)
    private val dark = Dimmer(ctx.root, 1.6f)
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val soot = Puffs(26, c, half, "battle-soot")
    private val threads = Ribbons(THREADS * (SEG - 1), c, half, "battle-threads")
    private val embers = Motes(140, c, half, "battle-embers")
    private val line = FloatArray(SEG * 3)

    /** Something to aim at in the lessons: a ball of soot. */
    private var dummy = false
    private var dummySeen = 0f
    private var dummyHurt = 0f
    /** Seconds into its throw at the player; negative: it waits. */
    private var thrown = -1f
    private var returned = -1f
    private var landedOn: Spell? = null
    private var steady = 0f

    private var foe = ""
    private var duel: Duel? = null
    private var seen = 0f
    private var gone = false
    private var at = Vector3(0f, -100f, 0f)
    private var hurt = 0f
    private var stung = 0f
    /** The asking spell already called for, and how often the ward has been. */
    private var called: Spell? = null
    private var warned = 0
    private var giving = -1f
    private var given = false
    private var dim = 0f
    private var clock = 0f
    private var blank = true

    init {
        ctx.wear(soot.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.12f); set("Gain", 1.2f) }?.material, -25f)
        ctx.wear(threads.mesh, Shaders.params("Flow") { set("Speed", 0.9f); set("Scale", 3.5f); set("Warp", 0.6f); set("Core", 0.5f) }?.material, -24f)
        ctx.wear(embers.mesh, Shaders.params("Mote")?.material, -8f)
    }

    /** The hands are busy all through a fight, whatever they are doing. */
    override val atWork get() = duel?.won == false || arms.idle < 0.5f

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 5 && lesson in 5..7) { beast.load() } }

    override fun began(l: Lesson) {
        val mine = run() == 5
        clear()
        if (!mine) return
        // He has been here since the last time; from the sixth lesson on they all stand in plain sight.
        openings.began(l.dread > 0.3f && l.beats.none { it.what == "openings" })
        if (l.beats.any { it.what == "foe" }) ctx.scope.launch { beast.load() }
        arms.salt = l.beats.any { it.text("with") == "salt" || it.what == "fight" }
        if (l.beats.any { it.what == "openings" }) openings.make()
        // Taken up part way through, the doors already stand open.
        if (l.beats.any { it.what == "foe" }) { openings.open(4); openings.attend() }
    }

    override fun perform(b: Beat): Boolean {
        when (b.what) {
            "arms" -> arms.on = true
            "arms_out" -> { arms.on = false; arms.sign = false }
            "practice" -> dummy = true
            "practice_out" -> { dummy = false; thrown = -1f }
            "openings" -> openings.open(b.num("n").toInt())
            "openings_close" -> openings.close()
            "attend" -> openings.attend()
            "flee" -> openings.flee()
            "foe" -> come(b.text("who"))
            "foe_out" -> { gone = true; sounds.play("breath", 0.8f, at) }
            "give_back" -> { giving = 0f; sounds.play("rewind", 0.6f, at) }
            "koko_burn" -> { herself(false); koko.alight = true; foe = ""; sounds.play("flame", 0.9f, table.world(koko.at)) }
            else -> return false
        }
        return true
    }

    private fun come(who: String) {
        if (foe == who && !gone) return
        foe = who; duel = null; gone = false; given = false; seen = 0f; hurt = 0f; warned = 0; called = null
        at = if (who == "dog") openings.below else centre()
        alone()
        // What wore the paper girl every other time stands up behind her.
        if (who == "koko") herself(true)
        sounds.play("thump", 1f, at); around.play("rattle", at, if (gentle()) 0.4f else 0.8f)
        Log.i(Kit.TAG, "battle: $who comes")
    }

    /** Koko's middle, in the root's frame. */
    private fun centre() = table.world(Vector3(koko.at.x, koko.at.y + koko.lift + 0.30f, koko.at.z))

    private fun target(): Vector3 = if (foe == "koko") centre() else if (foe.isNotEmpty()) at else table.world(DUMMY)

    override fun rite(b: Beat, dt: Float): Boolean? = when (b.what) {
        "cast" -> {
            val s = Spell.valueOf(b.text("with").uppercase())
            arms.on = true; arms.sign = s == Spell.SIGIL; if (s != Spell.WARD) dummy = true
            if (s == Spell.WARD) { steady = if (arms.ward > 0.9f) steady + dt else 0f; (steady > 1.2f).also { if (it) steady = 0f } }
            else (landedOn == s).also { if (it) { landedOn = null; arms.sign = false } else landedOn = null }
        }
        "parry" -> {
            arms.on = true; dummy = true
            if (returned > 0.8f) { returned = -1f; thrown = -1f; true } else { if (thrown < -0.5f && returned < 0f) thrown = -0.4f; false }
        }
        "fight" -> {
            // Taken up again in the middle, the foe has to come first.
            arms.on = true; come(b.text("who")); koko.shown = true
            if (duel == null) { duel = Duel(if (foe == "koko") Duel.KOKO else Duel.DOG, gentle()); Log.i(Kit.TAG, "battle: begins") }
            duel!!.won
        }
        else -> null
    }

    /** A spell has arrived where it was sent. */
    private fun landed(s: Spell) {
        landedOn = s
        if (foe.isEmpty()) { dummyHurt = 1f; sounds.play("thump", 0.6f, target()); return }
        val d = duel ?: return
        happened(d.cast(s))
    }

    private fun happened(e: Duel.Event?) {
        val d = duel ?: return
        when (e) {
            null -> {}
            Duel.Event.GATHERS -> { sounds.play("breath", if (gentle()) 0.5f else 0.9f, at); if (warned++ < 2) cry("duel_gathers_$foe") }
            Duel.Event.STRIKES -> around.play("rattle", at, if (gentle()) 0.3f else 0.7f)
            Duel.Event.TURNED -> { arms.rang(); sounds.play("bell", 0.6f, at); sounds.play("crack", 0.4f, at) }
            Duel.Event.STUNG -> { stung = 1f; sounds.play("thump", if (gentle()) 0.5f else 1f) }
            Duel.Event.SPENT -> { stung = 1f; sounds.play("thump", 0.8f); cry("duel_spent_$foe") }
            Duel.Event.HURT -> { hurt = 1f; sounds.play("crack", 0.5f, at) }
            Duel.Event.ROUND, Duel.Event.WON -> { hurt = 1f; arms.sign = false; sounds.play("tear", if (gentle()) 0.4f else 0.8f, at) }
            Duel.Event.NOTHING -> sounds.play("slide", 0.3f, at)
        }
        if (e != null) Log.i(Kit.TAG, "battle: $e, round ${d.round + 1}, it has %.2f, you have %.2f".format(d.foe, d.you))
        if (d.ready && called != d.asks) { called = d.asks; d.asks?.let { cry("duel_${it.name.lowercase()}_$foe") } }
        if (!d.ready) called = null
    }

    override fun auto(b: Beat, dt: Float): Boolean {
        when (b.what) {
            "cast" -> arms.auto(Spell.valueOf(b.text("with").uppercase()), dt)
            "parry" -> arms.auto(Spell.WARD, dt)
            "fight" -> duel?.let { d -> arms.auto(if (d.mood == Duel.Mood.GATHERING || d.mood == Duel.Mood.STRIKING) Spell.WARD else if (d.ready) d.asks ?: Spell.BOLT else Spell.BOLT, dt) }
            else -> return false
        }
        return true
    }

    override fun pinch(e: Entity) = arms.pinch(e)

    override fun clear() {
        arms.clear(); openings.clear(); beast.clear(); dummy = false; dummySeen = 0f; thrown = -1f; returned = -1f; landedOn = null; steady = 0f
        foe = ""; duel = null; seen = 0f; gone = false; hurt = 0f; stung = 0f; giving = -1f; given = false; dim = 0f; dark.level = 0f; koko.lift = 0f
    }

    override fun update(dt: Float) {
        clock += dt
        hurt = (hurt - dt * 1.6f).coerceAtLeast(0f); stung = (stung - dt * 0.9f).coerceAtLeast(0f); dummyHurt = (dummyHurt - dt * 1.5f).coerceAtLeast(0f)
        duel?.let { d ->
            if (!d.won) {
                d.warded = arms.ward > 0.5f
                arms.sign = d.asks == Spell.SIGIL
                happened(d.update(dt))
                // A ward cannot be thrown: held steady against her, it is leant on.
                steady = if (d.ready && d.asks == Spell.WARD && arms.ward > 0.9f) steady + dt else 0f
                if (steady > 1.2f) { steady = 0f; arms.rang(); happened(d.cast(Spell.WARD)) }
            }
        }
        openings.update(dt)
        if (foe == "dog" && seen > 0.4f && !gone && duel?.won != true) around.presence("dog", dt, listOf("growl", "pant"), 5f, 0.8f) { at }
        // Before the marks that fly to it are drawn, it has to be where it is.
        body(dt)
        arms.update(dt)
        dim = ease(dim, if (foe.isNotEmpty()) 0.78f else if (arms.on) 0.58f else 0f, dt, 1.2f)
        dark.level = if (dim < 0.01f) 0f else (dim + 0.14f * smooth(stung)).coerceAtMost(0.92f)
        dark.follow(ctx.eye)
        little(dt)
    }

    /** Moves the foe and draws it. */
    private fun body(dt: Float) {
        if (foe.isEmpty()) { if (seen > 0f) { seen = 0f; beast.clear() }; return }
        val d = duel
        seen = ease(seen, if (gone) 0f else 1f, dt, if (gone) 1.2f else 0.9f)
        val rage = when (d?.mood) { Duel.Mood.GATHERING -> smooth(d.since / Duel.GATHER); Duel.Mood.STRIKING -> 1f; else -> 0f }
        val reel = if (d?.mood == Duel.Mood.OPEN) 1f - smooth((d.since - Duel.OPEN + 0.8f) / 0.8f) else if (d?.won == true) 1f else 0f
        // 0 in its place, 1 at the player: back a little first, then all at once.
        val lunge = when (d?.mood) { Duel.Mood.GATHERING -> -0.22f * rage; Duel.Mood.STRIKING -> smooth(d.since / Duel.STRIKE); else -> 0f }
        val calm = if (gentle()) 0.6f else 1f; val t = clock * 0.55f * calm
        val left = d?.left ?: 1f
        if (foe == "dog") {
            val near = ctx.eye + (at - ctx.eye).normalized() * (if (gentle()) 1.05f else 0.72f)
            val up = table.world(Vector3(0.50f + 0.28f * sin(t), 0.60f + 0.07f * sin(t * 2.3f), -1.35f + 0.12f * cos(t * 1.4f)))
            var to = if (lunge > 0f) lerp(up, near, lunge) else up + (up - ctx.eye).normalized() * (-lunge)
            // Beaten, he lies on the table's far edge; gone, he sinks where he lay.
            if (d?.won == true) to = table.world(Vector3(0.12f, 0.16f - (if (gone) 0.25f * (1f - seen) else 0f), -0.55f))
            if (reel > 0f && d?.won != true) to = to + (up - ctx.eye).normalized() * (0.25f * reel) + Vector3(0f, -0.10f * reel, 0f)
            at = lerp(at, to, (dt * if (lunge > 0f) 14f else 3.5f).coerceAtMost(1f))
            beast.dog(dt, at, seen, rage, reel, hurt, if (d?.won == true) 0.15f else left)
        } else {
            // She goes from side to side over the far half of the table, and comes at the player across it.
            val x = -0.17f + (if (d == null || d.won) 0f else 0.26f * sin(t * 1.2f)); val z = -0.34f + (if (lunge > 0f) 0.30f * lunge * calm else 0.35f * lunge) - (if (d?.won == true) 0f else 0.12f * reel)
            koko.at = lerp(koko.at, Vector3(x, 0f, z), (dt * if (lunge > 0f) 14f else 4f).coerceAtMost(1f))
            koko.lift = ease(koko.lift, if (d == null || d.won) 0f else 0.10f + 0.03f * sin(clock * 1.3f), dt, 0.5f)
            if (d != null && !d.won) koko.face = if (reel > 0f || hurt > 0.3f) "happy" else "stern"
            at = centre()
            beast.tails(dt, at + Vector3(0f, -0.30f, 0f), 0.62f, if (given) 0f else if (d?.won == true && giving > 4f) seen * (1f - smooth((giving - 4f) / 2f)) else seen, rage, hurt, if (d?.won == true) 0.12f else left)
        }
    }

    /** The practice soot and what it throws, what is given back, and the sparks off burning paper. */
    private fun little(dt: Float) {
        dummySeen = ease(dummySeen, if (dummy) 1f else 0f, dt, 0.6f)
        if (giving >= 0f) { giving += dt; if (giving > 7f) { giving = -1f; given = true; herself(false) } }
        val burning = koko.alight && koko.ash in 0.01f..0.99f
        if (thrown > -1f || returned >= 0f) throwing(dt)
        val any = dummySeen > 0.01f || giving >= 0f || burning || thrown > 0f
        if (!any && blank) return
        soot.begin(); soot.eye(ctx.eye); threads.begin(); threads.eye(ctx.eye); embers.begin()
        if (dummySeen > 0.01f) {
            val p = table.world(DUMMY + Vector3(0.03f * sin(clock), 0.03f * sin(clock * 1.3f), 0f)); val s = smooth(dummySeen)
            for (i in 0 until 12) { val t = (clock * 0.3f + i * 0.618f) % 1f; blot(p + Vector3(0.10f * sin(i * 2.4f) * (0.5f + t) * (1f + dummyHurt), 0.10f * cos(i * 1.7f) * (0.5f + t) * (1f + dummyHurt), 0f), 0.16f + 0.12f * t, i, s * (1f - t) * (1f - 0.6f * dummyHurt)) }
        }
        if (thrown > 0f && returned < 0f) blob(lerp(table.world(DUMMY), face(), smooth(thrown / TOSS)))
        if (returned >= 0f) blob(lerp(face(), table.world(DUMMY), smooth(returned / 0.5f)))
        if (giving >= 0f) give()
        if (burning) for (i in 0 until 130) {
            val t = (clock * (0.35f + 0.2f * ((i * 0.27f) % 1f)) + i * 0.618f) % 1f; val k = koko.ash; val b = smooth(k * 6f) * (1f - smooth((k - 0.8f) / 0.2f)) * (1f - t)
            val p = table.world(Vector3(koko.at.x + 0.22f * sin(i * 2.4f) + 0.08f * sin(clock * 1.5f + i) * t, 0.55f * ((i * 0.381f) % 1f) + 0.5f * t, koko.at.z + 0.03f * cos(i * 1.9f)))
            embers.color(1f, 0.45f * (1f - t) + 0.08f, 0.06f, b); embers.mote(p.x, p.y, p.z, 0.005f + 0.007f * (1f - t), ctx.eye.x, ctx.eye.y, ctx.eye.z)
        }
        soot.end(); threads.end(); embers.end(); blank = !any
    }

    private fun blot(p: Vector3, s: Float, i: Int, a: Float) { val g = 0.010f + 0.015f * ((i * 0.27f) % 1f); soot.color(g, g, g * 1.2f, 0.95f * a); soot.puff(p.x, p.y, p.z, s, i * 0.17f, 0.2f, clock * 0.4f + i) }
    private fun blob(p: Vector3) { for (i in 0 until 5) blot(p + Vector3(0.02f * sin(i * 2.4f), 0.02f * cos(i * 2.4f), 0f), 0.13f, i, 1f) }
    /** Where it stops, short of the player's face. */
    private fun face() = ctx.eye + (table.world(DUMMY) - ctx.eye).normalized() * 0.5f

    private fun throwing(dt: Float) {
        if (returned >= 0f) { val was = returned; returned += dt; if (was < 0.5f && returned >= 0.5f) { dummyHurt = 1f; sounds.play("thump", 0.6f, table.world(DUMMY)) }; return }
        val was = thrown
        thrown += dt
        if (was < 0f && thrown >= 0f) sounds.play("breath", 0.5f, table.world(DUMMY))
        if (thrown < TOSS) return
        // Turned back, or it bursts and it tries again in a while.
        if (arms.ward > 0.5f) { returned = 0f; arms.rang(); sounds.play("bell", 0.6f) } else { thrown = -0.99f; stung = 0.5f; sounds.play("thump", 0.4f) }
    }

    /** What she took goes back along the same threads, pale again, into the hands. */
    private fun give() {
        val from = centre(); val on = smooth(giving / 1f); val off = smooth((giving - 5f) / 1.6f)
        for (h in 0..1) {
            val s = if (h == 0) -0.17f else 0.17f
            val to = ctx.jointPos[h * Joint.N + Joint.PALM] ?: table.world(table.local(ctx.eye) + Vector3(s, -0.46f, -0.30f))
            for (i in 0 until THREADS / 2) {
                Ribbons.tendril(line, SEG, from, lerp(from, to, on), Vector3(s * sin(clock * 0.7f + i * 2f), 0.10f + 0.08f * sin(clock * 0.9f + i * 1.3f), 0f), 0.014f + 0.006f * i, 0.6f + 0.2f * i, -clock * 1.2f + i * 2.1f)
                threads.color(0.90f, 0.62f, 0.24f, 0.75f)
                threads.ribbon(line, SEG, 0.018f, i * 0.37f + h * 0.19f, u0 = -clock * 0.4f, eaten = { k -> (off * 2.1f - (1f - k)).coerceIn(0f, 1f) })
            }
        }
    }

    private companion object {
        /** The practice soot, in the table's frame, and the seconds its throw takes. */
        val DUMMY = Vector3(0.36f, 0.30f, -0.85f)
        const val TOSS = 1.1f
        const val THREADS = 8
        const val SEG = 40
    }
}
