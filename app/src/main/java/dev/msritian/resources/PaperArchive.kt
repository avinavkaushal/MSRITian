package dev.msritian.resources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.withContext
import java.io.FilterInputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

internal const val ARCHIVE_HOME = "https://msrit-question-papers.vercel.app/"
internal val archiveDepartments = linkedMapOf(
    "eie" to "Electronics & Instrumentation",
    "ece" to "Electronics & Communication",
    "cse" to "Computer Science & Engineering",
    "aero" to "Aerospace Engineering",
    "aiml" to "AI & Data Science / AI & ML",
    "bt" to "Biotechnology",
    "ch" to "Chemical Engineering",
    "cv" to "Civil Engineering",
    "csecy" to "CSE (Cyber Security) / CSE (AI & ML)",
    "eee" to "Electrical & Electronics",
    "ete" to "Electronics & Telecommunication",
    "iem" to "Industrial Engineering & Management",
    "ise" to "Information Science & Engineering",
    "me" to "Mechanical Engineering",
    "ml" to "Medical Electronics",
)

internal fun archiveUrl(department: String, year: Int): String =
    ArchiveRoute.primary(department, year).url

internal enum class ArchiveFormat(val label: String) {
    PDF("PDF"), DOC("Word · DOC"), DOCX("Word · DOCX"), IMAGE("Image"), OTHER("File");

    val external get() = this != PDF

    companion object {
        fun fromFilename(filename: String): ArchiveFormat = when (filename.trim().substringAfterLast('.', "").lowercase()) {
            "pdf" -> PDF
            "doc" -> DOC
            "docx" -> DOCX
            "jpg", "jpeg", "png", "webp" -> IMAGE
            else -> OTHER
        }
    }
}

internal fun archiveViewUrl(key: String): String? =
    archiveId(key)?.let { "https://drive.google.com/file/d/$it/view" }

private val sessionYear = Regex("""\b(?:19|20)\d{2}\b""")
private val wordBreak = Regex("""\s+""")
internal fun searchWords(query: String): List<String> =
    if (query.isBlank()) emptyList() else query.trim().split(wordBreak)

internal data class ArchivePaper(
    val id: String,
    val subject: String,
    val codes: String,
    val semesters: List<Int>,
    val session: String,
    val tag: String,
    val filename: String,
    val listingGroup: Int? = null,
    val programmes: Set<String> = emptySet(),
    val source: ArchiveRoute? = null,
    val namedBranches: Set<String> = emptySet(),
) {
    val key get() = "archive-$id"
    val viewUrl get() = requireNotNull(archiveViewUrl(key))
    val format = ArchiveFormat.fromFilename(filename)
    val year = sessionYear.find(session)?.value?.toInt()
    val type = when {
        session.contains("supplementary", true) || tag.contains("supplementary", true) -> PaperType.SUPPLEMENTARY
        tag.startsWith("SEE", true) -> PaperType.SEE
        tag.startsWith("CIE", true) -> PaperType.CIE
        tag.equals("Makeup", true) -> PaperType.MAKEUP
        tag.equals("Backlog", true) -> PaperType.BACKLOG
        else -> PaperType.OTHER
    }

    val title get() = subject
    val examLabel get() = listOf(session, tag).filter(String::isNotBlank).joinToString(" · ")

    fun matches(query: String, semester: Int?, examYear: Int?, examType: PaperType?) =
        matches(searchWords(query), semester, examYear, examType)

    fun matches(words: List<String>, semester: Int?, examYear: Int?, examType: PaperType?): Boolean {
        if (semester != null && semester !in semesters || examYear != null && examYear != year ||
            examType != null && examType != type) return false
        return words.all { word ->
            subject.contains(word, true) || codes.contains(word, true) || session.contains(word, true) ||
                tag.contains(word, true) || filename.contains(word, true)
        }
    }
}

internal data class ArchiveSubject(val key: String, val title: String, val papers: List<ArchivePaper>) {
    fun matching(query: String, semester: Int?, year: Int?, type: PaperType?) =
        matching(searchWords(query), semester, year, type)

    fun matching(words: List<String>, semester: Int?, year: Int?, type: PaperType?): ArchiveSubject? {
        if (words.isEmpty() && semester == null && year == null && type == null) return this
        val entries = papers.filter { it.matches(words, semester, year, type) }
        return when (entries.size) {
            0 -> null
            papers.size -> this
            else -> copy(papers = entries)
        }
    }
}

internal fun List<ArchivePaper>.archiveSubjects(): List<ArchiveSubject> {
    val groups = mutableListOf<MutableList<ArchivePaper>>()
    for (paper in this) {
        val previous = groups.lastOrNull()?.firstOrNull()
        val sameGroup = if (paper.listingGroup != null) paper.listingGroup == previous?.listingGroup &&
            paper.source == previous.source && paper.subject == previous.subject
        else previous != null && previous.source == paper.source && previous.listingGroup == null && paper.subject == previous.subject && paper.codes == previous.codes &&
            paper.semesters == previous.semesters
        if (sameGroup) groups.last().add(paper) else groups.add(mutableListOf(paper))
    }
    return groups.map { papers -> ArchiveSubject(papers.first().key, papers.first().subject, papers) }
}

