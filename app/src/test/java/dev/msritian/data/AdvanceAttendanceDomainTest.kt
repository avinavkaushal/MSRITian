package dev.msritian.data

import dev.msritian.ui.courseCountsSummary
import dev.msritian.ui.courseRowInsightText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

class AdvanceAttendanceDomainTest {
    private val profileId = "portal-0123456789abcdef0123456789abcdef-6"

    private fun slot(
        courseId: String,
        date: LocalDate,
        startMinute: Int,
        endMinute: Int,
        present: Boolean,
    ) = AttendanceSlot(
        courseId = courseId,
        date = date.toString(),
        startMinute = startMinute,
        endMinute = endMinute,
        present = present,
    )

    @Test
    fun partitionAttendanceSeparatesAdvanceSlotsAndDrivesThroughTodayCalculations() {
        val today = LocalDate.of(2026, 12, 14)
        val cid = courseKey(profileId, "CS601")
        val slots = listOf(
            slot(cid, LocalDate.of(2026, 12, 1), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 3), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 5), 540, 600, false),
            slot(cid, LocalDate.of(2026, 12, 8), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 10), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 12), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 14), 540, 600, true),
            // Advance entries: 2 future dates, including 2 sessions on the same future date (1 present, 1 absent)
            slot(cid, LocalDate.of(2026, 12, 16), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 18), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 18), 600, 660, false),
        )
        // Portal full totals: 8/10 present, 2 absent, 10 conducted, reportedPercent = 80.0
        val course = Course(
            id = cid,
            profileId = profileId,
            code = "CS601",
            name = "Synthetic Compilers",
            type = CourseType.THEORY,
            present = 8,
            absent = 2,
            conducted = 10,
            reportedPercent = 80.0,
            threshold = 85.0,
            equalWeight = false,
            finalCie = 42.0,
            maxCie = 50.0,
        )
        val snapshot = CourseSnapshot(course = course, slots = slots)
        val partition = snapshot.partitionAttendance(today)

        // Portal full recorded totals & published percentage stay intact
        assertEquals(8, partition.portalCourse.present)
        assertEquals(2, partition.portalCourse.absent)
        assertEquals(10, partition.portalCourse.conducted)
        assertEquals(80.0, partition.portalCourse.reportedPercent!!, 0.0)
        assertEquals(42.0, partition.portalCourse.finalCie!!, 0.0)

        // Through-today summary uses elapsed slots only (6 present, 1 absent, 7 conducted = 85.71%)
        assertEquals(6, partition.throughTodayCourse.present)
        assertEquals(1, partition.throughTodayCourse.absent)
        assertEquals(7, partition.throughTodayCourse.conducted)
        // Authoritative published portal percentage is never overwritten
        assertEquals(80.0, partition.throughTodayCourse.reportedPercent!!, 0.0)
        assertEquals(AttendanceEligibilityReason.COMPATIBLE, partition.throughTodayEligibility)

        // Advance entries tracked separately with exact breakdown
        assertTrue(partition.hasAdvanceEntries)
        assertEquals(3, partition.advanceCount)
        assertEquals(2, partition.advancePresentCount)
        assertEquals(1, partition.advanceAbsentCount)
        assertEquals(7, partition.elapsedSlots.size)

        // Equal-weight calculations use elapsed 6/7 (not portal 8/10)
        val stats85 = requireNotNull(partition.targetStats(85.0))
        assertEquals(6, stats85.present)
        assertEquals(7, stats85.conducted)
        assertTrue(stats85.meetsTarget) // 6/7 = 85.71% >= 85%
        assertEquals(0, stats85.consecutiveCanMiss) // 6/8 = 75% < 85%

        // Classes needed uses reportedPercent vs threshold check, while targetStats uses elapsed 6/7
        assertEquals("6/7 attended · 1 absent · 3 in advance", courseCountsSummary(partition))
        assertEquals("Can miss 0 for 85%", courseRowInsightText(partition))

        // Offline date rollover on 2026-12-16 folds Dec 16 into elapsed without double counting
        val rolled16 = snapshot.partitionAttendance(LocalDate.of(2026, 12, 16))
        assertEquals(7, rolled16.throughTodayCourse.present)
        assertEquals(1, rolled16.throughTodayCourse.absent)
        assertEquals(8, rolled16.throughTodayCourse.conducted)
        assertEquals(2, rolled16.advanceCount)
        assertEquals(1, rolled16.advancePresentCount)
        assertEquals(1, rolled16.advanceAbsentCount)
        assertEquals(80.0, rolled16.throughTodayCourse.reportedPercent!!, 0.0)

        // Offline rollover past all future dates makes through-today match portal verbatim
        val rolledEnd = snapshot.partitionAttendance(LocalDate.of(2026, 12, 20))
        assertFalse(rolledEnd.hasAdvanceEntries)
        assertEquals(course, rolledEnd.throughTodayCourse)
        assertEquals(10, rolledEnd.elapsedSlots.size)
        assertEquals(0, rolledEnd.advanceCount)
    }

    @Test
    fun allFutureCourseIsNeverTreatedAsAlreadyConductedUntilDateArrives() {
        val today = LocalDate.of(2026, 12, 14)
        val cid = courseKey(profileId, "CSL602")
        val slots = listOf(
            slot(cid, LocalDate.of(2026, 12, 18), 600, 720, true),
            slot(cid, LocalDate.of(2026, 12, 20), 600, 720, true),
        )
        val course = Course(
            id = cid,
            profileId = profileId,
            code = "CSL602",
            name = "Synthetic Future Lab",
            type = CourseType.LAB,
            present = 2,
            absent = 0,
            conducted = 2,
            reportedPercent = 100.0,
            threshold = 85.0,
            equalWeight = false,
            finalCie = 0.0,
            maxCie = 20.0,
        )
        val snapshot = CourseSnapshot(course = course, slots = slots)
        val before = snapshot.partitionAttendance(today)

        assertEquals(0, before.throughTodayCourse.present)
        assertEquals(0, before.throughTodayCourse.absent)
        assertEquals(0, before.throughTodayCourse.conducted)
        assertEquals(100.0, before.throughTodayCourse.reportedPercent!!, 0.0)
        assertEquals(AttendanceEligibilityReason.ZERO_CONDUCTED, before.throughTodayEligibility)
        assertNull(before.targetStats(85.0))
        assertEquals(2, before.advanceCount)
        assertEquals("0 conducted through today · 2 in advance", courseCountsSummary(before))
        assertEquals("No classes conducted through today (2 in advance)", courseRowInsightText(before))
        // Portal full totals and published 0.0 CIE remain preserved
        assertEquals(2, before.portalCourse.conducted)
        assertEquals(0.0, before.portalCourse.finalCie!!, 0.0)

        // When calendar reaches 2026-12-18 offline, exactly one slot becomes elapsed
        val mid = snapshot.partitionAttendance(LocalDate.of(2026, 12, 18))
        assertEquals(1, mid.throughTodayCourse.present)
        assertEquals(1, mid.throughTodayCourse.conducted)
        assertEquals(1, mid.advanceCount)
        assertEquals(AttendanceEligibilityReason.COMPATIBLE, mid.throughTodayEligibility)
        assertNotNull(mid.targetStats(85.0))

        // Overall summary excludes 0-conducted all-future sessions from aggregate denominator
        val summaryBefore = computeOverallAttendanceSummary(listOf(snapshot), today)
        assertNull(summaryBefore.overallPercent)
        assertEquals(0, summaryBefore.compatibleCourseCount)
        assertEquals(0, summaryBefore.compatibleConducted)

        val summaryMid = computeOverallAttendanceSummary(listOf(snapshot), LocalDate.of(2026, 12, 18))
        assertEquals(100.0, summaryMid.overallPercent!!, 1e-6)
        assertEquals(1, summaryMid.compatiblePresent)
        assertEquals(1, summaryMid.compatibleConducted)
    }

    @Test
    fun overallSummaryUsesElapsedSlotsOnlyAndPreservesNullsZeroesAndMismatch() {
        val today = LocalDate.of(2026, 12, 14)

        val c1 = courseKey(profileId, "CS601")
        // 3 elapsed present, 1 elapsed absent, 1 future present -> portal 4/5 = 80%, elapsed = 3/4
        val s1 = CourseSnapshot(
            course = Course(
                id = c1,
                profileId = profileId,
                code = "CS601",
                name = "Course 1",
                type = CourseType.THEORY,
                present = 4,
                absent = 1,
                conducted = 5,
                reportedPercent = 80.0,
                threshold = 85.0,
                equalWeight = false,
            ),
            slots = listOf(
                slot(c1, LocalDate.of(2026, 12, 10), 540, 600, true),
                slot(c1, LocalDate.of(2026, 12, 11), 540, 600, true),
                slot(c1, LocalDate.of(2026, 12, 12), 540, 600, true),
                slot(c1, LocalDate.of(2026, 12, 13), 540, 600, false),
                slot(c1, LocalDate.of(2026, 12, 16), 540, 600, true),
            ),
        )

        val c2 = courseKey(profileId, "CS602")
        // Published zero attendance: 0/2 = 0.0%
        val s2 = CourseSnapshot(
            course = Course(
                id = c2,
                profileId = profileId,
                code = "CS602",
                name = "Zero Course",
                type = CourseType.THEORY,
                present = 0,
                absent = 2,
                conducted = 2,
                reportedPercent = 0.0,
                threshold = 75.0,
                equalWeight = false,
            ),
            slots = listOf(
                slot(c2, LocalDate.of(2026, 12, 11), 540, 600, false),
                slot(c2, LocalDate.of(2026, 12, 12), 540, 600, false),
            ),
        )

        val c3 = courseKey(profileId, "CS603")
        // All-null counts and percent preserved
        val s3 = CourseSnapshot(
            course = Course(
                id = c3,
                profileId = profileId,
                code = "CS603",
                name = "Pending Course",
                type = CourseType.THEORY,
                present = null,
                absent = null,
                conducted = null,
                reportedPercent = null,
                threshold = 85.0,
                equalWeight = false,
            ),
            slots = listOf(slot(c3, LocalDate.of(2026, 12, 19), 540, 600, true)),
        )

        val c4 = courseKey(profileId, "CS604")
        // Unequal weights on portal even with future slots remains mismatched / excluded
        val s4 = CourseSnapshot(
            course = Course(
                id = c4,
                profileId = profileId,
                code = "CS604",
                name = "Weighted Lab",
                type = CourseType.LAB,
                present = 2,
                absent = 1,
                conducted = 3,
                reportedPercent = 80.0,
                threshold = 85.0,
                equalWeight = false,
            ),
            slots = listOf(
                slot(c4, LocalDate.of(2026, 12, 10), 540, 600, true),
                slot(c4, LocalDate.of(2026, 12, 11), 540, 600, false),
                slot(c4, LocalDate.of(2026, 12, 18), 540, 600, true),
            ),
        )

        val p4 = s4.partitionAttendance(today)
        assertEquals(AttendanceEligibilityReason.REPORTED_COUNT_MISMATCH, p4.throughTodayEligibility)
        assertNull(p4.targetStats(85.0))

        val summary = computeOverallAttendanceSummary(listOf(s1, s2, s3, s4), today)
        assertEquals(2, summary.compatibleCourseCount)
        assertEquals(3, summary.compatiblePresent) // CS601 (3) + CS602 (0)
        assertEquals(6, summary.compatibleConducted) // CS601 (4) + CS602 (2)
        assertEquals(50.0, summary.overallPercent!!, 1e-6)
        assertEquals(1, summary.missingAttendanceCount) // CS603
        assertEquals(1, summary.incompatibleCountCourseCount) // CS604
        assertEquals(listOf("CS601", "CS602", "CS604"), summary.belowTargetCourses.map { it.code })
    }

    @Test
    fun monthAttendanceSummarySeparatesElapsedAndAdvanceEntriesAcrossRollover() {
        val cid = courseKey(profileId, "CS605")
        val slots = listOf(
            slot(cid, LocalDate.of(2026, 12, 10), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 12), 540, 600, false),
            slot(cid, LocalDate.of(2026, 12, 16), 540, 600, true),
            slot(cid, LocalDate.of(2026, 12, 16), 600, 660, false),
        )
        val grouped = groupCourseSlotsByDate(slots)
        val month = YearMonth.of(2026, 12)
        val today = LocalDate.of(2026, 12, 14)

        assertFalse(grouped.getValue(LocalDate.of(2026, 12, 12)).isAdvance(today))
        assertTrue(grouped.getValue(LocalDate.of(2026, 12, 16)).isAdvance(today))

        val before = monthAttendanceSummary(grouped, month, today)
        assertEquals(1, before.elapsedPresent)
        assertEquals(1, before.elapsedAbsent)
        assertEquals(2, before.advanceCount)
        assertEquals(1, before.advancePresent)
        assertEquals(1, before.advanceAbsent)

        val after = monthAttendanceSummary(grouped, month, LocalDate.of(2026, 12, 16))
        assertEquals(2, after.elapsedPresent)
        assertEquals(2, after.elapsedAbsent)
        assertEquals(0, after.advanceCount)
        assertEquals(0, after.advancePresent)
        assertEquals(0, after.advanceAbsent)
    }

    @Test
    fun simulationBaselinePreservesFutureDateExclusionsAndPortalTotals() {
        val today = LocalDate.of(2026, 12, 14)

        val labId = courseKey(profileId, "CSL604")
        val weightedLabWithAdvance = CourseSnapshot(
            course = Course(
                id = labId,
                profileId = profileId,
                code = "CSL604",
                name = "Weighted Lab",
                type = CourseType.LAB,
                present = 2,
                absent = 1,
                conducted = 3,
                reportedPercent = 80.0,
                threshold = 85.0,
                equalWeight = false,
            ),
            slots = listOf(
                slot(labId, LocalDate.of(2026, 12, 10), 540, 600, true),
                slot(labId, LocalDate.of(2026, 12, 11), 540, 600, false),
                slot(labId, LocalDate.of(2026, 12, 18), 540, 600, true),
            ),
        )
        val labBaseline = weightedLabWithAdvance.partitionAttendance(today).simulationBaseline()
        assertEquals(SimulationBaselineMode.COUNT_ESTIMATE, labBaseline.mode)
        assertEquals(1, labBaseline.present)
        assertEquals(2, labBaseline.conducted)
        assertEquals(50.0, labBaseline.countPercent!!, 1e-6)
        assertEquals(80.0, labBaseline.reportedPercent!!, 1e-6)
        assertEquals(1, labBaseline.advanceCount)

        // All-future course stays 0/0 until dates arrive while allowing future-only what-if
        val futureId = courseKey(profileId, "CSL602")
        val allFuture = CourseSnapshot(
            course = Course(
                id = futureId,
                profileId = profileId,
                code = "CSL602",
                name = "Future Lab",
                type = CourseType.LAB,
                present = 2,
                absent = 0,
                conducted = 2,
                reportedPercent = 100.0,
                threshold = 85.0,
                equalWeight = false,
            ),
            slots = listOf(
                slot(futureId, LocalDate.of(2026, 12, 18), 600, 720, true),
                slot(futureId, LocalDate.of(2026, 12, 20), 600, 720, true),
            ),
        )
        val futureBaseline = allFuture.partitionAttendance(today).simulationBaseline()
        assertEquals(SimulationBaselineMode.ZERO_CONDUCTED, futureBaseline.mode)
        assertEquals(0, futureBaseline.present)
        assertEquals(0, futureBaseline.conducted)
        assertEquals(2, futureBaseline.advanceCount)
        assertEquals(100.0, futureBaseline.reportedPercent!!, 1e-6)

        // Contradictory counts with partial slot history & advance slot still require manual counts
        val badId = courseKey(profileId, "BAD609")
        val badPartial = CourseSnapshot(
            course = Course(
                id = badId,
                profileId = profileId,
                code = "BAD609",
                name = "Conflicting Course",
                type = CourseType.THEORY,
                present = 8,
                absent = 3,
                conducted = 10,
                reportedPercent = 80.0,
            ),
            slots = listOf(
                slot(badId, LocalDate.of(2026, 12, 10), 540, 600, true),
                slot(badId, LocalDate.of(2026, 12, 18), 540, 600, true),
            ),
        )
        val badBaseline = badPartial.partitionAttendance(today).simulationBaseline()
        assertEquals(SimulationBaselineMode.REQUIRES_MANUAL_COUNTS, badBaseline.mode)
        assertNull(badBaseline.present)
        assertNull(badBaseline.conducted)
    }

    private fun assertNotNull(value: Any?) {
        org.junit.Assert.assertNotNull(value)
    }
}
