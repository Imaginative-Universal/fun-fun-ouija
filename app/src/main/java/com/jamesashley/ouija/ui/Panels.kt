package com.jamesashley.ouija.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jamesashley.ouija.Ouija
import com.jamesashley.ouija.core.Book
import com.jamesashley.ouija.core.Pact
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.ui.Display
import com.jamesashley.ouija.kit.ui.Ink
import com.jamesashley.ouija.kit.ui.Palette
import com.jamesashley.ouija.kit.ui.Plate
import com.jamesashley.ouija.room.Survey
import com.pico.spatial.ui.design.Button
import com.pico.spatial.ui.design.ButtonDefaults
import com.pico.spatial.ui.design.Text

/** The toy's colours: plum ink on cream, with festival red. */
val Toy = Palette(
    ground = Color(0xFFFFF6E4), raised = Color(0x24A8324A), line = Color(0x66C2566B),
    accent = Color(0xFFC9344B), accentDim = Color(0xFFD97A86), text = Color(0xFF43263A),
    text2 = Color(0xFF7C5A6C), warm = Color(0xFFE79A1F), red = Color(0xFFB3283C),
    tintTop = Color(0xFAFFF9EC), tintLow = Color(0xFAFDEBD3),
)

@Composable
private fun Press(label: String, strong: Boolean, modifier: Modifier = Modifier, act: () -> Unit) = Button(
    onClick = act, modifier = modifier.height(64.dp),
    colors = if (strong) ButtonDefaults.buttonColors(containerColor = Ink.Cyan, contentColor = Ink.Ground)
    else ButtonDefaults.buttonColors(containerColor = Ink.Raised, contentColor = Ink.Text),
) { Text(label, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1) }

/** The title. The content note stands here, in plain words, before anything else. */
@Composable
fun TitlePanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    if (game.asking) { WhoPanel(game); return }
    if (game.overAsked) { OverPanel(game); return }
    if (game.chosen != null) { BackPanel(game); return }
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(34.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Text("Fun Fun Ouija!", fontSize = 52.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            val next = game.next
            Text(if (next == null) "Learn to play with Koko!" else "Card ${next.plays} is full! Card ${next.run} is a different game.", fontSize = 22.sp, color = if (next == null) Ink.Text2 else Ink.Text)
            Box(Modifier.background(Ink.Raised, androidx.compose.foundation.shape.RoundedCornerShape(16.dp)).padding(18.dp)) {
                Text(
                    "Before you start: this is a horror game, though it does not begin as one. It has disturbing pictures, sudden scares, " +
                        "themes of possession and the occult, and things that appear in your own room. It is for adults. " +
                        "In a few places the light goes out and comes back in slow flashes; the gentle setting leaves those out. " +
                        "You can stop at any time with the Quit button or the headset's own controls.",
                    fontSize = 18.sp, lineHeight = 25.sp, color = Ink.Text, textAlign = TextAlign.Center,
                )
            }
            Press(if (game.gentle) "Scares: gentle" else "Scares: full", false, Modifier.width(320.dp)) { game.gentle = !game.gentle }
            Text(
                // The table is looked for as soon as Play is pressed, so this has to be read before it.
                "Koko's tip: sit down at a table or desk, with a clear space in front of you about the size of a big book. Then press Play, and look down at it!",
                fontSize = 20.sp, lineHeight = 27.sp, fontWeight = FontWeight.Medium, color = Ink.Cyan, textAlign = TextAlign.Center,
            )
            if (next == null) Press("Play", true, Modifier.width(320.dp)) { game.play() }
            // Straight on, so that nobody starts the first card over by answering that they are new.
            else Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Press("Play card ${next.run}", true, Modifier.width(290.dp)) { game.pick(next.name) }
                Press("Somebody else", false, Modifier.width(260.dp)) { game.play() }
            }
        }
    }
}

/** The player has said who they are, and is part way through a card: on with it, or from its beginning. */
@Composable
private fun BackPanel(game: Ouija) {
    val p = game.chosen ?: return
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(34.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
            Text("Hello again, ${p.name}!", fontSize = 40.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan, textAlign = TextAlign.Center)
            Text("You are on card ${p.run}, lesson ${p.lesson + 1}.", fontSize = 24.sp, color = Ink.Text, textAlign = TextAlign.Center)
            Press("Continue", true, Modifier.width(360.dp)) { game.pick(p.name) }
            Press("Start this card over", false, Modifier.width(360.dp)) { game.askOver(true) }
            Press("That isn't me", false, Modifier.width(360.dp)) { game.notMe() }
        }
    }
}

