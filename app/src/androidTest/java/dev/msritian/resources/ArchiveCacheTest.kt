package dev.msritian.resources

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException

class ArchiveCacheTest {
    @Test fun favouriteFormatsFollowOnlyCommittedListings() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = kotlin.io.path.createTempDirectory(app.cacheDir.toPath(), "paper-order").toFile()
        try {
            runBlocking {
                val route = ArchiveRoute("fy", "1")
                val original = ArchivePaper("synthetic-row", "Signals", "ZZ11", listOf(1),
                    "June 2030", "SEE", "first.pdf")
                val corrected = original.copy(filename = "corrected.docx")
                val saved = LibraryDocument(original.key, "Example", "", true, setOf(2),
                    archiveFormat = ArchiveFormat.PDF)
                var library = ResourceLibraryState(mapOf(saved.key to saved))
                var callbacks = 0
                val cache = ArchiveCache(dir) { rows ->
                    callbacks++
                    assertTrue(File(dir, "fy-1.json").readText().contains(corrected.filename))
                    if (callbacks == 1) throw IOException("Synthetic metadata failure")
                    library = library.refreshFormats(rows)
                }
                ArchiveCache(dir).write(route, listOf(original))
                for (failure in listOf(IOException("Synthetic write failure"), CancellationException())) {
                    val interrupted = object : AbstractList<ArchivePaper>() {
                        override val size = 2
                        override fun get(index: Int) = if (index == 0) corrected else throw failure
                    }
                    val error = runCatching { cache.write(route, interrupted) }.exceptionOrNull()
                    assertEquals(failure.javaClass, error?.javaClass)
                    assertEquals(0, callbacks)
                    assertEquals(original.filename, cache.read(route)?.papers?.single()?.filename)
                }
                cache.write(route, listOf(corrected))
                assertEquals(corrected.filename, cache.read(route)?.papers?.single()?.filename)
                assertEquals(saved, library.documents[saved.key])
                cache.write(route, listOf(corrected))
                assertEquals(2, callbacks)
                assertEquals(saved.copy(archiveFormat = ArchiveFormat.DOCX), library.documents[saved.key])
            }
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test fun streamingCacheReadsOldArraysAndReopensAfterCorrections() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext
        val dir = kotlin.io.path.createTempDirectory(app.cacheDir.toPath(), "paper-cache").toFile()
        try {
            runBlocking {
                val cache = ArchiveCache(dir)
                val route = ArchiveRoute("fy", "1")
                val file = File(dir, "fy-1.json")
                file.writeText("""[{"id":"synthetic-first","subject":"Signals","codes":"ZZ11",
                    "semesters":[1,2],"session":"June 2030","tag":"SEE","filename":"First.pdf"}]""")
                val old = requireNotNull(cache.read(route)).papers.single()
                assertTrue(old.programmes.isEmpty())
                val corrected = old.copy(subject = "Signals & Systems", programmes = setOf("B.E."), listingGroup = 0)
                val rows = List(1000) { corrected.copy(id = "synthetic-$it") }
                cache.write(route, rows)
                assertEquals(rows, ArchiveCache(dir).read(route)?.papers)
                file.writeText(file.readText().dropLast(10))
                assertNull(cache.read(route))
                cache.write(route, listOf(corrected))
                assertEquals(listOf(corrected), cache.read(route)?.papers)
            }
        } finally {
            dir.deleteRecursively()
        }
    }
}
