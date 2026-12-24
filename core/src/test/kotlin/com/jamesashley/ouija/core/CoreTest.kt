package com.jamesashley.ouija.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.random.Random

class CoreTest {
    private val dt = 1f / 60

    @Test fun aFullCardLeadsToTheNext() {
        val p = Pact(); p.name = "MAY"
        assertFalse(p.nextWaits)
        for (n in 1 until Pact.RUNS) { p.ended = Pact.PROMISED; p.again(); assertTrue(p.nextWaits); assertEquals(n + 1, p.run) }
        // Begun, it no longer has to be offered.
        p.beat = 3
        assertFalse(p.nextWaits)
    }

    /** Plays [seconds] with the hand resting on the planchette (or lifted) and returns the glyphs named. */
    private fun Planchette.follow(seconds: Float, lifted: Boolean = false): String {
        val out = StringBuilder()
        repeat((seconds / dt).toInt()) { update(dt, if (lifted) null else pos, 0.01f)?.let { g -> out.append(g) } }
        return out.toString()
    }

    @Test fun everyGlyphIsOnTheBoardAndApart() {
        assertEquals(26 + 10 + 3, Board.glyphs.size)
        val l = Board.glyphs.entries.toList()
        for (a in l) {
            assertTrue(a.key, abs(a.value.x) < Board.W / 2 && abs(a.value.y) < Board.H / 2)
            for (b in l) if (a.key != b.key) assertTrue("${a.key} ${b.key}", a.value.dist(b.value) > 0.032f)
        }
        assertNull("home names nothing", Board.at(Board.HOME))
    }

    @Test fun spellsOnlyWhileTouched() {
        val p = Planchette()
        p.spell("HELLO")
        assertEquals("", p.follow(5f, lifted = true))
        assertEquals(Board.HOME, p.pos)
        assertEquals("HELLO", p.follow(25f))
        assertFalse(p.busy)
    }

    @Test fun wholeWordsAndSpaces() {
        assertEquals(listOf("YES"), Board.spell("yes"))
        assertEquals(listOf("I", "T", "I", "S"), Board.spell("It is!"))
        val p = Planchette()
        p.spell("GOODBYE")
        assertEquals("GOODBYE", p.follow(6f))
    }

    @Test fun contactHasHysteresisAndGrace() {
        val p = Planchette()
        p.spell("A")
        p.update(dt, p.pos + P2(0.07f, 0f), 0.01f)
        assertFalse("too far to take hold", p.touching)
        p.update(dt, p.pos, 0.06f)
        assertFalse("too high to take hold", p.touching)
        p.update(dt, p.pos, 0.01f)
        assertTrue(p.touching)
        p.update(dt, p.pos + P2(0.07f, 0f), 0.06f)
        assertTrue("stays on out to the larger reach", p.touching)
        repeat(5) { p.update(dt, null, 0f) }
        assertTrue("a dropout is forgiven", p.touching)
        repeat(20) { p.update(dt, null, 0f) }
        assertFalse(p.touching)
        assertEquals(1, p.broken)
    }

    @Test fun steeringPicksByResting() {
        val p = Planchette()
        p.steer()
        var got = ""
        for (c in "MAY") {
            val g = Board.glyphs.getValue(c.toString())
            repeat(400) {
                val d = g - p.pos
                p.update(dt, p.pos + if (d.len > 0.04f) d * (0.04f / d.len) else d, 0.01f)?.let { got += it }
            }
        }
        assertEquals("each letter once, however long it stays", "MAY", got)
    }

    @Test fun withoutInfluenceItGoesWhereItLikes() {
        val p = Planchette()
        p.steer()
        p.influence = 0f
        p.lure = Board.glyphs.getValue("NO")
        var got: String? = null
        repeat(400) { p.update(dt, p.pos + P2(-0.03f, 0f), 0.01f)?.let { got = it } }
        assertEquals("NO", got)
    }

    @Test fun figureEightAndCountdownFinish() {
        val p = Planchette()
        p.eight(1)
        p.countdown()
        assertEquals("9876543210", p.follow(60f))
    }

    @Test fun shyThingsCannotBeLookedAt() {
        val a = Apparition("doll", SightRule.SHY)
        repeat(180) { a.update(dt, 58f) }
        assertTrue(a.opacity > 0.9f)
        repeat(30) { a.update(dt, 10f) }
        assertTrue(a.gone)
        repeat(180) { a.update(dt, 58f) }
        assertTrue("and does not come back", a.gone)
    }

    @Test fun nothingIsLeftToSeeByTheTimeItIsLookedAt() {
        // The eyes run ahead of the head: it is gone before the head has come all the way round.
        for (deg in 0..Periphery.GLANCE.toInt()) assertEquals(0f, Periphery.shyOpacity(deg.toFloat()), 0f)
        assertEquals(1f, Periphery.shyOpacity(Periphery.SAFE), 0f)
        val a = Apparition("shade", SightRule.SHY)
        repeat(180) { a.update(dt, 60f) }
        repeat(12) { a.update(dt, Periphery.GLANCE - 1f) }
        assertTrue("gone within a fifth of a second", a.gone)
    }

    @Test fun sheIsSeenOnceAndBriefly() {
        assertTrue(Nape.DIM < Nape.LUNGE && Nape.LUNGE < Nape.GONE && Nape.GONE < Nape.OVER)
        assertTrue("about a second", Nape.GONE - Nape.LUNGE in 0.6f..1.5f)
        assertTrue(Nape.away(false, 1f) >= 0.4f)
        assertTrue("it starts well off, inside the dark, and unlit", Nape.away(false, 0f) in 1.4f..1.8f && Nape.lit(0f) < 0.1f)
        assertTrue("halfway there it is still in shadow", Nape.lit(0.5f) < 0.4f)
        assertEquals(1f, Nape.lit(Nape.rush(Nape.RUSH)), 0.001f); assertTrue(Nape.rush(Nape.RUSH / 2) < 0.5f)
        assertEquals(Nape.away(true, 0f), Nape.away(true, 1f), 0f)
        for (g in 0..9) { assertTrue(Nape.metres(g + 1) <= Nape.metres(g)); assertTrue(Nape.reach(g) < 0.3f) }
        // Never shown before the dark, and the light back on after her.
        val l = Lesson.parse(java.io.File("../app/src/main/assets/script/lesson_8.json").readText())
        val order = l.beats.map { it.what }.filter { it in listOf("at_back", "dark", "strike", "forget", "herself") }
        assertEquals(listOf("herself", "dark", "strike", "forget"), order)
    }

    @Test fun figuresInTheBasementComeNearerAndFurtherOut() {
        for (gentle in listOf(false, true)) {
            var m = 2.1f; var deg = -Drift.FIRST; var was = 0f
            repeat(60 * 16) {
                val n = Drift.metres(m, dt, gentle); assertTrue(n <= m); m = n
                deg = Drift.turn(deg, Drift.aside(m, 2.1f, gentle), dt)
                assertTrue("it never swings back in: $deg", -deg >= was - 1e-3f); was = -deg
            }
            assertEquals(Drift.nearest(gentle), m, 1e-3f)
            assertEquals("still on its own side, at the edge", -Drift.LAST, deg, 0.5f)
        }
        // A slow turn of the head drives it before it; a quick one is on it.
        var slow = 50f; repeat(60) { slow = Drift.turn(slow - 20f * dt, 50f, dt) }
        assertTrue(slow > Periphery.GLANCE)
        var fast = 50f; repeat(30) { fast = Drift.turn(fast - 90f * dt, 50f, dt) }
        assertTrue(fast < Periphery.GLANCE)
    }

    @Test fun theMirrorGivesLikeWaterAndLiesStillAgain() {
        val r = Rings()
        assertTrue(r.calm)
        // A whole hand: five fingers, each its own ring; two that touch make one.
        for (i in 0 until 5) r.drop(i * 0.03f, 0f, 0.9f)
        r.update(dt); r.drop(0.005f, 0f, 0.9f)
        repeat(12) { r.update(dt) }
        assertEquals(5, (0 until Rings.SLOTS).count { r.strength(it) > 0f })
        var was = 0f
        repeat(60) { r.update(dt); assertTrue("it only spreads", r.reach(0) > was); was = r.reach(0); assertTrue(r.strength(0) in 0f..1f) }
        assertTrue("it reaches the frame of the small mirror: $was", was > 0.12f)
        // Moving about never cuts a ring short, however long.
        repeat(600) { val old = FloatArray(Rings.SLOTS) { i -> r.strength(i) }; r.drop(it * 0.01f % 0.1f, 0f, 0.3f)
            for (i in old.indices) assertTrue("ring $i was cut", old[i] < 0.01f || r.strength(i) >= old[i] - 1e-4f); r.update(dt) }
        repeat(180) { r.update(dt) }
        assertTrue("still again", r.calm)
    }

