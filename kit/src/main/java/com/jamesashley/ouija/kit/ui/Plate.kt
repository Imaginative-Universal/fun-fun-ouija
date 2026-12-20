package com.jamesashley.ouija.kit.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jamesashley.ouija.kit.Kit
import com.pico.spatial.ui.foundation.material.backgroundMaterial
import com.pico.spatial.ui.platform.Material

/** How long a plate takes to open, ms. */
const val OPEN_MS = 620

/** The open's easing: quick out of the line, settling slowly. */
private val Settle = CubicBezierEasing(0.2f, 0.8f, 0.2f, 1f)

/**
 * The one frame every display stands in ("Lightwork"): a plate of the system's frosted glass (it blurs the real room
 * behind it on the headset) under a faint tint, its edge a bevel lit from above, fine registration marks in the
 * corners, and a soft spill of the accent along the top as if the plate were lit from its own edge. It opens from a
 * line of light across its middle (again when [key] changes).
 *
 * [accent] colours the marks and the opening line (the Harness's panels pass amber). Bridge's plates are solid enamel: [frost]
 * (the system's glass) and [marks] (the corner marks) are off unless asked for.
 * [opens] false: it is simply there, as a caption must be (the first frame of the opening, a red line, could stand for seconds).
 */
@Composable
fun Plate(
    modifier: Modifier = Modifier,
    key: Any? = Unit,
    accent: Color = Ink.Cyan,
    corner: Dp = 26.dp,
    frost: Boolean = false,
    marks: Boolean = false,
    opens: Boolean = true,
    content: @Composable () -> Unit,
) {
    // The opening runs on the clock, not on Compose's frame clock: an Animatable started while its panel was still parked
    // out of sight stopped part way, and the permission card, the captions and the menu stayed two lines of light with
    // nothing between (headset and emulator, 17 Dec). A plain coroutine wakes regardless and the state change redraws.
    val start = remember(key) { System.nanoTime() }
    var now by remember(key) { mutableLongStateOf(start) }
    LaunchedEffect(key) { while (opens && now - start < OPEN_MS * 1_000_000L) { delay(16); now = System.nanoTime() } }
    val openK = if (!opens) 1f else Settle.transform(((now - start) / (OPEN_MS * 1_000_000f)).coerceIn(0f, 1f))
    // Read the tick so the frame redraws with the panel: the noir look changes [Ink]'s colours, which Compose cannot see.
    @Suppress("UNUSED_VARIABLE") val tick = Kit.tick
    val shape = RoundedCornerShape(corner)
    val bevel = Brush.verticalGradient(0f to Color.White.copy(alpha = 0.62f), 0.18f to Ink.Line, 1f to Color.White.copy(alpha = 0.10f))
    Box(
        modifier
            .drawWithContent {
                val k = openK
                if (k >= 1f) { drawContent(); return@drawWithContent }
                val mid = size.height / 2f
                val half = mid * k
                clipRect(top = mid - half, bottom = mid + half) { this@drawWithContent.drawContent() }
                // The opening's two edges: bright lines of light that fade as the plate settles.
                val a = (1f - k).coerceIn(0f, 1f)
                val w = 2.dp.toPx()
                for (y in listOf(mid - half, mid + half)) {
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = a), Color.White.copy(alpha = a), accent.copy(alpha = a), Color.Transparent)),
                        topLeft = Offset(0f, y - w / 2), size = Size(size.width, w))
                }
            }
            .clip(shape)
            .then(if (frost) Modifier.backgroundMaterial(enable = true, style = Material.Regular) else Modifier)
            .background(Brush.verticalGradient(0f to Ink.TintTop, 1f to Ink.TintLow))
            .drawBehind { plateLight(accent, marks) }
            .border(1.5.dp, bevel, shape),
    ) { content() }
}

/**
 * The plate's light, drawn behind its content: a spill of the accent along the top edge, a fine inner highlight under
 * the bevel, and registration marks (small corner angles and a centred tick on the top and bottom edges).
 */
private fun DrawScope.plateLight(accent: Color, marks: Boolean) {
    val w = size.width; val h = size.height
    drawRect(Brush.verticalGradient(listOf(accent.copy(alpha = 0.10f), Color.Transparent), startY = 0f, endY = h * 0.35f))
    drawLine(Color.White.copy(alpha = 0.22f), Offset(w * 0.06f, 3.dp.toPx()), Offset(w * 0.94f, 3.dp.toPx()), 1f)
    if (!marks) return
    val inset = 12.dp.toPx(); val arm = 12.dp.toPx(); val sw = 1.6.dp.toPx()
    val c = accent.copy(alpha = 0.85f)
    for ((x, y, dx, dy) in listOf(floatArrayOf(inset, inset, 1f, 1f), floatArrayOf(w - inset, inset, -1f, 1f),
            floatArrayOf(inset, h - inset, 1f, -1f), floatArrayOf(w - inset, h - inset, -1f, -1f))) {
        drawLine(c, Offset(x, y), Offset(x + dx * arm, y), sw)
        drawLine(c, Offset(x, y), Offset(x, y + dy * arm), sw)
    }
    val t = 5.dp.toPx()
    drawLine(c, Offset(w / 2, inset - t / 2), Offset(w / 2, inset + t / 2), sw)
    drawLine(c, Offset(w / 2, h - inset - t / 2), Offset(w / 2, h - inset + t / 2), sw)
}

