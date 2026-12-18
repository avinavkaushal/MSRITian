package dev.msritian.credits

import dev.msritian.data.Course
import dev.msritian.data.CourseSnapshot
import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode
import java.text.NumberFormat
import java.util.Locale

const val DEFAULT_GRADE_POINT_SCALE = 10.0
const val MIN_GRADE_POINT_SCALE = 1.0
const val MAX_GRADE_POINT_SCALE = 100.0
const val MAX_COURSE_CREDITS = 40.0
const val MAX_TERM_CREDITS = 200.0
internal const val CREDITS_EPSILON = 1e-6

private val SCOPED_PORTAL_ID_REGEX = Regex("^portal-([a-f0-9]{32})-([1-9]|1[0-2])$")
private val LEGACY_PORTAL_ID_REGEX = Regex("^portal-([1-9]|1[0-2])$")
private val SCALE_PRESETS = listOf(10.0, 4.0)

/**
 * Authoritative examination eligibility as explicitly published by an institutional source.
 * Never inferred from attendance percentages or CIE scores.
 */
enum class PublishedExamEligibility(val label: String) {
    UNKNOWN("Unknown"),
    ELIGIBLE("Eligible"),
    INELIGIBLE("Not eligible"),
}

/** Provenance of an effective credit or grade-point value used in display or calculation. */
enum class ValueProvenance {
    UNAVAILABLE,
    PUBLISHED,
    STUDENT_SCENARIO,
}

/**
 * Explicitly published per-course credit, examination eligibility, and grade metadata when
 * evidenced by an authoritative source.
 */
data class PublishedCourseAcademicMeta(
    val courseCode: String,
    val credits: Double? = null,
    val examEligibility: PublishedExamEligibility = PublishedExamEligibility.UNKNOWN,
    val eligibilityDetail: String? = null,
    val gradeLabel: String? = null,
    val gradePoints: Double? = null,
    val sourceLabel: String? = null,
    val sourceDate: String? = null,
)

/**
 * Explicitly published semester-level GPA and credit metadata when evidenced by an
 * authoritative source.
 */
data class PublishedSemesterAcademicMeta(
    val profileId: String,
    val semester: Int? = null,
    val sgpa: Double? = null,
    val cgpa: Double? = null,
    val earnedCredits: Double? = null,
    val registeredCredits: Double? = null,
    val scaleMax: Double? = null,
    val sourceLabel: String? = null,
    val sourceDate: String? = null,
)

/**
 * Student-entered hypothetical credit and grade point scenario for one course within a
 * specific account and semester.
 */
data class CourseScenarioInput(
    val courseCode: String,
    val credits: Double? = null,
    val gradePoint: Double? = null,
    val seeTarget: Double? = null,
    val manualGrade: String? = null,
)

/**
 * Student-entered prior or external semester term used only in estimated CGPA calculations
 * for the owning account.
 */
data class PriorSemesterScenarioEntry(
    val id: String,
    val label: String,
    val semesterNumber: Int? = null,
    val credits: Double,
    val sgpa: Double,
)

/**
 * Stored per-semester summary for an account so non-active synced semesters of the same
 * account can contribute to estimated CGPA without cross-account leakage.
 */
data class AccountSemesterScenarioSummary(
    val profileId: String,
    val semester: Int,
    val publishedSgpa: Double? = null,
    val publishedCredits: Double? = null,
    val estimatedSgpa: Double? = null,
    val estimatedGpaCredits: Double? = null,
    val estimatedTotalCredits: Double? = null,
    val estimatedWeightedPoints: Double? = null,
    val hasStudentEnteredInputs: Boolean = false,
    val hasOutOfScaleInputs: Boolean = false,
    val updatedAt: Long = 0L,
)

/** Complete Phase 11 credit, eligibility, and GPA state scoped to one account key. */
data class AccountCreditsState(
    val accountKey: String,
    val scaleMax: Double = DEFAULT_GRADE_POINT_SCALE,
    val semesterInputs: Map<String, Map<String, CourseScenarioInput>> = emptyMap(),
    val publishedCourses: Map<String, Map<String, PublishedCourseAcademicMeta>> = emptyMap(),
    val publishedSemesters: Map<String, PublishedSemesterAcademicMeta> = emptyMap(),
    val semesterSummaries: Map<String, AccountSemesterScenarioSummary> = emptyMap(),
    val priorSemesters: List<PriorSemesterScenarioEntry> = emptyList(),
    val examHistory: dev.msritian.portal.ExamHistory? = null,
)