    @Test fun sheComesDownTheStairsOnlyUnseen() {
        val d = Descent()
        repeat(180) { d.update(dt, 90f) }
        assertEquals("she waits at the top to be seen", 0f, d.at, 0f)
        d.update(dt, 20f)
        val places = ArrayList<Float>()
        var guard = 0
        while (!d.down && guard++ < 40) {
            repeat(120) { d.update(dt, 20f) }
            val at = d.at
            repeat(120) { d.update(dt, 20f) }
            assertEquals("still while she is looked at", at, d.at, 0f)
            places += at
            repeat(60) { d.update(dt, 90f) }
        }
        assertTrue("met several times on the way: $places", places.size in 4..11)
        assertTrue("and somewhere else each time", places.zipWithNext().all { (a, b) -> b - a >= 1f })
        val alone = Descent(); alone.update(dt, 20f)
        repeat(180) { alone.update(dt, 90f) }
        assertTrue("one look away is not enough to miss her: ${alone.at}", alone.at <= Descent.MOST + 0.1f)
        repeat(60 * 90) { alone.update(dt, 90f) }
        assertTrue("but she does arrive", alone.down)
    }

    @Test fun whatIsLookedForClosesIn() {
        val c = Closing()
        assertEquals(3f, c.metres(3f), 0f)
        var last = 3f
        repeat(3) { c.looked(1f); assertTrue(c.metres(3f) < last); last = c.metres(3f) }
        assertEquals(-1f, c.side, 0f)
        repeat(20) { c.looked(-1f) }
        assertEquals(Closing.NEAR, c.metres(3f), 0f)
        assertEquals("a wall nearer than that is where it stands", 0.9f, c.metres(0.9f), 0f)
        c.clear()
        assertEquals(3f, c.metres(3f), 0f)
    }

    @Test fun stalkersComeOnlyUnseen() {
        val a = Apparition("tall", SightRule.STALK, 4f)
        repeat(300) { a.update(dt, 5f) }
        assertEquals(4f, a.distance, 0f)
        repeat(20) { a.update(dt, 5f); a.update(dt, 90f) }
        assertEquals(Apparition.NEAREST, a.distance, 0.001f)
    }

    @Test fun sheComesNearerEachTimeSheTakes() {
        for (gentle in listOf(false, true)) for (n in 1..Approach.TIMES) {
            assertTrue(Approach.metres(n - 1, gentle) - Approach.metres(n, gentle) > 0.05f)
            assertTrue(Approach.metres(n, gentle) > Apparition.NEAREST)
        }
        assertTrue(Approach.metres(Approach.TIMES, true) > Approach.metres(Approach.TIMES, false))
        val a = Apparition("herself", SightRule.STALK, 2.1f).also { it.nearest = 1.9f }
        repeat(20) { a.update(dt, 5f); a.update(dt, 90f) }
        assertEquals(1.9f, a.distance, 0.001f)
    }

    @Test fun dreadShortensTheGaps() {
        fun count(dread: Float, gentle: Boolean): Int {
            val d = UnseenDirector(Random(3), dread, gentle)
            var n = 0
            repeat(60 * 600) { if (d.due(dt, 0)) { n++; assertTrue(abs(d.side()) > Periphery.BLIND) } }
            return n
        }
        assertTrue(count(1f, false) > count(0f, false) * 2)
        assertTrue(count(1f, true) < count(1f, false))
    }

    @Test fun fewComeBeforeTheSight() {
        for (stamps in 1..3) {
            val d = UnseenDirector(Random(5), 0.5f).also { it.left = Haunt.few(stamps); it.slow = Haunt.EARLY }
            var n = 0
            repeat(60 * 600) { if (d.due(dt, 0)) n++ }
            assertEquals("with $stamps stamps", Haunt.few(stamps), n)
            d.left = null; d.slow = 1f
            repeat(60 * 600) { if (d.due(dt, 0)) n++ }
            assertTrue("and then they come", n > 20)
        }
    }

    @Test fun noSoundComesAgainBeforeTheOthers() {
        val may = Haunt.sounds(1).flatMap { s -> List(s.shares) { s.name } }; val all = may.toSet().size
        for (seed in 0..20) {
            val deck = Haunt.Deck(Random(seed)); val heard = List(all * 3) { deck.draw(may) }
            for (k in 0..2) assertEquals("$heard", all, heard.subList(k * all, (k + 1) * all).toSet().size)
            heard.zipWithNext { a, b -> assertTrue("$a twice running", a != b) }
        }
        assertEquals("board", Haunt.Deck(Random(1)).let { it.draw(listOf("board")); it.draw(listOf("board")) })
    }

    /** A card begun before the list changed is billed for what is on it now, and for nothing twice. */
    @Test fun anOldListIsReadAsTheNewOne() {
        val p = Pact(); p.facts["plays"] = "2"; p.facts["tally"] = "seven years|your reflection|your good side"
        p.owe("the words to your favorite song"); p.owe("your oldest friend")
        assertEquals(listOf("seven years", "the words to your favorite song", "your good side", "your oldest friend"), p.tally)
        val q = Pact(); q.facts["tally"] = "your reflection"
        assertEquals("the first card still takes it", listOf("your reflection"), q.tally)
    }

    @Test fun sigilsStrikeVowelsAndRepeats() {
        assertEquals("JMS", Sigil.reduce("James"))
        assertEquals("HN", Sigil.reduce("Hannah"))
        assertEquals("AIO", Sigil.reduce("Aio"))
        for (n in listOf("James", "Io", "B", "", "Bob")) assertTrue(n, Sigil.points(n).size >= 3)
    }

    @Test fun traceNeedsTheWholeLineInOrder() {
        val line = listOf(P2(0f, 0f), P2(0.2f, 0f), P2(0.2f, 0.2f))
        val t = Trace(line, 0.02f, 0.01f)
        t.touch(P2(0.2f, 0.2f))
        assertEquals(0, t.next)
        for (p in Trace.resample(line, 0.005f)) t.touch(p + P2(0.006f, -0.006f))
        assertTrue(t.done)
    }

    @Test fun jsonReadsAndComplains() {
        assertEquals(mapOf("a" to listOf(1.0, true, null, "x\n\u00e9")), Json.parse("""{"a":[1,true,null,"x\n\u00e9"]}"""))
        for (bad in listOf("{", "[1,]", "{\"a\":1,\"a\":2}", "\"x", "[1] 2", "nope", "\"\\u12\""))
            assertThrows(bad, IllegalArgumentException::class.java) { Json.parse(bad) }
    }

    private fun lesson(beats: String) =
        Lesson.parse("""{"id":"t","title":"T","stage":0,"music":"m","dread":0.1,"rule":"shy","beats":[$beats]}""")

    @Test fun runnerBranchesOnFacts() {
        val l = lesson(
            """{"say":"a","text":"Hi {name}"},{"goto":"end","if":"brave"},{"say":"b","text":"Coward"},
               {"label":"end"},{"say":"c","text":"x","if":"name=May"}""",
        )
        fun walk(f: MutableMap<String, String>): String {
            val r = Runner(l, f)
            val s = StringBuilder()
            while (!r.finished) { s.append(r.current!!.what); r.done() }
            return s.toString()
        }
        assertEquals("ab", walk(mutableMapOf()))
        assertEquals("ac", walk(mutableMapOf("brave" to "1", "name" to "May")))
        assertEquals("Hi May", Runner(l, mutableMapOf("name" to "May")).fill("Hi {name}"))
    }

    @Test fun badLessonsAreRefused() {
        val bad = listOf(
            """{"goto":"nowhere"}""", """{"say":"a","text":"x"},{"say":"a","text":"y"}""", """{"hum":"a"}""",
            """{"spell":"!!"}""", """{"say":"a","text":"x","wait":1}""", """{"wait":0}""",
        )
        for (b in bad) assertThrows(b, IllegalArgumentException::class.java) { lesson(b) }
    }

    @Test fun sheRemembers() {
        val p = Pact()
        val now = 1_800_000_000L
        assertEquals(Greeting.FIRST, p.greeting(now))
        p.lastSeen = now - 600
        assertEquals("nobody new is welcomed back, however long the game has been saving them", Greeting.FIRST, p.greeting(now))
        p.name = "MAY"; p.beat = 37 // Where the board has asked for it.
        assertEquals(Greeting.WELCOME, p.greeting(now))
        p.open = true
        assertEquals(Greeting.LEFT_OPEN, p.greeting(now))
        p.lastSeen = now - 2 * Pact.DAY
        assertEquals(Greeting.LONG_OPEN, p.greeting(now))
        p.owe("shadow"); p.owe("shadow"); p.owe("name")
        assertEquals(listOf("shadow", "name"), p.tally)
        p.stamp(3); p.stamp(2)
        assertEquals(3, p.stamps)
        val q = Pact(LinkedHashMap(p.facts))
        assertTrue(q.open)
        assertEquals(p.tally, q.tally)
        assertEquals("2 days", Pact.away(2 * Pact.DAY))
    }

