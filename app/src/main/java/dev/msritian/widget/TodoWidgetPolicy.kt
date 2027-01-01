package dev.msritian.widget

import dev.msritian.data.CourseSnapshot
import dev.msritian.data.EntrySource
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.ui.activeProfileForAccount
import dev.msritian.ui.visibleProfilesForAccount
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

internal const val TODO_WIDGET_MAX_ITEMS = 30
internal const val TODO_OVERDUE_WORD = "Overdue"

internal data class TodoWidgetItem(
    val id: String,
    val profileId: String,
    val title: String,
    val courseCode: String?,
    val dateText: String,
    val isOverdue: Boolean,
)

internal sealed interface TodoWidgetSnapshot {
    data object SignedOut : TodoWidgetSnapshot

    data object ReadError : TodoWidgetSnapshot
    data object DeviceLocked : TodoWidgetSnapshot

    data class Todo(
        val items: List<TodoWidgetItem>,
        val openCount: Int,
        val profileId: String? = null,
    ) : TodoWidgetSnapshot
}

private val SAME_YEAR_DATE_FORMATTER = DateTimeFormatter.ofPattern("EEE, d MMM", Locale.US)
private val OTHER_YEAR_DATE_FORMATTER = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
private val TIME_12H_FORMATTER = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

private val AGENDA_PLAN_COMPARATOR = compareBy<PlanItem>(
    { it.date },
    { it.minute },
    { it.title },
    { it.id },
)

/**
 * Resolves the To-do widget state strictly respecting active account isolation, sign-out, and
 * keystore lock state. Matches Planner agenda selection (`!completed && source != PORTAL`),
 * ordering (`date, minute, title, id`), and overdue rule (`DEADLINE`/`STUDY` past due date).
 */
internal fun buildTodoWidgetSnapshot(
    accountId: String?,
    accountLockedOrError: Boolean,
    profiles: List<Profile>,
    selectedProfileId: String?,
    courses: List<CourseSnapshot>,
    plans: List<PlanItem>,
    today: LocalDate,
    maxItems: Int = TODO_WIDGET_MAX_ITEMS,
): TodoWidgetSnapshot {
    if (accountLockedOrError) return TodoWidgetSnapshot.DeviceLocked
    if (accountId == null) return TodoWidgetSnapshot.SignedOut

    val visible = visibleProfilesForAccount(profiles, accountId)
    val active = activeProfileForAccount(visible, selectedProfileId)
        ?: return TodoWidgetSnapshot.Todo(items = emptyList(), openCount = 0, profileId = null)

    val courseCodesById = courses
        .asSequence()
        .filter { it.course.profileId == active.id }
        .associate { it.course.id to it.course.code }

    val openPlans = plans
        .asSequence()
        .filter {
            it.profileId == active.id &&
                !it.completed &&
                it.source != EntrySource.PORTAL
        }
        .sortedWith(AGENDA_PLAN_COMPARATOR)
        .toList()

    val mapped = openPlans.take(maxItems.coerceAtLeast(0)).map { item ->
        val parsedDate = runCatching { LocalDate.parse(item.date) }.getOrNull()
        val days = parsedDate?.let { ChronoUnit.DAYS.between(today, it) } ?: 0L
        val isOverdue = days < 0 && (item.kind == PlanKind.DEADLINE || item.kind == PlanKind.STUDY)
        val dateLabel = parsedDate?.let { formatTodoPlanDate(it, today) } ?: item.date
        val timeLabel = item.minute?.let(::formatTodoTimeMinute)
        val dateText = if (timeLabel != null) "$dateLabel, $timeLabel" else dateLabel
        TodoWidgetItem(
            id = item.id,
            profileId = active.id,
            title = item.title,
            courseCode = item.courseId?.let { courseCodesById[it] },
            dateText = dateText,
            isOverdue = isOverdue,
        )
    }

    return TodoWidgetSnapshot.Todo(
        items = mapped,
        openCount = openPlans.size,
        profileId = active.id,
    )
}

internal fun formatTodoPlanDate(date: LocalDate, today: LocalDate): String =
    when (ChronoUnit.DAYS.between(today, date)) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        else -> date.format(if (today.year == date.year) SAME_YEAR_DATE_FORMATTER else OTHER_YEAR_DATE_FORMATTER)
    }

internal fun formatTodoTimeMinute(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceIn(0, 1439)
    return LocalTime.of(clamped / 60, clamped % 60).format(TIME_12H_FORMATTER)
}

internal fun formatTodoCountLabel(openCount: Int): String =
    if (openCount <= 0) "All clear" else "$openCount open"

internal fun formatTodoItemSubtitle(item: TodoWidgetItem): String =
    listOfNotNull(
        if (item.isOverdue) TODO_OVERDUE_WORD else null,
        item.courseCode?.takeIf { it.isNotBlank() },
        item.dateText.takeIf { it.isNotBlank() },
    ).joinToString(" · ")

internal fun TodoWidgetSnapshot.Todo.withoutItem(profile: String, id: String): TodoWidgetSnapshot.Todo? {
    if (profileId != profile || items.none { it.profileId == profile && it.id == id }) return null
    return copy(items = items.filterNot { it.profileId == profile && it.id == id },
        openCount = (openCount - 1).coerceAtLeast(0))
}

internal fun TodoWidgetSnapshot.Todo.withoutItems(targets: Set<Pair<String, String>>): TodoWidgetSnapshot.Todo? {
    if (targets.isEmpty() || profileId == null) return null
    val matching = targets.filterTo(HashSet()) { it.first == profileId }
    if (matching.isEmpty()) return null
    val remaining = items.filterNot { (it.profileId to it.id) in matching }
    val removedCount = items.size - remaining.size
    if (removedCount <= 0) return null
    return copy(
        items = remaining,
        openCount = (openCount - removedCount).coerceAtLeast(0),
    )
}
