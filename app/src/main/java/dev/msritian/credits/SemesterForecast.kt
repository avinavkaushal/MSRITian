package dev.msritian.credits

import dev.msritian.data.Course
import kotlin.math.ceil

// MSRIT B.E. 2024–25 regulations §§8.1–8.6, 8.13 and 9.1–9.2.
// Absolute marking only. A planning cutoff never changes published eligibility.
internal enum class AbsoluteGrade(val letter: String, val minimum: Int, val points: Int) {
    O("O", 90, 10), A_PLUS("A+", 80, 9), A("A", 70, 8), B_PLUS("B+", 60, 7),
    B("B", 55, 6), C("C", 50, 5), P("P", 40, 4), F("F", 0, 0);

    fun requiredSee(cie: Double): Double? {
        if (this == F || cie !in 20.0..50.0) return null
        return (ceil((minimum - cie) * 2) / 2).coerceAtLeast(PASS_MINIMUM_SEE).takeIf { it <= 50.0 }
    }
}

internal const val PASS_MINIMUM_SEE = 17.5

internal fun gradeTargets(cie: Double): List<Pair<AbsoluteGrade, Double?>> {
    val targets = AbsoluteGrade.entries.filter { it != AbsoluteGrade.F }.map { it to it.requiredSee(cie) }
    val highestAtPass = targets.firstOrNull { it.second == PASS_MINIMUM_SEE }?.first
    return targets.filter { (grade, need) -> need != PASS_MINIMUM_SEE || grade == highestAtPass }
}

internal fun predictGrade(cie: Double, see: Double): AbsoluteGrade? {
    if (cie !in 20.0..50.0 || see !in 0.0..50.0) return null
    if (see < PASS_MINIMUM_SEE) return AbsoluteGrade.F
    return AbsoluteGrade.entries.first { cie + see >= it.minimum }
}

private val noExam = Regex("""\b(internship|field\s*work|mini[ -]?project|seminar)\b""", RegexOption.IGNORE_CASE)

internal enum class PredictionBlock(val message: String, val manual: Boolean) {
    DENIED("Marked ineligible by the portal", false),
    CIE_ONLY("CIE-only course · estimate a grade", true),
    PENDING("Final CIE pending · estimate a grade", true),
    DIFFERENT_SCALE("Outside the 50/50 scheme · estimate a grade", true),
    LOW_CIE("Below the 20/50 CIE cutoff", false),
}

internal fun Course.predictionBlock(eligibility: PublishedExamEligibility): PredictionBlock? = when {
    eligibility == PublishedExamEligibility.INELIGIBLE -> PredictionBlock.DENIED
    // Section 8.5 explicitly lists these CIE-only activities.
    noExam.containsMatchIn(name) -> PredictionBlock.CIE_ONLY
    finalCie == null -> PredictionBlock.PENDING
    maxCie != 50.0 || finalCie !in 0.0..50.0 -> PredictionBlock.DIFFERENT_SCALE
    finalCie < 20 -> PredictionBlock.LOW_CIE
    else -> null
}

internal data class ForecastCourse(val credits: Double?, val grade: AbsoluteGrade?)
internal data class Forecast(val sgpa: Double?, val cgpa: Double?, val incomplete: Int)

internal fun forecast(courses: List<ForecastCourse>, previousCredits: Double?, previousCgpa: Double?): Forecast {
    val incomplete = courses.count { it.credits == null || (it.credits > 0 && it.grade == null) }
    val graded = courses.filter { (it.credits ?: 0.0) > 0 && it.grade != null }
    if (incomplete > 0 || graded.isEmpty()) return Forecast(null, null, incomplete)
    val points = graded.sumOf { requireNotNull(it.credits) * requireNotNull(it.grade).points }
    val registered = graded.sumOf { requireNotNull(it.credits) }
    val passed = graded.filter { it.grade != AbsoluteGrade.F }.sumOf { requireNotNull(it.credits) }
    val cgpa = when {
        previousCredits == null || previousCredits !in 0.0..2000.0 -> null
        previousCredits == 0.0 -> if (passed > 0) points / passed else null
        previousCgpa == null || previousCgpa !in 0.0..10.0 -> null
        else -> (previousCgpa * previousCredits + points) / (previousCredits + passed)
    }
    return Forecast(points / registered, cgpa, 0)
}
