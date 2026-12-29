package dev.msritian.resources

import dev.msritian.data.Course
import dev.msritian.data.Profile

private val codePattern = Regex("""(?:[0-9]{2})?[A-Z]{2,12}[0-9][A-Z0-9]{0,9}""")
private val codeSeparators = Regex("""[\s-]+""")
private val titleSeparators = Regex("""[^\p{L}\p{N}]+""")
private val courseDescriptors = setOf("LAB", "LABORATORY", "THEORY", "PRACTICAL", "PROJECT")
private val coursePart = Regex("""[0-9]+|[IVX]+""")
private val listingSeparators = Regex("""[,;/|&]""")
private val oldScheme = Regex("""\(O+\)""", RegexOption.IGNORE_CASE)
private val filenameToken = Regex("""[A-Z0-9]+""")
private val examDate = Regex("""(?:JAN|FEB|MAR|APR|MAY|JUNE?|JULY?|AUG|SEPT?|OCT|NOV|DEC)(?:[0-9]{2}|[0-9]{4})""")
private val paperScience = Regex("""(?:[0-9]{2})?(PY|CY)(?:[A-Z]{1,2})?[12]2""")

private fun String.archiveCode() = uppercase().replace(codeSeparators, "").takeIf(codePattern::matches)
private fun String.archiveTitle() = uppercase().replace("&", " AND ").replace(titleSeparators, " ").trim()

/** Short-lived, local input. Never put a student, a course list or a ranking in the shared listing cache. */
internal data class ArchiveEnrollment(val context: ResourceContext, val courses: Map<String, String>) {
    fun forSelection(selection: ResourceContext): Map<String, String> =
        if (context.ready && context == selection) courses else emptyMap()

    companion object {
        fun from(profile: Profile?, courses: List<Course>): ArchiveEnrollment {
            val context = profileResourceContext(profile)
            val codes = courses.filter { it.profileId == profile?.id }
                .mapNotNull { course -> course.code.archiveCode()?.let { it to course.name.archiveTitle() } }
                .groupBy({ it.first }, { it.second })
                .mapNotNull { (code, names) -> names.distinct().singleOrNull()?.let { code to it } }.toMap()
            return ArchiveEnrollment(context, codes)
        }
    }
}

internal enum class PaperScope { MY_SUBJECTS, BRANCH, ALL }
internal enum class PaperMatch { ENROLLED, PRIOR_SUBJECT, CURRICULUM, ARCHIVE }

internal class ArchiveCurriculum(lines: Sequence<String>) {
    data class Subject(val title: String, val required: Boolean)
    private val subjects = mutableMapOf<Pair<String, Int>, MutableMap<String, Subject>>()
    private val cycles = mutableMapOf<Pair<String, Int>, String>()
    private val prior = mutableMapOf<String, Pair<String, String>>()
    private val shared = mutableMapOf<String, Set<String>>()
    private val printed = mutableMapOf<String, Set<String>>()

    init {
        for (line in lines) {
            val fields = line.split('|')
            when (fields.first()) {
                "course" -> {
                    val term = fields[1] to fields[2].toInt()
                    subjects.getOrPut(term) { mutableMapOf() }[fields[3]] =
                        Subject(fields[5].archiveTitle(), fields[4] == "required")
                }
                "cycle" -> cycles[fields[1] to fields[2].toInt()] = fields[3]
                "shared" -> shared[fields[1]] = fields[2].split(' ').toSet()
                "printed" -> printed[fields[1]] = fields[2].split(' ').toSet()
                "prior" -> prior[fields[1]] = fields[2] to fields[3]
                else -> error("Unknown curriculum rule")
            }
        }
    }

    fun term(branch: String, semester: Int) = subjects[branch to semester].orEmpty()
    fun requiredCodes(branch: String, year: Int): Set<String> =
        (year * 2 - 1..year * 2).flatMapTo(mutableSetOf()) { semester ->
            term(branch, semester).filterValues { it.required }.keys
        }

    fun cycle(branch: String, semester: Int) = cycles[branch to semester]
    fun matchingHeaders(codes: Set<String>): Set<String> =
        printed.filterValues { variants -> variants.any(codes::contains) }.keys +
            shared.filterValues { variants -> variants.any(codes::contains) }.keys +
            prior.filterValues { (_, successor) -> successor in codes }.keys

    fun sharedCodes(id: String) = shared[id].orEmpty()
    fun printedCodes(id: String): Set<String>? = printed[id]
    fun priorSubject(id: String, printedCode: String) = prior[id]?.takeIf { it.first == printedCode }?.second
}

