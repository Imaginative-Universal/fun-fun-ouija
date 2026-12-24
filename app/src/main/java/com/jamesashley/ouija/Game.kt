package com.jamesashley.ouija

import android.util.Log
import com.jamesashley.ouija.acts.Act
import com.jamesashley.ouija.acts.Attic
import com.jamesashley.ouija.acts.Battle
import com.jamesashley.ouija.acts.Behind
import com.jamesashley.ouija.acts.Beyond
import com.jamesashley.ouija.acts.Button
import com.jamesashley.ouija.acts.Chart
import com.jamesashley.ouija.acts.Doll
import com.jamesashley.ouija.acts.Frights
import com.jamesashley.ouija.acts.Glass
import com.jamesashley.ouija.acts.Parlor
import com.jamesashley.ouija.acts.Seance
import com.jamesashley.ouija.acts.Spiders
import com.jamesashley.ouija.acts.Tentacles
import com.jamesashley.ouija.audio.Around
import com.jamesashley.ouija.audio.Sounds
import com.jamesashley.ouija.audio.Speech
import com.jamesashley.ouija.board.BoardSet
import com.jamesashley.ouija.breach.BlackMirror
import com.jamesashley.ouija.breach.Breaches
import com.jamesashley.ouija.breach.Eye
import com.jamesashley.ouija.core.Beat
import com.jamesashley.ouija.core.Book
import com.jamesashley.ouija.core.Haunt
import com.jamesashley.ouija.core.Pact
import com.jamesashley.ouija.core.Runner
import com.jamesashley.ouija.core.SightRule
import com.jamesashley.ouija.breach.Throat
import com.jamesashley.ouija.guide.AtBack
import com.jamesashley.ouija.guide.Herself
import com.jamesashley.ouija.guide.Koko
import com.jamesashley.ouija.kit.FuiScene
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.core.P2
import com.jamesashley.ouija.kit.platform.Joint
import com.jamesashley.ouija.kit.scene.ease
import com.jamesashley.ouija.kit.scene.times
import com.jamesashley.ouija.kit.scene.plus
import com.jamesashley.ouija.kit.scene.len
import com.jamesashley.ouija.kit.scene.minus
import com.jamesashley.ouija.kit.scene.smooth
import com.jamesashley.ouija.kit.Panel
import com.jamesashley.ouija.kit.Save
import com.jamesashley.ouija.kit.audio.Music
import com.jamesashley.ouija.kit.scene.Shaders
import com.jamesashley.ouija.kit.scene.X_AXIS
import com.jamesashley.ouija.kit.scene.yawQuat
import com.jamesashley.ouija.room.Basement
import com.jamesashley.ouija.room.Door
import com.jamesashley.ouija.room.Foxfire
import com.jamesashley.ouija.room.Names
import com.jamesashley.ouija.room.Survey
import com.jamesashley.ouija.spell.Candles
import com.jamesashley.ouija.spell.Grimoire
import com.jamesashley.ouija.spell.HandMark
import com.jamesashley.ouija.spell.Ring
import com.jamesashley.ouija.spell.Ritual
import com.jamesashley.ouija.spell.Mandala
import com.jamesashley.ouija.spell.Seal
import com.jamesashley.ouija.spell.Siphon
import com.jamesashley.ouija.spell.SpellTable
import com.jamesashley.ouija.story.Story
import com.jamesashley.ouija.tarot.CardTable
import com.jamesashley.ouija.ui.AnswerPanel
import com.jamesashley.ouija.ui.CaptionPanel
import com.jamesashley.ouija.ui.HeightPanel
import com.jamesashley.ouija.ui.LookPanel
import com.jamesashley.ouija.core.HandLevel
import com.jamesashley.ouija.ui.CardPanel
import com.jamesashley.ouija.ui.CreditsPanel
import com.jamesashley.ouija.ui.TallyPanel
import com.jamesashley.ouija.ui.TitlePanel
import com.jamesashley.ouija.ui.Turns
import com.jamesashley.ouija.ui.Toy
import com.jamesashley.ouija.unseen.Ghosts
import com.jamesashley.ouija.unseen.Stairs
import com.jamesashley.ouija.unseen.Unseen
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.reflect.KClass
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.cos
import kotlin.math.sin

/** The game: the title, then the lessons one after another on the player's own table. */
class Ouija : FuiScene() {
    override val title = "Fun Fun Ouija!"
    override val palette = Toy
    private val said = Turns(CAPTION)
    /** How much nearer than usual her words are, for something that stands close ([com.jamesashley.ouija.acts.Act.clear]). */
    private var nearer = 1f
    /** The same, for the list. */
    private var listed = 1f
    private val spelt = Turns(ANSWER)
    /** The player is on the other side of a mirror. */
    var reversed = false
        private set
    override val panels = listOf(
        Panel(TITLE, 680, 720) { TitlePanel(this) },
        Panel(CAPTION + 0, 640, null, foot = true) { CaptionPanel(said, 0) },
        Panel(CAPTION + 1, 640, null, foot = true) { CaptionPanel(said, 1) },
        Panel(LOOK, 560, 300) { LookPanel(this) },
        Panel(HEIGHT, 560, 580) { HeightPanel(this) },
        Panel(ANSWER + 0, 620, null) { AnswerPanel(this, spelt, 0) },
        Panel(ANSWER + 1, 620, null) { AnswerPanel(this, spelt, 1) },
        Panel(CARD, 380, 490) { CardPanel(this) },
        Panel(TALLY, 340, 400) { TallyPanel(this) },
        Panel(CREDITS, 640, 710) { CreditsPanel(this) },
    )

    private lateinit var table: BoardSet
    private lateinit var koko: Koko
    private lateinit var speech: Speech
    private lateinit var story: Story
    private lateinit var music: Music
    private lateinit var sounds: Sounds
    private lateinit var unseen: Unseen
    private lateinit var breaches: Breaches
    private lateinit var cards: CardTable
    private var drawing = false
    private lateinit var spells: SpellTable
    private lateinit var mark: HandMark
    private var mirror: BlackMirror? = null
    private var door: Door? = null
    /** She is to go by the window as soon as she is done with the door. */
    private var passDue = false
    private var tracing = false
    private lateinit var basement: Basement
    private lateinit var book: Grimoire
    /** Waits for the basement's models before the lesson that needs them goes on. */
    private var loading = false
    /** The cellar is being fetched ahead of its lesson. */
    private var fetching = false
    private var beat = 0L
    private lateinit var ritual: Ritual
    private lateinit var herself: Herself
    private lateinit var atBack: AtBack
    private var throat: Throat? = null
    /** Seconds the thanks have been up; negative: they are not. */
    var credits = -1f
        private set
    /** It has ended this session: her cards are put away. */
    private var over = false
    /** The acts of the later playthroughs. Each is asked about a beat before the game does it itself. */
    private val acts = ArrayList<Act>()
    private lateinit var candles: Candles
    private val casting = Mutex()
    private val stealth = com.jamesashley.ouija.core.Stealth()
    /** The playthrough whose acts are all here. */
    private var cast = 0

