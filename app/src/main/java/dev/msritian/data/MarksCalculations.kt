package dev.msritian.data

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal const val MARKS_EPSILON = 1e-6

enum class MarksComponentRole {
    TEST_1,
    TEST_2,
    TEST_3,
    TEST_4_OR_MORE,
    ASSIGNMENT_1,
    ASSIGNMENT_2,
    ASSIGNMENT_3_OR_MORE,
    QUIZ_1,
    QUIZ_2,
    QUIZ_3_OR_MORE,
    OTHER,
}

enum class MarksScenario(val label: String) {
    AVG_2_TESTS("Avg 2 tests"),
    AVG_3_TESTS("Avg 3 tests"),
    BEST_2_OF_3("Best 2 of 3"),
    DIRECT_SUM("Sum"),
}

enum class MarksTargetStatus {
    ACHIEVED,
    ACHIEVABLE,
    IMPOSSIBLE,
    UNAVAILABLE,
    INVALID_TARGET,
    INVALID_ESTIMATE,
}

data class ApplicableMarksComponent(
    val assessment: Assessment,
    val role: MarksComponentRole,
)

data class MarksCalculatorSlot(
    val id: String,
    val label: String,
    val isTest: Boolean,
    val isLocked: Boolean,
    val publishedMarks: Double?,
    val rawMaximum: Double?,
    val effectiveMax: Double?,
    val maxInferred: Boolean,
    val isSimulatedSlot: Boolean,
    val average: Double?,
)

data class MarksTargetEvaluation(
    val status: MarksTargetStatus,
    val target: Double?,
    val scenarioMax: Double,
    val minPossible: Double,
    val maxPossible: Double,
    val lockedPublishedCount: Int,
    val userEstimateCount: Int,
    val openSlotCount: Int,
    val unknownMaxSlotCount: Int,
    val singleOpenSlotId: String?,
    val singleOpenSlotRequired: Double?,
) {
    /** Additional points on the course scale, after averaging or dropping a test. */
    val combinedRequired: Double?
        get() = if (status == MarksTargetStatus.ACHIEVABLE && openSlotCount > 1) {
            requireNotNull(target) - minPossible
        } else null

    val shortfall: Double?
        get() = if (status == MarksTargetStatus.IMPOSSIBLE && target != null) {
            (target - maxPossible).coerceAtLeast(0.0)
        } else {
            null
        }
}

private val TEST_SLOT_REGEX = Regex(
    "^(?:cie|ci|test|t|ia|mse|internal(?:\\s+assessment)?)\\s*(?:[-_#:/ ]*\\s*0*([1-9]\\d*)|[\\s\\-_:#]+(iv|iii|ii|i))(?=$|[^0-9a-zA-Z])",
    RegexOption.IGNORE_CASE,
)

private val ASSIGNMENT_SLOT_REGEX = Regex(
    "^(?:assignments?|assign|asgn|assgn|ass?mt|assn|a\\s*/\\s*q|aq|q\\s*/\\s*a|qa|a)\\s*(?:[-_#:/ ]*\\s*0*([1-9]\\d*)|[\\s\\-_:#]+(iv|iii|ii|i))(?=$|[^0-9a-zA-Z])",
    RegexOption.IGNORE_CASE,
)

private val EXTRA_ASSIGNMENT_REGEX = Regex(
    "^(?:(?:extra|additional|bonus)\\s+(?:assignments?|assign|asgn|assgn|ass?mt|assn|a\\s*/\\s*q|aq|q\\s*/\\s*a|qa)|(?:assignments?|assign|asgn|assgn|ass?mt|assn|a\\s*/\\s*q|aq|q\\s*/\\s*a|qa)\\s*(?:\\(\\s*(?:extra|additional|bonus)\\s*\\)|[-_:/ ]+(?:extra|additional|bonus)))(?:\\s*[-_#:/ ]*\\s*0*[1-9]\\d*)?(?=$|[^0-9a-zA-Z])",
    RegexOption.IGNORE_CASE,
)

private val QUIZ_SLOT_REGEX = Regex(
    "^(?:quiz(?:zes)?|q)\\s*(?:[-_#:/ ]*\\s*0*([1-9]\\d*)|[\\s\\-_:#]+(iv|iii|ii|i))(?=$|[^0-9a-zA-Z])",
    RegexOption.IGNORE_CASE,
)

