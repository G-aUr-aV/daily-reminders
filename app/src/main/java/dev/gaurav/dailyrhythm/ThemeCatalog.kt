package dev.gaurav.dailyrhythm

import android.content.Context
import android.content.res.Configuration
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb

/** Scene, controls, widget and alarm all use one edition. IDs are persisted, names can change. */
internal enum class Edition(
    val id: String,
    val label: String,
    val setting: Scenery,
    val day: Inks,
    val night: Inks
) {
    ROOFTOPS("rooftops", "Rooftops", Scenery.TOWN,
        Inks(0xFFF8F3, 0x30243D, 0xA43A21, 0x663D9A, 0x096957, 0xA83A68, 0x285F99, 0xFFE6BF, 0xFF9875),
        Inks(0x111329, 0xFAF8FF, 0xFFB98B, 0xC9AEFF, 0x79E2C3, 0xFF9DB9, 0x88CCFF, 0x423A87, 0xFF9676)),
    CHRISTMAS("christmas", "Christmas", Scenery.WINTER,
        Inks(0xFBFAF2, 0x1A342F, 0xB12A42, 0x00695C, 0x216944, 0x923E69, 0x875115, 0xC9EAE4, 0xFFC992),
        Inks(0x081E1D, 0xFFF8E7, 0xFF9399, 0xFFD184, 0x79E6BA, 0xF9AAC0, 0x97D4E0, 0x155353, 0x78BAA0)),
    LAGOON("lagoon", "Lagoon", Scenery.COAST,
        Inks(0xF1FAFF, 0x122F4B, 0x005E8C, 0x5E429D, 0x006951, 0xAC3B5D, 0x994617, 0x99E6F7, 0xFAD895),
        Inks(0x071A2C, 0xE5FCFF, 0x60D5FB, 0xBAABFF, 0x60E5C9, 0xFFABC9, 0xFFD28F, 0x155493, 0x41D9D0)),
    BLOSSOM("blossom", "Blossom", Scenery.GARDEN,
        Inks(0xFFF6FB, 0x392039, 0xA12760, 0x7041A0, 0x276844, 0x9F3958, 0x285890, 0xFFDFEF, 0xFFC494),
        Inks(0x221329, 0xFFF4FB, 0xFFA3CB, 0xD5B4FF, 0x92E4C4, 0xFFBA97, 0xA4CEFF, 0x743677, 0xFF8298));

    private val lightScheme = day.scheme(false)
    private val darkScheme = night.scheme(true)
    private val blackScheme = night.scheme(true, black = true)

    fun inks(dark: Boolean) = if (dark) night else day
    fun colors(dark: Boolean, pureBlack: Boolean = false): ColorScheme = when {
        !dark -> lightScheme
        pureBlack -> blackScheme
        else -> darkScheme
    }

    fun save(storage: KeyValue) {
        if (this != read(storage)) storage.put(KEY, id)
    }

    companion object {
        const val KEY = "theme.edition"
        fun read(storage: KeyValue): Edition {
            val saved = storage.get(KEY)
            return entries.firstOrNull { it.id == saved } ?: ROOFTOPS
        }
    }
}

/** A new illustration can reuse any movement. Coordinates are fractions of the 16:9 canvas. */
internal enum class Motion { SKY, SNOW, GLINTS, PETALS }

internal enum class Scenery(
    @androidx.annotation.DrawableRes val daylight: Int,
    @androidx.annotation.DrawableRes val night: Int,
    val motion: Motion,
    val lights: List<Pair<Float, Float>> = emptyList()
) {
    TOWN(R.drawable.scene_roof_day, R.drawable.scene_roof_night, Motion.SKY,
        listOf(.374f to .855f, .465f to .778f, .542f to .756f, .632f to .644f, .754f to .827f, .593f to .71f)),
    WINTER(R.drawable.scene_winter_day, R.drawable.scene_winter_night, Motion.SNOW,
        listOf(.708f to .733f, .866f to .713f, .776f to .556f, .842f to .407f, .776f to .301f, .795f to .122f)),
    COAST(R.drawable.scene_lagoon_day, R.drawable.scene_lagoon_night, Motion.GLINTS,
        listOf(.592f to .724f, .814f to .751f, .884f to .653f, .851f to .453f, .894f to .455f, .810f to .242f)),
    GARDEN(R.drawable.scene_blossom_day, R.drawable.scene_blossom_night, Motion.PETALS,
        listOf(.618f to .672f, .641f to .635f, .845f to .596f, .882f to .562f, .932f to .757f))
}

/** The first five accent roles are also the inks for the agenda glyphs. */
internal class Inks(
    canvas: Int, ink: Int, primary: Int, secondary: Int, success: Int,
    rose: Int, contrast: Int, sky: Int, horizon: Int
) {
    val canvas = opaque(canvas)
    val ink = opaque(ink)
    val primary = opaque(primary)
    val secondary = opaque(secondary)
    val success = opaque(success)
    val rose = opaque(rose)
    val contrast = opaque(contrast)
    val sky = opaque(sky)
    val horizon = opaque(horizon)

    fun scheme(dark: Boolean, black: Boolean = false): ColorScheme {
        val base = if (black) Color.Black else canvas
        val surface = if (dark) lerp(canvas, ink, if (black) .02f else .065f) else Color.White
        val onAccent = if (dark) canvas else Color.White
        fun container(tint: Color) = lerp(canvas, tint, if (dark) .16f else .11f)
        val material = if (dark) darkColorScheme() else lightColorScheme()
        return material.copy(
            primary = primary, onPrimary = onAccent, primaryContainer = container(primary),
            onPrimaryContainer = primary, inversePrimary = if (dark) canvas else Color.White,
            secondary = secondary, onSecondary = onAccent, secondaryContainer = container(secondary),
            onSecondaryContainer = secondary, tertiary = success, onTertiary = onAccent,
            tertiaryContainer = container(success), onTertiaryContainer = success,
            background = base, onBackground = ink, surface = base, onSurface = ink,
            surfaceVariant = lerp(canvas, ink, .10f), onSurfaceVariant = lerp(canvas, ink, if (dark) .72f else .80f),
            surfaceContainerLowest = if (dark) base else Color.White,
            surfaceContainerLow = surface, surfaceContainer = lerp(canvas, ink, if (dark) .105f else .045f),
            surfaceContainerHigh = lerp(canvas, ink, if (dark) .135f else .065f),
            surfaceContainerHighest = lerp(canvas, ink, if (dark) .17f else .09f),
            surfaceDim = if (dark) base else lerp(canvas, ink, .10f),
            surfaceBright = if (dark) lerp(canvas, ink, .18f) else Color.White,
            surfaceTint = primary, inverseSurface = ink, inverseOnSurface = canvas,
            outline = lerp(canvas, ink, .62f), outlineVariant = lerp(canvas, ink, if (dark) .21f else .18f)
        )
    }

    private fun opaque(rgb: Int) = Color(rgb or 0xFF000000.toInt())
}

/** An unreadable preference must never prevent foreground service startup. */
internal fun Context.notificationAccent(): Int = runCatching {
    val prefs = Preferences(this)
    val systemDark = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
    Edition.read(prefs).inks(Appearance.read(prefs).isDark(systemDark)).primary.toArgb()
}.getOrElse { getColor(R.color.system_accent) }
