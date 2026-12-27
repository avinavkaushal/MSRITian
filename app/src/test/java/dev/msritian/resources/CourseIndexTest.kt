package dev.msritian.resources

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class CourseIndexTest {
    private val root = File("src/main/assets/syllabus")
    private val indexes = parseIndexes(File(root, "courses.txt").readLines())

    @Test fun courseMatchingPreservesSchemeAndAmbiguity() {
        val pages = indexes.getValue("eie2").pages
        assertEquals(20, pages.single { it.matches("25 ei-32") }.number)
        assertFalse(pages.any { it.matches("EI32") || it.matches("25EI320") || it.matches("") })
        assertEquals(listOf(65, 67), indexes.getValue("ece3").pages.filter { it.matches("ECE642") }.map { it.number })
        assertTrue(CoursePage(1, "26ESC131/231", "Sample").matches("26ESC231"))
        assertTrue(CoursePage(1, "26HSCP16/26K", "Sample").matches("26HSCP16K"))
    }

    @Test fun everyDocumentHasSearchAndCourseEntries() {
        for (item in catalogue) {
            val index = indexes.getValue(item.indexId)
            assertTrue(index.pages.isNotEmpty())
            assertEquals(item.digest, index.digest)
            assertTrue(index.pages.all { it.number in 1..requireNotNull(item.pageCount) && it.title.isNotBlank() })
            assertEquals(index.pages.size, index.pages.map { it.number to it.code }.distinct().size)
            assertTrue(File(root, "${item.indexId}.idx").length() > 0)
            assertFalse(index.verifies(File(root, "courses.txt")))
        }
    }

    @Test fun wordSearchIntersectsWholeWords() {
        fun find(query: String) = File(root, "eie2.idx").useLines { searchPages(it, query) }
        assertEquals(listOf(20), find("AMPLIFIER"))
        assertEquals(listOf(20), find("amplifier circuits"))
        assertTrue(find("amplifier unknownword123").isEmpty())
        assertTrue(find(" ").isEmpty())
    }
}
