package dev.msritian.resources

import java.util.Locale

internal enum class PaperType(val label: String) {
    SEE("SEE"), CIE("CIE"), SUPPLEMENTARY("Supplementary"),
    MAKEUP("Makeup"), BACKLOG("Backlog"), OTHER("Other"),
}

@ConsistentCopyVisibility
internal data class PaperDetails private constructor(
    val code: String,
    val title: String,
    val semester: Int?,
    val year: Int?,
    val type: PaperType?,
) {
    val sessionLabel get() = listOfNotNull(semester?.let { "Semester $it" }, year?.toString(), type?.label)
        .joinToString(" · ")

    companion object {
        const val CODE_LIMIT = 32
        const val TITLE_LIMIT = 160
        private val validCode = Regex("[A-Z0-9][A-Z0-9 /._()-]*")

        fun normalizeCode(code: String): String? = code.trim().uppercase(Locale.ROOT)
            .takeIf { it.length <= CODE_LIMIT && validCode.matches(it) }

        fun imported(filename: String): PaperDetails {
            val title = filename.trim().filterNot(Char::isISOControl).take(TITLE_LIMIT).ifBlank { "Imported PDF" }
            return PaperDetails("", title, null, null, null)
        }

        fun create(code: String, title: String, semester: Int?, year: Int?, type: PaperType?): PaperDetails? {
            val cleanCode = normalizeCode(code) ?: return null
            val cleanTitle = title.trim()
            if (cleanTitle.length !in 1..TITLE_LIMIT || cleanTitle.any(Char::isISOControl)) return null
            if (semester == null || semester !in 1..8 || year == null || year !in 1900..2099 || type == null) return null
            return PaperDetails(cleanCode, cleanTitle, semester, year, type)
        }
    }
}

internal data class SavedPaper(val key: String, val details: PaperDetails, val digest: String)

private val searchTerms = Regex("\\s+")

internal fun List<SavedPaper>.filterPapers(query: String, semester: Int?, year: Int?, type: PaperType?): List<SavedPaper> {
    val terms = query.trim().split(searchTerms)
    return filter { paper ->
        val details = paper.details
        (semester == null || details.semester == semester) &&
            (year == null || details.year == year) &&
            (type == null || details.type == type) &&
            terms.all { details.code.contains(it, ignoreCase = true) || details.title.contains(it, ignoreCase = true) }
    }.sortedWith(
        compareByDescending<SavedPaper> { it.details.year }
            .thenBy { it.details.code }
            .thenBy { it.details.type }
            .thenBy { it.details.title }
            .thenBy { it.key },
    )
}