    /** Makes the acts that playthrough [run] has and that are not here yet. Those of the others would only hold up the start. */
    private suspend fun cast(run: Int) = casting.withLock {
        fun act(kind: KClass<out Act>, make: () -> Act) = kind to make
        val wanted = when (run) {
            2 -> listOf(act(Seance::class, ::seance), act(Attic::class) { Attic(ctx, table, sounds, around, { gentle }, { p -> unseen.angle(p) }) { koko.turned = true; unseen.clear(); unseen.director.enabled = false } },
                act(Doll::class, ::doll), act(Tentacles::class) { Tentacles(ctx, table, around) { gentle } }, act(Parlor::class) { Parlor(ctx, table, around, { gentle }) { k, v -> story.pact.facts[k] = v } })
            3 -> listOf(act(Seance::class, ::seance), act(Glass::class) { Glass(ctx, table, sounds, around, ghosts, { gentle }) { p -> unseen.angle(p) } },
                act(Behind::class) { Behind(ctx, table, sounds, around, ghosts, { gentle }, { p -> unseen.angle(p) }) { koko.turned = true; unseen.clear(); unseen.director.enabled = false } },
                act(Button::class, ::button))
            4 -> listOf(act(Seance::class, ::seance), act(Chart::class) { Chart(ctx, table, sounds, around, { gentle }) { story.pact.name } }, act(Beyond::class) { Beyond(ctx, table, sounds, around, { gentle }) { koko.turned = true; unseen.clear(); unseen.director.enabled = false } },
                act(Button::class, ::button), act(Doll::class, ::doll))
            5 -> listOf(act(Battle::class) { Battle(ctx, table, sounds, around, ghosts, koko, candles, { gentle }, { story.pact.run }, { p -> unseen.angle(p) }, { id -> story.cry(id) },
                { on -> if (on) { ctx.scope.launch { herself.load() }; herself.come(table.yaw, 0.10f, 2.15f, if (gentle) 0.18f else 0.34f) } else herself.banish() }) { unseen.clear(); unseen.director.enabled = false } }, act(Spiders::class) { Spiders(ctx, around) { gentle } })
            else -> emptyList()
        }
        for ((kind, make) in if (run > 1) wanted + act(Frights::class) { Frights(ctx, table, sounds, around, ghosts, { gentle }) { p -> unseen.angle(p) } } else wanted) if (acts.none { kind.isInstance(it) }) { val a = make(); delay(FRAME); a.make(); if (a is Frights) acts.add(0, a) else acts += a; delay(FRAME) }
        cast = run
        Log.i(Kit.TAG, "acts: playthrough $run has ${wanted.size}, ${acts.size} made")
    }
    private fun doll(): Act = Doll(ctx, table, sounds, around, { gentle }, { p -> unseen.angle(p) }, { story.pact.name }, { story.pact.facts }) { id -> story.knows(id).also { if (it) story.interject(id) } }
    private fun button(): Act = Button(ctx, table, sounds, around, { gentle }) { k, v -> story.pact.facts[k] = v }
    private fun seance(): Act = Seance(ctx, table, sounds, around, candles) { id -> story.interject(id) }
    /** The title is asking who is playing. */
    var asking = false
        private set
    /** Everyone in her book, the last to play first. */
    val names: List<String> get() = story.book.names
    /** Whoever played last, if they have filled a card and not begun the next. */
    val next get() = story.book.latest?.takeIf { it.nextWaits }
    /** Who the player said they are, if they are past the first lesson of a card: they may go on or start it over. */
    var chosen: Pact? = null
        private set
    /** The player says they are [name]. Whoever has nothing to choose plays at once. */
    fun iAm(name: String) {
        if (!onTitle || !titled) return
        val p = story.book[name]?.takeIf { it.midway && it.lesson > 0 }
        if (p == null) pick(name) else { chosen = p; asking = false }
    }
    /** That was somebody else's name. */
    fun notMe() { chosen = null; overAsked = false; asking = true }
    override val savedNames get() = if (::story.isInitialized) names.map { it.ifEmpty { "a player with no name yet" } } else emptyList()
    /** The title is asking whether [chosen]'s card is really to be started over. */
    var overAsked = false
        private set
    fun askOver(on: Boolean) { if (onTitle && titled) overAsked = on && chosen != null }
    /** The card of [chosen], from its first lesson. Everybody else's, and the ones already filled, stay as they are. */
    fun startOver() {
        val p = chosen ?: return
        if (!onTitle || !titled) return
        overAsked = false
        Log.i(Kit.TAG, "story: card ${p.run} is started over from lesson ${p.lesson + 1}")
        p.over(); story.save()
        // For somebody else than who played last, [pick] fetches what is needed.
        if (story.pact === p) ahead(0)
        pick(p.name)
    }
    /** Which card [name] is on. */
    fun cardOf(name: String) = story.book[name]?.run ?: 1
    val player get() = story.pact.name
    val promised get() = story.pact.facts["promise"].orEmpty()
    /** How many lines of her list have been collected. */
    var paid = 0
        private set
    /** Seconds since the card was found signed already; negative: it has not been. */
    var signedAge = -1f
        private set
    val signatures get() = story.pact.signatures
    /** Seconds since the name was crossed out of her book; negative: it has not been. */
    var struckAge = -1f
        private set
    /** Which playthrough this is, and whether it is the one that ends it. */
    val playthrough get() = story.pact.run
    val free get() = story.pact.ended == Pact.FREE
    private lateinit var fox: Foxfire
    private lateinit var siphon: Siphon
    private lateinit var mandala: Mandala
    private lateinit var wall: Names
    /** Seconds since the forgetting began; negative: it has not. */
    private var forgetting = -1f
    /** What plays in place of the lesson's own music. */
    private var tune: String? = null
    private fun bed() = (tune ?: acts.firstNotNullOfOrNull { it.tune } ?: story.lesson?.music)?.takeIf { it in tracks }
    /** Seconds since the last frame, for the hands that play by themselves. */
    private var lastDt = 0f
    /** Seconds until the next lesson starts; 0: none waiting. */
    private var rest = 0f
    private var tracks: Set<String> = emptySet()
    private var onTitle = true
    /** Waits for her greeting before the lesson starts. */
    private var starting = false

    val caption get() = speech.caption
    val answer get() = story.answer
    /** How long the answer will be when it is all spelled. */
    val answerLength get() = maxOf(story.spelling.length, story.answer.length)
    val card get() = story.card
    val stamps get() = story.stampsShown
    /** Seconds since the last stamp went down on the card; negative: none is going down. */
    var stampAge = -1f
        private set
    /** Once she has taken the name, the card no longer shows it. */
    val name get() = if ("your name" in tally) "" else story.pact.name
    val tally get() = story.pact.tally
    /** There is a lesson to go back to. */
    private val started get() = story.pact.lesson > 0 || story.pact.beat > 0
    // Under the title; then lying on the table beside the board, in the table's own plane, so nothing can stand before them.
    private val onTable get() = !onTitle && !looking && !refinding
    override val menuAt get() = if (onTable) table.world(Vector3(table.side * if (acts.any { it.crowded }) 0.49f else 0.39f, 0.004f, if (acts.any { it.crowded }) -0.11f else -0.06f)) else ctx.ahead(0.98f, ctx.eyeHeight - 0.36f)
    override val menuTurn get() = if (onTable) yawQuat(table.yaw) * Quat(X_AXIS, (-PI / 2).toFloat()) else null
    override val menuScale get() = 0.75f
    /** Beside the board they are one small tab, till a head turns to it or a hand comes near; they stay open a while after. */
    private var menuWanted = 0f
    override val menuFolded get() = onTable && menuWanted <= 0f
    private fun wantMenu(dt: Float) {
        val m = menuAt
        val near = unseen.angle(m) < 13f || (0..1).any { k -> ctx.jointPos[k * Joint.N + Joint.tip(0)]?.let { (it - m).len() < 0.17f } == true }
        menuWanted = if (near) 2.5f else menuWanted - dt
    }
    override val quitLabel get() = Pact.quitLabel(story.pact.lesson)
    var gentle = false
        set(v) { field = v; Save.put("set.gentle", v); if (::atBack.isInitialized) soften() }

    private fun soften() { unseen.director.gentle = gentle; unseen.gentle = gentle; around.gentle = gentle; stairs.gentle = gentle; breaches.gentle = gentle; atBack.gentle = gentle }

    private lateinit var ghosts: Ghosts
    private lateinit var around: Around
    private lateinit var seal: Seal
    private lateinit var ring: Ring
    private lateinit var survey: Survey
    private lateinit var stairs: Stairs
    /** The room is being looked over before she speaks. */
    private var looking = false
    /** The salt has begun to turn. */
    private var reddening = false

    private lateinit var saved: Book

