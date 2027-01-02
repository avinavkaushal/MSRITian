package dev.msritian.ui

import androidx.compose.ui.graphics.Color
import dev.msritian.data.AttendanceBenchmarkBand
import dev.msritian.data.attendanceIssues
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class ReadabilityTokensTest {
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

    @Test
    fun disabledPortalButtonKeepsContrastAcrossGradientPositions() {
        for (dark in listOf(false, true)) {
            val fill = portalDisabledFill(dark)
            val ink = portalDisabledInk(dark)
            assertEquals(1f, fill.alpha, 0f)
            assertEquals(1f, ink.alpha, 0f)
            assertTrue(contrastRatioUnrounded(ink, fill) >= 4.5)
        }
    }

    @Test
    fun destructiveDialogLabelsMeetContrastOnNeutralButtons() {
        for (preset in AccentColor.entries) {
            for (base in listOf(msritianLightColors(preset), msritianDarkColors(preset))) {
                val overlay = base.forOverlay()
                val dialog = overlay.forDialog()
                if (base.isDark) {
                    assertEquals(Color(0xFF28282A), dialog.surfaceElevated)
                    assertEquals(Color(0xFF303032), dialog.control)
                    assertEquals(Color(0xFFC7C7CC), dialog.textSecondary)
                    assertEquals(Color(0xFFFF6961), dialog.destructiveDialogText)
                    assertTrue(relativeLuminance(dialog.control) > relativeLuminance(dialog.surfaceElevated))
                    assertTrue(contrastRatioUnrounded(dialog.textSecondary, dialog.surfaceElevated) >= 6.5)
                    assertTrue(contrastRatioUnrounded(dialog.accentText, dialog.control) >= 4.5)
                } else assertEquals(overlay, dialog)
                val ratio = contrastRatioUnrounded(dialog.destructiveDialogText, dialog.control)
                assertTrue("$preset dark=${base.isDark} contrast=$ratio", ratio >= 4.5)
            }
        }
    }

    @Test
    fun foregroundStatusTokensMeetStrictWcagAaAcrossAllPalettesAndOverlays() {
        for (preset in AccentColor.entries) {
            for (dark in listOf(false, true)) {
                val base = if (dark) msritianDarkColors(preset) else msritianLightColors(preset)
                val overlay = base.forOverlay()
                val ctx = "${preset.storageKey}/${if (dark) "dark" else "light"}"

                for ((name, surface) in listOf(
                    "background" to base.background,
                    "surface" to base.surface,
                    "surfaceElevated" to base.surfaceElevated,
                    "control" to base.control,
                    "selectedTab" to base.selectedTab,
                )) {
                    assertTrue(
                        "$ctx errorText/$name=${contrastRatioUnrounded(base.errorText, surface)}",
                        contrastRatioUnrounded(base.errorText, surface) >= 4.5,
                    )
                    assertTrue(
                        "$ctx warningText/$name=${contrastRatioUnrounded(base.warningText, surface)}",
                        contrastRatioUnrounded(base.warningText, surface) >= 4.5,
                    )
                }
                assertTrue(
                    "$ctx errorText/errorContainer",
                    contrastRatioUnrounded(base.errorText, base.errorContainer) >= 4.5,
                )
                assertTrue(
                    "$ctx warningText/warningContainer",
                    contrastRatioUnrounded(base.warningText, base.warningContainer) >= 4.5,
                )
                assertTrue(
                    "$ctx mutedOnControl",
                    contrastRatioUnrounded(base.readableInk(base.textSecondary, base.control), base.control) >= 4.5,
                )
                assertTrue(
                    "$ctx successOnControl",
                    contrastRatioUnrounded(base.readableInk(base.success, base.control), base.control) >= 4.5,
                )
                assertTrue(
                    "$ctx accentTextOnControl",
                    contrastRatioUnrounded(base.readableInk(base.accentText, base.control), base.control) >= 4.5,
                )

                for ((name, surface) in listOf(
                    "overlay.surface" to overlay.surface,
                    "overlay.surfaceElevated" to overlay.surfaceElevated,
                    "overlay.control" to overlay.control,
                )) {
                    assertTrue(
                        "$ctx overlay.errorText/$name",
                        contrastRatioUnrounded(overlay.errorText, surface) >= 4.5,
                    )
                    assertTrue(
                        "$ctx overlay.warningText/$name",
                        contrastRatioUnrounded(overlay.warningText, surface) >= 4.5,
                    )
                    val secondaryInk = if (name == "overlay.control" && !overlay.isDark) {
                        overlay.readableInk(overlay.textSecondary, surface)
                    } else {
                        overlay.textSecondary
                    }
                    assertTrue(
                        "$ctx overlay.textSecondary/$name",
                        contrastRatioUnrounded(secondaryInk, surface) >= 4.5,
                    )
                }
            }
        }
    }

    @Test
    fun baseIconsAndNonOverlaySecondaryTokensStayPreserved() {
        val light = msritianLightColors()
        val dark = msritianDarkColors()
        assertEquals(Color(0xFFFB2C36), light.error)
        assertEquals(Color(0xFFFE9A00), light.warning)
        assertEquals(Color(0xFF6C6C70), light.textSecondary)
        assertEquals(Color(0xFFFB414A), dark.error)
        assertEquals(Color(0xFFFE9A00), dark.warning)
        assertEquals(Color(0xFF98989F), dark.textSecondary)
        assertNotEquals(light.errorText, light.error)
        assertNotEquals(dark.errorText, dark.error)
        assertNotEquals(light.warningText, light.warning)
        assertEquals(light.textSecondary, light.forOverlay().textSecondary)
        assertNotEquals(dark.textSecondary, dark.forOverlay().textSecondary)

        for (darkMode in listOf(false, true)) {
            val red = if (darkMode) msritianDarkColors(AccentColor.RED) else msritianLightColors(AccentColor.RED)
            assertNotEquals(red.errorText, red.accent)
            assertNotEquals(red.errorText, red.accentText)
        }
    }

    @Test
    fun attendanceStatusTextColorMatchesBenchmarkRingSemantics() {
        for (colors in listOf(msritianLightColors(), msritianDarkColors())) {
            assertEquals(
                colors.errorText,
                attendanceStatusTextColor(AttendanceBenchmarkBand.BELOW_75, belowTarget = true, colors = colors),
            )
            assertEquals(
                colors.warningText,
                attendanceStatusTextColor(AttendanceBenchmarkBand.BETWEEN_75_85, belowTarget = true, colors = colors),
            )
            assertEquals(
                colors.warningText,
                attendanceStatusTextColor(AttendanceBenchmarkBand.AT_OR_ABOVE_85, belowTarget = true, colors = colors),
            )
            assertEquals(
                colors.text,
                attendanceStatusTextColor(AttendanceBenchmarkBand.BETWEEN_75_85, belowTarget = false, colors = colors),
            )
            assertEquals(
                colors.muted,
                attendanceStatusTextColor(
                    AttendanceBenchmarkBand.AT_OR_ABOVE_85,
                    belowTarget = false,
                    colors = colors,
                    neutral = colors.muted,
                ),
            )
            assertEquals(
                colors.text,
                attendanceStatusTextColor(band = null, belowTarget = false, colors = colors),
            )
        }
    }

    @Test
    fun attendanceBenchmarkLabelDistinguishesBenchmarkFromPersonalTarget() {
        assertEquals("Below 75% benchmark", attendanceBenchmarkLabel(AttendanceBenchmarkBand.BELOW_75, true, 85.0))
        assertNull(attendanceBenchmarkLabel(AttendanceBenchmarkBand.BELOW_75, true, 75.0))
        assertEquals("Meets 75% benchmark", attendanceBenchmarkLabel(AttendanceBenchmarkBand.BETWEEN_75_85, true, 85.0))
        assertEquals("Below 85% benchmark", attendanceBenchmarkLabel(AttendanceBenchmarkBand.BETWEEN_75_85, false, 75.0))
        assertNull(attendanceBenchmarkLabel(AttendanceBenchmarkBand.AT_OR_ABOVE_85, true, 90.0))
        assertNull(attendanceBenchmarkLabel(AttendanceBenchmarkBand.AT_OR_ABOVE_85, false, 85.0))
        assertNull(attendanceBenchmarkLabel(null, false, 85.0))
    }

    @Test
    fun attendanceIssueMessageRemovesRawCodesForEveryKnownAndUnknownIssue() {
        for (code in attendanceIssues + "ATT_FUTURE_UNKNOWN") {
            for (hasHistory in listOf(true, false)) {
                val message = attendanceIssueMessage(code, hasHistory)
                assertFalse("Raw code leaked for $code: $message", message.contains("ATT_"))
                assertFalse("Code substring leaked for $code: $message", message.contains(code))
                assertTrue(message.startsWith("Portal percentage updated."))
                assertTrue(message.endsWith("Predictions paused."))
                assertTrue(
                    if (hasHistory) message.contains("Showing previous history.")
                    else message.contains("History unavailable."),
                )
            }
        }
    }
}
