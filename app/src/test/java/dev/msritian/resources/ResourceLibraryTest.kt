package dev.msritian.resources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ResourceLibraryTest {
    @Test
    fun reopeningMovesOneEntryToTheTopAndPageUpdatesPreserveOpenOrder() {
        val state = ResourceLibraryState()
            .open("first", "First PDF", "Synthetic syllabus", 1, 20)
            .open("second", "Second PDF", "Synthetic paper", 2, 10)
            .savePage("first", 8)

        assertEquals(listOf("second", "first"), state.recentDocuments.map { it.key })
        assertEquals(8, state.documents.getValue("first").recent?.page)

        val reopened = state.open("first", "First PDF", "Synthetic syllabus", 8, 20)
        assertEquals(listOf("first", "second"), reopened.recentDocuments.map { it.key })
    }

    @Test
    fun clearingRecentsRetainsFavouritesAndBookmarks() {
        val state = ResourceLibraryState()
            .open("saved", "Saved PDF", "Synthetic syllabus", 1, 20)
            .setFavourite("saved", true)
            .setBookmark("saved", 5, true)
            .setBookmark("saved", 10, true)
            .open("unsaved", "Other PDF", "Synthetic paper", 1, 10)
            .clearRecents()
            .savePage("saved", 6)

        assertTrue(state.recentDocuments.isEmpty())
        assertFalse(state.documents.containsKey("unsaved"))
        assertTrue(state.documents.getValue("saved").favourite)
        assertEquals(setOf(5, 10), state.documents.getValue("saved").bookmarks)
        assertNull(state.documents.getValue("saved").recent)

        val oneBookmark = state.setFavourite("saved", false).setBookmark("saved", 5, false)
        assertEquals(setOf(10), oneBookmark.documents.getValue("saved").bookmarks)
        assertTrue(oneBookmark.setBookmark("saved", 10, false).documents.isEmpty())
    }

    @Test
    fun invalidPagesAndMissingFilesDoNotLeaveLibraryEntries() {
        val state = ResourceLibraryState()
            .open("valid", "Valid PDF", "Synthetic syllabus", 1, 20)
            .setBookmark("valid", 6, true)
            .setBookmark("valid", 18, true)
            .setBookmark("valid", 0, true)
            .open("missing", "Missing PDF", "Synthetic syllabus", 1, 10)
            .setFavourite("missing", true)
            .open("broken", "Broken PDF", "Synthetic paper", 1, 0)
            .retain { it == "valid" }
            .open("valid", "Valid PDF", "Synthetic syllabus", 1, 10)

        assertEquals(setOf("valid"), state.documents.keys)
        assertEquals(setOf(6), state.documents.getValue("valid").bookmarks)
        assertTrue(state.forget("valid").documents.isEmpty())
    }

    @Test
    fun recentLimitRetainsOlderFavouritesOutsideHistory() {
        val first = ResourceLibraryState()
            .open("pdf-0", "First PDF", "Synthetic syllabus", 1, 20)
            .setFavourite("pdf-0", true)
        val latest = (1..11).fold(first) { state, number ->
            state.open("pdf-$number", "PDF $number", "Synthetic paper", 1, 20)
        }

        assertEquals((11 downTo 2).map { "pdf-$it" }, latest.recentDocuments.map { it.key })
        assertTrue(latest.documents.getValue("pdf-0").favourite)
        assertNull(latest.documents.getValue("pdf-0").recent)
        assertFalse(latest.documents.containsKey("pdf-1"))
    }

    @Test
    fun starringBeforeDownloadKeepsMetadataAndUndoRestoresIt() {
        val source = "archive-synthetic"
        val saved = ResourceLibraryState().setFavourite(source, true, "Synthetic paper", "SEE")
        assertEquals("Synthetic paper", saved.documents.getValue(source).title)
        assertEquals("SEE", saved.documents.getValue(source).subtitle)
        assertTrue(saved.recentDocuments.isEmpty())
        val removed = saved.setFavourite(source, false)
        assertTrue(removed.documents.isEmpty())
        assertEquals(saved, removed.setFavourite(source, true, "Synthetic paper", "SEE"))
    }

    @Test
    fun bookmarksListExactPagesIndependentlyOfStarsAndRecents() {
        val state = ResourceLibraryState()
            .open("z", "Zeta syllabus", "Synthetic", 1, 60)
            .setBookmark("z", 27, true)
            .setBookmark("z", 5, true)
            .setFavourite("z", true)
            .open("a", "Alpha import", "Synthetic", 9, 15)
            .setBookmark("a", 3, true)
            .setFavourite("only-star", true, "Starred paper")
            .clearRecents()
            .setFavourite("z", false)

        assertEquals(listOf("a" to 3, "z" to 5, "z" to 27),
            state.pageBookmarks.map { it.document.key to it.page })
        assertTrue(state.recentDocuments.isEmpty())
        assertTrue(state.pageBookmarks.none { it.document.favourite })
    }

    @Test
    fun updatedEditionClearsPageDataAndRetainsTheFavourite() {
        val state = ResourceLibraryState()
            .open("replaced", "Updated PDF", "Synthetic syllabus", 4, 20)
            .setFavourite("replaced", true)
            .setBookmark("replaced", 4, true)
            .open("other", "Other PDF", "Synthetic syllabus", 2, 18)
            .setBookmark("other", 2, true)
        val reset = state.resetPages("replaced")

        val updated = reset.documents.getValue("replaced")
        assertTrue(updated.favourite)
        assertTrue(updated.bookmarks.isEmpty())
        assertNull(updated.recent)
        assertEquals(state.documents.getValue("other"), reset.documents.getValue("other"))
    }
}
