package com.jamesashley.ouija.story

import android.util.Log
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.audio.Speech
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Board
import com.jamesashley.ouija.core.Book
import com.jamesashley.ouija.core.Greeting
import com.jamesashley.ouija.core.Lesson
import com.jamesashley.ouija.core.Pact
import com.jamesashley.ouija.core.Patience
import com.jamesashley.ouija.core.Refusal
import com.jamesashley.ouija.core.Runner
import com.jamesashley.ouija.core.SetOut
import com.jamesashley.ouija.guide.Koko
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.Save
import com.jamesashley.ouija.kit.SceneContext
import java.time.LocalDateTime

/** Plays the lessons: takes each beat from the script, makes it happen, and goes on when it has. */
class Story(private val ctx: SceneContext, private val table: BoardSet, private val koko: Koko, private val speech: Speech, private val sounds: Sounds,
            /** Everyone who has played here. */
            val book: Book) {
    /** Whoever is playing. */
    var pact: Pact = book.latest ?: book.fresh()
        private set

    /** It is [name] who plays, or, if null, somebody new. */
    fun choose(name: String?) {
        pact = name?.let { book[it] } ?: book.fresh()
        runner = null; playing = null; answer = ""; card = false; stages.clear(); cues.clear(); pressing = 0
        Log.i(Kit.TAG, "story: playthrough ${pact.run}, lesson ${pact.lesson + 1}")
    }

    /** The last lesson is over: she has never met them, or they are out of her book. */
    fun finish() { if (pact.ended == Pact.FREE) book.strike(pact.name) else pact.again(); save() }
    private val common = read("common")!!
    private var runner: Runner? = null
    private var playing: Beat? = null
    private var age = 0f
    private var nags = 0
    private var nagging = false
    private var saveIn = 5f

    /** What the planchette has named so far, shown over the board. */
    var answer = ""
        private set
    /** What the board is spelling, with its spaces; empty when the player steers. */
    var spelling = ""; private set
    var card = false
        private set
    /**
     * What happens at a word of the line she is saying, from the line's "cue": "word:what", several split by '|'. The
     * word's place in the text, as a share of the line's length, is when it happens: near enough, as she speaks evenly.
     */
    var cued: (String) -> Unit = {}
    private val cues = ArrayList<Pair<Float, String>>()
    /** A stamp given but not yet on the card: it goes on as she speaks of it, at her next line's "stamp" cue, or as it starts. */
    private var pressing = 0
    /** The stamps the card shows. The one being given is already kept, so that it is not lost if the game is left now. */
    val stampsShown get() = if (pressing > 0) pressing - 1 else pact.stamps
    /** A stamp goes down on the card: the number of it. */
    var stamped: (Int) -> Unit = {}
    private fun press() { if (pressing > 0) { val n = pressing; pressing = 0; stamped(n) } }
    private fun cue(what: String) { if (what == "stamp") press() else cued(what) }
    /** Called with a "do" beat the story does not handle itself. */
    var stage: (Beat) -> Unit = { Log.w(Kit.TAG, "story: nobody does $it") }
    /** Whether a "do" beat the stage took is still going on. */
    var staging: (Beat) -> Boolean = { false }
    /** A thing done with the hands that the story does not know: true when it is done. */
    var rite: (Beat, Float) -> Boolean = { b, _ -> Log.w(Kit.TAG, "story: no such rite $b"); true }
    /** Does that thing for a run with no player. */
    var autoRite: (Beat) -> Unit = {}
    /** The hands are at it: she does not hurry them. */
    var atWork: () -> Boolean = { false }
    var ended: () -> Unit = {}
    /** Called when a lesson starts, to make ready what it needs. */
    var began: (Lesson) -> Unit = {}
    /** The last answer has been talked about: the next line may clear it away. */
    private var stale = false
    val lesson get() = runner?.lesson

    private fun read(name: String): Lesson? = runCatching {
        Lesson.parse(ctx.context.assets.open("script/$name.json").bufferedReader().use { it.readText() })
    }.onFailure { Log.e(Kit.TAG, "story: $name", it) }.getOrNull()

    /** The file of lesson [n]: this playthrough's own if it has one, or else the first's. */
    private fun file(n: Int): String? = listOf("r${pact.run}/lesson_${n + 1}", "lesson_${n + 1}")
        .firstOrNull { f -> runCatching { ctx.context.assets.open("script/$f.json").close() }.isSuccess }
    private fun lesson(n: Int) = file(n)?.let { read(it) }
    fun has(n: Int) = file(n) != null
    /** For a run that starts part way: what the lessons before [n] would have put on her list. */
    fun charge(n: Int) { for (i in 0 until n) lesson(i)?.beats?.forEach { if (it.kind == "do" && it.what == "owe" && Runner.holds(it.text("if"), pact.facts)) pact.owe(it.text("what")) } }

    /** Her pictures and height at [stage]. */
    private fun dress(stage: Int) = when { stage >= 6 -> "k5" to 0.60f; stage == 5 -> "k5" to 0.55f; stage == 4 -> "k4" to 0.48f; stage == 3 -> "k3" to 0.46f; else -> "k0" to 0.34f }

    /** Fetches what she wears in lesson [n], if there is one. */
    suspend fun prefetch(n: Int) { lesson(n)?.let { koko.prefetch(dress(it.stage).first, it.stage >= 5) } }

    /** Starts lesson [n] (0 the first) at [beat]. */
    fun begin(n: Int, beat: Int = 0) {
        val l = lesson(n) ?: return
        pact.lesson = n
        book.keep(pact)
        koko.act = l.stage
        val (name, tall) = dress(l.stage)
        koko.wear(name, tall)
        l.beats.take(beat).lastOrNull { it.kind == "do" && it.what == "koko_as" }?.let { koko.act = 0; koko.wear(it.text("look"), it.num("tall").toFloat()) }
        if (Pact.oxHour(LocalDateTime.now())) pact.facts["ox"] = "1" else pact.facts.remove("ox")
        card = pact.stamps > 0
        cues.clear(); pressing = 0
        began(l)
        runner = Runner(l, pact.facts, beat)
        playing = null
        Log.i(Kit.TAG, "story: ${l.id} '${l.title}' from beat $beat")
        save()
    }

    /** Whether, part way into the current lesson, the board is out, and she is; null where the lesson has not said. */
    fun setOut(): Pair<Boolean?, Boolean?> {
        val r = runner ?: return null to null
        return Runner.last(r.lesson, r.index, pact.facts, "board_in", "board_out") to Runner.last(r.lesson, r.index, pact.facts, "koko_enter", "koko_leave")
    }

    /** What the current lesson, taken up part way, had put before the player by then. */
    fun standing(): List<Beat> = runner?.let { r -> SetOut.before(r.lesson, r.index, pact.facts) }.orEmpty()

    /** Whether, part way into the current lesson, she is behind the chair. */
    fun behind(): Boolean = runner?.let { r -> Runner.last(r.lesson, r.index, pact.facts, "at_back", "back_off") } == true

    /** Whether, part way into the current lesson, she stands before the player. */
    fun before(): Boolean = runner?.let { r -> Runner.last(r.lesson, r.index, pact.facts, "herself", "strike") } == true

    /** What she says on seeing the player again, or null the first time. Asked once, before [save] moves the clock on. */
    fun greeting(): Beat? = if (pact.ended == Pact.FREE) null else when (pact.greeting(now())) { // Burnt, she greets nobody.
        Greeting.FIRST -> null
        Greeting.WELCOME -> "back_welcome"
        Greeting.MISSED_YOU -> "back_missed"
        Greeting.LEFT_OPEN -> "back_open"
        Greeting.LONG_OPEN -> "back_long"
    }?.let { id -> common.lines.first { it.what == id } }

    /** Says [b]. A line that can come at any time is said in the voice she has by now. */
    fun say(b: Beat) {
        koko.face = b.text("face", "happy")
        val stage = voiceOf(pact.lesson)
        // Something else in her voice, under hers and from behind: it is written out too, for whoever cannot hear it.
        val under = b.text("under")
        speech.say(if (b in common.beats && stage >= 3) "${b.what}_s$stage" else b.what, (runner?.fill(b.text("text")) ?: b.text("text")) + if (under.isEmpty()) "" else "\n[from behind you] " + b.text("undertext"))
        if (under.isNotEmpty()) beneath(under)
    }
    /** Says the line with this id from behind the player while she is speaking. */
    var beneath: (String) -> Unit = {}
    /** She calls out the common line [id], whatever else is going on, unless she is already speaking. */
    /** Whether the lesson that is going on has the line [id]. */
    fun knows(id: String) = runner?.lesson?.lines?.any { it.what == id } == true
    /** Has her say the line [id], this lesson's own or a common one, as soon as she has done speaking, before anything else is said; the script waits for it. */
    fun interject(id: String) { aside = id; asideAge = 0f }
    private var aside: String? = null
    private var asideAge = 0f
    private var interrupting = false
    fun cry(id: String) { if (!speech.speaking) (runner?.lesson?.lines?.firstOrNull { it.what == id } ?: common.lines.firstOrNull { it.what == id })?.let { say(it) } ?: Log.w(Kit.TAG, "story: no line $id") }
    private val stages = HashMap<Int, Int>()
    private fun voiceOf(n: Int) = stages.getOrPut(n) { (runner?.lesson?.takeIf { it.id == "l${n + 1}" } ?: lesson(n))?.stage ?: 0 }

    fun update(dt: Float) {
        speech.update(dt)
        koko.voice = speech.level()
        val glyph = table.update(dt)
        if (glyph != null) sounds.tick()
        sounds.slide(table.speed, dt)
        saveIn -= dt
        if (saveIn <= 0f) { saveIn = 10f; save() }
        val r = runner ?: return
        if (interrupting && !speech.speaking) interrupting = false
        aside?.let { id ->
            asideAge += dt
            if (asideAge > 9f) aside = null
            else if (!speech.speaking) { aside = null; interrupting = true; Log.i(Kit.TAG, "story: she puts in $id"); cry(id) }
        }
        if (playing == null) {
            if (interrupting) return
            // Hurrying the player just as they did it: she finishes what she was saying before she says the next thing.
            if (nagging && speech.speaking && r.current?.kind == "say") return
            nagging = false
            val b = r.current
            if (b == null) { press(); runner = null; pact.beat = 0; save(); ended(); return }
            playing = b; age = 0f; nags = 0; again = -1f; patience.begin()
            Log.i(Kit.TAG, "story: ${r.lesson.id}/${r.index} $b")
            start(b)
        }
        age += dt
        val now = playing!!
        if (now.kind == "say") cues.removeAll { (at, what) -> (at <= speech.into).also { if (it) cue(what) } }
        else if (now.what != "stamp") press()
        if (step(now, glyph, dt)) {
            if (now.kind == "say") { for ((_, what) in cues) cue(what); cues.clear() }
            playing = null
            r.done()
            // Come back to the last line spoken, not into the middle of a gesture; and to what was set out for that line
            // just before it (the mirror she is about to talk of), so that it is there again.
            if (r.current?.kind == "say") {
                val at = r.index.let { i -> var k = i; while (k > 0 && r.lesson.beats[k - 1].kind in SETUP) k--; k }
                // Kept at once: a game quit between the timed saves came back to a line well before.
                if (at != pact.beat) { pact.beat = at; save() }
            }
        }
    }

    private fun start(b: Beat) {
        when (b.kind) {
            "say" -> {
                if (stale) answer = ""; stale = true; say(b)
                val text = b.text("text")
                cues.clear()
                for (c in b.text("cue").split('|').filter { ':' in it }) {
                    val (word, what) = c.split(':', limit = 2)
                    cues += speech.length * text.indexOf(word).coerceAtLeast(0) / text.length.coerceAtLeast(1) to what
                }
                if (pressing > 0 && cues.none { it.second == "stamp" }) cues += 0.35f to "stamp"
            }
            "spell" -> { answer = ""; stale = false; runner!!.fill(b.what).let { spelling = it.uppercase(); table.planchette.spell(it) }; pact.open = true }
            "steer" -> {
                answer = ""; spelling = ""; stale = false; pact.open = true
                refusal = if (b.flag("refuse")) Refusal.forPlayer(pact.name) else null; taken = false
                val p = table.planchette
                p.influence = b.num("influence", 1f); p.lure = Board.glyphs[b.text("lure")]
                // A choice starts from the middle, so the last answer cannot answer it.
                p.clear(); if (b.text("answers").isNotEmpty()) p.home() else p.steer()
            }
            "rite" -> if (b.what == "hold_bye") {
                // It goes on being dragged away: GOODBYE has to be held against her.
                val p = table.planchette
                held = 0f; p.influence = b.num("influence", 1f); p.lure = Board.glyphs[b.text("lure")]; p.steer()
            }
            "do" -> when (b.what) {
                "koko_enter" -> { if (!koko.shown) sounds.play("bell", 0.5f); koko.shown = true }
                "eight" -> { answer = ""; table.planchette.clear(); table.planchette.eight() }
                "countdown" -> { answer = ""; spelling = ""; stale = false; table.planchette.clear(); table.planchette.countdown() }
                "farewell" -> { answer = ""; table.planchette.farewell() }
                "koko_leave" -> koko.shown = false
                "board_in" -> { table.planchette.clear(); table.shown = true }
                "board_out" -> { table.planchette.clear(); table.shown = false }
                "close_board" -> { pact.open = false; answer = ""; table.planchette.home() }
                "stamp_card" -> card = true
                "stamp" -> { val n = b.num("n").toInt(); if (n > pact.stamps) pressing = n; pact.stamp(n); save() }
                else -> stage(b)
            }
        }
    }

    /** True when the beat has played out. */
    private fun step(b: Beat, glyph: String?, dt: Float): Boolean {
        val p = table.planchette
        return when (b.kind) {
            "say" -> !speech.speaking
            "wait" -> age >= b.num("wait")
            "spell" -> {
                // The board has no space on it; what is written down of it has.
                if (glyph != null) { if (spelling.startsWith(answer) && spelling.getOrNull(answer.length) == ' ') answer += " "; answer += glyph }
                nag(p.touching, dt)
                !p.busy && !speech.speaking && age > 1f && rest(dt)
            }
            "steer" -> {
                if (b.flag("refuse")) return refusing(b, glyph, dt)
                nag(p.touching, dt)
                val answers = b.text("answers")
                if (answers.isNotEmpty()) {
                    if (!p.steering) { if (!p.busy) p.steer(); return false }
                    if (glyph == null || glyph !in answers.split('|')) return false
                    answer = glyph; pact.facts[b.what] = glyph; p.clear(); p.lure = null; save()
                    return true
                }
                when {
                    glyph == null || glyph == Board.GOODBYE -> false
                    b.num("letters") > 0f -> {
                        if (glyph.length == 1 && glyph[0].isLetter()) answer += glyph
                        (answer.length >= b.num("letters")).also { if (it) { pact.facts[b.what] = answer; p.clear(); save() } }
                    }
                    glyph == Board.YES -> if (answer.isNotEmpty()) { if (b.what == "name") book.enter(pact, answer) else pact.facts[b.what] = answer; p.clear(); save(); true } else false
                    glyph == Board.NO -> { answer = answer.dropLast(1); false }
                    answer.length < LONGEST -> { answer += glyph; false }
                    else -> false
                }
            }
            "rite" -> when (b.what) {
                "touch" -> { nag(p.touching, dt); if (p.touching) held += dt else held = 0f; held > 1f && !speech.speaking }
                "lift" -> { held = 0f; !p.touching }
                "hold_bye" -> {
                    // It must be kept there. Lifted, or dragged off the word, it all has to be held again.
                    val kept = p.touching && Board.at(p.pos) == Board.GOODBYE
                    nag(p.touching, dt); held = if (kept) held + dt else 0f
                    sounds.slide(if (p.touching) 0.10f else 0f, dt)
                    (held > b.num("seconds", 10f)).also { if (it) { held = 0f; p.clear(); p.lure = null } }
                }
                else -> { nag(atWork(), dt, true); rite(b, dt) }
            }
            "do" -> if (b.what == "stamp") true else if (b.what == "farewell") !p.busy else if (b.what == "eight" || b.what == "countdown") { if (glyph != null) answer += glyph; nag(p.touching, dt); !p.busy } else age > 0.9f && !staging(b)
            else -> true
        }
    }

    /** A name is asked for, and may be refused: what she does about it. */
    private var refusal: Refusal? = null
    private var taken = false
    private var told = false
    /** She leans in over the player. */
    var lean: () -> Unit = {}

    private fun refusing(b: Beat, glyph: String?, dt: Float): Boolean {
        val r = refusal ?: return true; val p = table.planchette
        if (taken) {
            if (speech.speaking) return false
            // Found by her, and not given: she says so, when she has done with what she was saying, and only then goes on.
            if (told) return true
            told = true; lines("taken").firstOrNull()?.let { say(it) }
            return false
        }
        if (glyph != null && glyph.length == 1 && glyph[0].isLetter()) {
            answer = glyph; pact.facts[b.what] = glyph; p.clear(); p.lure = null; p.influence = 1f; save()
            Log.i(Kit.TAG, "story: a name begins with $glyph, ${if (r.stage >= 2 && glyph == r.letter) "taken" else "given"}")
            if (r.stage < 2 || glyph != r.letter) return true
            taken = true; told = false
            return false
        }
        if (r.stage == 0) nag(p.touching, dt)
        when (r.update(dt, glyph, speech.speaking, p.touching && table.speed > 0.02f)) {
            Refusal.Step.LEAN -> { Log.i(Kit.TAG, "story: no name; she leans in"); lean(); lines("lean").firstOrNull()?.let { say(it) } }
            Refusal.Step.PULL -> { Log.i(Kit.TAG, "story: no name; it goes to look for ${r.letter}"); p.tug(r.letter); lines("pull").firstOrNull()?.let { say(it) } }
            Refusal.Step.TAKE -> { Log.i(Kit.TAG, "story: no name; it goes to ${r.letter}"); p.take(r.letter) }
            null -> {}
        }
        return false
    }

    /** The lesson's own lines that are said only when they are called for: `l8_<what>` (`r2_l8_<what>` in the second playthrough), never reached in order. */
    private fun lines(what: String): List<Beat> = runner?.lesson?.let { l -> l.lines.filter { it.text("if") == "never" && "${l.id}_$what" in it.what } }.orEmpty()

    private var held = 0f
    private var rested = 0f
    /** A moment to read the finished answer. */
    private fun rest(dt: Float): Boolean { rested += dt; return (rested > 1.1f).also { if (it) rested = 0f } }

    /** Seconds until she says again what is to be done, once she has done hurrying the player; negative: she will not. */
    private var again = -1f
    private fun remind() {
        val id = runner?.asked() ?: return
        // Not always one of this lesson's: the wicks are explained once, and lit in three lessons.
        val b = runner?.lesson?.lines?.firstOrNull { it.what == id } ?: (0 until pact.lesson).firstNotNullOfOrNull { n -> lesson(n)?.lines?.firstOrNull { it.what == id } }
        if (b == null) { Log.w(Kit.TAG, "story: nothing to say again, $id"); return }
        nagging = true; Log.i(Kit.TAG, "story: she says again $id"); say(b)
    }

    private fun nag(touching: Boolean, dt: Float, rite: Boolean = false) {
        if (!speech.speaking) nagging = false
        if (again >= 0f) {
            if (touching) again = -1f
            else if (!speech.speaking) { again -= dt; if (again < 0f) { remind(); return } }
        }
        if (!patience.due(dt, touching || speech.speaking, rite)) return
        nagging = true; Log.i(Kit.TAG, "story: she hurries them after %.0f s".format(age))
        // A thing for the hands is explained again each time; a question from the second time on: first she only wants the hand back.
        if (!before() && (rite || playing?.kind == "steer" && nags > 0)) again = 0.7f
        // Once the fox stands there it is the fox who hurries them: she is not anywhere.
        val his = if (before()) (if (rite) lines("nag_rite") else lines("nag_").filter { it !in lines("nag_rite") }) else emptyList()
        if (his.isNotEmpty()) { say(his[nags++ % his.size]); return }
        val late = voiceOf(pact.lesson) >= 4
        say(common.lines.first { it.what == if (rite) (if (late && nags % 2 == 0) "nag_rite_late" else "nag_rite") else if (late) "nag_late_${nags % 3 + 1}" else "nag_${nags % 3 + 1}" })
        nags++
    }
    val patience = Patience()

    private fun now() = System.currentTimeMillis() / 1000

    /** Everything has been wiped (Restart): what this one still knows must not be written back as it closes. */
    var wiped = false

    fun save() {
        if (wiped) return
        pact.lastSeen = now()
        Save.put(BOOK, book.write())
    }

    /** Plays the current beat for a run with no player (the emulator). */
    fun autoplay() {
        val b = playing
        val p = table.planchette
        if (b != null && b.kind == "rite" && b.what != "touch" && b.what != "lift" && b.what != "hold_bye") {
            // "slow": dawdles till she has hurried the player and said again what is wanted, and does it then.
            if (ctx.flag("slow") && age < Patience.RITE + 10f) ctx.fake[1] = null else autoRite(b)
            return
        }
        val needs = b != null && (b.kind == "spell" || b.kind == "steer" || b.kind == "rite" && (b.what == "touch" || b.what == "hold_bye") || b.what == "eight" || b.what == "countdown")
        if (!needs || !table.shown) { ctx.fake[1] = null; return }
        if (b!!.what == "hold_bye") { table.fakeHand(Board.glyphs.getValue(Board.GOODBYE)); return }
        if (b.kind != "steer" || !p.steering) { table.fakeHand(); return }
        val answers = b.text("answers")
        if ("GOODBYE" in answers && ctx.flag("goodbye")) { table.fakeHand(Board.glyphs.getValue(Board.GOODBYE)); return }
        if ("GOODBYE" in answers && ctx.flag("keep")) { table.fakeHand(Board.glyphs.getValue(Board.NO)); return }
        // "refuse": holds on to NO; "limp": takes the hand away.
        if (b.flag("refuse") && ctx.flag("refuse")) { table.fakeHand(Board.glyphs.getValue(Board.NO)); return }
        if (b.flag("refuse") && ctx.flag("limp")) { ctx.fake[1] = null; return }
        if (b.num("letters") > 0f) { table.fakeHand(Board.glyphs.getValue("K")); return }
        if (answers.isNotEmpty()) { table.fakeHand(Board.glyphs.getValue(b.text("lure").ifEmpty { answers.substringBefore('|') })); return }
        val want = AUTO_NAME.getOrNull(answer.length)?.toString() ?: Board.YES
        val to = Board.glyphs.getValue(want)
        table.fakeHand(to)
    }

    companion object {
        /** Everyone who has played here, as it was saved. */
        fun openBook(): Book {
            // Before there was a book there was one player, kept fact by fact.
            val old = Save.string(KEYS).split(',').filter { it.isNotEmpty() }.associateWith { Save.string("p.$it") }
            val b = Save.string(BOOK).takeIf { it.isNotEmpty() }?.let { t -> runCatching { Book.read(t) }.onFailure { Log.e(Kit.TAG, "story: the book cannot be read", it) }.getOrNull() }
            return (b ?: Book.migrate(old) ?: Book()).also { it.settle() }
        }
        private const val BOOK = "book"
        private const val KEYS = "pact.keys"
        private const val LONGEST = 12
        /** Beats that set things out, gone through again when a lesson is taken up at the line after them. */
        private val SETUP = setOf("do", "label")
        private const val AUTO_NAME = "MAY"
    }
}
