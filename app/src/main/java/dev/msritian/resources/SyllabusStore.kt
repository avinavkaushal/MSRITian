package dev.msritian.resources

import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.nio.file.Files
import java.nio.file.StandardCopyOption.ATOMIC_MOVE

private val downloadLock = Mutex()

internal fun <T> File.readPdf(block: (PdfRenderer) -> T): T =
    ParcelFileDescriptor.open(this, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
        PdfRenderer(fd).use(block)
    }

private suspend fun fetch(url: String, output: OutputStream, limit: Int) {
    val connection = URL(url).openConnection() as HttpURLConnection
    try {
        connection.instanceFollowRedirects = false
        connection.connectTimeout = 10000
        connection.readTimeout = 15000
        connection.useCaches = false
        if (connection.responseCode != 200 || connection.contentLengthLong > limit) throw IOException()
        connection.inputStream.use { input ->
            val buffer = ByteArray(32768)
            var total = 0
            while (true) {
                currentCoroutineContext().ensureActive()
                val count = input.read(buffer)
                if (count < 0) break
                total += count
                if (total > limit) throw IOException()
                output.write(buffer, 0, count)
            }
            if (connection.contentLengthLong >= 0 && total.toLong() != connection.contentLengthLong) throw IOException()
        }
    } finally {
        connection.disconnect()
    }
}

internal suspend fun Syllabus.saveTo(file: File, onNewEdition: () -> Unit = {}) = withContext(Dispatchers.IO) {
    downloadLock.withLock {
        val directory = requireNotNull(file.parentFile)
        directory.mkdirs()
        val temp = File.createTempFile("syllabus", ".part", directory)
        try {
            suspend fun download(url: String) {
                temp.outputStream().use { fetch(url, it, 50 * 1024 * 1024) }
                temp.readPdf { pdf -> pdf.openPage(0).use { check(it.width > 0 && it.height > 0) } }
                if (digest != null && temp.pdfDigest() != digest) throw IOException("Syllabus edition content changed")
            }
            val original = PDF_ROOT + path
            try {
                download(original)
            } catch (failure: Exception) {
                currentCoroutineContext().ensureActive()
                val html = ByteArrayOutputStream()
                fetch(department.page, html, 2 * 1024 * 1024)
                val updated = replacement(html.toString("UTF-8")) ?: throw failure
                if (updated == original) throw failure
                download(updated)
            }
            currentCoroutineContext().ensureActive()
            val changed = file.isFile && (file.length() != temp.length() || file.pdfDigest() != temp.pdfDigest())
            currentCoroutineContext().ensureActive()
            Files.move(temp.toPath(), file.toPath(), ATOMIC_MOVE)
            if (changed) onNewEdition()
            Unit
        } finally {
            temp.delete()
        }
    }
}
