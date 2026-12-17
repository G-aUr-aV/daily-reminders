package dev.gaurav.dailyrhythm

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal enum class Appearance(val label: String, val description: String) {
    SYSTEM("Follow system", "Use device appearance"),
    LIGHT("Light", "Daylight colors"),
    DARK("Dark", "Night colors"),
    PURE_BLACK("Pure black", "Black background");

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK, PURE_BLACK -> true
    }

    fun usesPureBlack(dark: Boolean, storage: KeyValue?): Boolean =
        dark && (this == PURE_BLACK || this == SYSTEM && runCatching {
            storage?.get(AMOLED_KEY) == "true"
        }.getOrDefault(false))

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

@OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
private val Outfit = FontFamily(
    *listOf(FontWeight.Normal, FontWeight.Medium, FontWeight.SemiBold, FontWeight.Bold).map { weight ->
        Font(R.font.outfit, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))
    }.toTypedArray()
)

private fun face(size: Int, line: Int, weight: FontWeight, tracking: Float = 0f) =
    TextStyle(fontFamily = Outfit, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking.sp)

private val AgendaType = Typography(
    displayLarge = face(56, 64, FontWeight.SemiBold, -1.5f),
    displayMedium = face(46, 54, FontWeight.SemiBold, -1.2f),
    displaySmall = face(36, 44, FontWeight.SemiBold, -.8f),
    headlineLarge = face(40, 48, FontWeight.SemiBold, -1f),
    headlineMedium = face(30, 36, FontWeight.SemiBold, -.6f),
    headlineSmall = face(24, 30, FontWeight.SemiBold, -.4f),
    titleLarge = face(22, 28, FontWeight.SemiBold, -.3f),
    titleMedium = face(16, 22, FontWeight.SemiBold),
    titleSmall = face(14, 20, FontWeight.SemiBold),
    bodyLarge = face(16, 24, FontWeight.Normal),
    bodyMedium = face(14, 20, FontWeight.Normal),
    bodySmall = face(13, 18, FontWeight.Normal),
    labelLarge = face(15, 20, FontWeight.Medium),
    labelMedium = face(13, 18, FontWeight.Medium),
    labelSmall = face(11, 16, FontWeight.Medium, .2f)
)

private val AgendaShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

// Track each read so already-mounted previews update inside nested layouts.
internal val LocalEdition = compositionLocalOf { Edition.ROOFTOPS }
internal val LocalNight = compositionLocalOf { false }

@Composable
internal fun AgendaTheme(
    dark: Boolean = isSystemInDarkTheme(),
    pureBlack: Boolean = false,
    edition: Edition = Edition.ROOFTOPS,
    content: @Composable () -> Unit
) {
    CompositionLocalProvider(LocalEdition provides edition, LocalNight provides dark) {
        MaterialTheme(colorScheme = edition.colors(dark, pureBlack), typography = AgendaType,
            shapes = AgendaShapes, content = content)
    }
}
