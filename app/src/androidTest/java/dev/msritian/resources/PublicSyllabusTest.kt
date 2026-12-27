package dev.msritian.resources

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

class PublicSyllabusTest {
    @Test fun publicQuestionPaper() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSyllabus") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val root = kotlin.io.path.createTempDirectory(context.cacheDir.toPath(), "public-paper").toFile()
        try {
            runBlocking {
                val entry = loadArchive("eie", 2).first()
                val details = checkNotNull(PaperDetails.create("ZZ31", "Synthetic paper", 3, 2025, PaperType.SEE))
                val store = PapersStore(root)
                val paper = (store.add(details, entry::openDownload) as PaperImport.Added).paper
                val reopened = PapersStore(root)
                check(reopened.list().single() == paper)
                val file = reopened.file(paper)
                file.readPdf { check(it.pageCount > 0) }
                check(reopened.add(details, file::inputStream) is PaperImport.Duplicate)
                check(reopened.list().size == 1)
            }
        } finally {
            root.deleteRecursively()
        }
    }

    @Test fun publicEiePdf() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("publicSyllabus") == "true")
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File.createTempFile("public-syllabus", ".pdf", context.cacheDir)
        try {
            val entry = catalogue.single { it.department == Department.EIE && it.year == 2 }
            runBlocking { entry.saveTo(file) }
            file.readPdf { check(it.pageCount > 1) }
        } finally {
            file.delete()
        }
    }
}
