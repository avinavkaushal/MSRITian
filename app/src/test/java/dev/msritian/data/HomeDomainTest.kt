package dev.msritian.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

class HomeDomainTest {
    private val profileId = "portal-0123456789abcdef0123456789abcdef-4"

    @Test
    fun overallAttendanceUsesCompatibleCountsDistinguishesMissingAndUsesPerCourseThreshold() {
        val theory = Course(
            id = courseKey(profileId, "CS301"),
            profileId = profileId,
            code = "CS301",
            name = "Data Structures",
            type = CourseType.THEORY,
            present = 33,
            absent = 4,
            conducted = 37,
            reportedPercent = 89.19,
            threshold = 85.0,
            equalWeight = true,
        )
        val conflictingLab = Course(
            id = courseKey(profileId, "CSL302"),
            profileId = profileId,
            code = "CSL302",
            name = "Systems Lab",
            type = CourseType.LAB,
            present = 8,
            absent = 2,
            conducted = 10,
            reportedPercent = 82.5,
            threshold = 85.0,
            equalWeight = false,
        )
        val missingCourse = Course(
            id = courseKey(profileId, "HS303"),
            profileId = profileId,
            code = "HS303",
            name = "Seminar",
            type = CourseType.OTHER,
            conducted = 0,
            threshold = 85.0,
        )

        val summary = computeOverallAttendanceSummary(listOf(theory, conflictingLab, missingCourse))
        assertEquals(100.0 * 33 / 37, summary.overallPercent!!, 0.0001)
        assertEquals(33, summary.compatiblePresent)
        assertEquals(37, summary.compatibleConducted)
        assertEquals(1, summary.compatibleCourseCount)
        assertEquals(3, summary.totalCourseCount)
        assertEquals(2, summary.coursesWithAttendanceCount)
        assertEquals(1, summary.missingAttendanceCount)
        assertEquals(1, summary.incompatibleCountCourseCount)
        assertEquals(1, summary.belowTargetCount)
        assertEquals(listOf("CSL302"), summary.belowTargetCourses.map { it.code })
    }

    @Test
    fun portalImportedEqualCountCoursesPoolWhileMismatchedExclude() {
        val portalTheory = Course(
            id = courseKey(profileId, "CS401"),
            profileId = profileId,
            code = "CS401",
            name = "Algorithms",
            type = CourseType.OTHER,
            present = 27,
            absent = 3,
            conducted = 30,
            reportedPercent = 90.0,
            threshold = 85.0,
            equalWeight = false,
        )
        val portalElective = Course(
            id = courseKey(profileId, "CS402"),
            profileId = profileId,
            code = "CS402",
            name = "Networks",
            type = CourseType.OTHER,
            present = 17,
            absent = 3,
            conducted = 20,
            reportedPercent = 85.0,
            threshold = 85.0,
            equalWeight = false,
        )
        val mismatched = Course(
            id = courseKey(profileId, "CS403"),
            profileId = profileId,
            code = "CS403",
            name = "Sample",
            type = CourseType.OTHER,
            present = 1,
            absent = 1,
            conducted = 2,
            reportedPercent = 89.5,
            threshold = 85.0,
            equalWeight = false,
        )

        val summary = computeOverallAttendanceSummary(listOf(portalTheory, portalElective, mismatched))
        assertEquals(88.0, summary.overallPercent!!, 0.0001) // (27 + 17) / (30 + 20)
        assertEquals(2, summary.compatibleCourseCount)
        assertEquals(3, summary.totalCourseCount)
        assertEquals(0, summary.belowTargetCount)
        assertEquals(0, summary.missingAttendanceCount)
    }

    @Test
    fun allMissingAttendanceReturnsNullOverallAndNullBelowTarget() {
        val unknownWeightWithoutPercent = Course(
            id = courseKey(profileId, "CS301"),
            profileId = profileId,
            code = "CS301",
            name = "Theory",
            type = CourseType.THEORY,
            present = 5,
            absent = 5,
            conducted = 10,
            reportedPercent = null,
            equalWeight = false,
        )
        val zeroConducted = Course(
            id = courseKey(profileId, "HS303"),
            profileId = profileId,
            code = "HS303",
            name = "Seminar",
            type = CourseType.OTHER,
            conducted = 0,
        )

        val summary = computeOverallAttendanceSummary(listOf(unknownWeightWithoutPercent, zeroConducted))
        assertNull(summary.overallPercent)
        assertNull(summary.belowTargetCount)
        assertEquals(0, summary.coursesWithAttendanceCount)
        assertEquals(2, summary.missingAttendanceCount)
    }

