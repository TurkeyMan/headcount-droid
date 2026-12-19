// The design tokens: every colour, size and text style the interface uses is named here once.
// The names and values follow the web client's tokens.css, so the two read as one product.
// What differs is size: a row here is tall enough for a thumb.
package io.github.turkeyman.headcount.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.turkeyman.headcount.core.model.Tone

/**
 * A colour scheme. Each names the same things: surfaces from the back of the window forward (ground, panel, surface,
 * raised), what is selected (shown in reverse, as on an old terminal), lines, three inks, the one accent, the bar
 * (dark in every scheme: the fixed landmark of the screen), and what each state and each maker of models looks like.
 */
@Immutable
data class HcColors(
    val dark: Boolean,
    val ground: Color, val panel: Color, val surface: Color, val raised: Color,
    val pressed: Color, val selected: Color, val selectedInk: Color, val scrim: Color,
    val line: Color, val lineStrong: Color,
    val ink: Color, val ink2: Color, val ink3: Color,
    val accent: Color, val accentInk: Color, val accentSoft: Color,
    val barGround: Color, val barInk: Color, val barInkStrong: Color,
    val shadow: Color,
    val working: Color, val waiting: Color, val failed: Color, val idle: Color,
    val waitingSoft: Color, val failedSoft: Color,
    val makers: Map<String, Color>,
) {
    fun tone(tone: Tone): Color = when (tone) { Tone.Working -> working; Tone.Waiting -> waiting; Tone.Failed -> failed; Tone.None -> ink2 }
    fun maker(name: String): Color = makers[name] ?: ink2
}

/** Slate: cool greys, ink and a hot accent. The light scheme. */
val Slate = HcColors(
    dark = false,
    ground = Color(0xFFAEB7C2), panel = Color(0xFFDDE3EA), surface = Color(0xFFF3F5F8), raised = Color(0xFFFBFCFD),
    pressed = Color(0x21101C30), selected = Color(0xFF131820), selectedInk = Color(0xFFF3F5F8), scrim = Color(0x6B0C121C),
    line = Color(0xFFB4BDC9), lineStrong = Color(0xFF131820),
    ink = Color(0xFF131820), ink2 = Color(0xFF485261), ink3 = Color(0xFF6B7686),
    accent = Color(0xFFE03E0B), accentInk = Color.White, accentSoft = Color(0x24E03E0B),
    barGround = Color(0xFF131820), barInk = Color(0xFF98A3B3), barInkStrong = Color.White,
    shadow = Color(0x8C0C121C),
    working = Color(0xFF1F8A3B), waiting = Color(0xFFB36B00), failed = Color(0xFFC92A2A), idle = Color(0xFF8A94A3),
    waitingSoft = Color(0x38F0AA28), failedSoft = Color(0x1FC92A2A),
    makers = mapOf("anthropic" to Color(0xFFD9480F), "openai" to Color(0xFF0B8F6A), "google" to Color(0xFF1C6FD6), "xai" to Color(0xFF23272E)),
)

/** Midnight: cool and dark, selection in cyan. The dark scheme. */
val Midnight = HcColors(
    dark = true,
    ground = Color(0xFF05070B), panel = Color(0xFF0F141C), surface = Color(0xFF151B25), raised = Color(0xFF1C2431),
    pressed = Color(0x21C8E1FF), selected = Color(0xFF3DD6F5), selectedInk = Color(0xFF06141A), scrim = Color(0x99000000),
    line = Color(0xFF273140), lineStrong = Color(0xFF6F7F95),
    ink = Color(0xFFE4EBF5), ink2 = Color(0xFFA3B0C2), ink3 = Color(0xFF7C899D),
    accent = Color(0xFFFF6B35), accentInk = Color(0xFF1A0B04), accentSoft = Color(0x2EFF6B35),
    barGround = Color.Black, barInk = Color(0xFF8794A8), barInkStrong = Color.White,
    shadow = Color(0xCC000000),
    working = Color(0xFF69DB7C), waiting = Color(0xFFFFC94D), failed = Color(0xFFFF7B72), idle = Color(0xFF6B788C),
    waitingSoft = Color(0x29FFC94D), failedSoft = Color(0x26FF7B72),
    makers = mapOf("anthropic" to Color(0xFFFF8A3D), "openai" to Color(0xFF3DDC97), "google" to Color(0xFF6AA9FF), "xai" to Color(0xFFE9ECEF)),
)

/** The stripes of the mark. */
val Stripes = listOf(Color(0xFFF2B233), Color(0xFFE8590C), Color(0xFFC2255C), Color(0xFF0B7285))

@Immutable
data class HcType(
    val body: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp),
    val strong: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold),
    val small: TextStyle = TextStyle(fontSize = 13.sp, lineHeight = 17.sp),
    val tiny: TextStyle = TextStyle(fontSize = 11.sp, lineHeight = 14.sp),
    /** A section or screen name: small, heavy, upper case, spaced. The text is given in upper case by the caller. */
    val heading: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.2.sp),
    val title: TextStyle = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = 1.sp),
    val large: TextStyle = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold),
    val mono: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
)

/** Sizes. Corners are nearly square and anything tapped is at least [touch] high. */
object Dim {
    val touch = 48.dp
    val row = 52.dp        // a one-line row
    val rowTall = 64.dp    // a two-line row
    val bar = 56.dp        // the top bar and the bottom bar
    val pad = 14.dp        // the space at the sides of the screen
    val gap = 8.dp
    val radius = 2.dp
    val line = 1.dp
}

private val LocalColors = staticCompositionLocalOf { Slate }
private val LocalType = staticCompositionLocalOf { HcType() }

/** The theme in force: `Hc.colors.ink`, `Hc.type.body`. */
object Hc {
    val colors: HcColors @Composable @ReadOnlyComposable get() = LocalColors.current
    val type: HcType @Composable @ReadOnlyComposable get() = LocalType.current
}

@Composable
fun HeadcountTheme(colors: HcColors, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalColors provides colors, LocalType provides HcType(), content = content)
}
