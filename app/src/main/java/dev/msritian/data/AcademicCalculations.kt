package dev.msritian.data

import java.math.BigDecimal
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil

const val COUNT_PERCENT_TOLERANCE = 0.1
const val MAX_PROFILE_BRANCH_LENGTH = 24
const val MAX_PROFILE_SECTION_LENGTH = 16
const val MAX_TIMETABLE_ROOM_LENGTH = 40
const val MAX_TIMETABLE_BATCH_LENGTH = 24
const val MAX_PLAN_LOCATION_LENGTH = 60
const val MAX_WHATIF_COUNT = 10_000

/**
 * Classifies whether a [Course]'s stored attendance counts can safely drive
 * equal-weight target and what-if calculations.
 */
enum class AttendanceEligibilityReason {
    COMPATIBLE,
    ZERO_CONDUCTED,
    MISSING_COUNTS,
    CONTRADICTORY_COUNTS,
    REPORTED_COUNT_MISMATCH,
    UNKNOWN_WEIGHTS,
}

/**
 * Evaluates why [Course] counts are compatible or ineligible for equal-weight projections.
 */
fun Course.attendanceEligibilityReason(): AttendanceEligibilityReason {
    if (attendanceIssue != null) return AttendanceEligibilityReason.MISSING_COUNTS
    val c = conducted ?: return AttendanceEligibilityReason.MISSING_COUNTS
    if (c == 0) {
        val p = present
        val a = absent
        if ((p != null && p != 0) || (a != null && a != 0)) {
            return AttendanceEligibilityReason.CONTRADICTORY_COUNTS
        }
        return AttendanceEligibilityReason.ZERO_CONDUCTED
    }
    val p = present ?: return AttendanceEligibilityReason.MISSING_COUNTS
    if (c < 0 || p !in 0..c) return AttendanceEligibilityReason.CONTRADICTORY_COUNTS
    val a = absent
    if (a != null && (a < 0 || p + a != c)) return AttendanceEligibilityReason.CONTRADICTORY_COUNTS
    val reported = reportedPercent
    if (reported != null) {
        val countPercent = 100.0 * p / c
        return if (abs(countPercent - reported) < COUNT_PERCENT_TOLERANCE) {
            AttendanceEligibilityReason.COMPATIBLE
        } else {
            AttendanceEligibilityReason.REPORTED_COUNT_MISMATCH
        }
    }
    return if (equalWeight) {
        AttendanceEligibilityReason.COMPATIBLE
    } else {
        AttendanceEligibilityReason.UNKNOWN_WEIGHTS
    }
}

/**
 * Returns whether [Course] counts are non-empty, internally consistent, and compatible
 * with [Course.reportedPercent] (or explicitly equal-weight when no percentage was reported).
 */
fun Course.hasCompatibleCounts(): Boolean =
    attendanceEligibilityReason() == AttendanceEligibilityReason.COMPATIBLE

/**
 * Returns whether [Course] has non-zero, internally consistent `present` and `conducted` counts,
 * even when [Course.reportedPercent] differs or session weights are unconfirmed.
 */
fun Course.hasConsistentPositiveCounts(): Boolean {
    if (attendanceIssue != null) return false
    val c = conducted ?: return false
    val p = present ?: return false
    if (c <= 0 || p !in 0..c) return false
    val a = absent
    return a == null || (a >= 0 && p + a == c)
}

const val BENCHMARK_75 = 75.0
const val BENCHMARK_85 = 85.0

/**
 * Classifies an attendance percentage into reference benchmark tiers without assuming
 * institutional exam or CIE eligibility.
 */
enum class AttendanceBenchmarkBand {
    BELOW_75,
    BETWEEN_75_85,
    AT_OR_ABOVE_85,
}

fun attendanceBenchmarkBand(percent: Double?): AttendanceBenchmarkBand? {
    if (percent == null || !percent.isFinite()) return null
    return when {
        percent < BENCHMARK_75 -> AttendanceBenchmarkBand.BELOW_75
        percent < BENCHMARK_85 -> AttendanceBenchmarkBand.BETWEEN_75_85
        else -> AttendanceBenchmarkBand.AT_OR_ABOVE_85
    }
}

fun attendanceBenchmarkBandForCounts(present: Int, conducted: Int): AttendanceBenchmarkBand? {
    if (conducted <= 0 || present !in 0..conducted) return null
    return when {
        !meetsTargetCounts(present, conducted, BENCHMARK_75) -> AttendanceBenchmarkBand.BELOW_75
        !meetsTargetCounts(present, conducted, BENCHMARK_85) -> AttendanceBenchmarkBand.BETWEEN_75_85
        else -> AttendanceBenchmarkBand.AT_OR_ABOVE_85
    }
}

/**
 * Returns whether the course has a known percentage strictly below its official [Course.threshold].
 */
fun Course.isBelowTarget(): Boolean = shownPercent?.let { it < threshold } == true

data class OverallAttendanceSummary(
    val overallPercent: Double?,
    val compatiblePresent: Int,
    val compatibleConducted: Int,
    val compatibleCourseCount: Int,
    val totalCourseCount: Int,
    val belowTargetCount: Int?,
    val belowTargetCourses: List<Course>,
    val coursesWithAttendanceCount: Int,
    val missingAttendanceCount: Int,
    val incompatibleCountCourseCount: Int,
)

