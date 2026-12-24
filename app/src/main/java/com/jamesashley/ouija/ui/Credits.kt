package com.jamesashley.ouija.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jamesashley.ouija.Ouija
import com.jamesashley.ouija.core.Pact
import com.jamesashley.ouija.kit.Kit
import com.jamesashley.ouija.kit.ui.Display
import com.jamesashley.ouija.kit.ui.Ink
import com.jamesashley.ouija.kit.ui.Plate
import com.pico.spatial.ui.design.Text
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin

/** Who or what a sticker shows. */
private enum class Pal { KOKO, PLAYER, CELLAR, ATTIC, MIRROR, PLAIN, ROOM, PAZUZU, LILITH, BUER, NEXT, GONE, DOG, GUEST, NOBODY }
private class Part(val who: String, val what: String, val pal: Pal, val tint: Color)

private val PINK = Color(0xFFFFC9D2); private val PEACH = Color(0xFFFFD9B0); private val LEMON = Color(0xFFFFEBA6)
private val MINT = Color(0xFFC4EBD3); private val LILAC = Color(0xFFDCCFF5); private val SKY = Color(0xFFC3E3F7)
private val PARTY = listOf(Color(0xFFE8596C), Color(0xFFF2A03D), Color(0xFF4FB58A), Color(0xFF8E7CC9), Color(0xFF4A9BCB))
private val INK = Color(0xFF43263A); private val BLUSH = Color(0xFFFF8FA3)

/** This playthrough's cast: the place and the guest are its own. Set free, there is nobody next. */
private fun cast(game: Ouija): List<Part> = if (game.free) listOf(
    Part("Koko", "not found", Pal.GONE, PINK), Part("The Dog", "fed", Pal.DOG, PEACH), Part("The Guests", "gone home", Pal.GUEST, LILAC),
    Part("The Room", "yours", Pal.ROOM, MINT), Part("The Next Player", "nobody", Pal.NOBODY, SKY),
) else listOf(
    Part("Koko", "played by herself", Pal.KOKO, PINK), Part("The Player", game.player.ifEmpty { "you" }, Pal.PLAYER, PEACH),
    when (game.playthrough) { 2 -> Part("The Attic", "yours", Pal.ATTIC, LEMON); 3 -> Part("The Other Room", "yours, the wrong way round", Pal.MIRROR, LEMON); 4 -> Part("The Plain", "nobody's", Pal.PLAIN, LEMON); else -> Part("The Basement", "yours too", Pal.CELLAR, LEMON) },
    when (game.playthrough) { 2 -> Part("Special Guest", "Pazuzu", Pal.PAZUZU, MINT); 3 -> Part("Special Guest", "Lilith", Pal.LILITH, MINT); 4 -> Part("Special Guest", "Buer", Pal.BUER, MINT); else -> Part("The Room", "yours", Pal.ROOM, MINT) },
    Part("The Next Player", "${game.promised}…", Pal.NEXT, LILAC),
)

/**
 * The thanks at the end: a page out of a sticker book, as sweet as it can be, and what it says is not. A sticker at a time;
 * and when the last line is there they all stop blinking, and look at whoever reads it.
 */
