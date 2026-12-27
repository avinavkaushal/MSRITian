package dev.msritian.resources

import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.IOException

class PapersTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun detailsNormalizeCodesAndRequireExamMetadata() {
        val paper = PaperDetails.create(" 26zz101(a) ", " Synthetic Studies ", 3, 2025, PaperType.CIE)
        assertEquals("26ZZ101(A)", paper?.code)
        assertEquals("Synthetic Studies", paper?.title)
        assertEquals("Semester 3 · 2025 · CIE", paper?.sessionLabel)
        assertNull(PaperDetails.create("../file", "Synthetic Studies", 3, 2025, PaperType.CIE))
        assertNull(PaperDetails.create("26ZZ101", "Synthetic Studies", 9, 2025, PaperType.CIE))
        assertNull(PaperDetails.create("26ZZ101", "Synthetic Studies", 3, null, PaperType.CIE))
        assertNull(PaperDetails.create("26ZZ101", "Synthetic Studies", 3, 2025, null))
        assertNull(PaperDetails.create("26ZZ101", "\n", 3, 2025, PaperType.CIE))
    }

    @Test fun searchAndFiltersComposeBeforeNewestFirstSort() {
        val first = SavedPaper("a", details(year = 2024), "first")
        val second = SavedPaper("b", details(year = 2025, type = PaperType.BACKLOG), "second")
        val third = SavedPaper("c", details(year = 2023, semester = 2, type = PaperType.CIE), "third")
        val papers = listOf(first, third, second)

        assertEquals(listOf(second, first, third), papers.filterPapers(" studies  26zz ", null, null, null))
        assertEquals(listOf(first), papers.filterPapers("synthetic", 3, 2024, PaperType.SEE))
        assertEquals(emptyList<SavedPaper>(), papers.filterPapers("synthetic", 3, 2025, PaperType.CIE))
        assertEquals(emptyList<SavedPaper>(), papers.filterPapers("biology", null, null, null))
    }

    @Test fun offlineCopiesAndMetadataSurviveReopeningAndRemovalIsScoped() = runBlocking {
        val firstStore = PapersStore(folder.root)
        val syntheticPdf = "fictional PDF bytes"
        val first = firstStore.add(details(type = PaperType.SUPPLEMENTARY), open = { syntheticPdf.byteInputStream() },
            validate = { assertEquals(syntheticPdf, it.readText()) }) as PaperImport.Added
        val neighbour = File(firstStore.file(first.paper).parentFile, "eie-year-two.pdf").apply { writeText("syllabus") }

        val reopened = PapersStore(folder.root)
        assertEquals(listOf(first.paper), reopened.list())
        assertEquals(syntheticPdf, reopened.file(first.paper).readText())
        assertTrue(first.paper.key.startsWith("pyq-"))
        assertEquals("syllabus", reopened.file(first.paper).parentFile?.name)
        var clearedReaderState = false
        reopened.remove(first.paper) { clearedReaderState = true }

        assertTrue(clearedReaderState)
        assertFalse(reopened.file(first.paper).exists())
        assertTrue(PapersStore(folder.root).list().isEmpty())
        assertTrue(neighbour.isFile)
    }

    @Test fun importedPdfReopensWithoutInventingExamMetadata() = runBlocking {
        val details = PaperDetails.imported(" My notes.pdf ")
        val original = add("synthetic notes", details) as PaperImport.Added
        val reopened = PapersStore(folder.root).list().single()
        assertEquals(original.paper, reopened)
        assertEquals("My notes.pdf", reopened.details.title)
        assertEquals("", reopened.details.code)
        assertEquals("", reopened.details.sessionLabel)
        assertNull(reopened.details.semester)
        assertNull(reopened.details.year)
        assertNull(reopened.details.type)
    }

    @Test fun identicalBytesAreDeduplicatedAcrossConcurrentStoreInstances() = runBlocking {
        val first = async { add("same bytes", details(year = 2024)) }
        val second = async { add("same bytes", details(year = 2025)) }
        val outcomes = listOf(first.await(), second.await())
        val added = outcomes.filterIsInstance<PaperImport.Added>().single().paper
        assertEquals(added, outcomes.filterIsInstance<PaperImport.Duplicate>().single().paper)
        assertEquals(listOf(added), PapersStore(folder.root).list())
    }

    @Test fun differentSittingsWithSameMetadataCanBeSaved() = runBlocking {
        assertTrue(add("sitting A", details()) is PaperImport.Added)
        assertTrue(add("sitting B", details()) is PaperImport.Added)
        assertEquals(2, PapersStore(folder.root).list().size)
    }

    @Test fun rejectedPdfKeepsExistingCopiesAndRemovesStages() {
        val existing = runBlocking { add("retained", details()) as PaperImport.Added }
        val store = PapersStore(folder.root)
        assertThrows(InvalidPaperPdf::class.java) {
            runBlocking {
                store.add(details(), open = { "invalid content".byteInputStream() }, validate = {
                    throw InvalidPaperPdf(IOException())
                })
            }
        }
        assertEquals(listOf(existing.paper), runBlocking { store.list() })
        assertEquals(listOf("${existing.paper.key}.meta"), File(folder.root, "question-papers").list()?.toList())
        assertEquals(listOf("${existing.paper.key}.pdf"), File(folder.root, "syllabus").list()?.toList())
    }

    private suspend fun add(bytes: String, details: PaperDetails) =
        PapersStore(folder.root).add(details, open = { bytes.byteInputStream() }, validate = {})

    private fun details(year: Int = 2026, semester: Int = 3, type: PaperType = PaperType.SEE): PaperDetails =
        requireNotNull(PaperDetails.create("26ZZ101", "Synthetic Studies", semester, year, type))
}