/** Before a card is started over: whose, and what is lost and what is not. */
@Composable
private fun OverPanel(game: Ouija) {
    val p = game.chosen ?: return
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(34.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(20.dp, Alignment.CenterVertically)) {
            Text("Start card ${p.run} over?", fontSize = 40.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            Text("${p.name} is on lesson ${p.lesson + 1} of card ${p.run}. It will begin again from lesson 1." +
                (if (p.plays > 0) " The cards already filled stay filled." else "") + " Nobody else's place changes.",
                fontSize = 22.sp, lineHeight = 30.sp, color = Ink.Text, textAlign = TextAlign.Center)
            Press("Yes, start it over", false, Modifier.width(320.dp)) { game.startOver() }
            Press("No, keep my place", true, Modifier.width(320.dp)) { game.askOver(false) }
        }
    }
}

/** She asks whether they have played before. Everyone in her book is there to be chosen, [PAGE] at a time. */
@Composable
private fun WhoPanel(game: Ouija) {
    var from by remember { mutableIntStateOf(0) }
    val all = game.names
    val shown = all.drop(from).take(PAGE)
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(34.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Text("Have you played before?", fontSize = 40.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            Text("If you have, I kept your place. Which one is you?", fontSize = 21.sp, color = Ink.Text2, textAlign = TextAlign.Center)
            for (row in shown.chunked(2)) Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (n in row) Press(if (n == Book.NAMELESS) "No name yet" else if (game.cardOf(n) > 1) "$n, card ${game.cardOf(n)}" else n, false, Modifier.width(280.dp)) { game.iAm(n) }
            }
            if (all.size > PAGE) Press("More names", false, Modifier.width(280.dp)) { from = if (from + PAGE < all.size) from + PAGE else 0 }
            Press("No. New game", true, Modifier.width(320.dp)) { game.pick(null) }
        }
    }
}
private const val PAGE = 8

/** The player is asked to look down, so that the headset sees the table. */
@Composable
fun LookPanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val h = game.hint ?: return
    val slowly = h == Survey.Hint.SLOWLY
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Plate(corner = 22.dp, opens = false) {
            Column(Modifier.padding(horizontal = 28.dp, vertical = 18.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (slowly) "Hmm, I can't see it yet!" else "Look down at your table!", fontSize = 32.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan, textAlign = TextAlign.Center)
                Text(
                    if (slowly) "Look slowly along its edges, from one side to the other, and at the floor beside it." else "I need to see where to put the board.",
                    fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, color = Ink.Text, textAlign = TextAlign.Center,
                )
                if (game.stuck) Press("Play without a table", false, Modifier.width(320.dp)) { game.noTable() }
                else Text("\u2193", fontSize = 40.sp, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            }
        }
    }
}

/** The table's height is put right: a little at a time, or from a hand laid on it. */
@Composable
fun HeightPanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    if (!game.adjusting) return
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(26.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text("Table height", fontSize = 32.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            Text(
                when {
                    game.measuring && !game.handsSeen -> "I can't see your hands! Hold one up in front of you."
                    game.measuring && game.laid > 0.1f -> "Keep it still... ${(game.laid * 100).toInt()}%"
                    game.measuring && game.placing -> "Lay one hand flat where the middle of the board should go, and keep it still."
                    game.measuring -> "Lay one hand flat on the table, fingers out, and keep it still."
                    game.measured -> "Got it! Does the glowing line lie on your table now?"
                    else -> "The glowing line should lie on top of your real table. Wrong place? Show me with your hand!"
                },
                fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.Medium, color = Ink.Text, textAlign = TextAlign.Center, minLines = 2,
            )
            Press("Measure with my hand", !game.measuring && !game.measured, Modifier.width(440.dp)) { game.measure() }
            if (game.canRefind) Press("Put the board under my hand", false, Modifier.width(440.dp)) { game.placeByHand() }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Press("Lower", false, Modifier.width(214.dp)) { game.nudge(-0.005f) }
                Press("Higher", false, Modifier.width(214.dp)) { game.nudge(0.005f) }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                if (game.canRefind) Press("Find it again", false, Modifier.width(214.dp)) { game.refind() }
                if (kotlin.math.abs(game.lifted) > 0.001f) Press("Undo changes", false, Modifier.width(214.dp)) { game.nudge(-game.lifted) }
            }
            Press("Done", game.measured, Modifier.width(440.dp)) { game.heightDone() }
        }
    }
}

