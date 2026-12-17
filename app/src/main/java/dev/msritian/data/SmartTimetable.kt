package dev.msritian.data

import java.security.MessageDigest
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

enum class SmartOverrideKind {
    CANCELLED,
    RESCHEDULED,
    EXTRA,
    INCLUDE_ON_HOLIDAY,
}

enum class SmartScheduleOrigin {
    WEEKLY_MANUAL,
    DATED_PORTAL,
    RESCHEDULED,
    EXTRA,
    KEPT_ON_HOLIDAY,
}

data class SmartTimetableOverride(
    val id: String,
    val profileId: String,
    val kind: SmartOverrideKind,
    val sourceEntryId: String? = null,
    val courseId: String,
    val sourceDate: String,
    val targetDate: String,
    val startMinute: Int? = null,
    val endMinute: Int? = null,
    val room: String? = null,
    val batch: String? = null,
    val updatedAt: Long = 0L,
)

data class SmartScheduledClass(
    val entry: TimetableEntry,
    val originalEntry: TimetableEntry?,
    val course: Course,
    val status: TimelineStatus,
    val origin: SmartScheduleOrigin,
    val override: SmartTimetableOverride?,
    val sourceDate: LocalDate,
    val targetDate: LocalDate,
)

data class SmartDaySchedule(
    val date: LocalDate,
    val holidays: List<PlanItem>,
    val activeClasses: List<SmartScheduledClass>,
    val pausedForHoliday: List<SmartScheduledClass>,
    val cancelledClasses: List<SmartScheduledClass>,
    val movedOutClasses: List<SmartScheduledClass>,
) {
    val isHoliday: Boolean get() = holidays.isNotEmpty()
    val hasChanges: Boolean
        get() = cancelledClasses.isNotEmpty() ||
            movedOutClasses.isNotEmpty() ||
            pausedForHoliday.isNotEmpty() ||
            activeClasses.any {
                it.origin != SmartScheduleOrigin.WEEKLY_MANUAL &&
                    it.origin != SmartScheduleOrigin.DATED_PORTAL
            }
}

data class SmartTimetableIndex(
    val profileId: String?,
    val coursesById: Map<String, Course>,
    val entriesById: Map<String, TimetableEntry>,
    val manualWeekdays: Map<Int, List<TimetableEntry>>,
    val portalByDate: Map<LocalDate, List<TimetableEntry>>,
    val holidaysByDate: Map<LocalDate, List<PlanItem>>,
    val pendingPlanDates: Set<LocalDate>,
    val overridesBySourceDate: Map<LocalDate, Map<String, SmartTimetableOverride>>,
    val overridesByTargetDate: Map<LocalDate, List<SmartTimetableOverride>>,
) {
    val hasManualEntries: Boolean get() = manualWeekdays.values.any { it.isNotEmpty() }
    val hasAnyEntries: Boolean get() = entriesById.isNotEmpty()
    val hasAnyOverrides: Boolean
        get() = overridesBySourceDate.values.any { it.isNotEmpty() } ||
            overridesByTargetDate.values.any { it.isNotEmpty() }

    fun isHoliday(date: LocalDate): Boolean = holidaysByDate.containsKey(date)

    fun hasPendingPlans(date: LocalDate): Boolean = date in pendingPlanDates

    fun hasActiveClasses(date: LocalDate): Boolean {
        val targetOverrides = overridesByTargetDate[date].orEmpty()
        if (targetOverrides.isNotEmpty()) return true
        val baseEntries = (manualWeekdays[date.dayOfWeek.value].orEmpty() + portalByDate[date].orEmpty())
        if (baseEntries.isEmpty()) return false
        val sourceOverrides = overridesBySourceDate[date].orEmpty()
        val holiday = isHoliday(date)
        return baseEntries.any { entry ->
            when (sourceOverrides[entry.id]?.kind) {
                SmartOverrideKind.CANCELLED, SmartOverrideKind.RESCHEDULED -> false
                SmartOverrideKind.INCLUDE_ON_HOLIDAY -> true
                SmartOverrideKind.EXTRA, null -> !holiday
            }
        }
    }
}