private val EXTRA_QUIZ_REGEX = Regex(
    "^(?:(?:extra|additional|bonus)\\s+quiz(?:zes)?|quiz(?:zes)?\\s*(?:\\(\\s*(?:extra|additional|bonus)\\s*\\)|[-_:/ ]+(?:extra|additional|bonus)))(?:\\s*[-_#:/ ]*\\s*0*[1-9]\\d*)?(?=$|[^0-9a-zA-Z])",
    RegexOption.IGNORE_CASE,
)

private fun parseSlotNumber(match: MatchResult?): Int? {
    if (match == null) return null
    val numeric = match.groupValues[1]
    if (numeric.isNotEmpty()) {
        return numeric.toIntOrNull()?.takeIf { it in 1..20 }
    }
    return when (match.groupValues[2].lowercase(Locale.ROOT)) {
        "i" -> 1
        "ii" -> 2
        "iii" -> 3
        "iv" -> 4
        else -> null
    }
}

private fun classifyRawText(raw: String): MarksComponentRole? {
    val normalized = raw.trim().replace(Regex("\\s+"), " ")
    if (normalized.isEmpty()) return null
    if (EXTRA_ASSIGNMENT_REGEX.containsMatchIn(normalized)) {
        return MarksComponentRole.ASSIGNMENT_3_OR_MORE
    }
    if (EXTRA_QUIZ_REGEX.containsMatchIn(normalized)) {
        return MarksComponentRole.QUIZ_3_OR_MORE
    }
    parseSlotNumber(TEST_SLOT_REGEX.find(normalized))?.let { slot ->
        return when (slot) {
            1 -> MarksComponentRole.TEST_1
            2 -> MarksComponentRole.TEST_2
            3 -> MarksComponentRole.TEST_3
            else -> MarksComponentRole.TEST_4_OR_MORE
        }
    }
    parseSlotNumber(ASSIGNMENT_SLOT_REGEX.find(normalized))?.let { slot ->
        return when (slot) {
            1 -> MarksComponentRole.ASSIGNMENT_1
            2 -> MarksComponentRole.ASSIGNMENT_2
            else -> MarksComponentRole.ASSIGNMENT_3_OR_MORE
        }
    }
    parseSlotNumber(QUIZ_SLOT_REGEX.find(normalized))?.let { slot ->
        return when (slot) {
            1 -> MarksComponentRole.QUIZ_1
            2 -> MarksComponentRole.QUIZ_2
            else -> MarksComponentRole.QUIZ_3_OR_MORE
        }
    }
    return null
}

/**
 * Classifies an [Assessment] into a test slot, assignment/quiz slot, or other component
 * using its display label first and falling back to its stable key.
 */
fun classifyMarksComponent(assessment: Assessment): MarksComponentRole =
    classifyRawText(assessment.label)
        ?: classifyRawText(assessment.key)
        ?: MarksComponentRole.OTHER

internal fun hasCie3EvidenceForItem(assessment: Assessment): Boolean {
    if (classifyMarksComponent(assessment) != MarksComponentRole.TEST_3) return false
    return assessment.publication == Publication.PUBLISHED ||
        (assessment.publication == Publication.PENDING &&
            (assessment.maximum != null || assessment.average != null))
}

// Keep published zeros visible, but never infer applicability from a zero alone.
fun hasCie3Evidence(assessments: List<Assessment>): Boolean = assessments.any {
    hasCie3EvidenceForItem(it) &&
        ((it.marks ?: 0.0) > 0 || (it.maximum ?: 0.0) > 0 || it.average != null)
}

fun hasTestComponents(assessments: List<Assessment>): Boolean = assessments.any { assessment ->
    assessment.publication != Publication.INAPPLICABLE &&
        classifyMarksComponent(assessment) in setOf(
            MarksComponentRole.TEST_1,
            MarksComponentRole.TEST_2,
            MarksComponentRole.TEST_3,
        )
}

