package dev.msritian.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.dp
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

    @Test fun surfaceRolesAreConsistentAcrossMaterialCardsAndOverlays() {
        val light = msritianLightColors()
        val dark = msritianDarkColors()
        fun roles(colors: MsritianColors) = listOf(
            colors.background, colors.surface, colors.surfaceElevated, colors.control,
            colors.selectedTab, colors.cardBorder, colors.divider, colors.textPrimary, colors.textSecondary,
        )
        assertEquals(listOf(
            Color(0xFFF2F2F7), Color.White, Color.White, Color(0xFFE5E5EA), Color.White,
            Color.Transparent, Color(0xFFC6C6C8), Color.Black, Color(0xFF6C6C70),
        ), roles(light))
        assertEquals(listOf(
            Color.Black, Color(0xFF1C1C1E), Color(0xFF2C2C2E), Color(0xFF2C2C2E),
            Color(0xFF3A3A3C), Color(0xFF2C2C2E), Color(0xFF38383A), Color.White, Color(0xFF98989F),
        ), roles(dark))
        assertNull(light.cardStroke)
        assertEquals(1.dp, dark.cardStroke?.width)
        assertEquals(Color(0xFF6E6E73), light.emptyArtStroke)
        assertEquals(Color(0xFFD6D6DB), dark.emptyArtStroke)
        assertEquals(light.control, light.track)
        assertEquals(dark.surface, dark.track)
        assertEquals(dark.selectedTab, dark.forOverlay().control)
        assertEquals(dark.selectedTab, dark.forOverlay().surface)
        assertEquals(light.control, light.forOverlay().control)
        for (colors in listOf(light, dark)) {
            val scheme = msritianMaterialColorScheme(colors.isDark)
            assertEquals(Color.Transparent, scheme.surfaceTint)
            assertEquals(colors.surfaceElevated, scheme.surfaceContainerHigh)
            assertEquals(colors.divider, scheme.outlineVariant)
            assertEquals(colors.control, scheme.surfaceVariant)
            assertEquals(colors.accent, scheme.primary)
        }
    }

    @Test fun headerProgressFollowsScrollAndClampsAtBothEnds() {
        assertEquals(0f, collapseFraction(-30f, 40f), 0f)
        assertEquals(0f, collapseFraction(0f, 40f), 0f)
        assertEquals(.5f, collapseFraction(20f, 40f), 0f)
        assertEquals(1f, collapseFraction(80f, 40f), 0f)
        assertEquals(.25f, collapseFraction(10f, 40f), 0f)
    }
}
