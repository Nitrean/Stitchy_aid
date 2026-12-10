package io.github.nitrean.stitchyaid.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

/** Gently rounded corners: friendly without looking like a toy. */
private val Soft = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

// Large type everywhere. These are sp, so the phone's own font size setting makes them bigger still.
private val BigType = Typography(
    displaySmall = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.25).sp),
    headlineSmall = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    titleLarge = TextStyle(fontSize = 26.sp, lineHeight = 34.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold),
    titleSmall = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 22.sp, lineHeight = 32.sp),
    bodyMedium = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
    bodySmall = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
    labelLarge = TextStyle(fontSize = 21.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 19.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 17.sp, lineHeight = 24.sp, fontWeight = FontWeight.Medium),
)

/** Sizes that keep everything easy to see and easy to hit with a finger. */
object Sizes {
    val TouchTarget = 64.dp
    val BigButtonHeight = 76.dp
    val Gap = 16.dp
    val ScreenPadding = 24.dp
    val Icon = 32.dp
    /** Width classes (docs/ARCHITECTURE.md, rule L1): from here a side panel or second column fits. */
    val Medium = 600.dp
    /** From here: wide side panels, two-column pages, bigger tiles. */
    val Expanded = 840.dp
}

@Composable
fun StitchyTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) Dark else Light,
        typography = BigType,
        shapes = Soft,
        content = content,
    )
}