private fun isRoleExplicitlyInapplicable(
    assessments: List<Assessment>,
    role: MarksComponentRole,
): Boolean {
    var sawRole = false
    for (assessment in assessments) {
        if (classifyMarksComponent(assessment) == role) {
            if (assessment.publication != Publication.INAPPLICABLE) return false
            sawRole = true
        }
    }
    return sawRole
}

// Ignore only empty follow-up columns. A real maximum, average or published zero is evidence.
private fun List<Assessment>.withoutEmptyFollowups(): List<Assessment> = filterNot {
        it.publication == Publication.INAPPLICABLE ||
            (it.publication in setOf(Publication.PENDING, Publication.UNAVAILABLE) &&
                it.maximum == null && it.average == null && it.marks == null &&
                classifyMarksComponent(it) in setOf(
                    MarksComponentRole.TEST_2, MarksComponentRole.TEST_3, MarksComponentRole.TEST_4_OR_MORE,
                    MarksComponentRole.ASSIGNMENT_2, MarksComponentRole.ASSIGNMENT_3_OR_MORE,
                    MarksComponentRole.QUIZ_2, MarksComponentRole.QUIZ_3_OR_MORE,
                ))
    }

internal fun singleTestLab(assessments: List<Assessment>): List<Assessment>? {
    val components = assessments.withoutEmptyFollowups()
    if (components.size != 2) return null
    val test = components.singleOrNull { classifyMarksComponent(it) == MarksComponentRole.TEST_1 }
    val coursework = components.singleOrNull {
        classifyMarksComponent(it) in setOf(MarksComponentRole.ASSIGNMENT_1, MarksComponentRole.QUIZ_1) ||
            it.label.trim().equals("A/Q", ignoreCase = true)
    }
    return components.takeIf { test?.maximum == 30.0 && coursework?.maximum == 20.0 }
}

private fun Assessment.isFirstAssignment(): Boolean =
    classifyMarksComponent(this) == MarksComponentRole.ASSIGNMENT_1 || label.trim().equals("A/Q", ignoreCase = true)

private fun singleTestDirectSlots(assessments: List<Assessment>, courseMax: Double?): List<MarksCalculatorSlot>? {
    if (courseMax != null && courseMax != 50.0) return null
    if (assessments.any {
            it.publication == Publication.INAPPLICABLE &&
                (classifyMarksComponent(it) == MarksComponentRole.TEST_1 || it.isFirstAssignment())
        }) return null

    val components = assessments.withoutEmptyFollowups()
    val tests = components.filter { classifyMarksComponent(it) == MarksComponentRole.TEST_1 }
    val assignments = components.filter { it.isFirstAssignment() }
    if (tests.size > 1 || assignments.size > 1 || tests.size + assignments.size != components.size) return null
    val test = tests.singleOrNull()
    val assignment = assignments.singleOrNull()
    if (test?.maximum != 20.0 && assignment?.maximum != 30.0) return null

    fun compatible(component: Assessment?, maximum: Double): Boolean =
        (component?.maximum == null || component.maximum == maximum) &&
            (component?.publication != Publication.PUBLISHED || component.marks == null || component.marks in 0.0..maximum)

    if (!compatible(test, 20.0) || !compatible(assignment, 30.0)) return null

    fun slot(component: Assessment?, id: String, label: String, maximum: Double, isTest: Boolean): MarksCalculatorSlot {
        val published = component?.takeIf { it.publication == Publication.PUBLISHED }?.marks
        return MarksCalculatorSlot(
            id = component?.key ?: id,
            label = component?.label ?: label,
            isTest = isTest,
            isLocked = published != null,
            publishedMarks = published,
            rawMaximum = component?.maximum,
            effectiveMax = maximum,
            maxInferred = component?.maximum == null,
            isSimulatedSlot = component == null,
            average = component?.average,
        )
    }
    return listOf(
        slot(test, "__sim_test_1", "Test 1", 20.0, isTest = true),
        slot(assignment, "__sim_assignment_1", "A/Q 1", 30.0, isTest = false),
    )
}