fun computeOverallAttendanceSummary(courses: List<Course>): OverallAttendanceSummary {
    var compatiblePresent = 0
    var compatibleConducted = 0
    var compatibleCourseCount = 0
    var coursesWithAttendanceCount = 0
    val belowTarget = mutableListOf<Course>()

    for (course in courses) {
        val percent = course.shownPercent
        if (percent != null) {
            coursesWithAttendanceCount++
            if (percent < course.threshold) {
                belowTarget += course
            }
        }
        if (course.hasCompatibleCounts()) {
            compatiblePresent += requireNotNull(course.present)
            compatibleConducted += requireNotNull(course.conducted)
            compatibleCourseCount++
        }
    }

    val overallPercent = if (compatibleConducted > 0) {
        100.0 * compatiblePresent / compatibleConducted
    } else {
        null
    }

    val total = courses.size
    val missing = total - coursesWithAttendanceCount
    val incompatible = (coursesWithAttendanceCount - compatibleCourseCount).coerceAtLeast(0)

    return OverallAttendanceSummary(
        overallPercent = overallPercent,
        compatiblePresent = compatiblePresent,
        compatibleConducted = compatibleConducted,
        compatibleCourseCount = compatibleCourseCount,
        totalCourseCount = total,
        belowTargetCount = if (coursesWithAttendanceCount == 0) null else belowTarget.size,
        belowTargetCourses = belowTarget.sortedBy { it.code },
        coursesWithAttendanceCount = coursesWithAttendanceCount,
        missingAttendanceCount = missing,
        incompatibleCountCourseCount = incompatible,
    )
}

/**
 * Separates a [CourseSnapshot]'s attendance slots into elapsed (through [today]) and
 * advance-recorded (strictly after [today]) partitions, deriving an effective through-today
 * [Course] without overwriting persisted portal totals or published percentages.
 */
data class CourseAttendancePartition(
    val throughTodayCourse: Course,
    val elapsedSlots: List<AttendanceSlot>,
    val advanceSlots: List<AttendanceSlot>,
    val throughTodayEligibility: AttendanceEligibilityReason = throughTodayCourse.attendanceEligibilityReason(),
    val portalCourse: Course = throughTodayCourse,
) {
    val advanceCount: Int get() = advanceSlots.size
    val advancePresentCount: Int get() = advanceSlots.count { it.present }
    val advanceAbsentCount: Int get() = advanceSlots.count { !it.present }
    val hasAdvanceEntries: Boolean get() = advanceSlots.isNotEmpty()
}

private val SLOT_ISO_DATE_REGEX = Regex("\\d{4}-\\d{2}-\\d{2}")

internal fun parseSlotDateOrNull(raw: String): LocalDate? {
    if (!SLOT_ISO_DATE_REGEX.matches(raw)) return null
    return runCatching { LocalDate.parse(raw) }.getOrNull()
}

/**
 * Computes the through-today [Course] summary and advance-slot partition for [this] snapshot
 * relative to local calendar [today].
 *
 * When no slots are strictly after [today], [CourseSnapshot.course] is preserved verbatim so
 * manual/demo summary counts and nulls stay intact, and formerly future slots roll in once due.
 * When advance slots exist, through-today counts use elapsed slots only while keeping
 * [Course.reportedPercent], [portalCourse] totals, and CIE fields authoritative.
 */
fun CourseSnapshot.partitionAttendance(today: LocalDate): CourseAttendancePartition {
    if (slots.isEmpty()) {
        return CourseAttendancePartition(
            throughTodayCourse = course,
            elapsedSlots = emptyList(),
            advanceSlots = emptyList(),
            throughTodayEligibility = course.attendanceEligibilityReason(),
            portalCourse = course,
        )
    }
    val elapsed = ArrayList<AttendanceSlot>(slots.size)
    val advance = ArrayList<AttendanceSlot>()
    for (slot in slots) {
        val date = parseSlotDateOrNull(slot.date) ?: continue
        if (date.isAfter(today)) {
            advance += slot
        } else {
            elapsed += slot
        }
    }
    if (advance.isEmpty()) {
        return CourseAttendancePartition(
            throughTodayCourse = course,
            elapsedSlots = elapsed,
            advanceSlots = emptyList(),
            throughTodayEligibility = course.attendanceEligibilityReason(),
            portalCourse = course,
        )
    }
    val hasPartialSlotHistory = course.conducted != null && course.conducted != slots.size
    val allCountsMissing = course.present == null && course.absent == null && course.conducted == null
    val derivedCourse = if (allCountsMissing || hasPartialSlotHistory) {
        course
    } else {
        course.copy(
            present = elapsed.count { it.present },
            absent = elapsed.count { !it.present },
            conducted = elapsed.size,
        )
    }
    val portalEligibility = course.attendanceEligibilityReason()
    val eligibility = when {
        allCountsMissing -> portalEligibility
        hasPartialSlotHistory -> AttendanceEligibilityReason.UNKNOWN_WEIGHTS
        elapsed.isEmpty() -> AttendanceEligibilityReason.ZERO_CONDUCTED
        portalEligibility == AttendanceEligibilityReason.COMPATIBLE -> AttendanceEligibilityReason.COMPATIBLE
        else -> portalEligibility
    }
    return CourseAttendancePartition(
        throughTodayCourse = derivedCourse,
        elapsedSlots = elapsed,
        advanceSlots = advance,
        throughTodayEligibility = eligibility,
        portalCourse = course,
    )
}

fun CourseSnapshot.throughTodayCourse(today: LocalDate): Course =
    partitionAttendance(today).throughTodayCourse

fun CourseSnapshot.advanceSlotCount(today: LocalDate): Int =
    partitionAttendance(today).advanceCount

