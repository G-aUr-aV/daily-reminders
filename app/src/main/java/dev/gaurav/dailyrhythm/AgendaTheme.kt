package dev.gaurav.dailyrhythm

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Appearance(val label: String, val description: String) {
    SYSTEM("Follow system", "Use device appearance"),
    LIGHT("Light", "Paper and iris"),
    DARK("Dark", "Dusk and lilac"),
    PURE_BLACK("Pure black", "Black background");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK, PURE_BLACK -> true
    }

    fun usesPureBlack(dark: Boolean, storage: KeyValue?): Boolean =
        dark && (this == PURE_BLACK || this == SYSTEM && storage?.get(AMOLED_KEY) == "true")

    fun save(storage: AtomicKeyValue) {
        if (this == read(storage)) return
        storage.putAll(mapOf(
            KEY to (if (this == PURE_BLACK) DARK else this).name,
            AMOLED_KEY to (this == PURE_BLACK).toString()
        ))
    }

    companion object {
        const val KEY = "theme.mode"
        const val AMOLED_KEY = "theme.amoled"

        fun read(storage: KeyValue): Appearance = when (storage.get(KEY)) {
            LIGHT.name -> LIGHT
            DARK.name -> if (storage.get(AMOLED_KEY) == "true") PURE_BLACK else DARK
            else -> SYSTEM
        }
    }
}

private val Paper = lightColorScheme(
    primary = Color(0xFF5542B9), onPrimary = Color.White,
    primaryContainer = Color(0xFFEAE6FF), onPrimaryContainer = Color(0xFF5542B9),
    secondary = Color(0xFF89436D), onSecondary = Color.White,
    secondaryContainer = Color(0xFFF7E2F1), onSecondaryContainer = Color(0xFF572442),
    tertiary = Color(0xFF226952), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFD9F3EA), onTertiaryContainer = Color(0xFF1D5947),
    background = Color(0xFFF7F7FC), onBackground = Color(0xFF202138),
    surface = Color(0xFFF7F7FC), onSurface = Color(0xFF202138),
    surfaceVariant = Color(0xFFE8E8F4), onSurfaceVariant = Color(0xFF5B6079),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color(0xFFF0F0F8), surfaceContainerHigh = Color(0xFFEAEAF4),
    surfaceContainerHighest = Color(0xFFE3E3F1), outline = Color(0xFF777B95),
    outlineVariant = Color(0xFFE4E4F0), inverseSurface = Color(0xFF202138),
    inverseOnSurface = Color(0xFFF7F7FC), inversePrimary = Color(0xFFC2B6FF),
    surfaceTint = Color(0xFF5542B9)
)

private val Dusk = darkColorScheme(
    primary = Color(0xFFC2B6FF), onPrimary = Color(0xFF211A40),
    primaryContainer = Color(0xFF292442), onPrimaryContainer = Color(0xFFC2B6FF),
    secondary = Color(0xFFEAB9D9), onSecondary = Color(0xFF47283D),
    secondaryContainer = Color(0xFF432D43), onSecondaryContainer = Color(0xFFF6D8EA),
    tertiary = Color(0xFF8FD9BF), onTertiary = Color(0xFF123829),
    tertiaryContainer = Color(0xFF1D3A34), onTertiaryContainer = Color(0xFFB4EED9),
    background = Color(0xFF11121C), onBackground = Color(0xFFF4F2FF),
    surface = Color(0xFF11121C), onSurface = Color(0xFFF4F2FF),
    surfaceVariant = Color(0xFF2A2D40), onSurfaceVariant = Color(0xFFB0B3CA),
    surfaceContainerLowest = Color(0xFF0C0D16), surfaceContainerLow = Color(0xFF1C1E2C),
    surfaceContainer = Color(0xFF222434), surfaceContainerHigh = Color(0xFF27293B),
    surfaceContainerHighest = Color(0xFF2E3044), outline = Color(0xFF888BA7),
    outlineVariant = Color(0xFF343648), inverseSurface = Color(0xFFF4F2FF),
    inverseOnSurface = Color(0xFF11121C), inversePrimary = Color(0xFF5542B9),
    surfaceTint = Color(0xFFC2B6FF)
)

private val PureBlack = Dusk.copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF10111A), surfaceContainer = Color(0xFF191B28),
    surfaceContainerHigh = Color(0xFF232536), surfaceContainerHighest = Color(0xFF2A2C3E)
)

private val AgendaType = Typography(
    headlineLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 41.sp, lineHeight = 48.sp, letterSpacing = (-1.2).sp),
    headlineMedium = TextStyle(fontFamily = FontFamily.Serif, fontSize = 30.sp, lineHeight = 36.sp, letterSpacing = (-.6).sp),
    titleLarge = TextStyle(fontFamily = FontFamily.Serif, fontSize = 24.sp, lineHeight = 30.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.Medium, fontSize = 16.sp, lineHeight = 22.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = .1.sp)
)

private val AgendaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
internal fun AgendaTheme(dark: Boolean = isSystemInDarkTheme(), pureBlack: Boolean = false, content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = agendaColors(dark, pureBlack), typography = AgendaType, shapes = AgendaShapes, content = content)
}

internal fun agendaColors(dark: Boolean, pureBlack: Boolean): ColorScheme = when {
    dark && pureBlack -> PureBlack
    dark -> Dusk
    else -> Paper
}
