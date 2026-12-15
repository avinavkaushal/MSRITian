package dev.msritian.ui

import dev.msritian.data.Course
import dev.msritian.data.CourseType
import org.junit.Assert.*
import org.junit.Test

class SubjectComparisonTest {
    private val sample = Course("a", "term", "CS101", "Example", CourseType.THEORY)

    @Test fun scalesPublishedFinalOnly() {
        assertNull(sample.copy(maxCie = 50.0).chartValue(true))
        assertNull(sample.copy(finalCie = 30.0).chartValue(true))
        assertNull(sample.copy(finalCie = 0.0, maxCie = 0.0).chartValue(true))
        assertEquals(0.0, sample.copy(finalCie = 0.0, maxCie = 50.0).chartValue(true))
        assertEquals(37.5, sample.copy(finalCie = 30.0, maxCie = 40.0).chartValue(true))
    }

    @Test fun respectsBothAttendanceBoundaries() {
        assertNull(sample.chartValue(false))
        assertEquals(0.0, sample.copy(reportedPercent = 0.0).chartValue(false))
        assertEquals("Below 75%", attendanceBand(74.99))
        assertEquals("75% to under 85%", attendanceBand(75.0))
        assertEquals("75% to under 85%", attendanceBand(84.99))
        assertEquals("85% or higher", attendanceBand(85.0))
    }

    @Test fun tightChartSlotWidthPreservesCodeLegibilityWithCompactSpacing() {
        // 5-char code (~33dp measured) stays tightly below 45dp instead of the old 61..88dp slots
        val shortCodeSlot = tightChartSlotWidthDp(measuredCodeWidthDp = 33f, fontScale = 1f)
        assertTrue(shortCodeSlot in 37f..44f)

        // Longer code always retains horizontal breathing room so text never clips
        val longerCodeSlot = tightChartSlotWidthDp(measuredCodeWidthDp = 52f, fontScale = 1f)
        assertTrue(longerCodeSlot >= 56f)

        // Scales gracefully under accessibility font scaling
        val scaledSlot = tightChartSlotWidthDp(measuredCodeWidthDp = 46f, fontScale = 1.4f)
        assertTrue(scaledSlot >= 50f)
    }
}