    @Test fun theBoardFindsRoomOnTheTable() {
        fun table(x0: Float, z0: Float, x1: Float, z1: Float) = listOf(P2(x0, z0), P2(x1, z0), P2(x1, z1), P2(x0, z1))
        val eye = P2(0f, 0f)
        val s = TableFit.spot(table(-0.8f, -0.95f, 0.8f, -0.2f), eye)!!
        assertEquals(0.48f, s.at.dist(eye), 0.04f)
        assertNull("too far", TableFit.spot(table(2f, -3f, 4f, -2f), eye))
        assertNull("too small", TableFit.spot(table(-0.2f, -0.6f, 0.2f, -0.3f), eye))
        assertEquals("square to the table ahead", 0f, s.yaw, 1e-4f)
        // A table to the player's right: the board turns a quarter, square to its sides, and stays on the table.
        val side = table(0.2f, -0.6f, 1.0f, 0.6f)
        val r = TableFit.spot(side, eye)!!
        assertTrue(TableFit.inside(side, r.at))
        assertEquals("far side points away from the player", -kotlin.math.PI.toFloat() / 2, r.yaw, 1e-4f)
        // A table set at a slant: the board lies along its sides, not turned to the eyes.
        val turn = 0.5f
        fun spin(p: P2) = P2(p.x * kotlin.math.cos(turn) - p.y * kotlin.math.sin(turn), p.x * kotlin.math.sin(turn) + p.y * kotlin.math.cos(turn))
        val slant = table(-0.8f, -0.95f, 0.8f, -0.2f).map(::spin)
        val t = TableFit.spot(slant, eye)!!
        assertTrue(TableFit.inside(slant, t.at))
        val q = kotlin.math.PI.toFloat() / 2
        val off = ((t.yaw - TableFit.square(slant)!!) / q).let { it - kotlin.math.round(it) }
        assertEquals("along the sides", 0f, off, 1e-3f)
        assertEquals("of the four ways, the one that faces them", 0f, kotlin.math.abs(kotlin.math.atan2(-t.at.x, -t.at.y) - t.yaw), q / 2 + 1e-3f)
        assertNull("round", TableFit.square(List(24) { i -> val a = i * kotlin.math.PI.toFloat() / 12; P2(kotlin.math.cos(a), kotlin.math.sin(a)) }))
    }

    @Test fun aCornerScannedOverALapIsNotTheTable() {
        fun spin(p: P2, t: Float) = P2(p.x * kotlin.math.cos(t) - p.y * kotlin.math.sin(t), p.x * kotlin.math.sin(t) + p.y * kotlin.math.cos(t))
        for (t in listOf(0f, 0.28f, -0.6f)) {
            // A table 1 m by 0.6 m, its near edge 0.4 m off, and a corner of it run out to 0.1 m from the player.
            val scan = listOf(P2(-0.5f, -1.0f), P2(0.5f, -1.0f), P2(0.5f, -0.4f), P2(0.05f, -0.1f), P2(-0.5f, -0.4f)).map { spin(it, t) }
            val top = TableFit.tidy(scan)
            assertEquals(4, top.size)
            val near = top.maxOf { spin(it, -t).y }
            assertTrue("near edge at $near, turned $t", near in -0.46f..-0.30f)
            assertTrue("far edge", top.minOf { spin(it, -t).y } in -1.06f..-0.94f)
            assertTrue("the board fits", TableFit.spot(top, P2(0f, 0f), ahead = spin(P2(0f, -1f), t)) != null)
        }
        val round = List(24) { i -> val a = i * kotlin.math.PI.toFloat() / 12; P2(0.5f * kotlin.math.cos(a), 0.5f * kotlin.math.sin(a)) }
        assertEquals("a round table stays round", round, TableFit.tidy(round))
    }

    /** Ten scans of one table, about 1.03 m by 0.6 m, from the headset's log. */
    @Test fun theSameTableComesOutTheSameFromEveryScan() {
        val scans = listOf(
            "-0.31,-0.42 -0.31,-0.70 -0.31,-0.75 -0.30,-0.79 -0.23,-0.82 -0.09,-0.83 0.57,-0.87 0.68,-0.83 0.70,-0.79 0.70,-0.78 0.70,-0.72 0.63,-0.50 0.59,-0.42 0.49,-0.30 0.42,-0.29 0.27,-0.27 -0.01,-0.26 -0.26,-0.25 -0.28,-0.27 -0.29,-0.28 -0.29,-0.29",
            "-0.31,-0.55 -0.29,-0.66 -0.28,-0.71 -0.27,-0.76 -0.26,-0.78 -0.22,-0.81 0.71,-0.76 0.76,-0.71 0.77,-0.67 0.78,-0.66 0.77,-0.60 0.74,-0.43 0.63,-0.31 0.51,-0.21 0.44,-0.20 0.29,-0.21 0.06,-0.22 -0.24,-0.25 -0.27,-0.27 -0.30,-0.32 -0.31,-0.40",
            "-0.32,-0.26 -0.32,-0.58 -0.31,-0.73 -0.27,-0.76 -0.19,-0.78 0.07,-0.81 0.28,-0.82 0.55,-0.83 0.72,-0.82 0.73,-0.79 0.75,-0.31 0.70,-0.24 0.67,-0.22 -0.08,-0.16 -0.23,-0.18 -0.30,-0.23",
            "-0.40,-0.56 -0.30,-0.89 -0.27,-0.90 -0.16,-0.92 0.12,-0.92 0.53,-0.92 0.62,-0.92 0.67,-0.84 0.68,-0.81 0.67,-0.54 0.65,-0.40 0.63,-0.34 0.56,-0.31 0.16,-0.30 -0.32,-0.29 -0.39,-0.35",
            "-0.41,-0.45 -0.37,-0.85 -0.33,-0.91 -0.10,-0.93 0.20,-0.93 0.40,-0.93 0.49,-0.93 0.64,-0.91 0.68,-0.80 0.67,-0.37 0.62,-0.31 0.31,-0.29 0.22,-0.29 -0.24,-0.31 -0.35,-0.33",
            "-0.41,-0.80 -0.40,-0.84 -0.39,-0.87 -0.31,-0.90 -0.28,-0.90 -0.02,-0.93 0.12,-0.94 0.52,-0.96 0.61,-0.94 0.63,-0.91 0.65,-0.89 0.65,-0.80 0.65,-0.39 0.22,-0.19 -0.14,-0.17 -0.36,-0.32 -0.38,-0.35",
            "-0.47,-0.66 -0.44,-0.78 -0.43,-0.81 -0.40,-0.82 -0.29,-0.83 -0.20,-0.84 0.36,-0.91 0.55,-0.92 0.57,-0.89 0.59,-0.87 0.63,-0.51 0.63,-0.37 0.20,-0.14 -0.15,-0.10 -0.39,-0.24 -0.43,-0.30",
            "-0.58,-0.57 -0.51,-0.91 -0.48,-0.92 -0.37,-0.95 -0.09,-0.97 0.33,-1.00 0.42,-1.01 0.47,-0.93 0.48,-0.90 0.49,-0.63 0.48,-0.49 0.38,-0.43 0.01,-0.36 -0.48,-0.31 -0.55,-0.36",
            "-0.67,-0.46 -0.60,-0.89 -0.58,-0.94 -0.54,-0.95 -0.50,-0.96 -0.04,-0.92 0.40,-0.83 0.45,-0.80 0.44,-0.68 0.40,-0.37 0.36,-0.27 0.35,-0.26 0.32,-0.25 0.05,-0.28 -0.60,-0.38 -0.62,-0.39 -0.63,-0.40 -0.64,-0.41 -0.64,-0.42",
            "-0.77,-0.38 -0.75,-0.82 -0.74,-0.87 -0.70,-0.88 -0.66,-0.89 -0.45,-0.90 -0.23,-0.90 -0.02,-0.90 0.25,-0.88 0.30,-0.86 0.32,-0.82 0.30,-0.65 0.27,-0.32 0.26,-0.31 0.24,-0.30 0.05,-0.30 -0.51,-0.31 -0.69,-0.32 -0.72,-0.33 -0.73,-0.34 -0.74,-0.35"
        ).map { l -> l.split(" ").map { p -> p.split(",").let { P2(it[0].toFloat(), it[1].toFloat()) } } }
        fun turn(r: List<P2>): Double { val e = if (r[0].dist(r[1]) > r[1].dist(r[2])) r[1] - r[0] else r[2] - r[1]; return Math.toDegrees(kotlin.math.atan((e.y / e.x).toDouble())) }
        val found = scans.map { TableFit.tidy(it) }
        for ((i, r) in found.withIndex()) {
            assertEquals(4, r.size)
            val a = r[0].dist(r[1]); val b = r[1].dist(r[2])
            // The first scan has one end cut off aslant, and comes out 0.88 m long; the others are within 9 cm.
            assertEquals("length of $i", 1.0f, maxOf(a, b), if (i == 0) 0.13f else 0.09f); assertEquals("breadth of $i", 0.6f, minOf(a, b), 0.07f)
        }
        // The room's axes lay 4.4 degrees otherwise in the second of these, by the points themselves.
        val before = scans.indexOfFirst { it[0] == P2(-0.40f, -0.56f) }; val after = scans.indexOfFirst { it[0] == P2(-0.58f, -0.57f) }
        assertEquals(-4.4, turn(found[after]) - turn(found[before]), 1.5)
    }