/** What is being said. */
@Composable
fun CaptionPanel(said: Turns, i: Int) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val line = said.text[i]
    if (line.isEmpty()) return
    Plate(corner = 22.dp, opens = false) {
        Text(line, fontSize = 25.sp, lineHeight = 32.sp, fontWeight = FontWeight.Medium, color = Ink.Text, textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 14.dp))
    }
}

/** The letters the planchette has named. */
@Composable
fun AnswerPanel(game: Ouija, spelt: Turns, i: Int) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val a = spelt.text[i]
    if (a.isEmpty()) return
    // A long answer is written smaller from its first letter, so that all of it fits on the one line.
    val fit = (14f / game.answerLength).coerceAtMost(1f)
    Plate(corner = 18.dp, opens = false) {
        Text(a, fontSize = (40 * fit).sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan, letterSpacing = (8 * fit).sp, maxLines = 1, softWrap = false,
                modifier = Modifier.padding(horizontal = 26.dp, vertical = 8.dp))
    }
}

/** The stamp card: seven places, and the name on the line at the foot. */
@Composable
fun CardPanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    if (!game.card && game.struckAge < 0f && game.signedAge < 0f) return
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(22.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            Text("STAMP CARD", fontSize = 24.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan, letterSpacing = 4.sp)
            Text("card ${game.playthrough} of ${Pact.RUNS}", fontSize = 19.sp, color = Ink.Text2)
            for (row in listOf(0..3, 4..6)) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                for (i in row) {
                    val on = i < game.stamps
                    // The newest comes down from above the card, hard, and settles with a little lean.
                    val t = if (on && i == game.stamps - 1 && game.stampAge >= 0f) game.stampAge else -1f
                    val fall = if (t < 0f) 1f else (t / 0.16f).coerceIn(0f, 1f)
                    val size = if (t < 0f) 1f else if (t < 0.16f) 2.6f - 1.6f * fall * fall else 1f + 0.10f * kotlin.math.exp(-(t - 0.16f) * 9f) * kotlin.math.cos((t - 0.16f) * 40f)
                    Box(Modifier.size(62.dp), contentAlignment = Alignment.Center) {
                        // Where it struck: a ring that goes out and fades.
                        if (t in 0.16f..1.0f) {
                            val k = (t - 0.16f) / 0.84f
                            Box(Modifier.requiredSize((62 + 40 * k).dp).alpha(1f - k).border(3.dp, Ink.Cyan, CircleShape))
                        }
                        Box(
                            Modifier.size(62.dp).scale(size).alpha(if (t < 0f) 1f else 0.3f + 0.7f * fall).rotate(if (t < 0f) 0f else -8f * (1f - fall))
                                .background(if (on) Ink.Cyan else Color.Transparent, CircleShape).border(2.dp, Ink.Line, CircleShape),
                            contentAlignment = Alignment.Center,
                        ) { Text(if (on) SEALS[i] else "${i + 1}", fontSize = if (on) 30.sp else 20.sp, fontWeight = FontWeight.Bold, color = if (on) Ink.Ground else Ink.Text2) }
                    }
                }
            }
            val full = game.signedAge >= 0f && game.playthrough < Pact.RUNS
            Text(
                if (full) "Full! Card ${game.playthrough + 1} is a different game." else "Collect all ${Pact.STAMPS} for a prize!",
                fontSize = if (full) 20.sp else 17.sp, fontWeight = if (full) FontWeight.Bold else FontWeight.Normal, color = if (full) Ink.Text else Ink.Text2, textAlign = TextAlign.Center,
            )
            if (game.signedAge >= 0f) Signatures(game)
            // Crossed out a letter at a time.
            else Box(contentAlignment = Alignment.CenterStart) {
                val out = if (game.struckAge < 0f) 0 else ((game.struckAge - 0.6f) / 0.22f).toInt().coerceIn(0, game.player.length)
                val name = if (game.struckAge >= 0f) game.player else game.name
                Row {
                    if (out > 0) Text(name.take(out), fontSize = 28.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Text2, letterSpacing = 3.sp, textDecoration = TextDecoration.LineThrough)
                    Text(name.drop(out).ifEmpty { " " }, fontSize = 28.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Text, letterSpacing = 3.sp)
                }
            }
            Box(Modifier.width(260.dp).height(2.dp).background(Ink.Text2))
            Text("signed", fontSize = 13.sp, color = Ink.Text2)
        }
    }
}

