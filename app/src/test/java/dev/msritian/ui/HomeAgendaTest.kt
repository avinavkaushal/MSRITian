package dev.msritian.ui

import dev.msritian.data.*
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeAgendaTest {
    private val date = LocalDate.of(2027, 1, 1)
    private val courses = listOf("Physics", "Mathematics", "Data Structures", "Networks Lab", "English", "Logic", "Design")
        .mapIndexed { i, name -> Course("$i", "p", "C$i", name, CourseType.THEORY) }
    private val entries = courses.mapIndexed { i, course ->
        TimetableEntry("s$i", "p", course.id, 5, 480 + i * 60, 530 + i * 60)
    }
    private fun day(hour: Int, minute: Int, rows: List<TimetableEntry> = entries) =
        resolveSmartDaySchedule(date, date.atTime(hour, minute),
            buildSmartTimetableIndex(rows, courses.associateBy { it.id }, emptyList(), emptyList(), "p"))

    @Test fun focus() {
        for ((time, start) in mapOf(0 to 0, 800 to 0, 959 to 1, 1000 to 1, 1024 to 1,
            1050 to 2, 1400 to 4, 1450 to 4, 2359 to 4)) {
            val now = date.atTime(time / 100, time % 100)
            val schedule = day(now.hour, now.minute)
            assertEquals("time $time", start, homeWindowStart(schedule, now))
            assertEquals(0, homeWindowStart(schedule, date.plusDays(1).atStartOfDay()))
        }
        val now = date.atTime(10, 24)
        val schedule = day(10, 24)
        assertEquals(listOf("Mathematics", "Data Structures", "Networks Lab"),
            schedule.activeClasses.drop(homeWindowStart(schedule, now)).take(3).map { it.course.name })
        for (n in 0..3) assertEquals(0, homeWindowStart(day(16, 0, entries.take(n)), date.atTime(16, 0)))
        val overlap = day(10, 24, entries.map { if (it.id == "s1") it.copy(endMinute = 630) else it })
        assertEquals(0, homeWindowStart(overlap, now))
        val inactive = schedule.copy(activeClasses = schedule.activeClasses.drop(2),
            cancelledClasses = schedule.activeClasses.take(1), movedOutClasses = schedule.activeClasses.slice(1..1))
        assertEquals(0, homeWindowStart(inactive, now))
    }

    @Test fun deadlines() {
        val a = PlanItem("p", "a", PlanKind.DEADLINE, "Lab report", date.toString())
        val b = a.copy(id = "b", minute = 600)
        val c = b.copy(id = "c")
        val excluded = PlanKind.entries.filter { it != PlanKind.DEADLINE }.map { a.copy(kind = it) } +
            listOf(a.copy(completed = true), a.copy(date = "bad"), a.copy(date = date.minusDays(1).toString()))
        assertEquals(listOf(b, c), homeDeadlines(excluded + listOf(c, a, b), date))
        val later = a.copy(id = "later", date = date.plusYears(1).toString())
        assertEquals(listOf(a, later), homeDeadlines(excluded + listOf(later, a), date))
        assertEquals(emptyList<PlanItem>(), homeDeadlines(excluded, date))
    }

    @Test fun warnings() {
        val values = listOf(0.0, 75.0, 72.5, 74.9999, null, Double.NaN, Double.POSITIVE_INFINITY)
        val updated = courses.mapIndexed { i, course -> course.copy(reportedPercent = values[i]) }
        val schedule = day(10, 24)
        val warnings = homeWarnings(updated, 75, schedule)
        assertEquals(listOf("0", "2", "3"), warnings.map { it.course.id })
        assertEquals(listOf(null, 600, 660), warnings.map { it.minute })
        assertEquals("<75%", warningPercent(74.9999, 75))
        assertEquals(1, homeWarnings(updated, 70, schedule).size)
        assertEquals(emptyList<HomeWarning>(), homeWarnings(courses, 75, schedule))
    }

    @Test fun overlappingAndRescheduledOccurrences() {
        val move = SmartTimetableOverride("move", "p", SmartOverrideKind.RESCHEDULED, "s0", "0",
            date.minusWeeks(1).toString(), date.toString(), 960, 1010)
        val index = buildSmartTimetableIndex(entries, courses.associateBy { it.id }, emptyList(), listOf(move), "p")
        val rows = resolveSmartDaySchedule(date, date.atStartOfDay(), index).activeClasses
        assertEquals(8, rows.size)
        assertEquals(8, rows.map { it.homeSessionKey }.distinct().size)
        val overlap = day(10, 0, entries.map { if (it.id == "s0") it.copy(endMinute = 615) else it })
        assertEquals(listOf(null, null, 10), homeBreaks(overlap.activeClasses).take(3))
    }

    @Test fun eventsExcludeArchivedPersonalEntriesAndPreviewDuplicates() {
        val item = PlanItem("p", "a", PlanKind.EXAM, "Assessment", date.toString())
        val holiday = item.copy(id = "b", kind = PlanKind.HOLIDAY, source = EntrySource.PORTAL)
        val due = holiday.copy(id = "c", kind = PlanKind.DEADLINE)
        val plans = listOf(holiday, holiday, due, item, item.copy(id = "old", completed = true))
        assertEquals(listOf(item, holiday), homeEvents(plans, date, listOf(due)))
    }

    @Test fun futureAbsenceAndSubsequentCorrection() {
        val course = courses[2].copy(present = 1, absent = 1, conducted = 2, equalWeight = true)
        val elapsed = AttendanceSlot(course.id, date.toString(), 600, 650, present = true)
        val advance = elapsed.copy(date = date.plusDays(1).toString(), present = false)
        val snapshot = CourseSnapshot(course, slots = listOf(elapsed, advance))
        val today = day(10, 24)
        assertEquals(emptyList<HomeWarning>(), homeWarnings(listOf(snapshot.throughTodayCourse(date)), 75, today))
        val correction = snapshot.copy(slots = listOf(elapsed.copy(present = false), advance))
        val warning = homeWarnings(listOf(correction.throughTodayCourse(date)), 75, today).single()
        assertEquals(0.0, warning.course.shownPercent)
        assertEquals(600, warning.minute)
        assertEquals(null, homeWarnings(listOf(warning.course), 75, day(10, 50)).single().minute)
    }
}