data class UpcomingClassSlot(
    val date: LocalDate,
    val classes: List<SmartScheduledClass>,
    val minutesUntilStart: Long,
) {
    val startMinute: Int get() = classes.first().entry.startMinute
    val endMinute: Int get() = classes.maxOf { it.entry.endMinute }
}

sealed interface SmartCountdownState {
    data object NoTimetable : SmartCountdownState

    data class HolidayToday(
        val date: LocalDate,
        val holidays: List<PlanItem>,
        val pausedCount: Int,
        val nextSession: UpcomingClassSlot?,
    ) : SmartCountdownState

    data class ActiveToday(
        val date: LocalDate,
        val inProgress: List<SmartScheduledClass>,
        val nextToday: UpcomingClassSlot?,
        val remainingCount: Int,
        val holidaysToday: List<PlanItem>,
    ) : SmartCountdownState

    data class UpcomingLater(
        val today: LocalDate,
        val nextSession: UpcomingClassSlot?,
        val cancelledTodayCount: Int,
        val movedTodayCount: Int,
        val todayClassCount: Int,
        val portalScopeEnded: Boolean,
        val portalScopeEnd: LocalDate?,
    ) : SmartCountdownState
}

fun entryOverrideId(profileId: String, sourceEntryId: String, sourceDate: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest("$profileId|$sourceEntryId|$sourceDate".toByteArray(Charsets.UTF_8))
    return "ovr-" + digest.take(16).joinToString("") { "%02x".format(Locale.ROOT, it) }
}

fun buildSmartTimetableIndex(
    entries: List<TimetableEntry>,
    coursesById: Map<String, Course>,
    plans: List<PlanItem>,
    overrides: List<SmartTimetableOverride>,
    profileId: String? = null,
): SmartTimetableIndex {
    val validEntries = entries.filter {
        (profileId == null || it.profileId == profileId) &&
            coursesById[it.courseId]?.profileId == it.profileId &&
            it.dayOfWeek in 1..7 &&
            it.startMinute in 0..1439 &&
            it.endMinute in (it.startMinute + 1)..1440
    }
    val entriesById = validEntries.associateBy { it.id }

    val manualWeekdays = validEntries
        .filter { it.source == EntrySource.MANUAL && it.date == null }
        .groupBy { it.dayOfWeek }

    val portalByDate = validEntries
        .mapNotNull { entry ->
            val rawDate = entry.date ?: return@mapNotNull null
            val parsed = parseSlotDateOrNull(rawDate) ?: return@mapNotNull null
            if (!entry.appliesToDate(parsed)) return@mapNotNull null
            parsed to entry
        }
        .groupBy({ it.first }, { it.second })

    val pendingPlans = plans.filter { (profileId == null || it.profileId == profileId) && (!it.completed || it.source == EntrySource.PORTAL) }
    val pendingPlanDates = pendingPlans.mapNotNullTo(HashSet()) { parseSlotDateOrNull(it.date) }

    val holidaysByDate = pendingPlans
        .filter { it.kind == PlanKind.HOLIDAY }
        .mapNotNull { item -> parseSlotDateOrNull(item.date)?.let { it to item } }
        .groupBy({ it.first }, { it.second })
        .mapValues { (_, list) ->
            list.sortedWith(compareBy<PlanItem> { it.source.ordinal }.thenBy { it.title }.thenBy { it.id })
        }

    val bySourceDate = LinkedHashMap<LocalDate, LinkedHashMap<String, SmartTimetableOverride>>()
    val byTargetDate = LinkedHashMap<LocalDate, MutableList<SmartTimetableOverride>>()

    for (override in overrides) {
        if (profileId != null && override.profileId != profileId) continue
        if (coursesById[override.courseId]?.profileId != override.profileId) continue
        val srcDate = parseSlotDateOrNull(override.sourceDate) ?: continue
        val tgtDate = parseSlotDateOrNull(override.targetDate) ?: continue

        if (override.kind == SmartOverrideKind.RESCHEDULED || override.kind == SmartOverrideKind.EXTRA) {
            val s = override.startMinute ?: continue
            val e = override.endMinute ?: continue
            if (s !in 0..1439 || e !in (s + 1)..1440) continue
        }

        if (override.kind == SmartOverrideKind.EXTRA) {
            if (override.sourceEntryId != null) continue
            byTargetDate.getOrPut(tgtDate) { mutableListOf() }.add(override)
        } else {
            val srcId = override.sourceEntryId ?: continue
            val srcEntry = entriesById[srcId] ?: continue
            if (srcEntry.courseId != override.courseId || !srcEntry.appliesToDate(srcDate)) continue
            if (override.kind == SmartOverrideKind.INCLUDE_ON_HOLIDAY && srcDate !in holidaysByDate) continue
            val dayMap = bySourceDate.getOrPut(srcDate) { LinkedHashMap() }
            val existing = dayMap[srcId]
            if (existing == null || override.updatedAt >= existing.updatedAt) {
                dayMap[srcId] = override
            }
        }
    }

    // Index RESCHEDULED targets only after resolving the latest override per (sourceDate, sourceEntryId).
    for (dayMap in bySourceDate.values) {
        for (override in dayMap.values) {
            if (override.kind == SmartOverrideKind.RESCHEDULED) {
                val tgtDate = parseSlotDateOrNull(override.targetDate) ?: continue
                byTargetDate.getOrPut(tgtDate) { mutableListOf() }.add(override)
            }
        }
    }

    return SmartTimetableIndex(
        profileId = profileId,
        coursesById = coursesById,
        entriesById = entriesById,
        manualWeekdays = manualWeekdays,
        portalByDate = portalByDate,
        holidaysByDate = holidaysByDate,
        pendingPlanDates = pendingPlanDates,
        overridesBySourceDate = bySourceDate,
        overridesByTargetDate = byTargetDate,
    )
}