fun CourseAttendancePartition.targetStats(
    targetPercent: Double = throughTodayCourse.threshold,
): AttendanceTargetStats? {
    if (throughTodayEligibility != AttendanceEligibilityReason.COMPATIBLE) return null
    val p = throughTodayCourse.present ?: return null
    val c = throughTodayCourse.conducted ?: return null
    return computeAttendanceTargetStats(p, c, targetPercent)
}

fun CourseAttendancePartition.classesNeededToReachTarget(): Int? {
    val shown = throughTodayCourse.shownPercent ?: return null
    if (shown >= throughTodayCourse.threshold) return null
    return targetStats(throughTodayCourse.threshold)?.consecutiveAttendNeeded
}

fun computeOverallAttendanceSummary(
    snapshots: List<CourseSnapshot>,
    today: LocalDate,
): OverallAttendanceSummary {
    val partitions = snapshots.map { it.partitionAttendance(today) }
    var compatiblePresent = 0
    var compatibleConducted = 0
    var compatibleCourseCount = 0
    var coursesWithAttendanceCount = 0
    val belowTarget = mutableListOf<Course>()

    for (partition in partitions) {
        val course = partition.throughTodayCourse
        val percent = course.shownPercent
        if (percent != null) {
            coursesWithAttendanceCount++
            if (percent < course.threshold) {
                belowTarget += course
            }
        }
        if (partition.throughTodayEligibility == AttendanceEligibilityReason.COMPATIBLE) {
            compatiblePresent += requireNotNull(course.present)
            compatibleConducted += requireNotNull(course.conducted)
            compatibleCourseCount++
        }
    }

    val overallPercent = if (compatibleConducted > 0) {
        100.0 * compatiblePresent / compatibleConducted
    } else {
        null
    }

    val total = partitions.size
    val missing = total - coursesWithAttendanceCount
    val incompatible = (coursesWithAttendanceCount - compatibleCourseCount).coerceAtLeast(0)

    return OverallAttendanceSummary(
        overallPercent = overallPercent,
        compatiblePresent = compatiblePresent,
        compatibleConducted = compatibleConducted,
        compatibleCourseCount = compatibleCourseCount,
        totalCourseCount = total,
        belowTargetCount = if (coursesWithAttendanceCount == 0) null else belowTarget.size,
        belowTargetCourses = belowTarget.sortedBy { it.code },
        coursesWithAttendanceCount = coursesWithAttendanceCount,
        missingAttendanceCount = missing,
        incompatibleCountCourseCount = incompatible,
    )
}

/**
 * Computes consecutive attended classes needed to reach [Course.threshold] when the course
 * has compatible counts and is currently below its threshold; returns null otherwise.
 */
fun classesNeededToReachTarget(course: Course): Int? {
    val shown = course.shownPercent ?: return null
    if (shown >= course.threshold) return null
    if (!course.hasCompatibleCounts()) return null
    val p = course.present ?: return null
    val c = course.conducted ?: return null
    val target = course.threshold
    if (target >= 100.0) return null

    var needed = ceil((target * c - 100.0 * p) / (100.0 - target)).toInt().coerceAtLeast(1)
    while (100.0 * (p + needed) / (c + needed) < target) {
        needed++
    }
    while (needed > 1 && 100.0 * (p + needed - 1) / (c + needed - 1) >= target) {
        needed--
    }
    return needed
}

fun normalizeProfileBranch(raw: String?): String? =
    raw?.trim()?.replace(Regex("\\s+"), " ")?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

fun normalizeProfileSection(raw: String?): String? =
    raw?.trim()?.replace(Regex("\\s+"), " ")?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

fun normalizeTimetableRoom(raw: String?): String? =
    raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }

fun normalizeTimetableBatch(raw: String?): String? =
    raw?.trim()?.replace(Regex("\\s+"), " ")?.uppercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }

fun normalizePlanLocation(raw: String?): String? =
    raw?.trim()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }

fun validateProfileMetadata(branch: String?, section: String?) {
    if (branch != null) {
        require(branch.length <= MAX_PROFILE_BRANCH_LENGTH) {
            "Enter a branch up to $MAX_PROFILE_BRANCH_LENGTH characters."
        }
        require(branch.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
            "Branch contains unsupported characters."
        }
    }
    if (section != null) {
        require(section.length <= MAX_PROFILE_SECTION_LENGTH) {
            "Enter a section up to $MAX_PROFILE_SECTION_LENGTH characters."
        }
        require(section.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
            "Section contains unsupported characters."
        }
    }
}

fun validatePlanFields(
    title: String,
    date: String,
    minute: Int?,
    endMinute: Int?,
    normalizedLocation: String?,
) {
    val cleanTitle = title.trim()
    require(cleanTitle.length in 1..100 && cleanTitle.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
        "Enter a valid title up to 100 characters."
    }
    require(parseSlotDateOrNull(date) != null) { "Enter a valid date." }
    require(minute == null || minute in 0..1439) { "Enter a valid time between 00:00 and 23:59." }
    if (endMinute != null) {
        require(minute != null && endMinute in (minute + 1)..1440) {
            "End time must be after start time."
        }
    }
    if (normalizedLocation != null) {
        require(normalizedLocation.length <= MAX_PLAN_LOCATION_LENGTH) {
            "Enter a location up to $MAX_PLAN_LOCATION_LENGTH characters."
        }
        require(normalizedLocation.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
            "Location contains unsupported characters."
        }
    }
}

