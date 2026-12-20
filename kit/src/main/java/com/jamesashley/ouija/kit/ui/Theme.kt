package com.jamesashley.ouija.kit.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import com.pico.spatial.ui.design.LocalContentColor
import com.pico.spatial.ui.design.PicoTheme
import com.pico.spatial.ui.design.defaultColorScheme

/**
 * The interface's colours. Each app sets its own [Palette] at start-up ([Ink.palette]); the names are kept from
 * Agent Jones (Cyan is the accent) so the lifted panels keep their calls.
 */
data class Palette(
    val ground: Color = Color(0xFF041016), val raised: Color = Color(0x30A6E9F2), val line: Color = Color(0x6690DDE6),
    val accent: Color = Color(0xFF7FF7EA), val accentDim: Color = Color(0xFF58BDB8), val text: Color = Color(0xFFF0FAFF),
    val text2: Color = Color(0xFFA9C9D0), val warm: Color = Color(0xFFFFB648), val red: Color = Color(0xFFFF7A66),
    val tintTop: Color = Color(0x8F0B2430), val tintLow: Color = Color(0xB8051318),
)

object Ink {
    var palette = Palette()
    val Ground get() = palette.ground
    val Raised get() = palette.raised
    val Line get() = palette.line
    val Cyan get() = palette.accent
    val CyanDim get() = palette.accentDim
    val Text get() = palette.text
    val Text2 get() = palette.text2
    val Amber get() = palette.warm
    val User get() = palette.accent.copy(alpha = 0.18f)
    val Red get() = palette.red
    val TintTop get() = palette.tintTop
    val TintLow get() = palette.tintLow
}

/**
 * The display face: Jost (The Jost Project Authors, SIL Open Font License 1.1, assets/licenses/Jost-OFL.txt), for
 * titles, labels and numbers in Latin script. Body text and all Chinese stay in the system face, which reads better at
 * headset resolution.
 */
val Display = androidx.compose.ui.text.font.FontFamily(
    androidx.compose.ui.text.font.Font(com.jamesashley.ouija.kit.R.font.jost_medium, androidx.compose.ui.text.font.FontWeight.Medium),
    androidx.compose.ui.text.font.Font(com.jamesashley.ouija.kit.R.font.jost_semibold, androidx.compose.ui.text.font.FontWeight.SemiBold),
    androidx.compose.ui.text.font.Font(com.jamesashley.ouija.kit.R.font.jost_bold, androidx.compose.ui.text.font.FontWeight.Bold),
)

private fun scheme() = defaultColorScheme(
    fillPrimary = Ink.Cyan,
    fillSecondary = Ink.Raised,
    fillTertiary = Ink.Raised,
    fillLight = Ink.Raised,
    labelPrimaryLight = Ink.Ground,
    labelPrimary = Ink.Text,
    labelSecondary = Ink.Text2,
    labelTertiary = Ink.Text2,
    labelQuaternary = Ink.Text2,
    lightenHover = Color(1f, 1f, 1f, 0.14f),
    lightenPressed = Color(1f, 1f, 1f, 0.26f),
    error = Ink.Red,
    alert = Ink.Amber,
    passable = Ink.Cyan,
    interaction = Ink.Cyan,
    dividerLine = Ink.Line,
)

@Composable
fun KitTheme(content: @Composable () -> Unit) = PicoTheme(colorScheme = scheme()) {
    CompositionLocalProvider(LocalContentColor provides Ink.Text, content = content)
}
