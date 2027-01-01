package dev.msritian.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuditReadabilityLayoutTest {
    @Test fun syllabusCoverSwitchesToCompactLayoutForNarrowOrLargeText() {
        assertFalse(syllabusCoverCompact(320.dp, 1.0f))
        assertFalse(syllabusCoverCompact(320.dp, 1.3f))
        assertTrue(syllabusCoverCompact(320.dp, 1.4f))
        assertTrue(syllabusCoverCompact(320.dp, 2.0f))
        assertTrue(syllabusCoverCompact(280.dp, 1.0f))
        assertTrue(syllabusCoverCompact(280.dp, 2.0f))
    }

    @Test fun syllabusNoMatchesSpaceUsesMeasuredCoverHeight() {
        val normal = syllabusNoMatchesSpace(
            viewportHeight = 760.dp,
            clearance = 96.dp,
            dockClearance = 80.dp,
            bottomPadding = 24.dp,
            coverHeight = 124.dp,
        )
        val enlarged = syllabusNoMatchesSpace(
            viewportHeight = 760.dp,
            clearance = 96.dp,
            dockClearance = 80.dp,
            bottomPadding = 24.dp,
            coverHeight = 220.dp,
        )
        assertEquals(436.dp, normal)
        assertEquals(340.dp, enlarged)
        assertEquals(
            0.dp,
            syllabusNoMatchesSpace(
                viewportHeight = 200.dp,
                clearance = 96.dp,
                dockClearance = 80.dp,
                bottomPadding = 24.dp,
                coverHeight = 180.dp,
            ),
        )
    }

    @Test fun dockSlotWeightsStayEqualAtNormalScaleAndReallocateForAcademics() {
        assertEquals(
            listOf(1f, 1f, 1f, 1f),
            dockSlotWeights(322f, listOf(30f, 54f, 38f, 32f), labelPaddingPx = 4f, minSlotPx = 48f),
        )
        assertEquals(
            listOf(1f, 1f, 1f, 1f),
            dockSlotWeights(282f, listOf(30f, 54f, 38f, 32f), labelPaddingPx = 4f, minSlotPx = 48f),
        )

        val large360 = dockSlotWeights(322f, listOf(42f, 82f, 52f, 46f), labelPaddingPx = 4f, minSlotPx = 48f)
        assertEquals(322f, large360.sum(), 0.01f)
        assertTrue(large360.all { it >= 48f })
        assertTrue(large360[1] > large360[0] && large360[1] > large360[2] && large360[1] > large360[3])
        assertTrue(large360[1] >= 86f)
    }

    @Test fun dockSlotWeightsPreserveMinimumWidthUnderTightOverflow() {
        val tight320 = dockSlotWeights(282f, listOf(62f, 116f, 80f, 68f), labelPaddingPx = 4f, minSlotPx = 48f)
        assertEquals(282f, tight320.sum(), 0.01f)
        assertTrue(tight320.all { it >= 48f && it.isFinite() })
        assertTrue(tight320[1] > tight320[2] && tight320[2] > tight320[3] && tight320[3] > tight320[0])

        val extreme = dockSlotWeights(120f, listOf(80f, 140f, 100f, 90f), labelPaddingPx = 4f, minSlotPx = 48f)
        assertEquals(120f, extreme.sum(), 0.01f)
        assertTrue(extreme.all { it > 0f && it.isFinite() })
        assertTrue(dockSlotWeights(0f, listOf(10f, 20f), 4f, 48f) == listOf(1f, 1f))
        assertTrue(dockSlotWeights(200f, emptyList(), 4f, 48f).isEmpty())
    }

    @Test fun interpolateSlotWidthTracksLtrRtlAndOverscroll() {
        val ltrCenters = floatArrayOf(30f, 115f, 210f, 285f)
        val widths = floatArrayOf(60f, 110f, 80f, 70f)
        assertEquals(60f, interpolateSlotWidth(ltrCenters, widths, -10f), 0.01f)
        assertEquals(60f, interpolateSlotWidth(ltrCenters, widths, 30f), 0.01f)
        assertEquals(85f, interpolateSlotWidth(ltrCenters, widths, 72.5f), 0.01f)
        assertEquals(110f, interpolateSlotWidth(ltrCenters, widths, 115f), 0.01f)
        assertEquals(70f, interpolateSlotWidth(ltrCenters, widths, 350f), 0.01f)

        val rtlCenters = floatArrayOf(290f, 205f, 110f, 35f)
        assertEquals(110f, interpolateSlotWidth(rtlCenters, widths, 205f), 0.01f)
        assertEquals(95f, interpolateSlotWidth(rtlCenters, widths, 157.5f), 0.01f)
        assertEquals(70f, interpolateSlotWidth(rtlCenters, widths, 10f), 0.01f)
    }

    @Test fun headerPillLensAlphaPreventsPre33ScrollBleedAndPreservesRestSyncAndApi33() {
        assertEquals(0f, headerPillLensAlpha(sdkInt = 31, syncOpacity = 0f, scrollProgress = 0f, motion = true), 0f)
        assertEquals(0.45f, headerPillLensAlpha(sdkInt = 31, syncOpacity = 0.45f, scrollProgress = 0f, motion = true), 0f)
        assertEquals(1f, headerPillLensAlpha(sdkInt = 31, syncOpacity = 0f, scrollProgress = 0.05f, motion = true), 0f)
        assertEquals(1f, headerPillLensAlpha(sdkInt = 30, syncOpacity = 0.2f, scrollProgress = 0.5f, motion = true), 0f)
        assertEquals(1f, headerPillLensAlpha(sdkInt = 32, syncOpacity = 0f, scrollProgress = 1f, motion = true), 0f)

        assertEquals(0f, headerPillLensAlpha(sdkInt = 33, syncOpacity = 0f, scrollProgress = 0f, motion = true), 0f)
        assertEquals(0.35f, headerPillLensAlpha(sdkInt = 33, syncOpacity = 0f, scrollProgress = 0.35f, motion = true), 0f)
        assertEquals(0.6f, headerPillLensAlpha(sdkInt = 33, syncOpacity = 0.6f, scrollProgress = 0.35f, motion = true), 0f)
        assertEquals(1f, headerPillLensAlpha(sdkInt = 33, syncOpacity = 0f, scrollProgress = 0.2f, motion = false), 0f)
    }

    @Test fun headerFallbackSurfaceIsFullyOpaqueForLightAndDark() {
        val light = headerFallbackSurface(msritianLightColors().surface)
        val dark = headerFallbackSurface(msritianDarkColors().surface)
        val translucent = headerFallbackSurface(Color.White.copy(alpha = 0.5f))
        assertEquals(1f, light.alpha, 0f)
        assertEquals(msritianLightColors().surface.copy(alpha = 1f), light)
        assertEquals(1f, dark.alpha, 0f)
        assertEquals(msritianDarkColors().surface.copy(alpha = 1f), dark)
        assertEquals(1f, translucent.alpha, 0f)
    }
}