    @Test
    fun perCourseThresholdsAndRecoveryCalculationsRespectCompatibility() {
        val customLowerThreshold = Course(
            id = courseKey(profileId, "CS1"),
            profileId = profileId,
            code = "CS1",
            name = "Course 1",
            type = CourseType.THEORY,
            present = 16,
            absent = 4,
            conducted = 20,
            reportedPercent = 80.0,
            threshold = 75.0,
            equalWeight = true,
        )
        val customHigherThreshold = Course(
            id = courseKey(profileId, "CS2"),
            profileId = profileId,
            code = "CS2",
            name = "Course 2",
            type = CourseType.THEORY,
            present = 16,
            absent = 4,
            conducted = 20,
            reportedPercent = 80.0,
            threshold = 85.0,
            equalWeight = true,
        )
        val exactBoundary = Course(
            id = courseKey(profileId, "CS3"),
            profileId = profileId,
            code = "CS3",
            name = "Course 3",
            type = CourseType.THEORY,
            present = 17,
            absent = 3,
            conducted = 20,
            reportedPercent = 85.0,
            threshold = 85.0,
            equalWeight = true,
        )
        val unknownWeightBelow = Course(
            id = courseKey(profileId, "CS4"),
            profileId = profileId,
            code = "CS4",
            name = "Lab",
            type = CourseType.LAB,
            present = 8,
            absent = 2,
            conducted = 10,
            reportedPercent = 82.5,
            threshold = 85.0,
            equalWeight = false,
        )
        val hundredTarget = Course(
            id = courseKey(profileId, "CS5"),
            profileId = profileId,
            code = "CS5",
            name = "Strict",
            type = CourseType.THEORY,
            present = 9,
            absent = 1,
            conducted = 10,
            reportedPercent = 90.0,
            threshold = 100.0,
            equalWeight = true,
        )

        val summary = computeOverallAttendanceSummary(
            listOf(customLowerThreshold, customHigherThreshold, exactBoundary, unknownWeightBelow, hundredTarget),
        )
        assertEquals(listOf("CS2", "CS4", "CS5"), summary.belowTargetCourses.map { it.code })
        assertEquals(3, summary.belowTargetCount)

        assertNull(classesNeededToReachTarget(customLowerThreshold))
        assertEquals(7, classesNeededToReachTarget(customHigherThreshold))
        assertNull(classesNeededToReachTarget(exactBoundary))
        assertNull(classesNeededToReachTarget(unknownWeightBelow))
        assertNull(classesNeededToReachTarget(hundredTarget))
    }