    @Test fun anOldReadingUnderTheTableIsNotTheTable() {
        fun top(near: Float, y: Float) = TableFit.Top(listOf(P2(-0.5f, near - 0.6f), P2(0.5f, near - 0.6f), P2(0.5f, near), P2(-0.5f, near)), y, false)
        val c = TableFit.choose(listOf(top(-0.30f, 0.42f), top(-0.36f, 0.57f)), P2(0f, 0f), 1.17f, P2(0f, -1f), 0f)!!
        assertEquals(1, c.top)
    }

    @Test fun theBoardGoesWhereTheHandShows() {
        val eye = P2(0f, 0f); val ahead = P2(0f, -1f)
        val s = TableFit.shown(P2(0.3f, -0.4f), eye, ahead)
        assertEquals(0.5f, s.at.dist(eye), 1e-3f); assertEquals(0.3f, s.at.x, 1e-3f)
        assertEquals("not in the lap", 0.30f, TableFit.shown(P2(0f, -0.1f), eye, ahead).at.dist(eye), 1e-3f)
        assertEquals("nor under the chin", 0f, TableFit.shown(eye, eye, ahead).yaw, 1e-3f)
    }

    @Test fun theTableIsFoundEvenWhenTheScanIsUnsure() {
        fun top(x0: Float, z0: Float, x1: Float, z1: Float, y: Float, table: Boolean) = TableFit.Top(listOf(P2(x0, z0), P2(x1, z0), P2(x1, z1), P2(x0, z1)), y, table)
        val eye = P2(0f, 0f); val ahead = P2(0f, -1f)
        fun pick(vararg t: TableFit.Top) = TableFit.choose(t.toList(), eye, 1.01f, ahead, 0.05f)
        val coffee = top(-0.5f, -1.0f, 0.5f, -0.4f, 0.44f, true)
        assertEquals("table", pick(coffee)!!.how)
        assertEquals("small table", pick(top(-0.25f, -0.7f, 0.25f, -0.35f, 0.44f, true))!!.how)
        assertEquals("unnamed surface", pick(top(-0.5f, -1.0f, 0.5f, -0.4f, 0.44f, false))!!.how)
        assertEquals("a named table comes first", 1, pick(top(-0.5f, -0.9f, 0.5f, -0.3f, 0.6f, false), coffee)!!.top)
        assertNull("the seat beside the player", pick(top(0.3f, -0.4f, 1.3f, 0.4f, 0.42f, false)))
        assertNull("a step or a rug", pick(top(-0.5f, -1.0f, 0.5f, -0.4f, 0.15f, false)))
        assertNull("a shelf over the head", pick(top(-0.5f, -1.0f, 0.5f, -0.4f, 1.4f, true)))
    }

    @Test fun aTableScannedALittleAslantIsStillATable() {
        val plan = listOf(P2(-0.8f, -1.1f), P2(0.8f, -1.1f), P2(0.8f, -0.3f), P2(-0.8f, -0.3f))
        // Four degrees along 1.6 m: the corners are 11 cm apart in height.
        val aslant = TableFit.plane(plan, plan.map { 0.40f + 0.07f * it.x })!!
        assertEquals(4f, aslant.tilt, 0.1f)
        assertEquals(0.414f, aslant.at(P2(0.2f, -0.5f)), 0.001f)
        val flat = TableFit.plane(plan, List(4) { 0.4f })!!
        assertEquals(0f, flat.tilt, 0.001f); assertEquals(0.4f, flat.at(P2(0.5f, -0.4f)), 0.001f)
        assertNull("the side of a table", TableFit.plane(listOf(P2(-0.5f, -0.4f), P2(0.5f, -0.4f), P2(0.5f, -0.401f), P2(-0.5f, -0.4f)), listOf(0.4f, 0.4f, 0f, 0f)))
    }

    @Test fun aHandLaidFlatTellsTheTablesHeight() {
        fun lay(secs: Float, near: Float = 0.44f, place: (Int) -> P2 = { P2(0.1f, -0.4f) }, tips: (Int) -> List<Float>): Float? {
            val h = HandLevel(); for (i in 0 until (secs * 72).toInt()) h.update(1 / 72f, tips(i), place(i), near)?.let { return it }; return null
        }
        val flat = { i: Int -> List(4) { 0.478f + 0.002f * ((i + it) % 3 - 1) } }
        assertEquals(0.470f, lay(2f, tips = flat)!!, 0.003f)
        assertNull("too short", lay(0.8f, tips = flat))
        assertNull("a hand sliding by", lay(2f, place = { P2(it * 0.004f, 0f) }, tips = flat))
        assertNull("coming down", lay(2f) { i -> List(4) { 0.70f - i * 0.002f } })
        assertNull("a fist or a point", lay(2f) { listOf(0.50f, 0.46f, 0.45f, 0.45f) })
        assertNull("on the lap", lay(2f, near = 0.9f, tips = flat))
    }

    @Test fun aGlyphItStandsOnIsNotAnAnswer() {
        val p = Planchette()
        p.spell("YES")
        fun run(s: Float, to: P2? = null): List<String> {
            val out = ArrayList<String>()
            repeat((s * 72).toInt()) {
                val lead = to?.let { it - p.pos }?.let { if (it.len > 0.04f) it * (0.04f / it.len) else it } ?: P2(0f, 0f)
                p.update(1 / 72f, p.pos + lead, 0f)?.let { out += it }
            }
            return out
        }
        assertEquals(listOf("YES"), run(8f))
        p.steer()
        assertTrue("still on YES", run(3f).isEmpty())
        // A choice can be made against a light pull, and cannot against a strong one.
        p.home(); run(5f); p.influence = 0.93f; p.lure = Board.glyphs.getValue("YES"); p.steer()
        assertEquals("NO", run(12f, Board.glyphs.getValue("NO")).firstOrNull { it == "NO" || it == "YES" })
        // The last choice in the game: a hard pull to YES, and GOODBYE must still be reachable by pulling harder.
        val last = setOf("YES", Board.GOODBYE)
        p.home(); run(5f); p.influence = 0.55f; p.steer()
        assertEquals(Board.GOODBYE, run(20f, Board.glyphs.getValue(Board.GOODBYE)).firstOrNull { it in last })
        p.steer()
        run(14f, Board.glyphs.getValue(Board.GOODBYE))
        assertEquals("and held there against it", Board.GOODBYE, Board.at(p.pos))
        p.home(); run(5f); p.steer()
        assertEquals("a hand that only follows is taken there", "YES", run(20f).firstOrNull { it in last })
        p.home(); run(5f); p.influence = 0.3f; p.lure = Board.glyphs.getValue("NO"); p.steer()
        val got = run(12f, Board.glyphs.getValue(Board.GOODBYE))
        assertTrue("refused: $got", Board.GOODBYE !in got)
    }

    @Test fun theDeckIsRigged() {
        val d = Deck(Deck.CROSS)
        assertEquals(Deck.CROSS, generateSequence { d.draw() }.toList())
        assertNull(d.draw())
        assertEquals(23, Card.values().size)
    }

    /** Lesson 1 says one thing at a real table and another without; started again at a table, it goes straight on. */
    @Test fun sheSaysWhetherThereIsATable() {
        val l = Lesson.parse(File("../app/src/main/assets/script/lesson_1.json").readText())
        fun heard(facts: MutableMap<String, String>, from: Int = 0): List<String> {
            val r = Runner(l, facts, from); val out = mutableListOf<String>()
            while (r.current!!.what != "board_in") { out += r.current!!.what; r.done() }
            return out
        }
        assertEquals(listOf("koko_enter", "l1_hello", "l1_table"), heard(mutableMapOf("table" to "1")))
        assertEquals(listOf("koko_enter", "l1_hello", "l1_own", "l1_own_tip"), heard(mutableMapOf()))
        val tip = l.beats.indexOfFirst { it.what == "l1_own_tip" }
        assertEquals(emptyList<String>(), heard(mutableMapOf("table" to "1"), tip))
    }

    /** A name refused is a name taken: she always ends with a letter, whatever the player does. */
    @Test fun aNameRefusedIsTaken() {
        for (own in listOf("MAY", "JO", "")) repeat(40) { assertTrue(own.isEmpty() || Refusal.forPlayer(own, kotlin.random.Random(it)).letter != own.take(1)) }
        val order = listOf(Refusal.Step.LEAN, Refusal.Step.PULL, Refusal.Step.TAKE)
        for (moving in listOf(false, true)) {
            val r = Refusal("S"); val got = ArrayList<Refusal.Step>()
            repeat(60 * 90) { r.update(1f / 60, null, false, moving)?.let { got += it } }
            assertEquals(order, got)
        }
        val quick = Refusal("S")
        assertEquals(Refusal.Step.LEAN, quick.update(0.1f, Board.NO, false, true))
        assertEquals(Refusal.Step.PULL, quick.update(0.1f, Board.GOODBYE, false, true))
        assertEquals("the pull is not over at a word", null, quick.update(0.1f, Board.NO, false, true))
        val waits = Refusal("S"); repeat(6000) { assertEquals(null, waits.update(0.1f, null, true, false)) }

        fun run(p: Planchette, seconds: Int, hand: () -> P2?): String? { repeat(seconds * 60) { p.update(1f / 60, hand(), 0.01f)?.let { return it } }; return null }
        // Let go of, it gets there by itself; held on to at the other end, it does not.
        val left = Planchette(); left.steer(); left.tug("S"); assertEquals("S", run(left, 20) { null })
        val away = Board.glyphs.getValue(Board.NO)
        val held = Planchette(); held.steer(); var at = held.pos
        run(held, 6) { at += (away - at) * 0.02f; at }
        held.tug("S"); var far = 0f
        repeat(600) { assertEquals("it can be fought", null, held.update(1f / 60, away, 0.01f)?.takeIf { it != Board.NO }); far = maxOf(far, held.pos.dist(away)) }
        assertTrue("and is seen to pull, but not out of the hand: $far", far in 0.012f..0.06f && held.touching)
        // But then it is taken, though the hand stays where it was.
        held.take("S"); assertEquals("S", run(held, 15) { away })
    }

