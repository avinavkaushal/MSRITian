package dev.msritian.resources

internal enum class PaperPeriod {
    FIRST, SECOND, YEAR, UNCLASSIFIED, HISTORICAL_MCA;

    fun semester(year: Int): Int? = when (this) {
        FIRST -> year * 2 - 1
        SECOND -> year * 2
        YEAR, UNCLASSIFIED, HISTORICAL_MCA -> null
    }

    companion object {
        fun current(semester: Int?) = if (semester == null) YEAR else if (semester % 2 == 1) FIRST else SECOND
    }
}

internal fun ArchiveIndex.browsePlan(
    branch: ResourceBranch, year: Int, scope: PaperScope, period: PaperPeriod,
    codes: Set<String>, curriculum: ArchiveCurriculum,
): ArchivePlan {
    val all = scope == PaperScope.ALL
    if (all && branch.code == "MCA" && period == PaperPeriod.HISTORICAL_MCA) return historicalMca()
    val candidates = if (scope == PaperScope.BRANCH) codes + curriculum.requiredCodes(branch.code, year) else codes
    val plan = plan(branch, year, candidates, browseYear = all,
        headerIds = curriculum.matchingHeaders(candidates), targeted = year > 1)
    return if (all && period == PaperPeriod.UNCLASSIFIED) unclassified(plan.programme) else plan
}

internal fun List<ArchivePaper>.groupCourseCode(
    context: ResourceContext, period: PaperPeriod, enrolled: Set<String>, curriculum: ArchiveCurriculum?,
): String {
    val branch = context.branch ?: return displayCourseCode(emptySet())
    val year = context.year ?: return displayCourseCode(emptySet())
    val terms = when (period) {
        PaperPeriod.YEAR -> listOf(year * 2 - 1, year * 2)
        PaperPeriod.FIRST, PaperPeriod.SECOND -> listOfNotNull(period.semester(year))
        PaperPeriod.HISTORICAL_MCA, PaperPeriod.UNCLASSIFIED -> emptyList()
    }
    // A code on the other term's row must not inherit the active student's enrollment.
    for (term in terms.sortedBy { it != context.semester }) {
        val codes = filter { term in it.semesters }.listingCodes()
        if (term == context.semester) codes.firstOrNull { it in enrolled }?.let { return it }
        val subjects = curriculum?.term(branch.code, term).orEmpty()
        codes.firstOrNull { it in subjects }?.let { return it }
    }
    return displayCourseCode(emptySet())
}

// Build once for each immutable result and semester. Typing only filters the groups.
internal class PaperGroups(papers: List<ArchivePaper>) {
    val years: List<Int>
    val types: List<PaperType>
    val subjects = papers.archiveSubjects()

    init {
        val availableYears = mutableSetOf<Int>()
        val availableTypes = mutableSetOf<PaperType>()
        for (paper in papers) {
            paper.year?.let(availableYears::add)
            if (paper.tag.isNotBlank() || paper.type == PaperType.SUPPLEMENTARY) availableTypes.add(paper.type)
        }
        years = availableYears.sortedDescending()
        types = availableTypes.sorted()
    }

    fun filter(query: String, year: Int?, type: PaperType?, checkActive: () -> Unit = {}): List<ArchiveSubject> {
        val words = searchWords(query)
        if (words.isEmpty() && year == null && type == null) return subjects
        return buildList {
            subjects.forEachIndexed { i, subject ->
                if (i % 64 == 0) checkActive()
                subject.matching(words, null, year, type)?.let { add(it) }
            }
        }
    }
}
