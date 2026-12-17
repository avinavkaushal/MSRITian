package dev.msritian.data

import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test

class SmartTimetableTest {
    private val monday = LocalDate.of(2026, 9, 7)
    private val course = Course("course", "sample", "CS31", "Systems", CourseType.THEORY)
    private val weekly = TimetableEntry("weekly", "sample", course.id, 1, 540, 595)
    private val holiday = PlanItem("sample", "day", PlanKind.HOLIDAY, "Break", monday.toString())

    private fun index(
        changes: List<SmartTimetableOverride> = emptyList(),
        entries: List<TimetableEntry> = listOf(weekly),
        plans: List<PlanItem> = emptyList(),
    ) = buildSmartTimetableIndex(entries, mapOf(course.id to course), plans, changes, "sample")

    private fun change(
        kind: SmartOverrideKind,
        target: LocalDate = monday,
        start: Int = 600,
        end: Int = 655,
        schedule: SmartTimetableIndex = index(),
    ) = validateAndBuildSmartOverride(
        "sample", kind, "edit", weekly.takeUnless { kind == SmartOverrideKind.EXTRA },
        course, monday, target, start, end, "A|B 50%", schedule, 1L,
    )

    @Test fun cancellationDoesNotAffectFollowingWeekOrOriginal() {
        val edit = change(SmartOverrideKind.CANCELLED).getOrThrow()
        val schedule = index(listOf(edit))
        assertFalse(schedule.hasActiveClasses(monday))
        assertTrue(schedule.hasActiveClasses(monday.plusWeeks(1)))
        assertTrue(index().hasActiveClasses(monday))
        val next = computeSmartCountdown(monday.atTime(8, 0), schedule) as SmartCountdownState.UpcomingLater
        assertEquals(monday.plusWeeks(1), next.nextSession?.date)
        assertEquals(1, next.cancelledTodayCount)
    }

    @Test fun moveSurvivesReopeningAndLatestCorrectionWins() {
        val moved = change(SmartOverrideKind.RESCHEDULED, monday.plusDays(1)).getOrThrow()
        val saved = decodeSmartOverrides(encodeSmartOverrides(listOf(moved)))
        assertEquals(listOf(moved), saved)
        val corrected = moved.copy(updatedAt = 2, targetDate = monday.plusDays(2).toString())
        val schedule = index(saved + corrected + moved)
        assertFalse(schedule.hasActiveClasses(monday))
        assertFalse(schedule.hasActiveClasses(monday.plusDays(1)))
        val target = resolveSmartDaySchedule(monday.plusDays(2), monday.atStartOfDay(), schedule)
        assertEquals("A|B 50%", target.activeClasses.single().entry.room)
        assertEquals(weekly, target.activeClasses.single().originalEntry)
        assertFalse(index(listOf(moved), entries = emptyList()).hasActiveClasses(monday.plusDays(1)))
    }

    @Test fun holidayCanBeOverriddenAndCompletedHolidayStopsPausing() {
        val paused = index(plans = listOf(holiday))
        val now = monday.atTime(8, 0)
        assertEquals(1, (computeSmartCountdown(now, paused) as SmartCountdownState.HolidayToday).pausedCount)
        val keep = change(SmartOverrideKind.INCLUDE_ON_HOLIDAY, schedule = paused).getOrThrow()
        assertTrue(index(listOf(keep), plans = listOf(holiday)).hasActiveClasses(monday))
        val restored = index(listOf(keep), plans = listOf(holiday.copy(completed = true)))
        assertFalse(restored.isHoliday(monday))
        assertFalse(resolveSmartDaySchedule(monday, now, restored).hasChanges)
        assertTrue(change(SmartOverrideKind.INCLUDE_ON_HOLIDAY).isFailure)
    }

    @Test fun tiedStartsAndMinuteBoundariesRespectDatedClasses() {
        val portal = weekly.copy(source = EntrySource.PORTAL, date = monday.toString())
        val schedule = index(entries = listOf(portal, portal.copy(id = "lab", endMinute = 650)))
        fun at(h: Int, m: Int) = computeSmartCountdown(monday.atTime(h, m), schedule)
        val next = (at(8, 59) as SmartCountdownState.ActiveToday).nextToday!!
        assertEquals(1L, next.minutesUntilStart)
        assertEquals(2, next.classes.size)
        assertEquals(2, (at(9, 0) as SmartCountdownState.ActiveToday).inProgress.size)
        assertEquals(1, (at(9, 55) as SmartCountdownState.ActiveToday).inProgress.size)
        assertNull((at(10, 50) as SmartCountdownState.UpcomingLater).nextSession)
    }

    @Test fun oneOffAllowsAdjacentTimeButRejectsOverlapAndInvalidDuration() {
        assertTrue(change(SmartOverrideKind.EXTRA, start = 594).isFailure)
        assertTrue(change(SmartOverrideKind.EXTRA, start = 600, end = 600).isFailure)
        val extra = change(SmartOverrideKind.EXTRA, start = 595).getOrThrow()
        val schedule = index(listOf(extra), entries = emptyList())
        assertTrue(schedule.hasActiveClasses(monday))
        assertFalse(schedule.hasActiveClasses(monday.plusWeeks(1)))
        assertTrue(change(SmartOverrideKind.RESCHEDULED, start = 570).isSuccess)
    }

    @Test fun foreignProfileAndMalformedRecordsCannotChangeTheSchedule() {
        val local = change(SmartOverrideKind.CANCELLED).getOrThrow()
        val foreign = local.copy(profileId = "other")
        val encoded = encodeSmartOverrides(listOf(local, foreign))
        assertEquals(2, decodeSmartOverrides(encoded + "\nbroken").size)
        assertTrue(index(listOf(foreign), plans = listOf(holiday.copy(profileId = "other"))).hasActiveClasses(monday))
        assertTrue(decodeSmartOverrides("unknown\n" + encoded).isEmpty())
    }
}
