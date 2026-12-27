package dev.msritian.resources

internal enum class Department(val title: String, val slug: String) {
    ASE("Aerospace Engineering", "aerospace-engineering"),
    ARCH("Architecture", "architecture"),
    AIDS("Artificial Intelligence & Data Science", "artificial-intelligence-data-science"),
    AIML("Artificial Intelligence & Machine Learning", "artificial-intelligence-machine-learning"),
    BT("Biotechnology", "biotechnology"),
    CHE("Chemical Engineering", "chemical-engineering"),
    CV("Civil Engineering", "civil-engineering"),
    EIE("Electronics & Instrumentation Engineering", "electronics-instrumentation-engineering"),
    CSE("Computer Science & Engineering", "computer-science-engineering"),
    CSE_AIML("Computer Science & Engineering (AI & ML)", "cse-aiml"),
    CSE_CS("Computer Science & Engineering (Cyber Security)", "cse-cyber-security"),
    EEE("Electrical & Electronics Engineering", "electrical-electronics-engineering"),
    ECE("Electronics & Communication Engineering", "electronics-communication-engineering"),
    ETE("Electronics & Telecommunication Engineering", "electronics-telecommunication-engineering"),
    IEM("Industrial Engineering & Management", "industrial-engineering-management"),
    ISE("Information Science & Engineering", "information-science-engineering"),
    MBA("Master of Business Administration", "mba"),
    MCA("Master of Computer Applications", "mca"),
    ME("Mechanical Engineering", "mechanical-engineering"),
    MD("Medical Electronics Engineering", "medical-electronics");

    val code get() = name.replace('_', '-')
    val page get() = "https://msrit.edu/departments/$slug"
}

internal data class Syllabus(
    val department: Department,
    val year: Int,
    val edition: String,
    val path: String,
    val digest: String? = null,
    val indexId: String = if (year == 1) "eie1" else department.name.lowercase() + year,
    val pageCount: Int? = null,
    val semesters: List<Int> = listOf(year * 2 - 1, year * 2),
    val label: String = edition,
    val current: Boolean = true,
) {
    val key get() = "${department.code}-$year-$edition"
    val title get() = "${department.code} syllabus"
    val semesterLabel get() = if (semesters.size == 1) "Semester ${semesters.single()}"
        else "Semesters ${semesters.joinToString(" & ")}"
}

internal val catalogue = syllabusCatalogueData.lineSequence().filter(String::isNotBlank).map { row ->
    val fields = row.split('|')
    Syllabus(
        department = Department.valueOf(fields[0].replace('-', '_')),
        year = fields[1].toInt(),
        edition = fields[2],
        path = fields[3],
        digest = fields[4],
        indexId = fields[5],
        pageCount = fields[6].toInt(),
        semesters = fields[7].split(',').map(String::toInt),
        label = fields[8],
        current = fields[9] == "current",
    )
}.toList()

internal fun syllabusEditions(department: Department?, semester: Int?): List<Syllabus> =
    if (semester == null) emptyList() else catalogue.filter { it.department == department && semester in it.semesters }

internal const val PDF_ROOT = "https://msrit.edu/storage/syllabus/"

// Only accept the four-column BE table. A changed layout must fail closed.
internal fun Syllabus.replacement(html: String): String? {
    val table = Regex("(?is)<table\\b[^>]*>(.*?)</table>").findAll(html)
        .map { it.groupValues[1] }.firstOrNull { "data-syl-title" in it } ?: return null
    val headers = Regex("(?is)<th\\b[^>]*>(.*?)</th>").findAll(table)
        .map { it.groupValues[1].trim() }.toList()
    if (headers != listOf("First Year", "Second Year", "Third Year", "Fourth Year")) return null
    val cells = Regex("(?is)<td\\b[^>]*>(.*?)</td>").findAll(table).toList()
    if (cells.size != 4) return null
    val anchor = Regex("(?is)<a\\b[^>]*data-syl-title[^>]*>").findAll(cells[year - 1].value)
        .singleOrNull()?.value ?: return null
    val title = Regex("""\sdata-syl-title="([^"]+)"""").find(anchor)?.groupValues?.get(1) ?: return null
    if (!Regex("""$edition(?:\s*[-–]\s*Scheme and Syllabus)?""").matches(title.trim())) return null
    val url = Regex("""\shref="([^"]+)"""").find(anchor)?.groupValues?.get(1) ?: return null
    return url.takeIf { it.startsWith(PDF_ROOT) && it.removePrefix(PDF_ROOT)
        .matches(Regex("""[a-zA-Z0-9_/-]+\.pdf""")) }
}