data class ResolvedCourseAcademicInfo(
    val course: Course,
    val publishedMeta: PublishedCourseAcademicMeta?,
    val studentScenario: CourseScenarioInput?,
    val examEligibility: PublishedExamEligibility,
    val effectiveCredits: Double?,
    val creditsProvenance: ValueProvenance,
    val effectiveGradePoint: Double?,
    val gradePointProvenance: ValueProvenance,
    val isIncludedInEstimatedSgpa: Boolean,
    val weightedPoints: Double?,
    val exceedsScale: Boolean,
)

data class EligibilityBreakdown(
    val totalCourses: Int,
    val eligibleCount: Int,
    val ineligibleCount: Int,
    val unknownCount: Int,
) {
    val hasAnyPublishedEligibility: Boolean get() = eligibleCount + ineligibleCount > 0
}

data class SgpaEvaluation(
    val publishedSgpa: Double?,
    val publishedCgpa: Double?,
    val publishedCredits: Double?,
    val publishedScaleMax: Double?,
    val estimatedSgpa: Double?,
    val totalAssignedCredits: Double,
    val gpaCreditDenominator: Double,
    val weightedGradePointSum: Double,
    val includedCourseCount: Int,
    val zeroCreditCourseCount: Int,
    val missingCreditsCourseCount: Int,
    val missingGradePointCourseCount: Int,
    val outOfScaleCount: Int,
    val totalCourseCount: Int,
    val hasStudentEnteredInputs: Boolean,
    val hasPublishedCourseValuesOnly: Boolean,
    val usesScaleMax: Double,
)

data class CgpaTermContribution(
    val id: String,
    val label: String,
    val semesterNumber: Int?,
    val credits: Double? = null,
    val sgpa: Double? = null,
    val weightedPoints: Double? = null,
    val isCurrentSemester: Boolean,
    val isPublished: Boolean,
    val isStudentEntered: Boolean,
    val editablePriorId: String? = null,
    val exceedsScale: Boolean = false,
)

data class CgpaEvaluation(
    val publishedCgpa: Double?,
    val estimatedCgpa: Double?,
    val totalCreditsIncluded: Double,
    val totalWeightedPoints: Double,
    val termContributions: List<CgpaTermContribution>,
    val outOfScaleTermCount: Int,
    val hasStudentEnteredInputs: Boolean,
    val usesScaleMax: Double,
)

sealed interface NumericInputResult {
    data object Empty : NumericInputResult
    data class Valid(val value: Double) : NumericInputResult
    data class Invalid(val message: String) : NumericInputResult
}

data class PriorSemesterValidation(
    val label: String? = null,
    val semesterNumber: Int? = null,
    val credits: Double? = null,
    val sgpa: Double? = null,
    val labelError: String? = null,
    val semesterError: String? = null,
    val creditsError: String? = null,
    val sgpaError: String? = null,
) {
    val isValid: Boolean
        get() = label != null &&
            credits != null &&
            sgpa != null &&
            labelError == null &&
            semesterError == null &&
            creditsError == null &&
            sgpaError == null
}

fun normalizeCourseCode(code: String): String = code.trim().uppercase(Locale.ROOT)

/**
 * Derives the account isolation key for Phase 11 persistence.
 * Scoped portal profiles (`portal-<32hex>-<sem>`) share cumulative CGPA state only across
 * semesters of that exact account; demo, manual, and legacy profiles remain isolated by
 * full profile ID.
 */
fun resolveCreditAccountKey(profileId: String): String {
    val trimmed = profileId.trim()
    val match = SCOPED_PORTAL_ID_REGEX.matchEntire(trimmed)
    return if (match != null) {
        "acct-${match.groupValues[1]}"
    } else {
        "isolated-$trimmed"
    }
}

fun extractSemesterFromProfileId(profileId: String): Int? {
    val trimmed = profileId.trim()
    SCOPED_PORTAL_ID_REGEX.matchEntire(trimmed)?.let {
        return it.groupValues[2].toIntOrNull()
    }
    LEGACY_PORTAL_ID_REGEX.matchEntire(trimmed)?.let {
        return it.groupValues[1].toIntOrNull()
    }
    return null
}

fun availableScalePresets(): List<Double> = SCALE_PRESETS

fun parseFiniteInputNumber(raw: String): Double? {
    val trimmed = raw.trim().replace(',', '.')
    if (trimmed.isEmpty()) return null
    val parsed = trimmed.toDoubleOrNull()?.takeIf { it.isFinite() } ?: return null
    return if (parsed == 0.0) 0.0 else parsed
}

