package dev.msritian.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Phase4MarksCalculationsTest {
    private val profileId = "portal-0123456789abcdef0123456789abcdef-4"
    private val courseId = courseKey(profileId, "CS401")

    private fun assessment(
        key: String,
        label: String,
        category: String = "CIE",
        publication: Publication = Publication.PENDING,
        marks: Double? = null,
        maximum: Double? = null,
        average: Double? = null,
    ) = Assessment(
        courseId = courseId,
        key = key,
        label = label,
        category = category,
        publication = publication,
        marks = marks,
        maximum = maximum,
        average = average,
    )

    private fun snapshot(
        code: String = "CS401",
        type: CourseType = CourseType.THEORY,
        finalCie: Double? = null,
        maxCie: Double? = null,
        assessments: List<Assessment>,
    ): CourseSnapshot {
        val cid = courseKey(profileId, code)
        return CourseSnapshot(
            course = Course(
                id = cid,
                profileId = profileId,
                code = code,
                name = "Course $code",
                type = type,
                finalCie = finalCie,
                maxCie = maxCie,
            ),
            assessments = assessments.map { it.copy(courseId = cid) },
        )
    }

    @Test
    fun zeroAloneDoesNotSelectThreeTestsOrDisappear() {
        val two = listOf(assessment("t1", "T1"), assessment("t2", "T2"))
        val zero = assessment("t3", "T3", publication = Publication.PUBLISHED, marks = 0.0)
        assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(two + zero))
        assertEquals(zero, applicableMarksComponents(two + zero, false).last().assessment)
        for (third in listOf(zero.copy(marks = 9.0), zero.copy(maximum = 30.0),
            zero.copy(average = 12.0), assessment("t3", "T3", average = 14.0))) {
            assertEquals(MarksScenario.AVG_3_TESTS, defaultMarksScenario(two + third))
        }
    }

    @Test
    fun preferencesOnlyOverrideSupportedCourses() {
        val two = listOf(assessment("t1", "T1"), assessment("t2", "T2"))
        val three = two + assessment("t3", "T3", maximum = 30.0)
        val restricted = two + assessment("t3", "T3", publication = Publication.INAPPLICABLE)
        val lab = listOf(assessment("t1", "T1", maximum = 30.0), assessment("a1", "A1", maximum = 20.0))
        assertEquals(3, marksMethodChoices.size)
        assertFalse(MarksScenario.DIRECT_SUM in availableMarksScenarios(three))
        for (method in marksMethodChoices) {
            assertEquals(method, defaultMarksScenario(two, method))
            assertEquals(method, defaultMarksScenario(three, method))
            assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(restricted, method))
            assertEquals(MarksScenario.DIRECT_SUM, defaultMarksScenario(lab, method))
        }
    }

    @Test
    fun importedZeroCanBeOpenedAndRestoredWithoutChangingTheCourse() {
        val source = snapshot(finalCie = 31.0, maxCie = 40.0, assessments = listOf(
            assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 22.0, maximum = 30.0),
            assessment("t2", "T2", publication = Publication.PUBLISHED, marks = 24.0, maximum = 30.0),
            assessment("a1", "A1", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
            assessment("a2", "A2", publication = Publication.PUBLISHED, marks = 0.0, maximum = 10.0),
        ))
        val scenario = defaultMarksScenario(source.assessments)
        assertEquals(MarksScenario.AVG_2_TESTS, scenario)
        val original = buildMarksCalculatorSlots(source, scenario)
        val counted = evaluateMarksTarget(original, scenario, 40.0, mapOf("a2" to 10.0))
        assertEquals(31.0, counted.minPossible, 0.0)
        assertEquals(31.0, counted.maxPossible, 0.0)
        assertEquals(50.0, counted.scenarioMax, 0.0)
        val opened = buildMarksCalculatorSlots(source, scenario, setOf("a1", "a2"))
        assertEquals("a2", opened.single { !it.isLocked }.id)
        assertEquals(0.0, opened.single { !it.isLocked }.publishedMarks!!, 0.0)
        val result = evaluateMarksTarget(opened, scenario, 40.0)
        assertEquals(9.0, result.singleOpenSlotRequired!!, 1e-6)
        assertEquals(41.0, result.maxPossible, 0.0)
        assertEquals(MarksTargetStatus.IMPOSSIBLE, evaluateMarksTarget(opened, scenario, 42.0).status)
        assertEquals(40.0, evaluateMarksTarget(opened, scenario, 40.0, mapOf("a2" to 9.0)).minPossible, 0.0)
        assertEquals(original, buildMarksCalculatorSlots(source, scenario))
        assertEquals(0.0, source.assessments.last().marks!!, 0.0)
        assertEquals(31.0, source.course.finalCie!!, 0.0)
    }

    @Test
    fun twoZeroesAreIndependentAcrossThreeTestSchemes() {
        val source = snapshot(assessments = listOf(
            assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 24.0, maximum = 30.0),
            assessment("t2", "T2", publication = Publication.PUBLISHED, marks = 18.0, maximum = 30.0),
            assessment("t3", "T3", publication = Publication.PUBLISHED, marks = 0.0, maximum = 30.0),
            assessment("q1", "Quiz 1", publication = Publication.PUBLISHED, marks = 0.0, maximum = 10.0),
        ))
        for ((mode, ceiling, required) in listOf(
            Triple(MarksScenario.AVG_3_TESTS, 34.0, 24.0),
            Triple(MarksScenario.BEST_2_OF_3, 37.0, 20.0),
            Triple(MarksScenario.DIRECT_SUM, 82.0, 20.0),
        )) {
            val slots = buildMarksCalculatorSlots(source, mode, setOf("q1", "t3"))
            val target = if (mode == MarksScenario.DIRECT_SUM) 70.0 else 30.0
            val combined = evaluateMarksTarget(slots, mode, target)
            assertEquals(ceiling, combined.maxPossible, 1e-6)
            assertEquals(target - combined.minPossible, combined.combinedRequired!!, 1e-6)
            assertNull(combined.singleOpenSlotRequired)
            val assumed = evaluateMarksTarget(slots, mode, target, mapOf("q1" to 8.0))
            assertEquals(required, assumed.singleOpenSlotRequired!!, 1e-6)
            assertNull(assumed.combinedRequired)
            val restored = buildMarksCalculatorSlots(source, mode, setOf("t3"))
            assertEquals("t3", restored.single { !it.isLocked }.id)
        }
    }

    @Test
    fun labUsesOnlyItsThirtyAndTwentyPointComponents() {
        for ((label, missing) in listOf("A/Q" to Publication.PENDING, "A/Q 1" to Publication.UNAVAILABLE)) {
            val items = listOf(
                assessment("t1", "T 1", publication = Publication.PUBLISHED, marks = 0.0, maximum = 30.0),
                assessment("aq", label, maximum = 20.0),
                assessment("t2", "T 2", publication = missing),
                assessment("aq2", "A/Q 2", publication = missing),
            )
            val scenario = defaultMarksScenario(items)
            assertEquals(listOf(MarksScenario.DIRECT_SUM), availableMarksScenarios(items))
            val slots = buildMarksCalculatorSlots(snapshot(assessments = items), scenario)
            assertEquals(2, slots.size)
            assertTrue(slots.first().isLocked)
            assertEquals(50.0, scenarioMaxScore(slots, scenario), 0.0)
            assertEquals(2, applicableMarksComponents(items, false).size)
            assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(
                items.map { if (it.key == "t2") it.copy(maximum = 30.0) else it }
            ))
        }
    }

    @Test fun twentyPointTestAndThirtyPointCourseworkUseThePublishedScale() {
        val items = listOf(
            assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 16.0, maximum = 20.0),
            assessment("aq1", "A/Q1", publication = Publication.PUBLISHED, marks = 29.0, maximum = 30.0),
            assessment("t2", "T2", publication = Publication.UNAVAILABLE),
            assessment("aq2", "A/Q2"),
        )
        val source = snapshot(finalCie = 45.0, maxCie = 50.0, assessments = items)
        for (name in listOf("Example Lab", "Example Design")) {
            val named = source.copy(course = source.course.copy(name = name))
            val scenario = defaultMarksScenario(named.assessments, MarksScenario.AVG_3_TESTS, named.course.maxCie)
            assertEquals(MarksScenario.DIRECT_SUM, scenario)
            assertEquals(listOf(scenario), availableMarksScenarios(named.assessments, named.course.maxCie))
            val slots = buildMarksCalculatorSlots(named, scenario)
            assertEquals(listOf("t1", "aq1"), slots.map { it.id })
            assertEquals(listOf(30.0, 35.0, 40.0, 45.0, 50.0), marksTargetPresets(scenarioMaxScore(slots, scenario)))
            assertEquals(MarksTargetStatus.ACHIEVED, evaluateMarksTarget(slots, scenario, 45.0).status)
            assertEquals(MarksTargetStatus.IMPOSSIBLE, evaluateMarksTarget(slots, scenario, 50.0).status)
            assertEquals(45.0, named.course.finalCie!!, 0.0)
        }
    }

    @Test fun eitherKnownMaximumAllowsOnlyTheOtherComponentAsAHypothetical() {
        val test = assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 16.0, maximum = 20.0)
        val assignment = assessment("aq1", "A/Q1", publication = Publication.PUBLISHED, marks = 29.0, maximum = 30.0)
        for ((known, missingMax, required) in listOf(Triple(test, 30.0, 29.0), Triple(assignment, 20.0, 16.0))) {
            val source = snapshot(assessments = listOf(known))
            val scenario = defaultMarksScenario(source.assessments)
            val slots = buildMarksCalculatorSlots(source, scenario)
            assertEquals(MarksScenario.DIRECT_SUM, scenario)
            assertEquals(listOf(20.0, 30.0), slots.map { it.effectiveMax })
            val open = slots.single { !it.isLocked }
            assertTrue(open.isSimulatedSlot)
            assertEquals(missingMax, open.effectiveMax!!, 0.0)
            assertEquals(required, evaluateMarksTarget(slots, scenario, 45.0).singleOpenSlotRequired!!, 1e-6)
            assertEquals(MarksTargetStatus.INVALID_ESTIMATE,
                evaluateMarksTarget(slots, scenario, 45.0, mapOf(open.id to missingMax + 1)).status)
            assertEquals(listOf(known), source.assessments)
        }
    }

    @Test fun ambiguousMaximaAndConflictingComponentsLeaveTheTheoryDefaultInPlace() {
        val test = assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 16.0)
        val assignment = assessment("aq1", "A/Q1", publication = Publication.PUBLISHED, marks = 29.0)
        val items = listOf(test.copy(maximum = 20.0), assignment.copy(maximum = 30.0))
        val publishedSecondTest = assessment("t2", "T2", publication = Publication.PUBLISHED, marks = 0.0)
        for (ambiguous in listOf(listOf(test, assignment), listOf(items[0], assignment.copy(maximum = 40.0)),
            items + publishedSecondTest, items + test.copy(key = "makeup"),
        )) {
            assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(ambiguous))
        }
        assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(items, courseMax = 80.0))
    }

    @Test fun pendingActualComponentAndPublishedZeroStayDistinctInTheNewScheme() {
        val source = snapshot(assessments = listOf(
            assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 0.0, maximum = 20.0),
            assessment("aq1", "A/Q1"),
        ))
        val scenario = defaultMarksScenario(source.assessments)
        val slots = buildMarksCalculatorSlots(source, scenario)
        assertEquals(0.0, slots.first().publishedMarks!!, 0.0)
        assertTrue(slots.first().isLocked)
        assertFalse(slots.last().isSimulatedSlot)
        assertNull(slots.last().publishedMarks)
        assertEquals(30.0, evaluateMarksTarget(slots, scenario, 45.0).maxPossible, 0.0)
        val pending = buildMarksCalculatorSlots(source, scenario, setOf("t1"))
        val atMaximum = evaluateMarksTarget(pending, scenario, 50.0, mapOf("t1" to 20.0, "aq1" to 30.0))
        assertEquals(MarksTargetStatus.ACHIEVED, atMaximum.status)
        assertEquals(50.0, atMaximum.maxPossible, 0.0)
        assertEquals(Publication.PUBLISHED, source.assessments.first().publication)
        assertEquals(Publication.PENDING, source.assessments.last().publication)
    }

    @Test
    fun componentClassificationCoversPortalAndManualLabelsWithoutFalsePositives() {
        assertEquals(MarksComponentRole.TEST_1, classifyMarksComponent(assessment("k1", "T1")))
        assertEquals(MarksComponentRole.TEST_1, classifyMarksComponent(assessment("ci1", "CI1")))
        assertEquals(MarksComponentRole.TEST_2, classifyMarksComponent(assessment("k2", "CIE-2")))
        assertEquals(MarksComponentRole.TEST_2, classifyMarksComponent(assessment("ci2", "CI 2")))
        assertEquals(MarksComponentRole.TEST_3, classifyMarksComponent(assessment("k3", "CIE III")))
        assertEquals(MarksComponentRole.TEST_3, classifyMarksComponent(assessment("ci3", "CI-3")))
        assertEquals(MarksComponentRole.TEST_3, classifyMarksComponent(assessment("k4", "Test 3 (Makeup)")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("k5", "CIE4")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("ci4", "CI4")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("ci4s", "CI 4")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("ci4r", "CI IV")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("cie04", "CIE 04")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("k6", "Test IV")))
        assertEquals(MarksComponentRole.TEST_4_OR_MORE, classifyMarksComponent(assessment("k7", "IA 4")))

        assertEquals(MarksComponentRole.ASSIGNMENT_1, classifyMarksComponent(assessment("a1", "Assignment 1")))
        assertEquals(MarksComponentRole.ASSIGNMENT_2, classifyMarksComponent(assessment("a2", "A/Q2")))
        assertEquals(MarksComponentRole.ASSIGNMENT_3_OR_MORE, classifyMarksComponent(assessment("a3", "Assignment 3")))
        assertEquals(MarksComponentRole.ASSIGNMENT_3_OR_MORE, classifyMarksComponent(assessment("a4", "A4")))
        assertEquals(MarksComponentRole.ASSIGNMENT_3_OR_MORE, classifyMarksComponent(assessment("a5", "Asmt 3")))
        assertEquals(MarksComponentRole.ASSIGNMENT_3_OR_MORE, classifyMarksComponent(assessment("a6", "Extra Assignment")))
        assertEquals(MarksComponentRole.ASSIGNMENT_3_OR_MORE, classifyMarksComponent(assessment("a7", "Assignment (Extra)")))
        assertEquals(MarksComponentRole.QUIZ_1, classifyMarksComponent(assessment("q1", "Quiz 1")))
        assertEquals(MarksComponentRole.QUIZ_2, classifyMarksComponent(assessment("q2", "Q2")))
        assertEquals(MarksComponentRole.QUIZ_3_OR_MORE, classifyMarksComponent(assessment("q3", "Quiz 3")))
        assertEquals(MarksComponentRole.QUIZ_3_OR_MORE, classifyMarksComponent(assessment("q4", "Q4")))
        assertEquals(MarksComponentRole.QUIZ_3_OR_MORE, classifyMarksComponent(assessment("q5", "Extra Quiz")))

        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("cie", "Final CIE")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("lt", "Lab Test 1")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("wt", "Written test")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("p3", "Practical 3")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("asgn", "Assignment")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("quiz", "Quiz")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("extra", "Extra")))
        assertEquals(MarksComponentRole.OTHER, classifyMarksComponent(assessment("act", "Activity 3")))
    }

    @Test
    fun hidesCie4AndExtraAssignmentSlotsAndGatesCie3WithOldDefaultTwo() {
        val items = listOf(
            assessment("t1", "CIE 1", publication = Publication.PUBLISHED, marks = 25.0, maximum = 30.0, average = 21.5),
            assessment("t2", "CIE 2", publication = Publication.PENDING, maximum = 30.0),
            assessment("t3", "CIE 3", publication = Publication.PENDING, maximum = null),
            assessment("t4", "CIE 4", publication = Publication.PUBLISHED, marks = 20.0, maximum = 30.0),
            assessment("a1", "Assignment 1", publication = Publication.PUBLISHED, marks = 9.0, maximum = 10.0),
            assessment("a2", "Assignment 2", publication = Publication.PENDING, maximum = 10.0),
            assessment("a3", "Assignment 3", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
            assessment("a4", "Assignment 4", publication = Publication.UNAVAILABLE),
            assessment("extra", "Extra", publication = Publication.INAPPLICABLE),
        )

        assertFalse(hasCie3Evidence(items))
        assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(items))

        val defaultVisible = applicableMarksComponents(items, includeCie3 = false)
        assertEquals(listOf("t1", "t2", "a1", "a2"), defaultVisible.map { it.assessment.key })
        assertEquals(21.5, defaultVisible.first().assessment.average!!, 0.0)

        val explicitThreeTests = applicableMarksComponents(items, includeCie3 = true)
        assertEquals(listOf("t1", "t2", "t3", "a1", "a2"), explicitThreeTests.map { it.assessment.key })

        // Published zero on CIE3 counts as actual score evidence and activates CIE3 by default.
        val withPublishedZeroCie3 = items.map {
            if (it.key == "t3") it.copy(publication = Publication.PUBLISHED, marks = 0.0, maximum = 30.0) else it
        }
        assertTrue(hasCie3Evidence(withPublishedZeroCie3))
        assertEquals(MarksScenario.AVG_3_TESTS, defaultMarksScenario(withPublishedZeroCie3))
        val zeroVisible = applicableMarksComponents(withPublishedZeroCie3, includeCie3 = false)
        assertEquals(listOf("t1", "t2", "t3", "a1", "a2"), zeroVisible.map { it.assessment.key })
        assertEquals(0.0, zeroVisible.single { it.assessment.key == "t3" }.assessment.marks!!, 0.0)

        // Pending CIE3 with explicit max counts as applicability evidence.
        val withApplicableMaxCie3 = items.map {
            if (it.key == "t3") it.copy(publication = Publication.PENDING, maximum = 30.0) else it
        }
        assertTrue(hasCie3Evidence(withApplicableMaxCie3))
        assertEquals(MarksScenario.AVG_3_TESTS, defaultMarksScenario(withApplicableMaxCie3))

        // Separate Assignment 1-2 and Quiz 1-2 stay visible while slot 3+ in either is hidden.
        val quizAndAssign = listOf(
            assessment("q1", "Quiz 1", publication = Publication.PUBLISHED, marks = 4.0, maximum = 5.0),
            assessment("q2", "Quiz 2", publication = Publication.PENDING, maximum = 5.0),
            assessment("q3", "Quiz 3", publication = Publication.PENDING, maximum = 5.0),
            assessment("a1", "Assignment 1", publication = Publication.PUBLISHED, marks = 5.0, maximum = 5.0),
            assessment("a2", "Assignment 2", publication = Publication.PENDING, maximum = 5.0),
            assessment("a3", "Assignment 3", publication = Publication.PENDING, maximum = 5.0),
        )
        assertEquals(
            listOf("a1", "a2", "q1", "q2"),
            applicableMarksComponents(quizAndAssign, includeCie3 = false).map { it.assessment.key },
        )
    }

    @Test
    fun avg2TestsAndAvg3TestsExactTargetMathLocksPublishedScoresAndHandlesImpossibleTargets() {
        val snap = snapshot(
            assessments = listOf(
                assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 22.0, maximum = 30.0),
                assessment("t2", "T2", publication = Publication.PENDING, maximum = 30.0),
                assessment("a1", "A1", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
                assessment("a2", "A2", publication = Publication.PENDING, maximum = null),
            ),
        )

        val slots2 = buildMarksCalculatorSlots(snap, MarksScenario.AVG_2_TESTS)
        assertEquals(50.0, scenarioMaxScore(slots2, MarksScenario.AVG_2_TESTS), 1e-6)
        // A2 inferred its sibling max 10.0 from A1.
        val a2Slot = slots2.single { it.id == "a2" }
        assertEquals(10.0, a2Slot.effectiveMax!!, 0.0)
        assertTrue(a2Slot.maxInferred)

        // Both T2 and A2 open for target 40/50 -> need 21 more points after averaging.
        val bothOpen = evaluateMarksTarget(slots2, MarksScenario.AVG_2_TESTS, target = 40.0)
        assertEquals(MarksTargetStatus.ACHIEVABLE, bothOpen.status)
        assertEquals(19.0, bothOpen.minPossible, 1e-6)
        assertEquals(44.0, bothOpen.maxPossible, 1e-6)
        assertEquals(21.0, bothOpen.combinedRequired!!, 1e-6)
        assertNull(bothOpen.singleOpenSlotRequired)
        assertNull(bothOpen.singleOpenSlotId)

        // With A2 estimated at 9/10 -> exact 24/30 needed in T2; locked T1 & A1 overrides ignored.
        val withA2Estimate = evaluateMarksTarget(
            slots = slots2,
            scenario = MarksScenario.AVG_2_TESTS,
            target = 40.0,
            userEstimates = mapOf("t1" to 30.0, "a1" to 10.0, "a2" to 9.0),
        )
        assertEquals(MarksTargetStatus.ACHIEVABLE, withA2Estimate.status)
        assertEquals("t2", withA2Estimate.singleOpenSlotId)
        assertEquals(24.0, withA2Estimate.singleOpenSlotRequired!!, 1e-5)
        assertEquals(28.0, withA2Estimate.minPossible, 1e-6)
        assertEquals(43.0, withA2Estimate.maxPossible, 1e-6)

        // Impossible targets: above maxPossible (45 > 43) and above scenarioMax (55 > 50).
        val impossibleReach = evaluateMarksTarget(
            slots = slots2,
            scenario = MarksScenario.AVG_2_TESTS,
            target = 45.0,
            userEstimates = mapOf("a2" to 9.0),
        )
        assertEquals(MarksTargetStatus.IMPOSSIBLE, impossibleReach.status)
        assertEquals(2.0, impossibleReach.shortfall!!, 1e-6)

        val impossibleScale = evaluateMarksTarget(slots2, MarksScenario.AVG_2_TESTS, target = 55.0)
        assertEquals(MarksTargetStatus.IMPOSSIBLE, impossibleScale.status)
        assertEquals(11.0, impossibleScale.shortfall!!, 1e-6)

        // Already achieved target <= minPossible.
        val achieved = evaluateMarksTarget(slots2, MarksScenario.AVG_2_TESTS, target = 19.0)
        assertEquals(MarksTargetStatus.ACHIEVED, achieved.status)

        // Explicit 3-test selection adds simulated T3 with inferred max 30 when absent from Room.
        val slots3 = buildMarksCalculatorSlots(snap, MarksScenario.AVG_3_TESTS)
        val t3Slot = slots3.single { it.id == "__sim_test_3" }
        assertTrue(t3Slot.isSimulatedSlot)
        assertEquals(30.0, t3Slot.effectiveMax!!, 0.0)
        assertEquals(50.0, scenarioMaxScore(slots3, MarksScenario.AVG_3_TESTS), 1e-6)

        val threeTestSingleOpen = evaluateMarksTarget(
            slots = slots3,
            scenario = MarksScenario.AVG_3_TESTS,
            target = 40.0,
            userEstimates = mapOf("t2" to 26.0, "a2" to 9.0),
        )
        // (22 + 26 + T3)/3 + 8 + 9 = 40 => (48 + T3)/3 = 23 => T3 = 21
        assertEquals(MarksTargetStatus.ACHIEVABLE, threeTestSingleOpen.status)
        assertEquals("__sim_test_3", threeTestSingleOpen.singleOpenSlotId)
        assertEquals(21.0, threeTestSingleOpen.singleOpenSlotRequired!!, 1e-5)
    }

    @Test
    fun best2Of3HandlesDroppingLowestTestAndMultipleOpenSlots() {
        val snap = snapshot(
            assessments = listOf(
                assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 15.0, maximum = 30.0),
                assessment("t2", "T2", publication = Publication.PUBLISHED, marks = 24.0, maximum = 30.0),
                assessment("t3", "T3", publication = Publication.UNAVAILABLE),
                assessment("a1", "A1", publication = Publication.PUBLISHED, marks = 9.0, maximum = 10.0),
                assessment("a2", "A2", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
            ),
        )

        val slotsBest2 = buildMarksCalculatorSlots(snap, MarksScenario.BEST_2_OF_3)
        assertEquals(50.0, scenarioMaxScore(slotsBest2, MarksScenario.BEST_2_OF_3), 1e-6)

        // Floor with T3 = 0 is (15 + 24)/2 + 17 = 36.5.
        val floorMet = evaluateMarksTarget(slotsBest2, MarksScenario.BEST_2_OF_3, target = 36.5)
        assertEquals(MarksTargetStatus.ACHIEVED, floorMet.status)

        // Target 37 needs top2Sum = 40 -> (24 + T3) = 40 -> T3 = 16.
        val beatLowest = evaluateMarksTarget(slotsBest2, MarksScenario.BEST_2_OF_3, target = 37.0)
        assertEquals(MarksTargetStatus.ACHIEVABLE, beatLowest.status)
        assertEquals("t3", beatLowest.singleOpenSlotId)
        assertEquals(16.0, beatLowest.singleOpenSlotRequired!!, 1e-5)

        // Target 40 needs top2Sum = 46 -> (24 + T3) = 46 -> T3 = 22.
        val target40 = evaluateMarksTarget(slotsBest2, MarksScenario.BEST_2_OF_3, target = 40.0)
        assertEquals(MarksTargetStatus.ACHIEVABLE, target40.status)
        assertEquals(22.0, target40.singleOpenSlotRequired!!, 1e-5)

        // Target 45 impossible (max (24+30)/2 + 17 = 44).
        val impossible = evaluateMarksTarget(slotsBest2, MarksScenario.BEST_2_OF_3, target = 45.0)
        assertEquals(MarksTargetStatus.IMPOSSIBLE, impossible.status)
        assertEquals(44.0, impossible.maxPossible, 1e-6)
        assertEquals(1.0, impossible.shortfall!!, 1e-6)

        // Two open tests in Best 2 of 3.
        val twoOpenSnap = snapshot(
            assessments = listOf(
                assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 18.0, maximum = 30.0),
                assessment("t2", "T2", publication = Publication.PENDING, maximum = 30.0),
                assessment("t3", "T3", publication = Publication.PENDING, maximum = 30.0),
                assessment("a1", "A1", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
                assessment("a2", "A2", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
            ),
        )
        val twoOpenSlots = buildMarksCalculatorSlots(twoOpenSnap, MarksScenario.BEST_2_OF_3)
        val twoOpenEval = evaluateMarksTarget(twoOpenSlots, MarksScenario.BEST_2_OF_3, target = 40.0)
        assertEquals(MarksTargetStatus.ACHIEVABLE, twoOpenEval.status)
        assertEquals(15.0, twoOpenEval.combinedRequired!!, 1e-6)
        assertNull(twoOpenEval.singleOpenSlotRequired)
    }

    @Test
    fun preservesPublishedZeroesCourseMaximaAndHandlesMissingOrInvalidInputs() {
        val labSnap = snapshot(
            code = "CSL302",
            type = CourseType.LAB,
            finalCie = 31.0,
            maxCie = 40.0,
            assessments = listOf(
                assessment("rec", "Record", publication = Publication.PUBLISHED, marks = 0.0, maximum = 10.0),
                assessment("lab", "Lab Test", publication = Publication.PUBLISHED, marks = 21.0, maximum = 30.0),
                assessment("viva", "Viva", publication = Publication.UNAVAILABLE, marks = null, maximum = null),
            ),
        )

        assertFalse(hasTestComponents(labSnap.assessments))
        assertEquals(listOf(MarksScenario.DIRECT_SUM), availableMarksScenarios(labSnap.assessments))
        assertEquals(MarksScenario.DIRECT_SUM, defaultMarksScenario(labSnap.assessments))
        assertEquals(32.0, defaultMarksTarget(40.0), 0.0)
        assertEquals(listOf(24.0, 28.0, 32.0, 36.0, 40.0), marksTargetPresets(40.0))

        val labSlots = buildMarksCalculatorSlots(labSnap, MarksScenario.DIRECT_SUM)
        val recSlot = labSlots.single { it.id == "rec" }
        assertTrue(recSlot.isLocked)
        assertEquals(0.0, recSlot.publishedMarks!!, 0.0)

        // Override attempt on published zero score must be ignored.
        val labEval = evaluateMarksTarget(
            slots = labSlots,
            scenario = MarksScenario.DIRECT_SUM,
            target = 35.0,
            userEstimates = mapOf("rec" to 10.0),
        )
        assertEquals(MarksTargetStatus.IMPOSSIBLE, labEval.status)
        assertEquals(21.0, labEval.maxPossible, 1e-6)
        assertEquals(1, labEval.unknownMaxSlotCount)

        // Unknown max across all items -> UNAVAILABLE.
        val unknownSnap = snapshot(
            assessments = listOf(
                assessment("p1", "Presentation", publication = Publication.PENDING, marks = null, maximum = null),
            ),
        )
        val unknownSlots = buildMarksCalculatorSlots(unknownSnap, MarksScenario.DIRECT_SUM)
        assertEquals(
            MarksTargetStatus.UNAVAILABLE,
            evaluateMarksTarget(unknownSlots, MarksScenario.DIRECT_SUM, target = 10.0).status,
        )

        // Invalid target and invalid estimates.
        val tSnap = snapshot(
            assessments = listOf(
                assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 20.0, maximum = 30.0),
                assessment("t2", "T2", publication = Publication.PENDING, maximum = 30.0),
            ),
        )
        val tSlots = buildMarksCalculatorSlots(tSnap, MarksScenario.AVG_2_TESTS)
        assertEquals(
            MarksTargetStatus.INVALID_TARGET,
            evaluateMarksTarget(tSlots, MarksScenario.AVG_2_TESTS, target = -5.0).status,
        )
        assertEquals(
            MarksTargetStatus.INVALID_ESTIMATE,
            evaluateMarksTarget(tSlots, MarksScenario.AVG_2_TESTS, target = 25.0, userEstimates = mapOf("t2" to 35.0)).status,
        )
    }

    @Test
    fun hidesInapplicableTestScenariosAndHandlesUnknownTestOrLockedMaximaHonestly() {
        // Explicit INAPPLICABLE CIE 3 restricts scenarios to 2 tests + Sum without synthesizing Test 3.
        val twoTestOnly = snapshot(
            assessments = listOf(
                assessment("t1", "CI1", publication = Publication.PUBLISHED, marks = 24.0, maximum = 30.0),
                assessment("t2", "CI2", publication = Publication.PENDING, maximum = 30.0),
                assessment("t3", "CI3", publication = Publication.INAPPLICABLE),
                assessment("t4", "CI4", publication = Publication.PUBLISHED, marks = 28.0, maximum = 30.0),
                assessment("a1", "Assignment 1", publication = Publication.PUBLISHED, marks = 9.0, maximum = 10.0),
                assessment("a2", "Assignment 2", publication = Publication.PENDING, maximum = 10.0),
                assessment("a3", "Extra Assignment", publication = Publication.PUBLISHED, marks = 10.0, maximum = 10.0),
            ),
        )
        assertEquals(
            listOf(MarksScenario.AVG_2_TESTS),
            availableMarksScenarios(twoTestOnly.assessments),
        )
        assertEquals(MarksScenario.AVG_2_TESTS, defaultMarksScenario(twoTestOnly.assessments))
        assertEquals(
            listOf("t1", "t2", "a1", "a2"),
            applicableMarksComponents(twoTestOnly.assessments, includeCie3 = true).map { it.assessment.key },
        )
        val slots2Only = buildMarksCalculatorSlots(twoTestOnly, MarksScenario.AVG_2_TESTS)
        assertEquals(listOf("t1", "t2", "a1", "a2"), slots2Only.map { it.id })

        // Explicit INAPPLICABLE on both Test 2 and Test 3 leaves Direct sum only.
        val singleTestOnly = snapshot(
            assessments = listOf(
                assessment("t1", "CIE 1", publication = Publication.PUBLISHED, marks = 18.0, maximum = 20.0),
                assessment("t2", "CIE 2", publication = Publication.INAPPLICABLE),
                assessment("t3", "CIE 3", publication = Publication.INAPPLICABLE),
                assessment("proj", "Project", publication = Publication.PUBLISHED, marks = 25.0, maximum = 30.0),
            ),
        )
        assertEquals(listOf(MarksScenario.DIRECT_SUM), availableMarksScenarios(singleTestOnly.assessments))
        assertEquals(MarksScenario.DIRECT_SUM, defaultMarksScenario(singleTestOnly.assessments))

        // Averaging scenario cannot report an assignment-only total when all test maxima are unknown.
        val unknownTestMaxSnap = snapshot(
            assessments = listOf(
                assessment("t1", "CIE 1", publication = Publication.PUBLISHED, marks = 25.0, maximum = null),
                assessment("t2", "CIE 2", publication = Publication.PENDING, maximum = null),
                assessment("a1", "Assignment 1", publication = Publication.PUBLISHED, marks = 8.0, maximum = 10.0),
                assessment("a2", "Assignment 2", publication = Publication.PUBLISHED, marks = 9.0, maximum = 10.0),
            ),
        )
        val unknownTestSlots = buildMarksCalculatorSlots(unknownTestMaxSnap, MarksScenario.AVG_2_TESTS)
        assertEquals(0.0, scenarioMaxScore(unknownTestSlots, MarksScenario.AVG_2_TESTS), 0.0)
        val avgEval = evaluateMarksTarget(unknownTestSlots, MarksScenario.AVG_2_TESTS, target = 16.0)
        assertEquals(MarksTargetStatus.UNAVAILABLE, avgEval.status)
        assertEquals(2, avgEval.unknownMaxSlotCount)

        // Direct sum excludes the unknown-max locked score without letting minPossible exceed scenarioMax.
        val sumSlots = buildMarksCalculatorSlots(unknownTestMaxSnap, MarksScenario.DIRECT_SUM)
        assertEquals(20.0, scenarioMaxScore(sumSlots, MarksScenario.DIRECT_SUM), 1e-6)
        val sumEval = evaluateMarksTarget(sumSlots, MarksScenario.DIRECT_SUM, target = 16.0)
        assertEquals(MarksTargetStatus.ACHIEVED, sumEval.status)
        assertEquals(17.0, sumEval.minPossible, 1e-6)
        assertEquals(2, sumEval.unknownMaxSlotCount)

        // Sibling max smaller than published score must not be inferred onto the locked slot.
        val smallerSiblingSnap = snapshot(
            assessments = listOf(
                assessment("t1", "T1", publication = Publication.PUBLISHED, marks = 25.0, maximum = null),
                assessment("t2", "T2", publication = Publication.PENDING, maximum = 20.0),
            ),
        )
        val smallerSiblingSlots = buildMarksCalculatorSlots(smallerSiblingSnap, MarksScenario.AVG_2_TESTS)
        assertNull(smallerSiblingSlots.single { it.id == "t1" }.effectiveMax)
        assertEquals(20.0, smallerSiblingSlots.single { it.id == "t2" }.effectiveMax!!, 0.0)
    }
}
