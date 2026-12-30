package dev.msritian.ui

import org.junit.Assert.*
import org.junit.Test

class PaperSkeletonTest {
    @Test fun onlyPendingEmptyListsShowSkeletons() {
        assertTrue(paperSkeletonVisible(true, false, true, null))
        assertTrue(paperSkeletonVisible(false, true, true, null))
        assertFalse(paperSkeletonVisible(true, false, false, null))
        assertFalse(paperSkeletonVisible(false, false, true, null))
        assertFalse(paperSkeletonVisible(true, true, true, "Offline"))
    }
}
