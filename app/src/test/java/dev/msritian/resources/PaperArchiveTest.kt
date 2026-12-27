package dev.msritian.resources

import org.junit.Assert.*
import org.junit.Test
import java.net.URL

class PaperArchiveTest {
    private fun listing(
        session: String = "May 2025",
        tag: String = "SEE (F1)",
        host: String = "drive.google.com",
    ) = """
        <details class="course"><summary><h3>Circuits &amp; Systems</h3>
        <div class="meta"><span><b>ZZ31, ZZ41</b></span><span>Semester <!-- -->3, 4</span></div></summary>
        <ul><li><div class="paper"><span class="name">$session<span class="tag see">$tag</span>
        <small>ZZ31 sample.pdf</small></span>
        <a href="https://$host/file/d/sample_ABC-123/view">View</a></div></li></ul></details>
    """.trimIndent()

    @Test fun listingPreservesMultipleSemestersAndDuplicateLinksAreCollapsed() {
        val paper = parseArchive(listing() + listing()).single()
        assertEquals("Circuits & Systems", paper.subject)
        assertEquals("ZZ31, ZZ41", paper.codes)
        assertEquals(listOf(3, 4), paper.semesters)
        assertEquals(2025, paper.year)
        assertEquals(PaperType.SEE, paper.type)
        assertTrue(paper.matches("zz31 systems", 4, 2025, PaperType.SEE))
        assertFalse(paper.matches("zz31", 2, 2025, null))
        assertFalse(paper.matches("", null, 2024, null))
        assertFalse(paper.matches("", null, null, PaperType.CIE))
    }

    @Test fun keepsListingSubjectsInOrderWithoutMergingAliases() {
        val first = ArchivePaper("paper-first", "ANN & Fuzzy Logic", "EI502 / IT502", listOf(5),
            "May 2025", "SEE", "original-one.pdf")
        val second = first.copy(id = "paper-second", subject = "Artificial Neural Networks and Fuzzy Logic",
            codes = "IT502, EI502", session = "May 2024", filename = "original-two.pdf")
        val unrelated = first.copy(id = "paper-unrelated", subject = "Linear Systems")
        val differentCode = second.copy(id = "paper-other-code", codes = "EI502, IT503")
        val differentTerm = second.copy(id = "paper-other-term", semesters = listOf(6))
        val missingCodes = listOf(first.copy(id = "paper-unknown-one", codes = "N/A"),
            second.copy(id = "paper-unknown-two", codes = "N/A"))
        val groups = (listOf(first, second, unrelated, differentCode, differentTerm) + missingCodes).archiveSubjects()

        assertEquals(listOf(first, second, unrelated, differentCode, differentTerm) + missingCodes, groups.flatMap { it.papers })
        assertEquals(listOf(second), groups[1].matching("artificial neural", 5, null, null)?.papers)
        assertEquals(listOf(first), groups[0].matching("EI502 IT502", 5, null, null)?.papers)
        assertEquals("IT502", groups[0].papers.lastCourseCode())
        assertEquals(7, groups.sumOf { it.papers.size })
        assertEquals(7, groups.size)
        val originalGroup = listOf(first.copy(listingGroup = 0), first.copy(id = "another-paper", listingGroup = 0),
            first.copy(id = "separate-subject", listingGroup = 1))
        assertEquals(listOf(2, 1), originalGroup.archiveSubjects().map { it.papers.size })
    }

    @Test fun supplementaryAndUnlabelledRecordsKeepTheirSourceMeaning() {
        val extra = parseArchive(listing("Dec 2022 (Supplementary)", "Question paper")).single()
        assertEquals(PaperType.SUPPLEMENTARY, extra.type)
        val unknown = parseArchive(listing("Undated", "Question paper")).single()
        assertNull(unknown.year)
        assertEquals(PaperType.OTHER, unknown.type)
        assertTrue(parseArchive("<html>Unavailable</html>").isEmpty())
        assertTrue(parseArchive(listing(host = "example.org")).isEmpty())
    }

    @Test fun onlySupportedPublicHttpsDownloadTargetsAreAccepted() {
        assertTrue(approvedDriveUrl(URL("https://drive.google.com/uc")))
        assertTrue(approvedDriveUrl(URL("https://drive.usercontent.google.com/download")))
        assertFalse(approvedDriveUrl(URL("https://drive.google.com.example.org/")))
        assertFalse(approvedDriveUrl(URL("http://drive.google.com/")))
        assertFalse(approvedDriveUrl(URL("https://other@drive.google.com/")))
        assertFalse(approvedDriveUrl(URL("https://drive.google.com:8443/")))
    }

    @Test fun commonFirstYearUsesItsOwnListing() {
        assertEquals(ARCHIVE_HOME + "?dept=fy&year=1", archiveUrl("eie", 1))
        assertEquals(ARCHIVE_HOME + "?dept=cse&year=3", archiveUrl("cse", 3))
        assertThrows(IllegalArgumentException::class.java) { archiveUrl("unknown", 1) }
        assertThrows(IllegalArgumentException::class.java) { archiveUrl("cse", 5) }
    }
}
