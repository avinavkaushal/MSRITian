package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderAndCalendarLayoutTest {
    @Test fun readerMeasuresOnlyTheIntersectionOfEachPageWithTheViewport() {
        assertEquals(100, visiblePdfPageHeight(-700, 800, 0, 700))
        assertEquals(585, visiblePdfPageHeight(115, 740, 0, 700))
        assertEquals(0, visiblePdfPageHeight(800, 740, 0, 700))
        assertEquals(60, visiblePdfPageHeight(-100, 100, -60, 600))
    }

    @Test fun collapseForAllRowCountsAndSelectionEdgesEndsAtTheWeekHeight() {
        for (rows in 4..6) for (selected in listOf(0, rows - 1)) {
            val week = 56
            val rowStep = 62f
            val arrows = 58
            val month = arrows + rows * 62 - 6
            val positions = (100 downTo 0).map { fraction ->
                calendarCollapseFrame(week, month, arrows, rowStep * selected, fraction / 100f)
            }
            assertEquals(CalendarCollapseFrame(month, arrows), positions.first())
            assertEquals(CalendarCollapseFrame(week, -(rowStep * selected).toInt()), positions.last())
            assertTrue(positions.zipWithNext().all { (a, b) -> a.height - b.height in 0..4 })
        }
    }
}
