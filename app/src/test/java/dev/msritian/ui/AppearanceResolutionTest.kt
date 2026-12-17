package dev.msritian.ui

import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppearanceResolutionTest {
    @Test
    fun parseAppearanceFallsBackToSystemForNullOrInvalidValues() {
        assertEquals(Appearance.SYSTEM, parseAppearance(null))
        assertEquals(Appearance.SYSTEM, parseAppearance(""))
        assertEquals(Appearance.SYSTEM, parseAppearance("INVALID"))
        assertEquals(Appearance.LIGHT, parseAppearance("LIGHT"))
        assertEquals(Appearance.DARK, parseAppearance("DARK"))
        assertEquals(Appearance.SYSTEM, parseAppearance("SYSTEM"))
    }

    @Test
    fun parseCachedAppearancePreservesCacheMissAsNull() {
        assertNull(parseCachedAppearance(null))
        assertNull(parseCachedAppearance("INVALID"))
        assertEquals(Appearance.LIGHT, parseCachedAppearance("LIGHT"))
        assertEquals(Appearance.DARK, parseCachedAppearance("DARK"))
        assertEquals(Appearance.SYSTEM, parseCachedAppearance("SYSTEM"))
    }

    @Test
    fun resolveDarkThemeHonorsExplicitLightAndDarkAcrossSystemModes() {
        assertFalse(resolveDarkTheme(Appearance.LIGHT, systemDark = true))
        assertFalse(resolveDarkTheme(Appearance.LIGHT, systemDark = false))
        assertTrue(resolveDarkTheme(Appearance.DARK, systemDark = false))
        assertTrue(resolveDarkTheme(Appearance.DARK, systemDark = true))
        assertTrue(resolveDarkTheme(Appearance.SYSTEM, systemDark = true))
        assertFalse(resolveDarkTheme(Appearance.SYSTEM, systemDark = false))
    }

    @Test
    fun homeSkeletonPalettesDistinctlyMatchLightAndDarkSurfaces() {
        val lightPalette = homeSkeletonPalette(isDark = false)
        val darkPalette = homeSkeletonPalette(isDark = true)
        val lightColors = msritianLightColors()
        val darkColors = msritianDarkColors()

        assertTrue(lightPalette.base.luminance() > 0.7f)
        assertTrue(lightPalette.highlight.luminance() > lightPalette.base.luminance())
        assertTrue(darkPalette.base.luminance() < 0.05f)
        assertTrue(darkPalette.highlight.luminance() > darkPalette.base.luminance())
        assertNotEquals(lightColors.surface, lightPalette.base)
        assertNotEquals(darkColors.surface, darkPalette.base)
    }
}
