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
    primary = Color(0xFF176552), onPrimary = Color.White,
    primaryContainer = Color(0xFFD1EBDF), onPrimaryContainer = Color(0xFF104C3A),
    secondary = Color(0xFF80532F), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFFE6C7), onSecondaryContainer = Color(0xFF573518),
    tertiary = Color(0xFF486579), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFDDECF2), onTertiaryContainer = Color(0xFF27475B),
    background = Color(0xFFF4F6F1), onBackground = Color(0xFF192F2B),
    surface = Color(0xFFF4F6F1), onSurface = Color(0xFF192F2B),
    surfaceVariant = Color(0xFFE3EBE5), onSurfaceVariant = Color(0xFF50615B),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFCFDF9),
    surfaceContainer = Color(0xFFEDF2EB), surfaceContainerHigh = Color(0xFFE3EAE4),
    surfaceContainerHighest = Color(0xFFDBE4DE), outline = Color(0xFF75857C),
    outlineVariant = Color(0xFFD0DBD3), inverseSurface = Color(0xFF1A3936),
    inverseOnSurface = Color(0xFFF0F7F1), inversePrimary = Color(0xFF9ADDC4)
)

private val Dusk = darkColorScheme(
    primary = Color(0xFF9CDCC2), onPrimary = Color(0xFF073B2E),
    primaryContainer = Color(0xFF254D40), onPrimaryContainer = Color(0xFFC8F2DF),
    secondary = Color(0xFFF2BD88), onSecondary = Color(0xFF472B14),
    secondaryContainer = Color(0xFF4E3C2C), onSecondaryContainer = Color(0xFFFFDFC3),
    tertiary = Color(0xFFA6CADA), onTertiary = Color(0xFF163C4A),
    tertiaryContainer = Color(0xFF28434C), onTertiaryContainer = Color(0xFFCEE8F3),
    background = Color(0xFF101B1B), onBackground = Color(0xFFE2EFE8),
    surface = Color(0xFF101B1B), onSurface = Color(0xFFE2EFE8),
    surfaceVariant = Color(0xFF2D3C38), onSurfaceVariant = Color(0xFFB1C3BA),
    surfaceContainerLowest = Color(0xFF0E1716), surfaceContainerLow = Color(0xFF192824),
    surfaceContainer = Color(0xFF1F302C), surfaceContainerHigh = Color(0xFF293A35),
    surfaceContainerHighest = Color(0xFF34453F), outline = Color(0xFF91A398),
    outlineVariant = Color(0xFF3A4E45), inverseSurface = Color(0xFFD9ECE0),
    inverseOnSurface = Color(0xFF1F3830), inversePrimary = Color(0xFF2D6753)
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
