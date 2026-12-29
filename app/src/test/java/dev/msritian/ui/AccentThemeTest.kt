package dev.msritian.ui

import androidx.compose.ui.graphics.Color
import dev.msritian.data.AttendanceBenchmarkBand
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class AccentThemeTest {
    private fun channelToLinear(value: Float): Double {
        val c = value.toDouble()
        return if (c <= 0.04045) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
    }

    private fun relativeLuminance(color: Color): Double =
        0.2126 * channelToLinear(color.red) +
            0.7152 * channelToLinear(color.green) +
            0.0722 * channelToLinear(color.blue)

    private fun contrastRatioUnrounded(fg: Color, bg: Color): Double {
        val l1 = relativeLuminance(fg)
        val l2 = relativeLuminance(bg)
        return (maxOf(l1, l2) + 0.05) / (minOf(l1, l2) + 0.05)
    }

    private fun composite(fg: Color, bg: Color, alpha: Float): Color = Color(
        red = fg.red * alpha + bg.red * (1f - alpha),
        green = fg.green * alpha + bg.green * (1f - alpha),
        blue = fg.blue * alpha + bg.blue * (1f - alpha),
        alpha = 1f,
    )

    @Test
    fun ninePresetsHaveUniqueStableKeysAndLabelsWithBlueDefault() {
        assertEquals(9, AccentColor.entries.size)
        assertEquals(AccentColor.BLUE, AccentColor.DEFAULT)
        assertEquals(9, AccentColor.entries.map { it.storageKey }.toSet().size)
        assertEquals(9, AccentColor.entries.map { it.label }.toSet().size)
        assertEquals(
            listOf("BLUE", "PINK", "RED", "ORANGE", "YELLOW", "GREEN", "TEAL", "PURPLE", "MONOCHROME"),
            AccentColor.entries.map { it.storageKey },
        )
    }

    @Test
    fun parsingFallsBackSafelyForMissingInvalidAndObsoleteValues() {
        assertEquals(AccentColor.BLUE, parseAccent(null))
        assertEquals(AccentColor.BLUE, parseAccent(""))
        assertEquals(AccentColor.BLUE, parseAccent("   "))
        assertEquals(AccentColor.BLUE, parseAccent("blue"))
        assertEquals(AccentColor.BLUE, parseAccent("NEON_GREEN"))
        assertEquals(AccentColor.BLUE, parseAccent("LEGACY_INDIGO"))
        assertNull(parseCachedAccent(null))
        assertNull(parseCachedAccent(""))
        assertNull(parseCachedAccent("INVALID"))
        for (preset in AccentColor.entries) {
            assertEquals(preset, parseAccent(preset.storageKey))
            assertEquals(preset, parseCachedAccent(preset.storageKey))
        }
    }

    @Test
    fun paletteLookupsArePrecomputedAndAvoidAllocation() {
        for (preset in AccentColor.entries) {
            assertSame(msritianLightColors(preset), msritianLightColors(preset))
            assertSame(msritianDarkColors(preset), msritianDarkColors(preset))
            assertSame(msritianMaterialColorScheme(false, preset), msritianMaterialColorScheme(false, preset))
            assertSame(msritianMaterialColorScheme(true, preset), msritianMaterialColorScheme(true, preset))
        }
    }

    @Test
    fun materialRolesMatchSemanticColorsAcrossAllEighteenCombinations() {
        for (preset in AccentColor.entries) {
            for (dark in listOf(false, true)) {
                val colors = if (dark) msritianDarkColors(preset) else msritianLightColors(preset)
                val scheme = msritianMaterialColorScheme(dark, preset)
                assertEquals(colors.accent, colors.action)
                assertEquals(colors.onAccent, colors.onAction)
                assertEquals(colors.accent, scheme.primary)
                assertEquals(colors.onAccent, scheme.onPrimary)
                assertEquals(colors.accentContainer, scheme.primaryContainer)
                assertEquals(colors.onAccentContainer, scheme.onPrimaryContainer)
                assertEquals(Color.Transparent, scheme.surfaceTint)
                assertEquals(colors.error, scheme.error)
                assertEquals(colors.background, scheme.background)
                assertEquals(colors.surface, scheme.surface)
            }
        }
    }

    @Test
    fun attendanceRingsFollowTheBenchmarkEvenWithRedAndGreenAccents() {
        for (preset in AccentColor.entries) {
            for (colors in listOf(msritianLightColors(preset), msritianDarkColors(preset))) {
                fun ring(band: AttendanceBenchmarkBand, below: Boolean) = benchmarkRingColor(band, below, colors)
                assertEquals(colors.error, ring(AttendanceBenchmarkBand.BELOW_75, true))
                assertEquals(colors.warning, ring(AttendanceBenchmarkBand.BETWEEN_75_85, false))
                assertEquals(colors.warning, ring(AttendanceBenchmarkBand.AT_OR_ABOVE_85, true))
                assertEquals(colors.success, ring(AttendanceBenchmarkBand.AT_OR_ABOVE_85, false))
            }
        }
    }

    @Test
    fun semanticStatusAndNeutralColorsStayIdenticalAcrossAllPresets() {
        val baseLight = msritianLightColors(AccentColor.BLUE)
        val baseDark = msritianDarkColors(AccentColor.BLUE)
        for (preset in AccentColor.entries) {
            val l = msritianLightColors(preset)
            assertEquals(baseLight.background, l.background)
            assertEquals(baseLight.surface, l.surface)
            assertEquals(baseLight.surfaceElevated, l.surfaceElevated)
            assertEquals(baseLight.textPrimary, l.textPrimary)
            assertEquals(baseLight.textSecondary, l.textSecondary)
            assertEquals(baseLight.error, l.error)
            assertEquals(baseLight.warning, l.warning)
            assertEquals(baseLight.success, l.success)
            assertEquals(baseLight.errorContainer, l.errorContainer)
            assertEquals(baseLight.warningContainer, l.warningContainer)
            assertEquals(baseLight.successContainer, l.successContainer)

            val d = msritianDarkColors(preset)
            assertEquals(baseDark.background, d.background)
            assertEquals(baseDark.surface, d.surface)
            assertEquals(baseDark.surfaceElevated, d.surfaceElevated)
            assertEquals(baseDark.textPrimary, d.textPrimary)
            assertEquals(baseDark.textSecondary, d.textSecondary)
            assertEquals(baseDark.error, d.error)
            assertEquals(baseDark.warning, d.warning)
            assertEquals(baseDark.success, d.success)
            assertEquals(baseDark.errorContainer, d.errorContainer)
            assertEquals(baseDark.warningContainer, d.warningContainer)
            assertEquals(baseDark.successContainer, d.successContainer)
        }
    }

    @Test
    fun redAndGreenPresetsStayDistinctFromSemanticErrorAndSuccess() {
        for (dark in listOf(false, true)) {
            val red = if (dark) msritianDarkColors(AccentColor.RED) else msritianLightColors(AccentColor.RED)
            val green = if (dark) msritianDarkColors(AccentColor.GREEN) else msritianLightColors(AccentColor.GREEN)
            assertNotEquals(red.error, red.accent)
            assertNotEquals(red.error, red.accentText)
            assertNotEquals(green.success, green.accent)
            assertNotEquals(green.success, green.accentText)
        }
    }

    @Test
    fun allEighteenPalettesMeetStrictUnroundedWcagAaContrast() {
        for (preset in AccentColor.entries) {
            for (dark in listOf(false, true)) {
                val c = if (dark) msritianDarkColors(preset) else msritianLightColors(preset)
                val ctx = "${preset.storageKey}/${if (dark) "dark" else "light"}"

                assertTrue("$ctx onAccent/accent", contrastRatioUnrounded(c.onAccent, c.accent) >= 4.5)
                assertTrue("$ctx onAction/action", contrastRatioUnrounded(c.onAction, c.action) >= 4.5)
                assertTrue("$ctx accent/background", contrastRatioUnrounded(c.accent, c.background) >= 4.5)
                assertTrue("$ctx accent/surface", contrastRatioUnrounded(c.accent, c.surface) >= 4.5)
                assertTrue("$ctx accent/surfaceElevated", contrastRatioUnrounded(c.accent, c.surfaceElevated) >= 4.5)
                assertTrue("$ctx accentText/background", contrastRatioUnrounded(c.accentText, c.background) >= 4.5)
                assertTrue("$ctx accentText/surface", contrastRatioUnrounded(c.accentText, c.surface) >= 4.5)
                assertTrue("$ctx accentText/surfaceElevated", contrastRatioUnrounded(c.accentText, c.surfaceElevated) >= 4.5)
                assertTrue("$ctx accent/accentContainer", contrastRatioUnrounded(c.accent, c.accentContainer) >= 3.0)
                assertTrue("$ctx onAccentContainer/accentContainer", contrastRatioUnrounded(c.onAccentContainer, c.accentContainer) >= 4.5)
                assertTrue(
                    "$ctx onAccentContainer/dock56",
                    contrastRatioUnrounded(c.onAccentContainer, composite(c.accentContainer, c.surface, 0.56f)) >= 4.5,
                )
                assertTrue(
                    "$ctx onAccentContainer/dock29",
                    contrastRatioUnrounded(c.onAccentContainer, composite(c.accentContainer, c.surface, 0.29f)) >= 4.5,
                )
                assertTrue("$ctx focusRing/background", contrastRatioUnrounded(c.focusRing, c.background) >= 3.0)
                assertTrue("$ctx focusRing/surface", contrastRatioUnrounded(c.focusRing, c.surface) >= 3.0)
                assertTrue("$ctx focusRing/surfaceElevated", contrastRatioUnrounded(c.focusRing, c.surfaceElevated) >= 3.0)
            }
        }
    }

    @Test
    fun swatchBoundariesAndDarkCardPeakRemainReadable() {
        for (preset in AccentColor.entries) {
            val dark = msritianDarkColors(preset)
            for (colors in listOf(dark, msritianLightColors(preset))) {
                val edge = swatchEdge(preset.swatch, colors.surface)
                val boundary = if (edge == Color.Transparent) preset.swatch else edge
                assertTrue(preset.name, contrastRatioUnrounded(boundary, colors.surface) >= 3.0)
            }
            val tint = composite(dark.accent, dark.accentContainer, DarkCardTint)
            val peak = composite(dark.accent, tint, DarkCardHighlight)
            assertTrue(preset.name, contrastRatioUnrounded(dark.textPrimary, peak) >= 4.5)
            assertTrue(preset.name, contrastRatioUnrounded(dark.onAccentContainer, peak) >= 4.5)
        }
    }
}