fun resolveSmartDaySchedule(
    date: LocalDate,
    now: LocalDateTime,
    index: SmartTimetableIndex,
): SmartDaySchedule {
    val holidays = index.holidaysByDate[date].orEmpty()
    val isHoliday = holidays.isNotEmpty()
    val baseEntries = (index.manualWeekdays[date.dayOfWeek.value].orEmpty() + index.portalByDate[date].orEmpty())
        .distinctBy { it.id }
    val sourceOverrides = index.overridesBySourceDate[date].orEmpty()

    val activeRaw = mutableListOf<SmartScheduledClass>()
    val paused = mutableListOf<SmartScheduledClass>()
    val cancelled = mutableListOf<SmartScheduledClass>()
    val movedOut = mutableListOf<SmartScheduledClass>()

    for (entry in baseEntries) {
        val course = index.coursesById[entry.courseId] ?: continue
        val baseOrigin = if (entry.source == EntrySource.PORTAL) {
            SmartScheduleOrigin.DATED_PORTAL
        } else {
            SmartScheduleOrigin.WEEKLY_MANUAL
        }
        val override = sourceOverrides[entry.id]
        when (override?.kind) {
            SmartOverrideKind.CANCELLED -> {
                cancelled += SmartScheduledClass(
                    entry = entry,
                    originalEntry = entry,
                    course = course,
                    status = TimelineStatus.PAST,
                    origin = baseOrigin,
                    override = override,
                    sourceDate = date,
                    targetDate = date,
                )
            }
            SmartOverrideKind.RESCHEDULED -> {
                val tgtDate = parseSlotDateOrNull(override.targetDate) ?: date
                movedOut += SmartScheduledClass(
                    entry = entry,
                    originalEntry = entry,
                    course = course,
                    status = TimelineStatus.PAST,
                    origin = baseOrigin,
                    override = override,
                    sourceDate = date,
                    targetDate = tgtDate,
                )
            }
            SmartOverrideKind.INCLUDE_ON_HOLIDAY -> {
                activeRaw += SmartScheduledClass(
                    entry = entry,
                    originalEntry = entry,
                    course = course,
                    status = TimelineStatus.UPCOMING,
                    origin = SmartScheduleOrigin.KEPT_ON_HOLIDAY,
                    override = override,
                    sourceDate = date,
                    targetDate = date,
                )
            }
            SmartOverrideKind.EXTRA, null -> {
                val item = SmartScheduledClass(
                    entry = entry,
                    originalEntry = entry,
                    course = course,
                    status = TimelineStatus.UPCOMING,
                    origin = baseOrigin,
                    override = null,
                    sourceDate = date,
                    targetDate = date,
                )
                if (isHoliday) {
                    paused += item
                } else {
                    activeRaw += item
                }
            }
        }
    }

    for (override in index.overridesByTargetDate[date].orEmpty()) {
        val course = index.coursesById[override.courseId] ?: continue
        val start = override.startMinute ?: continue
        val end = override.endMinute ?: continue
        val srcDate = parseSlotDateOrNull(override.sourceDate) ?: date
        val orig = override.sourceEntryId?.let { index.entriesById[it] }
        val effectiveEntry = TimetableEntry(
            id = if (override.kind == SmartOverrideKind.EXTRA) override.id else (orig?.id ?: override.id),
            profileId = override.profileId,
            courseId = override.courseId,
            dayOfWeek = date.dayOfWeek.value,
            startMinute = start,
            endMinute = end,
            room = override.room,
            savedAt = override.updatedAt,
            source = orig?.source ?: EntrySource.MANUAL,
            date = date.toString(),
            batch = override.batch ?: orig?.batch,
        )
        activeRaw += SmartScheduledClass(
            entry = effectiveEntry,
            originalEntry = orig,
            course = course,
            status = TimelineStatus.UPCOMING,
            origin = if (override.kind == SmartOverrideKind.EXTRA) {
                SmartScheduleOrigin.EXTRA
            } else {
                SmartScheduleOrigin.RESCHEDULED
            },
            override = override,
            sourceDate = srcDate,
            targetDate = date,
        )
    }

    val rowComparator = compareBy<SmartScheduledClass> { it.entry.startMinute }
        .thenBy { it.entry.endMinute }
        .thenBy { it.course.code }
        .thenBy { it.entry.batch.orEmpty() }
        .thenBy { it.entry.source.ordinal }
        .thenBy { it.entry.id }

    val sortedActive = activeRaw.sortedWith(rowComparator)
    val today = now.toLocalDate()
    val nowMinute = now.hour * 60 + now.minute
    val earliestNextStart = if (date == today) {
        sortedActive.firstOrNull { it.entry.startMinute > nowMinute }?.entry?.startMinute
    } else {
        null
    }

    val statusAssigned = sortedActive.map { item ->
        val status = when {
            date.isBefore(today) -> TimelineStatus.PAST
            date.isAfter(today) -> TimelineStatus.UPCOMING
            item.entry.endMinute <= nowMinute -> TimelineStatus.PAST
            nowMinute in item.entry.startMinute until item.entry.endMinute -> TimelineStatus.IN_PROGRESS
            item.entry.startMinute == earliestNextStart -> TimelineStatus.NEXT
            else -> TimelineStatus.UPCOMING
        }
        item.copy(status = status)
    }

    return SmartDaySchedule(
        date = date,
        holidays = holidays,
        activeClasses = statusAssigned,
        pausedForHoliday = paused.sortedWith(rowComparator),
        cancelledClasses = cancelled.sortedWith(rowComparator),
        movedOutClasses = movedOut.sortedWith(rowComparator),
    )
}

