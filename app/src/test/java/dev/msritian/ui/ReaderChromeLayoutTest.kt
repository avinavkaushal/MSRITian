package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderChromeLayoutTest {
    @Test fun titleCentersWhenSpaceAllowsAndPreservesGapWhenWide() {
        val container = 344
        val left = 100
        val right = 48
        val gap = 8

        assertEquals(180, readerToolbarMaxTitleWidth(container, left, right, gap))
        // Short title centers symmetrically on the full bar.
        assertEquals(122, readerToolbarTitleX(container, left, right, titleWidth = 100, gap = gap))

        // Wider title shifts right just enough to keep the minimum gap from left icons.
        val wideTitle = 160
        val wideX = readerToolbarTitleX(container, left, right, wideTitle, gap)
        assertEquals(left + gap, wideX)
        assertTrue(wideX + wideTitle <= container - right - gap)

        // Max-width title touches neither side.
        val maxTitle = readerToolbarMaxTitleWidth(container, left, right, gap)
        val maxX = readerToolbarTitleX(container, left, right, maxTitle, gap)
        assertEquals(left + gap, maxX)
        assertEquals(container - right - gap, maxX + maxTitle)
    }

    @Test fun narrowToolbarClampsTitleWidthToZeroWithoutOverflow() {
        assertEquals(0, readerToolbarMaxTitleWidth(containerWidth = 120, leftWidth = 100, rightWidth = 48, gap = 8))
        assertEquals(108, readerToolbarTitleX(containerWidth = 120, leftWidth = 100, rightWidth = 48, titleWidth = 0, gap = 8))
    }
}
