package dev.msritian.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Switch
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.AttendanceBenchmarkBand
import dev.msritian.data.AttendanceEligibilityReason
import dev.msritian.data.AttendanceSlot
import dev.msritian.data.Course
import dev.msritian.data.CourseAttendancePartition
import dev.msritian.data.CourseDayAttendance
import dev.msritian.data.CourseSnapshot
import dev.msritian.data.CourseType
import dev.msritian.data.DayAttendanceStatus
import dev.msritian.data.MAX_WHATIF_COUNT
import dev.msritian.data.SimulationBaselineMode
import dev.msritian.data.attendanceBenchmarkBand
import dev.msritian.data.computeAttendanceTargetStats
import dev.msritian.data.computeWhatIfProjection
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.groupCourseSlotsByDate
import dev.msritian.data.hasConsistentPositiveCounts
import dev.msritian.data.initialCourseCalendarDate
import dev.msritian.data.isBelowTarget
import dev.msritian.data.meetsTargetCounts
import dev.msritian.data.monthAttendanceSummary
import dev.msritian.data.monthGridWeeks
import dev.msritian.data.weekDates
import dev.msritian.data.weekStartFor
import dev.msritian.data.parseSlotDateOrNull
import dev.msritian.data.partitionAttendance
import dev.msritian.data.simulationBaseline
import dev.msritian.data.validateManualWhatIfCounts
import dev.msritian.portal.PortalSyncEnvironment
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

private val GOAL_PRESETS = listOf(75.0, 85.0, 90.0)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CourseDetailScreen(
    snapshot: CourseSnapshot,
    today: LocalDate = PortalSyncEnvironment.currentDate(),
    syllabusSemester: Int? = null,
    list: LazyListState? = null,
    padding: PaddingValues = PaddingValues(0.dp),
    offscreen: () -> Boolean = { false },
    onBack: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val partition = remember(snapshot, today) { snapshot.partitionAttendance(today) }
    val course = partition.throughTodayCourse


    // Back navigation bar
    if (LocalPageControls.current != null) {
        syllabusSemester?.let { CourseSyllabusControl(course.code, it) }
    } else DetailPageHeader(stringResource(R.string.course_detail_back), course.name, "Back to courses", onBack,
        subtitle = course.code, backModifier = Modifier.testTag("course_detail_back_button")) {
        syllabusSemester?.let { CourseSyllabusAction(course.code, it) }
    }

    @Composable
    fun Overview() {
        if (course.type != CourseType.OTHER || course.attendanceIssue != null || course.sourceDate != null) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (course.type != CourseType.OTHER) {
                    Surface(
                        shape = MsritianTheme.shapes.badge,
                        color = colors.highlight,
                        contentColor = colors.text,
                    ) {
                        Text(
                            text = course.type.label,
                            style = MsritianTheme.typography.captionMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                course.attendanceIssue?.let { reason ->
                    Text(
                        attendanceIssueMessage(reason, hasHistory = course.conducted != null),
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                    )
                }
                course.sourceDate?.let { date ->
                    Text(
                        text = "Source date $date",
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                    )
                }
            }
        }

        CourseOverviewCard(partition = partition)
    }

    @Composable
    fun Calendar() {
        CourseCalendarCard(
            course = partition.portalCourse,
            slots = snapshot.slots,
            today = today,
        )
    }

    val recovery = remember(partition) { androidx.compose.runtime.mutableStateOf<Int?>(null) }
    if (list == null) {
        Overview()
        Calendar()
        CourseSimulationsSection(partition, recovery)
    } else {
        val summaryOnly = stageDetail(list, offscreen)
        LazyColumn(state = list, contentPadding = padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item("overview") { Column(verticalArrangement = Arrangement.spacedBy(16.dp)) { Overview() } }
            if (summaryOnly) return@LazyColumn
            item("calendar") { Calendar() }
            item("simulations") {
                Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    CourseSimulationsSection(partition, recovery)
                }
            }
        }
    }

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CourseOverviewCard(partition: CourseAttendancePartition) {
    val colors = MsritianTheme.colors
    val course = partition.throughTodayCourse
    val percent = course.shownPercent
    val band = remember(percent) { attendanceBenchmarkBand(percent) }
    val belowTarget = course.isBelowTarget()
    val eligibility = partition.throughTodayEligibility

    val benchmarkLabel = attendanceBenchmarkLabel(band, belowTarget, course.threshold)
    val statusLabel = when {
        percent == null -> "Target ${number(course.threshold)}%"
        belowTarget -> "Below ${number(course.threshold)}% target"
        else -> "Meets ${number(course.threshold)}% target"
    }
    val mismatch = attendanceCountMismatch(partition.portalCourse)
    val provenanceLabel = when {
        course.attendanceIssue != null -> "Reported by portal · history incomplete"
        course.conducted == 0 && !partition.hasAdvanceEntries -> "No classes conducted yet"
        course.reportedPercent != null && partition.hasAdvanceEntries && eligibility == AttendanceEligibilityReason.COMPATIBLE ->
            "Reported by portal · ${partition.advanceCount} in advance excluded"
        course.reportedPercent != null && partition.hasAdvanceEntries && eligibility == AttendanceEligibilityReason.ZERO_CONDUCTED ->
            "Reported by portal · ${partition.advanceCount} in advance"
        mismatch != null -> mismatch
        course.reportedPercent != null -> "Reported by portal"
        course.calculatedPercent != null ->
            "Calculated from counts"
        course.conducted == 0 ->
            "No classes conducted yet"
        else ->
            "Attendance unavailable"
    }

    GroupedCard(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (percent != null && band != null) {
                AttendanceRing(
                    percent = percent,
                    threshold = course.threshold,
                    size = 68.dp,
                    strokeWidth = 5.5.dp,
                    strokeColor = benchmarkRingColor(band, belowTarget, colors),
                )
            }
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = percent?.let { "${number(it)}%" } ?: "Unavailable",
                    style = MsritianTheme.typography.numericHero,
                    color = attendanceStatusTextColor(band, belowTarget, colors),
                    modifier = Modifier.testTag("course_detail_percent"),
                )
                Text(
                    text = statusLabel,
                    style = MsritianTheme.typography.subheadline,
                    color = if (belowTarget) attendanceStatusTextColor(band, belowTarget = true, colors) else colors.text,
                )
                benchmarkLabel?.let { label ->
                    Text(
                        text = label,
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                        modifier = Modifier.testTag("course_detail_benchmark"),
                    )
                }
                Text(
                    text = provenanceLabel,
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
            }
        }

        HairlineDivider()

        if (partition.hasAdvanceEntries) {
            Text(
                text = "Through today",
                style = MsritianTheme.typography.captionMedium,
                color = colors.muted,
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.highlight, MsritianTheme.shapes.small)
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            CountTile(
                label = "Present",
                value = course.present?.toString() ?: "—",
                modifier = Modifier
                    .weight(1f)
                    .testTag("course_detail_present_count"),
            )
            CountTile(
                label = "Absent",
                value = course.absent?.toString() ?: "—",
                modifier = Modifier
                    .weight(1f)
                    .testTag("course_detail_absent_count"),
            )
            CountTile(
                label = "Conducted",
                value = course.conducted?.toString() ?: "—",
                modifier = Modifier
                    .weight(1f)
                    .testTag("course_detail_conducted_count"),
            )
        }

        if (partition.hasAdvanceEntries) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.accentContainer.copy(alpha = 0.45f), MsritianTheme.shapes.small)
                    .border(1.dp, colors.accent.copy(alpha = 0.28f), MsritianTheme.shapes.small)
                    .padding(12.dp)
                    .testTag("course_detail_advance_summary"),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = "Recorded in advance: ${partition.advanceCount} (${partition.advancePresentCount} present · ${partition.advanceAbsentCount} absent)",
                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                    color = colors.onAccentContainer,
                    modifier = Modifier.testTag("course_detail_advance_count"),
                )
                val portalCourse = partition.portalCourse
                if (portalCourse.present != null && portalCourse.conducted != null) {
                    val absentLabel = portalCourse.absent?.let { " · $it absent" }.orEmpty()
                    Text(
                        text = "Portal recorded total: ${portalCourse.present}/${portalCourse.conducted} attended$absentLabel",
                        style = MsritianTheme.typography.caption.tabularFigures(),
                        color = colors.muted,
                        modifier = Modifier.testTag("course_detail_portal_total"),
                    )
                }
            }
        }
    }
}

