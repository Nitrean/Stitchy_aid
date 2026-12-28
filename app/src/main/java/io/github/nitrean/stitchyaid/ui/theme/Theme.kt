package io.github.nitrean.stitchyaid.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.nitrean.stitchyaid.data.AppSettings
import io.github.nitrean.stitchyaid.data.ThemeChoice

// Fresh and clean: white paper, soft grey surfaces, one calm emerald accent.
// Every text/background pair is at least 7:1 (WCAG AAA) for older eyes; hairlines are only decoration.
private val Light = lightColorScheme(
    primary = Color(0xFF065F46),            // emerald 800
    onPrimary = Color.White,
    primaryContainer = Color(0xFFE6F4EE),
    onPrimaryContainer = Color(0xFF022C22),
    secondary = Color(0xFF8A3B0B),          // warm copper, for Undo and highlights
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBEADF),
    onSecondaryContainer = Color(0xFF3A1300),
    tertiary = Color(0xFF115E59),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFE3F5F2),
    onTertiaryContainer = Color(0xFF042F2E),
    background = Color(0xFFFBFBF9),
    onBackground = Color(0xFF15191A),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF15191A),
    surfaceVariant = Color(0xFFF2F4F2),
    onSurfaceVariant = Color(0xFF2E3633),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF7F8F6),
    surfaceContainer = Color(0xFFF2F4F2),
    surfaceContainerHigh = Color(0xFFECEFEC),
    surfaceContainerHighest = Color(0xFFE6E9E6),
    outline = Color(0xFF5E6B65),
    outlineVariant = Color(0xFFDDE2DE),
    error = Color(0xFFA0001C),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6EE7B7),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF113D30),
    onPrimaryContainer = Color(0xFFE6F4EE),
    secondary = Color(0xFFFFC09A),
    onSecondary = Color(0xFF3A1300),
    secondaryContainer = Color(0xFF4A2410),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF113F3C),
    onTertiaryContainer = Color.White,
    background = Color(0xFF111413),
    onBackground = Color(0xFFF0F3F1),
    surface = Color(0xFF181C1A),
    onSurface = Color(0xFFF0F3F1),
    surfaceVariant = Color(0xFF222826),
    onSurfaceVariant = Color(0xFFE0E7E3),
    surfaceContainerLowest = Color(0xFF0C0F0E),
    surfaceContainerLow = Color(0xFF181C1A),
    surfaceContainer = Color(0xFF1D2220),
    surfaceContainerHigh = Color(0xFF242A27),
    surfaceContainerHighest = Color(0xFF2C3330),
    outline = Color(0xFFA9B6B0),
    outlineVariant = Color(0xFF333B38),
    error = Color(0xFFFFB3B8),
    onError = Color(0xFF5C0010),
)

// High contrast: pure black and white, one strong accent, and visible edges (outlineVariant is as strong as outline).
private val LightContrast = Light.copy(
    primary = Color(0xFF003D2B), primaryContainer = Color(0xFFD5F2E4), onPrimaryContainer = Color.Black,
    secondary = Color(0xFF6B2500), secondaryContainer = Color(0xFFFFE9D9), onSecondaryContainer = Color.Black,
    background = Color.White, onBackground = Color.Black, surface = Color.White, onSurface = Color.Black,
    surfaceVariant = Color.White, onSurfaceVariant = Color.Black,
    surfaceContainerLow = Color.White, surfaceContainer = Color(0xFFF4F4F4),
    surfaceContainerHigh = Color(0xFFEAEAEA), surfaceContainerHighest = Color(0xFFDADADA),
    outline = Color.Black, outlineVariant = Color.Black, error = Color(0xFF8A0014),
)

// Yellow on black is what many people with low vision read best.
private val DarkContrast = Dark.copy(
    primary = Color(0xFFFFE500), onPrimary = Color.Black, primaryContainer = Color(0xFF332E00), onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFC09A), onSecondary = Color.Black, secondaryContainer = Color(0xFF3A1D0C),
    background = Color.Black, onBackground = Color.White, surface = Color.Black, onSurface = Color.White,
    surfaceVariant = Color.Black, onSurfaceVariant = Color.White, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color.Black, surfaceContainer = Color(0xFF101010),
    surfaceContainerHigh = Color(0xFF1C1C1C), surfaceContainerHighest = Color(0xFF3A3A3A),
    outline = Color.White, outlineVariant = Color.White,
)