    /** The opening alone, so that something happens while everything else is made. */
    override suspend fun prelude() {
        Shaders.BUNDLE = "asset://ouijashaders.bundle"
        ctx.skeleton = true
        gentle = Save.bool("set.gentle")
        tracks = ctx.context.assets.list("audio")?.map { it.substringBeforeLast('.') }?.toSet().orEmpty()
        music = Music(ctx.context)
        sounds = Sounds(ctx)
        saved = Story.openBook()
        Shaders.warm("Puff", "Flow", "Mote")
        fox = Foxfire(ctx, sounds) { p -> if (::unseen.isInitialized) unseen.angle(p) else 180f }
        val last = saved.latest?.facts
        open(brief = last != null && Pact(LinkedHashMap(last)).let { it.lesson > 0 || it.beat > 0 }, fire = last?.get("fire") ?: "abc".random().toString())
    }

    override fun opening(dt: Float) { music.update(dt, tune?.takeIf { it in tracks }, false, false); fox.update(dt) }

    override suspend fun build() {
        // What is read from files comes in beside the shaders, none of it on the main thread.
        val face = ctx.scope.async { BoardSet.picture() }; val backing = ctx.scope.async { CardTable.backing() }
        candles = Candles(); val wax = ctx.scope.launch { candles.load() }
        Shaders.warm("Soft", "Flip", "Flame", "Blood", "Scan", "Edge", "Veins", "Herself", "Water", "Wet", "FlowAdd", "Spark", "Wheel", "Dissolve", "Phosphor")
        // A frame between each, so that the opening goes on moving.
        speech = Speech(ctx.context)
        table = BoardSet(ctx, face.await()); delay(FRAME)
        koko = Koko(ctx.context, table.root).also { k -> k.edge = { table.toEdge(k.at, it) } }
        koko.prefetch("k0"); koko.wear("k0"); delay(FRAME)
        ghosts = Ghosts(ctx); delay(FRAME)
        around = Around(ctx); delay(FRAME)
        unseen = Unseen(ctx, ghosts, around) { if (koko.shown) table.world(koko.at) else null }.also { it.director.enabled = false; it.blind = ctx.flag("still") }
        unseen.stirs = { p -> if (unseen.rule != SightRule.SHY) around.play(listOf("rattle", "voices", "board").random(), p, if (gentle) 0.2f else 0.45f) }
        breaches = Breaches(ctx, ghosts).also { it.scratches = { p -> around.play("nails", p, if (gentle) 0.35f else 0.8f) }; it.cold = { n, p -> around.play(n, p, (if (n == "blow") 0.9f else 0.75f) * if (gentle) 0.5f else 1f) }; it.flickers = { p -> around.play(Haunt.FLICKER, p, if (gentle) 0.3f else 0.7f) } }; delay(FRAME)
        wax.join()
        spells = SpellTable(ctx, table, sounds, candles); delay(FRAME)
        seal = Seal(ctx, table, around); delay(FRAME)
        ring = Ring(ctx, table, around); delay(FRAME)
        survey = Survey(ctx, table, around)
        stairs = Stairs(ctx, ghosts, around, { p -> table.world(Vector3(p.x, ctx.floor + p.y - table.at.y, p.z)) }) { p -> unseen.angle(p) }; delay(FRAME)
        mark = HandMark(ctx)
        basement = Basement(ctx)
        book = Grimoire(ctx, table); delay(FRAME)
        ritual = Ritual(ctx, table, sounds, candles) { p -> unseen.angle(p) < 30f }; ritual.make()
        herself = Herself(ctx, around) { p -> unseen.angle(p) }; delay(FRAME)
        atBack = AtBack(ctx, around, { p -> if (unseen.blind) 180f else unseen.angle(p) }) { table.yaw }; delay(FRAME)
        speech.placed = { id -> around.speak(id) }; speech.hush = { around.hush() }; speech.holdPlaced = { around.holdVoice(it) }
        cards = CardTable(ctx, table, backing.await()) { p -> unseen.angle(p) > 30f }; cards.make()
        siphon = Siphon(ctx); delay(FRAME)
        mandala = Mandala(ctx, table).also { it.throb = { v -> around.play("throb", table.world(Vector3(0f, 0.01f, 0f)), v * (if (speech.speaking) 0.6f else 1f) * (if (gentle) 0.6f else 1f) * (1f - atBack.dark)) } }; delay(FRAME)
        wall = Names(ctx); delay(FRAME)
        soften(); delay(FRAME)
        story = Story(ctx, table, koko, speech, sounds, saved)
        story.began = { l ->
            struckAge = -1f
            unseen.followers = Haunt.unbidden(story.pact.followers, l.beats); unseen.lesson(); unseen.rule = l.rule
            // Each playthrough after the first comes on harder, with its own sounds and things (core's Haunt).
            val run = story.pact.run; unseen.run = run; around.run = run
            unseen.linger = Haunt.linger(run, story.pact.stamps)
            unseen.overhead = { Haunt.overhead(story.pact.lesson, story.pact.facts[Haunt.CAME]?.toIntOrNull()) }
            unseen.came = { story.pact.facts[Haunt.CAME] = story.pact.lesson.toString() }
            unseen.director.left = if (unseen.early) Haunt.few(story.pact.stamps) else null; unseen.director.slow = if (unseen.early) Haunt.EARLY else 1f
            unseen.director.dread = Haunt.dread(run, l.dread); unseen.director.enabled = l.dread > 0f; around.dread = Haunt.dread(run, l.dread)
            val below = l.beats.any { it.what == "cellar" }
            // Down there the walls are not the player's: the window goes in the far one, left of the door.
            breaches.fixed = if (below) table.world(Vector3(-0.90f, ctx.floor + 1.45f - table.at.y, -2.24f)) to table.yaw
                // To look at a hole closely on the emulator (tools/emu/tour_eye.txt): in front of the player, wherever the walls are.
                else if (ctx.flag("nearhole")) Vector3(ctx.eye.x - sin(ctx.yaw) * 1.3f, ctx.eye.y + 0.05f, ctx.eye.z - cos(ctx.yaw) * 1.3f) to ctx.yaw else null
            cards.past = story.pact.facts["past"] ?: "a"
            breaches.guest = l.beats.firstOrNull { it.what == "breach" && it.text("what") == "window" && it.text("who").isNotEmpty() }?.text("who")
            breaches.whose = whose(story.pact.run)
            breaches.prepare(l.beats.filter { it.what == "breach" && Runner.holds(it.text("if"), story.pact.facts) }.map { it.text("what", "eye") })
            spells.clear(); tracing = false; drawing = false; seal.clear(); ring.clear(); stairs.clear(); passDue = false
            mark.growth = if (p0() < 4) 0f else ((p0() - 4) * 0.2f + 0.12f).coerceAtMost(1f)
            if (mirror == null && l.beats.any { it.what == "mirror" }) ghosts.film(2.0f, -27f, wet = true)?.let { f -> mirror = BlackMirror(ctx, around, table, { p -> unseen.angle(p) < 22f }, f) }
            if (l.beats.any { it.what == "draw" }) cards.prepare()
            if (l.beats.any { it.what == "trapdoor" }) {
                loading = true
                ctx.scope.launch { basement.load(); book.load(story.pact.name); basement.settle(table.at, table.yaw); loading = false }
            } else if (below) {
                loading = true
                if (throat == null && l.beats.any { it.what == "ceiling" }) throat = Throat(ctx, table, around).also { it.gentle = gentle }
                ctx.scope.launch {
                    ritual.prepare(); basement.load(); if (l.beats.any { it.what == "herself" || it.text("who") == "koko" }) herself.load(); if (l.beats.any { it.what == "strike" }) atBack.load()
                    if (basement.taken < 0.9f) { basement.settle(table.at, table.yaw); basement.jump() }
                    loading = false
                }
            } else { basement.clear(); book.clear() }
            reddening = false; paid = 0; signedAge = -1f; forgetting = -1f; tune = null; siphon.clear(); wall.clear()
            for (a in acts) a.began(l)
            quitBack()
            // What she will say from behind the chair, there or in the thanks afterwards.
            l.beats.indexOfFirst { it.what == "at_back" || it.what == "herself" }.takeIf { it >= 0 }?.let { i -> around.fetchVoices(l.beats.drop(i).filter { it.kind == "say" }.map { it.what }) }
            // All her clothes are wanted again when it is taken backwards.
            if (l.beats.any { it.what == "forget" }) ctx.scope.launch { for (w in listOf("k4", "k3", "k0")) koko.prefetch(w) }
            ahead(story.pact.lesson + 1)
            ritual.clear(); herself.clear(); throat?.clear(); credits = -1f
        }
        story.beneath = around::beneath
        story.lean = { herself.lean(gentle); atBack.closer(); sounds.play("breath", 1f) }
        story.staging = { b -> when (b.what) { "deck_in" -> !cards.out; "turn" -> cards.changing; "trapdoor", "cellar" -> loading; "small_turn" -> ritual.changing; "pass" -> passDue || breaches.passing; "book", "leaf" -> book.busy; "collect" -> siphon.busy; "forget" -> forgetting >= 0f; "dark" -> atBack.darkening; "strike" -> atBack.striking; else -> acts.any { it.busy(b) } } }
        story.rite = ::rite
        story.autoRite = { b -> when {
            acts.any { it.auto(b, lastDt) } -> {}
            b.what == "draw" -> if (!drawing) cards.fakeTouch() else ctx.fake[1] = null
            b.what == "open" -> book.fakePalm()
            b.what == "press" -> seal.autoplay()
            b.what == "trace" && b.text("shape") == "salt" -> ring.autoplay(lastDt)
            b.what == "wake" || b.what == "hold" -> ritual.autoplay(b.what)
            else -> spells.autoplay(b.what, lastDt)
        } }
        story.stage = ::perform
        story.cued = { what -> when (what) { "seek" -> survey.seek(); "flare" -> survey.flare(); "found" -> throat?.find(); "chains" -> around.haunt("chains", if (gentle) 0.4f else 0.85f); else -> Log.w(Kit.TAG, "story: no cue $what") } }
        story.stamped = { n -> stampAge = 0f; sounds.play("thump", 0.55f, table.world(Vector3(0.48f + apart, 0.20f, -0.16f))); Log.i(Kit.TAG, "story: stamp $n goes down") }
        story.atWork = { ritual.holding || seal.working || ring.working || acts.any { it.atWork } }
        story.ended = { Log.i(Kit.TAG, "story: lesson over"); unseen.director.enabled = false; around.dread = 0f; rest = if (story.has(story.pact.lesson + 1)) 3f else 0.8f }
        // A run with no player may start at any lesson (tools/emu/check_app.sh).
        // Or in any playthrough (run2 to run5), as someone who has played the ones before it.
        if (ctx.flag("autoplay")) {
            val at = (0..8).firstOrNull { ctx.flag("lesson${it + 1}") }; val run = (1..Pact.RUNS).firstOrNull { ctx.flag("run$it") }
            if (run != null || at != null && at > 0) {
                // "jq": somebody whose name has the two letters the poppet once left out.
                val who = if (ctx.flag("jq")) "JACQUES" else "MAY"
                story.book.strike("MAY"); story.book.strike(who); story.choose(null)
                val p = story.pact
                story.book.enter(p, who)
                repeat((run ?: 1) - 1) { p.facts["promise"] = "M"; p.again() }
                // Taken up part way: "beat38" is that beat of it.
                p.lesson = at ?: 0; p.beat = (1..99).firstOrNull { ctx.flag("beat$it") } ?: 0; story.charge(p.lesson); story.save()
            }
        }
        ahead(story.pact.lesson)
    }