internal fun attendanceIssueMessage(reason: String, hasHistory: Boolean): String {
    val detail = when (reason) {
        "ATT_COLUMNS" -> "The portal attendance table layout changed."
        "ATT_INDEX" -> "Some session row numbers from the portal couldn't be read."
        "ATT_DATE" -> "Some session dates from the portal couldn't be read."
        "ATT_STATUS" -> "Some present or absent labels from the portal couldn't be read."
        "ATT_TIME" -> "Some session times from the portal couldn't be read."
        "ATT_TIME_ORDER" -> "Some session time ranges from the portal were out of order."
        "ATT_DUPLICATE" -> "Duplicate attendance entries were returned by the portal."
        "ATT_COUNTS" -> "The portal attendance counts didn't match the session list."
        "ATT_EMPTY" -> "The portal didn't include individual session rows."
        "ATT_INCOMPLETE" -> "The portal attendance history was incomplete."
        else -> "The portal attendance history couldn't be verified."
    }
    val history = if (hasHistory) "Showing previous history." else "History unavailable."
    return "Portal percentage updated. $detail $history Predictions paused."
}

internal fun attendanceBenchmarkLabel(
    band: AttendanceBenchmarkBand?,
    belowTarget: Boolean,
    threshold: Double,
): String? = when {
    band == null -> null
    band == AttendanceBenchmarkBand.BELOW_75 && abs(threshold - 75.0) >= 0.01 ->
        "Below 75% benchmark"
    band == AttendanceBenchmarkBand.BETWEEN_75_85 && belowTarget ->
        "Meets 75% benchmark"
    band == AttendanceBenchmarkBand.BETWEEN_75_85 ->
        "Below 85% benchmark"
    else -> null
}

internal fun attendanceCountMismatch(course: Course): String? {
    val reported = course.reportedPercent?.takeIf { it.isFinite() } ?: return null
    if (!course.hasConsistentPositiveCounts()) return null
    val present = requireNotNull(course.present)
    val conducted = requireNotNull(course.conducted)
    val count = 100.0 * present / conducted
    val portalLabel = number(reported)
    val countLabel = number(count)
    val reportedDecimal = BigDecimal.valueOf(reported).stripTrailingZeros()
    val roundedCount = BigDecimal.valueOf(count).setScale(reportedDecimal.scale().coerceAtLeast(0), RoundingMode.HALF_UP)
    return if (portalLabel == countLabel || roundedCount.compareTo(reportedDecimal) == 0) null
    else "Portal shows $portalLabel%, your class count gives $countLabel%"
}