fun computeSmartCountdown(
    now: LocalDateTime,
    index: SmartTimetableIndex,
    portalSyncStatus: PortalSyncStatus? = null,
    lookaheadDays: Int = 7,
): SmartCountdownState {
    val today = now.toLocalDate()
    val todaySchedule = resolveSmartDaySchedule(today, now, index)
    if (!index.hasAnyEntries && !index.hasAnyOverrides && !todaySchedule.isHoliday) {
        return SmartCountdownState.NoTimetable
    }

    val nowTruncated = now.truncatedTo(ChronoUnit.MINUTES)

    fun findNextUpcoming(): UpcomingClassSlot? {
        val nextToday = todaySchedule.activeClasses.filter { it.status == TimelineStatus.NEXT }
        if (nextToday.isNotEmpty()) {
            val startMin = nextToday.first().entry.startMinute
            val targetTime = today.atTime(startMin / 60, startMin % 60)
            val mins = ChronoUnit.MINUTES.between(nowTruncated, targetTime).coerceAtLeast(1L)
            return UpcomingClassSlot(date = today, classes = nextToday, minutesUntilStart = mins)
        }
        for (offset in 1..lookaheadDays) {
            val candidateDate = today.plusDays(offset.toLong())
            val sched = resolveSmartDaySchedule(candidateDate, now, index)
            if (sched.activeClasses.isNotEmpty()) {
                val firstStart = sched.activeClasses.first().entry.startMinute
                val tied = sched.activeClasses.filter { it.entry.startMinute == firstStart }
                val targetTime = candidateDate.atTime(firstStart / 60, firstStart % 60)
                val mins = ChronoUnit.MINUTES.between(nowTruncated, targetTime).coerceAtLeast(1L)
                return UpcomingClassSlot(date = candidateDate, classes = tied, minutesUntilStart = mins)
            }
        }
        return null
    }

    val inProgress = todaySchedule.activeClasses.filter { it.status == TimelineStatus.IN_PROGRESS }
    val next = findNextUpcoming()
    val nextToday = next?.takeIf { it.date == today }
    val remainingCount = todaySchedule.activeClasses.count {
        it.status == TimelineStatus.IN_PROGRESS ||
            it.status == TimelineStatus.NEXT ||
            it.status == TimelineStatus.UPCOMING
    }
    if (inProgress.isNotEmpty() || nextToday != null) {
        return SmartCountdownState.ActiveToday(
            date = today,
            inProgress = inProgress,
            nextToday = nextToday,
            remainingCount = remainingCount,
            holidaysToday = todaySchedule.holidays,
        )
    }

    val nextLater = next
    if (todaySchedule.isHoliday) {
        return SmartCountdownState.HolidayToday(
            date = today,
            holidays = todaySchedule.holidays,
            pausedCount = todaySchedule.pausedForHoliday.size,
            nextSession = nextLater,
        )
    }

    val portalScopeEnd = portalSyncStatus?.timetableScopeEnd?.let(::parseSlotDateOrNull)
    val portalScopeEnded = portalScopeEnd != null &&
        !index.hasManualEntries &&
        portalScopeEnd.isBefore(today.plusDays(lookaheadDays.toLong())) &&
        nextLater == null

    return SmartCountdownState.UpcomingLater(
        today = today,
        nextSession = nextLater,
        cancelledTodayCount = todaySchedule.cancelledClasses.size,
        movedTodayCount = todaySchedule.movedOutClasses.size,
        todayClassCount = todaySchedule.activeClasses.size,
        portalScopeEnded = portalScopeEnded,
        portalScopeEnd = portalScopeEnd,
    )
}