    /** The opening, before the title: whole for a new game, its last few seconds for one taken up again. */
    private fun open(brief: Boolean, fire: String) {
        onTitle = true; titled = false; asking = false; overAsked = false; chosen = null; tune = "lullaby"
        fox.begin("Fun Fun Ouija!", fire, brief)
    }
    /** The title may be shown: the opening is over. */
    private var titled = false

    /** What [ahead] is still bringing. */
    private var coming: Job? = null
    /** Seconds the opening has waited since the game was made, and quick frames in a row. */
    private var patience = 0f
    /** A playthrough has just ended: what is on its way for the next may come beside the fires, rather than keep the room empty. */
    private var again = false
    private var calm = 0
    /**
     * Lets the fires of the opening go once nothing heavy goes on beside them: all is made, what the lesson needs has come, and
     * the frames run evenly. On the headset the making held frames for up to half a second, and the fires stumbled.
     */
    private fun release(dt: Float) {
        if (!fox.held) { patience = 0f; calm = 0; return }
        patience += dt
        val here = coming?.isActive != true && ring.painted
        calm = if (here && dt < 0.04f) calm + 1 else 0
        // Never for ever: a slow machine has no quick frames, and a room may be long on its way.
        if (calm < 12 && !(here && patience > 3f) && patience < (if (again) 1.5f else 6f)) return
        Log.i(Kit.TAG, "opening: the fires go %.1f s after all was made%s".format(patience, if (here) "" else ", with things still coming"))
        fox.go()
    }

    /** Whose eye is behind the wall in playthrough [run]. */
    private fun whose(run: Int) = when (run) { 4 -> Eye.Whose.GOAT; 5 -> Eye.Whose.DOG; else -> Eye.Whose.HERS }

    /** Fetches, while nothing waits for it, what lesson [n] will need. */
    private fun ahead(n: Int) { coming = ctx.scope.launch { cast(story.pact.run); story.prefetch(n); if (n == 3) cards.prefetch(); for (a in acts) a.ahead(story.pact.run, n); if (n in 5..7 && story.pact.run == 1 && !basement.ready) { fetching = true; try { delay(150); basement.load(breathes = true); book.load(story.pact.name) } finally { fetching = false } }
        if (n <= 3) Eye.load(whose(story.pact.run))
        if (n in 4..6 || story.pact.run == 4 && n == 1) breaches.load() }
        // Their pictures are many and nothing before the title needs them, so they keep out of the way of the opening.
        ctx.scope.launch { while (onTitle && !titled) delay(100)
        // More of them know the way here with each lesson.
        ghosts.fetch((if (story.pact.run == 3 && n >= 2) listOf("lilith") else emptyList()) +
            // Lesson 2 of the first playthrough calls her by name, before her turn.
            (if (story.pact.run == 1 && n == 1) listOf("bent") else emptyList()) + story.pact.plays.let { p -> FACES.drop(p % FACES.size) + FACES.take(p % FACES.size) }.take(if (story.pact.run > 1) when { n < 1 -> 2; n == 1 -> 4; n == 2 -> 6; else -> FACES.size } else when { n < 1 -> 0; n == 1 -> 2; n == 2 -> 3; else -> FACES.size }) + (if (story.pact.run == 4 && n == 1) listOf(Breaches.BOY) else emptyList()) + (if (n >= 4) listOf("near") else emptyList()) + (if (n >= 6) listOf("steps") else emptyList()) + (if (n >= 1) story.pact.followers else emptyList()) +
            // The three of the Sight; and in each later playthrough one of the others has found the way.
            (if (story.pact.run == 1) (if (n in 2..3) unseen.three else emptyList()) else if (n >= 1) (0..1).map { Haunt.WOMEN[(story.pact.run + it) % Haunt.WOMEN.size] } else emptyList())) } }

    /** Play was pressed. If anyone has played before, she asks whether this is one of them. */
    fun play() {
        if (!onTitle || !titled) return
        if (names.isEmpty()) pick(null) else asking = true
    }

