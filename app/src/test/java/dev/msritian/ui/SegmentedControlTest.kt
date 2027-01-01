package dev.msritian.ui

import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Density
import org.junit.Assert.*
import org.junit.Test

class SegmentedControlTest {
    @Test fun centersAndDragsAgreeAcrossWidthsAndDirections() {
        for (count in 1..5) for (rtl in listOf(false, true)) {
            val slots = SegmentSlots(count, 377, 3f, rtl)
            for (i in 0 until count) {
                val center = slots.center(i.toFloat())
                assertEquals(i.toFloat(), slots.position(center), .0001f)
                if (i > 0) {
                    val midpoint = (center + slots.center(i - 1f)) / 2
                    assertEquals(i - .5f, slots.position(midpoint), .0001f)
                }
            }
            assertEquals(if (rtl) count - 1f else 0f, slots.position(-50f), 0f)
            assertEquals(if (rtl) 0f else count - 1f, slots.position(450f), 0f)
        }
    }

    @Test fun labelBudgetUsesOnlyOuterInsetsAndPerLabelPadding() {
        with(Density(2f)) {
            assertEquals(176, segmentLabelWidth(600, 3))
            assertEquals(1, segmentLabelWidth(12, 5))
        }
    }

    @Test fun sheetAndPageTracksKeepThumbDistinctAndLabelsReadable() {
        for (palette in listOf(msritianDarkColors(), msritianLightColors())) {
            for (colors in listOf(palette, palette.forOverlay())) {
                val track = colors.segmentTrack
                assertNotEquals(colors.selection, track)
                val label = colors.readableInk(colors.muted, track).luminance() + .05f
                val background = track.luminance() + .05f
                assertTrue(maxOf(label, background) >= 4.5f * minOf(label, background))
            }
        }
    }
}
