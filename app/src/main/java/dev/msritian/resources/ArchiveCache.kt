package dev.msritian.resources

import android.system.ErrnoException
import android.system.Os
import android.util.AtomicFile
import android.util.JsonReader
import android.util.JsonToken
import android.util.JsonWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException

private val archiveFiles = Mutex()

internal class ArchiveCache(
    private val directory: File,
    private val onFresh: (List<ArchivePaper>) -> Unit = {},
) : ArchiveStore {
    private fun file(route: ArchiveRoute) = AtomicFile(File(directory, "${route.department}-${route.year}.json"))

    override suspend fun read(route: ArchiveRoute): CachedListing? = withContext(Dispatchers.IO) {
        archiveFiles.withLock {
            val target = file(route)
            try {
                JsonReader(target.openRead().bufferedReader()).use { input ->
                    input.beginArray()
                    val papers = ArrayList<ArchivePaper>()
                    while (input.hasNext()) {
                        if (papers.size % 128 == 0) currentCoroutineContext().ensureActive()
                        papers.add(input.paper())
                    }
                    input.endArray()
                    if (input.peek() != JsonToken.END_DOCUMENT) return@withLock null
                    CachedListing(papers, target.baseFile.lastModified())
                }
            } catch (_: IOException) {
                null
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) {
                null
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }

    suspend fun write(department: String, year: Int, papers: List<ArchivePaper>) =
        write(ArchiveRoute.primary(department, year), papers)

    override suspend fun write(route: ArchiveRoute, papers: List<ArchivePaper>) = withContext(Dispatchers.IO) {
        archiveFiles.withLock {
            val target = file(route)
            val output = target.startWrite()
            val written = try {
                // AtomicFile owns the stream until finishWrite or failWrite.
                val writer = JsonWriter(output.bufferedWriter())
                writer.beginArray()
                papers.forEachIndexed { index, paper ->
                    if (index % 128 == 0) currentCoroutineContext().ensureActive()
                    writer.beginObject()
                    writer.name("id").value(paper.id)
                    writer.name("subject").value(paper.subject)
                    writer.name("codes").value(paper.codes)
                    writer.name("semesters").beginArray()
                    for (semester in paper.semesters) writer.value(semester.toLong())
                    writer.endArray()
                    writer.name("session").value(paper.session)
                    writer.name("tag").value(paper.tag)
                    writer.name("filename").value(paper.filename)
                    writer.name("programme").value(paper.programmes.joinToString(" + "))
                    paper.listingGroup?.let { writer.name("listingGroup").value(it.toLong()) }
                    writer.endObject()
                }
                writer.endArray()
                writer.flush()
                currentCoroutineContext().ensureActive()
                val identity = try {
                    Os.fstat(output.fd)
                } catch (error: ErrnoException) {
                    throw IOException(error)
                }
                target.finishWrite(output)
                identity
            } catch (failure: Throwable) {
                target.failWrite(output)
                throw failure
            }

            // AtomicFile can log a failed rename without throwing. Check the published file
            // before updating favourites, still under the lock to preserve write order.
            val published = try {
                Os.stat(target.baseFile.path)
            } catch (error: ErrnoException) {
                throw IOException(error)
            }
            if (published.st_dev != written.st_dev || published.st_ino != written.st_ino) {
                throw IOException("Archive listing was not replaced")
            }
            try {
                onFresh(papers)
            } catch (cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                // The listing is committed. The next successful refresh retries saved formats.
            }
        }
    }
}

// Read the existing on-disk array one record at a time. Pre-programme rows remain
// eligible for the engine's primary-route offline fallback.
private fun JsonReader.paper(): ArchivePaper {
    var id: String? = null
    var subject: String? = null
    var codes: String? = null
    var terms: List<Int>? = null
    var session: String? = null
    var tag: String? = null
    var filename: String? = null
    var programmes = emptySet<String>()
    var group: Int? = null
    beginObject()
    while (hasNext()) {
        when (nextName()) {
            "id" -> id = nextString()
            "subject" -> subject = nextString()
            "codes" -> codes = nextString()
            "semesters" -> {
                beginArray()
                terms = buildList { while (this@paper.hasNext()) add(nextInt()) }
                endArray()
            }
            "session" -> session = nextString()
            "tag" -> tag = nextString()
            "filename" -> filename = nextString()
            "programme" -> if (peek() == JsonToken.NULL) skipValue() else {
                programmes = nextString().split(" + ").filter(String::isNotBlank).toSet()
            }
            "listingGroup" -> if (peek() == JsonToken.NULL) skipValue() else group = nextInt().takeIf { it >= 0 }
            else -> skipValue()
        }
    }
    endObject()
    require(id != null && archiveId("archive-$id") != null)
    return ArchivePaper(id, requireNotNull(subject), requireNotNull(codes), requireNotNull(terms),
        requireNotNull(session), requireNotNull(tag), requireNotNull(filename), group, programmes)
}
