package dev.msritian.resources

import android.content.Context
import androidx.core.content.edit
import dev.msritian.data.Profile
import java.util.Locale

internal data class ResourceBranch(
    val code: String,
    val name: String,
    val archive: String? = null,
    val aliases: List<String> = emptyList(),
    val years: Int = 4,
    val slug: String? = null,
) {
    val department get() = Department.entries.firstOrNull { it.code == code }
    val website get() = department?.page ?: slug?.let { "https://msrit.edu/departments/$it" } ?: "https://msrit.edu/departments"
}

// Source: MSRIT's department directory. Archive keys are only assigned where the paper catalogue supports them.
internal val resourceBranches = listOf(
    ResourceBranch("ASE", "Aerospace Engineering", "aero", aliases = listOf("AE", "AERO"), slug = "aerospace-engineering"),
    ResourceBranch("ARCH", "Architecture", aliases = listOf("B.Arch"), years = 5, slug = "architecture"),
    ResourceBranch("AIDS", "Artificial Intelligence & Data Science", "aiml", aliases = listOf("AI & DS", "AI&DS"), slug = "artificial-intelligence-data-science"),
    ResourceBranch("AIML", "Artificial Intelligence & Machine Learning", "aiml", aliases = listOf("AI & ML"), slug = "artificial-intelligence-machine-learning"),
    ResourceBranch("BT", "Biotechnology", "bt", slug = "biotechnology"),
    ResourceBranch("CHE", "Chemical Engineering", "ch", aliases = listOf("CH"), slug = "chemical-engineering"),
    ResourceBranch("CHEM", "Chemistry", slug = "chemistry"),
    ResourceBranch("CV", "Civil Engineering", "cv", aliases = listOf("CE"), slug = "civil-engineering"),
    ResourceBranch("CSE", Department.CSE.title, "cse", listOf("CS")),
    ResourceBranch("CSE-AIML", "Computer Science & Engineering (AI & ML)", "csecy",
        aliases = listOf("CSE (Artificial Intelligence & Machine Learning)"), slug = "cse-aiml"),
    ResourceBranch("CSE-CS", "Computer Science & Engineering (Cyber Security)", "csecy",
        aliases = listOf("CSE (CS)", "CSE (Cyber Security)", "CSE-CY"), slug = "cse-cyber-security"),
    ResourceBranch("EEE", "Electrical & Electronics Engineering", "eee", aliases = listOf("EE"), slug = "electrical-electronics-engineering"),
    ResourceBranch("ECE", Department.ECE.title, "ece", listOf("EC")),
    ResourceBranch("EIE", Department.EIE.title, "eie", listOf("EI")),
    ResourceBranch("ETE", "Electronics & Telecommunication Engineering", "ete", aliases = listOf("ET"), slug = "electronics-telecommunication-engineering"),
    ResourceBranch("HUM", "Humanities and Social Sciences", slug = "humanities"),
    ResourceBranch("IEM", "Industrial Engineering & Management", "iem", aliases = listOf("IM"), slug = "industrial-engineering-management"),
    ResourceBranch("ISE", "Information Science & Engineering", "ise", aliases = listOf("IS"), slug = "information-science-engineering"),
    ResourceBranch("MBA", "Master of Business Administration", years = 2, slug = "mba"),
    ResourceBranch("MCA", "Master of Computer Applications", years = 2, slug = "mca"),
    ResourceBranch("MATH", "Mathematics", slug = "mathematics"),
    ResourceBranch("ME", "Mechanical Engineering", "me", aliases = listOf("MEE"), slug = "mechanical-engineering"),
    ResourceBranch("MD", "Medical Electronics Engineering", "ml", aliases = listOf("ML", "MEE Medical Electronics"), slug = "medical-electronics"),
    ResourceBranch("PHY", "Physics", slug = "physics"),
)

private fun String.branchKey(): String = lowercase(Locale.ROOT)
    .replace("&", "and").replace(Regex("[^a-z0-9]"), "")

internal fun findResourceBranch(value: String?): ResourceBranch? {
    val key = value?.branchKey()?.takeIf(String::isNotEmpty) ?: return null
    return resourceBranches.firstOrNull { branch ->
        (branch.aliases + branch.code + branch.name).any { it.branchKey() == key }
    }
}

internal data class ResourceContext(val branch: ResourceBranch?, val semester: Int?) {
    val year get() = semester?.let { (it + 1) / 2 }
    val ready get() = branch != null && semester != null
    val label get() = listOfNotNull(branch?.code, year?.let { "Year $it" }, semester?.let { "Sem $it" })
        .joinToString(" · ").ifEmpty { "Choose branch & semester" }

    fun withBranch(value: ResourceBranch) = copy(branch = value,
        semester = semester?.takeIf { it <= value.years * 2 })
}

internal fun profileResourceContext(profile: Profile?): ResourceContext {
    val branch = findResourceBranch(profile?.branch)
    val semester = profile?.semester?.takeIf { it in 1..(2 * (branch?.years ?: 5)) }
    return ResourceContext(branch, semester)
}

internal class ResourceContextStore(context: Context, accountId: String?) {
    private val prefs = context.getSharedPreferences("resource_context", Context.MODE_PRIVATE)
    private val legacy = context.getSharedPreferences("syllabus", Context.MODE_PRIVATE)
    private val prefix = "${accountId ?: "local"}/"

    fun resolve(profile: ResourceContext): ResourceContext {
        val branch = profile.branch ?: findResourceBranch(prefs.getString(prefix + "branch", null)
            ?: if (accountIdIsLocal && !asked) legacy.getString("department", null) else null)
        val years = branch?.years ?: 5
        val semester = (profile.semester ?: prefs.getInt(prefix + "semester", 0))
            .takeIf { it in 1..(years * 2) }
        val legacyYear = if (accountIdIsLocal && !asked) legacy.getInt("year", 0) else 0
        // A year-only preference opens the same catalogue volume at its first semester.
        val compatibleSemester = prefs.getInt(prefix + "year", legacyYear)
            .takeIf { it in 1..years }?.let { it * 2 - 1 }
        return ResourceContext(branch, semester ?: compatibleSemester)
    }

    private val accountIdIsLocal = accountId == null
    val asked get() = prefs.getBoolean(prefix + "asked", false)

    fun markAsked() = prefs.edit { putBoolean(prefix + "asked", true) }

    fun saveMissing(profile: ResourceContext, value: ResourceContext) = prefs.edit {
        if (profile.branch == null) putString(prefix + "branch", value.branch?.code)
        if (profile.semester == null) {
            remove(prefix + "year")
            value.semester?.let { putInt(prefix + "semester", it) } ?: remove(prefix + "semester")
        }
        putBoolean(prefix + "asked", true)
    }

    fun reset() = prefs.edit {
        remove(prefix + "branch")
        remove(prefix + "year")
        remove(prefix + "semester")
        putBoolean(prefix + "asked", true)
    }
}
