package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReaderScrollIntentTest {
    @Test fun jitterAndReversal() {
        val scroll = ReaderScrollIntent(64f)
        scroll.scrollBy(-2f)
        assertEquals(0f, scroll.target())
        assertEquals(0f, scroll.scrollBy(2f))
        assertEquals(1f, scroll.scrollBy(-80f))
        assertEquals(.5f, scroll.scrollBy(32f))
        assertEquals(1f, scroll.target())
        scroll.scrollBy(1f)
        assertEquals(0f, scroll.target())
    }

    @Test fun jumpsZoomAndPinnedActions() {
        val scroll = ReaderScrollIntent(64f)
        assertEquals(0f, scroll.scrollBy(-120f, user = false))
        scroll.scrollBy(-64f)
        assertEquals(1f, scroll.target())
        assertEquals(1f, scroll.scrollBy(60f, user = false))
        assertEquals(0f, scroll.scrollBy(-120f, blocked = true))
    }
}