    /** In the third playthrough one that is looked at stays half a second for each stamp, in full view; elsewhere it goes at once. */
    /** She who hangs above: once a lesson at most, never two lessons running, and a playthrough or a card begun again forgets it. */
    @Test fun sheAboveComesSeldom() {
        assertTrue(Haunt.overhead(3, null)); assertFalse(Haunt.overhead(3, 3)); assertFalse(Haunt.overhead(4, 3)); assertTrue(Haunt.overhead(5, 3)); assertTrue(Haunt.overhead(1, 3))
        for (anew in listOf<(Pact) -> Unit>({ it.again(Random(1)) }, { it.over() })) { val p = Pact(); p.name = "ANN"; p.facts[Haunt.CAME] = "3"; anew(p); assertNull(p.facts[Haunt.CAME]) }
    }

    private fun lessonOf(run: Int, n: Int) = Lesson.parse(File("../app/src/main/assets/script/${if (run > 1) "r$run/" else ""}lesson_$n.json").readText())

    /** What she says again when nothing happens: a line there is, of this lesson or one before it in the same playthrough. */
    @Test fun whatIsAskedCanBeAskedAgain() {
        for (run in 1..Pact.RUNS) {
            val said = HashSet<String>()
            for (n in 1..9) {
                val l = lessonOf(run, n); said += l.lines.map { it.what }
                for (b in l.beats) if (b.has("again")) { assertTrue("$run.$n $b", b.kind == "rite" || b.kind == "steer"); val a = b.text("again"); assertTrue("$run.$n: no line $a", a.isEmpty() || a in said) }
            }
        }
        val l = lessonOf(3, 7); val at = l.beats.indexOfFirst { it.kind == "rite" && it.what == "kindle" }
        assertEquals("r3_l5_light", Runner(l, HashMap(), at).asked())
        val away = lessonOf(3, 6); assertEquals("r3_l6_away", Runner(away, HashMap(), away.beats.indexOfFirst { it.what == "look_away" }).asked())
    }

    /** A demon that followed the player: once a lesson at most, however often something comes. */
    @Test fun aFollowerComesOnceALesson() {
        for ((run, followed) in listOf(2 to emptyList(), 3 to listOf("pazuzu"), 4 to listOf("pazuzu", "lilith"))) for (seed in 1..20) {
            val random = Random(seed); val came = HashSet<String>(); val seen = ArrayList<String>(); var last: String? = null
            repeat(40) { val k = Haunt.next(run, last, Haunt.due(followed, came), random); last = k; seen += k; if (k in followed) came += k }
            for (f in followed) assertTrue("run $run: $f", seen.count { it == f } <= 1)
        }
    }

    /** Where the demons stand and look on, none of them is met at the edge of sight as well. */
    @Test fun noDemonIsInTwoPlacesAtOnce() {
        val all = listOf("pazuzu", "lilith", "buer")
        for (n in 6..8) assertEquals("5/$n", emptyList<String>(), Haunt.unbidden(all, lessonOf(5, n).beats))
        for (n in 1..5) assertEquals("5/$n", all, Haunt.unbidden(all, lessonOf(5, n).beats))
    }

    @Test fun eachOfThemHasItsOwnSound() {
        val heard = Haunt.CALLS.flatMap { f -> listOf(0, 1).map { Haunt.voice(f, it) } }
        assertEquals("no two alike", heard.size, heard.toSet().size); assertTrue(Haunt.ALL.containsAll(heard))
        for (f in Haunt.WOMEN + Haunt.LOW + Haunt.HERS + listOf(Haunt.ABOVE, "veil", "bent", "old", "sit", "lilith", "pazuzu")) assertTrue(f, f in Haunt.CALLS)
        assertEquals(Haunt.voice("tall", 1), Haunt.voice("steps", 1)); assertEquals(1, Haunt.calls(true))
    }

    @Test fun theyLingerLongerWithEachStamp() {
        assertEquals(0f, Haunt.linger(2, 6)); assertEquals(0f, Haunt.linger(3, 0)); for (run in 3..5) { assertEquals(1f, Haunt.linger(run, 4)); assertEquals(1.75f, Haunt.linger(run, 7)) }
        for (stamps in listOf(0, 1, 4)) {
            val a = Apparition("figure", SightRule.SHY, stay = Haunt.linger(3, stamps)); repeat(180) { a.update(1f / 60, 70f) }
            var n = 0; while (!a.caught) { a.update(1f / 60, 10f); n++; if (!a.caught) assertTrue(a.opacity > 0.9f) }
            assertEquals(0.25f * stamps, n / 60f, 0.05f)
            repeat(30) { a.update(1f / 60, 10f) }; assertTrue(a.gone)
        }
    }

    /** The shipped script: every lesson parses, and line ids are unique across the game. */
    @Test fun shippedScriptIsSound() {
        val files = File("../app/src/main/assets/script").walk().filter { it.extension == "json" }.toList()
        assertTrue("no lessons found from ${File(".").absolutePath}", files.isNotEmpty())
        val ids = files.flatMap { f -> Lesson.parse(f.readText()).lines.map { it.what } }
        assertEquals(ids.size, ids.toSet().size)
    }

    /** Nothing is asked of the board, or spelled on it, while it is put away: the player could not answer, or go on. */
    @Test fun theBoardIsOutWheneverItIsNeeded() {
        for (f in File("../app/src/main/assets/script").walk().filter { it.name.startsWith("lesson_") }) {
            var out = false
            for ((i, b) in Lesson.parse(f.readText()).beats.withIndex()) {
                if (b.kind == "do" && b.what == "board_in") out = true
                if (b.kind == "do" && b.what == "board_out") out = false
                if (b.kind == "steer" || b.kind == "spell") assertTrue("${f.parentFile.name}/${f.name}, beat $i: no board", out)
            }
        }
    }

    /** A lesson taken up anywhere is set out again: what each thing done with the hands is done to stands there by then. */
    @Test fun whatTheHandsNeedIsPutBack() {
        val needs = mapOf("draw" to listOf("deck_in", "spread"), "light" to listOf("candle"), "pull" to listOf("coin"), "flick" to listOf("breach"), "open" to listOf("book"),
            "wake" to listOf("points"), "kindle" to listOf("seance"), "glass" to listOf("glass_in"), "lay" to listOf("leaves"), "turn_sky" to listOf("chart_in"),
            "star" to listOf("chart_in"), "unlid" to listOf("trunk"), "fight" to listOf("foe"), "parry" to listOf("arms", "practice"), "button" to listOf("box_in"), "cover" to listOf("coin"), "pin" to listOf("doll_in", "doll_face"))
        var seen = 0
        for (f in File("../app/src/main/assets/script").walk().filter { it.name.startsWith("lesson_") }) {
            val l = Lesson.parse(f.readText())
            for ((i, b) in l.beats.withIndex()) if (b.kind == "rite") for (n in needs[b.what].orEmpty()) {
                seen++; assertTrue("${f.parentFile.name}/${f.name}, beat $i: ${b.what} without $n", SetOut.before(l, i, emptyMap()).any { it.what == n })
            }
        }
        assertTrue(seen > 40)
    }

    /** The tester's stop: "why are there twenty-three in yours", and no card to draw. */
    @Test fun theCardsAreDealtAgain() {
        val l = lessonFile(4)
        fun at(id: String) = SetOut.before(l, l.beats.indexOfFirst { it.what == id }, mapOf("past" to "a")).map { it.what }
        assertEquals(listOf("deck_in", "spread") + List(6) { "draw" }, at("l4_count"))
        assertEquals(listOf("deck_in", "spread", "draw", "draw", "draw", "turn"), at("l4_moon"))
        assertEquals(emptyList<String>(), at("l4_deck").minus("deck_in"))
        // And in the fifth, the mirror gone by then stays gone.
        assertTrue(SetOut.before(lessonFile(5), 999, emptyMap()).none { it.what in setOf("mirror", "candle", "coin", "breach") })
    }