    /** From the title into the lesson [name] had reached, with a word about the time away; null: somebody new. */
    fun pick(name: String?) {
        if (!onTitle || !titled) return
        asking = false; overAsked = false; chosen = null
        val last = story.pact
        story.choose(name)
        // What was fetched at the start was for whoever played last.
        if (story.pact !== last) ahead(story.pact.lesson)
        onTitle = false; starting = true; over = false
        fox.scatter(); tune = null; koko.shown = false
        koko.at = Vector3(-0.17f, 0f, -0.30f)
        looking = true
        survey.begin()
    }

    /** What the player is asked to do so that their table is found, and whether they may go without. */
    val hint get() = if (looking || refinding) survey.hint else null
    val stuck get() = (looking || refinding) && survey.stuck
    fun noTable() { if (looking || refinding) survey.giveUp() }

    // The table's height, put right by the player. The game stands still meanwhile, as it does behind the menu.
    override val extraLabel get() = if (onTable && !adjusting) "Table height" else null
    override fun extra() { if (onTable && !adjusting) { adjusting = true; measuring = false; measured = false; survey.mark(); Log.i(Kit.TAG, "height: open") } }
    var adjusting = false
        private set
    /** A hand laid on the table is being waited for; and it has been read. */
    var measuring = false
        private set
    var measured = false
        private set
    /** The table is being looked for again, in the middle of things. */
    private var refinding = false
    private val palms = List(2) { HandLevel() }
    val laid get() = palms.maxOf { it.progress }
    val handsSeen get() = ctx.handsLive || ctx.faking
    val lifted get() = if (table.real) table.lift else 0f
    /** A place that was built round the table cannot follow it elsewhere. */
    val canRefind get() = story.pact.lesson <= 4 && basement.taken <= 0f && !basement.trapOut
    fun nudge(d: Float) { if (adjusting) { measured = false; measuring = false; table.raise(d); survey.mark() } }
    fun measure() { if (adjusting) { measuring = true; placing = false; measured = false; for (p in palms) p.clear() } }
    /** The hand waited for says where the board goes as well as how high: the scan may be wrong, and it will be wrong again. */
    var placing = false
        private set
    fun placeByHand() { if (adjusting && canRefind) { measure(); placing = true } }
    fun heightDone() { adjusting = false; measuring = false; survey.clear() }
    fun refind() { if (adjusting && canRefind) { heightDone(); refinding = true; survey.begin(anew = true) } }

    /** While the height is being set, or the table looked for again, only that goes on. True if it is. */
    private fun setting(dt: Float): Boolean {
        if (!adjusting && !refinding) { ctx.show(HEIGHT, null); return false }
        for (p in listOf(TALLY, CARD)) ctx.show(p, null)
        said.hide(ctx); spelt.hide(ctx)
        music.update(dt, bed(), true, false)
        if (refinding) {
            survey.update(dt)
            if (!survey.running) { refinding = false; if (table.real) story.pact.facts["table"] = "1" else story.pact.facts.remove("table") }
        } else if (measuring) for (k in 0..1) {
            val tips = (0..3).mapNotNull { ctx.jointPos[k * Joint.N + Joint.tip(it)] }
            if (tips.size < 4) { palms[k].clear(); continue }
            val y = palms[k].update(dt, tips.map { it.y }, P2(tips[1].x, tips[1].z), table.at.y) ?: continue
            Log.i(Kit.TAG, "height: the hand lies at %.3f, the table was at %.3f".format(y, table.at.y))
            measuring = false
            if (placing) {
                table.put(Vector3(tips.map { it.x }.average().toFloat(), y, tips.map { it.z }.average().toFloat()))
                story.pact.facts["table"] = "1"
            } else table.raise(y - table.at.y)
            survey.mark(); measured = true
            break
        }
        ctx.show(LOOK, lead(dt))
        ctx.show(HEIGHT, if (adjusting) table.world(Vector3(0.10f, 0.36f, -0.44f)) else null, 0.85f)
        return true
    }

    /** Where the request hangs: it starts before the eyes and sinks to where a table would be, and they follow it. */
    private var lead = Vector3(0f, 0f, 0f)
    private var leadAge = 0f
    private fun lead(dt: Float): Vector3? {
        if (hint == null) { leadAge = 0f; return null }
        val k = smooth((leadAge - 0.9f) / 1.8f)
        val d = 0.85f - 0.20f * k
        val to = Vector3(ctx.eye.x - sin(ctx.yaw) * d, ctx.eye.y - 0.04f - 0.34f * k, ctx.eye.z - cos(ctx.yaw) * d)
        lead = if (leadAge == 0f) to else lead + (to - lead) * (dt * 4f).coerceAtMost(1f)
        leadAge += dt
        return lead
    }

    /** The table is found, or given up: she comes. */
    private fun found() {
        looking = false
        // Her first lines depend on whether there was a real one to find.
        if (table.real) story.pact.facts["table"] = "1" else story.pact.facts.remove("table")
        story.greeting()?.let { koko.shown = true; story.say(it) }
    }