fun parseCreditsInput(raw: String): NumericInputResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return NumericInputResult.Empty
    val parsed = parseFiniteInputNumber(trimmed)
        ?: return NumericInputResult.Invalid("Enter a valid credit number.")
    if (parsed < 0.0 || parsed > MAX_COURSE_CREDITS) {
        return NumericInputResult.Invalid("Enter 0 to ${formatCreditValue(MAX_COURSE_CREDITS)}.")
    }
    return NumericInputResult.Valid(parsed)
}

fun parseGradePointInput(
    raw: String,
    scaleMax: Double = DEFAULT_GRADE_POINT_SCALE,
): NumericInputResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return NumericInputResult.Empty
    val safeScale = sanitizeScaleMax(scaleMax)
    val parsed = parseFiniteInputNumber(trimmed)
        ?: return NumericInputResult.Invalid("Enter a valid grade point.")
    if (parsed < 0.0 || parsed > safeScale + CREDITS_EPSILON) {
        return NumericInputResult.Invalid("Enter 0 to ${formatCreditValue(safeScale)}.")
    }
    return NumericInputResult.Valid(parsed.coerceIn(0.0, safeScale))
}

fun parseScaleMaxInput(raw: String): NumericInputResult {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return NumericInputResult.Invalid("Enter a scale maximum.")
    val parsed = parseFiniteInputNumber(trimmed)
        ?: return NumericInputResult.Invalid("Enter a valid scale number.")
    if (parsed < MIN_GRADE_POINT_SCALE || parsed > MAX_GRADE_POINT_SCALE) {
        return NumericInputResult.Invalid(
            "Enter ${formatCreditValue(MIN_GRADE_POINT_SCALE)} to ${formatCreditValue(MAX_GRADE_POINT_SCALE)}.",
        )
    }
    return NumericInputResult.Valid(parsed)
}

fun sanitizeScaleMax(scaleMax: Double): Double =
    if (scaleMax.isFinite() && scaleMax in MIN_GRADE_POINT_SCALE..MAX_GRADE_POINT_SCALE) {
        scaleMax
    } else {
        DEFAULT_GRADE_POINT_SCALE
    }

fun sanitizeOptionalTextLabel(raw: String?, maxLength: Int): String? {
    val clean = raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() } ?: return null
    if (clean.length > maxLength) return null
    if (clean.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) return null
    return clean
}

fun validatePriorSemesterInput(
    rawLabel: String,
    rawSemesterNumber: String,
    rawCredits: String,
    rawSgpa: String,
    scaleMax: Double,
): PriorSemesterValidation {
    val safeScale = sanitizeScaleMax(scaleMax)
    val cleanLabel = sanitizeOptionalTextLabel(rawLabel, 50)
    val labelError = when {
        rawLabel.trim().isEmpty() -> "Enter a semester label."
        cleanLabel == null -> "Use up to 50 standard characters."
        else -> null
    }

    val semTrimmed = rawSemesterNumber.trim()
    var parsedSem: Int? = null
    var semesterError: String? = null
    if (semTrimmed.isNotEmpty()) {
        val sem = semTrimmed.toIntOrNull()
        if (sem == null || sem !in 1..12) {
            semesterError = "Enter 1 to 12 or leave blank."
        } else {
            parsedSem = sem
        }
    }

    val creditsTrimmed = rawCredits.trim()
    val parsedCredits = parseFiniteInputNumber(creditsTrimmed)
    val creditsError = when {
        creditsTrimmed.isEmpty() -> "Enter credits greater than 0."
        parsedCredits == null || parsedCredits <= 0.0 || parsedCredits > MAX_TERM_CREDITS ->
            "Enter > 0 up to ${formatCreditValue(MAX_TERM_CREDITS)}."
        else -> null
    }

    val sgpaTrimmed = rawSgpa.trim()
    val parsedSgpa = parseFiniteInputNumber(sgpaTrimmed)
    val sgpaError = when {
        sgpaTrimmed.isEmpty() -> "Enter SGPA."
        parsedSgpa == null || parsedSgpa < 0.0 || parsedSgpa > safeScale + CREDITS_EPSILON ->
            "Enter 0 to ${formatCreditValue(safeScale)}."
        else -> null
    }

    return PriorSemesterValidation(
        label = if (labelError == null) cleanLabel else null,
        semesterNumber = if (semesterError == null) parsedSem else null,
        credits = if (creditsError == null) parsedCredits else null,
        sgpa = if (sgpaError == null) parsedSgpa?.coerceIn(0.0, safeScale) else null,
        labelError = labelError,
        semesterError = semesterError,
        creditsError = creditsError,
        sgpaError = sgpaError,
    )
}