fun portalTimetableEntryId(
    profileId: String,
    courseCode: String,
    dayOfWeek: Int,
    startMinute: Int,
    endMinute: Int,
    date: String? = null,
    batch: String? = null,
): String {
    val normalizedCode = courseCode.trim().uppercase(Locale.ROOT)
    val normalizedDate = date?.trim().orEmpty()
    val normalizedBatch = normalizeTimetableBatch(batch).orEmpty()
    val raw = if (normalizedDate.isEmpty() && normalizedBatch.isEmpty()) {
        "$profileId|$normalizedCode|$dayOfWeek|$startMinute|$endMinute"
    } else {
        "$profileId|$normalizedCode|$dayOfWeek|$startMinute|$endMinute|$normalizedDate|$normalizedBatch"
    }
    return "portal-tt-${sha256ShortHex(raw)}"
}

fun portalPlanItemId(sourceKey: String): String = "portal-evt-${sha256ShortHex(sourceKey)}"

private fun sha256ShortHex(input: String): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
        .digest(input.toByteArray(Charsets.UTF_8))
    return digest.take(16).joinToString("") { "%02x".format(Locale.ROOT, it) }
}

fun validateTimetableFields(
    dayOfWeek: Int,
    startMinute: Int,
    endMinute: Int,
    normalizedRoom: String?,
    source: EntrySource = EntrySource.MANUAL,
    normalizedDate: String? = null,
    normalizedBatch: String? = null,
) {
    require(dayOfWeek in 1..7) { "Select a valid day of the week." }
    require(startMinute in 0..1439) { "Enter a valid start time between 00:00 and 23:59." }
    require(endMinute in 1..1440 && endMinute > startMinute) {
        "End time must be after start time."
    }
    if (source == EntrySource.PORTAL) {
        require(normalizedDate != null) { "Portal timetable entries require an exact date." }
    } else {
        require(normalizedDate == null) { "Manual weekly classes cannot use a single calendar date." }
    }
    if (normalizedDate != null) {
        val parsed = parseSlotDateOrNull(normalizedDate)
        require(parsed != null && parsed.dayOfWeek.value == dayOfWeek) {
            "Timetable date does not match day of week."
        }
    }
    if (normalizedRoom != null) {
        require(normalizedRoom.length <= MAX_TIMETABLE_ROOM_LENGTH) {
            "Enter a room up to $MAX_TIMETABLE_ROOM_LENGTH characters."
        }
        require(normalizedRoom.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
            "Room contains unsupported characters."
        }
    }
    if (normalizedBatch != null) {
        require(normalizedBatch.length <= MAX_TIMETABLE_BATCH_LENGTH) {
            "Enter a batch up to $MAX_TIMETABLE_BATCH_LENGTH characters."
        }
        require(normalizedBatch.none { it.isISOControl() || Character.getType(it) == Character.FORMAT.toInt() }) {
            "Batch contains unsupported characters."
        }
    }
}

fun findTimetableOverlap(
    candidate: TimetableEntry,
    existing: List<TimetableEntry>,
): TimetableEntry? = existing
    .asSequence()
    .filter { other ->
        other.profileId == candidate.profileId &&
            other.dayOfWeek == candidate.dayOfWeek &&
            other.id != candidate.id &&
            when (candidate.source) {
                EntrySource.MANUAL -> other.source == EntrySource.MANUAL && other.date == null
                EntrySource.PORTAL -> other.source == EntrySource.PORTAL && other.date == candidate.date && other.batch == candidate.batch
            }
    }
    .sortedWith(compareBy<TimetableEntry> { it.startMinute }.thenBy { it.endMinute }.thenBy { it.id })
    .firstOrNull { other ->
        candidate.startMinute < other.endMinute && other.startMinute < candidate.endMinute
    }

fun formatTimeMinute(totalMinutes: Int): String {
    val clamped = totalMinutes.coerceIn(0, 1440)
    return String.format(Locale.US, "%02d:%02d", clamped / 60, clamped % 60)
}

fun parseTimeInput(raw: String, allow2400: Boolean = false): Int? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    val match = Regex("^(\\d{1,2})[:.](\\d{2})(?:\\s*([aApP][mM]))?$").matchEntire(trimmed) ?: return null
    val hourRaw = match.groupValues[1].toIntOrNull() ?: return null
    val minute = match.groupValues[2].toIntOrNull() ?: return null
    val amPm = match.groupValues[3]
    if (minute !in 0..59) return null

    val hour24 = if (amPm.isNotEmpty()) {
        if (hourRaw !in 1..12) return null
        val isPm = amPm.equals("pm", ignoreCase = true)
        when {
            hourRaw == 12 && !isPm -> 0
            hourRaw == 12 && isPm -> 12
            isPm -> hourRaw + 12
            else -> hourRaw
        }
    } else {
        if (allow2400 && hourRaw == 24 && minute == 0) return 1440
        if (hourRaw !in 0..23) return null
        hourRaw
    }
    return hour24 * 60 + minute
}

fun dayOfWeekShortName(dayOfWeek: Int, locale: Locale = Locale.getDefault()): String =
    DayOfWeek.of(dayOfWeek.coerceIn(1, 7)).getDisplayName(TextStyle.SHORT, locale)

fun dayOfWeekFullName(dayOfWeek: Int, locale: Locale = Locale.getDefault()): String =
    DayOfWeek.of(dayOfWeek.coerceIn(1, 7)).getDisplayName(TextStyle.FULL, locale)

enum class TimelineStatus {
    PAST,
    IN_PROGRESS,
    NEXT,
    UPCOMING,
}