fun formatCountdownDuration(minutes: Long): String {
    if (minutes <= 0L) return "Now"
    val totalHours = minutes / 60L
    val remMinutes = minutes % 60L
    return when {
        minutes < 60L -> "${minutes}m"
        totalHours < 24L -> if (remMinutes == 0L) "${totalHours}h" else "${totalHours}h ${remMinutes}m"
        else -> {
            val days = totalHours / 24L
            val remHours = totalHours % 24L
            if (remHours == 0L) "${days}d" else "${days}d ${remHours}h"
        }
    }
}

fun validateAndBuildSmartOverride(
    profileId: String,
    kind: SmartOverrideKind,
    overrideId: String,
    sourceEntry: TimetableEntry?,
    course: Course?,
    sourceDate: LocalDate,
    targetDate: LocalDate,
    startMinute: Int?,
    endMinute: Int?,
    rawRoom: String?,
    index: SmartTimetableIndex,
    nowMillis: Long,
    locale: Locale = Locale.getDefault(),
): Result<SmartTimetableOverride> {
    if (profileId.isBlank() || course == null || course.profileId != profileId ||
        index.coursesById[course.id]?.profileId != profileId ||
        (index.profileId != null && index.profileId != profileId)
    ) {
        return Result.failure(IllegalArgumentException("Select a synced course from this semester."))
    }
    if (kind != SmartOverrideKind.EXTRA) {
        if (sourceEntry == null || sourceEntry.profileId != profileId || sourceEntry.courseId != course.id) {
            return Result.failure(IllegalArgumentException("Original timetable entry not found."))
        }
        if (index.entriesById[sourceEntry.id] != sourceEntry || !sourceEntry.appliesToDate(sourceDate)) {
            return Result.failure(IllegalArgumentException("Class does not occur on this date."))
        }
    }

    if (kind == SmartOverrideKind.INCLUDE_ON_HOLIDAY && !index.isHoliday(sourceDate)) {
        return Result.failure(IllegalArgumentException("This date is no longer a holiday."))
    }
    val normalizedRoom = normalizeTimetableRoom(rawRoom)
    if (normalizedRoom != null) {
        if (normalizedRoom.length > MAX_TIMETABLE_ROOM_LENGTH) {
            return Result.failure(
                IllegalArgumentException("Enter a room up to $MAX_TIMETABLE_ROOM_LENGTH characters."),
            )
        }
        if (normalizedRoom.any { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
            return Result.failure(IllegalArgumentException("Room contains unsupported characters."))
        }
    }

    if (kind == SmartOverrideKind.CANCELLED || kind == SmartOverrideKind.INCLUDE_ON_HOLIDAY) {
        val entry = requireNotNull(sourceEntry)
        val isoDate = sourceDate.toString()
        return Result.success(
            SmartTimetableOverride(
                id = overrideId,
                profileId = profileId,
                kind = kind,
                sourceEntryId = entry.id,
                courseId = course.id,
                sourceDate = isoDate,
                targetDate = isoDate,
                room = entry.room,
                batch = entry.batch,
                updatedAt = nowMillis,
            ),
        )
    }

    if (startMinute == null) {
        return Result.failure(IllegalArgumentException("Enter a valid start time (HH:MM, 24-hour)."))
    }
    if (endMinute == null) {
        return Result.failure(IllegalArgumentException("Enter a valid end time (HH:MM, 24-hour)."))
    }
    if (startMinute !in 0..1439) {
        return Result.failure(IllegalArgumentException("Enter a valid start time between 00:00 and 23:59."))
    }
    if (endMinute !in 1..1440 || endMinute <= startMinute) {
        return Result.failure(IllegalArgumentException("End time must be after start time."))
    }
    if (kind == SmartOverrideKind.RESCHEDULED && sourceEntry != null &&
        targetDate == sourceDate &&
        startMinute == sourceEntry.startMinute &&
        endMinute == sourceEntry.endMinute &&
        normalizedRoom == sourceEntry.room
    ) {
        return Result.failure(IllegalArgumentException("Choose a new date, time, or room to reschedule."))
    }

    val candidateBatch = sourceEntry?.batch
    val targetSchedule = resolveSmartDaySchedule(targetDate, targetDate.atStartOfDay(), index)
    val conflict = targetSchedule.activeClasses.firstOrNull { existing ->
        val sameSource = sourceEntry != null && existing.originalEntry?.id == sourceEntry.id && existing.sourceDate == sourceDate
        val sameExtra = kind == SmartOverrideKind.EXTRA && existing.entry.id == overrideId
        if (sameSource || sameExtra) return@firstOrNull false
        val sameBatch = candidateBatch == null || existing.entry.batch == null || candidateBatch == existing.entry.batch
        sameBatch && startMinute < existing.entry.endMinute && existing.entry.startMinute < endMinute
    }
    if (conflict != null) {
        val dateText = DateTimeFormatter.ofPattern("EEE d MMM", locale).format(targetDate)
        return Result.failure(
            IllegalArgumentException(
                "Overlaps with ${conflict.course.code} (${formatTimeMinute(conflict.entry.startMinute)}–${formatTimeMinute(conflict.entry.endMinute)}) on $dateText.",
            ),
        )
    }

    return Result.success(
        SmartTimetableOverride(
            id = overrideId,
            profileId = profileId,
            kind = kind,
            sourceEntryId = sourceEntry?.id,
            courseId = course.id,
            sourceDate = sourceDate.toString(),
            targetDate = targetDate.toString(),
            startMinute = startMinute,
            endMinute = endMinute,
            room = normalizedRoom,
            batch = candidateBatch,
            updatedAt = nowMillis,
        ),
    )
}

private const val SMART_CODEC_HEADER = "v1"

internal fun encodeSmartOverrides(overrides: List<SmartTimetableOverride>): String {
    if (overrides.isEmpty()) return ""
    val lines = ArrayList<String>(overrides.size + 1)
    lines += SMART_CODEC_HEADER
    overrides.sortedBy { it.id }.forEach { ovr ->
        lines += listOf(
            ovr.id,
            ovr.profileId,
            ovr.kind.name,
            ovr.sourceEntryId.orEmpty(),
            ovr.courseId,
            ovr.sourceDate,
            ovr.targetDate,
            ovr.startMinute?.toString().orEmpty(),
            ovr.endMinute?.toString().orEmpty(),
            ovr.room.orEmpty(),
            ovr.batch.orEmpty(),
            ovr.updatedAt.toString(),
        ).joinToString("|", transform = ::encodeSmartField)
    }
    return lines.joinToString("\n")
}

internal fun decodeSmartOverrides(raw: String?): List<SmartTimetableOverride> {
    if (raw.isNullOrBlank()) return emptyList()
    val lines = raw.split('\n')
    if (lines.firstOrNull()?.trim() != SMART_CODEC_HEADER) return emptyList()
    val byId = LinkedHashMap<Pair<String, String>, SmartTimetableOverride>()
    for (i in 1 until lines.size) {
        val line = lines[i]
        if (line.isBlank()) continue
        val parts = line.split('|')
        if (parts.size != 12) continue
        val decoded = ArrayList<String>(12)
        var valid = true
        for (part in parts) {
            val field = decodeSmartField(part)
            if (field == null) {
                valid = false
                break
            }
            decoded += field
        }
        if (!valid) continue
        val id = decoded[0]
        val profileId = decoded[1]
        val kind = runCatching { SmartOverrideKind.valueOf(decoded[2]) }.getOrNull() ?: continue
        val sourceEntryId = decoded[3].takeIf { it.isNotEmpty() }
        val courseId = decoded[4]
        val sourceDate = decoded[5]
        val targetDate = decoded[6]
        val startMinute = decoded[7].takeIf { it.isNotEmpty() }?.toIntOrNull()
        val endMinute = decoded[8].takeIf { it.isNotEmpty() }?.toIntOrNull()
        val room = decoded[9].takeIf { it.isNotEmpty() }
        val batch = decoded[10].takeIf { it.isNotEmpty() }
        val updatedAt = decoded[11].toLongOrNull() ?: continue

        if (id.isBlank() || profileId.isBlank() || courseId.isBlank()) continue
        if (parseSlotDateOrNull(sourceDate) == null || parseSlotDateOrNull(targetDate) == null) continue
        if (kind == SmartOverrideKind.EXTRA && sourceEntryId != null) continue
        if (kind != SmartOverrideKind.EXTRA && sourceEntryId == null) continue
        if (kind == SmartOverrideKind.RESCHEDULED || kind == SmartOverrideKind.EXTRA) {
            if (startMinute == null || endMinute == null || startMinute !in 0..1439 || endMinute !in (startMinute + 1)..1440) {
                continue
            }
        }
        byId[profileId to id] = SmartTimetableOverride(
            id = id,
            profileId = profileId,
            kind = kind,
            sourceEntryId = sourceEntryId,
            courseId = courseId,
            sourceDate = sourceDate,
            targetDate = targetDate,
            startMinute = startMinute,
            endMinute = endMinute,
            room = room,
            batch = batch,
            updatedAt = updatedAt,
        )
    }
    return byId.values.toList()
}

private fun encodeSmartField(value: String): String = buildString(value.length) {
    for (ch in value) {
        when (ch) {
            '%' -> append("%25")
            '|' -> append("%7C")
            '\n' -> append("%0A")
            '\r' -> append("%0D")
            else -> append(ch)
        }
    }
}

private fun decodeSmartField(value: String): String? {
    val out = StringBuilder(value.length)
    var i = 0
    while (i < value.length) {
        val ch = value[i]
        if (ch == '%') {
            if (i + 2 >= value.length) return null
            when (value.substring(i, i + 3).uppercase(Locale.ROOT)) {
                "%25" -> out.append('%')
                "%7C" -> out.append('|')
                "%0A" -> out.append('\n')
                "%0D" -> out.append('\r')
                else -> return null
            }
            i += 3
        } else {
            out.append(ch)
            i++
        }
    }
    return out.toString()
}