    /** The beats that change the room. */
    private fun perform(b: Beat) {
        // Each of these has the room to itself.
        if (b.what in ALONE) unseen.clear()
        // Whoever claps has the coin: lift the hand, and there is nothing under it.
        if (b.what == "clap") spells.coinGone()
        if (acts.any { it.perform(b) }) return
        when (b.what) {
            "unseen" -> if (ctx.flag("witch")) { unseen.gaze = null; unseen.bring(Haunt.ABOVE) } else unseen.bring(b.text("kind"), b.num("aside").takeIf { it != 0f })
            // A sound of the room, at its place, as the script wants it now: loud enough to be heard over her.
            "haunt" -> around.haunt(b.text("what"), if (gentle) 0.5f else 0.9f)
            "breach" -> { val k = b.text("what", "eye"); breaches.open(k); if (breaches.staged) unseen.clear(); sounds.play("crack", if (gentle) 0.35f else if (k == "window") 0.5f else 0.8f, breaches.at(k)) }
            "breach_close" -> breaches.close()
            // The boy at the window: what he says, and what comes of the answer.
            "plead" -> breaches.at("window")?.let { around.play("letin${b.num("n", 1f).toInt()}", it, if (gentle) 0.6f else 1f) }
            "let_in" -> {
                val from = breaches.at("window")
                breaches.letIn()
                if (from != null) around.play("nails", from, if (gentle) 0.3f else 0.9f)
                ctx.scope.launch {
                    delay(2200)
                    // He thanks them from right behind the chair.
                    val h = ctx.yaw + PI.toFloat()
                    around.play("thanks", Vector3(ctx.eye.x - sin(h) * 0.45f, ctx.eye.y - 0.1f, ctx.eye.z - cos(h) * 0.45f), if (gentle) 0.5f else 1f)
                }
            }
            "turn_away" -> breaches.turnAway()
            "knock" -> sounds.play("knock", 0.8f, breaches.at())
            "whisper" -> sounds.play("whisper", 0.5f)
            "candle" -> spells.candleIn()
            "coin" -> { if (table.shown) table.planchette.aside(); spells.coinIn() }
            "mirror" -> mirror?.show()
            "mirror_dip" -> mirror?.ask()
            "mirror_out" -> mirror?.hide()
            "spells_out" -> spells.clear()
            "owe" -> { story.pact.owe(b.text("what")); mark.growth = (mark.growth + 0.05f).coerceAtMost(1f); sounds.play("whisper", 0.25f) }
            "thump" -> sounds.play("thump", 0.9f, basement.trap(table.at, table.yaw))
            // Taken up at this lesson the models may still be on their way, and settling them shuts it again.
            "trapdoor" -> ctx.scope.launch { while (loading) delay(50); basement.openTrap(); sounds.play("creak", 0.9f, basement.trap(table.at, table.yaw)) }
            "punch" -> { basement.take(b.num("to")); sounds.play("stone", 0.8f) }
            "book" -> { book.rise(); sounds.play("whisper", 0.4f) }
            "leaf" -> { book.turn(); sounds.play("page", 0.8f) }
            "knock_door" -> sounds.play("knock", 1f, table.world(Vector3(0.55f, 0.35f, -2.2f)))
            "cellar" -> {}
            "book_away" -> book.clear()
            "points" -> ritual.candlesIn()
            "call" -> { mandala.answer(); ritual.call(); sounds.play("thump", 0.8f) }
            "small_turn" -> ritual.turnSmall()
            "door" -> { breaches.shift(); if (door == null) door = basement.door(around); door?.let { it.gentle = gentle; it.begin(Breaches.SHIFT + 0.2f) } }
            // Once the door is quiet she goes by the window, to the stairs.
            "pass" -> passDue = true
            "climb" -> { passDue = false; door?.clear(); mandala.answer(); ritual.spend(); breaches.climb(); unseen.rule = SightRule.STALK; unseen.clear(); stairs.begin(); sounds.play("breath", 0.7f, breaches.at("window")) }
            "ceiling" -> { mandala.answer(); ritual.spend(); throat?.open(table.world(Vector3(0f, 0f, -0.75f)), 2.32f, table.yaw); sounds.play("tear", if (gentle) 0.5f else 1f) }
            "ceiling_close" -> { throat?.close(); sounds.play("stone", 0.7f) }
            "snuff" -> ritual.snuff()
            "circle" -> ring.recall()
            "triangle" -> { ritual.drawTriangle(); reddening = true; sounds.play("breath", 0.6f) }
            // From here there is only her: nobody else stands in the way.
            "koko_turn" -> { koko.turned = true; unseen.clear(); unseen.director.enabled = false }
            "koko_fall" -> { koko.fallen = true; sounds.play("page", 0.9f) }
            "herself" -> { herIs(); sounds.play("breath", 0.9f) }
            "nearer" -> { herself.nearer(); atBack.closer(); sounds.play("breath", 1f) }
            // From here she is behind the chair and nothing else makes a sound: whatever is heard, it is her.
            "at_back" -> standBehind()
            "back_off" -> quitBack()
            "dark" -> { tune = ""; around.dread = 0f; ritual.snuff(); atBack.darken(); herself.loom(gentle) }
            "strike" -> { koko.shown = false; reddening = false; ring.clear(); ritual.clear(); siphon.clear(); herself.clear(); atBack.strike() }
            "banish" -> { herself.banish(); ritual.clear(); ring.clear(); unseen.clear(); sounds.play("tear", if (gentle) 0.4f else 0.8f) }
            "collect" -> { val n = b.num("n").toInt(); paid = n; siphon.begin(); herself.haul(gentle); atBack.closer(); mark.growth = 1f; sounds.play("breath", 0.7f); sounds.play("whisper", 0.4f) }
            "forget" -> { forgetting = 0f; undone = 0; siphon.undo(); sounds.play("rewind", 1f) }
            "signed" -> { signedAge = 0f; sounds.play("page", 0.7f) }
            "names" -> { wall.show(story.pact.name, story.pact.signatures); sounds.play("flame", 0.8f); around.play("scratch", Vector3(ctx.eye.x, ctx.eye.y, ctx.eye.z + 1.5f), if (gentle) 0.3f else 0.7f) }
            "strike_name" -> { struckAge = 0f; around.play("scratch", table.world(Vector3(0.48f + apart, 0.20f, -0.16f)), 0.8f); sounds.play("page", 0.6f) }
            "signed_out" -> { signedAge = -1f; wall.out() }
            "end" -> { over = true; around.dread = 0f; ring.clear(); stairs.clear(); story.pact.ended = if (b.flag("free")) Pact.FREE else Pact.PROMISED; herself.clear(); ritual.clear(); unseen.clear(); story.save() }
            "credits" -> credits = 0f
            "credits_out" -> credits = -1f
            "mark" -> mark.growth = maxOf(mark.growth, 0.12f)
            "deck_in" -> cards.deckIn()
            "cards_out" -> cards.deckOut()
            "spread" -> cards.spread(b.text("what"))
            "turn" -> cards.turn()
            "gather" -> cards.gather()
            "sight" -> {
                story.pact.facts["sight"] = "1"
                unseen.clear(); unseen.rule = SightRule.SEEN; unseen.gaze = null; unseen.director.left = null; unseen.director.slow = 1f
                sounds.play("whisper", 0.6f)
                unseen.sight()
            }
            else -> Log.w(Kit.TAG, "game: nothing does $b")
        }
    }

    /** A lesson taken up part way is being set out again, and waits until it is. */
    private var restoring = false
    /** Puts back, without a sound, what [standing] had left before the player when the lesson was left. */
    private fun restore(standing: List<Beat>) {
        if (standing.isEmpty()) return
        restoring = true
        ctx.scope.launch {
            // The rooms and the book may still be on their way, and settling them would shut them again.
            var waited = 0
            while ((loading || acts.any { it.fetching }) && waited < 20_000) { delay(50); waited += 50 }
            sounds.muted = true; around.muted = true
            try {
                val leaves = standing.count { it.what == "leaf" }; val opened = standing.any { it.kind == "rite" && it.what == "open" }
                for (b in standing) runCatching { if (b.what == "book") book.lie(opened, leaves) else if (acts.none { it.redo(b) }) redo(b) }.onFailure { Log.w(Kit.TAG, "story: could not put back $b", it) }
            } finally { sounds.muted = false; around.muted = false; restoring = false }
            Log.i(Kit.TAG, "story: put back ${standing.joinToString(" ") { it.what }} after $waited ms")
        }
    }
    private fun redo(b: Beat) {
        when (b.what) {
            "deck_in", "spread", "draw", "turn" -> cards.redo(b.what, b.text("what", b.text("spread")).ifEmpty { "three" })
            "sight" -> { unseen.rule = SightRule.SEEN; unseen.gaze = null; unseen.director.left = null; unseen.director.slow = 1f }
            "candle", "light", "coin", "pull" -> spells.redo(b.what, story.pact.name)
            "trace" -> when (b.text("shape")) { "salt" -> ring.recall(); "seal" -> spells.redo("seal", story.pact.name) }
            "circle" -> ring.recall()
            "mirror" -> mirror?.show()
            "breach" -> breaches.open(b.text("what", "eye"))
            "flick" -> breaches.drive()
            "trapdoor" -> basement.openTrap()
            "punch" -> basement.jump(b.num("to"))
            "points", "wake", "call", "small_turn" -> ritual.redo(b.what)
            "climb" -> unseen.rule = SightRule.STALK
            "ceiling" -> throat?.open(table.world(Vector3(0f, 0f, -0.75f)), 2.32f, table.yaw)
            "triangle" -> { ritual.drawTriangle(); reddening = true }
            "collect" -> { paid = b.num("n").toInt(); mark.growth = 1f }
            "mark" -> mark.growth = maxOf(mark.growth, 0.12f)
        }
    }

    /** The things done with the hands, other than at the board. True when done. */
    private fun rite(b: Beat, dt: Float): Boolean = acts.firstNotNullOfOrNull { it.rite(b, dt) } ?: when (b.what) {
        "draw" -> {
            if (!drawing) { if (cards.touched()) { if (cards.draw() == null) true else { drawing = true; sounds.play("card", 0.7f); false } } else false }
            else if (cards.busy) false else { drawing = false; true }
        }
        "press" -> seal.pressed(dt)
        "trace" -> if (b.text("shape") == "salt") {
            if (!tracing) { tracing = true; ring.begin() }
            ring.poured().also { if (it) tracing = false }
        } else {
            if (!tracing) { tracing = true; spells.draw(b.text("shape"), story.pact.name) }
            spells.traced().also { if (it) tracing = false }
        }
        "light" -> spells.light(dt)
        "open" -> book.opened(dt)
        "wake" -> ritual.wake(dt)
        "hold" -> ritual.hold(dt, b.num("seconds", 6f))
        "pull" -> spells.pull(dt)
        "flick" -> spells.flicked().also { if (it) { breaches.drive(); sounds.play("whisper", 0.5f, breaches.at("window")) } }
        else -> { Log.w(Kit.TAG, "game: no such rite $b"); true }
    }

