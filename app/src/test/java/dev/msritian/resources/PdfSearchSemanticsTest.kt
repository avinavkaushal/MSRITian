package dev.msritian.resources

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfSearchSemanticsTest {
    @Test fun searchModeMatchesIndexAndPlatformCapabilities() {
        assertEquals(PdfSearchMode.IndexedWithHighlights, pdfSearchMode(hasIndex = true, nativeSearchSupported = true))
        assertEquals(PdfSearchMode.IndexedPagesOnly, pdfSearchMode(hasIndex = true, nativeSearchSupported = false))
        assertEquals(PdfSearchMode.NativePhrase, pdfSearchMode(hasIndex = false, nativeSearchSupported = true))
        assertEquals(PdfSearchMode.Unavailable, pdfSearchMode(hasIndex = false, nativeSearchSupported = false))
    }

    @Test fun termsMatchIndexTokenizationWithoutEightWordCap() {
        val twelveWords = (1..12).joinToString(" ") { "Term$it" }
        val query = "  Synthetic-SENSORS,  $twelveWords  sensors! "
        val terms = pdfSearchTerms(query)
        assertEquals(
            listOf("synthetic", "sensors") + (1..12).map { "term$it" },
            terms,
        )
        assertEquals(14, terms.size)
        val indexLines = sequenceOf(
            "sensors 3",
            "synthetic 1,2,3",
        ) + (1..12).asSequence().map { "term$it 3" }
        assertEquals(listOf(3), searchPages(indexLines, query))
    }

    @Test fun nativeHighlightUsesExactTrimmedPhraseOnly() {
        val calls = mutableListOf<String>()
        val result = findPdfHighlightBounds("  Synthetic sensors alpha beta gamma delta epsilon zeta eta theta  ", PdfSearchMode.NativePhrase) { term ->
            calls += term
            listOf("match:$term")
        }
        assertEquals(listOf("Synthetic sensors alpha beta gamma delta epsilon zeta eta theta"), calls)
        assertEquals(listOf("match:Synthetic sensors alpha beta gamma delta epsilon zeta eta theta"), result)
        assertTrue(findPdfHighlightBounds("   ", PdfSearchMode.NativePhrase) { listOf(it) }.isEmpty())
    }

    @Test fun indexedHighlightPrefersPhraseAndFallsBackToAllTerms() {
        val phraseCalls = mutableListOf<String>()
        val phraseHits = findPdfHighlightBounds("  Synthetic sensors  ", PdfSearchMode.IndexedWithHighlights) { term ->
            phraseCalls += term
            if (term == "Synthetic sensors") listOf("phrase-rect") else listOf("word:$term")
        }
        assertEquals(listOf("Synthetic sensors"), phraseCalls)
        assertEquals(listOf("phrase-rect"), phraseHits)

        val scatteredTerms = (1..10).joinToString(" ") { "word$it" }
        val fallbackCalls = mutableListOf<String>()
        val fallbackHits = findPdfHighlightBounds(scatteredTerms, PdfSearchMode.IndexedWithHighlights) { term ->
            fallbackCalls += term
            if (term == scatteredTerms) emptyList() else listOf("rect:$term")
        }
        assertEquals(listOf(scatteredTerms) + (1..10).map { "word$it" }, fallbackCalls)
        assertEquals((1..10).map { "rect:word$it" }, fallbackHits)

        val singleCalls = mutableListOf<String>()
        val singleHits = findPdfHighlightBounds("  SENSORS! ", PdfSearchMode.IndexedWithHighlights) { term ->
            singleCalls += term
            listOf("rect:$term")
        }
        assertEquals(listOf("sensors"), singleCalls)
        assertEquals(listOf("rect:sensors"), singleHits)
    }

    @Test fun pageOnlyAndUnavailableModesNeverInvokeHighlightSearch() {
        for (mode in listOf(PdfSearchMode.IndexedPagesOnly, PdfSearchMode.Unavailable)) {
            var invoked = false
            val hits = findPdfHighlightBounds("synthetic sensors", mode) {
                invoked = true
                listOf("rect")
            }
            assertFalse(invoked)
            assertTrue(hits.isEmpty())
        }
    }

    @Test fun matchPageValidationDropsOrRejectsInvalidIndices() {
        assertEquals(listOf(1, 2, 3), sanitizePdfMatchPages(listOf(-2, 0, 3, 2, 2, 1, 4, 99), pageCount = 3))
        assertTrue(sanitizePdfMatchPages(listOf(1, 2), pageCount = 0).isEmpty())

        assertEquals(listOf(1, 2), resolveIndexedSearchPages(listOf(1, 2, 99), pageCount = 3))
        assertNull(resolveIndexedSearchPages(listOf(5, 13), pageCount = 3))
        assertNull(resolveIndexedSearchPages(listOf(1), pageCount = 0))
        assertEquals(emptyList<Int>(), resolveIndexedSearchPages(emptyList(), pageCount = 3))
    }

    @Test fun countersAndDescriptionsExposeOffMatchAndLegacyPageOnlyState() {
        assertEquals("", formatPdfMatchCount("  ", null, failed = false, currentPage = 1))
        assertEquals("!", formatPdfMatchCount("sensors", null, failed = true, currentPage = 1))
        assertEquals("…", formatPdfMatchCount("sensors", null, failed = false, currentPage = 1))
        assertEquals("0", formatPdfMatchCount("sensors", emptyList(), failed = false, currentPage = 1))
        assertEquals("1/2", formatPdfMatchCount("sensors", listOf(2, 3), failed = false, currentPage = 2))
        assertEquals("2/2", formatPdfMatchCount("sensors", listOf(2, 3), failed = false, currentPage = 3))
        assertEquals("—/2", formatPdfMatchCount("sensors", listOf(2, 3), failed = false, currentPage = 1))

        assertEquals("", formatPdfMatchDescription(" ", null, failed = false, currentPage = 1, mode = PdfSearchMode.NativePhrase))
        assertEquals("Couldn’t search this PDF", formatPdfMatchDescription("sensors", null, failed = true, currentPage = 1, mode = PdfSearchMode.NativePhrase))
        assertEquals("Searching…", formatPdfMatchDescription("sensors", null, failed = false, currentPage = 1, mode = PdfSearchMode.NativePhrase))
        assertEquals("No matching pages", formatPdfMatchDescription("sensors", emptyList(), failed = false, currentPage = 1, mode = PdfSearchMode.NativePhrase))
        assertEquals("1 of 2 matching pages", formatPdfMatchDescription("sensors", listOf(2, 3), failed = false, currentPage = 2, mode = PdfSearchMode.IndexedWithHighlights))
        assertEquals("2 matching pages", formatPdfMatchDescription("sensors", listOf(2, 3), failed = false, currentPage = 1, mode = PdfSearchMode.IndexedWithHighlights))
        assertEquals(
            "1 of 2 matching pages, highlights unavailable",
            formatPdfMatchDescription("sensors", listOf(2, 3), failed = false, currentPage = 2, mode = PdfSearchMode.IndexedPagesOnly),
        )
        assertEquals(
            "2 matching pages, highlights unavailable",
            formatPdfMatchDescription("sensors", listOf(2, 3), failed = false, currentPage = 1, mode = PdfSearchMode.IndexedPagesOnly),
        )

        assertTrue(pdfSearchNotice(PdfSearchMode.IndexedPagesOnly)?.contains("Page matches only") == true)
        assertNull(pdfSearchNotice(PdfSearchMode.IndexedWithHighlights))
        assertNull(pdfSearchNotice(PdfSearchMode.NativePhrase))
        assertNull(pdfSearchNotice(PdfSearchMode.Unavailable))
    }
}