fun validatePublishedCourseMeta(meta: PublishedCourseAcademicMeta): PublishedCourseAcademicMeta {
    val normalizedCode = normalizeCourseCode(meta.courseCode)
    require(normalizedCode.isNotEmpty() && normalizedCode.length <= 24) { "Invalid course code." }
    val cleanCredits = meta.credits?.let { c ->
        require(c.isFinite() && c in 0.0..MAX_COURSE_CREDITS) { "Published credits out of range." }
        if (c == 0.0) 0.0 else c
    }
    val cleanGradePoints = meta.gradePoints?.let { gp ->
        require(gp.isFinite() && gp in 0.0..MAX_GRADE_POINT_SCALE) { "Published grade points out of range." }
        if (gp == 0.0) 0.0 else gp
    }
    return PublishedCourseAcademicMeta(
        courseCode = normalizedCode,
        credits = cleanCredits,
        examEligibility = meta.examEligibility,
        eligibilityDetail = sanitizeOptionalTextLabel(meta.eligibilityDetail, 120),
        gradeLabel = sanitizeOptionalTextLabel(meta.gradeLabel, 16),
        gradePoints = cleanGradePoints,
        sourceLabel = sanitizeOptionalTextLabel(meta.sourceLabel, 40),
        sourceDate = sanitizeOptionalTextLabel(meta.sourceDate, 24),
    )
}

fun validatePublishedSemesterMeta(meta: PublishedSemesterAcademicMeta): PublishedSemesterAcademicMeta {
    require(meta.profileId.isNotBlank()) { "Missing profile ID." }
    meta.semester?.let { require(it in 1..12) { "Invalid semester." } }
    val cleanScale = meta.scaleMax?.let {
        require(it.isFinite() && it in MIN_GRADE_POINT_SCALE..MAX_GRADE_POINT_SCALE) {
            "Published scale out of range."
        }
        it
    }
    val upperBound = cleanScale ?: MAX_GRADE_POINT_SCALE
    val cleanSgpa = meta.sgpa?.let {
        require(it.isFinite() && it >= 0.0 && it <= upperBound + CREDITS_EPSILON) {
            "Published SGPA out of range."
        }
        if (it == 0.0) 0.0 else it.coerceIn(0.0, upperBound)
    }
    val cleanCgpa = meta.cgpa?.let {
        require(it.isFinite() && it >= 0.0 && it <= upperBound + CREDITS_EPSILON) {
            "Published CGPA out of range."
        }
        if (it == 0.0) 0.0 else it.coerceIn(0.0, upperBound)
    }
    val cleanEarned = meta.earnedCredits?.let {
        require(it.isFinite() && it in 0.0..2000.0) { "Published earned credits out of range." }
        if (it == 0.0) 0.0 else it
    }
    val cleanRegistered = meta.registeredCredits?.let {
        require(it.isFinite() && it in 0.0..2000.0) { "Published registered credits out of range." }
        if (it == 0.0) 0.0 else it
    }
    return meta.copy(
        sgpa = cleanSgpa,
        cgpa = cleanCgpa,
        earnedCredits = cleanEarned,
        registeredCredits = cleanRegistered,
        scaleMax = cleanScale,
        sourceLabel = sanitizeOptionalTextLabel(meta.sourceLabel, 40),
        sourceDate = sanitizeOptionalTextLabel(meta.sourceDate, 24),
    )
}

/**
 * Resolves published and student-entered values for one [course].
 * Never infers [PublishedExamEligibility] from attendance or CIE scores.
 */