@Composable
fun CreditsPanel(game: Ouija) {
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val t = game.credits
    if (t < 0f) return
    val assets = LocalContext.current.assets
    val koko = remember { runCatching { assets.open("koko/k0/body.png").use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = 2 }) }?.asImageBitmap() }.getOrNull() }
    val rows = cast(game)
    val stare = t > LAST
    Plate(Modifier.fillMaxSize()) {
        Canvas(Modifier.fillMaxSize()) { confetti(t); bunting(t) }
        Column(
            Modifier.fillMaxSize().padding(start = 44.dp, end = 44.dp, top = 70.dp, bottom = 14.dp), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Each letter hops in its turn.
            Row { for ((i, c) in "Thanks for playing!".withIndex()) {
                val hop = sin(t * 3.2f - i * 0.45f).coerceAtLeast(0f)
                Text(if (c == ' ') "\u00A0" else "$c", fontSize = 46.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = PARTY[i % PARTY.size], modifier = Modifier.offset(y = (-7 * hop).dp).rotate(3f * sin(t * 1.6f + i)))
            } }
            // Said at once: many take the headset off before Koko comes back to say it.
            if (!game.free && game.playthrough < Pact.RUNS) Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Canvas(Modifier.width(230.dp).height(34.dp)) { for (i in 0 until Pact.RUNS) paw(Offset(size.width * (i + 0.5f) / Pact.RUNS, size.height / 2), size.height * 0.46f, if (i < game.playthrough) PARTY[i] else INK.copy(alpha = 0.13f)) }
                Text(
                    "Game ${game.playthrough} of ${Pact.RUNS} done! Next: ${when (game.playthrough) { 1 -> "The Attic"; 2 -> "The Other Room"; 3 -> "The Plain"; else -> "The Last One" }}",
                    fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Ink.Text, textAlign = TextAlign.Center, maxLines = 1,
                )
            }
            for ((i, r) in rows.withIndex()) Sticker(r, t - (1.6f + 2.2f * i), t, i, stare, koko)
            Text(if (stare) "♥  Nothing here can touch the real world.  ♥" else " ", fontSize = 20.sp, fontWeight = FontWeight.Medium, color = Ink.Cyan, textAlign = TextAlign.Center, maxLines = 1)
        }
    }
}

/** One of the cast, [age] seconds after its turn: it is stuck on with a bounce, on the left and on the right by turns. */
@Composable
private fun Sticker(p: Part, age: Float, t: Float, i: Int, stare: Boolean, koko: ImageBitmap?) {
    val pop = if (age <= 0f) 0f else 1f - exp(-age * 7f) * cos(age * 15f)
    val left = i % 2 == 0
    Row(
        Modifier.fillMaxWidth().height(88.dp).alpha(if (age > 0f) 1f else 0f).scale(pop.coerceIn(0.01f, 1.09f)).rotate(if (left) -1.2f else 1.2f),
        horizontalArrangement = Arrangement.spacedBy(14.dp, if (left) Alignment.Start else Alignment.End), verticalAlignment = Alignment.CenterVertically,
    ) {
        val face: @Composable () -> Unit = { Canvas(Modifier.size(88.dp).rotate(if (stare) 0f else 5f * sin(t * 1.7f + i * 1.9f))) { sticker(p, t + i * 0.9f, stare, koko) } }
        val words: @Composable () -> Unit = {
            Column(
                Modifier.widthIn(min = 210.dp, max = 430.dp).background(p.tint.copy(alpha = 0.55f), RoundedCornerShape(26.dp)).border(2.5.dp, Color.White, RoundedCornerShape(26.dp)).padding(horizontal = 20.dp, vertical = 7.dp),
                horizontalAlignment = if (left) Alignment.Start else Alignment.End,
            ) {
                Text(p.who, fontSize = 17.sp, fontWeight = FontWeight.Medium, color = Ink.Text2, maxLines = 1)
                Text(p.what, fontSize = 27.sp, fontFamily = Display, fontWeight = FontWeight.Bold, color = Ink.Text, maxLines = 1)
            }
        }
        if (left) { face(); words() } else { words(); face() }
    }
}

/** Seconds until the last line. */
private const val LAST = 13.5f