    /** What was wearing the paper stands before the player, in the dark of its own making, and is all that is heard. */
    /** The line being said while the fox stands there, and where it is written. */
    private var spoken: Pair<String, Vector3>? = null
    /** Nearer than she ever comes (her snout is 0.75 m off when she has taken everything), under her face and to its right; it keeps its place while a line lasts. */
    private fun before(): Vector3 {
        val line = caption.orEmpty()
        spoken?.let { if (it.first == line) return it.second }
        val h = table.yaw - 0.10f
        return Vector3(ctx.eye.x - sin(h) * 0.60f, ctx.eye.y - 0.29f, ctx.eye.z - cos(h) * 0.60f).also { spoken = line to it }
    }

    private fun herIs() { around.dread = 0f; around.voice = { herself.mouth ?: atBack.voice }; herself.come(table.yaw, 0.30f, 1.95f) }
    private fun standBehind() { around.dread = 0f; around.voice = { atBack.voice }; atBack.begin() }
    private fun quitBack() { around.voice = null; atBack.clear(); basement.light = 1f; table.light = 1f }

    private fun p0() = story.pact.lesson
    private var undone = 0

    /** Everything that was done is taken back, last thing first, until there is a toy on a table. */
    private fun forget(dt: Float) {
        if (forgetting < 0f) return
        forgetting += dt
        fun at(n: Int, s: Float, act: () -> Unit) { if (undone == n && forgetting > s) { undone++; act() } }
        fun wear(act: Int, name: String, tall: Float) { koko.act = act; koko.wear(name, tall); koko.at = Vector3(-0.17f, 0f, -0.30f); koko.face = "happy"; koko.shown = true; sounds.play("page", 0.8f) }
        at(0, 0.6f) { herself.banish(); atBack.leave(); around.voice = null; paid = 0 }
        at(1, 2.2f) { reddening = false; mark.growth = 0f; ring.stain = 0f; tune = "windup" }
        at(2, 3.4f) { ring.clear(); ritual.clear(); wear(5, "k5", 0.55f) }
        at(3, 4.6f) { basement.take(0f); sounds.play("stone", 0.8f) }
        at(4, 5.6f) { wear(4, "k4", 0.48f) }
        at(5, 7.4f) { wear(3, "k3", 0.46f) }
        at(6, 9.2f) { wear(0, "k0", 0.34f); tune = "toybox"; sounds.play("bell", 0.5f) }
        at(7, 11.5f) { koko.shown = false; forgetting = -1f }
    }

    private fun next() {
        val n = story.pact.lesson + 1
        if (story.has(n)) story.begin(n) else { koko.shown = false; breaches.clear(); unseen.clear(); cards.deckOut(); basement.clear(); book.clear(); table.shown = false; ritual.clear(); spells.clear(); herself.clear(); throat?.clear(); seal.clear(); ring.clear(); stairs.clear(); around.dread = 0f; credits = -1f
            siphon.clear(); wall.clear(); quitBack(); for (a in acts) a.clear(); signedAge = -1f; mark.growth = 0f
            // Played again, it is the first time again. It has not forgotten; it only says so.
            if (story.pact.ended.isNotEmpty()) story.finish()
            // They have just seen the end of one: the fires only gather, and the next card is there.
            again = true; ahead(0); open(brief = true, fire = story.pact.facts["fire"] ?: "a") }
    }

    // Koko stops mid-word for the menu too; the music stops only when the game is out of sight.
    override fun paused(on: Boolean) { speech.hold(on); music.hide(on && com.jamesashley.ouija.kit.Kit.hidden) }

    override fun update(dt: Float) {
        // How long the picture stood still, for the log.
        val now = System.nanoTime(); if (beat != 0L && now - beat > 250_000_000L) Log.i(Kit.TAG, "stood still for ${(now - beat) / 1_000_000} ms"); beat = now
        if (setting(dt)) return
        stealth.update(dt, ctx.face.x, ctx.face.y, ctx.face.z); ctx.slow = stealth.slow
        unseen.still = loading || fetching || basement.coming || acts.any { it.fetching }
        if (onTable) wantMenu(dt)
        music.update(dt, bed(), speech.speaking || acts.any { it.over }, false)
        val eye = table.local(ctx.eye)
        koko.flame = ritual.flame(koko.at) ?: if (spells.burn > 0f) spells.flame else null
        koko.flameK = maxOf(ritual.glowing, spells.burn)
        koko.update(dt, atan2(eye.x - koko.at.x, eye.z - koko.at.z))
        // A hand on its way to do something is not hurried.
        for (k in 0..1) ctx.jointPos[k * Joint.N + Joint.tip(1)]?.let { story.patience.stir(k, it.x, it.y, it.z) }
        if (!restoring) story.update(dt)
        unseen.indoors = Haunt.indoors(story.pact.run, story.pact.lesson); unseen.drifting = basement.taken > 0.5f; unseen.hushed = speech.speaking; unseen.upstaged = (door?.busy == true || breaches.staged) || acts.any { it is Spiders && it.on || it is Tentacles && it.on || it is Frights && it.showing }
        unseen.within = acts.firstNotNullOfOrNull { it.within } ?: if (basement.taken > 0.5f) 2.1f else 4f
        table.cover(acts.any { it.hides } || basement.taken > 0.06f, dt)
        unseen.update(dt)
        if (passDue && door?.quiet != false) {
            passDue = false
            if (breaches.pass()) breaches.beside(1.3f)?.let { a -> breaches.beside(-1.3f)?.let { b -> around.play("steps", a, if (gentle) 0.5f else 1f, b) } }
        }
        breaches.update(dt)
        cards.update(dt)
        spells.update(dt)
        mark.update(dt)
        basement.update(dt)
        book.update(dt)
        ritual.update(dt)
        spells.heat = ritual.power
        mandala.on = basement.taken > 0.9f; spells.alight = mandala.on; mandala.gentle = gentle
        mandala.update(dt, spells.drawn, spells.tip, ritual.power, ritual.holding)
        herself.board = table.shown; herself.talking = speech.speaking; herself.loud = speech.level(); herself.update(dt)
        atBack.update(dt, speech.speaking); ((1f - atBack.dark) * herself.room).let { basement.light = it; table.light = it; ring.light = it }
        seal.update(dt)
        if (reddening) ring.stain = (ring.stain + dt / 6f).coerceAtMost(1f)
        ring.update(dt)
        stairs.update(dt)
        survey.update(dt)
        around.early = unseen.early; around.share = Haunt.share(story.pact.run, story.pact.stamps); around.update(dt, speech.speaking)
        release(dt); fox.update(dt); forget(dt); (herself.mouth ?: acts.firstNotNullOfOrNull { it.mouth }).let { m -> if (m == null && atBack.here) siphon.update(dt, atBack.mouth(-1f), atBack.mouth(1f)) else siphon.update(dt, m) }; wall.update(dt)
        for (a in acts) a.update(dt)
        if (signedAge >= 0f) signedAge += dt
        if (stampAge >= 0f) { stampAge += dt; if (stampAge > 2f) stampAge = -1f }
        if (struckAge >= 0f) struckAge += dt
        if (onTitle && !titled && fox.done) { titled = true; Log.i(Kit.TAG, "title: ${next?.let { "card ${it.run} waits" } ?: "shown"}") }
        if (looking && !survey.running) found()
        throat?.update(dt)
        if (credits >= 0f) credits += dt
        door?.update(dt)
        mirror?.update(dt)
        if (rest > 0f) { rest -= dt; if (rest <= 0f) next() }
        if (starting && !looking && !speech.speaking && cast == story.pact.run) {
            starting = false
            val p = story.pact
            story.begin(p.lesson, p.beat)
            // The board and the guide are put out again when a lesson is taken up part way, as the lesson had left them:
            // one that put the board away (the cards, the spells) must not bring it back.
            if (p.beat > 0) {
                val (board, her) = story.setOut()
                koko.shown = her ?: true; // Where the lesson has not said, it is as the one before left it: out in the first three, away ever after.
                table.shown = board ?: (p.lesson in 1..2)
                if (story.before()) { koko.turned = true; koko.fallen = true; unseen.director.enabled = false; herIs() }
                if (story.behind()) { koko.turned = true; koko.fallen = true; unseen.director.enabled = false; standBehind() }
                restore(story.standing())
                Log.i(Kit.TAG, "story: taken up at beat ${p.beat}, board ${if (table.shown) "out" else "away"}")
            }
        }
        ctx.show(TITLE, if (onTitle && titled) ctx.ahead(1.0f, ctx.eyeHeight + 0.02f) else null)
        ctx.show(LOOK, lead(dt))
        val under = if (herself.here && caption != null && credits < 0f) before() else null
        if (under == null) spoken = null
        if (under != null) said.show(ctx, dt, caption, under, 0.65f)
        else if (credits >= 0f) said.show(ctx, dt, caption, ctx.ahead(1.15f, ctx.eyeHeight + 0.30f))
        // Nearer than she stands (z -0.30), and smaller for it: behind her, her tails lie over the words.
        else {
            val p = table.world(Vector3(0.12f, if (acts.any { it.tall }) 0.56f else 0.35f, -0.236f))
            // Brought nearer along the line of sight and smaller by as much, it looks the same.
            val k = acts.minOfOrNull { it.clear(p) } ?: 1f; val e = ctx.eye; nearer = ease(nearer, k, dt, 0.25f)
            said.show(ctx, dt, caption, Vector3(e.x + (p.x - e.x) * nearer, e.y + (p.y - e.y) * nearer, e.z + (p.z - e.z) * nearer), 0.8f * nearer)
        }
        spelt.show(ctx, dt, answer, if (answer.isNotEmpty()) table.world(Vector3(0.10f, 0.12f, -0.27f)) else null)
        ctx.show(CREDITS, if (credits >= 0f) ctx.ahead(1.15f, ctx.eyeHeight - 0.03f) else null)
        reversed = !onTitle && acts.any { it.reversed }; table.reversed = reversed
        apart = ease(apart, if (acts.any { it.lined }) 0.12f else 0f, dt, 0.4f)
        // On the mirror's own side it keeps clear of the glass, as her words do.
        val list = table.world(Vector3((-0.50f - apart) * (if (reversed) -1f else 1f), 0.20f, -0.14f))
        listed = ease(listed, if (reversed) acts.minOfOrNull { it.clear(list) } ?: 1f else 1f, dt, 0.25f)
        val from = ctx.eye
        ctx.show(TALLY, if (tally.isNotEmpty() && !onTitle && !over && !basement.trapOut) Vector3(from.x + (list.x - from.x) * listed, from.y + (list.y - from.y) * listed, from.z + (list.z - from.z) * listed) else null, 0.7f * listed)
        ctx.show(CARD, if ((card && !over || signedAge >= 0f || struckAge >= 0f && !over) && !onTitle) table.world(Vector3((0.48f + apart) * (if (reversed) -1f else 1f), 0.20f, -0.16f)) else null, 0.7f)
    }

