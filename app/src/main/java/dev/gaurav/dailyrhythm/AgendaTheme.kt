package dev.gaurav.dailyrhythm

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal enum class Appearance(val label: String) {
    SYSTEM("System"), LIGHT("Light"), DARK("Dark");

    companion object {
        const val KEY = "theme.mode"
        fun read(storage: KeyValue) = entries.firstOrNull { it.name == storage.get(KEY) } ?: SYSTEM
    }
}

private val Paper = lightColorScheme(
    primary = Color(0xFF4C55E0), onPrimary = Color.White,
    primaryContainer = Color(0xFFE5E4FF), onPrimaryContainer = Color(0xFF37347D),
    secondary = Color(0xFF8E466E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE2EF), onSecondaryContainer = Color(0xFF57203D),
    tertiary = Color(0xFF875038), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE3CF), onTertiaryContainer = Color(0xFF59331D),
    background = Color(0xFFF7F5FC), onBackground = Color(0xFF191C2B),
    surface = Color(0xFFF7F5FC), onSurface = Color(0xFF191C2B),
    surfaceVariant = Color(0xFFEBE8F5), onSurfaceVariant = Color(0xFF4E5066),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFDFCFF),
    surfaceContainer = Color(0xFFF1EEF9), surfaceContainerHigh = Color(0xFFEAE7F5),
    surfaceContainerHighest = Color(0xFFE3DFEF), outline = Color(0xFF79788D),
    outlineVariant = Color(0xFFD9D5E7), inverseSurface = Color(0xFF2E2D48),
    inverseOnSurface = Color(0xFFF7F5FF), inversePrimary = Color(0xFFBEC5FF)
)

private val Dusk = darkColorScheme(
    primary = Color(0xFFB4BEFE), onPrimary = Color(0xFF24254F),
    primaryContainer = Color(0xFF38385F), onPrimaryContainer = Color(0xFFE5E5FF),
    secondary = Color(0xFFECB6D3), onSecondary = Color(0xFF49283F),
    secondaryContainer = Color(0xFF51354B), onSecondaryContainer = Color(0xFFFFE1F0),
    tertiary = Color(0xFFF5C09C), onTertiary = Color(0xFF492F20),
    tertiaryContainer = Color(0xFF523B2E), onTertiaryContainer = Color(0xFFFFE4D3),
    background = Color(0xFF191929), onBackground = Color(0xFFF1EEFF),
    surface = Color(0xFF191929), onSurface = Color(0xFFF1EEFF),
    surfaceVariant = Color(0xFF343349), onSurfaceVariant = Color(0xFFC0BFD5),
    surfaceContainerLowest = Color(0xFF13131E), surfaceContainerLow = Color(0xFF232337),
    surfaceContainer = Color(0xFF29293D), surfaceContainerHigh = Color(0xFF323247),
    surfaceContainerHighest = Color(0xFF3B3B51), outline = Color(0xFF9694AA),
    outlineVariant = Color(0xFF49495E), inverseSurface = Color(0xFFE7E5F8),
    inverseOnSurface = Color(0xFF302F43), inversePrimary = Color(0xFF4952C8)
)

private val AgendaType = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 42.sp, lineHeight = 48.sp, letterSpacing = (-1.2).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-.6).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .1.sp)
)

@Composable
internal fun AgendaTheme(dark: Boolean = isSystemInDarkTheme(), pureBlack: Boolean = false, content: @Composable () -> Unit) {
    val colors = when {
        dark && pureBlack -> Dusk.copy(background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black)
        dark -> Dusk
        else -> Paper
    }
    MaterialTheme(colorScheme = colors, typography = AgendaType, content = content)
}
