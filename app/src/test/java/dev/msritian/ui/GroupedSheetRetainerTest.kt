package dev.msritian.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GroupedSheetRetainerTest {
    private data class FakePage(val title: String, val version: Int)

    @Test
    fun retainsOutgoingPageUntilPruned() {
        val retainer = SheetPageRetainer<FakePage> { it.title }
        val course = FakePage("Course", version = 1)

        retainer.update(course)
        assertEquals(course, retainer.resolve("Course", course))

        // During exit, live page becomes null while the exiting slot keeps its outgoing content.
        retainer.update(null)
        assertEquals(course, retainer.resolve("Course", current = null))
        assertNull(retainer.resolve(null, current = null))

        // Once transition settles at root, retained content is released.
        retainer.prune(keepKey = null)
        assertNull(retainer.resolve("Course", current = null))
    }

    @Test
    fun prefersLiveInstanceWhenKeyMatchesAndSupportsPageToPageTransitions() {
        val retainer = SheetPageRetainer<FakePage> { it.title }
        val courseV1 = FakePage("Course", version = 1)
        val courseV2 = FakePage("Course", version = 2)
        val branch = FakePage("Branch", version = 1)

        retainer.update(courseV1)
        retainer.update(courseV2)
        assertEquals(courseV2, retainer.resolve("Course", courseV2))

        // Switching to a different page retains Course v2 for its exit slide.
        retainer.update(branch)
        assertEquals(courseV2, retainer.resolve("Course", current = branch))
        assertEquals(branch, retainer.resolve("Branch", current = branch))

        // After settling on Branch, only Branch remains retained.
        retainer.prune(keepKey = "Branch")
        assertNull(retainer.resolve("Course", current = branch))
        assertEquals(branch, retainer.resolve("Branch", current = null))
    }

    @Test
    fun mirrorsSlideDirectionForRtl() {
        assertEquals(1, sheetSlideDirection(targetIsPage = true, rtl = false))
        assertEquals(-1, sheetSlideDirection(targetIsPage = false, rtl = false))
        assertEquals(-1, sheetSlideDirection(targetIsPage = true, rtl = true))
        assertEquals(1, sheetSlideDirection(targetIsPage = false, rtl = true))
    }
}
