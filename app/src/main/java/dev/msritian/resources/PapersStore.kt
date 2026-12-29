package dev.msritian.resources

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.security.MessageDigest
import java.util.UUID

internal sealed interface PaperImport {
    data class Added(val paper: SavedPaper) : PaperImport
    data class Duplicate(val paper: SavedPaper) : PaperImport
}

internal class PaperTooLarge : IOException()
internal class InvalidPaperPdf(cause: Exception) : IOException(cause)

internal fun validatePaperPdf(file: File) {
    try {
        file.readPdf { renderer ->
            check(renderer.pageCount > 0)
            renderer.openPage(0).use { check(it.width > 0 && it.height > 0) }
        }
    } catch (failure: IOException) {
        throw InvalidPaperPdf(failure)
    } catch (failure: IllegalArgumentException) {
        throw InvalidPaperPdf(failure)
    } catch (failure: IllegalStateException) {
        throw InvalidPaperPdf(failure)
    } catch (failure: SecurityException) {
        throw InvalidPaperPdf(failure)
    }
}

private val papersLock = Mutex()
private val paperKey = Regex("pyq-[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}")
internal fun isImportedPdfKey(key: String) = paperKey.matches(key)

private val paperDigest = Regex("[0-9a-f]{64}")
private const val PAPER_LIMIT = 50 * 1024 * 1024L
private const val METADATA_VERSION = 2

internal class PapersStore(filesDir: File) {
    private val pdfDirectory = File(filesDir, "syllabus")
    private val metadataDirectory = File(filesDir, "question-papers")

    fun file(paper: SavedPaper): File {
        require(paperKey.matches(paper.key))
        return File(pdfDirectory, "${paper.key}.pdf")
    }

    suspend fun list(): List<SavedPaper> = withContext(Dispatchers.IO) {
        papersLock.withLock { readSavedPapers() }
    }

    suspend fun add(
        details: PaperDetails,
        open: () -> InputStream,
        validate: (File) -> Unit = ::validatePaperPdf,
    ): PaperImport = withContext(Dispatchers.IO) {
        papersLock.withLock {
            ensureDirectory(pdfDirectory)
            ensureDirectory(metadataDirectory)
            val papers = readSavedPapers()
            val key = "pyq-${UUID.randomUUID()}"
            val stagedPdf = File(metadataDirectory, "$key.pdf.part")
            val stagedMetadata = File(metadataDirectory, "$key.meta.part")
            val destination = File(metadataDirectory, "$key.meta")
            try {
                val digest = open().use { input -> copyPaper(input, stagedPdf) }
                papers.firstOrNull { it.digest == digest }?.let { return@withLock PaperImport.Duplicate(it) }
                validate(stagedPdf)
                val paper = SavedPaper(key, details, digest)
                writeMetadata(stagedMetadata, paper)
                currentCoroutineContext().ensureActive()
                Files.move(stagedMetadata.toPath(), destination.toPath(), ATOMIC_MOVE)
                try {
                    Files.move(stagedPdf.toPath(), file(paper).toPath(), ATOMIC_MOVE)
                } catch (failure: IOException) {
                    destination.delete()
                    throw failure
                }
                PaperImport.Added(paper)
            } finally {
                stagedPdf.delete()
                stagedMetadata.delete()
            }
        }
    }

    suspend fun remove(paper: SavedPaper, onRemoved: () -> Unit = {}) = removeImported(paper.key, onRemoved)

    suspend fun removeImported(key: String, onRemoved: () -> Unit) = withContext(Dispatchers.IO) {
        require(isImportedPdfKey(key))
        papersLock.withLock {
            Files.deleteIfExists(File(pdfDirectory, "$key.pdf").toPath())
            Files.deleteIfExists(File(metadataDirectory, "$key.meta").toPath())
            onRemoved()
        }
    }

    private fun readSavedPapers(): List<SavedPaper> {
        if (!metadataDirectory.exists()) return emptyList()
        val files = metadataDirectory.listFiles() ?: throw IOException()
        return files.mapNotNull { metadata ->
            val key = metadata.nameWithoutExtension
            if (metadata.extension == "part") {
                // Stages can survive a process interruption. Catalogue operations share the same lock.
                metadata.delete()
                return@mapNotNull null
            }
            if (metadata.extension != "meta" || !paperKey.matches(key)) return@mapNotNull null
            if (!File(pdfDirectory, "$key.pdf").isFile) {
                metadata.delete()
                return@mapNotNull null
            }
            readMetadata(metadata, key)
        }
    }
}

