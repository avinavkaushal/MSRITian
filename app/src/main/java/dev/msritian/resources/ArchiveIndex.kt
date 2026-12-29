package dev.msritian.resources

private val supporting = setOf("mat", "hum", "phy", "chy")
internal val departmentSlug = Regex("[a-z][a-z0-9_-]{0,31}")

internal val ResourceBranch.supportingDepartment get() = archiveDepartment in supporting

internal val ResourceBranch.archiveDepartment: String
    get() = archive ?: when (code) {
        "CHEM" -> "chy"
        "MATH" -> "mat"
        else -> code.lowercase()
    }

/** A physical listing. Unlike the old branch URL, mat:1 and fy:1 are distinct. */
internal data class ArchiveRoute(val department: String, val year: String) {
    init {
        require(valid(department, year))
    }

    val url get() = "$ARCHIVE_HOME?dept=$department&year=$year"

    companion object {
        val years = setOf("1", "2", "3", "4", "5", "other")
        fun valid(department: String, year: String) =
            departmentSlug.matches(department) && year in years && (department != "fy" || year == "1")

        fun primary(department: String, year: Int): ArchiveRoute {
            require(department in archiveDepartments && year in 1..4)
            return ArchiveRoute(if (year == 1) "fy" else department, year.toString())
        }
    }
}

internal data class ArchivePlan(
    val programme: String,
    val routes: List<ArchiveRoute>,
    val branch: String? = null,
    val semester: Int? = null,
)

internal class ArchiveIndex(lines: Sequence<String>) {
    private data class Correction(
        val programmes: Set<String>, val semesters: List<Int>, val codes: String,
        val title: String, val branches: Set<String>, val route: ArchiveRoute,
    )

    private val catalogues = mutableMapOf<String, MutableMap<ArchiveRoute, Set<String>>>()
    val totals = mutableMapOf<String, Int>()
    private val corrections = mutableMapOf<String, Correction>()

    init {
        for (line in lines) {
            val fields = line.split('|')
            when (fields[0]) {
                "total" -> totals[fields[1]] = fields[2].toInt()
                "route" -> catalogues.getOrPut(fields[1]) { linkedMapOf() }[ArchiveRoute(fields[2], fields[3])] =
                    fields[4].split(' ').filter(String::isNotEmpty).toSet()
                "paper" -> corrections[fields[1]] = Correction(
                    fields[2].split(" + ").toSet(), fields[3].split(", ").map(String::toInt),
                    fields[4], fields[5], fields[6].split(' ').filter(String::isNotEmpty).toSet(),
                    ArchiveRoute(fields[7], fields[8]),
                )
                else -> error("Invalid archive index")
            }
        }
    }

    private val correctionsByRoute = corrections.values.groupBy { it.route }

    // Only listing URLs leave the device. No course code, account or branch profile is sent.
    fun plan(
        branch: ResourceBranch, year: Int, courseCodes: Set<String> = emptySet(),
        semester: Int? = null, browseYear: Boolean = false, headerIds: Set<String> = emptySet(), targeted: Boolean = false,
    ): ArchivePlan {
        require(year in 1..branch.years)
        require(semester == null || (semester > 0 && (semester + 1) / 2 == year))
        val programme = when (branch.code) {
            "ARCH" -> "B.Arch"
            "MBA", "MCA" -> branch.code
            else -> "B.E."
        }
        val available = catalogues[programme].orEmpty().filterKeys { it.year == year.toString() }
        if (branch.supportingDepartment && !browseYear) {
            return ArchivePlan(programme, available.keys.filter { it.department == branch.archiveDepartment }, semester = semester)
        }
        val names = linkedSetOf<String>()
        if (programme == "B.E." && year == 1) names += "fy"
        names += branch.archiveDepartment
        if (programme == "B.E." && !targeted) names += supporting
        val codes = courseCodes.map { it.trim().uppercase() }.toSet()
        val routes = names.mapNotNullTo(linkedSetOf()) { name -> available.keys.find { it.department == name } }
        val reviewed = headerIds.mapNotNullTo(mutableSetOf()) { corrections[it]?.route }
        for ((route, tokens) in available) {
            if (browseYear || programme == "B.Arch" || codes.any(tokens::contains) || route in reviewed ||
                correctionsByRoute[route].orEmpty().any { branch.code in it.branches }) routes += route
        }
        return ArchivePlan(programme, routes.toList(), if (browseYear) null else branch.code, semester)
    }

    val bundledRoutes: Set<ArchiveRoute> = catalogues.values.flatMapTo(mutableSetOf()) { it.keys }

    fun historicalMca() = ArchivePlan("MCA", catalogues["MCA"].orEmpty().keys.filter { it.year == "3" })

    fun unclassified(programme: String) = ArchivePlan(
        programme, catalogues[programme].orEmpty().keys.filter { it.year == "other" },
    )

    // Match reviewed groups on the same page by both title and complete code set.
    // Neither an unfamiliar prefix nor a reused title is sufficient on its own.
    private fun programmeFor(route: ArchiveRoute, paper: ArchivePaper): Set<String> {
        if (paper.programmes.singleOrNull() != "B.E.") return paper.programmes
        if (route.department == "mat" && route.year == "1" && paper.semesters == listOf(1)) {
            val codes = paper.codes.uppercase().split(',').map { it.trim() }.toSet()
            val reviewed = when (paper.subject.uppercase()) {
                "ADVANCED MATHEMATICS" -> codes == setOf("MSTR11", "MCIDE12", "MDCEPE21")
                "EXPERIMENTAL DESIGN" -> codes == setOf("MBTE06", "MBTE07") || codes == setOf("MBT12")
                "EXPERIMENTAL DESIGN AND ANALYSIS" -> codes == setOf("MBT12")
                else -> false
            }
            if (reviewed) return setOf("M.Tech")
        }
        if (route.department == "hum" && route.year == "2" && paper.semesters == listOf(4) &&
            paper.subject.equals("Constitutional Law", true) &&
            paper.codes.replace(" ", "").uppercase() in setOf("AR408", "22/23/24/AR408")) return setOf("B.Arch")
        return paper.programmes
    }

    fun apply(route: ArchiveRoute, paper: ArchivePaper): ArchivePaper {
        val patch = corrections[paper.id] ?: return paper.copy(source = route, programmes = programmeFor(route, paper))
        return paper.copy(
            programmes = patch.programmes, semesters = patch.semesters, codes = patch.codes,
            subject = patch.title.ifBlank { paper.subject }, namedBranches = patch.branches, source = route,
        )
    }
}