    @Test
    fun timetableValidationTimeParsingAndOverlapDetection() {
        assertEquals(540, parseTimeInput("09:00"))
        assertEquals(540, parseTimeInput("9:00 AM"))
        assertEquals(840, parseTimeInput("2:00 pm"))
        assertEquals(0, parseTimeInput("12:00 AM"))
        assertEquals(720, parseTimeInput("12:00 PM"))
        assertNull(parseTimeInput("24:00", allow2400 = false))
        assertEquals(1440, parseTimeInput("24:00", allow2400 = true))
        assertNull(parseTimeInput("25:00", allow2400 = true))
        assertNull(parseTimeInput("09:60"))
        assertNull(parseTimeInput("not-a-time"))

        assertNull(normalizeTimetableRoom("   "))
        assertEquals("DES 302", normalizeTimetableRoom("  DES   302  "))

        assertTrue(runCatching { validateTimetableFields(0, 540, 595, null) }.isFailure)
        assertTrue(runCatching { validateTimetableFields(8, 540, 595, null) }.isFailure)
        assertTrue(runCatching { validateTimetableFields(1, 595, 595, null) }.isFailure)
        assertTrue(runCatching { validateTimetableFields(1, 600, 595, null) }.isFailure)
        assertTrue(runCatching { validateTimetableFields(1, 540, 1441, null) }.isFailure)
        assertTrue(runCatching { validateTimetableFields(1, 540, 595, "R".repeat(41)) }.isFailure)
        assertTrue(runCatching { validateTimetableFields(1, 540, 595, "Lab\u0007") }.isFailure)

        val existing = listOf(
            TimetableEntry("e1", profileId, courseKey(profileId, "CS301"), 1, 540, 595, "DES 101"),
            TimetableEntry("e2", profileId, courseKey(profileId, "CSL302"), 2, 600, 710, "Lab 2"),
            TimetableEntry("other", "portal-other-4", courseKey("portal-other-4", "CS301"), 1, 540, 595),
        )

        // Exact back-to-back allowed
        val backToBack = TimetableEntry("new", profileId, courseKey(profileId, "HS303"), 1, 595, 650)
        assertNull(findTimetableOverlap(backToBack, existing))

        // Partial overlap rejected
        val partial = TimetableEntry("new", profileId, courseKey(profileId, "HS303"), 1, 580, 630)
        assertNotNull(findTimetableOverlap(partial, existing))

        // Same entry edited does not conflict with itself
        val selfEdit = TimetableEntry("e1", profileId, courseKey(profileId, "CS301"), 1, 545, 600)
        assertNull(findTimetableOverlap(selfEdit, existing))

        // Same slot on different weekday allowed
        val otherDay = TimetableEntry("new", profileId, courseKey(profileId, "HS303"), 3, 540, 595)
        assertNull(findTimetableOverlap(otherDay, existing))
    }

    @Test
    fun timelineStatusesReflectPastInProgressNextAndUpcomingAcrossDates() {
        val c1 = Course(courseKey(profileId, "CS301"), profileId, "CS301", "Systems", CourseType.THEORY)
        val c2 = Course(courseKey(profileId, "CSL302"), profileId, "CSL302", "Lab", CourseType.LAB)
        val c3 = Course(courseKey(profileId, "HS303"), profileId, "HS303", "Seminar", CourseType.OTHER)
        val coursesById = listOf(c1, c2, c3).associateBy { it.id }

        val entries = listOf(
            TimetableEntry("a", profileId, c1.id, 1, 540, 595, "DES 101"),  // 09:00-09:55
            TimetableEntry("b", profileId, c2.id, 1, 600, 655, "Lab 1"),    // 10:00-10:55
            TimetableEntry("c", profileId, c3.id, 1, 675, 730, null),       // 11:15-12:10
            TimetableEntry("d", profileId, c1.id, 1, 840, 895, "DES 102"),  // 14:00-14:55
            TimetableEntry("orphan", profileId, "missing-course", 1, 900, 955),
        )

        val monday = LocalDate.of(2026, 12, 14) // Monday
        val atTen = LocalDateTime.of(2026, 12, 14, 10, 0)
        val todayTimeline = buildDayTimeline(monday, atTen, entries, coursesById)
        assertEquals(4, todayTimeline.size)
        assertEquals(
            listOf(TimelineStatus.PAST, TimelineStatus.IN_PROGRESS, TimelineStatus.NEXT, TimelineStatus.UPCOMING),
            todayTimeline.map { it.status },
        )

        // At exact end minute of b (10:55), b becomes PAST and c becomes NEXT
        val atTenFiftyFive = LocalDateTime.of(2026, 12, 14, 10, 55)
        assertEquals(
            listOf(TimelineStatus.PAST, TimelineStatus.PAST, TimelineStatus.NEXT, TimelineStatus.UPCOMING),
            buildDayTimeline(monday, atTenFiftyFive, entries, coursesById).map { it.status },
        )

        // Past calendar date marks all entries PAST
        val pastMonday = LocalDate.of(2026, 12, 7)
        assertTrue(buildDayTimeline(pastMonday, atTen, entries, coursesById).all { it.status == TimelineStatus.PAST })

        // Future calendar date marks all entries UPCOMING
        val nextMonday = LocalDate.of(2026, 12, 21)
        assertTrue(buildDayTimeline(nextMonday, atTen, entries, coursesById).all { it.status == TimelineStatus.UPCOMING })
    }