fun resolveCourseAcademicInfo(
    course: Course,
    publishedMeta: PublishedCourseAcademicMeta?,
    studentScenario: CourseScenarioInput?,
    scaleMax: Double = DEFAULT_GRADE_POINT_SCALE,
): ResolvedCourseAcademicInfo {
    val safeScale = sanitizeScaleMax(scaleMax)
    val examEligibility = publishedMeta?.examEligibility ?: PublishedExamEligibility.UNKNOWN

    val effectiveCredits: Double?
    val creditsProvenance: ValueProvenance
    when {
        studentScenario?.credits != null -> {
            effectiveCredits = studentScenario.credits
            creditsProvenance = ValueProvenance.STUDENT_SCENARIO
        }
        publishedMeta?.credits != null -> {
            effectiveCredits = publishedMeta.credits
            creditsProvenance = ValueProvenance.PUBLISHED
        }
        else -> {
            effectiveCredits = null
            creditsProvenance = ValueProvenance.UNAVAILABLE
        }
    }

    val effectiveGradePoint: Double?
    val gradePointProvenance: ValueProvenance
    when {
        studentScenario?.gradePoint != null -> {
            effectiveGradePoint = studentScenario.gradePoint
            gradePointProvenance = ValueProvenance.STUDENT_SCENARIO
        }
        publishedMeta?.gradePoints != null -> {
            effectiveGradePoint = publishedMeta.gradePoints
            gradePointProvenance = ValueProvenance.PUBLISHED
        }
        else -> {
            effectiveGradePoint = null
            gradePointProvenance = ValueProvenance.UNAVAILABLE
        }
    }

    val exceedsScale = effectiveGradePoint != null &&
        (!effectiveGradePoint.isFinite() || effectiveGradePoint < 0.0 || effectiveGradePoint > safeScale + CREDITS_EPSILON)

    val included = effectiveCredits != null &&
        effectiveCredits.isFinite() &&
        effectiveCredits > CREDITS_EPSILON &&
        effectiveGradePoint != null &&
        !exceedsScale

    val weightedPoints = if (included) {
        BigDecimal.valueOf(requireNotNull(effectiveCredits))
            .multiply(BigDecimal.valueOf(requireNotNull(effectiveGradePoint)))
            .toDouble()
    } else {
        null
    }

    return ResolvedCourseAcademicInfo(
        course = course,
        publishedMeta = publishedMeta,
        studentScenario = studentScenario,
        examEligibility = examEligibility,
        effectiveCredits = effectiveCredits,
        creditsProvenance = creditsProvenance,
        effectiveGradePoint = effectiveGradePoint,
        gradePointProvenance = gradePointProvenance,
        isIncludedInEstimatedSgpa = included,
        weightedPoints = weightedPoints,
        exceedsScale = exceedsScale,
    )
}

fun resolveSemesterCourses(
    courses: List<CourseSnapshot>,
    accountState: AccountCreditsState,
    profileId: String,
): List<ResolvedCourseAcademicInfo> {
    val publishedMap = accountState.publishedCourses[profileId].orEmpty()
    val scenarioMap = accountState.semesterInputs[profileId].orEmpty()
    val scaleMax = sanitizeScaleMax(accountState.scaleMax)
    return courses.map { snapshot ->
        val code = normalizeCourseCode(snapshot.course.code)
        resolveCourseAcademicInfo(
            course = snapshot.course,
            publishedMeta = publishedMap[code],
            studentScenario = scenarioMap[code],
            scaleMax = scaleMax,
        )
    }
}

fun computeEligibilityBreakdown(resolved: List<ResolvedCourseAcademicInfo>): EligibilityBreakdown {
    var eligible = 0
    var ineligible = 0
    var unknown = 0
    for (item in resolved) {
        when (item.examEligibility) {
            PublishedExamEligibility.ELIGIBLE -> eligible++
            PublishedExamEligibility.INELIGIBLE -> ineligible++
            PublishedExamEligibility.UNKNOWN -> unknown++
        }
    }
    return EligibilityBreakdown(
        totalCourses = resolved.size,
        eligibleCount = eligible,
        ineligibleCount = ineligible,
        unknownCount = unknown,
    )
}

/**
 * Computes published vs estimated SGPA for the active semester.
 * Preserves published 0.0 scores and 0.0 credit courses while keeping scenario values separate.
 */