data class TimelineItem(
    val entry: TimetableEntry,
    val course: Course,
    val status: TimelineStatus,
)

fun TimetableEntry.appliesToDate(date: LocalDate): Boolean {
    if (dayOfWeek != date.dayOfWeek.value) return false
    return when (source) {
        EntrySource.PORTAL -> this.date == date.toString()
        EntrySource.MANUAL -> this.date == null || this.date == date.toString()
    }
}

fun buildDayTimeline(
    date: LocalDate,
    now: LocalDateTime,
    entries: List<TimetableEntry>,
    coursesById: Map<String, Course>,
): List<TimelineItem> {
    val today = now.toLocalDate()
    val nowMinute = now.hour * 60 + now.minute
    val dayEntries = entries
        .filter { it.appliesToDate(date) && coursesById.containsKey(it.courseId) }
        .sortedWith(
            compareBy<TimetableEntry> { it.startMinute }
                .thenBy { it.endMinute }
                .thenBy { coursesById[it.courseId]?.code.orEmpty() }
                .thenBy { it.batch.orEmpty() }
                .thenBy { it.source.ordinal }
                .thenBy { it.id },
        )

    var assignedNext = false
    return dayEntries.map { entry ->
        val course = requireNotNull(coursesById[entry.courseId])
        val status = when {
            date.isBefore(today) -> TimelineStatus.PAST
            date.isAfter(today) -> TimelineStatus.UPCOMING
            entry.endMinute <= nowMinute -> TimelineStatus.PAST
            nowMinute in entry.startMinute until entry.endMinute -> TimelineStatus.IN_PROGRESS
            !assignedNext -> {
                assignedNext = true
                TimelineStatus.NEXT
            }
            else -> TimelineStatus.UPCOMING
        }
        TimelineItem(entry = entry, course = course, status = status)
    }
}

fun weekStartFor(date: LocalDate): LocalDate =
    date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

fun weekDates(weekStart: LocalDate): List<LocalDate> =
    List(7) { offset -> weekStart.plusDays(offset.toLong()) }

fun monthGridWeeks(month: YearMonth): List<List<LocalDate?>> {
    val firstDay = month.atDay(1)
    val leadingBlanks = firstDay.dayOfWeek.value - 1 // Monday = 0 .. Sunday = 6
    val totalDays = month.lengthOfMonth()
    val cells = ArrayList<LocalDate?>(leadingBlanks + totalDays + 6)
    repeat(leadingBlanks) { cells += null }
    for (day in 1..totalDays) {
        cells += month.atDay(day)
    }
    while (cells.size % 7 != 0) {
        cells += null
    }
    return cells.chunked(7)
}

fun scheduledWeekdays(
    entries: List<TimetableEntry>,
    coursesById: Map<String, Course>,
): Set<Int> = entries
    .asSequence()
    .filter {
        it.source == EntrySource.MANUAL &&
            it.date == null &&
            coursesById.containsKey(it.courseId) &&
            it.dayOfWeek in 1..7
    }
    .map { it.dayOfWeek }
    .toSet()

fun scheduledPortalDates(
    entries: List<TimetableEntry>,
    coursesById: Map<String, Course>,
): Set<LocalDate> = entries
    .asSequence()
    .filter { it.source == EntrySource.PORTAL && coursesById.containsKey(it.courseId) }
    .mapNotNull { entry -> entry.date?.let(::parseSlotDateOrNull) }
    .toSet()

fun hasScheduledClassesOnDate(
    date: LocalDate,
    manualWeekdays: Set<Int>,
    portalDates: Set<LocalDate>,
): Boolean = date.dayOfWeek.value in manualWeekdays || date in portalDates

internal fun meetsTargetCounts(present: Int, conducted: Int, targetPercent: Double): Boolean {
    if (conducted <= 0 || present !in 0..conducted) return false
    if (!targetPercent.isFinite() || targetPercent <= 0.0 || targetPercent > 100.0) return false
    val lhs = BigDecimal.valueOf(100L * present.toLong())
    val rhs = BigDecimal.valueOf(targetPercent).multiply(BigDecimal.valueOf(conducted.toLong()))
    return lhs >= rhs
}

data class AttendanceTargetStats(
    val present: Int,
    val conducted: Int,
    val targetPercent: Double,
    val countPercent: Double,
    val meetsTarget: Boolean,
    val consecutiveAttendNeeded: Int?,
    val consecutiveCanMiss: Int,
    val nextAbsencePercent: Double,
    val nextAbsenceDrop: Double,
    val nextAbsenceMeetsTarget: Boolean,
    val nextAttendPercent: Double,
)

/**
 * Computes exact equal-weight attendance target metrics for [present] out of [conducted] classes
 * against [targetPercent] in `(0, 100]`.
 *
 * Returns `consecutiveAttendNeeded = 0` when already meeting [targetPercent], and `null` when
 * [targetPercent] is `100.0` with `present < conducted` (unreachable with finite future classes).
 */