private val displayCode = Regex("""(?:[0-9]{2})?[A-Z]{2,12}[0-9][A-Z0-9]{0,9}""")

internal fun List<ArchivePaper>.displayCourseCode(enrolled: Set<String>, curriculum: Set<String> = emptySet()): String {
    val candidates = flatMap { it.codes.uppercase().split(courseCodeSeparators) }.filter(displayCode::matches)
    return candidates.firstOrNull { it in enrolled }
        ?: candidates.firstOrNull { it in curriculum }
        ?: candidates.filter { it.first().isDigit() }.maxByOrNull { it.take(2) }
        ?: candidates.firstOrNull().orEmpty()
}

private val courseCodeSeparators = Regex("""[,;/|&\s]+""")

internal fun List<ArchivePaper>.listingCodes(): Set<String> = asSequence()
    .map { it.codes }.distinct().flatMap { it.uppercase().splitToSequence(courseCodeSeparators) }
    .filter(displayCode::matches).toSet()

internal fun parseArchive(html: String) = catalogueRows(html, strict = false)
internal fun completeListing(html: String) = catalogueRows(html, strict = true)

private fun connection(url: URL): HttpURLConnection = (url.openConnection() as HttpURLConnection).apply {
    instanceFollowRedirects = false
    connectTimeout = 15000
    readTimeout = 25000
    useCaches = false
}

internal suspend fun loadArchive(department: String, year: Int): List<ArchivePaper> =
    loadArchive(ArchiveRoute.primary(department, year))

internal suspend fun loadArchive(route: ArchiveRoute): List<ArchivePaper> =
    completeListing(archiveHtml(route.url))

private val listingIo = Dispatchers.IO.limitedParallelism(3)

internal suspend fun archiveHtml(url: String): String = withContext(listingIo) {
    val request = connection(URL(url))
    suspendCancellableCoroutine { continuation ->
        continuation.invokeOnCancellation {
            // Cancellation can come from the UI thread. Never close a socket there.
            Dispatchers.IO.dispatch(EmptyCoroutineContext) { request.disconnect() }
        }
        continuation.resumeWith(runCatching { readListing(request) { continuation.isActive } })
    }
}

private fun readListing(request: HttpURLConnection, active: () -> Boolean): String {
    try {
        if (!active()) throw kotlinx.coroutines.CancellationException()
        if (request.responseCode != 200) throw IOException()
        return request.inputStream.use { readArchiveBody(it, active) }
    } finally {
        request.disconnect()
    }
}

internal const val ARCHIVE_BYTE_LIMIT = 8_000_000
internal class ListingTooLarge : IOException("Archive response exceeds $ARCHIVE_BYTE_LIMIT bytes")

// Bound the decompressed UTF-8 body, including chunked transfers without Content-Length.
internal fun readArchiveBody(input: InputStream, active: () -> Boolean = { true }): String {
    val bounded = object : FilterInputStream(input) {
        var remaining = ARCHIVE_BYTE_LIMIT
        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            if (!active()) throw kotlinx.coroutines.CancellationException()
            val n = super.read(buffer, offset, minOf(length, remaining + 1))
            if (n > remaining) throw ListingTooLarge()
            if (n > 0) remaining -= n
            return n
        }
    }
    return java.io.InputStreamReader(bounded, Charsets.UTF_8.newDecoder()).readText()
}

internal fun approvedDriveUrl(url: URL): Boolean =
    url.protocol == "https" && url.userInfo == null && url.port in listOf(-1, 443) &&
        (url.host == "drive.google.com" || url.host == "drive.usercontent.google.com")

internal fun ArchivePaper.openDownload(): InputStream = openArchiveDownload(id)

internal fun openArchiveDownload(id: String): InputStream {
    require(id.matches(Regex("[A-Za-z0-9_-]{10,100}")))
    var target = URL("https://drive.google.com/uc?export=download&id=$id")
    repeat(4) {
        if (!approvedDriveUrl(target)) throw IOException()
        val request = connection(target)
        var transferred = false
        try {
            when (request.responseCode) {
                301, 302, 303, 307, 308 -> target = URL(target, request.getHeaderField("Location") ?: throw IOException())
                200 -> {
                    if (request.contentType.orEmpty().startsWith("text/", true)) throw IOException()
                    val input = request.inputStream
                    transferred = true
                    return object : FilterInputStream(input) {
                        override fun close() {
                            try { super.close() } finally { request.disconnect() }
                        }
                    }
                }
                else -> throw IOException()
            }
        } finally {
            if (!transferred) request.disconnect()
        }
    }
    throw IOException()
}