fun availableMarksScenarios(assessments: List<Assessment>, courseMax: Double? = null): List<MarksScenario> {
    if (singleTestDirectSlots(assessments, courseMax) != null || singleTestLab(assessments) != null || !hasTestComponents(assessments)) {
        return listOf(MarksScenario.DIRECT_SUM)
    }
    val test2Inapplicable = isRoleExplicitlyInapplicable(assessments, MarksComponentRole.TEST_2)
    val test3Inapplicable = isRoleExplicitlyInapplicable(assessments, MarksComponentRole.TEST_3)
    if (test2Inapplicable) return listOf(MarksScenario.DIRECT_SUM)
    return if (test3Inapplicable) {
        listOf(MarksScenario.AVG_2_TESTS)
    } else {
        marksMethodChoices
    }
}

val marksMethodChoices = listOf(
    MarksScenario.AVG_2_TESTS,
    MarksScenario.AVG_3_TESTS,
    MarksScenario.BEST_2_OF_3,
)

fun defaultMarksScenario(
    assessments: List<Assessment>,
    preferred: MarksScenario? = null,
    courseMax: Double? = null,
): MarksScenario {
    val available = availableMarksScenarios(assessments, courseMax)
    if (preferred != null && preferred in available) return preferred
    return when {
        MarksScenario.AVG_3_TESTS in available && hasCie3Evidence(assessments) -> MarksScenario.AVG_3_TESTS
        MarksScenario.AVG_2_TESTS in available -> MarksScenario.AVG_2_TESTS
        else -> MarksScenario.DIRECT_SUM
    }
}

fun MarksScenario.usesThreeTests(): Boolean =
    this == MarksScenario.AVG_3_TESTS || this == MarksScenario.BEST_2_OF_3

private fun MarksComponentRole.sortOrder(): Int = when (this) {
    MarksComponentRole.TEST_1 -> 0
    MarksComponentRole.TEST_2 -> 1
    MarksComponentRole.TEST_3 -> 2
    MarksComponentRole.TEST_4_OR_MORE -> 3
    MarksComponentRole.ASSIGNMENT_1 -> 4
    MarksComponentRole.ASSIGNMENT_2 -> 5
    MarksComponentRole.ASSIGNMENT_3_OR_MORE -> 6
    MarksComponentRole.QUIZ_1 -> 7
    MarksComponentRole.QUIZ_2 -> 8
    MarksComponentRole.QUIZ_3_OR_MORE -> 9
    MarksComponentRole.OTHER -> 10
}

/**
 * Filters stored assessments to applicable components for detail display:
 * - Always hides CIE4+ and assignment/quiz slots beyond two.
 * - Always hides [Publication.INAPPLICABLE].
 * - Shows CIE3 only when supported by actual scores/applicability or explicit 3-test selection.
 */
fun applicableMarksComponents(
    assessments: List<Assessment>,
    includeCie3: Boolean,
): List<ApplicableMarksComponent> = (singleTestLab(assessments) ?: assessments)
    .asSequence()
    .mapNotNull { assessment ->
        val role = classifyMarksComponent(assessment)
        when (role) {
            MarksComponentRole.TEST_4_OR_MORE,
            MarksComponentRole.ASSIGNMENT_3_OR_MORE,
            MarksComponentRole.QUIZ_3_OR_MORE,
            -> null
            MarksComponentRole.TEST_3 -> {
                val visible = hasCie3EvidenceForItem(assessment) ||
                    (includeCie3 && assessment.publication != Publication.INAPPLICABLE)
                if (visible) ApplicableMarksComponent(assessment, role) else null
            }
            else -> if (assessment.publication == Publication.INAPPLICABLE) {
                null
            } else {
                ApplicableMarksComponent(assessment, role)
            }
        }
    }
    .sortedWith(
        compareBy<ApplicableMarksComponent> { it.role.sortOrder() }
            .thenBy { it.assessment.label.lowercase(Locale.ROOT) }
            .thenBy { it.assessment.key },
    )
    .toList()

/**
 * Builds calculator slots for [snapshot] under [scenario].
 * Imported marks stay intact. Only explicitly selected zeroes can be opened for estimation. Missing maxima on
 * test or assignment slots may infer a sibling maximum strictly for transient estimation.
 */
