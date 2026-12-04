package app.echostone.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// "Cave at night, fire inside": deep violet stone, golden ember light, lavender lines, magenta glow.
val CaveDeep = Color(0xFF1A1236)
val Cave = Color(0xFF231947)
val CaveRaised = Color(0xFF2F2361)
val CaveHigh = Color(0xFF3B2E78)
val CaveLine = Color(0xFF4A3C93)
val Lavender = Color(0xFF9C8CFF)
val LavenderSoft = Color(0xFFB9AEF0)
val Ember = Color(0xFFFFC83D)       // primary: fire light
val EmberGlow = Color(0xFFFFE592)
val Flame = Color(0xFFFF8F3F)
val Magenta = Color(0xFFCB63DA)
val Moonlight = Color(0xFFF4EFFF)
val Dusk = Color(0xFFB0A5DC)
val Alarm = Color(0xFFFF4D63)
val AlarmDeep = Color(0xFF8D1E36)
val Moss = Color(0xFF5EE0A6)        // "connected" — the only green, used sparingly

// Legacy names used across screens
val Signal = Moss
val Amber = Ember
val Emergency = Alarm
val EmergencyDark = AlarmDeep

private val Colors = darkColorScheme(
    primary = Ember, onPrimary = CaveDeep, primaryContainer = CaveHigh, onPrimaryContainer = EmberGlow,
    secondary = Lavender, onSecondary = CaveDeep, secondaryContainer = CaveRaised, onSecondaryContainer = Moonlight,
    tertiary = Magenta, onTertiary = Moonlight,
    error = Alarm, onError = Color.White, errorContainer = AlarmDeep, onErrorContainer = Color(0xFFFFD9DE),
    background = CaveDeep, onBackground = Moonlight,
    surface = CaveDeep, onSurface = Moonlight,
    surfaceVariant = CaveRaised, onSurfaceVariant = Dusk,
    surfaceContainerLowest = Color(0xFF140E2B), surfaceContainerLow = Cave, surfaceContainer = Cave,
    surfaceContainerHigh = CaveRaised, surfaceContainerHighest = CaveHigh,
    outline = CaveLine, outlineVariant = Color(0xFF33285F),
    inverseSurface = Moonlight, inverseOnSurface = CaveDeep, inversePrimary = Flame,
)

private val Rounded = FontFamily.SansSerif

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.Black, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = 1.sp),
    headlineLarge = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 28.sp, lineHeight = 34.sp),
    headlineSmall = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp, letterSpacing = 0.5.sp),
    titleMedium = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = Rounded, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = Rounded, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.8.sp),
    labelSmall = TextStyle(fontFamily = Rounded, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.6.sp),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(12.dp), medium = RoundedCornerShape(20.dp), large = RoundedCornerShape(28.dp),
)

/** Echo Stone is always "night in the cave" — one dark theme, by design. */
@Composable
fun EchoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = AppTypography, shapes = AppShapes) {
        // Default text colour for screens drawn straight on the night sky (no Surface behind them).
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Moonlight, content = content)
    }
}