fun computeAttendanceTargetStats(
    present: Int,
    conducted: Int,
    targetPercent: Double,
): AttendanceTargetStats? {
    if (conducted <= 0 || present !in 0..conducted) return null
    if (!targetPercent.isFinite() || targetPercent <= 0.0 || targetPercent > 100.0) return null

    val countPercent = 100.0 * present / conducted
    val meetsTarget = meetsTargetCounts(present, conducted, targetPercent)
    val targetBd = BigDecimal.valueOf(targetPercent)
    val presentWeighted = BigDecimal.valueOf(100L * present.toLong())
    val targetWeighted = targetBd.multiply(BigDecimal.valueOf(conducted.toLong()))

    val consecutiveAttendNeeded: Int? = when {
        meetsTarget -> 0
        targetPercent >= 100.0 -> null
        else -> {
            val numerator = targetWeighted.subtract(presentWeighted)
            val denominator = BigDecimal.valueOf(100L).subtract(targetBd)
            if (denominator <= BigDecimal.ZERO) {
                null
            } else {
                val neededLong = numerator.divide(denominator, 0, java.math.RoundingMode.CEILING).toLong()
                if (neededLong > Int.MAX_VALUE.toLong()) null else neededLong.toInt().coerceAtLeast(1)
            }
        }
    }

    val consecutiveCanMiss: Int = when {
        !meetsTarget || targetPercent >= 100.0 -> 0
        else -> {
            val marginNumerator = presentWeighted.subtract(targetWeighted)
            val missLong = marginNumerator.divide(targetBd, 0, java.math.RoundingMode.FLOOR).toLong()
            missLong.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
        }
    }

    val nextAbsencePercent = 100.0 * present / (conducted + 1)
    val nextAbsenceDrop = (countPercent - nextAbsencePercent).coerceAtLeast(0.0)
    val nextAbsenceMeetsTarget = meetsTargetCounts(present, conducted + 1, targetPercent)
    val nextAttendPercent = 100.0 * (present + 1) / (conducted + 1)

    return AttendanceTargetStats(
        present = present,
        conducted = conducted,
        targetPercent = targetPercent,
        countPercent = countPercent,
        meetsTarget = meetsTarget,
        consecutiveAttendNeeded = consecutiveAttendNeeded,
        consecutiveCanMiss = consecutiveCanMiss,
        nextAbsencePercent = nextAbsencePercent,
        nextAbsenceDrop = nextAbsenceDrop,
        nextAbsenceMeetsTarget = nextAbsenceMeetsTarget,
        nextAttendPercent = nextAttendPercent,
    )
}

/**
 * Computes [AttendanceTargetStats] for [course] only when [Course.hasCompatibleCounts] holds;
 * suppresses unqualified estimates when counts are missing, contradictory, or weights are unknown.
 */
fun computeCourseTargetStats(
    course: Course,
    targetPercent: Double = course.threshold,
): AttendanceTargetStats? {
    if (!course.hasCompatibleCounts()) return null
    val p = course.present ?: return null
    val c = course.conducted ?: return null
    return computeAttendanceTargetStats(p, c, targetPercent)
}

data class RemainingClassesProjection(
    val remainingClasses: Int,
    val totalConducted: Int,
    val bestCasePresent: Int,
    val bestCasePercent: Double,
    val worstCasePercent: Double,
    val isTargetAchievable: Boolean,
    val minAttendRequired: Int?,
    val maxCanMiss: Int?,
)

/**
 * Computes end-of-term best-case, worst-case, and required attendance out of a user-estimated
 * [remainingClasses] count assuming equal session weights.
 */
fun computeRemainingClassesProjection(
    present: Int,
    conducted: Int,
    targetPercent: Double,
    remainingClasses: Int,
): RemainingClassesProjection? {
    if (conducted <= 0 || present !in 0..conducted || remainingClasses < 0) return null
    if (!targetPercent.isFinite() || targetPercent <= 0.0 || targetPercent > 100.0) return null

    val totalConductedLong = conducted.toLong() + remainingClasses.toLong()
    val bestCasePresentLong = present.toLong() + remainingClasses.toLong()
    if (totalConductedLong > Int.MAX_VALUE.toLong() || bestCasePresentLong > Int.MAX_VALUE.toLong()) return null

    val totalConducted = totalConductedLong.toInt()
    val bestCasePresent = bestCasePresentLong.toInt()
    val bestCasePercent = 100.0 * bestCasePresent / totalConducted
    val worstCasePercent = 100.0 * present / totalConducted
    val achievable = meetsTargetCounts(bestCasePresent, totalConducted, targetPercent)

    val minAttend = if (achievable) {
        val targetTotalWeighted = BigDecimal.valueOf(targetPercent)
            .multiply(BigDecimal.valueOf(totalConductedLong))
        val deficit = targetTotalWeighted.subtract(BigDecimal.valueOf(100L * present.toLong()))
        if (deficit <= BigDecimal.ZERO) {
            0
        } else {
            deficit.divide(BigDecimal.valueOf(100L), 0, java.math.RoundingMode.CEILING)
                .toInt()
                .coerceIn(0, remainingClasses)
        }
    } else {
        null
    }

    return RemainingClassesProjection(
        remainingClasses = remainingClasses,
        totalConducted = totalConducted,
        bestCasePresent = bestCasePresent,
        bestCasePercent = bestCasePercent,
        worstCasePercent = worstCasePercent,
        isTargetAchievable = achievable,
        minAttendRequired = minAttend,
        maxCanMiss = minAttend?.let { remainingClasses - it },
    )
}

data class WhatIfProjection(
    val projectedPresent: Int,
    val projectedConducted: Int,
    val projectedPercent: Double,
    val deltaPercent: Double?,
    val meetsGoal: Boolean,
    val meetsOfficialThreshold: Boolean,
    val goalStats: AttendanceTargetStats,
)

