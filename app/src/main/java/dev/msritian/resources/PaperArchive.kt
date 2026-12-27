package dev.msritian.resources

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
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

internal fun archiveUrl(department: String, year: Int): String {
    require(department in archiveDepartments && year in 1..4)
    val slug = if (year == 1) "fy" else department
    return "$ARCHIVE_HOME?dept=$slug&year=$year"
}

internal data class ArchivePaper(
    val id: String,
    val subject: String,
    val codes: String,
    val semesters: List<Int>,
    val session: String,
    val tag: String,
    val filename: String,
    val listingGroup: Int? = null,
) {
    val key get() = "archive-$id"
    val viewUrl get() = "https://drive.google.com/file/d/$id/view"
    val year = Regex("""\b(?:19|20)\d{2}\b""").find(session)?.value?.toInt()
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

    fun matches(query: String, semester: Int?, examYear: Int?, examType: PaperType?): Boolean {
        if (semester != null && semester !in semesters || examYear != null && examYear != year ||
            examType != null && examType != type) return false
        if (query.isBlank()) return true
        val text = "$subject $codes $session $tag $filename"
        return query.trim().split(Regex("\\s+")).all { text.contains(it, ignoreCase = true) }
    }
}

internal data class ArchiveSubject(val key: String, val title: String, val papers: List<ArchivePaper>) {
    fun matching(query: String, semester: Int?, year: Int?, type: PaperType?): ArchiveSubject? {
        val words = query.trim().split(Regex("""\s+"""))
        val subjectMatch = papers.any { paper -> words.all { paper.subject.contains(it, ignoreCase = true) } }
        val entries = papers.filter { it.matches(if (subjectMatch) "" else query, semester, year, type) }
        return if (entries.isEmpty()) null else copy(papers = entries)
    }
}

internal fun List<ArchivePaper>.archiveSubjects(): List<ArchiveSubject> {
    val groups = mutableListOf<MutableList<ArchivePaper>>()
    for (paper in this) {
        val previous = groups.lastOrNull()?.firstOrNull()
        val sameGroup = if (paper.listingGroup != null) paper.listingGroup == previous?.listingGroup
        else previous != null && previous.listingGroup == null && paper.subject == previous.subject && paper.codes == previous.codes &&
            paper.semesters == previous.semesters
        if (sameGroup) groups.last().add(paper) else groups.add(mutableListOf(paper))
    }
    return groups.map { papers -> ArchiveSubject(papers.first().key, papers.first().subject, papers) }
}

private val courseCodeSeparators = Regex("""[,;/|&\s]+""")

internal fun List<ArchivePaper>.lastCourseCode(): String =
    asReversed().firstNotNullOfOrNull { paper -> paper.codes.split(courseCodeSeparators).lastOrNull(String::isNotBlank) }.orEmpty()

private fun String.archiveText(): String = replace("<!-- -->", "").replace("&amp;", "&")
    .replace("&#x27;", "'").replace("&#39;", "'").replace("&quot;", "\"").replace("&nbsp;", " ").trim()

// Parse only the visible catalogue. Never use executable data or navigate arbitrary HTML links.
internal fun parseArchive(html: String): List<ArchivePaper> {
    val drive = Regex("""href="https://drive\.google\.com/file/d/([A-Za-z0-9_-]{10,100})/view"""")
    val kind = Regex("""<span class="tag [^"]+">([^<]+)</span>""")
    fun String.field(start: String, end: String) =
        substringAfter(start, "").substringBefore(end, "").archiveText()
    val items = mutableListOf<ArchivePaper>()
    val courses = html.substringBefore("<script>self.__next").split("<details class=\"course\">").drop(1)
    for ((group, course) in courses.withIndex()) {
        val title = course.field("<h3>", "</h3>")
        if (title.isEmpty()) continue
        val codes = course.field("<b>", "</b>")
        val semesters = course.field("Semester ", "</span>").split(',').mapNotNull {
            it.trim().toIntOrNull()?.takeIf { n -> n in 1..8 }
        }
        for (paper in course.substringBefore("</details>").split("<div class=\"paper\">").drop(1)) {
            val id = drive.find(paper)?.groupValues?.get(1) ?: continue
            val session = paper.field("<span class=\"name\">", "<span class=\"tag")
            val tag = kind.find(paper)?.groupValues?.get(1)?.archiveText().orEmpty()
            items.add(ArchivePaper(id, title, codes, semesters, session, tag, paper.field("<small>", "</small>"), group))
        }
    }
    return items.distinctBy { it.id }
}

private fun connection(url: URL): HttpURLConnection = (url.openConnection() as HttpURLConnection).apply {
    instanceFollowRedirects = false
    connectTimeout = 15000
    readTimeout = 25000
    useCaches = false
}

internal suspend fun loadArchive(department: String, year: Int): List<ArchivePaper> = withContext(Dispatchers.IO) {
    val request = connection(URL(archiveUrl(department, year)))
    try {
        if (request.responseCode != 200) throw IOException()
        val html = StringBuilder()
        request.inputStream.bufferedReader().use { input ->
            val buffer = CharArray(16384)
            while (true) {
                currentCoroutineContext().ensureActive()
                val read = input.read(buffer)
                if (read < 0) break
                if (html.length + read > 8_000_000) throw IOException()
                html.append(buffer, 0, read)
            }
        }
        parseArchive(html.toString())
    } finally {
        request.disconnect()
    }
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