    /** Nobody can reach right round a chair: most of a ring is enough, and one hand held still is not. */
    @Test fun theRingClosesOnceMostOfItLies() {
        val c = Circle()
        repeat(200) { c.pour(0.5f, 0.02f); c.settle(0.02f) }
        assertTrue(!c.closed && c.done < 0.3f)
        var a = 0f
        var n = 0
        while (!c.closed && n++ < 1000) { if (a < 4.2f) { a += 0.02f; c.pour(a, 0.02f) }; c.settle(0.02f) }
        assertTrue(c.closed)
    }

    /** Lessons one to seven end the same way: she asks, the player presses, and only then is it stamped. */
    @Test fun everyLessonIsSealedByThePlayer() {
        for (n in 1..7) {
            val b = Lesson.parse(File("../app/src/main/assets/script/lesson_$n.json").readText()).beats
            val i = b.indexOfFirst { it.kind == "rite" && it.what == "press" }
            assertTrue("lesson $n", i > 0 && b[i - 1].what == "l${n}_press" && b[i + 1].what == "stamp")
        }
    }

    private fun lessonFile(n: Int) = Lesson.parse(File("../app/src/main/assets/script/lesson_$n.json").readText())

    /** Walks lesson [n] to its end as the app would, answering with [facts] as they are. Returns what was played. */
    private fun walk(n: Int, facts: MutableMap<String, String>): List<Beat> {
        val r = Runner(lessonFile(n), facts); val out = ArrayList<Beat>()
        while (r.current != null) { out += r.current!!; r.done(); check(out.size < 500) }
        return out
    }

    /** Whatever is dealt, every question has exactly one wording, one answer and one card to go with it. */
    @Test fun everyDealPlaysThrough() {
        for (slot in Deal.SLOTS) for (c in slot.value) {
            val facts = HashMap<String, String>().also { Deal.fill(it) }
            facts[slot.key] = c.toString(); facts["table"] = "1"; facts["dark"] = "YES"; facts["bargain"] = "YES"
            val one = walk(1, facts).map { it.what }
            assertEquals("$slot $c", 1, one.count { it in listOf("BOO BERRIES", "I SCREAM", "DEAD SEA") })
            assertEquals(1, one.count { it.startsWith("l1_q1") }); assertEquals(1, one.count { it.startsWith("l1_a1") })
            val two = walk(2, facts).map { it.what }
            assertEquals(1, two.count { it.startsWith("l2_q1") }); assertEquals(1, two.count { it.startsWith("l2_q3") })
            assertEquals(1, two.count { it in listOf("DONT TURN", "STILL ME", "TWO NOW") })
            val three = walk(3, facts)
            assertEquals(1, three.count { it.what == "breach" }); assertEquals(3, three.count { it.kind == "spell" } + 1)
            val four = walk(4, facts).map { it.what }
            assertEquals(1, four.count { it in listOf("l4_sun", "l4_lovers", "l4_star") })
            assertEquals(1, four.count { it in listOf("l4_moon", "l4_devil", "l4_tower") })
            assertTrue(Deck.turned(Deck.three(facts["past"]).first()) != Deck.three(facts["past"]).first())
            assertEquals(4, walk(5, facts).count { it.what == "owe" })
        }
    }

    @Test fun playedAgainItIsNotTheSame() {
        val p = Pact(); Deal.fill(p.facts)
        p.name = "MAY"; p.facts["promise"] = "K"; p.ended = Pact.PROMISED; p.lastSeen = 1000; p.lesson = 8; p.owe("x"); p.stamp(7)
        val before = HashMap(p.facts)
        p.again(Random(3))
        for (s in Deal.SLOTS.keys) assertTrue(s, p.facts[s] != before[s] && p.facts.getValue(s) in Deal.SLOTS.getValue(s))
        assertEquals("she does not know them", Greeting.FIRST, p.greeting(2000))
        assertEquals(listOf("MAY", 0, 0, 0, 7, 2, ""), listOf(p.name, p.lesson, p.stamps, p.tally.size, p.signatures, p.run, p.ended))
        val one = walk(1, p.facts)
        assertTrue("asks nobody who is known", one.none { it.kind == "steer" } && one.any { it.what == "{name}" } && one.none { it.what == "YES" })
        assertTrue(one.map { it.what }.let { "l1_same" in it && "l1_named" !in it })
    }

    @Test fun whatCameThroughStays() {
        val p = Pact()
        assertEquals(listOf(0, 0, 1, 2, 3), List(5) { p.followers.size.also { p.again() } })
        assertEquals(Pact.RUNS, p.run)
    }

    @Test fun eachPlaythroughIsHauntedByItsOwn() {
        assertEquals("the first is as it was", Haunt.FIRST, Haunt.creatures(1))
        assertEquals(listOf("board", "steps", "voices", "scratch", "steps", "weep", "voices", "rattle", "scratch"), Haunt.sounds(1).map { it.name } - Haunt.BEHIND)
        for (r in 1..Pact.RUNS) assertTrue("run $r has somebody go by behind", Haunt.sounds(r).map { it.name }.containsAll(Haunt.BEHIND))
        for (r in 2..Pact.RUNS) {
            assertTrue("run $r sees nothing of the first", Haunt.creatures(r).none { it == "shade" } && Haunt.creatures(r).contains(Haunt.FIGURE))
            val first = Haunt.sounds(1).map { it.name }.toSet() - Haunt.BEHIND
            assertTrue("run $r sounds mostly of its own", Haunt.sounds(r).count { it.name !in first } >= Haunt.sounds(r).size - 2)
            assertTrue("run $r harder than the one before", Haunt.pace(r) < Haunt.pace(r - 1) && Haunt.loud(r) > Haunt.loud(r - 1) && Haunt.dread(r, 0.3f) > Haunt.dread(r - 1, 0.3f))
        }
        assertEquals("a quiet lesson stays quiet", 0f, Haunt.dread(5, 0f))
        val files = java.io.File("../app/src/main/assets/sfx3d").list()!!.map { it.removeSuffix(".ogg") }.toSet()
        assertTrue("every sound has its file: ${Haunt.ALL - files}", files.containsAll(Haunt.ALL))
    }

    @Test fun whatIsBesideThePlayerVaries() {
        for (r in 2..Pact.RUNS) {
            val random = kotlin.random.Random(r); var last: String? = null; val seen = HashMap<String, Int>()
            repeat(300) {
                val k = Haunt.next(r, last, emptyList(), random)
                assertTrue("run $r: $k twice running", k != last || k == Haunt.FIGURE)
                seen[k] = (seen[k] ?: 0) + 1; last = k
            }
            assertTrue("run $r: figures too few in $seen", seen.getValue(Haunt.FIGURE) > 60)
        }
    }

    @Test fun aSlowTurnIsNotNoticedForASecond() {
        fun turn(degrees: Float): Stealth { val s = Stealth(); var a = 0f; repeat(80) { a += degrees / 60f; val r = Math.toRadians(a.toDouble()); s.update(1f / 60, kotlin.math.sin(r).toFloat(), 0f, kotlin.math.cos(r).toFloat()) }; return s }
        assertTrue("ten degrees a second is stealth", turn(10f).slow)
        assertTrue("sixty is not", !turn(60f).slow)
        fun lasts(slow: Boolean): Int {
            val a = Apparition("figure", SightRule.SHY)
            repeat(180) { a.update(1f / 60, 50f, slow) }
            assertTrue("it was there", a.opacity > 0.3f)
            var n = 0; while (!a.caught && n < 600) { a.update(1f / 60, 5f, slow); n++ }
            return n
        }
        assertEquals("a quick look ends it at once", 1, lasts(false))
        assertEquals("a slow one a second later", 60f, lasts(true).toFloat(), 2f)
        assertTrue("and then it goes", Linger().run { repeat(70) { goes(1f / 60, true, true) }; goes(1f / 60, true, true) })
    }