fun buildMarksCalculatorSlots(
    snapshot: CourseSnapshot,
    scenario: MarksScenario,
    pendingZeroIds: Collection<String> = emptySet(),
): List<MarksCalculatorSlot> {
    if (scenario == MarksScenario.DIRECT_SUM) {
        singleTestDirectSlots(snapshot.assessments, snapshot.course.maxCie)?.let { slots ->
            return slots.map { it.withPendingZero(pendingZeroIds) }
        }
    }
    val classified = (singleTestLab(snapshot.assessments) ?: snapshot.assessments).map { it to classifyMarksComponent(it) }
    val testSlotsByRole = HashMap<MarksComponentRole, Assessment>()
    val otherItems = mutableListOf<Pair<Assessment, MarksComponentRole>>()

    for ((assessment, role) in classified) {
        if (assessment.publication == Publication.INAPPLICABLE) continue
        when (role) {
            MarksComponentRole.TEST_4_OR_MORE,
            MarksComponentRole.ASSIGNMENT_3_OR_MORE,
            MarksComponentRole.QUIZ_3_OR_MORE,
            -> Unit
            MarksComponentRole.TEST_1,
            MarksComponentRole.TEST_2,
            MarksComponentRole.TEST_3,
            -> testSlotsByRole.putIfAbsent(role, assessment)
            MarksComponentRole.ASSIGNMENT_1,
            MarksComponentRole.ASSIGNMENT_2,
            MarksComponentRole.QUIZ_1,
            MarksComponentRole.QUIZ_2,
            MarksComponentRole.OTHER,
            -> otherItems += assessment to role
        }
    }

    val inferredTestMax = listOfNotNull(
        testSlotsByRole[MarksComponentRole.TEST_1],
        testSlotsByRole[MarksComponentRole.TEST_2],
        testSlotsByRole[MarksComponentRole.TEST_3],
    ).firstNotNullOfOrNull { it.maximum?.takeIf { m -> m.isFinite() && m > 0.0 } }

    val inferredAssignmentMax = otherItems
        .filter { (_, role) ->
            role == MarksComponentRole.ASSIGNMENT_1 || role == MarksComponentRole.ASSIGNMENT_2
        }
        .firstNotNullOfOrNull { (assessment, _) ->
            assessment.maximum?.takeIf { m -> m.isFinite() && m > 0.0 }
        }

    val inferredQuizMax = otherItems
        .filter { (_, role) ->
            role == MarksComponentRole.QUIZ_1 || role == MarksComponentRole.QUIZ_2
        }
        .firstNotNullOfOrNull { (assessment, _) ->
            assessment.maximum?.takeIf { m -> m.isFinite() && m > 0.0 }
        }

    val test2Inapplicable = isRoleExplicitlyInapplicable(snapshot.assessments, MarksComponentRole.TEST_2)
    val test3Inapplicable = isRoleExplicitlyInapplicable(snapshot.assessments, MarksComponentRole.TEST_3)

    fun slotForTest(role: MarksComponentRole, fallbackId: String, fallbackLabel: String): MarksCalculatorSlot {
        val assessment = testSlotsByRole[role]
        if (assessment == null) {
            return MarksCalculatorSlot(
                id = fallbackId,
                label = fallbackLabel,
                isTest = true,
                isLocked = false,
                publishedMarks = null,
                rawMaximum = null,
                effectiveMax = inferredTestMax,
                maxInferred = inferredTestMax != null,
                isSimulatedSlot = true,
                average = null,
            )
        }
        val locked = assessment.publication == Publication.PUBLISHED && assessment.marks != null
        val rawMax = assessment.maximum?.takeIf { it.isFinite() && it > 0.0 }
        val safeInferred = inferredTestMax?.takeIf { !locked || it >= (assessment.marks ?: 0.0) - MARKS_EPSILON }
        val effectiveMax = rawMax ?: safeInferred
        return MarksCalculatorSlot(
            id = assessment.key,
            label = assessment.label,
            isTest = true,
            isLocked = locked,
            publishedMarks = if (locked) assessment.marks else null,
            rawMaximum = rawMax,
            effectiveMax = effectiveMax,
            maxInferred = rawMax == null && effectiveMax != null,
            isSimulatedSlot = false,
            average = assessment.average,
        )
    }

    val testCalculatorSlots = when (scenario) {
        MarksScenario.AVG_2_TESTS -> if (hasTestComponents(snapshot.assessments)) {
            buildList {
                add(slotForTest(MarksComponentRole.TEST_1, "__sim_test_1", "Test 1"))
                if (!test2Inapplicable) {
                    add(slotForTest(MarksComponentRole.TEST_2, "__sim_test_2", "Test 2"))
                }
            }
        } else {
            emptyList()
        }
        MarksScenario.AVG_3_TESTS,
        MarksScenario.BEST_2_OF_3,
        -> if (hasTestComponents(snapshot.assessments)) {
            buildList {
                add(slotForTest(MarksComponentRole.TEST_1, "__sim_test_1", "Test 1"))
                if (!test2Inapplicable) {
                    add(slotForTest(MarksComponentRole.TEST_2, "__sim_test_2", "Test 2"))
                }
                if (!test3Inapplicable) {
                    add(slotForTest(MarksComponentRole.TEST_3, "__sim_test_3", "Test 3"))
                }
            }
        } else {
            emptyList()
        }
        MarksScenario.DIRECT_SUM -> buildList {
            if (testSlotsByRole.containsKey(MarksComponentRole.TEST_1)) {
                add(slotForTest(MarksComponentRole.TEST_1, "__sim_test_1", "Test 1"))
            }
            if (testSlotsByRole.containsKey(MarksComponentRole.TEST_2)) {
                add(slotForTest(MarksComponentRole.TEST_2, "__sim_test_2", "Test 2"))
            }
            val cie3 = testSlotsByRole[MarksComponentRole.TEST_3]
            if (cie3 != null && hasCie3EvidenceForItem(cie3)) {
                add(slotForTest(MarksComponentRole.TEST_3, "__sim_test_3", "Test 3"))
            }
        }
    }

    val otherCalculatorSlots = otherItems
        .sortedWith(
            compareBy<Pair<Assessment, MarksComponentRole>> { it.second.sortOrder() }
                .thenBy { it.first.label.lowercase(Locale.ROOT) }
                .thenBy { it.first.key },
        )
        .map { (assessment, role) ->
            val locked = assessment.publication == Publication.PUBLISHED && assessment.marks != null
            val rawMax = assessment.maximum?.takeIf { it.isFinite() && it > 0.0 }
            val candidateInferred = when (role) {
                MarksComponentRole.ASSIGNMENT_1,
                MarksComponentRole.ASSIGNMENT_2,
                -> inferredAssignmentMax
                MarksComponentRole.QUIZ_1,
                MarksComponentRole.QUIZ_2,
                -> inferredQuizMax
                else -> null
            }
            val safeInferred = candidateInferred?.takeIf { !locked || it >= (assessment.marks ?: 0.0) - MARKS_EPSILON }
            val effectiveMax = rawMax ?: safeInferred
            MarksCalculatorSlot(
                id = assessment.key,
                label = assessment.label,
                isTest = false,
                isLocked = locked,
                publishedMarks = if (locked) assessment.marks else null,
                rawMaximum = rawMax,
                effectiveMax = effectiveMax,
                maxInferred = rawMax == null && effectiveMax != null,
                isSimulatedSlot = false,
                average = assessment.average,
            )
        }

    return (testCalculatorSlots + otherCalculatorSlots).map { it.withPendingZero(pendingZeroIds) }
}