/**
 * Computes a transient equal-weight what-if projection after converting [recovered] absences to presents
 * and adding [addedMissed] missed future sessions without mutating persisted data.
 *
 * When starting from `0` conducted (`present == 0 && conducted == 0`), returns a projection once at
 * least one future class is added, with `deltaPercent = null` since no prior baseline percent existed.
 */
fun computeWhatIfProjection(
    present: Int,
    conducted: Int,
    goalPercent: Double,
    officialThreshold: Double,
    recovered: Int,
    addedMissed: Int,
): WhatIfProjection? {
    if (conducted < 0 || present !in 0..conducted || recovered !in 0..(conducted - present) || addedMissed < 0) return null
    if (!goalPercent.isFinite() || goalPercent <= 0.0 || goalPercent > 100.0) return null
    if (!officialThreshold.isFinite() || officialThreshold <= 0.0 || officialThreshold > 100.0) return null

    val projPresentLong = present.toLong() + recovered.toLong()
    val projConductedLong = conducted.toLong() + addedMissed.toLong()
    if (projConductedLong <= 0L) return null
    if (projPresentLong > Int.MAX_VALUE.toLong() || projConductedLong > Int.MAX_VALUE.toLong()) return null

    val projPresent = projPresentLong.toInt()
    val projConducted = projConductedLong.toInt()
    val baselinePercent = if (conducted > 0) 100.0 * present / conducted else null
    val projPercent = 100.0 * projPresent / projConducted
    val goalStats = computeAttendanceTargetStats(projPresent, projConducted, goalPercent) ?: return null

    return WhatIfProjection(
        projectedPresent = projPresent,
        projectedConducted = projConducted,
        projectedPercent = projPercent,
        deltaPercent = baselinePercent?.let { projPercent - it },
        meetsGoal = meetsTargetCounts(projPresent, projConducted, goalPercent),
        meetsOfficialThreshold = meetsTargetCounts(projPresent, projConducted, officialThreshold),
        goalStats = goalStats,
    )
}

enum class SimulationBaselineMode {
    /** Stored counts are consistent and compatible with reported percentage (or equal-weight). */
    EXACT_COUNTS,
    /** Stored counts are consistent, but reported percentage differs or weights are unconfirmed. */
    COUNT_ESTIMATE,
    /** Zero classes conducted so far (0/0 baseline; future-only simulation available). */
    ZERO_CONDUCTED,
    /** Counts are missing or contradictory; requires user-entered manual what-if counts. */
    REQUIRES_MANUAL_COUNTS,
}

data class CourseSimulationBaseline(
    val mode: SimulationBaselineMode,
    val present: Int?,
    val conducted: Int?,
    val eligibility: AttendanceEligibilityReason,
    val reportedPercent: Double?,
    val countPercent: Double?,
    val advanceCount: Int,
    val hasPartialSlotHistory: Boolean,
) {
    val hasUsableCounts: Boolean
        get() = (mode == SimulationBaselineMode.EXACT_COUNTS || mode == SimulationBaselineMode.COUNT_ESTIMATE) &&
            present != null && conducted != null && conducted > 0

    val isCountEstimate: Boolean
        get() = mode == SimulationBaselineMode.COUNT_ESTIMATE
}

/**
 * Resolves how [CourseAttendancePartition] drives course targets and what-if simulations
 * without fabricating baseline counts or mutating portal totals.
 */
fun CourseAttendancePartition.simulationBaseline(): CourseSimulationBaseline {
    val course = throughTodayCourse
    val eligibility = throughTodayEligibility
    val partialHistory = hasAdvanceEntries &&
        portalCourse.conducted != null &&
        course.conducted == portalCourse.conducted &&
        (elapsedSlots.size + advanceSlots.size) != portalCourse.conducted

    if (eligibility == AttendanceEligibilityReason.COMPATIBLE && course.hasConsistentPositiveCounts()) {
        val p = requireNotNull(course.present)
        val c = requireNotNull(course.conducted)
        return CourseSimulationBaseline(
            mode = SimulationBaselineMode.EXACT_COUNTS,
            present = p,
            conducted = c,
            eligibility = eligibility,
            reportedPercent = course.reportedPercent,
            countPercent = 100.0 * p / c,
            advanceCount = advanceCount,
            hasPartialSlotHistory = false,
        )
    }

    if ((eligibility == AttendanceEligibilityReason.REPORTED_COUNT_MISMATCH ||
            eligibility == AttendanceEligibilityReason.UNKNOWN_WEIGHTS) &&
        course.hasConsistentPositiveCounts()
    ) {
        val p = requireNotNull(course.present)
        val c = requireNotNull(course.conducted)
        return CourseSimulationBaseline(
            mode = SimulationBaselineMode.COUNT_ESTIMATE,
            present = p,
            conducted = c,
            eligibility = eligibility,
            reportedPercent = course.reportedPercent,
            countPercent = 100.0 * p / c,
            advanceCount = advanceCount,
            hasPartialSlotHistory = partialHistory,
        )
    }

    if (eligibility == AttendanceEligibilityReason.ZERO_CONDUCTED) {
        return CourseSimulationBaseline(
            mode = SimulationBaselineMode.ZERO_CONDUCTED,
            present = 0,
            conducted = 0,
            eligibility = eligibility,
            reportedPercent = course.reportedPercent,
            countPercent = null,
            advanceCount = advanceCount,
            hasPartialSlotHistory = false,
        )
    }

    return CourseSimulationBaseline(
        mode = SimulationBaselineMode.REQUIRES_MANUAL_COUNTS,
        present = null,
        conducted = null,
        eligibility = eligibility,
        reportedPercent = course.reportedPercent,
        countPercent = null,
        advanceCount = advanceCount,
        hasPartialSlotHistory = partialHistory,
    )
}

