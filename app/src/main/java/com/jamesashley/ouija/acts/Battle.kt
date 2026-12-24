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
import com.jamesashley.ouija.kit.scene.PARKED
import com.jamesashley.ouija.kit.scene.Puffs
import com.jamesashley.ouija.kit.scene.Ribbons
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.TAU
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.lerp
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.move
import com.jamesashley.ouija.kit.scene.normalized
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.spell.Candles
import com.jamesashley.ouija.unseen.Ghosts
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch

/**
 * A fight is told in pictures, since nothing is counted out loud. What the player has left is four candles on the table: a
 * strike that gets through puts one out, the room is darker for it and their own spells smaller, and with the last one gone
 * the foe mends. What the foe has left is on its body: cracks of fire in the dog, tails and clean paper on Koko. Between
 * rounds it is thrown off into the dark and comes back worse, from somewhere else.
 * The fifth playthrough's own: the lessons in [Arms], the two fights (core's [Duel] keeps the score), and how it all ends.
 * [cry]: she calls out a line of common.json by its id. [alone]: nobody else should be about.
 */
class Battle(private val ctx: SceneContext, private val table: BoardSet, private val sounds: Sounds, private val around: Around, ghosts: Ghosts, private val koko: Koko, tapers: Candles,
             private val gentle: () -> Boolean, private val run: () -> Int, angle: (Vector3) -> Float, private val cry: (String) -> Unit, private val herself: (Boolean) -> Unit, private val alone: () -> Unit) : Act() {
    private val openings = Openings(ctx, table, sounds, around, ghosts, gentle, angle)
    private val arms = Arms(ctx, table, sounds, around, ::target, ::landed)
    private val beast = Inugami(ctx)
    private val dark = Dimmer(ctx.root, 1.6f)
    private val c = Vector3(0f, 1.2f, 0f)
    private val half = Vector3(4f, 3f, 4f)
    private val soot = Puffs(34, c, half, "battle-soot")
    private val threads = Ribbons(THREADS * (SEG - 1), c, half, "battle-threads")
    private val embers = Motes(270, c, half, "battle-embers")
    private val claws = Ribbons(4 * 2 * 14 + THREADS * (SEG - 1), c, half, "battle-claws")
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
    private inner class Light(val at: Vector3, val taper: Candles.Taper) { init { table.root.addChild(taper.root) } }
    private val lights = LIGHTS.mapIndexed { i, p -> Light(p, tapers.taper("ivory", 0.104f, i * 1.3f)) }
    private var lit = 0
    /** Seconds since a strike got through, and where it came from; and since the foe was beaten. */
    private var slash = -1f
    private var from = Vector3(0f, 0f, 0f)
    private var taking = -1f
    private var fell = -1f
    /** The round it has come back for, and seconds to the next beat of the player's own heart. */
    private var back = 0
    private var beat = 0f
    private var strikes = 0
    private var given = false
    private var dim = 0f
    private var clock = 0f
    private var blank = true

    init {
        ctx.wear(soot.mesh, Shaders.params("Puff") { set("VeinGain", 0f); set("Drift", 0.12f); set("Gain", 1.2f) }?.material, -25f)
        ctx.wear(threads.mesh, Shaders.params("Flow") { set("Speed", 0.9f); set("Scale", 3.5f); set("Warp", 0.6f); set("Core", 0.5f) }?.material, -24f)
        ctx.wear(embers.mesh, Shaders.params("Mote")?.material, -8f)
        ctx.wear(claws.mesh, Shaders.params("FlowAdd") { set("Speed", 1.2f); set("Scale", 8f); set("Warp", 0.6f); set("Core", 0.9f); set("Gain", 1.4f) }?.material, -7f)
    }

    /** The hands are busy all through a fight, whatever they are doing. */
    override val atWork get() = duel?.won == false || arms.idle < 0.5f

    override suspend fun ahead(run: Int, lesson: Int) { if (run == 5 && lesson in 5..7) { beast.load() }; if (run == 5 && lesson == 7) for (n in listOf("f1", "f2", "h1", "h2", "h3")) koko.prefetch(n) }

    override fun began(l: Lesson) {
        val mine = run() == 5
        clear()
        if (!mine) return
        // He has been here since the last time; from the sixth lesson on they all stand in plain sight.
        openings.began(l.dread > 0.3f && l.beats.none { it.what == "openings" })
        if (l.beats.any { it.what == "foe" }) ctx.scope.launch { beast.load() }
        arms.salt = l.beats.any { it.text("with") == "salt" || it.what == "fight" }
        if (l.beats.any { it.what == "openings" }) openings.make()
    }

    /** Taken up after a fight, it is won, and what she gave back is given: the foe does not get up again. */
    override fun redo(b: Beat): Boolean {
        when (b.what) {
            "fight" -> { come(b.text("who")); duel = Duel.beaten(if (foe == "koko") Duel.KOKO else Duel.DOG); fell = HUSH + 1f }
            "give_back" -> { given = true; herself(false) }
            else -> return super.redo(b)
        }
        return true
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
            "give_back" -> { giving = 0f; sounds.play("rewind", 0.4f, at); around.play("suck", at, if (gentle()) 0.6f else 1f) }
            "koko_as" -> { koko.become(b.text("look"), b.num("tall").toFloat()); sounds.play("tear", 0.25f, centre()) }
            "koko_burn" -> { herself(false); koko.alight = true; foe = ""; sounds.play("flame", 0.9f, table.world(koko.at)) }
            else -> return false
        }
        return true
    }

    private fun come(who: String) {
        if (foe == who && !gone) return
        foe = who; duel = null; gone = false; given = false; seen = 0f; hurt = 0f; warned = 0; called = null
        back = 0; fell = -1f; slash = -1f; taking = -1f; strikes = 0; koko.char = 0f
        arms.cold = who == "koko"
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
            if (duel == null) { duel = Duel(if (foe == "koko") Duel.KOKO else Duel.DOG, gentle(), if (foe == "koko") 0.14f else 0.07f); if (foe == "koko") feral(false); Log.i(Kit.TAG, "battle: begins") }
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
            Duel.Event.GATHERS -> { if (foe == "dog") dog("growl", 1f) else sounds.play("breath", if (gentle()) 0.5f else 0.9f, at); if (warned++ < 2) cry("duel_gathers_$foe") }
            Duel.Event.STRIKES -> if (foe == "dog") dog("bark", 1f) else around.play("rattle", at, if (gentle()) 0.3f else 0.7f)
            Duel.Event.TURNED -> { arms.rang(); sounds.play("bell", 0.6f, at); sounds.play("crack", 0.4f, at) }
            Duel.Event.STUNG -> { stung = 1f; struck(); sounds.play("thump", if (gentle()) 0.5f else 1f) }
            Duel.Event.SPENT -> { stung = 1f; struck(); sounds.play("thump", 0.8f); cry("duel_spent_$foe") }
            Duel.Event.HURT -> { hurt = 1f; arms.shower(at, if (d.mood == Duel.Mood.OPEN) 60 else 25); sounds.play("crack", 0.5f, at) }
            Duel.Event.ROUND, Duel.Event.WON -> { hurt = 1f; arms.shower(at, 120); if (d.won) fell = 0f else around.play("riser", at, if (gentle()) 0.4f else 0.8f); if (foe == "koko") around.play("voices", at, 0.6f); arms.sign = false; sounds.play("tear", if (gentle()) 0.4f else 0.8f, at)
                // Each round he comes back angrier; at the last he is only a dog that has been hurt.
                if (foe == "dog") { if (d.won) around.follow("dog_yelp", if (gentle()) 0.6f else 1f) { at } }
            }
            Duel.Event.NOTHING -> sounds.play("slide", 0.3f, at)
        }
        if (e != null) Log.i(Kit.TAG, "battle: $e, round ${d.round + 1}, it has %.2f, you have %.2f".format(d.foe, d.you))
        if (d.ready && called != d.asks) { called = d.asks; d.asks?.let { cry("duel_${it.name.lowercase()}_$foe") } }
        if (!d.ready) called = null
    }

    /** How far the fight with the dog has gone, 1 to 3: a round is a step up, in how he sounds. */
    private val anger get() = ((duel?.round ?: 0) + 1).coerceIn(1, 3)
    private fun dog(what: String, v: Float) {
        around.follow("dog_$what$anger", v * if (gentle()) 0.5f else 1f) { at }
        // No sound can be played louder than it is: a bark is played twice, in the one place.
        if (what == "bark") { barking = 1.6f; if (!gentle()) around.follow("dog_$what$anger", 0.8f * v) { at } }
    }
    private var barking = 0f
    /** The music makes room for a bark, from just before it. */
    override val over get() = barking > 0f || foe == "dog" && duel?.let { it.mood == Duel.Mood.GATHERING && it.since > it.gather - 0.4f } == true

    /** A strike got through: he tears at them; she draws something out of their hands. */
    private fun struck() { from = at; if (foe == "koko") { taking = 0f; around.play("slurp", at, if (gentle()) 0.3f else 0.7f) } else slash = 0f }

    override fun auto(b: Beat, dt: Float): Boolean {
        when (b.what) {
            "cast" -> arms.auto(Spell.valueOf(b.text("with").uppercase()), dt)
            "parry" -> arms.auto(Spell.WARD, dt)
            "fight" -> duel?.let { d -> arms.auto(if ((d.mood == Duel.Mood.GATHERING || d.mood == Duel.Mood.STRIKING) && strikes % 3 != 1) Spell.WARD else if (d.ready) d.asks ?: Spell.BOLT else Spell.BOLT, dt) }
            else -> return false
        }
        return true
    }

    override fun pinch(e: Entity) = arms.pinch(e)

    /** Each fight has its own music, from the first spell to the last; and when it is won there is none for a while. */
    override val tune get() = duel?.let { d -> if (!d.won) "fight_$foe" else if (fell in 0f..HUSH) "" else null }

    override fun clear() {
        arms.clear(); openings.clear(); beast.clear(); dummy = false; dummySeen = 0f; thrown = -1f; returned = -1f; landedOn = null; steady = 0f
        foe = ""; duel = null; seen = 0f; gone = false; hurt = 0f; stung = 0f; giving = -1f; given = false; dim = 0f; dark.level = 0f; koko.lift = 0f; koko.char = 0f
        slash = -1f; taking = -1f; fell = -1f; back = 0; arms.power = 1f; arms.cold = false; openings.shade = 1f; lit = 0
        for (l in lights) { l.taper.out(); l.taper.root.move(PARKED) }
        claws.begin(); claws.end()
    }

    override fun update(dt: Float) {
        clock += dt
        hurt = (hurt - dt * 1.6f).coerceAtLeast(0f); stung = (stung - dt * 0.9f).coerceAtLeast(0f); dummyHurt = (dummyHurt - dt * 1.5f).coerceAtLeast(0f)
        duel?.let { d ->
            if (!d.won) {
                d.warded = arms.ward > 0.5f
                arms.sign = d.asks == Spell.SIGIL
                happened(d.update(dt).also { if (it == Duel.Event.STRIKES) strikes++ })
                // A ward cannot be thrown: held steady against her, it is leant on.
                steady = if (d.ready && d.asks == Spell.WARD && arms.ward > 0.9f) steady + dt else 0f
                if (steady > 1.2f) { steady = 0f; arms.rang(); happened(d.cast(Spell.WARD)) }
            }
        }
        openings.update(dt)
        if (foe == "dog" && seen > 0.4f && !gone) {
            val d = duel; val n = anger
            // Beaten, he lies there and whimpers for as long as he is there.
            if (d?.won == true) around.presence("dog-down", dt, listOf("dog_whimper1", "dog_whimper2"), 4.2f, 1f, 2.6f) { at }
            else if (d == null || d.mood != Duel.Mood.GATHERING && d.mood != Duel.Mood.STRIKING && d.mood != Duel.Mood.TURNING)
                around.presence("dog", dt, listOf("dog_growl$n", "pant", "dog_growl${(n - 1).coerceAtLeast(1)}"), 4.8f - 0.7f * n, 0.65f + 0.11f * n, 1.2f) { at }
        }
        stakes(dt)
        // Before the marks that fly to it are drawn, it has to be where it is.
        body(dt)
        arms.update(dt)
        val d = duel
        // Every candle that goes out leaves it darker; as what she took comes home, it grows light.
        val fight = if (giving > 1f || given) 0.45f else if (d == null || d.won) 0.82f else if (d.mood == Duel.Mood.TURNING) 0.93f else 0.80f + 0.032f * (lights.size - lit)
        dim = ease(dim, if (foe.isNotEmpty()) (if (gentle()) fight.coerceAtMost(0.84f) else fight) else if (arms.on) 0.58f else 0f, dt, 0.7f)
        openings.shade = ease(openings.shade, if (d != null && !d.won) 0.30f else 1f, dt, 0.8f)
        dark.level = if (dim < 0.01f) 0f else (dim + 0.14f * smooth(stung)).coerceAtMost(0.95f)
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
            val r = d?.round ?: 0
            // In each round he goes about somewhere else, nearer than the last; when they are spent he only goes round, wide.
            val wide = if (d?.mood == Duel.Mood.RESTING) 0.75f else 0.24f
            val place = LAIRS[r.coerceAtMost(LAIRS.size - 1)]
            val turning = if (d?.mood == Duel.Mood.TURNING) d.since / Duel.TURN else -1f
            if (turning >= 0f) {
                // Thrown off into the dark; a while of nothing; and his bark, before he is there to be seen.
                if (turning < 0.45f) seen = ease(seen, 0f, dt, 0.35f)
                else if (back != r) { back = r; seen = 0.01f; at = table.world(place + Vector3(0f, -0.25f, -0.5f)); beast.moved(at); dog("bark", 1f) }
            }
            val near = ctx.eye + (at - ctx.eye).normalized() * (if (gentle()) 1.05f else 0.72f)
            val up = table.world(place + Vector3(wide * sin(t * (1f + 0.35f * r)), 0.07f * sin(t * 2.3f), 0.12f * cos(t * 1.4f)))
            var to = if (lunge > 0f) lerp(up, near, lunge) else up + (up - ctx.eye).normalized() * (-lunge)
            // Beaten, he lies on the table's far edge; gone, he sinks where he lay.
            if (d?.won == true) to = table.world(Vector3(0.12f, 0.16f - (if (gone) 0.25f * (1f - seen) else 0f), -0.55f))
            if (reel > 0f && d?.won != true) to = to + (up - ctx.eye).normalized() * (0.25f * reel) + Vector3(0f, -0.10f * reel, 0f)
            // A blow drives him back; between rounds he is flung.
            to = to + (up - ctx.eye).normalized() * (0.16f * hurt)
            if (turning in 0f..0.45f) to = to + (up - ctx.eye).normalized() * (0.9f * smooth(turning / 0.3f)) + Vector3(0f, -0.35f * smooth(turning / 0.4f), 0f)
            // The last blow holds him where he is, all alight, before he drops.
            if (fell in 0f..HELD) to = at
            at = lerp(at, to, (dt * if (lunge > 0f) 14f else 3.5f).coerceAtMost(1f))
            val blaze = if (fell < 0f) 1f else if (fell < HELD) 1f + 1.6f * smooth(fell / HELD) else 2.6f * (1f - smooth((fell - HELD) / 3f))
            beast.dog(dt, at, seen, rage, if (fell in 0f..HELD) 0.2f else reel, if (fell in 0f..HELD) 0.5f else hurt, if (d?.won == true) 0.15f else left, if (d?.won == true) 0 else back, blaze)
        } else {
            // She goes from side to side over the far half of the table, and comes at the player across it.
            val x = -0.17f + (if (d == null || d.won) 0f else 0.26f * sin(t * 1.2f)); val z = -0.34f + (if (lunge > 0f) 0.30f * lunge * calm else 0.35f * lunge) - (if (d?.won == true) 0f else 0.12f * reel)
            koko.at = lerp(koko.at, Vector3(x, 0f, z), (dt * if (lunge > 0f) 14f else 4f).coerceAtMost(1f))
            val turning = if (d?.mood == Duel.Mood.TURNING) d.since / Duel.TURN else -1f; val r = d?.round ?: 0
            if (turning > 0.25f && r == Duel.KOKO.size - 1) feral(true)
            if (turning > 0.5f && back != r) { back = r; sounds.play("tear", if (gentle()) 0.3f else 0.7f, at); around.play("rattle", at, if (gentle()) 0.3f else 0.7f); arms.shower(at, 60) }
            // Between rounds she drops, all but out; then she is up again, and higher.
            val high = if (d?.won == true) 0f else back.toFloat()
            koko.char = ease(koko.char, if (d == null) 0f else if (d.won) 0.22f else 0.5f * (1f - left), dt, 0.5f)
            koko.lift = ease(koko.lift, if (d == null || d.won || turning in 0f..0.5f) 0f else 0.10f + 0.055f * high + 0.03f * sin(clock * 1.3f), dt, 0.5f)
            if (d != null && !d.won) koko.face = if (reel > 0f || hurt > 0.3f) "wince" else "stern"
            at = centre()
            stature = ease(stature, if (turning in 0f..0.5f) 0.40f else 0.62f + 0.09f * high, dt, 0.4f)
            beast.tails(dt, at + Vector3(0f, -0.30f, 0f), stature, if (given) 0f else if (d?.won == true && giving > 4f) seen * (1f - smooth((giving - 4f) / 2f)) else seen, rage, hurt, if (d?.won == true) 0.12f else left)
        }
    }

    /** What fights is not the toy: she goes down on all fours; and for the last round she gets up again in rags, and no tamer. */
    private fun feral(rags: Boolean) = koko.become(if (rags) "f2" else "f1", FERAL, 4)

    private var stature = 0.62f

    /** What the player has left: the candles, what tore at them, and their own heart. */
    private fun stakes(dt: Float) {
        val d = duel; val fighting = d != null && !d.won
        if (fell >= 0f) fell += dt
        barking = (barking - dt).coerceAtLeast(0f)
        val eye = table.local(ctx.eye)
        val here = foe.isNotEmpty() && !(gone && seen < 0.05f)
        // They are lit as it comes, one after another, and all of them again once it is over.
        lit = if (!here) 0 else if (d == null) ((clock - since) / 0.5f).toInt().coerceIn(0, lights.size) else if (d.won) lights.size else lights.indices.count { d.you > it / lights.size.toFloat() + 0.01f }
        if (!here) since = clock
        for ((i, l) in lights.withIndex()) {
            if (!here && l.taper.burn <= 0f) { l.taper.root.move(PARKED); continue }
            val on = i < lit
            if (on != l.taper.lit) { l.taper.light(on); sounds.play(if (on) "flame" else "breath", if (on) 0.25f else 0.7f, table.world(l.at)) }
            l.taper.root.move(l.at); l.taper.update(dt, l.at, eye, if (on && fighting) -0.35f * (1f - d!!.you) - 0.4f * stung else 0f)
        }
        val left = if (fighting) d!!.you else 1f
        arms.power = ease(arms.power, left, dt, 0.3f)
        // Their heart: hardly there with four alight, and in their throat with one.
        beat -= dt
        if (fighting && beat <= 0f) { beat = 0.62f + 0.75f * left; around.play("throb", ctx.eye + Vector3(0f, -0.35f, 0f), ((if (gentle()) 0.10f else 0.18f) + 0.75f * (1f - left) * (if (gentle()) 0.4f else 1f)).coerceAtMost(1f)) }
        if (slash >= 0f) { slash += dt; tear() }
    }
    private var since = 0f

    /** What he leaves in the air in front of them: four long cuts, that burn and close. */
    private fun tear() {
        claws.begin(); claws.eye(ctx.eye)
        val k = slash / 1.1f
        if (k >= 1f) slash = -1f else {
            val f = (from - ctx.eye).normalized(); val r = Vector3(-f.z, 0f, f.x).normalized(); val mid = ctx.eye + f * 0.62f
            val much = if (gentle()) 0.45f else 1f
            for (i in 0 until 4) {
                val x = (i - 1.5f) * 0.075f; val n = 14; val drawn = smooth(slash / 0.16f - i * 0.12f)
                for (j in 0 until n) {
                    val t = j / (n - 1f) * drawn; val q = mid + r * (x + 0.10f * (t - 0.5f) + 0.02f * sin(t * 5f + i)) + Vector3(0f, 0.19f - 0.40f * t - 0.02f * kotlin.math.abs(i - 1.5f), 0f)
                    line[j * 3] = q.x; line[j * 3 + 1] = q.y; line[j * 3 + 2] = q.z
                }
                claws.color(0.95f, 0.05f, 0.01f, much); claws.ribbon(line, n, 0.050f, i * 0.31f, eaten = { q -> smooth(k * 1.3f - 0.3f * q) })
                claws.color(1f, 0.55f, 0.20f, much); claws.ribbon(line, n, 0.016f, i * 0.31f + 0.5f, eaten = { q -> smooth(k * 1.8f - 0.3f * q) })
            }
        }
        claws.end()
    }

    /** The practice soot and what it throws, what is given back, and the sparks off burning paper. */
    private fun little(dt: Float) {
        dummySeen = ease(dummySeen, if (dummy) 1f else 0f, dt, 0.6f)
        if (giving >= 0f) { giving += dt; if (giving > GIVE) { giving = -1f; given = true; herself(false); claws.begin(); claws.end() } }
        val burning = koko.alight && koko.ash in 0.01f..0.99f
        if (thrown > -1f || returned >= 0f) throwing(dt)
        val any = dummySeen > 0.01f || giving >= 0f || taking >= 0f || burning || thrown > 0f
        if (!any && blank) return
        soot.begin(); soot.eye(ctx.eye); threads.begin(); threads.eye(ctx.eye); embers.begin()
        if (dummySeen > 0.01f) {
            val p = table.world(DUMMY + Vector3(0.03f * sin(clock), 0.03f * sin(clock * 1.3f), 0f)); val s = smooth(dummySeen)
            for (i in 0 until 12) { val t = (clock * 0.3f + i * 0.618f) % 1f; blot(p + Vector3(0.10f * sin(i * 2.4f) * (0.5f + t) * (1f + dummyHurt), 0.10f * cos(i * 1.7f) * (0.5f + t) * (1f + dummyHurt), 0f), 0.16f + 0.12f * t, i, s * (1f - t) * (1f - 0.6f * dummyHurt)) }
        }
        if (thrown > 0f && returned < 0f) blob(lerp(table.world(DUMMY), face(), smooth(thrown / TOSS)))
        if (returned >= 0f) blob(lerp(face(), table.world(DUMMY), smooth(returned / 0.5f)))
        if (giving >= 0f) { claws.begin(); claws.eye(ctx.eye); give(); claws.end() }
        if (taking >= 0f) { taking += dt; if (taking > 2f) taking = -1f else take() }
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

    private fun hand(h: Int): Vector3 { val s = if (h == 0) -0.17f else 0.17f; return ctx.jointPos.getOrNull(h * Joint.N + Joint.PALM) ?: table.world(table.local(ctx.eye) + Vector3(s, -0.46f, -0.30f)) }

    /**
     * What she took goes back, pale gold again, into the hands: first a few threads, then a torrent, wound about itself and
     * pulled out of her from every side, with the light and the air of the room going in after it.
     */
    private fun give() {
        val from = centre(); val far = giving / GIVE; val flow = giving * 0.7f + giving * giving * 0.09f
        val rush = smooth(giving / 3f) * (1f - smooth((giving - GIVE + 1.2f) / 1.2f)); val hush = if (gentle()) 0.6f else 1f
        for (h in 0..1) {
            val s = if (h == 0) -1f else 1f; val to = hand(h); val n = THREADS / 2
            for (i in 0 until n) {
                // Each sets out in its own time, more and more of them.
                val on = smooth((giving - 4f * i / n) / 0.7f); if (on <= 0f) continue
                // A funnel: thrown wide out of her, wound round the line to the hand, and drawn in tight where it gets there.
                val out = (0.10f + 0.30f * ((i * 0.618f) % 1f)) * (0.55f + 0.45f * rush); val a = i * 2.4f - clock * (0.7f + 1.1f * rush); val wind = (0.45f + 0.75f * ((i * 0.381f) % 1f)) * TAU * s
                for (n0 in 0 until SEG) {
                    val k = on * n0 / (SEG - 1); val r = out * sin(PI.toFloat() * k).coerceAtLeast(0f) * (1.25f - k); val w = a + wind * k * k
                    val p = lerp(from, to, k * (0.45f + 0.55f * k)); line[n0 * 3] = p.x + r * cos(w); line[n0 * 3 + 1] = p.y + 0.8f * r * sin(w); line[n0 * 3 + 2] = p.z + 0.35f * r * cos(w * 0.7f)
                }
                val off = smooth((giving - GIVE + 1.6f) / 1.4f); val fine = 0.6f + 0.8f * ((i * 0.27f) % 1f)
                val eaten = Ribbons.Along { k -> (off * 2.1f - k).coerceIn(0f, 1f) }
                // What is carried goes along it in bright runs, always toward the hand and always faster.
                val run = flow + i * 0.618f; val runs = Ribbons.Along { k -> val q = ((run - k * 1.6f) % 1f + 1f) % 1f; 0.16f + 0.84f * q * q * q }
                threads.color(0.80f, 0.42f, 0.08f, (0.10f + 0.22f * rush) * hush); threads.ribbon(line, SEG, 0.022f * fine, i * 0.37f + h * 0.19f, u0 = -flow, eaten = eaten)
                claws.color(1f, 0.70f, 0.28f, (0.55f + 0.45f * rush) * hush); claws.ribbon(line, SEG, (0.006f + 0.006f * rush) * fine, i * 0.23f + h * 0.41f, u0 = -flow, strength = runs, eaten = eaten)
            }
            // Sparks of it in the stream, faster the nearer they are, and gathered in the palm.
            for (i in 0 until 60) {
                val t = (clock * (0.35f + 0.55f * rush) + i * 0.618f) % 1f; val q = t * t; val r = (0.34f * (1f - q) + 0.012f) * (0.4f + 0.6f * ((i * 0.381f) % 1f)); val w = i * 2.4f + clock * 2f + q * 7f
                val p = lerp(from, to, q) + Vector3(r * cos(w), r * sin(w), 0.4f * r * sin(w * 0.7f))
                embers.color(1f, 0.80f, 0.42f, rush * smooth(t * 5f) * hush); embers.mote(p.x, p.y, p.z, 0.006f + 0.010f * q, ctx.eye.x, ctx.eye.y, ctx.eye.z)
            }
            embers.color(1f, 0.82f, 0.45f, 0.75f * rush * hush); embers.mote(to.x, to.y, to.z, (0.10f + 0.10f * far + 0.015f * sin(clock * 5f)) * rush, ctx.eye.x, ctx.eye.y, ctx.eye.z)
        }
        // The dark of the room goes in with it.
        for (i in 0 until 14) {
            val t = (clock * 0.55f + i * 0.618f) % 1f; val w = i * 2.4f; val to = hand(i % 2); val p = lerp(to + Vector3(1.3f * cos(w), 0.8f * sin(w), -0.5f - 0.5f * ((i * 0.27f) % 1f)), to, t * t)
            soot.color(0.10f, 0.085f, 0.06f, 0.35f * rush * smooth(t * 4f) * (1f - t)); soot.puff(p.x, p.y, p.z, 0.42f * (1f - 0.8f * t), i * 0.17f, 0.4f, clock * 2f + i)
        }
    }

    /** A strike of hers that gets through: the same threads, the other way. */
    private fun take() {
        val to = centre(); val k = taking / 2f; val v = (if (gentle()) 0.5f else 1f)
        for (h in 0..1) { val from = hand(h); for (i in 0 until 5) {
            Ribbons.tendril(line, SEG, from, lerp(from, to, smooth(k * 4f)), Vector3((if (h == 0) -1f else 1f) * 0.12f * sin(i * 2f), 0.10f + 0.08f * sin(i * 1.3f), 0f), 0.022f, 1.4f, clock * 6f + i * 2.1f)
            threads.color(0.98f, 0.66f, 0.26f, 0.9f * v); threads.ribbon(line, SEG, 0.022f, i * 0.37f + h * 0.19f, u0 = -clock * 1.5f, eaten = { q -> (smooth((k - 0.35f) / 0.65f) * 2.1f - q).coerceIn(0f, 1f) })
        } }
    }

    private companion object {
        /** The practice soot, in the table's frame, and the seconds its throw takes. */
        val DUMMY = Vector3(0.36f, 0.30f, -0.85f)
        const val TOSS = 1.1f
        const val THREADS = 44
        const val SEG = 40
        /** Seconds it takes for everything to come back; and how long the last blow holds the dog. */
        const val GIVE = 9f
        const val HELD = 1.0f
        /** Seconds without music after a fight is won. */
        private const val HUSH = 16f
        private const val FERAL = 0.50f
        /** Where the dog goes about in each round, in the table's frame. */
        val LAIRS = listOf(Vector3(0.50f, 0.58f, -1.30f), Vector3(-0.72f, 0.66f, -1.10f), Vector3(0.24f, 0.62f, -0.92f))
        /** The four candles, from the last to go out to the first. */
        val LIGHTS = listOf(Vector3(-0.34f, 0f, -0.22f), Vector3(0.40f, 0f, -0.24f), Vector3(-0.42f, 0f, -0.08f), Vector3(0.44f, 0f, -0.10f))
    }
}