@Composable
private fun CountTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    Column(
        modifier = modifier,
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = value,
            style = MsritianTheme.typography.numericTitle,
            color = colors.text,
        )
        Text(
            text = label,
            style = MsritianTheme.typography.caption,
            color = colors.readableInk(colors.muted, colors.highlight),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
// Keep a stable origin while dragging. The selected date restores both pagers.
@Composable
private fun coursePeriodPager(target: Int, active: Boolean, onSettled: (Int) -> Unit): PagerState {
    val pager = remember { PagerState(currentPage = target, pageCount = { 200_001 }) }
    val select by rememberUpdatedState(onSettled)
    LaunchedEffect(pager, target, active) {
        if (pager.settledPage != target) pager.scrollToPage(target)
        if (active) {
            snapshotFlow { pager.settledPage }.collect { page ->
                if (page != target) select(page - target)
            }
        }
    }
    return pager
}

@Composable
internal fun CourseCalendarCard(
    course: Course,
    slots: List<AttendanceSlot>,
    today: LocalDate,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val dateFormatter = remember(locale) { DateTimeFormatter.ofPattern("EEEE d MMMM", locale) }
    val slotsByDate = remember(slots) { groupCourseSlotsByDate(slots) }
    val latestSlotDate = remember(slotsByDate, today) { initialCourseCalendarDate(slotsByDate, today) }

    var selectedDateIso by rememberSaveable(course.id) { mutableStateOf(today.toString()) }
    var expanded by rememberSaveable(course.id) { mutableStateOf(false) }
    val selectedDate = remember(selectedDateIso, today) {
        runCatching { LocalDate.parse(selectedDateIso) }.getOrElse { today }
    }
    val displayedMonth = YearMonth.from(selectedDate)
    val monthTitle = remember(displayedMonth, locale) {
        DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(displayedMonth.atDay(1))
    }
    val monthSummary = remember(slotsByDate, displayedMonth, today) {
        monthAttendanceSummary(slotsByDate, displayedMonth, today)
    }
    val hasAdvanceSlots = remember(slotsByDate, today) {
        slotsByDate.values.any { it.isAdvance(today) }
    }
    val weeks = remember(displayedMonth) { monthGridWeeks(displayedMonth) }
    fun showMonth(month: YearMonth) {
        val date = slotsByDate.keys
            .filter { YearMonth.from(it) == month }
            .maxOrNull()
            ?: if (YearMonth.from(today) == month) today else month.atDay(1)
        selectedDateIso = date.toString()
    }
    fun navigate(next: Boolean) {
        val step = if (next) 1L else -1L
        val anchor = LocalDate.parse(selectedDateIso)
        if (expanded) showMonth(YearMonth.from(anchor).plusMonths(step))
        else selectedDateIso = anchor.plusWeeks(step).toString()
    }
    val selectedDaySlots = remember(slotsByDate, selectedDate) {
        slotsByDate[selectedDate]?.slots.orEmpty()
    }

    GroupedCard(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        @Composable
        fun Step(forward: Boolean) {
            val period = if (expanded) "month" else "week"
            val direction = if (forward) "next" else "prev"
            DayStepButton(
                forward = forward,
                label = if (forward) "Next $period" else "Previous $period",
                modifier = Modifier.testTag("course_calendar_${direction}_$period"),
                onClick = { navigate(forward) },
            )
        }

        CalendarHeader(
            title = monthTitle,
            tagPrefix = "course_calendar",
            expanded = expanded,
            onToggle = { expanded = !expanded },
            shortcut = stringResource(if (slotsByDate.isEmpty()) R.string.home_calendar_today else R.string.course_detail_calendar_latest),
            shortcutTag = "course_calendar_latest_button",
            shortcutEnabled = selectedDate != latestSlotDate,
            onShortcut = { selectedDateIso = latestSlotDate.toString() },
        ) { forward ->
            if (expanded) Step(forward)
        }

        @Composable
        fun CalendarRow(week: List<LocalDate?>) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                week.forEach { date ->
                    if (date == null) {
                        Spacer(
                            Modifier
                                .weight(1f)
                                .height(MsritianButtonDefaults.MinTouchHeight),
                        )
                    } else {
                        val dayAttendance = slotsByDate[date]
                        CourseCalendarDayCell(
                            dateFormatter = dateFormatter,
                            date = date,
                            dayAttendance = dayAttendance,
                            isSelected = date == selectedDate,
                            isToday = date == today,
                            isAdvance = dayAttendance?.isAdvance(today) == true && dayAttendance.slots.isNotEmpty(),
                            modifier = Modifier.weight(1f),
                            onClick = { selectedDateIso = date.toString() },
                        )
                    }
                }
            }
        }
        val weekStart = weekStartFor(selectedDate)
        val origin = remember(course.id) { today }
        val weekOrigin = weekStartFor(origin)
        val monthOrigin = YearMonth.from(origin)
        val center = 100_000
        val weekPage = center + ChronoUnit.WEEKS.between(weekOrigin, weekStart).toInt()
        val monthPage = center + ChronoUnit.MONTHS.between(monthOrigin, displayedMonth).toInt()
        val weekPager = coursePeriodPager(weekPage, !expanded) { delta ->
            selectedDateIso = selectedDate.plusWeeks(delta.toLong()).toString()
        }
        val monthPager = coursePeriodPager(monthPage, expanded) { delta ->
            showMonth(displayedMonth.plusMonths(delta.toLong()))
        }
        CalendarGridTransition(
            monthExpanded = expanded,
            rowCount = weeks.size,
            selectedWeek = weeks.indexOfFirst { selectedDate in it }.coerceAtLeast(0),
            modifier = Modifier.testTag("course_calendar_grid"),
            weekContent = {
                HorizontalPager(weekPager, userScrollEnabled = !expanded) { page ->
                    CalendarRow(remember(weekOrigin, page) {
                        weekDates(weekOrigin.plusWeeks((page - center).toLong()))
                    })
                }
            },
            monthContent = {
                HorizontalPager(monthPager, userScrollEnabled = expanded) { page ->
                    val rows = remember(monthOrigin, page) {
                        monthGridWeeks(monthOrigin.plusMonths((page - center).toLong()))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        rows.forEach { CalendarRow(it) }
                    }
                }
            },
        )

        val summaryText = when {
            monthSummary.elapsedTotal > 0 && monthSummary.advanceCount > 0 ->
                "${monthSummary.elapsedPresent} present · ${monthSummary.elapsedAbsent} absent · ${monthSummary.advanceCount} in advance"
            monthSummary.elapsedTotal > 0 ->
                "${monthSummary.elapsedPresent} present · ${monthSummary.elapsedAbsent} absent"
            monthSummary.advanceCount > 0 ->
                "${monthSummary.advanceCount} recorded in advance"
            else ->
                "No recorded sessions"
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                if (!expanded) {
                    val range = remember(weekStart, locale) {
                        val format = DateTimeFormatter.ofPattern("d MMM", locale)
                        "${format.format(weekStart)} – ${format.format(weekStart.plusDays(6))}"
                    }
                    Text(range, style = MsritianTheme.typography.subheadline, color = colors.text)
                }
                Text(
                    text = if (expanded) summaryText else "Month total · $summaryText",
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                    modifier = Modifier.testTag("course_calendar_month_summary"),
                )
            }
            if (!expanded) {
                Step(false)
                Step(true)
            }
        }

        // Accessible legend pairing indicator shapes with explicit labels
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LegendItem(status = DayAttendanceStatus.ALL_PRESENT, label = "Present")
            LegendItem(status = DayAttendanceStatus.ALL_ABSENT, label = "Absent")
            LegendItem(status = DayAttendanceStatus.MIXED, label = "Mixed")
            if (hasAdvanceSlots) {
                LegendAdvanceItem(label = "Recorded in advance")
            }
        }

        HairlineDivider()

        val selectedDateTitle = remember(selectedDate, locale) {
            DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy", locale).format(selectedDate)
        }
        val selectedDayIsAdvance = selectedDate.isAfter(today) && selectedDaySlots.isNotEmpty()
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = selectedDateTitle,
                style = MsritianTheme.typography.subheadline,
                color = colors.text,
                modifier = Modifier.testTag("course_calendar_selected_date_label"),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (selectedDayIsAdvance) {
                    Surface(
                        shape = MsritianTheme.shapes.badge,
                        color = colors.accentContainer,
                        contentColor = colors.onAccentContainer,
                        modifier = Modifier.testTag("course_calendar_advance_badge"),
                    ) {
                        Text(
                            text = "Recorded in advance",
                            style = MsritianTheme.typography.captionMedium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
                Surface(
                    shape = MsritianTheme.shapes.badge,
                    color = colors.highlight,
                    contentColor = colors.text,
                ) {
                    Text(
                        text = if (selectedDaySlots.isEmpty()) {
                            "No sessions"
                        } else {
                            "${selectedDaySlots.size} ${if (selectedDaySlots.size == 1) "session" else "sessions"}"
                        },
                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        if (selectedDaySlots.isEmpty()) {
            Text(
                text = if (slots.isEmpty()) {
                    "No recorded sessions saved yet."
                } else {
                    "No recorded sessions on this date."
                },
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
                modifier = Modifier.testTag("course_calendar_empty_day"),
            )
        } else {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                selectedDaySlots.forEach { slot ->
                    val slotAdvance = parseSlotDateOrNull(slot.date)?.isAfter(today) == true
                    SessionSlotRow(slot = slot, isAdvance = slotAdvance)
                }
            }
        }

        val conductedCount = course.conducted ?: 0
        if (slots.isNotEmpty() && conductedCount > slots.size) {
            Text(
                text = "Showing ${slots.size} of $conductedCount conducted sessions.",
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
        }
    }
}

@Composable
private fun CourseCalendarDayCell(
    dateFormatter: DateTimeFormatter,
    date: LocalDate,
    dayAttendance: CourseDayAttendance?,
    isSelected: Boolean,
    isToday: Boolean,
    isAdvance: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val status = dayAttendance?.status ?: DayAttendanceStatus.NONE

    val description = buildString {
        append(dateFormatter.format(date))
        if (isToday) append(", today")
        if (dayAttendance == null || dayAttendance.slots.isEmpty()) {
            append(", no recorded sessions")
        } else {
            val total = dayAttendance.slots.size
            append(", $total ${if (total == 1) "session" else "sessions"}")
            if (isAdvance) append(", recorded in advance")
            if (dayAttendance.presentCount > 0) append(", ${dayAttendance.presentCount} present")
            if (dayAttendance.absentCount > 0) append(", ${dayAttendance.absentCount} absent")
        }
        if (isSelected) append(", selected")
    }

    CalendarDateButton(
        day = date.dayOfMonth,
        isSelected = isSelected,
        isToday = isToday,
        description = description,
        modifier = modifier.testTag("course_calendar_day_$date"),
        isAdvance = isAdvance,
        onClick = onClick,
    ) {
        DayStatusGlyph(status = status, selected = isSelected)
    }
}

@Composable
private fun DayStatusGlyph(
    status: DayAttendanceStatus,
    selected: Boolean,
) {
    val colors = MsritianTheme.colors
    val presentColor = if (selected) colors.onAccent else colors.success
    val absentColor = if (selected) colors.onAccent else colors.error

    when (status) {
        DayAttendanceStatus.NONE -> Spacer(Modifier.size(6.dp))
        DayAttendanceStatus.ALL_PRESENT -> {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(presentColor),
            )
        }
        DayAttendanceStatus.ALL_ABSENT -> {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .border(1.5.dp, absentColor, CircleShape),
            )
        }
        DayAttendanceStatus.MIXED -> {
            Row(
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .clip(CircleShape)
                        .background(presentColor),
                )
                Box(
                    modifier = Modifier
                        .size(5.dp)
                        .border(1.5.dp, absentColor, CircleShape),
                )
            }
        }
    }
}