// Only use a complete code. A list of historical group codes does not certify each paper.
// A filename can disambiguate codes when it explicitly names one of the listed alternatives.
private fun ArchivePaper.fileCode(): String? {
    if (codePattern.matches(codes) && filename.none { it.isDigit() } &&
        !oldScheme.containsMatchIn(filename)) return codes
    val tokens = codes.split(listingSeparators).mapNotNull { it.archiveCode() }.distinct()
    if (oldScheme.containsMatchIn(filename)) return null
    val explicit = filenameToken.findAll(filename.substringBeforeLast('.').uppercase())
        .map { it.value }.filter { codePattern.matches(it) && !examDate.matches(it) }.distinct().toList()
    if (explicit.isNotEmpty()) return explicit.singleOrNull()?.takeIf { it in tokens }
    // A group containing old-scheme alternatives is ambiguous even if those
    // alternatives failed the strict code grammar above.
    return tokens.singleOrNull()?.takeUnless { oldScheme.containsMatchIn(codes) }
}

private fun String.cycle(): String? = when (paperScience.matchEntire(this)?.groupValues?.get(1)) {
    "PY" -> "PHYSICS"
    "CY" -> "CHEMISTRY"
    else -> null
}

internal class ArchiveRelevance(
    private val curriculum: ArchiveCurriculum,
    context: ResourceContext,
    private val programme: String,
    enrollment: ArchiveEnrollment,
) {
    private val branch = requireNotNull(context.branch).code
    private val semester = requireNotNull(context.semester)
    private val enrolled = enrollment.forSelection(context)
    private val subjects = curriculum.term(branch, semester)
    private val cycle: String? = if (semester <= 2 && programme == "B.E.") {
        val sciences = enrolled.keys.mapNotNull { it.cycle() }.distinct()
        if (sciences.isEmpty()) curriculum.cycle(branch, semester) else sciences.singleOrNull()
    } else null
    val defaultScope = if (enrolled.isEmpty()) PaperScope.BRANCH else PaperScope.MY_SUBJECTS

    // A reviewed file-to-code link establishes the historical subject. A conflicting
    // portal title still disqualifies it from personal recommendations.
    private fun compatiblePrior(code: String): Boolean {
        val actual = enrolled[code] ?: return false
        val expected = subjects[code]?.title ?: return false
        if (actual.isBlank() || actual == expected) return true
        // Preserve the entire part in abbreviations such as CS II and CS II L.
        val words = expected.split(' ')
        val candidate = if (words.last() in courseDescriptors) words.lastIndex - 1 else words.lastIndex
        val partIndex = candidate.takeIf { it >= 0 && coursePart.matches(words[it]) }
        if (partIndex == null && actual.length >= 4 && expected.startsWith("$actual ")) return true
        val initials = buildString {
            words.forEachIndexed { index, word ->
                if (index == partIndex) append(word)
                else if (word.isNotEmpty() && word != "AND") append(word.first())
            }
        }
        if (initials.length >= 2 && actual.replace(" ", "") == initials) return true
        return when (expected) {
            "CALCULUS AND LINEAR ALGEBRA" -> actual == "DIFFERENTIAL CALCULUS"
            "QUANTUM PHYSICS AND APPLICATIONS" -> actual == "APPLIED PHYSICS"
            else -> false
        }
    }

    // Only expand these exact listing variants in the matching curriculum.
    // A generic prefix rule would merge distinct courses such as Communication Systems I and II.
    private fun listingTitle(code: String, raw: String): String {
        val expected = subjects[code]?.title ?: return raw
        if (programme != "B.E." || raw == expected) return raw
        return when {
            branch == "CSE" && semester == 3 && code == "CSAEC39" &&
                raw == "UNIX AND SHELL PROGRAMMING" && expected == "UNIX SHELL PROGRAMMING" -> expected
            branch == "CSE" && semester == 3 && code == "CS32" &&
                raw == "DIGITAL DESIGN AND COMPUTER" &&
                expected == "DIGITAL DESIGN AND COMPUTER ORGANIZATION" -> expected
            semester == 5 && code == "AL58" && raw == "RESEARCH METHODOLOGY AND INTELLECTUAL" &&
                expected == "RESEARCH METHODOLOGY AND INTELLECTUAL PROPERTY RIGHTS" -> expected
            else -> raw
        }
    }

    private val titles = mutableMapOf<String, String>()

    fun match(paper: ArchivePaper): PaperMatch {
        if (programme !in paper.programmes || semester !in paper.semesters ||
            (paper.namedBranches.isNotEmpty() && branch !in paper.namedBranches)) return PaperMatch.ARCHIVE
        // Reviewed multi-code headers name individual papers, unlike scraped group metadata.
        val printed = curriculum.printedCodes(paper.id)
        if (printed != null) {
            val title = titles.getOrPut(paper.subject) { paper.subject.archiveTitle() }
            if (printed.any { code ->
                    code in enrolled && (enrolled[code] == title || compatiblePrior(code))
                }) return PaperMatch.ENROLLED
            val reviewed = curriculum.sharedCodes(paper.id).filter { subjects[it]?.title == title }
            if (reviewed.any(::compatiblePrior)) return PaperMatch.PRIOR_SUBJECT
            if ((printed + reviewed).any { subjects[it]?.let { course ->
                    course.required && (course.title == title || branch in paper.namedBranches)
                } == true }) return PaperMatch.CURRICULUM
            return PaperMatch.ARCHIVE
        }
        val code = paper.fileCode() ?: return PaperMatch.ARCHIVE
        val raw = titles.getOrPut(paper.subject) { paper.subject.archiveTitle() }
        val title = listingTitle(code, raw)
        val named = branch in paper.namedBranches
        val direct = enrolled[code]
        val titleMatches = direct == raw || direct == title ||
            (direct != null && direct.isBlank() && subjects[code]?.title == title) ||
            (named && subjects[code]?.title == title && compatiblePrior(code)) ||
            (subjects[code]?.title == title && when (code) {
                "AL58" -> direct in setOf("INTELLECTUAL PROPERTY RIGHTS", "RESEARCH METHODOLOGY AND IPR")
                "UHV38" -> direct == "UNIVERSAL HUMAN VALUE"
                else -> false
            })
        if (direct != null && titleMatches) return PaperMatch.ENROLLED

        val prior = curriculum.priorSubject(paper.id, code)
        val subject = subjects[prior ?: code] ?: return PaperMatch.ARCHIVE
        if (cycle != null && code.cycle()?.let { it != cycle } == true) return PaperMatch.ARCHIVE
        if (prior != null && compatiblePrior(prior) && (named || title == subject.title)) return PaperMatch.PRIOR_SUBJECT
        if (subject.required && (named || title == subject.title)) return PaperMatch.CURRICULUM
        return PaperMatch.ARCHIVE
    }

    fun select(
        papers: List<ArchivePaper>, scope: PaperScope = defaultScope,
    ): List<ArchivePaper> {
        val selected = papers.filter {
            semester in it.semesters && (programme in it.programmes || it.programmes.isEmpty()) &&
                (scope == PaperScope.ALL || it.namedBranches.isEmpty() || branch in it.namedBranches)
        }
        if (scope == PaperScope.ALL) return selected
        val ranked = selected.groupBy(::match)
        return buildList {
            addAll(ranked[PaperMatch.ENROLLED].orEmpty())
            addAll(ranked[PaperMatch.PRIOR_SUBJECT].orEmpty())
            if (scope == PaperScope.BRANCH) {
                addAll(ranked[PaperMatch.CURRICULUM].orEmpty())
            }
        }
    }
}