private fun MarksCalculatorSlot.withPendingZero(pendingZeroIds: Collection<String>): MarksCalculatorSlot =
    if (publishedMarks == 0.0 && id in pendingZeroIds) copy(isLocked = false) else this

private fun combineScenarioScores(
    testScores: List<Double>,
    otherScores: List<Double>,
    scenario: MarksScenario,
): Double {
    val otherSum = otherScores.sum()
    val testTotal = when (scenario) {
        MarksScenario.AVG_2_TESTS -> if (testScores.isNotEmpty()) testScores.sum() / 2.0 else 0.0
        MarksScenario.AVG_3_TESTS -> if (testScores.isNotEmpty()) testScores.sum() / 3.0 else 0.0
        MarksScenario.BEST_2_OF_3 -> when (testScores.size) {
            0 -> 0.0
            1 -> testScores[0] / 2.0
            2 -> (testScores[0] + testScores[1]) / 2.0
            else -> (testScores.sum() - testScores.min()) / 2.0
        }
        MarksScenario.DIRECT_SUM -> testScores.sum()
    }
    return testTotal + otherSum
}

fun scenarioMaxScore(
    slots: List<MarksCalculatorSlot>,
    scenario: MarksScenario,
): Double {
    val numericSlots = slots.filter { (it.effectiveMax ?: 0.0) > 0.0 }
    if (numericSlots.isEmpty()) return 0.0
    val testMaxes = numericSlots.filter { it.isTest }.map { requireNotNull(it.effectiveMax) }
    if (scenario != MarksScenario.DIRECT_SUM && testMaxes.isEmpty()) return 0.0
    val otherMaxes = numericSlots.filter { !it.isTest }.map { requireNotNull(it.effectiveMax) }
    return combineScenarioScores(testMaxes, otherMaxes, scenario)
}