@Composable
private fun LegendItem(
    status: DayAttendanceStatus,
    label: String,
) {
    val colors = MsritianTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DayStatusGlyph(status = status, selected = false)
        Text(
            text = label,
            style = MsritianTheme.typography.caption,
            color = colors.readableInk(colors.muted, colors.highlight),
        )
    }
}

@Composable
private fun LegendAdvanceItem(label: String) {
    val colors = MsritianTheme.colors
    Row(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(MsritianTheme.shapes.small)
                .background(colors.accentContainer.copy(alpha = 0.35f))
                .border(1.dp, colors.accent.copy(alpha = 0.55f), MsritianTheme.shapes.small),
        )
        Text(
            text = label,
            style = MsritianTheme.typography.caption,
            color = colors.readableInk(colors.muted, colors.highlight),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SessionSlotRow(
    slot: AttendanceSlot,
    isAdvance: Boolean,
) {
    val colors = MsritianTheme.colors
    val durationMin = (slot.endMinute - slot.startMinute).coerceAtLeast(0)
    val badgeBg = if (slot.present) colors.successContainer else colors.errorContainer
    val badgeFg = if (slot.present) colors.onSuccessContainer else colors.onErrorContainer
    val statusText = if (slot.present) "Present" else "Absent"

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MsritianTheme.shapes.small)
            .background(if (isAdvance) colors.accentContainer.copy(alpha = 0.25f) else colors.highlight)
            .border(
                1.dp,
                if (isAdvance) colors.accent.copy(alpha = 0.35f) else colors.border,
                MsritianTheme.shapes.small,
            )
            .testTag("course_session_${slot.date}_${slot.startMinute}_${slot.endMinute}")
            .semantics(mergeDescendants = true) {}
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = if (slot.startMinute < 0) "Time unavailable" else "${formatTimeMinute(slot.startMinute)} – ${formatTimeMinute(slot.endMinute)}",
                style = MsritianTheme.typography.numericBody,
                color = colors.text,
            )
            Text(
                text = listOfNotNull(
                    if (slot.startMinute < 0) "Date only" else "$durationMin min",
                    if (slot.inferredTime) "Estimated time" else null,
                    if (isAdvance) "Recorded in advance" else null,
                ).joinToString(" · "),
                style = MsritianTheme.typography.caption.tabularFigures(),
                color = if (isAdvance) colors.onAccentContainer else colors.muted,
            )
        }
        Surface(
            shape = MsritianTheme.shapes.badge,
            color = badgeBg,
            contentColor = badgeFg,
        ) {
            Text(
                text = statusText,
                style = MsritianTheme.typography.captionMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun CourseSimulationsSection(
    partition: CourseAttendancePartition,
    recoveryState: androidx.compose.runtime.MutableState<Int?>,
) {
    val colors = MsritianTheme.colors
    val course = partition.throughTodayCourse
    val baseline = remember(partition) { partition.simulationBaseline() }
    val officialThreshold = course.threshold.coerceIn(0.01, 100.0)
    val sliderMin = remember(officialThreshold) {
        minOf(50, floor(officialThreshold).toInt()).coerceIn(1, 99)
    }

    var storedGoal by rememberSaveable(course.id) { mutableDoubleStateOf(officialThreshold) }
    val personalGoal = LocalTour.current?.let { 85.0 + (it.motion.value * 7).roundToInt() } ?: storedGoal
    var manualPresentInput by rememberSaveable(course.id) { mutableStateOf("") }
    var manualConductedInput by rememberSaveable(course.id) { mutableStateOf("") }
    var whatIfMiss by rememberSaveable(course.id) { mutableIntStateOf(0) }

    val isGoalCustomized = abs(personalGoal - officialThreshold) >= 0.01
    val manualValidation = remember(baseline.mode, manualPresentInput, manualConductedInput) {
        if (baseline.mode == SimulationBaselineMode.REQUIRES_MANUAL_COUNTS) {
            validateManualWhatIfCounts(manualPresentInput, manualConductedInput)
        } else {
            null
        }
    }

    val originalPresent = when (baseline.mode) {
        SimulationBaselineMode.EXACT_COUNTS,
        SimulationBaselineMode.COUNT_ESTIMATE,
        -> baseline.present
        SimulationBaselineMode.ZERO_CONDUCTED -> 0
        SimulationBaselineMode.REQUIRES_MANUAL_COUNTS -> manualValidation?.present
    }
    val activeConducted = when (baseline.mode) {
        SimulationBaselineMode.EXACT_COUNTS,
        SimulationBaselineMode.COUNT_ESTIMATE,
        -> baseline.conducted
        SimulationBaselineMode.ZERO_CONDUCTED -> 0
        SimulationBaselineMode.REQUIRES_MANUAL_COUNTS -> manualValidation?.conducted
    }

    val limit = if (originalPresent != null && activeConducted != null) {
        (activeConducted - originalPresent).coerceAtLeast(0)
    } else 0
    // null means off. Replacing the underlying counts discards the temporary scenario.
    var recovery by recoveryState
    val recovered = recovery ?: 0
    val activePresent = originalPresent?.plus(recovered)

    val targetStats = remember(activePresent, activeConducted, personalGoal) {
        if (activePresent != null && activeConducted != null && activeConducted > 0) {
            computeAttendanceTargetStats(activePresent, activeConducted, personalGoal)
        } else {
            null
        }
    }
    val whatIf = remember(
        originalPresent,
        activeConducted,
        personalGoal,
        officialThreshold,
        recovered,
        whatIfMiss,
    ) {
        if (originalPresent != null && activeConducted != null) {
            computeWhatIfProjection(
                present = originalPresent,
                conducted = activeConducted,
                goalPercent = personalGoal,
                officialThreshold = officialThreshold,
                recovered = recovered,
                addedMissed = whatIfMiss,
            )
        } else {
            null
        }
    }

    GroupedCard(
        modifier = Modifier.testTag("course_detail_target_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Attendance target",
                style = MsritianTheme.typography.headline,
                color = colors.text,
            )
            SliderResetAction(
                isGoalCustomized, "Use default ${number(officialThreshold)}%", Modifier.testTag("goal_reset_button"),
                onClick = { storedGoal = officialThreshold },
            )
        }

        when (baseline.mode) {
            SimulationBaselineMode.COUNT_ESTIMATE -> Unit
            SimulationBaselineMode.EXACT_COUNTS -> if (baseline.advanceCount > 0) {
                Text(
                    text = "Uses ${baseline.present}/${baseline.conducted} elapsed · ${baseline.advanceCount} advance excluded",
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                    modifier = Modifier.testTag("goal_official_threshold_label"),
                )
            }
            SimulationBaselineMode.ZERO_CONDUCTED -> {
                val zeroNote = if (baseline.advanceCount > 0) {
                    "0 elapsed through today (${baseline.advanceCount} in advance)"
                } else {
                    "0 conducted so far"
                }
                Text(
                    text = zeroNote,
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                    modifier = Modifier.testTag("simulation_zero_conducted_note"),
                )
            }
            SimulationBaselineMode.REQUIRES_MANUAL_COUNTS -> {
                val missingNote = when (baseline.eligibility) {
                    AttendanceEligibilityReason.CONTRADICTORY_COUNTS ->
                        "Stored counts conflict · enter starting counts"
                    else -> if (course.attendanceIssue != null) {
                        "History incomplete. Enter starting counts for a manual estimate."
                    } else if (course.conducted != null && course.conducted > 0) {
                        "Attended count missing (conducted: ${course.conducted}) — enter starting counts"
                    } else {
                        "Counts unavailable · enter starting counts"
                    }
                }
                Surface(
                    shape = MsritianTheme.shapes.small,
                    color = colors.highlight,
                    contentColor = colors.readableInk(colors.muted, colors.highlight),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("simulation_manual_counts_prompt"),
                ) {
                    Text(
                        text = missingNote,
                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    )
                }
            }
        }

        // Quick target presets (75%, 85%, 90%) + fine slider
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                GOAL_PRESETS.forEach { preset ->
                    val selected = abs(personalGoal - preset) < 0.01
                    AppFilterChip(
                        selected = selected,
                        onClick = { storedGoal = preset },
                        modifier = Modifier
                            .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                            .testTag("goal_preset_${preset.toInt()}"),
                        label = {
                            Text(
                                text = "${preset.toInt()}%",
                                style = MsritianTheme.typography.captionMedium.tabularFigures(),
                            )
                        },
                    )
                }
            }
            Text(
                text = "${number(personalGoal)}%",
                style = MsritianTheme.typography.numericTitle,
                color = colors.accentText,
                modifier = Modifier.testTag("goal_value_label"),
            )
        }

        Column(Modifier.tourAnchor(QuickTourStep.ATTENDANCE), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            if (LocalTour.current != null && targetStats != null) {
                val result = if (targetStats.meetsTarget) "Can miss ${targetStats.consecutiveCanMiss}"
                    else "Attend ${targetStats.consecutiveAttendNeeded}"
                Text("Example · ${personalGoal.roundToInt()}% · $result", style = MsritianTheme.typography.headline)
            }
            GlassSlider(
                value = LocalTour.current?.let { 85f + it.motion.value * 7f } ?: personalGoal.toFloat().coerceIn(sliderMin.toFloat(), 100f),
                onValueChange = { raw ->
                    storedGoal = raw.roundToInt().toDouble().coerceIn(sliderMin.toDouble(), 100.0)
                },
                valueRange = sliderMin.toFloat()..100f, tickStep = 1f,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("goal_slider")
                    .semantics {
                        contentDescription = "Personal attendance goal, ${number(personalGoal)} percent"
                    },
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "$sliderMin%",
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                )
                Text(
                    text = "100%",
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                )
            }
        }

        if (baseline.mode == SimulationBaselineMode.REQUIRES_MANUAL_COUNTS) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                AppTextField(
                    value = manualPresentInput,
                    onValueChange = {
                        if (it != manualPresentInput) recovery = null
                        manualPresentInput = it
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_whatif_present_input"),
                    label = { Text("Attended") },
                    placeholder = { Text("e.g. 16") },
                    isError = manualValidation?.presentError != null,
                    supportingText = manualValidation?.presentError?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Next,
                    ),
                )
                AppTextField(
                    value = manualConductedInput,
                    onValueChange = {
                        if (it != manualConductedInput) recovery = null
                        manualConductedInput = it
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("manual_whatif_conducted_input"),
                    label = { Text("Conducted") },
                    placeholder = { Text("e.g. 20") },
                    isError = manualValidation?.conductedError != null,
                    supportingText = manualValidation?.conductedError?.let { err -> { Text(err) } },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                )
            }
        }

        if (targetStats != null && activeConducted != null && activePresent != null) {
            val estTag = if (baseline.isCountEstimate) " (est.)" else ""
            val consecutiveText = when {
                targetStats.meetsTarget && targetStats.consecutiveCanMiss > 0 ->
                    "Can miss ${targetStats.consecutiveCanMiss} ${if (targetStats.consecutiveCanMiss == 1) "class" else "classes"} at ${number(personalGoal)}%$estTag."
                targetStats.meetsTarget ->
                    "Attend next class to keep ${number(personalGoal)}%$estTag."
                targetStats.consecutiveAttendNeeded != null ->
                    "Attend the next ${targetStats.consecutiveAttendNeeded} ${if (targetStats.consecutiveAttendNeeded == 1) "class" else "classes"} to reach ${number(personalGoal)}%$estTag."
                else ->
                    "${number(personalGoal)}% is unreachable (${activeConducted - activePresent} already missed)."
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(colors.highlight, MsritianTheme.shapes.small)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val highlightMuted = colors.readableInk(colors.muted, colors.highlight)
                val goalBand = attendanceBenchmarkBand(100.0 * activePresent / activeConducted)
                Text(
                    text = consecutiveText,
                    style = MsritianTheme.typography.bodySecondary.tabularFigures(),
                    color = if (targetStats.meetsTarget) colors.text else attendanceStatusTextColor(goalBand, belowTarget = true, colors),
                    modifier = Modifier.testTag("goal_consecutive_summary"),
                )
                val nextAbsStr = "${number(targetStats.nextAbsencePercent)}% (${formatSignedPercentDelta(-targetStats.nextAbsenceDrop)})"
                val nextBand = attendanceBenchmarkBand(targetStats.nextAbsencePercent)
                Text(
                    text = "Next miss: $nextAbsStr",
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = if (targetStats.nextAbsenceMeetsTarget) highlightMuted else attendanceStatusTextColor(nextBand, belowTarget = true, colors),
                    modifier = Modifier.testTag("goal_next_absence_impact"),
                )
            }
        }
    }

    GroupedCard(
        modifier = Modifier.testTag("course_detail_simulator_card"),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        val canResetSim = recovery != null || whatIfMiss > 0 ||
            manualPresentInput.isNotEmpty() || manualConductedInput.isNotEmpty()
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.course_detail_whatif_title),
                style = MsritianTheme.typography.headline,
                color = colors.text,
            )
            TertiaryButton(
                onClick = {
                    recovery = null
                    whatIfMiss = 0
                    manualPresentInput = ""
                    manualConductedInput = ""
                },
                enabled = canResetSim,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                modifier = Modifier.testTag("whatif_reset_button"),
            ) {
                Text(stringResource(R.string.course_detail_reset))
            }
        }

        if (limit > 0 && originalPresent != null && activeConducted != null && activePresent != null) {
            Row(
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .testTag("recovery_toggle")
                    .toggleable(
                        value = recovery != null,
                        role = Role.Switch,
                        onValueChange = tactileToggle { recovery = if (it) 0 else null },
                    ),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    "Can you recover missed attendance?",
                    modifier = Modifier.weight(1f),
                    style = MsritianTheme.typography.bodySecondary,
                    color = colors.text,
                )
                Switch(checked = recovery != null, onCheckedChange = null, colors = settingsSwitchColors())
            }
            if (recovery != null) {
                WhatIfStepperRow(
                    label = "Recover absences",
                    count = recovered,
                    maximum = limit,
                    tagPrefix = "whatif_recover",
                    onDecrement = { recovery = (recovered - 1).coerceAtLeast(0) },
                    onIncrement = { recovery = (recovered + 1).coerceAtMost(limit) },
                )
                Column(
                    modifier = Modifier.fillMaxWidth()
                        .background(colors.highlight, MsritianTheme.shapes.small)
                        .padding(12.dp).testTag("recovery_summary"),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "Local prediction · $recovered of $limit recovered",
                        style = MsritianTheme.typography.captionMedium, color = colors.accentText,
                    )
                    Text(
                        "${number(100.0 * originalPresent / activeConducted)}% → " +
                            "${number(100.0 * activePresent / activeConducted)}%",
                        style = MsritianTheme.typography.numericTitle, color = colors.text,
                    )
                    Text(
                        "$activePresent present · ${limit - recovered} absent · $activeConducted total",
                        style = MsritianTheme.typography.bodySecondary, color = colors.text,
                    )
                    Text(
                        "For this calculation only. Your portal and dashboard stay unchanged.",
                        style = MsritianTheme.typography.caption, color = colors.muted,
                    )
                }
            }
        }

        WhatIfStepperRow(
            label = "Future missed",
            count = whatIfMiss,
            tagPrefix = "whatif_miss",
            onDecrement = { if (whatIfMiss > 0) whatIfMiss-- },
            onIncrement = { if (whatIfMiss < MAX_WHATIF_COUNT) whatIfMiss++ },
        )

        if (activePresent == null || activeConducted == null) return@GroupedCard

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(colors.highlight, MsritianTheme.shapes.small)
                .padding(12.dp)
                .testTag("whatif_result_box"),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val highlightMuted = colors.readableInk(colors.muted, colors.highlight)
            when {
                whatIf == null -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "—",
                            style = MsritianTheme.typography.numericHero,
                            color = highlightMuted,
                            modifier = Modifier.testTag("whatif_projected_percent"),
                        )
                        Text(
                            text = "0 / 0 classes",
                            style = MsritianTheme.typography.caption.tabularFigures(),
                            color = highlightMuted,
                            modifier = Modifier.testTag("whatif_projected_counts"),
                        )
                    }
                }
                else -> {
                    val projectedBand = attendanceBenchmarkBand(whatIf.projectedPercent)
                    val projectedColor = if (whatIf.meetsGoal) colors.text else attendanceStatusTextColor(projectedBand, belowTarget = true, colors)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${number(whatIf.projectedPercent)}%",
                            style = MsritianTheme.typography.numericHero,
                            color = projectedColor,
                            modifier = Modifier.testTag("whatif_projected_percent"),
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            val statusText = when {
                                recovered == 0 && whatIfMiss == 0 -> "Current"
                                whatIf.deltaPercent != null -> formatSignedPercentDelta(whatIf.deltaPercent)
                                else -> "Simulated"
                            }
                            val statusColor = when {
                                recovered == 0 && whatIfMiss == 0 -> highlightMuted
                                whatIf.deltaPercent == null -> colors.readableInk(colors.accentText, colors.highlight)
                                whatIf.deltaPercent >= 0 -> colors.readableInk(colors.success, colors.highlight)
                                else -> colors.errorText
                            }
                            Text(
                                text = statusText,
                                style = MsritianTheme.typography.captionMedium.tabularFigures(),
                                color = statusColor,
                            )
                            val countSuffix = when (baseline.mode) {
                                SimulationBaselineMode.COUNT_ESTIMATE -> " (est.)"
                                SimulationBaselineMode.REQUIRES_MANUAL_COUNTS -> " (manual)"
                                else -> ""
                            }
                            Text(
                                text = "${whatIf.projectedPresent} / ${whatIf.projectedConducted} classes$countSuffix",
                                style = MsritianTheme.typography.caption.tabularFigures(),
                                color = highlightMuted,
                                modifier = Modifier.testTag("whatif_projected_counts"),
                            )
                        }
                    }

                    val goalLine = if (whatIf.meetsGoal) {
                        "Meets ${number(personalGoal)}% · can miss ${whatIf.goalStats.consecutiveCanMiss} more"
                    } else {
                        whatIf.goalStats.consecutiveAttendNeeded?.let { need ->
                            "Below ${number(personalGoal)}% · attend $need more"
                        } ?: "Below ${number(personalGoal)}% · unreachable"
                    }
                    Text(
                        text = goalLine,
                        style = MsritianTheme.typography.bodySecondary.tabularFigures(),
                        color = projectedColor,
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WhatIfStepperRow(
    label: String,
    count: Int,
    tagPrefix: String,
    maximum: Int = MAX_WHATIF_COUNT,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
) {
    val colors = MsritianTheme.colors
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MsritianTheme.typography.bodySecondary,
            color = colors.text,
            modifier = Modifier.padding(end = 12.dp),
        )
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SecondaryButton(
                hapticEnabled = false,
                onClick = onDecrement,
                enabled = count > 0,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .size(48.dp)
                    .testTag("${tagPrefix}_minus")
                    .semantics { contentDescription = "Decrease $label" },
            ) {
                Text("-", style = MsritianTheme.typography.title2)
            }
            Text(
                text = count.toString(),
                style = MsritianTheme.typography.numericTitle,
                color = colors.text,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .widthIn(min = 32.dp)
                    .testTag("${tagPrefix}_count"),
            )
            SecondaryButton(
                hapticEnabled = false,
                onClick = onIncrement,
                enabled = count < maximum,
                contentPadding = PaddingValues(0.dp),
                modifier = Modifier
                    .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                    .size(48.dp)
                    .testTag("${tagPrefix}_plus")
                    .semantics { contentDescription = "Increase $label" },
            ) {
                Text("+", style = MsritianTheme.typography.title2)
            }
        }
    }
}

@Composable
internal fun BackChevronGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.9.dp.toPx()
        val path = Path().apply {
            moveTo(size.width * 0.65f, size.height * 0.18f)
            lineTo(size.width * 0.28f, size.height * 0.50f)
            lineTo(size.width * 0.65f, size.height * 0.82f)
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

internal fun formatSignedPercentDelta(delta: Double): String = when {
    abs(delta) < 0.005 -> "0%"
    delta > 0.0 -> "+${number(delta)}%"
    else -> "-${number(-delta)}%"
}