    @Test
    fun calendarHelpersHandleYearBoundariesLeapYearsAndScheduledIndicators() {
        val dec30 = LocalDate.of(2026, 12, 30) // Wednesday
        val weekStart = weekStartFor(dec30)
        assertEquals(DayOfWeek.MONDAY, weekStart.dayOfWeek)
        assertEquals(LocalDate.of(2026, 12, 28), weekStart)
        val week = weekDates(weekStart)
        assertEquals(7, week.size)
        assertEquals(LocalDate.of(2027, 1, 3), week.last())

        val leapFeb = monthGridWeeks(YearMonth.of(2024, 2))
        assertEquals(29, leapFeb.flatten().filterNotNull().size)
        assertEquals(LocalDate.of(2024, 2, 29), leapFeb.flatten().filterNotNull().last())

        val feb2026 = monthGridWeeks(YearMonth.of(2026, 2))
        assertEquals(28, feb2026.flatten().filterNotNull().size)
        assertEquals(5, feb2026.size)

        val course = Course(courseKey(profileId, "CS301"), profileId, "CS301", "Systems", CourseType.THEORY)
        val coursesById = mapOf(course.id to course)
        val activeDays = scheduledWeekdays(
            listOf(
                TimetableEntry("1", profileId, course.id, 1, 540, 595),
                TimetableEntry("2", profileId, course.id, 4, 540, 595),
                TimetableEntry("3", profileId, "deleted-course", 5, 540, 595),
            ),
            coursesById,
        )
        assertEquals(setOf(1, 4), activeDays)
        assertFalse(5 in activeDays)
    }

    @Test
    fun dateScopedPortalEntriesDoNotRepeatWeeklyAndSupportParallelBatches() {
        val cs = Course(courseKey(profileId, "24CS31"), profileId, "24CS31", "Sample Course", CourseType.THEORY)
        val lab1 = Course(courseKey(profileId, "24CSL36"), profileId, "24CSL36", "Sample Lab 1", CourseType.LAB)
        val lab2 = Course(courseKey(profileId, "24CSL37"), profileId, "24CSL37", "Sample Lab 2", CourseType.LAB)
        val coursesById = listOf(cs, lab1, lab2).associateBy { it.id }

        val sep7 = LocalDate.of(2026, 9, 7) // Monday
        val sep14 = LocalDate.of(2026, 9, 14) // Next Monday (not imported)

        val portalMono = TimetableEntry(
            id = portalTimetableEntryId(profileId, "24CS31", 1, 540, 650, "2026-09-07", null),
            profileId = profileId,
            courseId = cs.id,
            dayOfWeek = 1,
            startMinute = 540,
            endMinute = 650,
            room = "ESB 204",
            source = EntrySource.PORTAL,
            date = "2026-09-07",
            batch = null,
        )
        val batch1 = TimetableEntry(
            id = portalTimetableEntryId(profileId, "24CSL36", 1, 675, 785, "2026-09-07", "BATCH 1"),
            profileId = profileId,
            courseId = lab1.id,
            dayOfWeek = 1,
            startMinute = 675,
            endMinute = 785,
            room = "LAB 101",
            source = EntrySource.PORTAL,
            date = "2026-09-07",
            batch = "BATCH 1",
        )
        val batch2 = TimetableEntry(
            id = portalTimetableEntryId(profileId, "24CSL37", 1, 675, 785, "2026-09-07", "BATCH 2"),
            profileId = profileId,
            courseId = lab2.id,
            dayOfWeek = 1,
            startMinute = 675,
            endMinute = 785,
            room = "LAB 102",
            source = EntrySource.PORTAL,
            date = "2026-09-07",
            batch = "BATCH 2",
        )
        val manualWeekly = TimetableEntry(
            id = "manual-weekly",
            profileId = profileId,
            courseId = cs.id,
            dayOfWeek = 1,
            startMinute = 840,
            endMinute = 895,
            source = EntrySource.MANUAL,
            date = null,
        )

        assertNotEquals(batch1.id, batch2.id)
        val all = listOf(portalMono, batch1, batch2, manualWeekly)
        val sep7Timeline = buildDayTimeline(sep7, LocalDateTime.of(2026, 9, 7, 8, 0), all, coursesById)
        assertEquals(4, sep7Timeline.size)

        // Next Monday only includes recurring MANUAL entry; PORTAL entries must not repeat indefinitely.
        val sep14Timeline = buildDayTimeline(sep14, LocalDateTime.of(2026, 9, 14, 8, 0), all, coursesById)
        assertEquals(listOf("manual-weekly"), sep14Timeline.map { it.entry.id })

        val manualWeekdays = scheduledWeekdays(all, coursesById)
        val portalDates = scheduledPortalDates(all, coursesById)
        assertEquals(setOf(1), manualWeekdays)
        assertEquals(setOf(sep7), portalDates)
        assertTrue(hasScheduledClassesOnDate(sep7, manualWeekdays, portalDates))
        assertTrue(hasScheduledClassesOnDate(sep14, manualWeekdays, portalDates))

        // Portal-only dataset only indicates exact portal dates
        val portalOnlyDates = scheduledPortalDates(listOf(portalMono), coursesById)
        val portalOnlyManualDays = scheduledWeekdays(listOf(portalMono), coursesById)
        assertTrue(portalOnlyManualDays.isEmpty())
        assertTrue(hasScheduledClassesOnDate(sep7, portalOnlyManualDays, portalOnlyDates))
        assertFalse(hasScheduledClassesOnDate(sep14, portalOnlyManualDays, portalOnlyDates))

        // Parallel portal batches with distinct batch labels do not overlap each other
        assertNull(findTimetableOverlap(batch2, listOf(batch1)))
        // Portal entry does not block saving a manual weekly slot
        assertNull(findTimetableOverlap(manualWeekly.copy(startMinute = 540, endMinute = 595), listOf(portalMono)))
    }