internal class ArchiveResults(
    val papers: List<ArchivePaper>,
    val bySemester: Map<Int, List<ArchivePaper>>,
    val archiveFallback: Set<Int>,
) {
    fun visible(scope: PaperScope, semester: Int?): List<ArchivePaper> {
        if (scope == PaperScope.ALL) return if (semester == null) papers else papers.filter { semester in it.semesters }
        if (semester != null) return bySemester[semester].orEmpty()
        return bySemester.values.flatten().distinctBy { it.id }
    }
}

internal fun ArchiveCurriculum.results(
    papers: List<ArchivePaper>, context: ResourceContext, programme: String, enrollment: ArchiveEnrollment,
    scope: PaperScope? = null,
): ArchiveResults {
    val year = requireNotNull(context.year)
    val branch = requireNotNull(context.branch)
    val primary = if (year == 1 && programme == "B.E." && !branch.supportingDepartment) "fy" else branch.archiveDepartment
    if (scope == PaperScope.ALL) return ArchiveResults(papers, emptyMap(), emptySet())
    val fallback = mutableSetOf<Int>()
    val terms = (year * 2 - 1..year * 2).associateWith { semester ->
        val engine = ArchiveRelevance(this, context.copy(semester = semester), programme, enrollment)
        val matches = engine.select(papers, scope ?: engine.defaultScope)
        if (scope == PaperScope.MY_SUBJECTS || (scope == null && matches.isNotEmpty())) {
            matches
        } else {
            // Keep browsing distinct from recommendations, including pre-upgrade primary cache rows.
            val archive = papers.filter {
                (it.source?.department == primary || programme == "B.Arch" && programme in it.programmes) &&
                    semester in it.semesters &&
                    (programme in it.programmes || it.programmes.isEmpty()) &&
                    (it.namedBranches.isEmpty() || branch.code in it.namedBranches)
            }
            if (matches.isEmpty() && archive.isNotEmpty()) fallback += semester
            // Rank relevant groups first without splitting a subject across two cards.
            // Both subsets contain the original row objects. Identity keeps duplicate IDs distinct.
            val rank = java.util.IdentityHashMap<ArchivePaper, Int>(matches.size)
            matches.forEachIndexed { index, paper -> rank[paper] = index }
            val primaryRows = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<ArchivePaper, Boolean>())
            primaryRows.addAll(archive)
            papers.filter { it in rank || it in primaryRows }.archiveSubjects()
                .sortedBy { group -> group.papers.minOf { rank[it] ?: Int.MAX_VALUE } }
                .flatMap { it.papers }
        }
    }
    return ArchiveResults(papers, terms, fallback)
}