fun evaluateSgpa(
    resolved: List<ResolvedCourseAcademicInfo>,
    publishedSemester: PublishedSemesterAcademicMeta?,
    scaleMax: Double = DEFAULT_GRADE_POINT_SCALE,
): SgpaEvaluation {
    val safeScale = sanitizeScaleMax(scaleMax)
    var totalAssigned = BigDecimal.ZERO
    var gpaDenom = BigDecimal.ZERO
    var weightedSum = BigDecimal.ZERO
    var includedCount = 0
    var zeroCreditCount = 0
    var missingCreditsCount = 0
    var missingGradePointCount = 0
    var outOfScaleCount = 0
    var hasStudentInputs = false
    var hasPublishedCourseValues = false
    var publishedCreditsOnlySum = BigDecimal.ZERO
    var publishedCreditsCourseCount = 0

    for (item in resolved) {
        if (item.creditsProvenance == ValueProvenance.STUDENT_SCENARIO ||
            item.gradePointProvenance == ValueProvenance.STUDENT_SCENARIO
        ) {
            hasStudentInputs = true
        }
        if (item.creditsProvenance == ValueProvenance.PUBLISHED ||
            item.gradePointProvenance == ValueProvenance.PUBLISHED
        ) {
            hasPublishedCourseValues = true
        }
        item.publishedMeta?.credits?.let { pubCr ->
            if (pubCr.isFinite() && pubCr >= 0.0) {
                publishedCreditsOnlySum = publishedCreditsOnlySum.add(BigDecimal.valueOf(pubCr))
                publishedCreditsCourseCount++
            }
        }
        if (item.exceedsScale) {
            outOfScaleCount++
        }

        val credits = item.effectiveCredits
        if (credits == null) {
            missingCreditsCount++
            continue
        }
        totalAssigned = totalAssigned.add(BigDecimal.valueOf(credits))
        if (credits <= CREDITS_EPSILON) {
            zeroCreditCount++
            continue
        }
        val gp = item.effectiveGradePoint
        if (gp == null) {
            missingGradePointCount++
            continue
        }
        if (!item.exceedsScale) {
            val crBd = BigDecimal.valueOf(credits)
            val gpBd = BigDecimal.valueOf(gp)
            gpaDenom = gpaDenom.add(crBd)
            weightedSum = weightedSum.add(crBd.multiply(gpBd))
            includedCount++
        }
    }

    val estimatedSgpa = if (outOfScaleCount == 0 && gpaDenom > BigDecimal.ZERO) {
        weightedSum.divide(gpaDenom, MathContext.DECIMAL128).toDouble()
    } else {
        null
    }

    val publishedCredits = publishedSemester?.earnedCredits
        ?: publishedSemester?.registeredCredits
        ?: if (resolved.isNotEmpty() && publishedCreditsCourseCount == resolved.size) {
            publishedCreditsOnlySum.toDouble()
        } else {
            null
        }

    return SgpaEvaluation(
        publishedSgpa = publishedSemester?.sgpa,
        publishedCgpa = publishedSemester?.cgpa,
        publishedCredits = publishedCredits,
        publishedScaleMax = publishedSemester?.scaleMax,
        estimatedSgpa = estimatedSgpa,
        totalAssignedCredits = totalAssigned.toDouble(),
        gpaCreditDenominator = gpaDenom.toDouble(),
        weightedGradePointSum = weightedSum.toDouble(),
        includedCourseCount = includedCount,
        zeroCreditCourseCount = zeroCreditCount,
        missingCreditsCourseCount = missingCreditsCount,
        missingGradePointCourseCount = missingGradePointCount,
        outOfScaleCount = outOfScaleCount,
        totalCourseCount = resolved.size,
        hasStudentEnteredInputs = hasStudentInputs,
        hasPublishedCourseValuesOnly = hasPublishedCourseValues && !hasStudentInputs,
        usesScaleMax = safeScale,
    )
}

/**
 * Evaluates estimated CGPA strictly within [accountState] by combining:
 * 1) the active semester's live [activeSgpa] (when it has GPA credits or published SGPA+credits),
 * 2) other semesters belonging to the SAME account in [AccountCreditsState.semesterSummaries], and
 * 3) student-entered [AccountCreditsState.priorSemesters] for that account.
 */