internal suspend fun PapersStore.remove(context: Context, paper: SavedPaper) =
    remove(paper) { forgetResource(context, paper.key) }

private fun ensureDirectory(directory: File) {
    if (!directory.mkdirs() && !directory.isDirectory) throw IOException()
}

private suspend fun copyPaper(input: InputStream, file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.outputStream().use { output ->
        val buffer = ByteArray(32 * 1024)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val count = input.read(buffer)
            if (count < 0) break
            total += count
            if (total > PAPER_LIMIT) throw PaperTooLarge()
            output.write(buffer, 0, count)
            digest.update(buffer, 0, count)
        }
    }
    return digest.digest().toHexString()
}

private fun writeMetadata(file: File, paper: SavedPaper) = DataOutputStream(file.outputStream().buffered()).use { output ->
    output.writeInt(METADATA_VERSION)
    output.writeUTF(paper.digest)
    output.writeUTF(paper.details.code)
    output.writeUTF(paper.details.title)
    output.writeInt(paper.details.semester ?: 0)
    output.writeInt(paper.details.year ?: 0)
    output.writeUTF(paper.details.type?.name.orEmpty())
}

private fun readMetadata(file: File, key: String): SavedPaper? = try {
    DataInputStream(file.inputStream().buffered()).use { input ->
        val version = input.readInt()
        if (version !in 1..METADATA_VERSION) return null
        val digest = input.readUTF().takeIf(paperDigest::matches) ?: return null
        val code = input.readUTF()
        val title = input.readUTF()
        val semester = input.readInt()
        val year = input.readInt()
        val typeName = input.readUTF()
        val type = PaperType.entries.firstOrNull { it.name == typeName }
        val details = if (version == 2 && code.isEmpty() && semester == 0 && year == 0 && typeName.isEmpty()) {
            PaperDetails.imported(title)
        } else PaperDetails.create(code, title, semester, year, type) ?: return null
        SavedPaper(key, details, digest)
    }
} catch (_: IOException) {
    null
}


internal fun archiveId(key: String): String? = key.removePrefix("archive-").takeIf {
    key.startsWith("archive-") && it.matches(Regex("[A-Za-z0-9_-]{10,100}"))
}

internal suspend fun downloadArchivePdf(filesDir: File, key: String): File = withContext(Dispatchers.IO) {
    val id = requireNotNull(archiveId(key))
    papersLock.withLock {
        val directory = File(filesDir, "syllabus")
        ensureDirectory(directory)
        val destination = File(directory, "$key.pdf")
        if (destination.isFile) return@withLock destination
        val staged = File.createTempFile("archive", ".part", directory)
        try {
            openArchiveDownload(id).use { copyPaper(it, staged) }
            validatePaperPdf(staged)
            currentCoroutineContext().ensureActive()
            Files.move(staged.toPath(), destination.toPath(), ATOMIC_MOVE)
            destination
        } finally {
            staged.delete()
        }
    }
}

internal suspend fun removeArchivePdf(filesDir: File, key: String) = withContext(Dispatchers.IO) {
    requireNotNull(archiveId(key))
    papersLock.withLock { Files.deleteIfExists(File(filesDir, "syllabus/$key.pdf").toPath()) }
}

// Only PDFs that can be fetched again. Imported papers share this folder and must never be listed.
internal fun downloadedPdfs(filesDir: File): List<File> =
    File(filesDir, "syllabus").listFiles().orEmpty().filter { file ->
        val key = file.nameWithoutExtension
        file.isFile && file.extension == "pdf" && (archiveId(key) != null || catalogue.any { it.key == key })
    }

internal suspend fun clearDownloadedPdfs(filesDir: File) = withContext(Dispatchers.IO) {
    papersLock.withLock { downloadedPdfs(filesDir).forEach { Files.deleteIfExists(it.toPath()) } }
}
