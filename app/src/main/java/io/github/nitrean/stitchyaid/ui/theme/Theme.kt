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

// Emerald theme. Every text/background pair is at least 7:1 (WCAG AAA) for older eyes.
private val Light = lightColorScheme(
    primary = Color(0xFF065F46),            // emerald 800
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD1FAE5),   // emerald 100
    onPrimaryContainer = Color(0xFF022C22),
    secondary = Color(0xFF8A3B0B),          // warm copper, for Undo and highlights
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE8D6),
    onSecondaryContainer = Color(0xFF3A1300),
    tertiary = Color(0xFF115E59),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFCCFBF1),
    onTertiaryContainer = Color(0xFF042F2E),
    background = Color(0xFFF3FAF6),
    onBackground = Color(0xFF111A16),
    surface = Color(0xFFF3FAF6),
    onSurface = Color(0xFF111A16),
    surfaceVariant = Color(0xFFE2F2EA),
    onSurfaceVariant = Color(0xFF1F2E27),
    outline = Color(0xFF3B5249),
    error = Color(0xFFA0001C),
    onError = Color.White,
)

private val Dark = darkColorScheme(
    primary = Color(0xFF6EE7B7),
    onPrimary = Color(0xFF022C22),
    primaryContainer = Color(0xFF065F46),
    onPrimaryContainer = Color.White,
    secondary = Color(0xFFFFC09A),
    onSecondary = Color(0xFF3A1300),
    secondaryContainer = Color(0xFF6B2C05),
    onSecondaryContainer = Color.White,
    tertiary = Color(0xFF5EEAD4),
    onTertiary = Color(0xFF042F2E),
    tertiaryContainer = Color(0xFF115E59),
    onTertiaryContainer = Color.White,
    background = Color(0xFF0C1512),
    onBackground = Color(0xFFF0F7F3),
    surface = Color(0xFF0C1512),
    onSurface = Color(0xFFF0F7F3),
    surfaceVariant = Color(0xFF1B2A24),
    onSurfaceVariant = Color(0xFFE2EEE8),
    outline = Color(0xFFB8CFC4),
    error = Color(0xFFFFB3B8),
    onError = Color(0xFF5C0010),
)

/** Soft, rounded corners everywhere: buttons are pills, cards are bubbles. */
private val Bubbly = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(16.dp),
    medium = RoundedCornerShape(24.dp),
    large = RoundedCornerShape(28.dp),
    extraLarge = RoundedCornerShape(36.dp),
)

// Large type everywhere. These are sp, so the tablet's own font size setting makes them bigger still.
private val BigType = Typography(
    displaySmall = TextStyle(fontSize = 40.sp, lineHeight = 48.sp, fontWeight = FontWeight.Bold),
    headlineMedium = TextStyle(fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold),
    headlineSmall = TextStyle(fontSize = 30.sp, lineHeight = 38.sp, fontWeight = FontWeight.Bold),
    titleLarge = TextStyle(fontSize = 28.sp, lineHeight = 36.sp, fontWeight = FontWeight.SemiBold),
    titleMedium = TextStyle(fontSize = 24.sp, lineHeight = 32.sp, fontWeight = FontWeight.SemiBold),
    bodyLarge = TextStyle(fontSize = 22.sp, lineHeight = 32.sp),
    bodyMedium = TextStyle(fontSize = 20.sp, lineHeight = 28.sp),
    bodySmall = TextStyle(fontSize = 18.sp, lineHeight = 26.sp),
    labelLarge = TextStyle(fontSize = 22.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold),
    labelMedium = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold),
)

/** Sizes that keep everything easy to see and easy to hit with a finger. */
object Sizes {
    val TouchTarget = 64.dp
    val BigButtonHeight = 76.dp
    val Gap = 16.dp
    val ScreenPadding = 24.dp
    val Icon = 32.dp
}

@Composable
fun StitchyTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) Dark else Light,
        typography = BigType,
        shapes = Bubbly,
        content = content,
    )
}
