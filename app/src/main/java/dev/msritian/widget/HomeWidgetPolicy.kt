package dev.msritian.widget

import dev.msritian.data.CourseSnapshot
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.Profile
import dev.msritian.data.SmartDaySchedule
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.TimetableEntry
import dev.msritian.data.TimelineStatus
import dev.msritian.data.buildSmartTimetableIndex
import dev.msritian.data.dayOfWeekFullName
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.resolveSmartDaySchedule
import dev.msritian.ui.activeProfileForAccount
import dev.msritian.ui.visibleProfilesForAccount
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val WIDGET_LIST_WIDTH_DP = 200

// Pre-31 launchers report the portrait and landscape widths as a range.
// A missing dimension inherits the known one; initial placement defaults to the 250dp list.
internal fun legacyWidgetCompact(width: Int, alternateWidth: Int): Boolean {
    val available = if (width > 0) width else alternateWidth
    return available in 1 until WIDGET_LIST_WIDTH_DP
}

internal const val TIMETABLE_WIDGET_MIN_DAY_OFFSET = -1
internal const val TIMETABLE_WIDGET_MAX_DAY_OFFSET = 6

internal fun clampTimetableDayOffset(offset: Int): Int =
    offset.coerceIn(TIMETABLE_WIDGET_MIN_DAY_OFFSET, TIMETABLE_WIDGET_MAX_DAY_OFFSET)

internal data class TimetableWidgetClass(
    val id: String,
    val courseCode: String,
    val courseName: String,
    val startMinute: Int,
    val endMinute: Int,
    val batch: String?,
    val room: String?,
    val status: TimelineStatus,
)

internal sealed interface HomeWidgetSnapshot {
    data object SignedOut : HomeWidgetSnapshot

    data object ReadError : HomeWidgetSnapshot
    data object DeviceLocked : HomeWidgetSnapshot

    data class TimetableDay(
        val hasSyncedSemester: Boolean,
        val today: LocalDate,
        val selectedDate: LocalDate,
        val dayOffset: Int,
        val classes: List<TimetableWidgetClass>,
        val isHoliday: Boolean,
        val holidayTitle: String?,
        val nextRefreshAtMillis: Long? = null,
    ) : HomeWidgetSnapshot
}

internal data class TimetableWidgetRowDisplay(
    val stableId: Long,
    val startTimeText: String,
    val endTimeText: String,
    val courseName: String,
    val subtitle: String?,
    val room: String?,
    val status: TimelineStatus,
    val statusLabel: String?,
    val isDimmed: Boolean,
    val isLive: Boolean,
)

internal data class TimetableWidgetCompactDisplay(
    val kickerText: String,
    val courseName: String,
    val detailText: String,
    val footerText: String?,
)

internal data class HomeWidgetDisplayModel(
    val headerDayLabel: String,
    val headerDateText: String?,
    val selectedDateIso: String?,
    val showChevrons: Boolean,
    val canStepPrev: Boolean,
    val canStepNext: Boolean,
    val showPrivacyNotice: Boolean,
    val hasSyncedSemester: Boolean,
    val rows: List<TimetableWidgetRowDisplay>,
    val scrollTargetIndex: Int,
    val emptyTitle: String?,
    val emptySubtitle: String?,
    val compactCard: TimetableWidgetCompactDisplay?,
    val compactEmptyTitle: String?,
    val compactEmptySubtitle: String?,
)

/**
 * Resolves the timetable widget state strictly respecting active account isolation, sign-out,
 * and keystore lock state. Never exposes student name, USN, DOB, attendance, or assessment marks.
 */
