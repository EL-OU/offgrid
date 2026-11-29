package app.offgrid.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Signal = Color(0xFF2BD9A0)       // mesh / healthy link
val SignalDim = Color(0xFF15745A)
val Night = Color(0xFF0B1117)
val NightSurface = Color(0xFF131C24)
val NightSurface2 = Color(0xFF1B2731)
val Mist = Color(0xFF9FB3C1)
val Emergency = Color(0xFFE5383B)
val EmergencyDark = Color(0xFF8E1B1D)
val Amber = Color(0xFFFFB547)

private val DarkColors = darkColorScheme(
    primary = Signal, onPrimary = Night, primaryContainer = SignalDim, onPrimaryContainer = Color(0xFFD7FFF1),
    secondary = Color(0xFF7CC4FF), onSecondary = Night,
    tertiary = Amber, onTertiary = Night,
    error = Emergency, onError = Color.White, errorContainer = EmergencyDark, onErrorContainer = Color(0xFFFFDAD6),
    background = Night, onBackground = Color(0xFFE6EEF3),
    surface = Night, onSurface = Color(0xFFE6EEF3),
    surfaceVariant = NightSurface2, onSurfaceVariant = Mist,
    surfaceContainer = NightSurface, surfaceContainerHigh = NightSurface2, surfaceContainerLow = Color(0xFF0F171E),
    outline = Color(0xFF3A4A56), outlineVariant = Color(0xFF26333D),
)

private val LightColors = lightColorScheme(
    primary = Color(0xFF00785A), onPrimary = Color.White, primaryContainer = Color(0xFFB4F5DC), onPrimaryContainer = Color(0xFF002118),
    secondary = Color(0xFF00629D), tertiary = Color(0xFF8A5100),
    error = Color(0xFFC62828), errorContainer = Color(0xFFFFDAD6),
    background = Color(0xFFF6F9FB), surface = Color(0xFFF6F9FB), surfaceVariant = Color(0xFFDCE5EB),
    surfaceContainer = Color(0xFFEAF0F4), surfaceContainerHigh = Color(0xFFE1E9EE),
)

private val AppTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-0.5).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Medium, fontSize = 11.sp, letterSpacing = 0.4.sp),
)

@Composable
fun OffgridTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppTypography, content = content)
}