/** Gently rounded corners: friendly without looking like a toy. */
private val Soft = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

/**
 * The type scale. Sizes are sp, so the phone's own font size setting counts too; [factor] is the
 * text size picked in Needlework (Settings, Easier to see). The smallest words are 16 sp.
 */
private fun bigType(factor: Float, bold: Boolean): Typography {
    val heavy = if (bold) FontWeight.ExtraBold else FontWeight.SemiBold
    val plain = if (bold) FontWeight.Bold else FontWeight.Normal
    fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(fontSize = (size * factor).sp, lineHeight = (line * factor).sp, fontWeight = weight)
    return Typography(
        displaySmall = style(40, 46, heavy),
        headlineMedium = style(30, 38, heavy),
        headlineSmall = style(26, 33, heavy),
        titleLarge = style(23, 30, heavy),
        titleMedium = style(20, 27, heavy),
        titleSmall = style(19, 25, heavy),
        bodyLarge = style(19, 27, plain),
        bodyMedium = style(18, 25, plain),
        bodySmall = style(17, 23, plain),
        labelLarge = style(19, 25, heavy),
        labelMedium = style(17, 22, heavy),
        labelSmall = style(16, 21, heavy),
    )
}

/** What the stitcher picked to see better, for layouts and drawing that need more than the type scale. */
data class Ease(val text: Float = 1f, val contrast: Boolean = false)

val LocalEase = staticCompositionLocalOf { Ease() }

/** How much bigger words are than standard, from Needlework's own setting and the phone's together. */
@Composable
@ReadOnlyComposable
fun textRoom(): Float = LocalEase.current.text * LocalDensity.current.fontScale

/** Widths that hold words grow with the text, but only half as fast, so big text doesn't push out the chart. */
@Composable
@ReadOnlyComposable
private fun widthRoom(): Float = 1f + (textRoom() - 1f).coerceAtLeast(0f) * 0.5f

/** This width, made wider for big text. */
@Composable
@ReadOnlyComposable
fun Dp.roomy(): Dp = this * widthRoom()

/** Rule L1: two panes side by side fit in this width, given how big the words are. */
@Composable
@ReadOnlyComposable
fun fitsTwoPanes(width: Dp): Boolean = width >= Sizes.Medium.roomy()

/** Rule L1: room for wide side panels and more columns. */
@Composable
@ReadOnlyComposable
fun fitsWidePanes(width: Dp): Boolean = width >= Sizes.Expanded.roomy()

/** The edge round panels and buttons: a hairline, or a clear line with high contrast. */
@Composable
@ReadOnlyComposable
fun edge(): BorderStroke = BorderStroke(if (LocalEase.current.contrast) 2.dp else 1.dp, MaterialTheme.colorScheme.outlineVariant)

/** Sizes that keep everything easy to see and easy to hit with a finger. */
object Sizes {
    val TouchTarget = 60.dp
    val BigButtonHeight = 68.dp
    val Gap = 14.dp
    val ScreenPadding = 16.dp
    /** Lines of text and forms are never wider than this (rule L2). */
    val ReadingWidth = 760.dp
    /** Width classes (docs/ARCHITECTURE.md, rule L1): from here a side panel or second column fits. */
    val Medium = 600.dp
    /** From here: wide side panels, two-column pages, bigger tiles. */
    val Expanded = 840.dp
}

@Composable
fun StitchyTheme(
    dark: Boolean = isSystemInDarkTheme(),
    contrast: Boolean = false,
    textFactor: Float = 1f,
    bold: Boolean = false,
    content: @Composable () -> Unit,
) {
    val type = remember(textFactor, bold) { bigType(textFactor, bold) }
    CompositionLocalProvider(LocalEase provides Ease(textFactor, contrast)) {
        MaterialTheme(
            colorScheme = if (dark) (if (contrast) DarkContrast else Dark) else (if (contrast) LightContrast else Light),
            typography = type,
            shapes = Soft,
            content = content,
        )
    }
}

/** The theme as picked in Settings, and how the chart is drawn to go with it. */
@Composable
fun StitchyTheme(settings: AppSettings, content: @Composable () -> Unit) {
    val dark = when (settings.theme) {
        ThemeChoice.LIGHT -> false
        ThemeChoice.DARK -> true
        ThemeChoice.SYSTEM -> isSystemInDarkTheme()
    }
    StitchyTheme(dark, settings.highContrast, settings.textSize.factor, settings.boldText, content)
}
