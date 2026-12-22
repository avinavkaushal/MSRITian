package dev.msritian.data

import dev.msritian.ui.CoursesFilter
import dev.msritian.ui.availableCoursesFilters
import dev.msritian.ui.courseCountsSummary
import dev.msritian.ui.courseRowInsightText
import dev.msritian.ui.filterCourses
import dev.msritian.ui.isBelowHomeTarget
import dev.msritian.ui.parseCustomAttendanceTarget
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class Phase3AcademicsMathTest {
    private val profileId = "portal-0123456789abcdef0123456789abcdef-4"

    private fun course(
        code: String,
        type: CourseType = CourseType.THEORY,
        present: Int? = null,
        absent: Int? = null,
        conducted: Int? = null,
        reportedPercent: Double? = null,
        threshold: Double = 85.0,
        equalWeight: Boolean = true,
    ) = Course(
        id = courseKey(profileId, code),
        profileId = profileId,
        code = code,
        name = "Course $code",
        type = type,
        present = present,
        absent = absent,
        conducted = conducted,
        reportedPercent = reportedPercent,
        threshold = threshold,
        equalWeight = equalWeight,
    )

    @Test
    fun customTargetAcceptsOnlyWholePercentagesInRange() {
        for (input in listOf("", "0", "1", "49", "101", "81.5", "-1", "999999999999")) {
            assertNull(parseCustomAttendanceTarget(input))
        }
        for (value in listOf(50, 82, 100)) {
            assertEquals(value, parseCustomAttendanceTarget(" $value "))
        }
    }

    @Test
    fun customHomeCutoffUsesStrictComparisonAndKeepsPublishedZero() {
        assertTrue(course("ZERO", reportedPercent = 0.0).isBelowHomeTarget(1))
        assertFalse(course("UNKNOWN").isBelowHomeTarget(100))
        assertFalse(course("EXACT", reportedPercent = 82.0).isBelowHomeTarget(82))
        assertTrue(course("LOW", reportedPercent = 81.99).isBelowHomeTarget(82))
    }

    @Test
    fun consecutiveAttendCanMissAndNextAbsenceExactMath() {
        val above85 = requireNotNull(computeAttendanceTargetStats(33, 37, 85.0))
        assertTrue(above85.meetsTarget)
        assertEquals(0, above85.consecutiveAttendNeeded)
        assertEquals(1, above85.consecutiveCanMiss) // 33/38 = 86.84%, 33/39 = 84.62%
        assertEquals(100.0 * 33 / 38, above85.nextAbsencePercent, 1e-6)
        assertTrue(above85.nextAbsenceMeetsTarget)

        val above75 = requireNotNull(computeAttendanceTargetStats(33, 37, 75.0))
        assertTrue(above75.meetsTarget)
        assertEquals(7, above75.consecutiveCanMiss) // 33/44 = 75.0%, 33/45 = 73.33%

        val at90 = requireNotNull(computeAttendanceTargetStats(33, 37, 90.0))
        assertFalse(at90.meetsTarget)
        assertEquals(3, at90.consecutiveAttendNeeded) // 36/40 = 90.0%
        assertEquals(0, at90.consecutiveCanMiss)
        assertFalse(at90.nextAbsenceMeetsTarget)

        val exact85 = requireNotNull(computeAttendanceTargetStats(17, 20, 85.0))
        assertTrue(exact85.meetsTarget)
        assertEquals(0, exact85.consecutiveAttendNeeded)
        assertEquals(0, exact85.consecutiveCanMiss)
        assertFalse(exact85.nextAbsenceMeetsTarget) // 17/21 = 80.95%

        val recovery = requireNotNull(computeAttendanceTargetStats(16, 20, 85.0))
        assertFalse(recovery.meetsTarget)
        assertEquals(7, recovery.consecutiveAttendNeeded) // 23/27 = 85.19%
        assertEquals(0, recovery.consecutiveCanMiss)
        assertEquals(1, requireNotNull(computeAttendanceTargetStats(16, 20, 75.0)).consecutiveCanMiss)

        val below75 = requireNotNull(computeAttendanceTargetStats(14, 20, 75.0))
        assertEquals(4, below75.consecutiveAttendNeeded) // 18/24 = 75.0%
        assertEquals(20, requireNotNull(computeAttendanceTargetStats(14, 20, 85.0)).consecutiveAttendNeeded) // 34/40 = 85.0%
    }

    @Test
    fun targetsUpTo100AndBoundaryValidation() {
        val perfect = requireNotNull(computeAttendanceTargetStats(10, 10, 100.0))
        assertTrue(perfect.meetsTarget)
        assertEquals(0, perfect.consecutiveAttendNeeded)
        assertEquals(0, perfect.consecutiveCanMiss)
        assertFalse(perfect.nextAbsenceMeetsTarget)

        val unreachable100 = requireNotNull(computeAttendanceTargetStats(9, 10, 100.0))
        assertFalse(unreachable100.meetsTarget)
        assertNull(unreachable100.consecutiveAttendNeeded)
        assertEquals(0, unreachable100.consecutiveCanMiss)

        val high96 = requireNotNull(computeAttendanceTargetStats(19, 20, 96.0))
        assertEquals(5, high96.consecutiveAttendNeeded) // 24/25 = 96%

        assertNull(computeAttendanceTargetStats(10, 10, 0.0))
        assertNull(computeAttendanceTargetStats(10, 10, 100.5))
        assertNull(computeAttendanceTargetStats(0, 0, 85.0))
    }

    @Test
    fun benchmarkBandsDistinguishBelow75Between75And85AndAtOrAbove85() {
        assertNull(attendanceBenchmarkBand(null))
        assertNull(attendanceBenchmarkBand(Double.NaN))
        assertEquals(AttendanceBenchmarkBand.BELOW_75, attendanceBenchmarkBand(74.99))
        assertEquals(AttendanceBenchmarkBand.BELOW_75, attendanceBenchmarkBand(0.0))
        assertEquals(AttendanceBenchmarkBand.BETWEEN_75_85, attendanceBenchmarkBand(75.0))
        assertEquals(AttendanceBenchmarkBand.BETWEEN_75_85, attendanceBenchmarkBand(82.5))
        assertEquals(AttendanceBenchmarkBand.BETWEEN_75_85, attendanceBenchmarkBand(84.99))
        assertEquals(AttendanceBenchmarkBand.AT_OR_ABOVE_85, attendanceBenchmarkBand(85.0))
        assertEquals(AttendanceBenchmarkBand.AT_OR_ABOVE_85, attendanceBenchmarkBand(100.0))

        assertEquals(AttendanceBenchmarkBand.BELOW_75, attendanceBenchmarkBandForCounts(14, 20))
        assertEquals(AttendanceBenchmarkBand.BETWEEN_75_85, attendanceBenchmarkBandForCounts(3, 4))
        assertEquals(AttendanceBenchmarkBand.BETWEEN_75_85, attendanceBenchmarkBandForCounts(16, 20))
        assertEquals(AttendanceBenchmarkBand.AT_OR_ABOVE_85, attendanceBenchmarkBandForCounts(17, 20))
        assertEquals(AttendanceBenchmarkBand.AT_OR_ABOVE_85, attendanceBenchmarkBandForCounts(51, 60))
        assertNull(attendanceBenchmarkBandForCounts(0, 0))
    }

    @Test
    fun remainingClassesBestCaseAndAchievabilityMath() {
        val achievable = requireNotNull(computeRemainingClassesProjection(16, 20, 85.0, 20))
        assertEquals(40, achievable.totalConducted)
        assertEquals(36, achievable.bestCasePresent)
        assertEquals(90.0, achievable.bestCasePercent, 1e-6)
        assertEquals(40.0, achievable.worstCasePercent, 1e-6)
        assertTrue(achievable.isTargetAchievable)
        assertEquals(18, achievable.minAttendRequired) // (16+18)/40 = 85.0%
        assertEquals(2, achievable.maxCanMiss)

        val unreachable85 = requireNotNull(computeRemainingClassesProjection(16, 20, 85.0, 5))
        assertEquals(84.0, unreachable85.bestCasePercent, 1e-6) // 21/25
        assertFalse(unreachable85.isTargetAchievable)
        assertNull(unreachable85.minAttendRequired)
        assertNull(unreachable85.maxCanMiss)

        val reachable75 = requireNotNull(computeRemainingClassesProjection(16, 20, 75.0, 5))
        assertTrue(reachable75.isTargetAchievable)
        assertEquals(3, reachable75.minAttendRequired) // 19/25 = 76%
        assertEquals(2, reachable75.maxCanMiss)

        val zeroRemainingMet = requireNotNull(computeRemainingClassesProjection(17, 20, 85.0, 0))
        assertTrue(zeroRemainingMet.isTargetAchievable)
        assertEquals(0, zeroRemainingMet.minAttendRequired)
        assertEquals(0, zeroRemainingMet.maxCanMiss)

        val zeroRemainingUnmet = requireNotNull(computeRemainingClassesProjection(16, 20, 85.0, 0))
        assertFalse(zeroRemainingUnmet.isTargetAchievable)

        val hundredPerfect = requireNotNull(computeRemainingClassesProjection(10, 10, 100.0, 5))
        assertTrue(hundredPerfect.isTargetAchievable)
        assertEquals(5, hundredPerfect.minAttendRequired)
        assertEquals(0, hundredPerfect.maxCanMiss)

        val hundredUnreachable = requireNotNull(computeRemainingClassesProjection(9, 10, 100.0, 10))
        assertFalse(hundredUnreachable.isTargetAchievable)

        assertNull(computeRemainingClassesProjection(16, 20, 85.0, -1))
    }

    @Test
    fun whatIfSimulationCalculatesProjectedPercentDeltaAndThresholdComparison() {
        val baseline = requireNotNull(computeWhatIfProjection(33, 37, 85.0, 85.0, 0, 0))
        assertEquals(33, baseline.projectedPresent)
        assertEquals(37, baseline.projectedConducted)
        assertEquals(0.0, baseline.deltaPercent!!, 1e-9)
        assertTrue(baseline.meetsGoal)
        assertTrue(baseline.meetsOfficialThreshold)

        val missTwoPersonal75 = requireNotNull(computeWhatIfProjection(33, 37, 75.0, 85.0, 0, 2))
        assertEquals(33, missTwoPersonal75.projectedPresent)
        assertEquals(39, missTwoPersonal75.projectedConducted)
        assertEquals(100.0 * 33 / 39, missTwoPersonal75.projectedPercent, 1e-6)
        assertTrue(missTwoPersonal75.deltaPercent!! < 0.0)
        assertTrue(missTwoPersonal75.meetsGoal)
        assertFalse(missTwoPersonal75.meetsOfficialThreshold)

        val recovered = requireNotNull(computeWhatIfProjection(10, 15, 85.0, 85.0, 2, 0))
        assertEquals(12, recovered.projectedPresent)
        assertEquals(15, recovered.projectedConducted)
        assertEquals(80.0, recovered.projectedPercent, 1e-6)
        assertEquals(5, recovered.goalStats.consecutiveAttendNeeded)
        assertEquals(75.0, requireNotNull(computeWhatIfProjection(10, 15, 85.0, 85.0, 2, 1)).projectedPercent, 1e-6)
        assertEquals(100.0, requireNotNull(computeWhatIfProjection(10, 15, 85.0, 85.0, 5, 0)).projectedPercent, 1e-6)
        assertNull(computeWhatIfProjection(10, 15, 85.0, 85.0, 6, 1))
        assertNull(computeWhatIfProjection(10, 15, 85.0, 85.0, -1, 0))
        assertNull(computeWhatIfProjection(0, 0, 85.0, 85.0, 0, 0))
        val fromZero = requireNotNull(computeWhatIfProjection(0, 0, 85.0, 85.0, 0, 1))
        assertEquals(0, fromZero.projectedPresent)
        assertEquals(1, fromZero.projectedConducted)
        assertNull(fromZero.deltaPercent)

        // Contradictory 0-conducted rejected
        assertNull(computeWhatIfProjection(1, 0, 85.0, 85.0, 1, 0))
    }

    @Test
    fun simulationBaselineResolvesCountEstimatesZeroConductedAndManualInputsSafely() {
        val today = LocalDate.of(2026, 12, 14)

        val compatible = CourseSnapshot(course("CS301", CourseType.THEORY, 33, 4, 37, 89.19, equalWeight = true))
            .partitionAttendance(today)
            .simulationBaseline()
        assertEquals(SimulationBaselineMode.EXACT_COUNTS, compatible.mode)
        assertEquals(33, compatible.present)
        assertEquals(37, compatible.conducted)
        assertFalse(compatible.isCountEstimate)

        // Differing portal % vs count % provides count estimate from stored counts
        val mismatchLab = CourseSnapshot(
            course("CSL302", CourseType.LAB, 8, 2, 10, 82.5, equalWeight = false),
        ).partitionAttendance(today).simulationBaseline()
        assertEquals(SimulationBaselineMode.COUNT_ESTIMATE, mismatchLab.mode)
        assertEquals(8, mismatchLab.present)
        assertEquals(10, mismatchLab.conducted)
        assertEquals(80.0, mismatchLab.countPercent!!, 1e-6)
        assertEquals(82.5, mismatchLab.reportedPercent!!, 1e-6)
        assertTrue(mismatchLab.isCountEstimate)

        // Unconfirmed weights without reported % still provides count estimate
        val unknownWeights = CourseSnapshot(
            course("UNK", present = 5, absent = 5, conducted = 10, reportedPercent = null, equalWeight = false),
        ).partitionAttendance(today).simulationBaseline()
        assertEquals(SimulationBaselineMode.COUNT_ESTIMATE, unknownWeights.mode)
        assertEquals(5, unknownWeights.present)
        assertEquals(10, unknownWeights.conducted)
        assertEquals(50.0, unknownWeights.countPercent!!, 1e-6)
        assertNull(unknownWeights.reportedPercent)

        // Zero conducted resolves cleanly to 0/0 without fabricating a percentage
        val zeroConducted = CourseSnapshot(course("HS303", conducted = 0, equalWeight = false))
            .partitionAttendance(today)
            .simulationBaseline()
        assertEquals(SimulationBaselineMode.ZERO_CONDUCTED, zeroConducted.mode)
        assertEquals(0, zeroConducted.present)
        assertEquals(0, zeroConducted.conducted)
        assertNull(zeroConducted.countPercent)

        // Missing or contradictory counts require manual input
        val missingCounts = CourseSnapshot(course("MISS", present = null, conducted = 10, reportedPercent = 80.0))
            .partitionAttendance(today)
            .simulationBaseline()
        assertEquals(SimulationBaselineMode.REQUIRES_MANUAL_COUNTS, missingCounts.mode)
        assertNull(missingCounts.present)
        assertNull(missingCounts.conducted)

        val contradictory = CourseSnapshot(course("BAD1", present = 8, absent = 3, conducted = 10))
            .partitionAttendance(today)
            .simulationBaseline()
        assertEquals(SimulationBaselineMode.REQUIRES_MANUAL_COUNTS, contradictory.mode)
        assertNull(contradictory.present)
        assertNull(contradictory.conducted)
    }

    @Test
    fun manualWhatIfValidationRejectsInvalidAndOverLimitCounts() {
        val empty = validateManualWhatIfCounts("", "")
        assertFalse(empty.isValid)
        assertNull(empty.presentError)
        assertNull(empty.conductedError)

        val valid = validateManualWhatIfCounts("16", "20")
        assertTrue(valid.isValid)
        assertEquals(16, valid.present)
        assertEquals(20, valid.conducted)

        val validZero = validateManualWhatIfCounts("0", "0")
        assertTrue(validZero.isValid)
        assertEquals(0, validZero.present)
        assertEquals(0, validZero.conducted)

        val exceeded = validateManualWhatIfCounts("21", "20")
        assertFalse(exceeded.isValid)
        assertEquals("Cannot exceed conducted", exceeded.presentError)

        val nonNumeric = validateManualWhatIfCounts("abc", "20")
        assertFalse(nonNumeric.isValid)
        assertNotNull(nonNumeric.presentError)

        val overLimit = validateManualWhatIfCounts("10", "10001")
        assertFalse(overLimit.isValid)
        assertNotNull(overLimit.conductedError)
    }

    @Test
    fun unknownWeightsContradictionsNullsAndPublishedZeroesHandledSafely() {
        val zeroConducted = course("HS303", conducted = 0, equalWeight = false)
        assertEquals(AttendanceEligibilityReason.ZERO_CONDUCTED, zeroConducted.attendanceEligibilityReason())
        assertFalse(zeroConducted.hasCompatibleCounts())
        assertNull(computeCourseTargetStats(zeroConducted))
        assertEquals("0 conducted", courseCountsSummary(zeroConducted))

        val contradictoryZero = course("BAD0", present = 1, conducted = 0)
        assertEquals(AttendanceEligibilityReason.CONTRADICTORY_COUNTS, contradictoryZero.attendanceEligibilityReason())

        val missingCounts = course("MISS", present = null, conducted = 10, reportedPercent = 80.0)
        assertEquals(AttendanceEligibilityReason.MISSING_COUNTS, missingCounts.attendanceEligibilityReason())
        assertEquals("Counts unavailable", courseCountsSummary(missingCounts))

        val contradictoryCounts = course("BAD1", present = 8, absent = 3, conducted = 10)
        assertEquals(AttendanceEligibilityReason.CONTRADICTORY_COUNTS, contradictoryCounts.attendanceEligibilityReason())

        val mismatchLab = course(
            "CSL302",
            type = CourseType.LAB,
            present = 8,
            absent = 2,
            conducted = 10,
            reportedPercent = 82.5,
            equalWeight = false,
        )
        assertEquals(AttendanceEligibilityReason.REPORTED_COUNT_MISMATCH, mismatchLab.attendanceEligibilityReason())
        assertNull(computeCourseTargetStats(mismatchLab))
        assertEquals(AttendanceBenchmarkBand.BETWEEN_75_85, attendanceBenchmarkBand(mismatchLab.shownPercent))
        assertTrue(mismatchLab.isBelowTarget())

        val unknownWeightNoPercent = course("UNK", present = 5, absent = 5, conducted = 10, reportedPercent = null, equalWeight = false)
        assertEquals(AttendanceEligibilityReason.UNKNOWN_WEIGHTS, unknownWeightNoPercent.attendanceEligibilityReason())
        assertNull(computeCourseTargetStats(unknownWeightNoPercent))

        val zeroPercentCourse = course("ZERO", present = 0, absent = 10, conducted = 10, reportedPercent = 0.0, equalWeight = true)
        assertEquals(AttendanceEligibilityReason.COMPATIBLE, zeroPercentCourse.attendanceEligibilityReason())
        assertEquals("0/10 attended · 10 absent", courseCountsSummary(zeroPercentCourse))
        assertEquals(57, requireNotNull(computeCourseTargetStats(zeroPercentCourse, 85.0)).consecutiveAttendNeeded)

        val nullAbsentCompatible = course("NA", present = 17, absent = null, conducted = 20, reportedPercent = 85.0, equalWeight = false)
        assertEquals(AttendanceEligibilityReason.COMPATIBLE, nullAbsentCompatible.attendanceEligibilityReason())
        assertEquals("17/20 attended", courseCountsSummary(nullAbsentCompatible))
    }

    @Test
    fun calendarGroupingHandlesMultipleSameDaySessionsAndOrdering() {
        val cId = courseKey(profileId, "CS301")
        val slots = listOf(
            AttendanceSlot(cId, "2026-05-05", 840, 895, false),
            AttendanceSlot(cId, "2026-05-05", 540, 595, true),
            AttendanceSlot(cId, "2026-05-06", 600, 710, true),
            AttendanceSlot(cId, "2026-04-30", 540, 595, false),
            AttendanceSlot(cId, "not-a-date", 540, 595, true),
        )
        val grouped = groupCourseSlotsByDate(slots)
        assertEquals(3, grouped.size)

        val may5 = requireNotNull(grouped[LocalDate.of(2026, 5, 5)])
        assertEquals(DayAttendanceStatus.MIXED, may5.status)
        assertEquals(1, may5.presentCount)
        assertEquals(1, may5.absentCount)
        assertEquals(listOf(540, 840), may5.slots.map { it.startMinute })

        assertEquals(DayAttendanceStatus.ALL_PRESENT, grouped[LocalDate.of(2026, 5, 6)]?.status)
        assertEquals(DayAttendanceStatus.ALL_ABSENT, grouped[LocalDate.of(2026, 4, 30)]?.status)
        assertEquals(LocalDate.of(2026, 5, 6), initialCourseCalendarDate(grouped, LocalDate.of(2026, 12, 14)))
        assertEquals(LocalDate.of(2026, 12, 14), initialCourseCalendarDate(emptyMap(), LocalDate.of(2026, 12, 14)))

        assertEquals(2 to 1, monthAttendanceCounts(grouped, YearMonth.of(2026, 5)))
        assertEquals(0 to 1, monthAttendanceCounts(grouped, YearMonth.of(2026, 4)))
    }

    @Test
    fun filterAvailabilityAndDualBenchmarkInsightsBehavePredictably() {
        val otherOnly = listOf(
            CourseSnapshot(course("C1", CourseType.OTHER, 14, 6, 20, 70.0)),
            CourseSnapshot(course("C2", CourseType.OTHER, 17, 3, 20, 85.0)),
        )
        assertEquals(
            listOf(CoursesFilter.ALL, CoursesFilter.BELOW_TARGET, CoursesFilter.BELOW_75),
            availableCoursesFilters(otherOnly),
        )
        assertEquals(
            listOf(CoursesFilter.ALL, CoursesFilter.BELOW_TARGET),
            availableCoursesFilters(otherOnly, 75),
        )

        val typed = listOf(
            CourseSnapshot(course("T1", CourseType.THEORY, 14, 6, 20, 70.0)),
            CourseSnapshot(course("L1", CourseType.LAB, 8, 2, 10, 82.5, equalWeight = false)),
            CourseSnapshot(course("O1", CourseType.OTHER, 18, 2, 20, 90.0)),
        )
        assertEquals(
            listOf(CoursesFilter.ALL, CoursesFilter.BELOW_TARGET, CoursesFilter.BELOW_75, CoursesFilter.THEORY, CoursesFilter.LAB),
            availableCoursesFilters(typed),
        )
        assertEquals(listOf("T1", "L1"), filterCourses(typed, CoursesFilter.BELOW_TARGET).map { it.course.code })
        assertEquals(listOf("T1"), filterCourses(typed, CoursesFilter.BELOW_75).map { it.course.code })
        assertEquals(listOf("T1"), filterCourses(typed, CoursesFilter.THEORY).map { it.course.code })
        assertEquals(listOf("L1"), filterCourses(typed, CoursesFilter.LAB).map { it.course.code })

        val insightBelow75 = courseRowInsightText(typed[0].course)
        assertEquals("Attend 20 to reach 85%", insightBelow75)
        val insightUnknownLab = courseRowInsightText(typed[1].course)
        assertEquals("Attend 4 to reach 85% (est.)", insightUnknownLab)
        assertFalse(insightUnknownLab.contains("weights unknown"))
        assertFalse(insightUnknownLab.lowercase().contains("eligible"))
    }

    @Test
    fun insightUsesSelectedTargetForBothAllowanceAndRecovery() {
        val row = course("CS", present = 16, absent = 4, conducted = 20)
        assertEquals("Can miss 12 for 50%", courseRowInsightText(row.copy(threshold = 50.0)))
        assertEquals("Can miss 1 for 75%", courseRowInsightText(row.copy(threshold = 75.0)))
        assertEquals("Attend 20 to reach 90%", courseRowInsightText(row.copy(threshold = 90.0)))
        assertEquals("Cannot reach 100% with existing absences", courseRowInsightText(row.copy(threshold = 100.0)))
        assertEquals("Can miss 0 for 100%", courseRowInsightText(row.copy(present = 20, absent = 0, threshold = 100.0)))
    }

    @Test
    fun attendanceInsightUsesOneActionAtExactBenchmarkBoundaries() {
        assertEquals(
            "Attend 20 to reach 85%",
            courseRowInsightText(course("B70", present = 14, absent = 6, conducted = 20)),
        )
        assertEquals(
            "Attend 3 to reach 85%",
            courseRowInsightText(course("B75", present = 3, absent = 1, conducted = 4)),
        )
        assertEquals(
            "Attend 7 to reach 85%",
            courseRowInsightText(course("B80", present = 16, absent = 4, conducted = 20)),
        )
        assertEquals(
            "Attend 7 to reach 85%",
            courseRowInsightText(course("B84", present = 84, absent = 16, conducted = 100)),
        )
        assertEquals(
            "Can miss 0 for 85%",
            courseRowInsightText(course("B85", present = 17, absent = 3, conducted = 20)),
        )
        assertEquals(
            "Can miss 1 for 85%",
            courseRowInsightText(course("B89", present = 33, absent = 4, conducted = 37)),
        )
        assertEquals(
            "Can miss 3 for 85%",
            courseRowInsightText(course("B100", present = 20, absent = 0, conducted = 20)),
        )
        assertEquals(
            "Attend 57 to reach 85%",
            courseRowInsightText(course("ZERO", present = 0, absent = 10, conducted = 10)),
        )
    }

    @Test
    fun attendanceInsightMarksCountEstimatesAndNeverClaimsUnsafeCanMiss() {
        val mismatchLab = course(
            "CSL303",
            type = CourseType.LAB,
            present = 8,
            absent = 2,
            conducted = 10,
            reportedPercent = 82.5,
            equalWeight = false,
        )
        assertEquals("Attend 4 to reach 85% (est.)", courseRowInsightText(mismatchLab))

        // Portal percentage is >=85% while unconfirmed counts are below 85%: never say "Can miss".
        val portalAhead = course(
            "MISMATCH",
            present = 16,
            absent = 4,
            conducted = 20,
            reportedPercent = 90.0,
            equalWeight = false,
        )
        assertEquals("Attend 7 to reach 85% (est.)", courseRowInsightText(portalAhead))

        assertEquals(
            "Check attendance counts",
            courseRowInsightText(portalAhead.copy(present = 19, absent = 1, reportedPercent = 79.0)),
        )

        val unknownWeightsBelow = course(
            "UNK75",
            present = 5,
            absent = 5,
            conducted = 10,
            reportedPercent = null,
            equalWeight = false,
        )
        assertEquals("Attend 24 to reach 85% (est.)", courseRowInsightText(unknownWeightsBelow))

        val unknownWeightsAt85 = course(
            "UNK85",
            present = 17,
            absent = 3,
            conducted = 20,
            reportedPercent = null,
            equalWeight = false,
        )
        assertEquals("Can miss 0 for 85% (est.)", courseRowInsightText(unknownWeightsAt85))

        val unknownWeightsAbove = course(
            "UNK92",
            present = 34,
            absent = 3,
            conducted = 37,
            reportedPercent = null,
            equalWeight = false,
        )
        assertEquals("Can miss 3 for 85% (est.)", courseRowInsightText(unknownWeightsAbove))
    }

    @Test
    fun attendanceInsightFallsBackSafelyWhenCountsCannotDriveMath() {
        assertEquals(
            "Counts unavailable · target 85%",
            courseRowInsightText(course("MISS", present = null, conducted = 10, reportedPercent = 80.0)),
        )
        assertEquals(
            "Counts unavailable · target 90%",
            courseRowInsightText(
                course("MISS90", present = null, conducted = 10, reportedPercent = 80.0, threshold = 90.0),
            ),
        )
        assertEquals(
            "Attendance unavailable",
            courseRowInsightText(course("NONE")),
        )
        assertEquals(
            "Counts do not match · open for details",
            courseRowInsightText(course("BAD", present = 8, absent = 3, conducted = 10)),
        )
        assertEquals(
            "No classes conducted yet",
            courseRowInsightText(course("NONE0", conducted = 0)),
        )

        // Partial slot history with contradictory stored counts cannot estimate safely.
        val today = LocalDate.of(2026, 12, 14)
        val badId = courseKey(profileId, "BADPART")
        val badSnapshot = CourseSnapshot(
            course = course(
                "BADPART",
                present = 8,
                absent = 3,
                conducted = 10,
                reportedPercent = 80.0,
                equalWeight = false,
            ),
            slots = listOf(
                AttendanceSlot(badId, "2026-12-10", 540, 600, true),
                AttendanceSlot(badId, "2026-12-18", 540, 600, true),
            ),
        )
        val badPartition = badSnapshot.partitionAttendance(today)
        assertEquals(AttendanceEligibilityReason.UNKNOWN_WEIGHTS, badPartition.throughTodayEligibility)
        assertEquals("Counts do not match · open for details", courseRowInsightText(badPartition))
    }
}
