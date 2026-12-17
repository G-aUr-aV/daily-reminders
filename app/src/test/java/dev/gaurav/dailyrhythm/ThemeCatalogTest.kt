package dev.gaurav.dailyrhythm

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.*
import org.junit.Test

class ThemeCatalogTest {
    @Test fun everyEditionHasReadableRolesAcrossModes() {
        for (edition in Edition.entries) for (mode in listOf(Appearance.LIGHT, Appearance.DARK, Appearance.PURE_BLACK)) {
            val dark = mode.isDark(false)
            val c = edition.colors(dark, mode == Appearance.PURE_BLACK)
            fun readable(fg: Color, bg: Color, role: String, floor: Float = 4.5f) {
                val a = fg.luminance() + .05f
                val b = bg.luminance() + .05f
                val ratio = maxOf(a, b) / minOf(a, b)
                assertTrue("$edition $mode $role contrast $ratio", ratio >= floor)
            }
            if (mode == Appearance.PURE_BLACK) assertEquals(Color.Black, c.background)
            readable(c.onPrimary, c.primary, "action")
            readable(c.onSecondary, c.secondary, "accent")
            readable(c.onTertiary, c.tertiary, "success")
            readable(c.onPrimaryContainer, c.primaryContainer, "selection")
            readable(c.onSecondaryContainer, c.secondaryContainer, "secondary")
            readable(c.onTertiaryContainer, c.tertiaryContainer, "done")
            readable(c.inversePrimary, c.inverseSurface, "undo")
            readable(c.inverseOnSurface, c.inverseSurface, "snackbar")
            for (surface in listOf(c.surface, c.surfaceContainerLow, c.surfaceContainerHigh, c.surfaceContainerHighest)) {
                readable(c.onSurface, surface, "title")
                readable(c.onSurfaceVariant, surface, "metadata")
                readable(c.primary, surface, "action label")
                readable(c.tertiary, surface, "completion")
                readable(c.secondary, surface, "secondary label")
                readable(c.error, surface, "error")
                readable(c.outline, surface, "control", 3f)
            }
        }
    }

    @Test fun galleryEntriesHaveStableKeysAndUsableArtwork() {
        assertEquals(Edition.entries.size, Edition.entries.distinctBy { it.id }.size)
        for (edition in Edition.entries) {
            assertTrue(edition.id.matches(Regex("[a-z][a-z0-9_-]*")))
            assertTrue(edition.label.isNotBlank())
            val scene = edition.setting
            assertNotEquals(scene.daylight, scene.night)
            for ((x, y) in scene.lights) {
                assertTrue("Invalid light location in $edition", x in 0f..1f && y in 0f..1f)
            }
        }
    }

    @Test fun unreadableLegacyBlackPreferenceCannotBreakPresentation() {
        val broken = object : KeyValue {
            override fun get(key: String): String? = error("unavailable")
            override fun put(key: String, value: String?) = error("unavailable")
        }
        assertFalse(Appearance.SYSTEM.usesPureBlack(true, broken))
        assertTrue(Appearance.PURE_BLACK.usesPureBlack(true, broken))
        assertFalse(Appearance.LIGHT.usesPureBlack(false, broken))
    }

    @Test fun editionDoesNotReplaceLegacyAppearance() {
        val data = mutableMapOf(Appearance.KEY to "SYSTEM", Appearance.AMOLED_KEY to "true")
        val storage = object : KeyValue {
            override fun get(key: String) = data[key]
            override fun put(key: String, value: String?) { data[key] = requireNotNull(value) }
        }
        assertEquals(Edition.ROOFTOPS, Edition.read(storage))
        for (edition in Edition.entries) {
            edition.save(storage)
            assertEquals(edition, Edition.read(storage))
            assertEquals(Appearance.SYSTEM, Appearance.read(storage))
            assertTrue(Appearance.SYSTEM.usesPureBlack(true, storage))
        }
        data[Edition.KEY] = "future-theme"
        assertEquals(Edition.ROOFTOPS, Edition.read(storage))
        assertTrue(LocalBackup.portableKey(Edition.KEY))
    }
}