fun defaultMarksTarget(scenarioMax: Double): Double {
    if (!scenarioMax.isFinite() || scenarioMax <= 0.0) return 0.0
    if (abs(scenarioMax - 50.0) < 0.01) return 40.0
    if (scenarioMax < 1.0) return scenarioMax * 0.8
    return (scenarioMax * 0.80).roundToInt().toDouble().coerceIn(0.0, scenarioMax)
}

fun marksTargetPresets(scenarioMax: Double): List<Double> {
    if (!scenarioMax.isFinite() || scenarioMax <= 0.0) return emptyList()
    if (abs(scenarioMax - 50.0) < 0.01) return listOf(30.0, 35.0, 40.0, 45.0, 50.0)
    if (abs(scenarioMax - 40.0) < 0.01) return listOf(24.0, 28.0, 32.0, 36.0, 40.0)
    if (scenarioMax < 5.0) return listOf(scenarioMax)
    return listOf(0.60, 0.75, 0.80, 0.90, 1.0)
        .map { (scenarioMax * it).roundToInt().toDouble().coerceIn(1.0, scenarioMax) }
        .distinct()
}

fun parseMarksNumber(raw: String): Double? {
    val trimmed = raw.trim().replace(',', '.')
    if (trimmed.isEmpty()) return null
    val parsed = trimmed.toDoubleOrNull() ?: return null
    return parsed.takeIf { it.isFinite() }
}

/**
 * Evaluates a target score under [scenario] with locked published scores preserved verbatim
 * and optional user-entered hypothetical estimates applied only to open calculator slots.
 */