    @Test fun onceIsNoAndTwiceIsYes() {
        val dt = 1f / 60
        // A hand [high] over a table laid [off] metres wrong, that comes down at each of [at] in [quick] seconds and goes up as fast;
        // [stay]: left down at the end. [slow]: the tracker gives a new place only every so many frames, and trembles.
        fun knock(vararg at: Float, high: Float = 0.10f, off: Float = 0f, quick: Float = 0.10f, stay: Boolean = false, both: Boolean = false, slow: Int = 1): String? {
            val k = Knocks(); var t = 0f; var h = 0f; var n = 0
            while (t < 6f && k.answer == null) {
                if (n % slow == 0) {
                    var y = high
                    for (a in at) { val u = (t - a) / quick; if (u > -1f && u < 1f) y = minOf(y, high * abs(u)) ; if (stay && a == at.last() && u >= 0f) y = 0f }
                    h = 0.008f + y + off + 0.0005f * (n / slow % 3 - 1)
                }
                k.update(dt, if (both) h else null, h); t += dt; n++
            }
            return k.answer
        }
        assertEquals("NO", knock(1f)); assertEquals("YES", knock(1f, 1.5f)); assertEquals("YES", knock(1f, 1.4f, 1.8f))
        assertEquals("small quick ones", "YES", knock(1f, 1.25f, high = 0.025f, quick = 0.08f))
        assertEquals("one of those", "NO", knock(1f, high = 0.025f, quick = 0.08f))
        assertEquals("a table laid too low", "YES", knock(1f, 1.4f, high = 0.04f, off = 0.04f))
        assertEquals("a table laid too high", "YES", knock(1f, 1.4f, high = 0.04f, off = -0.04f))
        assertEquals("a tracker at 30 a second", "YES", knock(1f, 1.4f, high = 0.05f, slow = 2))
        assertEquals("the hand left lying there", "NO", knock(1f, stay = true))
        assertEquals("and after the second", "YES", knock(1f, 1.5f, stay = true))
        assertEquals("a hand put down to rest is no answer", null, knock(2f, quick = 0.9f, stay = true))
        assertEquals("a hand waved over the table", null, knock(1f, 1.5f, off = 0.12f))
        assertEquals("nobody knocked", null, knock(99f))
        // One knock as hands really make it, from heights at given seconds: straight lines between them.
        fun path(vararg at: Pair<Float, Float>, other: (Float) -> Float? = { null }): String? {
            val k = Knocks(); var t = 0f
            while (t < 6f && k.answer == null) {
                val i = at.indexOfLast { it.first <= t }.coerceAtLeast(0); val a = at[i]; val b = at.getOrNull(i + 1)
                val y = if (b == null) a.second else a.second + (b.second - a.second) * ((t - a.first) / (b.first - a.first)).coerceIn(0f, 1f)
                k.update(dt, other(y), y); t += dt
            }
            return k.answer
        }
        assertEquals("it hovers first, then knocks once", "NO", path(0f to 0.25f, 0.5f to 0.25f, 0.8f to 0.06f, 1.2f to 0.08f, 1.3f to 0.01f, 1.5f to 0.10f))
        assertEquals("it hovers first, then knocks twice", "YES", path(0f to 0.25f, 0.5f to 0.25f, 0.8f to 0.06f, 1.2f to 0.08f, 1.3f to 0.01f, 1.45f to 0.05f, 1.6f to 0.01f, 1.8f to 0.10f))
        assertEquals("it bounces", "NO", path(0f to 0.08f, 1f to 0.08f, 1.12f to 0.01f, 1.2f to 0.03f, 1.3f to 0.01f, 3f to 0.01f))
        assertEquals("both fists, once", "NO", path(0f to 0.08f, 1f to 0.08f, 1.12f to 0.01f, 1.3f to 0.09f, other = { it + 0.004f }))
        val c = Knocks(); c.click(); repeat(120) { c.update(dt, null, null) }; assertEquals("NO", c.answer)
    }

    @Test fun theWeatherTurnsAndNeverFlickers() {
        val w = Weather(); var was = w.now; val bolts = ArrayList<Float>(); var t = 0f
        w.toward(Weather.DUST)
        while (t < 120f) { w.update(0.02f, false); t += 0.02f; assertTrue("it jumped at $t", abs(w.now - was) < 0.01f); was = w.now; if (w.struck) bolts += t }
        assertEquals(Weather.DUST, w.now, 0.001f)
        assertTrue("dust and no rain: ${w.dust} ${w.rain}", w.dust > 0.99f && w.rain < 0.01f && w.moon < 0.01f)
        assertTrue("lightning: $bolts", bolts.size >= 3 && bolts.zipWithNext().all { (a, b) -> b - a >= Flashes.LEAST })
        val g = Weather(); g.set(Weather.STORM); repeat(5000) { g.update(0.02f, true); assertTrue("no flash in the gentle setting", g.flash == 0f) }
        // A lesson taken up again has the sky it had, and only the last.
        val l = Lesson.parse(java.io.File("../app/src/main/assets/script/r2/lesson_7.json").readText())
        val skies = SetOut.before(l, l.beats.size, emptyMap()).filter { it.what == "sky" }
        assertEquals(1, skies.size); assertEquals(2f, skies[0].num("to"), 0f)
    }

    @Test fun sheIsNotInTheHouseBeforeTheStairs() {
        for (l in 0..6) assertTrue("lesson ${l + 1}", !Haunt.indoors(1, l))
        assertTrue(Haunt.indoors(1, 7) && Haunt.indoors(2, 0))
        val dir = java.io.File("../app/src/main/assets/script")
        for (n in 1..7) for (b in Lesson.parse(dir.resolve("lesson_$n.json").readText()).beats)
            assertTrue("lesson $n calls ${b.text("kind")}", b.what != "unseen" || b.text("kind") !in Haunt.HERS)
    }

    @Test fun aPinchIsNotSavedUp() {
        var t = 0L
        val p = Poke { t }
        assertTrue("none yet", !p.take())
        p.set(); t += 50_000_000L
        assertTrue("just now", p.take()); assertTrue("only once", !p.take())
        p.set(); t += 2_000_000_000L
        assertTrue("made while she was speaking", !p.take())
        p.set(); p.clear(); assertTrue(!p.take())
    }

    @Test fun theSightShowsThreeWomen() {
        val all = Haunt.WOMEN + listOf("veil", "bent")
        for (seed in 0..200) {
            val three = Haunt.three(kotlin.random.Random(seed))
            assertEquals("three, no two the same: $three", 3, three.toSet().size)
            assertTrue("$three", three.all { it in all && it !in Haunt.HERS && it !in Haunt.LOW && it != Haunt.ABOVE } && three.count { it in Haunt.WOMEN } >= 2)
        }
    }

    @Test fun itSaysGoodbyeWithNobodyTouchingIt() {
        val p = Planchette(); var said: String? = null; var t = 0f
        p.farewell()
        while (p.busy && t < 30f) { p.update(0.02f, null, 0f)?.let { said = it }; t += 0.02f; assertFalse(p.touching) }
        assertEquals(Board.GOODBYE, said); assertTrue("slowly: $t s", t in 2f..12f); assertFalse(p.alone)
        // And never again by itself.
        val at = p.pos; p.spell("A"); repeat(50) { p.update(0.02f, null, 0f) }; assertEquals(at, p.pos)
    }

    @Test fun aMovingHandIsNotHurried() {
        fun wait(p: Patience, rite: Boolean, moves: Boolean): Float {
            var t = 0f
            while (t < 200f) { t += 0.1f; p.stir(0, if (moves) t * 0.2f else 0.004f * (t.toInt() % 2), 0f, 0f); if (p.due(0.1f, false, rite)) return t }
            return t
        }
        val p = Patience()
        assertEquals(Patience.RITE, wait(p, true, false), 0.5f)
        assertEquals("the second time longer", Patience.RITE + 10f, wait(p, true, false), 0.5f)
        p.begin(); assertEquals("moving", Patience.MOST, wait(p, true, true), 0.5f)
        // Trying and leaving off, over and over, puts it off but does not put it away.
        p.begin(); var t = 0f; while (t < 90f && !p.due(0.1f, (t % 4f) > 3f, true)) { t += 0.1f; if (t % 2f < 0.1f) p.stir(0, t, 0f, 0f) }; assertTrue("tried in vain: $t", t < 45f)
        p.begin(); assertEquals("the heart", Patience.HEART, wait(p, false, true), 0.5f)
        // What was waited at the last thing does not count against the next.
        repeat(170) { p.due(0.1f, false, true) }; p.begin(); assertFalse(p.due(2f, false, true))
    }

    @Test fun aNewPlayerHearsHalfBetweenTheFirstTwoStamps() {
        fun heard(run: Int, stamps: Int) = Haunt.Sparing().let { s -> (1..20).count { s.next(Haunt.share(run, stamps)) } }
        assertEquals(10, heard(1, 1))
        for (n in listOf(0, 2, 3, 7)) assertEquals("with $n stamps", 20, heard(1, n))
        for (r in 2..Pact.RUNS) assertEquals("playthrough $r", 20, heard(r, 1))
    }

    @Test fun theCoinIsGoneOnceTheClapIsHeard() {
        val l = Lesson.parse(File("../app/src/main/assets/script/r2/lesson_2.json").readText()); val clap = l.beats.indexOfFirst { it.what == "clap" }
        assertTrue("there to be covered", SetOut.before(l, clap, emptyMap()).any { it.what == "coin" })
        assertTrue("gone at the clap", SetOut.before(l, clap + 1, emptyMap()).none { it.what == "coin" })
    }

    /** Quit during her goodbye and come back: whoever fled is gone, the doors are shut, and nobody has to be beaten twice. */
    @Test fun aWonFightStaysWon() {
        val dir = java.io.File("../app/src/main/assets/script/r5")
        fun at(n: Int, id: String): List<String> {
            val l = Lesson.parse(dir.resolve("lesson_$n.json").readText()); val i = l.beats.indexOfFirst { it.what == id }
            assertTrue(id, i > 0); return SetOut.before(l, i, emptyMap()).map { it.what }
        }
        assertEquals(listOf("openings", "attend", "arms", "foe"), at(7, "r5_l7_him"))
        assertEquals(listOf("openings", "attend", "arms", "foe", "fight"), at(7, "r5_l7_eat"))
        assertEquals(listOf("openings", "attend", "arms"), at(7, "r5_l7_gone"))
        assertEquals(listOf("openings", "attend", "arms", "foe"), at(8, "r5_l8_taught"))
        assertEquals(listOf("openings", "attend", "arms", "foe", "fight"), at(8, "r5_l8_held"))
        assertEquals(listOf("openings", "arms", "foe", "fight", "give_back"), at(8, "r5_l8_flee"))
        assertEquals(listOf("arms", "foe", "fight", "give_back"), at(8, "r5_l8_word"))
        assertTrue(Duel.beaten(Duel.KOKO).let { it.won && it.left == 0f && it.update(1f) == null })
    }

