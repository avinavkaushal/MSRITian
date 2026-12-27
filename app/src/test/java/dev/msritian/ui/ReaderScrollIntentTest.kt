package dev.msritian.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderScrollIntentTest {
    @Test fun hidesOnlyAfterTravelAndKeepsIntentUntilIdle() {
        val intent = ReaderScrollIntent(10f)
        assertFalse(intent.scrollBy(4f))
        assertFalse(intent.scrollBy(-3f))
        assertFalse(intent.scrollBy(8f))
        assertTrue(intent.scrollBy(1f))
        assertTrue(intent.scrollBy(-8f))
        intent.settled()
        assertFalse(intent.scrollBy(-4f))
        assertTrue(intent.scrollBy(-6f))
    }

    @Test fun idleRestoresOnlyControlsTheReaderHasNotManuallyHidden() {
        assertTrue(readerChromeVisible(manuallyVisible = true, scrolling = false, keepVisible = false))
        assertFalse(readerChromeVisible(manuallyVisible = true, scrolling = true, keepVisible = false))
        assertTrue(readerChromeVisible(manuallyVisible = true, scrolling = true, keepVisible = true))
        assertFalse(readerChromeVisible(manuallyVisible = false, scrolling = false, keepVisible = false))
        assertFalse(readerChromeVisible(manuallyVisible = false, scrolling = true, keepVisible = true))
    }
}