    override fun dragStart(e: Entity) = !adjusting && !refinding && (seal.pinch(e) || acts.any { it.pinch(e) } || cards.pinch(e) || spells.pinch(e) || ritual.pinch(e) || book.pinch(e) || table.dragStart(e))
    override fun dragBy(d: Vector3) { if (!spells.dragBy(d)) table.dragBy(d) }
    override fun dragEnd() { spells.dragEnd(); table.dragEnd() }

    private var wait = 0f
    /** How much further out the list and the card hang, for the candles. */
    private var apart = 0f
    /** The emulator sets the table's height once, every way there is (tools/emu/height.sh). */
    private var tried = -1f
    private var aim = Vector3(0f, 0f, 0f)
    private fun tryHeight(dt: Float): Boolean {
        if (tried < 0f) { if (!table.shown || !onTable || !ctx.flag("height")) return false; tried = 0f; extra(); return true }
        if (tried > 900f) return refinding
        val was = tried; tried += dt
        fun at(s: Float) = was < s && tried >= s
        if (at(6f)) repeat(4) { nudge(0.005f) }
        if (at(10f)) measure()
        if (tried > 14f && measuring) ctx.fake[1] = com.jamesashley.ouija.kit.platform.FakePose.open(table.world(Vector3(0.12f, 0.03f, 0.10f))).also { it.yaw = table.yaw }
        if (measured) ctx.fake[1] = null
        if (at(20f)) { ctx.fake[1] = null; aim = table.world(Vector3(0.20f, 0.03f, 0.06f)); placeByHand() }
        if (tried > 23f && measuring) ctx.fake[1] = com.jamesashley.ouija.kit.platform.FakePose.open(aim).also { it.yaw = table.yaw }
        if (at(36f)) { ctx.fake[1] = null; refind(); Log.i(Kit.TAG, "height: looking again"); tried = 1000f }
        return true
    }
    override fun autoplay(t: Float, dt: Float) {
        lastDt = dt
        // "Erase all saves" from the menu, by the emulator (tools/emu/names.sh): the question stands there long enough for a picture. The game stops behind the menu, so the answer does not wait for it.
        if (t > 20f && ctx.flag("restart")) {
            java.io.File(ctx.context.getExternalFilesDir(null), "restart").delete(); Log.i(Kit.TAG, "autoplay: erase, asked"); ctx.askErase()
            ctx.scope.launch { delay(9000); Log.i(Kit.TAG, "autoplay: erase, done"); ctx.restart() }
            return
        }
        if (stuck && ctx.flag("autoplay")) { Log.i(Kit.TAG, "autoplay: no table"); noTable() }
        if (tryHeight(dt)) return
        if (onTitle && titled) wait += dt else wait = 0f
        // Long enough on the title after an ending for a picture of it.
        // "over": the card is started over, slowly enough for a picture of each step.
        if (ctx.flag("over") && names.isNotEmpty() && onTitle && titled) {
            if (wait > 9f) {
                wait = 0f
                val did = if (overAsked) { startOver(); "done" } else if (chosen != null) { askOver(true); "asked" } else if (asking) { iAm(names.first()); "named" } else { play(); "played" }
                Log.i(Kit.TAG, "autoplay: start over, $did")
            }
            return
        }
        if (wait > if (next != null) 10f else 4f) { Log.i(Kit.TAG, "autoplay: step 0"); wait = 0f; if (asking) pick(if (ctx.flag("new")) null else names.first()) else play() }
        // Looks well aside for part of the time, so that what hides from the eyes comes into the picture.
        unseen.gaze = if (unseen.rule == SightRule.SHY && t % 20f < 13f) ctx.look.let { l -> Vector3(l.x * 0.26f - l.z * 0.97f, l.y, l.x * 0.97f + l.z * 0.26f) } else null
        story.autoplay()
    }

    override fun wiped() { if (::story.isInitialized) story.wiped = true }

    override fun dispose() {
        if (::story.isInitialized && started) story.save()
        if (::speech.isInitialized) speech.stop()
        if (::music.isInitialized) music.stop()
        if (::sounds.isInitialized) sounds.quiet()
        if (::around.isInitialized) around.quiet()
    }

    private companion object {
        /** The filmed figures, in the order they are let in. */
        val ALONE = setOf("spiders", "tentacles", "corner", "sheet", "boy", "dims", "walker", "cling", "doll_sit", "gardener", "snips", "squat")
        val FACES = listOf("veil", "old", Haunt.ABOVE, "tall", "bent", "crawl", "creep", "shroud", "sit")
        /** Milliseconds between the parts of [build]. */
        const val FRAME = 20L
        const val TITLE = "title"
        const val CAPTION = "caption"
        const val LOOK = "look"
        const val HEIGHT = "height"
        const val ANSWER = "answer"
        const val CARD = "card"
        const val TALLY = "tally"
        const val CREDITS = "credits"
    }
}
