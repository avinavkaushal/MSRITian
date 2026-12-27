package dev.msritian.resources

import org.junit.Assert.*
import org.junit.Test

class CatalogueTest {
    private val entry = catalogue.first { it.department == Department.EIE && it.year == 2 }
    private val url = PDF_ROOT + "eie/revised.pdf"
    private val page = """
        <table><th>First Year</th><th>Second Year</th><th>Third Year</th><th>Fourth Year</th>
        <td></td><td><a href="$url" data-syl-title="2025 – Scheme and Syllabus">PDF</a></td>
        <td></td><td></td></table>
    """.trimIndent()

    @Test fun movedDocument() {
        assertEquals(url, entry.replacement(page))
        assertNull(entry.replacement(page.replace("2025", "2026")))
        assertNull(entry.replacement(page.replace("Second Year", "Other")))
        assertNull(entry.replacement(page.replace("msrit.edu", "example.org")))
        assertNull(entry.replacement(page.replace("eie/", "../")))
        assertNull(entry.copy(year = 1).replacement(page))
    }

    @Test fun distinctOfflineKeys() {
        assertEquals(catalogue.size, catalogue.map { it.key }.distinct().size)
        assertTrue(catalogue.map { it.department }.toSet().containsAll(Department.entries))
        assertTrue(catalogue.all { item ->
            item.semesters.isNotEmpty() && item.semesters.all { (it + 1) / 2 == item.year } &&
                item.pageCount != null && item.pageCount > 0 && item.digest?.matches(Regex("[0-9a-f]{64}")) == true
        })
        for (department in listOf(Department.CSE, Department.ECE, Department.EIE)) {
            assertTrue(syllabusEditions(department, 5).isNotEmpty())
        }
        assertTrue(syllabusEditions(Department.ARCH, 9).isNotEmpty())
        assertTrue(syllabusEditions(null, 5).isEmpty())
        assertTrue(syllabusEditions(Department.CSE, null).isEmpty())
    }
}
