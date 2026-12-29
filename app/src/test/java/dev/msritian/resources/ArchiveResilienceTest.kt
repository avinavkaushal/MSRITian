package dev.msritian.resources

import org.junit.Assert.*
import org.junit.Test

class ArchiveResilienceTest {
    private val listing = """
        <P data-note='a > b' CLASS='large count'> <b>1</b> subject, <b>1</b> paper </P>
        <DETAILS open data-id='a' class='other course'>
         <SUMMARY><h3>Signals &amp; Systems</h3><span> B.E. </span><b>ZZ31</b>
          <span>Semester <!-- -->3, 4</span></SUMMARY>
         <div data-noise='x' class='paper extra'>
          <SPAN class='name'>Jan&#x2013;Feb 2040<span class='new tag'>Future exam</span><small>Test.DoCx</small></SPAN>
          <a title='Open' href='https://drive.google.com/file/d/synthetic_001/view?usp=sharing'>View</a>
         </div>
        </DETAILS>
    """.trimIndent()

    @Test fun flexibleMarkupAndFutureSessions() {
        val paper = completeListing("<script>$listing</script>$listing").single()
        assertEquals("Signals & Systems", paper.subject)
        assertEquals("Jan–Feb 2040", paper.session)
        assertEquals(2040, paper.year)
        assertEquals("Future exam", paper.tag)
        assertEquals(PaperType.OTHER, paper.type)
        assertEquals(ArchiveFormat.DOCX, paper.format)
        assertEquals(listOf(3, 4), paper.semesters)
        assertEquals(ArchiveFormat.OTHER, completeListing(listing.replace("<small>Test.DoCx</small>", "")).single().format)
    }

    @Test fun flexibleDirectoryStillRequiresLocalLinks() {
        val page = """<A class='link dept' href='/?dept=example'><SMALL>1,205 papers</SMALL></A></MAIN>"""
        assertEquals(mapOf("example" to 1205), archiveTotals(page))
        assertTrue(directoryLinks(page).complete)
        assertTrue(archiveTotals(page.replace("/?", "https://example.org/?")).isEmpty())
        val years = """<a class='chip' HREF='/?dept=example&#38;year=5'>Year 5 <em>1,205</em></a></main>"""
        assertEquals(mapOf("5" to 1205), directoryLinks(years, "example").counts)
        assertFalse(directoryLinks(years.substringBefore("</main>"), "example").complete)
    }

    @Test fun incompleteCountsTruncationAndAmbiguousDestinationsFailClosed() {
        for (bad in listOf(listing.substringBefore("</DETAILS>"), listing.substringBefore("</div>"),
            listing.replace("1</b> subject", "2</b> subjects"), listing.replace("B.E.", "Unknown"),
            listing.replace("drive.google.com", "drive.google.com.example.org"),
            listing.replace("href=", "data-href="), listing + listing.substringAfter("</P>"))) {
            assertThrows(IncompleteListing::class.java) { completeListing(bad) }
        }
    }

    @Test fun responseBudgetMeasuresUtf8BytesAndRejectsInvalidEncoding() {
        val limit = "é".repeat(ARCHIVE_BYTE_LIMIT / 2)
        assertEquals(limit.length, readArchiveBody(limit.byteInputStream()).length)
        assertThrows(ListingTooLarge::class.java) { readArchiveBody((limit + "a").byteInputStream()) }
        assertThrows(java.io.IOException::class.java) { readArchiveBody(byteArrayOf(0xc3.toByte()).inputStream()) }
    }

    @Test fun newIdsRequireBothReviewedTitleAndCodesOnExpectedRoute() {
        val index = ArchiveIndex(emptySequence())
        val math = ArchiveRoute("mat", "1")
        val paper = completeListing(listing).single().copy(subject = "Advanced Mathematics", semesters = listOf(1),
            codes = "MSTR11, MCIDE12, MDCEPE21")
        assertEquals(setOf("M.Tech"), index.apply(math, paper).programmes)
        assertEquals(setOf("B.E."), index.apply(math, paper.copy(codes = "MSTR11")).programmes)
        assertEquals(setOf("B.E."), index.apply(math, paper.copy(subject = "Different")).programmes)
        val law = paper.copy(codes = "AR408", semesters = listOf(4), subject = "Constitutional Law")
        assertEquals(setOf("B.Arch"), index.apply(ArchiveRoute("hum", "2"), law).programmes)
        assertEquals(setOf("B.E."), index.apply(math, law).programmes)
    }

    @Test fun updatedFormatKeepsFavouritesAndPageData() {
        val paper = completeListing(listing).single()
        val saved = LibraryDocument(paper.key, "Example", "", true, setOf(2), archiveFormat = ArchiveFormat.PDF)
        val state = ResourceLibraryState(mapOf(saved.key to saved))
        val next = state.refreshFormats(listOf(paper))
        assertEquals(saved.copy(archiveFormat = ArchiveFormat.DOCX), next.documents[saved.key])
        assertEquals(state, next.refreshFormats(listOf(paper.copy(filename = "restored.pdf"))))
    }
}