fun evaluateMarksTarget(
    slots: List<MarksCalculatorSlot>,
    scenario: MarksScenario,
    target: Double?,
    userEstimates: Map<String, Double> = emptyMap(),
): MarksTargetEvaluation {
    val unknownMaxSlots = slots.filter { (it.effectiveMax ?: 0.0) <= 0.0 }
    val activeNumericSlots = slots.filter { (it.effectiveMax ?: 0.0) > 0.0 }
    val scenarioMax = scenarioMaxScore(activeNumericSlots, scenario)

    val lockedCount = activeNumericSlots.count { it.isLocked }
    val openInputSlots = activeNumericSlots.filter { !it.isLocked }

    var hasInvalidEstimate = false
    val validEstimates = HashMap<String, Double>()
    for (slot in openInputSlots) {
        val estimate = userEstimates[slot.id] ?: continue
        val max = slot.effectiveMax ?: continue
        if (!estimate.isFinite() || estimate < 0.0 || estimate > max + MARKS_EPSILON) {
            hasInvalidEstimate = true
        } else {
            validEstimates[slot.id] = estimate.coerceIn(0.0, max)
        }
    }

    val openUnallocated = openInputSlots.filter { !validEstimates.containsKey(it.id) }
    val estimateCount = validEstimates.size

    fun evaluateAt(fraction: Double): Double {
        val testScores = mutableListOf<Double>()
        val otherScores = mutableListOf<Double>()
        for (slot in activeNumericSlots) {
            val value = when {
                slot.isLocked -> slot.publishedMarks ?: 0.0
                validEstimates.containsKey(slot.id) -> validEstimates.getValue(slot.id)
                else -> (slot.effectiveMax ?: 0.0) * fraction
            }
            if (slot.isTest) {
                testScores += value
            } else {
                otherScores += value
            }
        }
        return combineScenarioScores(testScores, otherScores, scenario)
    }

    val minPossible = evaluateAt(0.0)
    val maxPossible = evaluateAt(1.0)

    if (activeNumericSlots.isEmpty() || scenarioMax <= 0.0) {
        return MarksTargetEvaluation(
            status = MarksTargetStatus.UNAVAILABLE,
            target = target,
            scenarioMax = 0.0,
            minPossible = 0.0,
            maxPossible = 0.0,
            lockedPublishedCount = lockedCount,
            userEstimateCount = estimateCount,
            openSlotCount = openUnallocated.size,
            unknownMaxSlotCount = unknownMaxSlots.size,
            singleOpenSlotId = null,
            singleOpenSlotRequired = null,
        )
    }

    if (hasInvalidEstimate) {
        return MarksTargetEvaluation(
            status = MarksTargetStatus.INVALID_ESTIMATE,
            target = target,
            scenarioMax = scenarioMax,
            minPossible = minPossible,
            maxPossible = maxPossible,
            lockedPublishedCount = lockedCount,
            userEstimateCount = estimateCount,
            openSlotCount = openUnallocated.size,
            unknownMaxSlotCount = unknownMaxSlots.size,
            singleOpenSlotId = null,
            singleOpenSlotRequired = null,
        )
    }

    if (target == null || !target.isFinite() || target < 0.0) {
        return MarksTargetEvaluation(
            status = MarksTargetStatus.INVALID_TARGET,
            target = target,
            scenarioMax = scenarioMax,
            minPossible = minPossible,
            maxPossible = maxPossible,
            lockedPublishedCount = lockedCount,
            userEstimateCount = estimateCount,
            openSlotCount = openUnallocated.size,
            unknownMaxSlotCount = unknownMaxSlots.size,
            singleOpenSlotId = null,
            singleOpenSlotRequired = null,
        )
    }

    if (target <= minPossible + MARKS_EPSILON) {
        return MarksTargetEvaluation(
            status = MarksTargetStatus.ACHIEVED,
            target = target,
            scenarioMax = scenarioMax,
            minPossible = minPossible,
            maxPossible = maxPossible,
            lockedPublishedCount = lockedCount,
            userEstimateCount = estimateCount,
            openSlotCount = openUnallocated.size,
            unknownMaxSlotCount = unknownMaxSlots.size,
            singleOpenSlotId = openUnallocated.singleOrNull()?.id,
            singleOpenSlotRequired = if (openUnallocated.size == 1) 0.0 else null,
        )
    }

    if (target > maxPossible + MARKS_EPSILON || openUnallocated.isEmpty()) {
        return MarksTargetEvaluation(
            status = MarksTargetStatus.IMPOSSIBLE,
            target = target,
            scenarioMax = scenarioMax,
            minPossible = minPossible,
            maxPossible = maxPossible,
            lockedPublishedCount = lockedCount,
            userEstimateCount = estimateCount,
            openSlotCount = openUnallocated.size,
            unknownMaxSlotCount = unknownMaxSlots.size,
            singleOpenSlotId = null,
            singleOpenSlotRequired = null,
        )
    }

    // Only one unknown has a unique minimum. For several, report the combined
    // contribution needed instead of assigning a uniform pace to unrelated components.
    val singleSlot = openUnallocated.singleOrNull()
    val singleRequired = singleSlot?.let { slot ->
        var lo = 0.0
        var hi = 1.0
        repeat(80) {
            val mid = (lo + hi) * 0.5
            if (evaluateAt(mid) >= target - 1e-9) hi = mid else lo = mid
        }
        hi * requireNotNull(slot.effectiveMax)
    }

    return MarksTargetEvaluation(
        status = MarksTargetStatus.ACHIEVABLE,
        target = target,
        scenarioMax = scenarioMax,
        minPossible = minPossible,
        maxPossible = maxPossible,
        lockedPublishedCount = lockedCount,
        userEstimateCount = estimateCount,
        openSlotCount = openUnallocated.size,
        unknownMaxSlotCount = unknownMaxSlots.size,
        singleOpenSlotId = singleSlot?.id,
        singleOpenSlotRequired = singleRequired,
    )
}
