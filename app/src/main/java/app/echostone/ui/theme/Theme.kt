package app.echostone.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---- Echo Stone "Deep Water" palette: teal-black depths, frosted glass, indigo → cyan light ----
val Abyss = Color(0xFF03070E)
val Deep = Color(0xFF071321)
val TealTop = Color(0xFF0D3A4D)
val TealMid = Color(0xFF0A2233)
val Indigo = Color(0xFF6355FF)
val Cyan = Color(0xFF2DBDF7)
val Violet = Color(0xFF9B6BFF)
val Rose = Color(0xFFFF5C8A)
val Ink = Color(0xFFF5F8FC)
val Muted = Color(0xFF8DA2B5)
val GlassFill = Color(0x14FFFFFF)      // ~8 % white
val GlassFillStrong = Color(0x24FFFFFF)
val GlassBorder = Color(0x22FFFFFF)
val Alarm = Color(0xFFFF4D63)
val AlarmDeep = Color(0xFF7A1A2C)
val Moss = Color(0xFF3EE0A0)
val Gold = Color(0xFFFFC83D)

val AccentGradient = Brush.horizontalGradient(listOf(Indigo, Cyan))
val AccentGradientDiag = Brush.linearGradient(listOf(Indigo, Violet, Cyan))

// Names used across existing screens
val CaveDeep = Abyss
val Cave = Deep
val CaveRaised = Color(0xFF0E1E2E)
val CaveHigh = Color(0xFF15293C)
val CaveLine = Color(0xFF223A50)
val Lavender = Violet
val LavenderSoft = Color(0xFFC7B8FF)
val Ember = Cyan
val EmberGlow = Color(0xFF9BE3FF)
val Flame = Color(0xFFFF8F3F)
val Magenta = Color(0xFFCB63DA)
val Moonlight = Ink
val Dusk = Muted
val Signal = Moss
val Amber = Gold
val Emergency = Alarm
val EmergencyDark = AlarmDeep

private val Colors = darkColorScheme(
    primary = Indigo, onPrimary = Color.White, primaryContainer = Color(0xFF2A2470), onPrimaryContainer = Color(0xFFDCD8FF),
    secondary = Cyan, onSecondary = Abyss, secondaryContainer = Color(0xFF0F3550), onSecondaryContainer = Color(0xFFCDEFFF),
    tertiary = Violet, onTertiary = Color.White,
    error = Alarm, onError = Color.White, errorContainer = AlarmDeep, onErrorContainer = Color(0xFFFFD9DE),
    // Transparent so the app-wide deep-water gradient shows through every screen.
    background = Color.Transparent, onBackground = Ink,
    surface = Color.Transparent, onSurface = Ink,
    surfaceVariant = Color(0xFF13263A), onSurfaceVariant = Muted,
    surfaceContainerLowest = Abyss, surfaceContainerLow = Color(0xFF0A1826), surfaceContainer = Color(0xFF0D1D2D),
    surfaceContainerHigh = Color(0xFF12263A), surfaceContainerHighest = Color(0xFF183048),
    outline = Color(0xFF29425A), outlineVariant = Color(0xFF1A2E42),
    inverseSurface = Ink, inverseOnSurface = Abyss, inversePrimary = Cyan, scrim = Color(0xCC000000),
)

private val F = FontFamily.SansSerif

private val AppTypography = Typography(
    displaySmall = TextStyle(fontFamily = F, fontWeight = FontWeight.Bold, fontSize = 34.sp, lineHeight = 40.sp, letterSpacing = (-0.5).sp),
    headlineLarge = TextStyle(fontFamily = F, fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.4).sp),
    headlineSmall = TextStyle(fontFamily = F, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontFamily = F, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = F, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontFamily = F, fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontFamily = F, fontSize = 14.sp, lineHeight = 20.sp),
    labelLarge = TextStyle(fontFamily = F, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, letterSpacing = 0.2.sp),
    labelSmall = TextStyle(fontFamily = F, fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.3.sp),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp), small = RoundedCornerShape(14.dp), medium = RoundedCornerShape(22.dp),
    large = RoundedCornerShape(30.dp), extraLarge = RoundedCornerShape(36.dp),
)

@Composable
fun EchoTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Colors, typography = AppTypography, shapes = AppShapes) {
        CompositionLocalProvider(LocalContentColor provides Ink, content = content)
    }
}