internal fun buildHomeWidgetSnapshot(
    accountId: String?,
    accountLockedOrError: Boolean,
    profiles: List<Profile>,
    selectedProfileId: String?,
    courses: List<CourseSnapshot>,
    timetable: List<TimetableEntry>,
    plans: List<PlanItem>,
    today: LocalDate,
    now: LocalDateTime,
    overrides: List<SmartTimetableOverride> = emptyList(),
    dayOffset: Int = 0,
    zoneId: ZoneId = ZoneId.systemDefault(),
): HomeWidgetSnapshot {
    if (accountLockedOrError) return HomeWidgetSnapshot.DeviceLocked
    if (accountId == null) return HomeWidgetSnapshot.SignedOut

    val clampedOffset = clampTimetableDayOffset(dayOffset)
    val selectedDate = today.plusDays(clampedOffset.toLong())

    val visible = visibleProfilesForAccount(profiles, accountId)
    val active = activeProfileForAccount(visible, selectedProfileId)
        ?: return HomeWidgetSnapshot.TimetableDay(
            hasSyncedSemester = false,
            today = today,
            selectedDate = selectedDate,
            dayOffset = clampedOffset,
            classes = emptyList(),
            isHoliday = false,
            holidayTitle = null,
            nextRefreshAtMillis = null,
        )

    val coursesById = courses
        .asSequence()
        .map { it.course }
        .filter { it.profileId == active.id }
        .associateBy { it.id }
    val scopedTimetable = timetable.filter { it.profileId == active.id }
    val holidayPlans = plans.filter { it.profileId == active.id && it.kind == PlanKind.HOLIDAY }

    val smartIndex = buildSmartTimetableIndex(
        entries = scopedTimetable,
        coursesById = coursesById,
        plans = holidayPlans,
        overrides = overrides,
        profileId = active.id,
    )
    val daySchedule = resolveSmartDaySchedule(selectedDate, now, smartIndex)
    val todaySchedule = if (clampedOffset == 0) {
        daySchedule
    } else {
        resolveSmartDaySchedule(today, now, smartIndex)
    }

    val classes = daySchedule.activeClasses.mapIndexed { index, scheduled ->
        val entry = scheduled.entry
        TimetableWidgetClass(
            id = "${selectedDate}|${entry.id}|${entry.startMinute}|${entry.endMinute}|$index",
            courseCode = scheduled.course.code,
            courseName = scheduled.course.name,
            startMinute = entry.startMinute,
            endMinute = entry.endMinute,
            batch = entry.batch?.trim()?.takeIf { it.isNotEmpty() },
            room = entry.room?.trim()?.takeIf { it.isNotEmpty() },
            status = scheduled.status,
        )
    }
    val holidayTitle = daySchedule.holidays
        .map { it.title.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
        .joinToString(" · ")
        .takeIf { it.isNotEmpty() }

    return HomeWidgetSnapshot.TimetableDay(
        hasSyncedSemester = true,
        today = today,
        selectedDate = selectedDate,
        dayOffset = clampedOffset,
        classes = classes,
        isHoliday = daySchedule.isHoliday,
        holidayTitle = holidayTitle,
        nextRefreshAtMillis = computeNextTimetableWidgetRefreshMillis(today, now, todaySchedule, zoneId),
    )
}

/**
 * Returns the next wall-clock transition instant (epoch millis) for `today`:
 * the earliest upcoming class start or end today, or midnight starting tomorrow.
 */
internal fun computeNextTimetableWidgetRefreshMillis(
    today: LocalDate,
    now: LocalDateTime,
    todaySchedule: SmartDaySchedule,
    zoneId: ZoneId = ZoneId.systemDefault(),
): Long {
    val midnight = today.plusDays(1).atStartOfDay()
    val candidates = buildList {
        add(midnight)
        for (scheduled in todaySchedule.activeClasses) {
            val start = scheduled.entry.startMinute
            if (start in 0..1439) {
                add(today.atTime(start / 60, start % 60))
            }
            val end = scheduled.entry.endMinute
            if (end in 1..1439) {
                add(today.atTime(end / 60, end % 60))
            }
        }
    }
    val nextBoundary = candidates
        .asSequence()
        .filter { it.isAfter(now) }
        .minOrNull()
        ?: midnight
    return nextBoundary.atZone(zoneId).toInstant().toEpochMilli()
}

internal fun formatHomeWidgetDisplayModel(
    snapshot: HomeWidgetSnapshot,
    locale: Locale = Locale.getDefault(),
): HomeWidgetDisplayModel = when (snapshot) {
    HomeWidgetSnapshot.SignedOut -> HomeWidgetDisplayModel(
        headerDayLabel = "Timetable",
        headerDateText = null,
        selectedDateIso = null,
        showChevrons = false,
        canStepPrev = false,
        canStepNext = false,
        showPrivacyNotice = true,
        hasSyncedSemester = false,
        rows = emptyList(),
        scrollTargetIndex = 0,
        emptyTitle = "Not signed in",
        emptySubtitle = "Open MSRITian to connect your portal account.",
        compactCard = null,
        compactEmptyTitle = "Not signed in",
        compactEmptySubtitle = "Open MSRITian",
    )

    HomeWidgetSnapshot.ReadError -> formatHomeWidgetDisplayModel(HomeWidgetSnapshot.DeviceLocked).copy(
        emptyTitle = "Couldn’t load details",
        emptySubtitle = "Open MSRITian to refresh.",
        compactEmptyTitle = "Couldn’t load details",
        compactEmptySubtitle = "Open MSRITian",
    )

    HomeWidgetSnapshot.DeviceLocked -> HomeWidgetDisplayModel(
        headerDayLabel = "Timetable",
        headerDateText = null,
        selectedDateIso = null,
        showChevrons = false,
        canStepPrev = false,
        canStepNext = false,
        showPrivacyNotice = true,
        hasSyncedSemester = false,
        rows = emptyList(),
        scrollTargetIndex = 0,
        emptyTitle = "Details hidden",
        emptySubtitle = "Unlock your device to refresh.",
        compactCard = null,
        compactEmptyTitle = "Details hidden",
        compactEmptySubtitle = "Unlock device",
    )

    is HomeWidgetSnapshot.TimetableDay -> {
        if (!snapshot.hasSyncedSemester) {
            HomeWidgetDisplayModel(
                headerDayLabel = "Timetable",
                headerDateText = null,
                selectedDateIso = null,
                showChevrons = false,
                canStepPrev = false,
                canStepNext = false,
                showPrivacyNotice = false,
                hasSyncedSemester = false,
                rows = emptyList(),
                scrollTargetIndex = 0,
                emptyTitle = "No synced semester",
                emptySubtitle = "Open MSRITian to sync your courses.",
                compactCard = null,
                compactEmptyTitle = "No semester",
                compactEmptySubtitle = "Open MSRITian",
            )
        } else {
            val isToday = snapshot.selectedDate == snapshot.today
            val headerDayLabel = if (isToday) {
                "Today"
            } else {
                dayOfWeekFullName(snapshot.selectedDate.dayOfWeek.value, locale)
            }
            val datePattern = if (snapshot.selectedDate.year == snapshot.today.year) {
                "EEE, d MMM"
            } else {
                "EEE, d MMM yyyy"
            }
            val headerDateText = DateTimeFormatter.ofPattern(datePattern, locale).format(snapshot.selectedDate)

            val allRows = snapshot.classes.mapIndexed { index, cls ->
                val startText = formatTimeMinute(cls.startMinute)
                val endText = formatTimeMinute(cls.endMinute)
                val subtitle = listOfNotNull(cls.batch, cls.room)
                    .joinToString(" · ")
                    .takeIf { it.isNotEmpty() }
                val stableId = (cls.id.hashCode().toLong() shl 32) or (index.toLong() and 0xFFFF_FFFFL)
                TimetableWidgetRowDisplay(
                    stableId = stableId,
                    startTimeText = startText,
                    endTimeText = endText,
                    courseName = cls.courseName,
                    subtitle = subtitle,
                    room = cls.room,
                    status = cls.status,
                    statusLabel = if (cls.status == TimelineStatus.IN_PROGRESS) "Now" else null,
                    isDimmed = cls.status == TimelineStatus.PAST,
                    isLive = cls.status == TimelineStatus.IN_PROGRESS,
                )
            }

            val allPastToday = isToday && allRows.isNotEmpty() && allRows.all { it.status == TimelineStatus.PAST }
            val showEmptyList = allRows.isEmpty() || allPastToday

            val (emptyTitle, emptySubtitle) = when {
                allRows.isEmpty() && snapshot.isHoliday ->
                    "Holiday" to (snapshot.holidayTitle ?: "Nothing scheduled")
                allRows.isEmpty() ->
                    "No classes" to if (isToday) "Nothing scheduled for today." else "Nothing scheduled for $headerDayLabel."
                allPastToday ->
                    "Done for today" to "Enjoy the evening"
                else -> null to null
            }

            val listRows = if (showEmptyList) emptyList() else allRows
            val scrollTargetIndex = listRows
                .indexOfFirst { it.status == TimelineStatus.IN_PROGRESS }
                .takeIf { it >= 0 }
                ?: listRows.indexOfFirst { it.status == TimelineStatus.NEXT }.takeIf { it >= 0 }
                ?: 0

            val compactSelected = allRows.firstOrNull { it.status == TimelineStatus.IN_PROGRESS }
                ?: allRows.firstOrNull { it.status == TimelineStatus.NEXT }
                ?: allRows.firstOrNull { it.status == TimelineStatus.UPCOMING }
            val compactCard = compactSelected?.let { cur ->
                val kicker = if (cur.status == TimelineStatus.IN_PROGRESS) "NOW" else "NEXT"
                val timeRange = "${cur.startTimeText}–${cur.endTimeText}"
                val detailText = listOfNotNull(timeRange, cur.room).joinToString(" · ")
                val remaining = allRows.count { it !== cur && it.status != TimelineStatus.PAST }
                val footerText = if (remaining > 0) {
                    if (isToday) "+$remaining more today" else "+$remaining more"
                } else {
                    null
                }
                TimetableWidgetCompactDisplay(
                    kickerText = kicker,
                    courseName = cur.courseName,
                    detailText = detailText,
                    footerText = footerText,
                )
            }
            val (compactEmptyTitle, compactEmptySubtitle) = when {
                compactCard != null -> null to null
                allRows.isEmpty() && snapshot.isHoliday ->
                    "Holiday" to (snapshot.holidayTitle ?: "Nothing scheduled")
                allRows.isEmpty() ->
                    "No classes" to "Nothing scheduled"
                isToday ->
                    "Done for today" to "Enjoy the evening"
                else ->
                    "Done" to "No upcoming classes"
            }

            HomeWidgetDisplayModel(
                headerDayLabel = headerDayLabel,
                headerDateText = headerDateText,
                selectedDateIso = snapshot.selectedDate.toString(),
                showChevrons = true,
                canStepPrev = snapshot.dayOffset > TIMETABLE_WIDGET_MIN_DAY_OFFSET,
                canStepNext = snapshot.dayOffset < TIMETABLE_WIDGET_MAX_DAY_OFFSET,
                showPrivacyNotice = false,
                hasSyncedSemester = true,
                rows = listRows,
                scrollTargetIndex = scrollTargetIndex,
                emptyTitle = emptyTitle,
                emptySubtitle = emptySubtitle,
                compactCard = compactCard,
                compactEmptyTitle = compactEmptyTitle,
                compactEmptySubtitle = compactEmptySubtitle,
            )
        }
    }
}