    @Test fun aLessonTakenUpPartWayIsSetOutAsItWas() {
        val l = lesson("""{"do":"board_out"},{"say":"a","text":"x"},{"do":"board_in","if":"seen"},{"say":"b","text":"y"}""")
        assertEquals(null, Runner.last(l, 0, emptyMap(), "board_in", "board_out"))
        assertEquals("put away", false, Runner.last(l, 2, emptyMap(), "board_in", "board_out"))
        assertEquals("not brought back unless it was", false, Runner.last(l, 4, emptyMap(), "board_in", "board_out"))
        assertEquals(true, Runner.last(l, 4, mapOf("seen" to "1"), "board_in", "board_out"))
    }

    @Test fun somebodyWithNoNameYetIsKept() {
        val b = Book()
        val first = b.fresh(); first.lesson = 0; first.beat = 18
        b.keep(first); b.keep(first)
        assertEquals(listOf(Book.NAMELESS), b.names)
        val c = Book.read(b.write())
        assertEquals("quit before the name, and gone back to", 18, c[Book.NAMELESS]!!.beat)
        val again = c.fresh(); c.keep(again)
        assertTrue("a new game in their place", c[Book.NAMELESS] === again && c.names.size == 1)
        c.enter(again, "MAY")
        assertEquals("named, they are no longer nameless", listOf("MAY"), c.names)
    }

    @Test fun theBookKeepsEveryoneApart() {
        val b = Book()
        val may = b.fresh(); may.lastSeen = 10; b.enter(may, "MAY"); may.lesson = 3; may.facts["odd"] = "a \"b\" \\ \n"
        val kim = b.fresh(); kim.lastSeen = 20; b.enter(kim, "KIM"); kim.facts["promise"] = "M"; kim.ended = Pact.PROMISED
        val c = Book.read(b.write())
        assertEquals(listOf("KIM", "MAY"), c.names)
        assertEquals(may.facts, c["MAY"]!!.facts)
        c.settle()
        assertEquals(listOf(2, 1, 3), listOf(c["KIM"]!!.run, c["MAY"]!!.run, c["MAY"]!!.lesson))
        // Whoever comes next was sent by the last to promise; a name already taken is told apart.
        val n = c.fresh()
        assertEquals("KIM", n.facts["sender"])
        assertEquals("MAY 2", c.enter(n, "MAY")); assertEquals("1", n.facts["letter"])
        assertTrue(walk(1, n.facts).map { it.what }.let { "l1_sent" in it && "l1_letter" in it && "l1_named" in it })
        assertEquals(3, c["MAY"]!!.lesson)
        c["KIM"]!!.ended = Pact.FREE; c.settle()
        assertEquals(setOf("MAY", "MAY 2"), c.names.toSet())
        assertTrue(Book.read("").names.isEmpty())
    }

    @Test fun theOldSaveIsKept() {
        assertNull(Book.migrate(mapOf("lesson" to "0")))
        val mid = Book.migrate(mapOf("name" to "MAY", "lesson" to "4", "beat" to "7"))!!["MAY"]!!
        assertEquals(listOf(1, 4, 7), listOf(mid.run, mid.lesson, mid.beat))
        val done = Book.migrate(mapOf("keeper" to "MAY", "plays" to "6", "ending" to "kept"))!!["MAY"]!!
        assertEquals(listOf(2, 0), listOf(done.run, done.lesson))
        assertEquals(2, Book.migrate(mapOf("name" to "MAY", "ended" to "goodbye", "lesson" to "8"))!!["MAY"]!!.run)
    }

    /** For the coin it goes out of the way with no hand on it, and afterwards waits for a hand again. */
    @Test fun itGoesAsideByItself() {
        val p = Planchette(); p.spell("T"); repeat(600) { p.update(1f / 60, p.pos, 0.01f) }
        val was = p.pos; p.aside(); repeat(600) { p.update(1f / 60, null, 1f) }
        assertTrue("$was ${p.pos}", was.dist(Board.HOME) > 0.05f && p.pos.dist(Board.HOME) < 0.005f)
        p.spell("GOODBYE"); val at = p.pos; repeat(120) { p.update(1f / 60, null, 1f) }
        assertTrue("it moved with no hand", p.pos.dist(at) < 0.005f)
    }

    /** A card started over begins at its first lesson; the cards before it, the name and everybody else stay. */
    @Test fun aCardIsStartedOver() {
        val b = Book(); val kim = b.fresh(); kim.lastSeen = 50; b.enter(kim, "KIM"); kim.lesson = 3; kim.stamp(3)
        val p = b.fresh(); p.lastSeen = 100; b.enter(p, "MAY"); p.facts["promise"] = "K"; p.ended = Pact.PROMISED; p.again()
        assertTrue("nothing to start over", !p.midway)
        val dealt = Deal.SLOTS.keys.associateWith { p.facts[it] }
        p.lesson = 4; p.beat = 12; p.stamp(4); p.open = true; p.owe("a"); p.facts["choice"] = "NO"
        assertTrue(p.midway); p.over()
        assertEquals(listOf(2, 0, 0, 0), listOf(p.run, p.lesson, p.beat, p.stamps))
        assertEquals("MAY", p.name); assertEquals("K", p.facts["promise"]); assertEquals("1", p.facts["known"])
        assertEquals(dealt, Deal.SLOTS.keys.associateWith { p.facts[it] })
        assertTrue(!p.midway && !p.open && p.tally.isEmpty() && "choice" !in p.facts)
        assertEquals(Greeting.FIRST, p.greeting(200))
        val back = Book.read(b.write())
        assertEquals(listOf(2, 0), back["MAY"]!!.let { listOf(it.run, it.lesson) }); assertEquals(listOf(1, 3, 3), back["KIM"]!!.let { listOf(it.run, it.lesson, it.stamps) })
        // The first card too: she has not met them, and asks their name again, which may be another.
        kim.over(); assertEquals(Greeting.FIRST, kim.greeting(200)); assertEquals("KIM", kim.name)
        b.enter(kim, "TOM"); assertEquals(setOf("MAY", "TOM"), b.names.toSet())
    }

    /** There is one way out of a playthrough: whatever is answered, it comes to a name; and no line of it is heard twice. */
    @Test fun theOnlyWayOutIsThePromise() {
        val dir = listOf(File("../app/src/main/assets/script"), File("app/src/main/assets/script")).first { it.exists() }
        for (run in 1..4) for (first in listOf("YES", "NO", "GOODBYE")) for (second in listOf("YES", "NO", "GOODBYE")) {
            val l = Lesson.parse(File(dir, (if (run == 1) "" else "r$run/") + "lesson_8.json").readText())
            val r = Runner(l, hashMapOf("choice" to first, "choice2" to second)); val out = ArrayList<Beat>()
            while (r.current != null) { out += r.current!!; r.done(); check(out.size < 500) }
            val said = out.filter { it.kind == "say" }.map { it.what }; val what = out.map { it.what }
            assertEquals("$run $first $second", said.size, said.toSet().size)
            assertEquals(1, out.count { it.kind == "steer" && it.what == "promise" && it.flag("refuse") })
            assertEquals(if (first == "YES") 0 else 1, what.count { it == "choice2" })
            assertTrue("forget" in what && what.indexOf("promise") < what.indexOf("press")); assertEquals(1, what.count { it == "end" })
            // What is said when the name is refused too.
            for (k in listOf("lean", "pull", "taken")) assertTrue("$run $k", l.lines.any { it.what.endsWith("l8_$k") && it.text("if") == "never" })
        }
        assertTrue(walk(9, hashMapOf()).map { it.what }.let { "signed" in it && "l9_ask" in it })
    }

    /** No more than two flashes in any second, and nothing changes its place while it can be seen. */
    @Test fun theFlashesAreSlowAndHideTheMoves() {
        for (seed in 0 until 200) {
            val f = Flashes(3 + seed % 5, seed)
            var was = 0f; var step = 0; val lit = ArrayList<Float>(); var t = 0f
            while (t < f.length + 0.1f) {
                val d = f.darkness(t)
                if (was > 0.99f && d < 0.5f && t < f.at.last() + 0.1f) lit += t
                if (f.step(t) != step) { step = f.step(t); assertTrue("moved in the light at $t", d > 0.9f) }
                was = d; t += 0.005f
            }
            assertEquals(f.count, lit.size); assertEquals(f.count, step)
            assertTrue("$lit", lit.zipWithNext().all { (a, b) -> b - a >= 0.5f })
            assertEquals(0f, f.darkness(f.length), 0.001f)
        }
    }
}
