package dev.gaurav.dailyrhythm

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

internal enum class Appearance(val label: String, val description: String) {
    SYSTEM("Follow system", "Use device appearance"),
    LIGHT("Light", "Paper and iris"),
    DARK("Dark", "Dusk and lilac"),
    PURE_BLACK("Pure black", "Black background");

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
    primary = Color(0xFF5143B4), onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FA), onPrimaryContainer = Color(0xFF5143B4),
    secondary = Color(0xFF8E466E), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE2EF), onSecondaryContainer = Color(0xFF57203D),
    tertiary = Color(0xFF875038), onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFFE3CF), onTertiaryContainer = Color(0xFF59331D),
    background = Color(0xFFFBF9F6), onBackground = Color(0xFF262338),
    surface = Color(0xFFFBF9F6), onSurface = Color(0xFF262338),
    surfaceVariant = Color(0xFFF4EFF9), onSurfaceVariant = Color(0xFF605E70),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFFFFFF),
    surfaceContainer = Color(0xFFF4EFF9), surfaceContainerHigh = Color(0xFFEDE9FA),
    surfaceContainerHighest = Color(0xFFE3DFEF), outline = Color(0xFF79788D),
    outlineVariant = Color(0xFFDAD6E0), inverseSurface = Color(0xFF2E2D48),
    inverseOnSurface = Color(0xFFF7F5FF), inversePrimary = Color(0xFFBEC5FF)
)

private val Dusk = darkColorScheme(
    primary = Color(0xFFC6BBFF), onPrimary = Color(0xFF191634),
    primaryContainer = Color(0xFF413568), onPrimaryContainer = Color(0xFFF1E9FF),
    secondary = Color(0xFFECB6D3), onSecondary = Color(0xFF49283F),
    secondaryContainer = Color(0xFF51354B), onSecondaryContainer = Color(0xFFFFE1F0),
    tertiary = Color(0xFFF5C09C), onTertiary = Color(0xFF492F20),
    tertiaryContainer = Color(0xFF523B2E), onTertiaryContainer = Color(0xFFFFE4D3),
    background = Color(0xFF201E2A), onBackground = Color(0xFFF4EFF9),
    surface = Color(0xFF201E2A), onSurface = Color(0xFFF4EFF9),
    surfaceVariant = Color(0xFF353142), onSurfaceVariant = Color(0xFFCBC4D4),
    surfaceContainerLowest = Color(0xFF191722), surfaceContainerLow = Color(0xFF292635),
    surfaceContainer = Color(0xFF302C3C), surfaceContainerHigh = Color(0xFF393447),
    surfaceContainerHighest = Color(0xFF413B4F), outline = Color(0xFF9E94AB),
    outlineVariant = Color(0xFF4D475C), inverseSurface = Color(0xFFF4EFF9),
    inverseOnSurface = Color(0xFF302B3F), inversePrimary = Color(0xFF5143B4)
)

private val PureBlack = Dusk.copy(
    background = Color.Black, surface = Color.Black, surfaceContainerLowest = Color.Black,
    surfaceContainerLow = Color(0xFF101010), surfaceContainer = Color(0xFF201E2A),
    surfaceContainerHigh = Color(0xFF302B3D), surfaceContainerHighest = Color(0xFF373142),
    outlineVariant = Color(0xFF433E4D)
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
        dark && pureBlack -> PureBlack
        dark -> Dusk
        else -> Paper
    }
    MaterialTheme(colorScheme = colors, typography = AgendaType, content = content)
}