fun evaluateCgpa(
    activeProfileId: String,
    activeSemesterNumber: Int?,
    activeSgpa: SgpaEvaluation,
    accountState: AccountCreditsState,
): CgpaEvaluation {
    val safeScale = sanitizeScaleMax(accountState.scaleMax)
    val publishedSemester = accountState.publishedSemesters[activeProfileId]
    val terms = mutableListOf<CgpaTermContribution>()

    // 1. Current semester contribution:
    // - If any input exceeds the active scale, keep the term flagged so CGPA stays blocked cleanly.
    // - When no student scenario overrides exist and published SGPA + credits exist, preserve the published figures.
    // - Otherwise use live evaluated course SGPA when GPA credits > 0, or published SGPA + credits.
    val activeSemNum = activeSemesterNumber ?: extractSemesterFromProfileId(activeProfileId)
    val activeLabel = activeSemNum?.let { "Semester $it (current)" } ?: "Current semester"
    if (activeSgpa.outOfScaleCount > 0) {
        terms += CgpaTermContribution(
            id = activeProfileId,
            label = activeLabel,
            semesterNumber = activeSemNum,
            credits = activeSgpa.totalAssignedCredits.takeIf { it > CREDITS_EPSILON },
            sgpa = null,
            weightedPoints = null,
            isCurrentSemester = true,
            isPublished = false,
            isStudentEntered = activeSgpa.hasStudentEnteredInputs,
            exceedsScale = true,
        )
    } else if (!activeSgpa.hasStudentEnteredInputs &&
        activeSgpa.publishedSgpa != null &&
        activeSgpa.publishedCredits != null &&
        activeSgpa.publishedCredits > CREDITS_EPSILON
    ) {
        val weighted = BigDecimal.valueOf(activeSgpa.publishedCredits)
            .multiply(BigDecimal.valueOf(activeSgpa.publishedSgpa))
            .toDouble()
        terms += CgpaTermContribution(
            id = activeProfileId,
            label = activeLabel,
            semesterNumber = activeSemNum,
            credits = activeSgpa.publishedCredits,
            sgpa = activeSgpa.publishedSgpa,
            weightedPoints = weighted,
            isCurrentSemester = true,
            isPublished = true,
            isStudentEntered = false,
            exceedsScale = activeSgpa.publishedSgpa > safeScale + CREDITS_EPSILON,
        )
    } else if (activeSgpa.gpaCreditDenominator > CREDITS_EPSILON && activeSgpa.estimatedSgpa != null) {
        terms += CgpaTermContribution(
            id = activeProfileId,
            label = activeLabel,
            semesterNumber = activeSemNum,
            credits = activeSgpa.gpaCreditDenominator,
            sgpa = activeSgpa.estimatedSgpa,
            weightedPoints = activeSgpa.weightedGradePointSum,
            isCurrentSemester = true,
            isPublished = false,
            isStudentEntered = activeSgpa.hasStudentEnteredInputs,
        )
    } else if (activeSgpa.publishedSgpa != null &&
        activeSgpa.publishedCredits != null &&
        activeSgpa.publishedCredits > CREDITS_EPSILON
    ) {
        val weighted = BigDecimal.valueOf(activeSgpa.publishedCredits)
            .multiply(BigDecimal.valueOf(activeSgpa.publishedSgpa))
            .toDouble()
        terms += CgpaTermContribution(
            id = activeProfileId,
            label = activeLabel,
            semesterNumber = activeSemNum,
            credits = activeSgpa.publishedCredits,
            sgpa = activeSgpa.publishedSgpa,
            weightedPoints = weighted,
            isCurrentSemester = true,
            isPublished = !activeSgpa.hasStudentEnteredInputs,
            isStudentEntered = activeSgpa.hasStudentEnteredInputs,
            exceedsScale = activeSgpa.publishedSgpa > safeScale + CREDITS_EPSILON,
        )
    }

    // 2. Other semesters belonging to this exact account.
    accountState.semesterSummaries.values
        .filter { it.profileId != activeProfileId }
        .sortedBy { it.semester }
        .forEach { summary ->
            if (summary.hasOutOfScaleInputs) {
                terms += CgpaTermContribution(
                    id = summary.profileId,
                    label = "Semester ${summary.semester}",
                    semesterNumber = summary.semester,
                    credits = summary.estimatedTotalCredits,
                    sgpa = null,
                    weightedPoints = null,
                    isCurrentSemester = false,
                    isPublished = false,
                    isStudentEntered = summary.hasStudentEnteredInputs,
                    exceedsScale = true,
                )
                return@forEach
            }
            val credits: Double?
            val sgpa: Double?
            val weightedPoints: Double?
            val isPublished: Boolean
            val isStudent: Boolean
            if (!summary.hasStudentEnteredInputs &&
                summary.publishedSgpa != null &&
                summary.publishedCredits != null &&
                summary.publishedCredits > CREDITS_EPSILON
            ) {
                credits = summary.publishedCredits
                sgpa = summary.publishedSgpa
                weightedPoints = BigDecimal.valueOf(credits)
                    .multiply(BigDecimal.valueOf(sgpa))
                    .toDouble()
                isPublished = true
                isStudent = false
            } else if (summary.estimatedSgpa != null &&
                summary.estimatedGpaCredits != null &&
                summary.estimatedGpaCredits > CREDITS_EPSILON
            ) {
                credits = summary.estimatedGpaCredits
                sgpa = summary.estimatedSgpa
                weightedPoints = summary.estimatedWeightedPoints ?: BigDecimal.valueOf(credits)
                    .multiply(BigDecimal.valueOf(sgpa))
                    .toDouble()
                isPublished = false
                isStudent = summary.hasStudentEnteredInputs
            } else if (summary.publishedSgpa != null &&
                summary.publishedCredits != null &&
                summary.publishedCredits > CREDITS_EPSILON
            ) {
                credits = summary.publishedCredits
                sgpa = summary.publishedSgpa
                weightedPoints = BigDecimal.valueOf(credits)
                    .multiply(BigDecimal.valueOf(sgpa))
                    .toDouble()
                isPublished = !summary.hasStudentEnteredInputs
                isStudent = summary.hasStudentEnteredInputs
            } else {
                credits = null
                sgpa = null
                weightedPoints = null
                isPublished = false
                isStudent = false
            }
            if (credits != null && sgpa != null && weightedPoints != null) {
                terms += CgpaTermContribution(
                    id = summary.profileId,
                    label = "Semester ${summary.semester}",
                    semesterNumber = summary.semester,
                    credits = credits,
                    sgpa = sgpa,
                    weightedPoints = weightedPoints,
                    isCurrentSemester = false,
                    isPublished = isPublished,
                    isStudentEntered = isStudent,
                    exceedsScale = sgpa > safeScale + CREDITS_EPSILON,
                )
            }
        }

    // 3. Student-entered prior/additional terms for this account.
    accountState.priorSemesters
        .sortedWith(compareBy<PriorSemesterScenarioEntry> { it.semesterNumber ?: Int.MAX_VALUE }.thenBy { it.label.lowercase(Locale.ROOT) })
        .forEach { prior ->
            if (prior.credits.isFinite() && prior.credits > CREDITS_EPSILON && prior.sgpa.isFinite() && prior.sgpa >= 0.0) {
                val weighted = BigDecimal.valueOf(prior.credits)
                    .multiply(BigDecimal.valueOf(prior.sgpa))
                    .toDouble()
                terms += CgpaTermContribution(
                    id = "prior:${prior.id}",
                    label = prior.label,
                    semesterNumber = prior.semesterNumber,
                    credits = prior.credits,
                    sgpa = prior.sgpa,
                    weightedPoints = weighted,
                    isCurrentSemester = false,
                    isPublished = false,
                    isStudentEntered = true,
                    editablePriorId = prior.id,
                    exceedsScale = prior.sgpa > safeScale + CREDITS_EPSILON,
                )
            }
        }

    var totalCredits = BigDecimal.ZERO
    var totalWeighted = BigDecimal.ZERO
    var outOfScaleTerms = 0
    var hasStudent = activeSgpa.hasStudentEnteredInputs || accountState.priorSemesters.isNotEmpty()
    for (term in terms) {
        if (term.isStudentEntered) hasStudent = true
        val termCredits = term.credits
        val termWeighted = term.weightedPoints
        if (term.exceedsScale || termCredits == null || termWeighted == null) {
            outOfScaleTerms++
        } else {
            totalCredits = totalCredits.add(BigDecimal.valueOf(termCredits))
            totalWeighted = totalWeighted.add(BigDecimal.valueOf(termWeighted))
        }
    }

    val blockedByScale = activeSgpa.outOfScaleCount > 0 || outOfScaleTerms > 0
    val estimatedCgpa = if (!blockedByScale && totalCredits > BigDecimal.ZERO) {
        totalWeighted.divide(totalCredits, MathContext.DECIMAL128).toDouble()
    } else {
        null
    }

    return CgpaEvaluation(
        publishedCgpa = publishedSemester?.cgpa,
        estimatedCgpa = estimatedCgpa,
        totalCreditsIncluded = totalCredits.toDouble(),
        totalWeightedPoints = totalWeighted.toDouble(),
        termContributions = terms,
        outOfScaleTermCount = outOfScaleTerms,
        hasStudentEnteredInputs = hasStudent,
        usesScaleMax = safeScale,
    )
}

fun formatGpaValue(value: Double?): String {
    if (value == null || !value.isFinite()) return "—"
    return String.format(Locale.US, "%.2f", value)
}

fun formatCreditValue(value: Double): String {
    if (!value.isFinite()) return "—"
    val rounded = BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros()
    val normalized = if (rounded.compareTo(BigDecimal.ZERO) == 0) BigDecimal.ZERO else rounded
    return NumberFormat.getNumberInstance(Locale.US).apply {
        maximumFractionDigits = 2
        minimumFractionDigits = 0
        isGroupingUsed = false
    }.format(normalized)
}