/** Little flags on a string across the top, swinging. */
private fun DrawScope.bunting(t: Float) {
    val n = 13; val w = size.width / n
    fun y(x: Float) = 8f + size.width * 0.045f * (1f - ((x / size.width * 2f) % 1f * 2f - 1f).let { it * it })
    val string = Path().apply { moveTo(0f, y(0f)); for (i in 1..60) { val x = size.width * i / 60; lineTo(x, y(x.coerceAtMost(size.width - 0.5f))) } }
    for (i in 0 until n) {
        val x = w * (i + 0.5f); val top = Offset(x, y(x))
        rotate(6f * sin(t * 1.4f + i * 0.8f), top) {
            drawPath(Path().apply { moveTo(x - w * 0.40f, top.y); lineTo(x + w * 0.40f, top.y); lineTo(x, top.y + w * 0.74f); close() }, PARTY[i % PARTY.size].copy(alpha = 0.85f))
            drawCircle(Color.White.copy(alpha = 0.8f), w * 0.09f, Offset(x, top.y + w * 0.24f))
        }
    }
    drawPath(string, INK.copy(alpha = 0.55f), style = Stroke(size.width * 0.004f, cap = StrokeCap.Round))
}

/** Hearts and dots that sink slowly down the page, pale. */
private fun DrawScope.confetti(t: Float) {
    for (i in 0 until 26) {
        val f = (t * (0.020f + 0.012f * ((i * 0.37f) % 1f)) + i * 0.618f) % 1f
        val at = Offset(size.width * (((i * 0.7549f + 0.13f) % 1f) + 0.02f * sin(t * 0.8f + i)), size.height * f)
        val c = PARTY[i % PARTY.size].copy(alpha = 0.20f)
        if (i % 2 == 0) rotate(20f * sin(t + i), at) { heart(at, size.width * 0.016f, c) } else drawCircle(c, size.width * 0.007f, at)
    }
}

private fun DrawScope.heart(o: Offset, r: Float, c: Color) = drawPath(Path().apply {
    moveTo(o.x, o.y + r); cubicTo(o.x - 1.9f * r, o.y - 0.2f * r, o.x - 0.9f * r, o.y - 1.4f * r, o.x, o.y - 0.45f * r)
    cubicTo(o.x + 0.9f * r, o.y - 1.4f * r, o.x + 1.9f * r, o.y - 0.2f * r, o.x, o.y + r); close()
}, c)

private fun DrawScope.paw(o: Offset, r: Float, c: Color) {
    drawOval(c, Offset(o.x - r * 0.62f, o.y - r * 0.05f), Size(r * 1.24f, r * 1.0f))
    for (k in 0..3) { val a = -2.55f + k * 0.65f; drawCircle(c, r * 0.24f, Offset(o.x + cos(a) * r * 0.86f, o.y + r * 0.22f + sin(a) * r * 0.92f)) }
}

/** The one face they all have: two dots, a blush and a smile. [open] 0..1 of the eyes; staring, they are bigger and have found the reader. */
private fun DrawScope.face(o: Offset, r: Float, open: Float, stare: Boolean, ink: Color = INK, smile: Boolean = true) {
    val e = r * if (stare) 0.24f else 0.16f
    for (s in listOf(-1f, 1f)) {
        val p = Offset(o.x + s * r * 0.38f, o.y)
        if (open < 0.3f) drawLine(ink, p - Offset(e, 0f), p + Offset(e, 0f), r * 0.07f, StrokeCap.Round)
        else { drawOval(ink, Offset(p.x - e, p.y - e * 1.2f * open), Size(2 * e, 2.4f * e * open)); drawCircle(if (ink == INK) Color.White else INK, e * 0.36f, if (stare) p else p + Offset(-e * 0.3f, -e * 0.45f)) }
        drawOval(BLUSH.copy(alpha = 0.75f), Offset(o.x + s * r * 0.62f - r * 0.15f, o.y + r * 0.19f), Size(r * 0.30f, r * 0.17f))
    }
    if (smile) drawArc(ink, 15f, 150f, false, Offset(o.x - r * 0.17f, o.y + r * 0.02f), Size(r * 0.34f, r * 0.30f), style = Stroke(r * 0.065f, cap = StrokeCap.Round))
}

private fun poly(vararg p: Float) = Path().apply { moveTo(p[0], p[1]); for (i in 2 until p.size step 2) lineTo(p[i], p[i + 1]); close() }