data class ManualWhatIfCountsResult(
    val present: Int? = null,
    val conducted: Int? = null,
    val presentError: String? = null,
    val conductedError: String? = null,
) {
    val isValid: Boolean
        get() = present != null && conducted != null && presentError == null && conductedError == null
}

/**
 * Validates optional user-entered baseline counts for courses whose portal counts are missing
 * or contradictory. Never fabricates defaults from empty inputs.
 */
fun validateManualWhatIfCounts(
    presentInput: String,
    conductedInput: String,
    maxCount: Int = MAX_WHATIF_COUNT,
): ManualWhatIfCountsResult {
    val pRaw = presentInput.trim()
    val cRaw = conductedInput.trim()

    val pParsed = if (pRaw.isEmpty()) null else parseNonNegativeCount(pRaw, maxCount)
    val cParsed = if (cRaw.isEmpty()) null else parseNonNegativeCount(cRaw, maxCount)

    var pErr = if (pRaw.isNotEmpty() && pParsed == null) "Enter 0–$maxCount" else null
    val cErr = if (cRaw.isNotEmpty() && cParsed == null) "Enter 0–$maxCount" else null

    if (pParsed != null && cParsed != null && pParsed > cParsed) {
        pErr = "Cannot exceed conducted"
    }

    val valid = pErr == null && cErr == null && pParsed != null && cParsed != null
    return ManualWhatIfCountsResult(
        present = if (valid) pParsed else null,
        conducted = if (valid) cParsed else null,
        presentError = pErr,
        conductedError = cErr,
    )
}

private fun parseNonNegativeCount(raw: String, max: Int): Int? {
    if (raw.isEmpty() || !raw.all { it in '0'..'9' }) return null
    val value = raw.toIntOrNull() ?: return null
    return value.takeIf { it in 0..max }
}

enum class DayAttendanceStatus {
    NONE,
    ALL_PRESENT,
    ALL_ABSENT,
    MIXED,
}

data class CourseDayAttendance(
    val date: LocalDate,
    val slots: List<AttendanceSlot>,
    val status: DayAttendanceStatus,
) {
    val presentCount: Int get() = slots.count { it.present }
    val absentCount: Int get() = slots.count { !it.present }
    fun isAdvance(today: LocalDate): Boolean = date.isAfter(today)
}

/**
 * Groups persisted Room [AttendanceSlot] records by calendar date, preserving multiple sessions
 * on the same day sorted chronologically by start and end time.
 */
fun groupCourseSlotsByDate(slots: List<AttendanceSlot>): Map<LocalDate, CourseDayAttendance> {
    val grouped = LinkedHashMap<LocalDate, MutableList<AttendanceSlot>>()
    for (slot in slots) {
        val date = parseSlotDateOrNull(slot.date) ?: continue
        grouped.getOrPut(date) { mutableListOf() }.add(slot)
    }
    val comparator = compareBy<AttendanceSlot> { it.startMinute }.thenBy { it.endMinute }.thenBy { it.occurrence }
    val result = LinkedHashMap<LocalDate, CourseDayAttendance>(grouped.size)
    for ((date, daySlots) in grouped) {
        val ordered = daySlots.sortedWith(comparator)
        val status = when {
            ordered.isEmpty() -> DayAttendanceStatus.NONE
            ordered.all { it.present } -> DayAttendanceStatus.ALL_PRESENT
            ordered.all { !it.present } -> DayAttendanceStatus.ALL_ABSENT
            else -> DayAttendanceStatus.MIXED
        }
        result[date] = CourseDayAttendance(date = date, slots = ordered, status = status)
    }
    return result
}

fun initialCourseCalendarDate(
    slotsByDate: Map<LocalDate, CourseDayAttendance>,
    today: LocalDate,
): LocalDate = slotsByDate.keys.maxOrNull() ?: today

fun monthAttendanceCounts(
    slotsByDate: Map<LocalDate, CourseDayAttendance>,
    month: YearMonth,
): Pair<Int, Int> {
    var present = 0
    var absent = 0
    for ((date, day) in slotsByDate) {
        if (YearMonth.from(date) == month) {
            present += day.presentCount
            absent += day.absentCount
        }
    }
    return present to absent
}

data class MonthAttendanceSummary(
    val elapsedPresent: Int,
    val elapsedAbsent: Int,
    val advanceCount: Int,
    val advancePresent: Int,
    val advanceAbsent: Int,
) {
    val elapsedTotal: Int get() = elapsedPresent + elapsedAbsent
}

fun monthAttendanceSummary(
    slotsByDate: Map<LocalDate, CourseDayAttendance>,
    month: YearMonth,
    today: LocalDate,
): MonthAttendanceSummary {
    var elapsedPresent = 0
    var elapsedAbsent = 0
    var advancePresent = 0
    var advanceAbsent = 0
    for ((date, day) in slotsByDate) {
        if (YearMonth.from(date) == month) {
            if (day.isAdvance(today)) {
                advancePresent += day.presentCount
                advanceAbsent += day.absentCount
            } else {
                elapsedPresent += day.presentCount
                elapsedAbsent += day.absentCount
            }
        }
    }
    return MonthAttendanceSummary(
        elapsedPresent = elapsedPresent,
        elapsedAbsent = elapsedAbsent,
        advanceCount = advancePresent + advanceAbsent,
        advancePresent = advancePresent,
        advanceAbsent = advanceAbsent,
    )
}