    @Test
    fun coeHolidayAndPortalScheduleFeedSmartIndexAndPauseClassesOnListedDateOnly() {
        val cs = Course(courseKey(profileId, "24CS31"), profileId, "24CS31", "Sample Course", CourseType.THEORY)
        val coursesById = mapOf(cs.id to cs)
        val monThisWeek = LocalDate.of(2026, 9, 7)
        val tueThisWeek = LocalDate.of(2026, 9, 8)
        val tueNextWeek = LocalDate.of(2026, 9, 15)

        val portalTue = TimetableEntry(
            id = portalTimetableEntryId(profileId, "24CS31", 2, 540, 650, tueThisWeek.toString(), null),
            profileId = profileId,
            courseId = cs.id,
            dayOfWeek = 2,
            startMinute = 540,
            endMinute = 650,
            room = "ESB 204",
            source = EntrySource.PORTAL,
            date = tueThisWeek.toString(),
        )
        val holidayEvt = PlanItem(
            profileId = profileId,
            id = portalPlanItemId("$profileId|holiday|2026-09-08"),
            kind = PlanKind.HOLIDAY,
            title = "Sample Holiday",
            date = tueThisWeek.toString(),
            source = EntrySource.PORTAL,
        )
        val examEvt = PlanItem(
            profileId = profileId,
            id = portalPlanItemId("$profileId|exam|2026-09-10"),
            kind = PlanKind.EXAM,
            title = "Minor-Exam I",
            date = "2026-09-10",
            source = EntrySource.PORTAL,
        )

        val index = buildSmartTimetableIndex(
            entries = listOf(portalTue),
            coursesById = coursesById,
            plans = listOf(holidayEvt, examEvt),
            overrides = emptyList(),
            profileId = profileId,
        )
        val holidayDay = resolveSmartDaySchedule(tueThisWeek, LocalDateTime.of(2026, 9, 8, 8, 0), index)
        assertTrue(holidayDay.isHoliday)
        assertTrue(holidayDay.activeClasses.isEmpty())
        assertEquals(listOf(portalTue.id), holidayDay.pausedForHoliday.map { it.entry.id })

        // Future non-imported week does not inherit dated portal entries
        val futureDay = resolveSmartDaySchedule(tueNextWeek, LocalDateTime.of(2026, 9, 8, 8, 0), index)
        assertFalse(futureDay.isHoliday)
        assertTrue(futureDay.activeClasses.isEmpty())
        assertFalse(index.hasActiveClasses(monThisWeek))
        assertFalse(index.hasActiveClasses(tueNextWeek))
        assertTrue(index.hasPendingPlans(tueThisWeek))
        assertTrue(index.hasPendingPlans(LocalDate.of(2026, 9, 10)))
    }
}