/** A round sticker with a white rim, and somebody on it. */
private fun DrawScope.sticker(p: Part, t: Float, stare: Boolean, koko: ImageBitmap?) {
    val c = center; val r = size.minDimension / 2
    drawCircle(INK.copy(alpha = 0.16f), r * 0.98f, c + Offset(0f, r * 0.05f)); drawCircle(Color.White, r * 0.96f, c); drawCircle(p.tint, r * 0.85f, c)
    val open = if (stare) 1f else (abs((t % 3.1f) - 0.12f) / 0.10f).coerceIn(0f, 1f)
    fun at(x: Float, y: Float) = Offset(c.x + x * r, c.y + y * r)
    fun blob(col: Color, x: Float, y: Float, w: Float, h: Float) = drawOval(col, at(x - w, y - h), Size(2 * w * r, 2 * h * r))
    fun shape(col: Color, vararg q: Float) = drawPath(poly(*FloatArray(q.size) { i -> if (i % 2 == 0) c.x + q[i] * r else c.y + q[i] * r }), col)
    fun box(col: Color, x: Float, y: Float, w: Float, h: Float, round: Float = 0.08f) = drawRoundRect(col, at(x, y), Size(w * r, h * r), androidx.compose.ui.geometry.CornerRadius(round * r))
    val body = r * 0.62f
    when (p.pal) {
        Pal.KOKO -> if (koko != null) {
            // Her head, out of her first picture.
            val sw = (koko.width * 0.66f).toInt(); val d = (r * 1.60f).toInt()
            drawImage(koko, IntOffset((koko.width * 0.19f).toInt(), 0), IntSize(sw, sw.coerceAtMost(koko.height)), IntOffset((c.x - d / 2f).toInt(), (c.y - d * 0.50f).toInt()), IntSize(d, d))
        } else { shape(Color(0xFFF0A060), -0.55f, -0.05f, -0.50f, -0.72f, -0.05f, -0.40f); shape(Color(0xFFF0A060), 0.55f, -0.05f, 0.50f, -0.72f, 0.05f, -0.40f); blob(Color(0xFFFFC9A0), 0f, 0.08f, 0.58f, 0.50f); face(at(0f, 0.05f), body, open, stare) }
        Pal.PLAYER -> { heart(at(0f, 0.02f), r * 0.60f, Color(0xFFF2788A)); face(at(0f, -0.05f), body * 0.85f, open, stare) }
        Pal.CELLAR -> {
            // A trapdoor, ajar, and somebody in: two eyes and a wave.
            box(Color(0xFF7A5140), -0.58f, 0.02f, 1.16f, 0.50f); box(Color(0xFF33202B), -0.50f, 0.08f, 1.0f, 0.38f)
            shape(Color(0xFFA9745A), -0.58f, 0.02f, 0.58f, 0.02f, 0.46f, -0.56f, -0.46f, -0.56f); drawCircle(LEMON, r * 0.06f, at(0f, -0.42f))
            face(at(0f, 0.22f), body * 0.62f, open, stare, Color(0xFFFFF3D0))
        }
        Pal.ATTIC -> { shape(Color(0xFFD9705F), 0f, -0.70f, 0.70f, 0.02f, -0.70f, 0.02f); box(Color(0xFFFFF3E0), -0.48f, 0.02f, 0.96f, 0.52f); drawCircle(Color(0xFF33202B), r * 0.17f, at(0f, -0.24f)); drawCircle(LEMON, r * 0.045f, at(-0.055f, -0.24f)); drawCircle(LEMON, r * 0.045f, at(0.055f, -0.24f)); face(at(0f, 0.20f), body * 0.7f, open, stare) }
        Pal.MIRROR -> { blob(Color(0xFFD9A441), 0f, -0.03f, 0.48f, 0.66f); blob(Color(0xFFD8EEF5), 0f, -0.03f, 0.38f, 0.56f); rotate(180f, at(0f, -0.03f)) { face(at(0f, -0.03f), body * 0.68f, open, stare) } }
        Pal.PLAIN -> { drawCircle(Color(0xFF6B5B95), r * 0.85f, c); blob(Color(0xFF9C8BC4), 0f, 0.52f, 0.62f, 0.26f); for (k in 0..5) drawCircle(LEMON, r * (0.03f + 0.02f * (k % 2)), at(0.6f * sin(k * 2.2f), -0.28f + 0.26f * cos(k * 1.7f))); drawCircle(LEMON, r * 0.36f, at(0f, 0.04f)); face(at(0f, 0.0f), body * 0.62f, open, stare) }
        Pal.ROOM -> { shape(Color(0xFF6FBF9A), 0f, -0.68f, 0.68f, -0.10f, -0.68f, -0.10f); box(Color(0xFFFFF8EA), -0.50f, -0.10f, 1.0f, 0.64f); face(at(0f, 0.13f), body * 0.78f, open, stare) }
        Pal.PAZUZU -> {
            // All four wings, beating; the ring on his head, to hang him up by.
            val f = 0.07f * sin(t * 6f)
            for (s in listOf(-1f, 1f)) { shape(Color(0xFF8F6A3A), s * 0.25f, 0.0f, s * 0.80f, -0.52f - f, s * 0.68f, 0.02f); shape(Color(0xFFB08A50), s * 0.25f, 0.18f, s * 0.78f, 0.20f + f, s * 0.50f, 0.50f); shape(Color(0xFFC79A55), s * 0.10f, -0.32f, s * 0.42f, -0.62f, s * 0.42f, -0.18f) }
            drawCircle(Color(0xFF8F6A3A), r * 0.10f, at(0f, -0.52f), style = Stroke(r * 0.06f)); blob(Color(0xFFD9AE68), 0f, 0.05f, 0.46f, 0.48f); face(at(0f, 0.0f), body * 0.78f, open, stare)
            for (s in listOf(-1f, 1f)) shape(Color.White, s * 0.10f, 0.13f, s * 0.02f, 0.13f, s * 0.06f, 0.24f)
        }
        Pal.LILITH -> {
            // An owl, for her feet and the night.
            for (s in listOf(-1f, 1f)) { shape(Color(0xFF5E4B7A), s * 0.12f, -0.38f, s * 0.46f, -0.66f, s * 0.46f, -0.12f); shape(Color(0xFFF2A03D), s * 0.12f, 0.50f, s * 0.30f, 0.50f, s * 0.21f, 0.70f) }
            blob(Color(0xFF5E4B7A), 0f, 0.05f, 0.50f, 0.53f); blob(Color(0xFFEDE4FA), -0.19f, -0.04f, 0.22f, 0.24f); blob(Color(0xFFEDE4FA), 0.19f, -0.04f, 0.22f, 0.24f)
            face(at(0f, -0.04f), body * 0.80f, open, stare, smile = false); shape(Color(0xFFF2A03D), -0.07f, 0.08f, 0.07f, 0.08f, 0f, 0.21f)
        }
        Pal.BUER -> {
            // Five legs, going round.
            rotate(if (stare) 0f else t * 40f, c) { for (k in 0 until 5) rotate(72f * k, c) { box(Color(0xFFC07A3E), -0.09f, -0.80f, 0.18f, 0.50f); box(Color(0xFF6B4030), -0.11f, -0.82f, 0.26f, 0.13f, 0.05f) } }
            for (k in 0 until 12) { val a = k * 0.5236f; drawCircle(Color(0xFFD98B3E), r * 0.15f, at(0.38f * cos(a), 0.38f * sin(a))) }
            blob(Color(0xFFFFD48A), 0f, 0f, 0.38f, 0.38f); face(at(0f, -0.03f), body * 0.70f, open, stare)
        }
        Pal.NEXT -> {
            // Somebody asleep, who does not know yet.
            blob(Color(0xFFFFE3C8), 0f, 0.0f, 0.46f, 0.44f); face(at(0f, 0.0f), body * 0.8f, if (stare) 1f else 0f, stare); box(Color(0xFF8E7CC9), -0.62f, 0.26f, 1.24f, 0.34f, 0.14f)
            if (!stare) for (k in 0..2) { val f = (t * 0.35f + k / 3f) % 1f; val z = at(0.30f + 0.28f * f, -0.36f - 0.32f * f); val q = r * (0.05f + 0.06f * f); drawPath(Path().apply { moveTo(z.x - q, z.y - q); lineTo(z.x + q, z.y - q); lineTo(z.x - q, z.y + q); lineTo(z.x + q, z.y + q) }, INK.copy(alpha = 0.6f * (1f - f)), style = Stroke(r * 0.045f, cap = StrokeCap.Round)) }
        }
        Pal.GONE -> {
            // Where a sticker was: only the line to cut along.
            val dash = Stroke(r * 0.05f, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(r * 0.12f, r * 0.12f)))
            val fox = Path().apply {
                fun to(x: Float, y: Float) = at(x, y).let { lineTo(it.x, it.y) }
                fun bend(x1: Float, y1: Float, x2: Float, y2: Float, x: Float, y: Float) { val u = at(x1, y1); val v = at(x2, y2); val w = at(x, y); cubicTo(u.x, u.y, v.x, v.y, w.x, w.y) }
                at(-0.56f, 0.04f).let { moveTo(it.x, it.y) }; to(-0.50f, -0.70f); to(-0.17f, -0.27f); to(0.17f, -0.27f); to(0.50f, -0.70f); to(0.56f, 0.04f)
                bend(0.54f, 0.34f, 0.20f, 0.56f, 0f, 0.60f); bend(-0.20f, 0.56f, -0.54f, 0.34f, -0.56f, 0.04f); close()
            }
            drawPath(fox, Color.White.copy(alpha = 0.65f)); drawPath(fox, INK.copy(alpha = 0.55f), style = dash)
        }
        Pal.DOG -> {
            for (s in listOf(-1f, 1f)) blob(Color(0xFF2E2430), s * 0.46f, -0.02f, 0.15f, 0.34f)
            blob(Color(0xFF463848), 0f, 0.02f, 0.47f, 0.46f); blob(Color(0xFF6B5A6E), 0f, 0.20f, 0.22f, 0.16f); face(at(0f, -0.04f), body * 0.8f, open, stare, Color(0xFFFFF3D0), smile = false)
            blob(Color(0xFF1C141E), 0f, 0.12f, 0.08f, 0.055f); blob(BLUSH, 0f, 0.35f + 0.02f * sin(t * 9f), 0.08f, 0.12f)
        }
        Pal.GUEST -> {
            // Going home, and waving.
            val up = 0.04f * sin(t * 2.4f)
            drawPath(Path().apply { val a = at(-0.42f, 0.55f + up); moveTo(a.x, a.y); val k = at(-0.46f, -0.72f + up); val m = at(0.46f, -0.72f + up); val e = at(0.42f, 0.55f + up); cubicTo(k.x, k.y, m.x, m.y, e.x, e.y); for (q in listOf(0.28f to 0.42f, 0.14f to 0.56f, 0f to 0.42f, -0.14f to 0.56f, -0.28f to 0.42f)) at(q.first, q.second + up).let { lineTo(it.x, it.y) }; close() }, Color.White)
            blob(Color.White, 0.50f, 0.02f + up + 0.05f * sin(t * 7f), 0.13f, 0.10f); face(at(0f, 0.0f + up), body * 0.75f, open, stare)
        }
        Pal.NOBODY -> { box(Color(0xFF9C7A5A), -0.34f, -0.58f, 0.68f, 0.62f, 0.12f); box(Color(0xFFC9A27C), -0.25f, -0.49f, 0.50f, 0.44f, 0.08f); box(Color(0xFF9C7A5A), -0.42f, 0.06f, 0.84f, 0.16f); box(Color(0xFF7A5C42), -0.38f, 0.20f, 0.11f, 0.40f); box(Color(0xFF7A5C42), 0.27f, 0.20f, 0.11f, 0.40f) }
    }
}