/** The card has been signed before: one line over another, all in the one name. */
@Composable
private fun Signatures(game: Ouija) {
    val n = ((game.signedAge - 1f) / 0.45f).toInt().coerceIn(0, game.signatures)
    Box(Modifier.fillMaxWidth().height(118.dp), contentAlignment = Alignment.BottomCenter) {
        for (i in 0 until n) {
            val s = (i * 0.618f) % 1f
            Text(
                game.player.lowercase().replaceFirstChar { it.uppercase() }, fontSize = (24 + 8 * s).sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold,
                color = if (i == n - 1) Ink.Cyan else Ink.Text.copy(alpha = 0.45f + 0.45f * s), maxLines = 1,
                modifier = Modifier.offset(x = ((s - 0.5f) * 170).dp, y = (-(i % 6) * 15).dp).rotate((s - 0.5f) * 22f),
            )
        }
    }
}

/** The thanks at the end, a line at a time, each less of a joke than the last. */
@Composable
fun CreditsPanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val t = game.credits
    if (t < 0f) return
    // The place and the guest are this playthrough's own. Set free, there is nobody next.
    val rows = if (game.free) listOf(
        "Koko" to "not found", "The Dog" to "fed", "The Guests" to "gone home", "The Room" to "yours", "The Next Player" to "nobody",
    ) else listOf(
        "Koko" to "played by herself", "The Player" to game.player.ifEmpty { "you" },
        when (game.playthrough) { 2 -> "The Attic" to "yours"; 3 -> "The Other Room" to "yours, the wrong way round"; 4 -> "The Plain" to "nobody's"; else -> "The Basement" to "yours too" },
        when (game.playthrough) { 2 -> "Special Guest" to "Pazuzu"; 3 -> "Special Guest" to "Lilith"; 4 -> "Special Guest" to "Buer"; else -> "The Room" to "yours" },
        "The Next Player" to "${game.promised}…",
    )
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(34.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
            Text("Thanks for playing!", fontSize = 44.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan)
            // Said at once: many take the headset off before Koko comes back to say it.
            if (!game.free && game.playthrough < Pact.RUNS) Text(
                "That was game ${game.playthrough} of ${Pact.RUNS}. Game ${game.playthrough + 1} is a different one: ${when (game.playthrough) { 1 -> "The Attic"; 2 -> "The Other Room"; 3 -> "The Plain"; else -> "The Last One" }}.",
                fontSize = 22.sp, fontWeight = FontWeight.Medium, color = Ink.Text,
            )
            for ((i, r) in rows.withIndex()) Column(horizontalAlignment = Alignment.CenterHorizontally) {
                val on = t > 2f + 2.4f * i
                Text(if (on) r.first else " ", fontSize = 17.sp, color = Ink.Text2)
                Text(if (on) r.second else " ", fontSize = 26.sp, fontWeight = FontWeight.Medium, color = Ink.Text)
            }
            Text(if (t > 14f) "Nothing here can touch the real world." else " ", fontSize = 18.sp, color = Ink.Text2)
        }
    }
}

/** What every little magic cost. */
@Composable
fun TallyPanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val owed = game.tally
    if (owed.isEmpty()) return
    // A long list is written smaller.
    val long = owed.size > 5
    Plate(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.spacedBy(if (long) 7.dp else 14.dp)) {
            Text("KOKO'S LIST", fontSize = 24.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Cyan, letterSpacing = 3.sp)
            for ((i, o) in owed.withIndex()) {
                val paid = i < game.paid
                Text(if (paid) "paid  $o" else "✓ $o", fontSize = if (long) 19.sp else 22.sp, color = if (paid) Ink.Cyan else Ink.Text, textDecoration = if (paid) TextDecoration.LineThrough else null)
            }
        }
    }
}

/** Fox, eye, gate, moon, name, blood, door. */
private val SEALS = listOf("狐", "目", "門", "月", "名", "血", "戸")
