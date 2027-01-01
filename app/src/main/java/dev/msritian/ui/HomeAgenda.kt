package dev.msritian.ui

import dev.msritian.data.*
import java.time.LocalDate
import java.time.LocalDateTime

internal fun homeWindowStart(day: SmartDaySchedule, now: LocalDateTime): Int {
    val rows = day.activeClasses
    if (day.date != now.toLocalDate() || rows.size <= 3) return 0
    val ongoing = rows.indexOfFirst { it.status == TimelineStatus.IN_PROGRESS }
    val anchor = if (ongoing >= 0) ongoing else rows.indexOfFirst { it.status != TimelineStatus.PAST }
    return if (anchor < 0) rows.size - 3 else (anchor - 1).coerceIn(0, rows.size - 3)
}

internal fun homeDeadlines(items: List<PlanItem>, today: LocalDate): List<PlanItem> =
    items.asSequence()
        .filter { it.kind == PlanKind.DEADLINE && !it.completed }
        .mapNotNull { item -> runCatching { LocalDate.parse(item.date) }.getOrNull()?.let { it to item } }
        .filter { it.first >= today }
        .sortedWith(compareBy({ it.first }, { it.second.minute ?: Int.MAX_VALUE }, { it.second.id }))
        .take(2).map { it.second }.toList()

internal data class HomeWarning(val course: Course, val minute: Int?)

internal fun homeWarnings(courses: List<Course>, target: Int, today: SmartDaySchedule): List<HomeWarning> {
    val remaining = today.activeClasses.filter { it.status != TimelineStatus.PAST }
        .groupBy { it.course.id }
    return courses.filter { it.isBelowHomeTarget(target) }.map { course ->
        val sessions = remaining[course.id].orEmpty()
        val relevant = sessions.firstOrNull { it.status == TimelineStatus.IN_PROGRESS } ?: sessions.firstOrNull()
        HomeWarning(course, relevant?.entry?.startMinute)
    }.sortedWith(compareBy({ it.course.shownPercent }, { it.course.id }))
}

internal fun warningPercent(percent: Double, target: Int): String {
    val value = number(percent)
    return if (value == number(target.toDouble())) "<$value%" else "$value%"
}

// A weekly entry may also be moved here from a different week.
internal val SmartScheduledClass.homeSessionKey: String
    get() = override?.let { "override:${it.id}" } ?: "entry:${entry.id}"

internal fun homeBreaks(rows: List<SmartScheduledClass>): List<Int?> {
    var occupiedUntil = 0
    return rows.mapIndexed { index, row ->
        occupiedUntil = maxOf(occupiedUntil, row.entry.endMinute)
        rows.getOrNull(index + 1)?.entry?.startMinute?.minus(occupiedUntil)?.takeIf { it > 0 }
    }
}

internal fun homeEvents(plans: List<PlanItem>, date: LocalDate, deadlines: List<PlanItem>): List<PlanItem> =
    plans.filter { item ->
        item.date == date.toString() && deadlines.none { it.id == item.id } &&
            (item.source == EntrySource.PORTAL ||
                !item.completed && (item.kind == PlanKind.HOLIDAY || item.kind == PlanKind.EXAM))
    }.distinctBy { it.id }
        .sortedWith(compareBy({ it.kind != PlanKind.EXAM }, { it.minute ?: Int.MAX_VALUE }, { it.id }))
