package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R
import dev.msritian.data.AttendanceBenchmarkBand
import dev.msritian.data.Course
import dev.msritian.data.CourseAttendancePartition
import dev.msritian.data.OverallAttendanceSummary
import dev.msritian.data.PlanItem
import dev.msritian.data.PlanKind
import dev.msritian.data.SmartCountdownState
import dev.msritian.data.SmartDaySchedule
import dev.msritian.data.SmartScheduledClass
import dev.msritian.data.SmartTimetableIndex
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartTimetableStore
import dev.msritian.data.TimetableEntry
import dev.msritian.data.attendanceBenchmarkBand
import dev.msritian.data.buildSmartTimetableIndex
import dev.msritian.data.classesNeededToReachTarget
import dev.msritian.data.computeOverallAttendanceSummary
import dev.msritian.data.computeSmartCountdown
import dev.msritian.data.dayOfWeekShortName
import dev.msritian.data.monthGridWeeks
import dev.msritian.data.partitionAttendance
import dev.msritian.data.rememberSmartTimetableOverrides
import dev.msritian.data.resolveSmartDaySchedule
import dev.msritian.data.weekDates
import dev.msritian.data.weekStartFor
import dev.msritian.portal.PortalSyncEnvironment
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private object HomeSpacing {
    val LabelGap = 4.dp
    val ItemGap = 8.dp
    val SectionGap = 12.dp
    val CardInset = 16.dp
    val ProgressHeight = 8.dp
    val IndicatorSize = 8.dp
    val IconSize = 20.dp
    val DateHeight = 56.dp
    val CourseHeight = 64.dp
}

private const val WEEK_PAGE_COUNT = 201
private const val INITIAL_WEEK_PAGE = 100
private const val MONTH_PAGE_COUNT = 49
private const val INITIAL_MONTH_PAGE = 24

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreen(
    state: DashboardState,
    busy: Boolean,
    error: String?,
    syncStatusMessage: String?,
    today: LocalDate = PortalSyncEnvironment.currentDate(),
    onSyncClick: () -> Unit,
    openPlanner: () -> Unit,
    onAddClass: (dayOfWeek: Int) -> Unit,
    onEditClass: (TimetableEntry) -> Unit,
    attendanceTarget: Int,
    onAttendanceTargetChange: (Int) -> Unit,
    onOpenBelowTargetCourses: (Int?) -> Unit,
    onOpenCourse: (courseId: String) -> Unit,
) {
    val colors = MsritianTheme.colors
    val active = state.profile
    val firstName = homeGreetingTitle(active, state.account?.id, state.profiles)
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()

    val now by produceState(initialValue = LocalDateTime.now(PortalSyncEnvironment.clock()), today) {
        while (true) {
            val current = LocalDateTime.now(PortalSyncEnvironment.clock())
            value = if (current.toLocalDate() != today) {
                today.atTime(current.toLocalTime())
            } else {
                current
            }
            val millisIntoMinute = (value.second * 1_000L) + (value.nano / 1_000_000L)
            val delayMs = (60_000L - millisIntoMinute).coerceIn(1_000L, 60_000L)
            delay(delayMs)
        }
    }
    var lastDefaultTodayIso by rememberSaveable { mutableStateOf(today.toString()) }
    var selectedDateIso by rememberSaveable { mutableStateOf(today.toString()) }
    LaunchedEffect(today) {
        val newIso = today.toString()
        if (selectedDateIso == lastDefaultTodayIso) {
            selectedDateIso = newIso
        }
        lastDefaultTodayIso = newIso
    }
    val selectedDate = remember(selectedDateIso, today) {
        runCatching { LocalDate.parse(selectedDateIso) }.getOrElse { today }
    }
    var monthExpanded by rememberSaveable { mutableStateOf(false) }

    HomeHeader(
        firstName = firstName,
        syncStatusMessage = syncStatusMessage,
        lastSyncAt = state.lastSyncAt,
        currentYear = today.year,
        busy = busy,
        onSyncClick = onSyncClick,
    )

    if (error != null) {
        NoticeBanner(tone = NoticeTone.ERROR) {
            Text(error)
        }
    }

    if (active == null) {
        GroupedCard(verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap)) {
            Text(
                text = stringResource(R.string.home_no_synced_semester),
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
        }
        return
    }

    val context = LocalContext.current
    val homeScope = rememberCoroutineScope()
    val overrides = rememberSmartTimetableOverrides(active.id)
    val partitions = remember(state.courses, today) {
        state.courses.map { it.partitionAttendance(today) }
    }
    val partitionsById = remember(partitions) {
        partitions.associateBy { it.throughTodayCourse.id }
    }
    val courses = remember(partitions) { partitions.map { it.throughTodayCourse } }
    val coursesById = remember(courses) { courses.associateBy { it.id } }
    val advanceEntryCount = remember(partitions) { partitions.sumOf { it.advanceCount } }
    val summary = remember(state.courses, today) {
        computeOverallAttendanceSummary(state.courses, today)
    }
    val smartIndex = remember(active.id, state.timetable, coursesById, state.plans, overrides) {
        buildSmartTimetableIndex(
            entries = state.timetable,
            coursesById = coursesById,
            plans = state.plans,
            overrides = overrides,
            profileId = active.id,
        )
    }
    val todaySmartDay = remember(today, now, smartIndex) {
        resolveSmartDaySchedule(today, now, smartIndex)
    }
    val selectedSmartDay = remember(selectedDate, now, smartIndex) {
        resolveSmartDaySchedule(selectedDate, now, smartIndex)
    }
    val countdownState = remember(now, smartIndex, state.portalSyncStatus) {
        computeSmartCountdown(now, smartIndex, state.portalSyncStatus)
    }
    var smartOverrideRequest by remember { mutableStateOf<SmartOverrideSheetRequest?>(null) }

    OverallAttendanceCard(
        courses = courses,
        target = attendanceTarget,
        onTargetChange = onAttendanceTargetChange,
        summary = summary,
        advanceEntryCount = advanceEntryCount,
        todaySchedule = todaySmartDay,
        countdownState = countdownState,
        hasTimetable = state.timetable.isNotEmpty() || overrides.isNotEmpty(),
        onOpenBelowTargetCourses = onOpenBelowTargetCourses,
    )

    SmartNextClassCard(
        countdownState = countdownState,
        now = now,
        today = today,
        onSelectDate = { date -> selectedDateIso = date.toString() },
        onOpenPlanner = openPlanner,
    )

    val pendingPlans = remember(state.plans) { state.plans.filterNot { it.completed } }
    val selectedPlans = remember(pendingPlans, selectedDate) {
        val day = selectedDate.toString()
        pendingPlans.filter { it.date == day }
    }
    CalendarScheduleCard(
        today = today,
        now = now,
        selectedDate = selectedDate,
        monthExpanded = monthExpanded,
        smartIndex = smartIndex,
        selectedSmartDay = selectedSmartDay,
        courses = courses,
        coursesById = coursesById,
        plans = selectedPlans,
        animatorsEnabled = animatorsEnabled,
        onSelectDate = { date -> selectedDateIso = date.toString() },
        onToggleMonth = { monthExpanded = !monthExpanded },
        onAddClass = onAddClass,
        onEditClass = onEditClass,
        onOpenPlanner = openPlanner,
        onAdjustClass = { smartOverrideRequest = it },
        onRestoreOverride = { override ->
            homeScope.launch { SmartTimetableStore.removeOverride(context, active.id, override.id) }
        },
    )

    if (summary.belowTargetCourses.isNotEmpty()) {
        NeedsAttentionCard(
            belowTargetCourses = summary.belowTargetCourses,
            partitionsById = partitionsById,
            onOpenBelowTargetCourses = { onOpenBelowTargetCourses(null) },
            onOpenCourse = onOpenCourse,
        )
    }
    if (selectedDate == today) HomePlans(pendingPlans, today, openPlanner)

    smartOverrideRequest?.let { request ->
        SmartTimetableOverrideSheet(
            request = request,
            profileId = active.id,
            courses = courses,
            smartIndex = smartIndex,
            today = today,
            busy = busy,
            onDismiss = { smartOverrideRequest = null },
            onOpenOriginalEntry = onEditClass,
        )
    }
}

// The dark accent only reaches 4.06:1 against the card surface for small text.
@Composable
private fun homeActionTextColor(): Color {
    val colors = MsritianTheme.colors
    return if (colors.surface.luminance() < 0.5f) colors.onAccentContainer else colors.accent
}

private fun formatGreetingFirstName(firstName: String?, locale: Locale): String? {
    val trimmed = firstName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return trimmed
        .lowercase(locale)
        .replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
        }
}

private fun formatSyncUpdatedLabel(
    lastSyncAt: Long,
    currentYear: Int,
    locale: Locale,
    zoneId: ZoneId = PortalSyncEnvironment.clock().zone,
): String {
    val zoned = Instant.ofEpochMilli(lastSyncAt).atZone(zoneId)
    val pattern = if (zoned.year == currentYear) "d MMM, h:mm a" else "d MMM yyyy, h:mm a"
    val raw = DateTimeFormatter.ofPattern(pattern, locale).format(zoned)
    val formatted = if (locale.language == Locale.ENGLISH.language) {
        raw.replace(" AM", " am")
            .replace(" PM", " pm")
            .replace("\u202FAM", "\u202Fam")
            .replace("\u202FPM", "\u202Fpm")
    } else {
        raw
    }
    return "Updated $formatted"
}

@Composable
private fun HomeHeader(
    firstName: String?,
    syncStatusMessage: String?,
    lastSyncAt: Long?,
    currentYear: Int,
    busy: Boolean,
    onSyncClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val welcomeBack = stringResource(R.string.home_empty_title)
    val displayFirstName = remember(firstName, locale) {
        formatGreetingFirstName(firstName, locale)
    }
    val syncStatus = remember(syncStatusMessage, lastSyncAt, currentYear, locale) {
        when {
            !syncStatusMessage.isNullOrBlank() -> syncStatusMessage
            lastSyncAt != null -> formatSyncUpdatedLabel(lastSyncAt, currentYear, locale)
            else -> null
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
        ) {
            Text(
                text = welcomeBack,
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            Text(
                text = displayFirstName ?: "Hi!",
                style = MaterialTheme.typography.headlineLarge,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .testTag(if (displayFirstName != null) "home_greeting_name" else "home_greeting_title")
                    .semantics { heading() },
            )
            if (syncStatus != null) {
                Text(
                    text = syncStatus,
                    style = MsritianTheme.typography.caption,
                    color = if (!syncStatusMessage.isNullOrBlank()) homeActionTextColor() else colors.muted,
                    modifier = Modifier.testTag("home_sync_status"),
                )
            }
        }
        SyncSemesterButton(
            busy = busy,
            onClick = onSyncClick,
            modifier = Modifier.testTag("home_sync_semester_button"),
        )
    }
}

private data class OverallAttendanceStatusSpec(
    val label: String,
    val indicatorColor: Color,
)

private fun formatOverallCoverageText(
    summary: OverallAttendanceSummary,
    advanceEntryCount: Int,
): String = buildString {
    when {
        summary.totalCourseCount == 0 -> append("No synced courses yet")
        summary.compatibleCourseCount > 0 ->
            append("Based on ${summary.compatibleCourseCount} of ${summary.totalCourseCount} courses")
        summary.missingAttendanceCount == summary.totalCourseCount -> append("No attendance recorded")
        else -> append("No comparable class counts")
    }
    if (advanceEntryCount > 0) append(" · $advanceEntryCount recorded in advance")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverallAttendanceCard(
    courses: List<Course>,
    target: Int,
    onTargetChange: (Int) -> Unit,
    summary: OverallAttendanceSummary,
    advanceEntryCount: Int,
    todaySchedule: SmartDaySchedule,
    countdownState: SmartCountdownState,
    hasTimetable: Boolean,
    onOpenBelowTargetCourses: (Int?) -> Unit,
) {
    val colors = MsritianTheme.colors
    val overallPercent = summary.overallPercent
    val statusSpec = when (attendanceBenchmarkBand(overallPercent)) {
        AttendanceBenchmarkBand.AT_OR_ABOVE_85 -> OverallAttendanceStatusSpec(
            label = stringResource(
                if (overallPercent == 85.0) R.string.home_overall_status_at_85
                else R.string.home_overall_status_above_85
            ),
            indicatorColor = colors.accent,
        )
        AttendanceBenchmarkBand.BETWEEN_75_85 -> OverallAttendanceStatusSpec(
            label = stringResource(R.string.home_overall_status_below_85),
            indicatorColor = colors.warning,
        )
        AttendanceBenchmarkBand.BELOW_75 -> OverallAttendanceStatusSpec(
            label = stringResource(R.string.home_overall_status_below_75),
            indicatorColor = colors.error,
        )
        null -> null
    }
    val coverageText = remember(summary, advanceEntryCount) {
        formatOverallCoverageText(summary, advanceEntryCount)
    }
    val todaySubtext = remember(todaySchedule, countdownState, hasTimetable) {
        formatSmartTodaySubtext(todaySchedule, countdownState, hasTimetable)
    }
    val belowTargetCount = remember(courses, target) {
        courses.count { it.isBelowHomeTarget(target) }
    }
    val chooseTargetLabel = stringResource(R.string.home_choose_attendance_target)
    var choosingTarget by rememberSaveable { mutableStateOf(false) }

    if (choosingTarget) {
        AttendanceTargetDialog(
            currentTarget = target,
            onSelectTarget = { selected ->
                onTargetChange(selected)
                choosingTarget = false
            },
            onDismiss = { choosingTarget = false },
        )
    }

    val heroValueStyle = MsritianTheme.typography.numericHero.copy(
        fontSize = 44.sp,
        lineHeight = 50.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum, cv05",
    )
    val barAccessibilityDescription = if (overallPercent != null && statusSpec != null) {
        stringResource(
            R.string.home_overall_bar_accessibility,
            number(overallPercent),
            statusSpec.label,
        )
    } else {
        stringResource(R.string.home_overall_bar_unavailable_accessibility)
    }
    val stackStatCells = LocalDensity.current.fontScale >= 1.3f

    GroupedCard(
        modifier = Modifier.testTag("home_overall_attendance_card"),
        contentPadding = PaddingValues(HomeSpacing.CardInset),
        verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.home_overall_attendance_label),
                style = MsritianTheme.typography.captionMedium,
                color = colors.muted,
            )
            if (statusSpec != null) {
                OverallStatusBadge(statusSpec)
            }
        }

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        ) {
            Text(
                text = overallPercent?.let { "${number(it)}%" } ?: "—",
                style = heroValueStyle,
                color = if (overallPercent != null) colors.text else colors.muted,
                modifier = Modifier.testTag("home_overall_attendance_value"),
            )

            OverallAttendanceBenchmarkBar(
                percent = overallPercent,
                fillColor = colors.accent,
                accessibilityDescription = barAccessibilityDescription,
            )

            Text(
                text = coverageText,
                style = MsritianTheme.typography.caption.tabularFigures(),
                color = colors.muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("home_attendance_coverage"),
            )
        }

        HairlineDivider()

        val belowTargetLabel = stringResource(R.string.home_overall_below_target_label, target)
        val belowTargetValue = if (summary.coursesWithAttendanceCount > 0) belowTargetCount.toString() else "—"
        val belowTargetCaption = stringResource(R.string.home_overall_below_target_caption)
        val belowTargetColor = when {
            summary.coursesWithAttendanceCount == 0 -> colors.muted
            belowTargetCount > 0 -> colors.error
            else -> colors.text
        }
        val classesTodayLabel = stringResource(R.string.home_classes_today_label)
        val classesTodayValue = todaySchedule.activeClasses.size.toString()

        val belowTargetCell: @Composable (Modifier) -> Unit = { baseModifier ->
            StatCell(
                label = belowTargetLabel,
                value = belowTargetValue,
                caption = belowTargetCaption,
                valueColor = belowTargetColor,
                modifier = baseModifier
                    .testTag("home_below_target_action")
                    .combinedClickable(
                        role = Role.Button,
                        onLongClickLabel = chooseTargetLabel,
                        onLongClick = { choosingTarget = true },
                        onClick = { onOpenBelowTargetCourses(target) },
                    ),
                valueModifier = Modifier.testTag("home_below_target_count"),
            )
        }
        val classesTodayCell: @Composable (Modifier) -> Unit = { baseModifier ->
            StatCell(
                label = classesTodayLabel,
                value = classesTodayValue,
                caption = todaySubtext,
                valueColor = colors.text,
                modifier = baseModifier,
                valueModifier = Modifier.testTag("home_classes_today_count"),
            )
        }

        if (stackStatCells) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
            ) {
                belowTargetCell(Modifier.fillMaxWidth())
                HairlineDivider()
                classesTodayCell(Modifier.fillMaxWidth())
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(IntrinsicSize.Min),
                horizontalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
            ) {
                belowTargetCell(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(colors.border),
                )
                classesTodayCell(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun OverallStatusBadge(status: OverallAttendanceStatusSpec) {
    val colors = MsritianTheme.colors
    Surface(
        shape = MsritianTheme.shapes.badge,
        color = colors.highlight,
        border = BorderStroke(1.dp, colors.border),
        modifier = Modifier
            .testTag("home_overall_attendance_status")
            .semantics(mergeDescendants = true) {},
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(HomeSpacing.IndicatorSize)
                    .clip(CircleShape)
                    .background(status.indicatorColor),
            )
            Text(
                text = status.label,
                style = MsritianTheme.typography.captionMedium,
                color = colors.text,
            )
        }
    }
}

@Composable
private fun OverallAttendanceBenchmarkBar(
    percent: Double?,
    fillColor: Color,
    accessibilityDescription: String,
) {
    val colors = MsritianTheme.colors
    val fillFraction = percent
        ?.takeIf { it.isFinite() }
        ?.let { (it / 100.0).toFloat().coerceIn(0f, 1f) }
        ?: 0f

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(HomeSpacing.ProgressHeight)
                .clip(CircleShape)
                .testTag("home_attendance_progress_bar")
                .semantics {
                    contentDescription = accessibilityDescription
                    if (percent != null && percent.isFinite()) {
                        progressBarRangeInfo = ProgressBarRangeInfo(
                            current = percent.toFloat().coerceIn(0f, 100f),
                            range = 0f..100f,
                        )
                    }
                },
        ) {
            val radius = size.height / 2f
            drawRect(color = colors.border)
            val fillWidth = (size.width * fillFraction).coerceIn(0f, size.width)
            if (fillWidth > 0f) {
                drawRoundRect(
                    color = fillColor,
                    topLeft = Offset.Zero,
                    size = Size(fillWidth, size.height),
                    cornerRadius = CornerRadius(radius, radius),
                )
            }
            val tickWidth = 2.dp.toPx()
            for (tickFraction in listOf(0.75f, 0.85f)) {
                val tickX = size.width * tickFraction
                val covered = fillWidth >= tickX + tickWidth / 2f
                drawRect(
                    color = if (covered) colors.surface else colors.muted,
                    topLeft = Offset(tickX - tickWidth / 2f, 0f),
                    size = Size(tickWidth, size.height),
                )
            }
        }

        Layout(
            modifier = Modifier.fillMaxWidth(),
            content = {
                Text(
                    text = "75",
                    style = MsritianTheme.typography.micro.tabularFigures(),
                    color = colors.muted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("home_attendance_tick_75"),
                )
                Text(
                    text = "85",
                    style = MsritianTheme.typography.micro.tabularFigures(),
                    color = colors.muted,
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier.testTag("home_attendance_tick_85"),
                )
            },
        ) { measurables, constraints ->
            val childConstraints = constraints.copy(minWidth = 0, minHeight = 0)
            val p75 = measurables[0].measure(childConstraints)
            val p85 = measurables[1].measure(childConstraints)
            val width = constraints.maxWidth
            val height = maxOf(p75.height, p85.height)
            val minGapPx = 4.dp.roundToPx()

            val tick75X = (width * 0.75f).roundToInt()
            val tick85X = (width * 0.85f).roundToInt()
            val maxX75 = (width - p75.width).coerceAtLeast(0)
            val maxX85 = (width - p85.width).coerceAtLeast(0)

            var x75 = (tick75X - p75.width / 2).coerceIn(0, maxX75)
            var x85 = (tick85X - p85.width / 2).coerceIn(0, maxX85)

            // Keep tick labels anchored near 75% and 85% while preventing collisions at larger font scales.
            val overlap = (x75 + p75.width + minGapPx) - x85
            if (overlap > 0) {
                val rightRoom = (maxX85 - x85).coerceAtLeast(0)
                val pushRight = minOf((overlap + 1) / 2, rightRoom)
                x85 += pushRight
                x75 = (x85 - minGapPx - p75.width).coerceAtLeast(0)
                if (x75 + p75.width + minGapPx > x85) {
                    x85 = (x75 + p75.width + minGapPx).coerceAtMost(maxX85)
                }
            }

            layout(width, height) {
                p75.place(x75, 0)
                p85.place(x85, 0)
            }
        }
    }
}

@Composable
private fun StatCell(
    label: String,
    value: String,
    caption: String,
    valueColor: Color,
    modifier: Modifier = Modifier,
    valueModifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    Column(
        modifier = modifier
            .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
            .padding(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
    ) {
        Text(
            text = label,
            style = MsritianTheme.typography.captionMedium.copy(fontSize = 14.sp, lineHeight = 20.sp),
            color = colors.muted,
        )
        Text(
            text = value,
            style = MsritianTheme.typography.numericTitle.copy(fontSize = 26.sp, lineHeight = 32.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            modifier = valueModifier,
        )
        Text(
            text = caption,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MsritianTheme.typography.caption.tabularFigures(),
            color = colors.muted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AttendanceTargetDialog(
    currentTarget: Int,
    onSelectTarget: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val colors = MsritianTheme.colors
    var customInput by rememberSaveable(currentTarget) {
        mutableStateOf(if (currentTarget == 75 || currentTarget == 85) "" else currentTarget.toString())
    }
    var attemptedSubmit by rememberSaveable(currentTarget) { mutableStateOf(false) }

    val parsedCustom = parseCustomAttendanceTarget(customInput)
    val showValidationError = when {
        customInput.isNotEmpty() -> parsedCustom == null
        attemptedSubmit -> true
        else -> false
    }

    fun submitCustom() {
        attemptedSubmit = true
        if (parsedCustom != null) {
            onSelectTarget(parsedCustom)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = colors.surface,
        titleContentColor = colors.text,
        textContentColor = colors.muted,
        title = {
            Text(
                text = stringResource(R.string.home_choose_attendance_target),
                style = MsritianTheme.typography.title2,
                color = colors.text,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap)) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                    verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                ) {
                    for (option in listOf(75, 85)) {
                        val isSelected = currentTarget == option && customInput.isBlank()
                        FilterChip(
                            selected = isSelected,
                            onClick = { onSelectTarget(option) },
                            modifier = Modifier
                                .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                .testTag("home_target_preset_$option"),
                            shape = MsritianTheme.shapes.small,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.surface,
                                labelColor = colors.text,
                                selectedContainerColor = colors.accentContainer,
                                selectedLabelColor = colors.onAccentContainer,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = colors.input,
                                selectedBorderColor = colors.accent,
                            ),
                            label = {
                                Text(
                                    text = stringResource(R.string.home_attendance_target_percent, option),
                                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                                )
                            },
                        )
                    }
                }

                AppTextField(
                    value = customInput,
                    onValueChange = { raw ->
                        customInput = raw.filterNot(Char::isISOControl).take(12)
                    },
                    modifier = Modifier.testTag("home_target_custom_input"),
                    label = { Text(stringResource(R.string.home_overall_target_custom_label)) },
                    placeholder = { Text(stringResource(R.string.home_overall_target_custom_placeholder)) },
                    isError = showValidationError,
                    supportingText = {
                        Text(
                            text = if (showValidationError) {
                                stringResource(R.string.home_overall_target_custom_error)
                            } else {
                                stringResource(R.string.home_overall_target_custom_helper)
                            },
                        )
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Number,
                        imeAction = ImeAction.Done,
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = { submitCustom() },
                    ),
                )
            }
        },
        confirmButton = {
            TertiaryButton(
                onClick = ::submitCustom,
                modifier = Modifier.testTag("home_target_apply_button"),
            ) {
                Text(stringResource(R.string.home_overall_target_apply))
            }
        },
        dismissButton = {
            TertiaryButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("home_target_cancel_button"),
            ) {
                Text(stringResource(R.string.onboarding_cancel), color = colors.muted)
            }
        },
    )
}

private sealed interface SmartDayEntry {
    val minute: Int
    data class ClassSession(val item: SmartScheduledClass) : SmartDayEntry {
        override val minute = item.entry.startMinute
    }
    data class PlanEvent(val item: PlanItem) : SmartDayEntry {
        override val minute = item.minute ?: -1
    }
}

private fun buildSmartDayScheduleEntries(
    classes: List<SmartScheduledClass>,
    plans: List<PlanItem>,
): List<SmartDayEntry> = buildList<SmartDayEntry> {
    // Stable sorting puts untimed plans first and events before classes at the same time.
    plans.forEach { add(SmartDayEntry.PlanEvent(it)) }
    classes.forEach { add(SmartDayEntry.ClassSession(it)) }
}.sortedBy { it.minute }

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarScheduleCard(
    today: LocalDate,
    now: LocalDateTime,
    selectedDate: LocalDate,
    monthExpanded: Boolean,
    smartIndex: SmartTimetableIndex,
    selectedSmartDay: SmartDaySchedule,
    courses: List<Course>,
    coursesById: Map<String, Course>,
    plans: List<PlanItem>,
    animatorsEnabled: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onToggleMonth: () -> Unit,
    onAddClass: (dayOfWeek: Int) -> Unit,
    onEditClass: (TimetableEntry) -> Unit,
    onOpenPlanner: () -> Unit,
    onAdjustClass: (SmartOverrideSheetRequest) -> Unit,
    onRestoreOverride: (SmartTimetableOverride) -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val scope = rememberCoroutineScope()
    val baseWeekStart = remember(today) { weekStartFor(today) }
    val baseMonth = remember(today) { YearMonth.from(today) }

    val initialWeekPage = remember {
        (INITIAL_WEEK_PAGE + ChronoUnit.WEEKS.between(baseWeekStart, weekStartFor(selectedDate)).toInt())
            .coerceIn(0, WEEK_PAGE_COUNT - 1)
    }
    val weekPagerState = rememberPagerState(initialPage = initialWeekPage, pageCount = { WEEK_PAGE_COUNT })

    val initialMonthPage = remember {
        (INITIAL_MONTH_PAGE + ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(selectedDate)).toInt())
            .coerceIn(0, MONTH_PAGE_COUNT - 1)
    }
    val monthPagerState = rememberPagerState(initialPage = initialMonthPage, pageCount = { MONTH_PAGE_COUNT })

    val currentSelectedDate by rememberUpdatedState(selectedDate)
    var programmaticWeekScroll by remember { mutableStateOf(false) }

    LaunchedEffect(selectedDate, baseWeekStart) {
        val targetWeek = (INITIAL_WEEK_PAGE + ChronoUnit.WEEKS.between(baseWeekStart, weekStartFor(selectedDate)).toInt())
            .coerceIn(0, WEEK_PAGE_COUNT - 1)
        if (weekPagerState.currentPage != targetWeek) {
            programmaticWeekScroll = true
            try {
                if (animatorsEnabled) weekPagerState.animateScrollToPage(targetWeek)
                else weekPagerState.scrollToPage(targetWeek)
            } finally {
                programmaticWeekScroll = false
            }
        }
        val targetMonth = (INITIAL_MONTH_PAGE + ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(selectedDate)).toInt())
            .coerceIn(0, MONTH_PAGE_COUNT - 1)
        if (monthPagerState.currentPage != targetMonth && !monthPagerState.isScrollInProgress) {
            monthPagerState.scrollToPage(targetMonth)
        }
    }

    LaunchedEffect(weekPagerState, baseWeekStart) {
        snapshotFlow { Triple(weekPagerState.settledPage, weekPagerState.isScrollInProgress, programmaticWeekScroll) }
            .filter { (_, scrolling, programmatic) -> !scrolling && !programmatic }
            .distinctUntilChanged()
            .collect { (page, _, _) ->
                val settledWeek = baseWeekStart.plusWeeks((page - INITIAL_WEEK_PAGE).toLong())
                val latestSelected = currentSelectedDate
                if (weekStartFor(latestSelected) != settledWeek) {
                    val shifted = settledWeek.plusDays((latestSelected.dayOfWeek.value - 1).toLong())
                    onSelectDate(shifted)
                }
            }
    }

    val displayedMonth = if (monthExpanded) {
        baseMonth.plusMonths((monthPagerState.currentPage - INITIAL_MONTH_PAGE).toLong())
    } else {
        YearMonth.from(selectedDate)
    }
    val monthTitle = remember(displayedMonth, locale) {
        DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(displayedMonth.atDay(1))
    }
    val selectedDateLabel = remember(today, selectedDate, locale) {
        val pattern = if (selectedDate.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
        val dateText = DateTimeFormatter.ofPattern(pattern, locale).format(selectedDate)
        when (selectedDate) {
            today -> "Today · $dateText"
            today.plusDays(1) -> "Tomorrow · $dateText"
            today.minusDays(1) -> "Yesterday · $dateText"
            else -> dateText
        }
    }

    GroupedCard(
        modifier = Modifier.testTag("home_calendar_schedule_card"),
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = HomeSpacing.CardInset, end = HomeSpacing.CardInset, top = HomeSpacing.CardInset, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        ) {
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = monthTitle,
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                    modifier = Modifier
                        .padding(end = 8.dp)
                        .testTag("home_calendar_month_label"),
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TertiaryButton(
                        onClick = {
                            onSelectDate(today)
                            scope.launch {
                                if (animatorsEnabled) weekPagerState.animateScrollToPage(INITIAL_WEEK_PAGE)
                                else weekPagerState.scrollToPage(INITIAL_WEEK_PAGE)
                                if (monthExpanded) {
                                    if (animatorsEnabled) monthPagerState.animateScrollToPage(INITIAL_MONTH_PAGE)
                                    else monthPagerState.scrollToPage(INITIAL_MONTH_PAGE)
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("home_calendar_today_button"),
                    ) {
                        Text(
                            text = stringResource(R.string.home_calendar_today),
                            style = MsritianTheme.typography.action,
                            color = homeActionTextColor(),
                            maxLines = 1,
                        )
                    }

                    TertiaryButton(
                        onClick = onToggleMonth,
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("home_calendar_expand_button"),
                    ) {
                        Text(
                            text = if (monthExpanded) {
                                stringResource(R.string.home_calendar_week_toggle)
                            } else {
                                stringResource(R.string.home_calendar_month_toggle)
                            },
                            style = MsritianTheme.typography.action,
                            color = homeActionTextColor(),
                            maxLines = 1,
                        )
                        Spacer(Modifier.width(4.dp))
                        ExpandChevronGlyph(
                            expanded = monthExpanded,
                            tint = colors.accent,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
            ) {
                (1..7).forEach { day ->
                    Text(
                        text = if (LocalDensity.current.fontScale >= 1.3f) {
                            java.time.DayOfWeek.of(day).getDisplayName(java.time.format.TextStyle.NARROW, locale)
                        } else dayOfWeekShortName(day, locale),
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.muted,
                        textAlign = TextAlign.Center,
                        maxLines = 1,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            HorizontalPager(
                state = weekPagerState,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_weekly_pager"),
            ) { page ->
                val weekStart = baseWeekStart.plusWeeks((page - INITIAL_WEEK_PAGE).toLong())
                val days = remember(weekStart) { weekDates(weekStart) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                ) {
                    days.forEach { date ->
                        CalendarDayCell(
                            date = date,
                            isSelected = date == selectedDate,
                            isToday = date == today,
                            hasClasses = smartIndex.hasActiveClasses(date),
                            hasPlans = smartIndex.hasPendingPlans(date),
                            isHoliday = smartIndex.isHoliday(date),
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectDate(date) },
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = monthExpanded,
                enter = if (animatorsEnabled) fadeIn() + expandVertically() else fadeIn(),
                exit = if (animatorsEnabled) fadeOut() + shrinkVertically() else fadeOut(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("home_month_grid_container"),
                    verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                ) {
                    HairlineDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TertiaryButton(
                            onClick = {
                                val target = (monthPagerState.currentPage - 1).coerceAtLeast(0)
                                scope.launch {
                                    if (animatorsEnabled) monthPagerState.animateScrollToPage(target)
                                    else monthPagerState.scrollToPage(target)
                                }
                            },
                            enabled = monthPagerState.currentPage > 0,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .testTag("home_month_prev_button")
                                .semantics { contentDescription = "Previous month" },
                        ) {
                            Text("<", style = MsritianTheme.typography.action)
                        }
                        TertiaryButton(
                            onClick = {
                                val target = (monthPagerState.currentPage + 1).coerceAtMost(MONTH_PAGE_COUNT - 1)
                                scope.launch {
                                    if (animatorsEnabled) monthPagerState.animateScrollToPage(target)
                                    else monthPagerState.scrollToPage(target)
                                }
                            },
                            enabled = monthPagerState.currentPage < MONTH_PAGE_COUNT - 1,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                            modifier = Modifier
                                .testTag("home_month_next_button")
                                .semantics { contentDescription = "Next month" },
                        ) {
                            Text(">", style = MsritianTheme.typography.action)
                        }
                    }

                    HorizontalPager(
                        state = monthPagerState,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("home_month_pager"),
                    ) { page ->
                        val pageMonth = baseMonth.plusMonths((page - INITIAL_MONTH_PAGE).toLong())
                        val weeks = remember(pageMonth) { monthGridWeeks(pageMonth) }
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                        ) {
                            weeks.forEach { week ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                                ) {
                                    week.forEach { date ->
                                        if (date == null) {
                                            Spacer(
                                                Modifier
                                                    .weight(1f)
                                                    .height(56.dp),
                                            )
                                        } else {
                                            CalendarDayCell(
                                                date = date,
                                                isSelected = date == selectedDate,
                                                isToday = date == today,
                                                hasClasses = smartIndex.hasActiveClasses(date),
                                                hasPlans = smartIndex.hasPendingPlans(date),
                                                isHoliday = smartIndex.isHoliday(date),
                                                modifier = Modifier.weight(1f),
                                                tagPrefix = "month_day",
                                                onClick = { onSelectDate(date) },
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        HairlineDivider(Modifier.padding(horizontal = HomeSpacing.CardInset))

        val nonHolidayPlans = remember(plans) { plans.filterNot { it.kind == PlanKind.HOLIDAY } }
        val scheduleEntries = remember(selectedSmartDay.activeClasses, nonHolidayPlans) {
            buildSmartDayScheduleEntries(selectedSmartDay.activeClasses, nonHolidayPlans)
        }
        val hasCourses = courses.isNotEmpty()
        val hasDayContent = scheduleEntries.isNotEmpty() || selectedSmartDay.isHoliday || selectedSmartDay.hasChanges

        when {
            !hasDayContent && !hasCourses -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HomeSpacing.CardInset, end = HomeSpacing.CardInset, top = 12.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
                ) {
                    Text(
                        text = selectedDateLabel,
                        style = MsritianTheme.typography.subheadline,
                        color = colors.text,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("home_schedule_date_label"),
                    )
                    Text(
                        text = "No courses saved in this semester yet.",
                        style = MsritianTheme.typography.bodySecondary,
                        color = colors.muted,
                        modifier = Modifier.testTag("home_schedule_no_courses"),
                    )
                }
            }
            !hasDayContent -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = HomeSpacing.CardInset, end = HomeSpacing.CardInset, top = 12.dp, bottom = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                ) {
                    Text(
                        text = selectedDateLabel,
                        style = MsritianTheme.typography.subheadline,
                        color = colors.text,
                        modifier = Modifier
                            .semantics { heading() }
                            .testTag("home_schedule_date_label"),
                    )
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "No classes scheduled",
                            style = MsritianTheme.typography.bodySecondary,
                            color = colors.muted,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .testTag("home_schedule_empty_label"),
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TertiaryButton(
                                onClick = { onAdjustClass(SmartOverrideSheetRequest.AddExtra(selectedDate)) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("home_add_date_class_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.smart_add_for_date_action),
                                    color = homeActionTextColor(),
                                    style = MsritianTheme.typography.action,
                                    maxLines = 1,
                                )
                            }
                            TertiaryButton(
                                hapticEnabled = true,
                                onClick = { onAddClass(selectedDate.dayOfWeek.value) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                modifier = Modifier.testTag("home_add_class_button"),
                            ) {
                                Text(
                                    text = stringResource(R.string.home_add_class_action),
                                    color = homeActionTextColor(),
                                    style = MsritianTheme.typography.action,
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
            else -> {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = if (hasCourses) 4.dp else 12.dp, bottom = 4.dp),
                ) {
                    FlowRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = HomeSpacing.CardInset)
                            .padding(bottom = if (hasCourses) 0.dp else 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = selectedDateLabel,
                            style = MsritianTheme.typography.subheadline,
                            color = colors.text,
                            modifier = Modifier
                                .padding(end = 8.dp)
                                .semantics { heading() }
                                .testTag("home_schedule_date_label"),
                        )
                        if (hasCourses) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                TertiaryButton(
                                    onClick = { onAdjustClass(SmartOverrideSheetRequest.AddExtra(selectedDate)) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("home_add_date_class_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.smart_add_for_date_action),
                                        color = homeActionTextColor(),
                                        style = MsritianTheme.typography.action,
                                        maxLines = 1,
                                    )
                                }
                                TertiaryButton(
                                    hapticEnabled = true,
                                    onClick = { onAddClass(selectedDate.dayOfWeek.value) },
                                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
                                    modifier = Modifier.testTag("home_add_class_button"),
                                ) {
                                    Text(
                                        text = stringResource(R.string.home_add_class_action),
                                        color = homeActionTextColor(),
                                        style = MsritianTheme.typography.action,
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    if (selectedSmartDay.isHoliday) {
                        SmartHolidayBanner(
                            holidays = selectedSmartDay.holidays,
                            pausedCount = selectedSmartDay.pausedForHoliday.size,
                            onClick = onOpenPlanner,
                        )
                        if (scheduleEntries.isNotEmpty()) {
                            HairlineDivider(Modifier.padding(horizontal = HomeSpacing.CardInset))
                        }
                    }
                    scheduleEntries.forEachIndexed { index, entry ->
                        if (index > 0) HairlineDivider(Modifier.padding(horizontal = HomeSpacing.CardInset))
                        when (entry) {
                            is SmartDayEntry.ClassSession -> SmartTimelineEntryRow(
                                item = entry.item,
                                today = today,
                                now = now,
                                onEditOriginalOrExtra = {
                                    val original = entry.item.originalEntry
                                    if (original != null) {
                                        onEditClass(original)
                                    } else {
                                        onAdjustClass(SmartOverrideSheetRequest.AdjustClass(entry.item))
                                    }
                                },
                                onAdjustDate = {
                                    onAdjustClass(SmartOverrideSheetRequest.AdjustClass(entry.item))
                                },
                            )
                            is SmartDayEntry.PlanEvent -> SchedulePlanRow(
                                plan = entry.item,
                                courseCode = entry.item.courseId?.let { coursesById[it]?.code },
                                selectedDate = selectedDate,
                                today = today,
                                onClick = onOpenPlanner,
                            )
                        }
                    }
                    SmartDayOverridesSection(
                        daySchedule = selectedSmartDay,
                        today = today,
                        onRestoreOverride = onRestoreOverride,
                        onAdjustPausedClass = { paused ->
                            onAdjustClass(
                                SmartOverrideSheetRequest.AdjustClass(
                                    scheduled = paused,
                                    isPausedForHoliday = true,
                                ),
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    date: LocalDate,
    isSelected: Boolean,
    isToday: Boolean,
    hasClasses: Boolean,
    hasPlans: Boolean,
    isHoliday: Boolean = false,
    modifier: Modifier = Modifier,
    tagPrefix: String = "week_day",
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val maxPillWidth = 48.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    val backgroundColor = when {
        isSelected -> colors.accent
        isToday -> colors.accentContainer
        else -> Color.Transparent
    }
    val textColor = when {
        isSelected -> colors.onAccent
        isToday -> colors.onAccentContainer
        else -> colors.text
    }
    val dotColor = when {
        isSelected -> colors.onAccent
        isHoliday -> colors.warning
        else -> colors.accent
    }
    val borderModifier = if (isToday && !isSelected) {
        Modifier.border(1.dp, colors.accent, CircleShape)
    } else {
        Modifier
    }
    val description = buildString {
        append(DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(date))
        if (isToday) append(", today")
        if (isHoliday) append(", holiday")
        if (hasClasses) append(", has classes")
        if (hasPlans) append(", has planner items")
        if (isSelected) append(", selected")
    }

    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = maxPillWidth)
                .fillMaxWidth()
                .defaultMinSize(minHeight = HomeSpacing.DateHeight)
                .clip(CircleShape)
                .background(backgroundColor)
                .then(borderModifier)
                .testTag("${tagPrefix}_$date")
                .semantics {
                    selected = isSelected
                    contentDescription = description
                }
                .clickable(role = Role.Tab, onClick = onClick)
                .padding(vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Text(
                text = date.dayOfMonth.toString(),
                style = MsritianTheme.typography.numericBody,
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
            )
            Spacer(Modifier.height(4.dp))
            if (hasPlans || isHoliday) {
                Box(
                    modifier = Modifier
                        .size(4.dp)
                        .clip(CircleShape)
                        .background(dotColor),
                )
            } else {
                Spacer(Modifier.size(4.dp))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SchedulePlanRow(
    plan: PlanItem,
    courseCode: String?,
    selectedDate: LocalDate,
    today: LocalDate,
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val timeText = remember(plan.minute, plan.endMinute) {
        plan.minute?.let { start ->
            plan.endMinute?.let { end -> "${formatTimeMinute(start)} – ${formatTimeMinute(end)}" }
                ?: formatTimeMinute(start)
        }
    }
    val subLine = remember(courseCode, plan.location) {
        listOfNotNull(courseCode, plan.location?.takeIf { it.isNotBlank() }).joinToString(" · ")
    }
    val isPortalEvent = plan.source == EntrySource.PORTAL
    val isOverdue = remember(selectedDate, today, plan.kind, plan.completed) {
        !plan.completed &&
            selectedDate.isBefore(today) &&
            (plan.kind == PlanKind.DEADLINE || plan.kind == PlanKind.STUDY)
    }
    val typeColor = if (isOverdue) colors.onErrorContainer else homeActionTextColor()
    val dotColor = if (isOverdue) colors.error else colors.accent
    val openPlannerLabel = stringResource(R.string.home_open_planner_action)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
            .clickable(
                role = Role.Button,
                onClickLabel = openPlannerLabel,
                onClick = onClick,
            )
            .testTag("home_schedule_plan_${plan.id}")
            .padding(horizontal = HomeSpacing.CardInset, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (timeText != null) {
                    Text(
                        text = timeText,
                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        color = colors.muted,
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(dotColor),
                    )
                    Text(
                        text = plan.kind.label,
                        style = MsritianTheme.typography.captionMedium,
                        color = typeColor,
                    )
                }
                if (isOverdue) {
                    Text(
                        text = stringResource(R.string.home_plan_overdue),
                        style = MsritianTheme.typography.captionMedium,
                        color = colors.onErrorContainer,
                    )
                }
                if (isPortalEvent) {
                    TagBadge(stringResource(R.string.portal_entry_badge))
                }
            }
            Text(
                text = plan.title,
                style = MsritianTheme.typography.headline,
                color = colors.text,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
            if (subLine.isNotEmpty()) {
                Text(
                    text = subLine,
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
            }
        }

        Icon(
            painter = painterResource(R.drawable.ic_chevron),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
            tint = colors.muted,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun NeedsAttentionCard(
    belowTargetCourses: List<Course>,
    partitionsById: Map<String, CourseAttendancePartition>,
    onOpenBelowTargetCourses: () -> Unit,
    onOpenCourse: (courseId: String) -> Unit,
) {
    if (belowTargetCourses.isEmpty()) return
    val colors = MsritianTheme.colors
    val totalCount = belowTargetCourses.size
    val visibleCourses = remember(belowTargetCourses) {
        belowTargetCourses
            .sortedWith(compareBy<Course> { it.shownPercent ?: Double.MAX_VALUE }.thenBy { it.code })
            .take(3)
    }
    val countDescription = if (totalCount == 1) {
        "1 course below target"
    } else {
        "$totalCount courses below target"
    }

    GroupedListCard {
        FlowRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = HomeSpacing.CardInset, end = 4.dp, top = 6.dp, bottom = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(vertical = 8.dp),
            ) {
                Text(
                    text = stringResource(R.string.home_below_target_insight_title),
                    style = MsritianTheme.typography.headline,
                    color = colors.text,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = "($totalCount)",
                    style = MsritianTheme.typography.subheadline.tabularFigures(),
                    color = colors.muted,
                    modifier = Modifier.semantics {
                        contentDescription = countDescription
                    },
                )
            }
            TertiaryButton(
                hapticEnabled = true,
                onClick = onOpenBelowTargetCourses,
                modifier = Modifier.testTag("home_insights_academics_button"),
            ) {
                Text(stringResource(R.string.home_open_academics_action), color = homeActionTextColor())
            }
        }

        visibleCourses.forEach { course ->
            HairlineDivider(Modifier.padding(horizontal = HomeSpacing.CardInset))
            CourseAttentionRow(
                course = course,
                partition = partitionsById[course.id],
                onClick = { onOpenCourse(course.id) },
            )
        }
    }
}

@Composable
private fun CourseAttentionRow(
    course: Course,
    partition: CourseAttendancePartition?,
    onClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val percent = course.shownPercent ?: return
    val band = remember(percent) { attendanceBenchmarkBand(percent) }
    val dotColor = band?.let { benchmarkRingColor(it, belowOfficialThreshold = true, colors) } ?: colors.warning
    val needed = remember(course, partition) {
        partition?.classesNeededToReachTarget() ?: classesNeededToReachTarget(course)
    }
    val actionLabel = remember(course, partition, needed) {
        when {
            needed != null -> "Attend next $needed"
            partition != null -> courseRowInsightText(partition)
            else -> courseRowInsightText(course)
        }
    }
    val percentLabel = "${number(percent)}%"
    val targetLabel = "${course.code} · Target ${number(course.threshold)}%"
    val mergedDescription = "${course.name}, ${course.code}, $percentLabel, Target ${number(course.threshold)}%, $actionLabel"

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = HomeSpacing.CourseHeight)
            .testTag("insight_course_${course.code}")
            .clickable(role = Role.Button, onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = mergedDescription
                role = Role.Button
                onClick {
                    onClick()
                    true
                }
            }
            .padding(horizontal = HomeSpacing.CardInset, vertical = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        val maxHelperWidth = ((maxWidth - 38.dp) * 0.50f).coerceAtLeast(80.dp)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
            ) {
                Text(
                    text = course.name,
                    style = MsritianTheme.typography.headline.copy(
                        fontSize = 16.sp,
                        lineHeight = 21.sp,
                    ),
                    color = colors.text,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = targetLabel,
                    style = MsritianTheme.typography.caption.tabularFigures(),
                    color = colors.muted,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(HomeSpacing.IndicatorSize)
                                .clip(CircleShape)
                                .background(dotColor),
                        )
                        Text(
                            text = percentLabel,
                            style = MsritianTheme.typography.numericBody.copy(
                                fontSize = 18.sp,
                                lineHeight = 22.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = colors.text,
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                    Text(
                        text = actionLabel,
                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        color = colors.muted,
                        textAlign = TextAlign.End,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = maxHelperWidth),
                    )
                }
                Icon(
                    painter = painterResource(R.drawable.ic_chevron),
                    contentDescription = null,
                    modifier = Modifier.size(HomeSpacing.IconSize),
                    tint = colors.muted,
                )
            }
        }
    }
}

@Composable
internal fun SyncSemesterButton(
    busy: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MsritianTheme.colors
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val actionHaptics = rememberActionHaptics()
    val currentBusy by rememberUpdatedState(busy)
    val currentOnClick by rememberUpdatedState(onClick)
    val label = stringResource(R.string.portal_sync_action)

    val containerColor by animateColorAsState(
        targetValue = if (busy) colors.accentContainer else colors.surface,
        animationSpec = if (animatorsEnabled) tween(180) else snap(),
        label = "syncButtonContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = if (busy) colors.onAccentContainer else colors.accent,
        animationSpec = if (animatorsEnabled) tween(180) else snap(),
        label = "syncButtonContent",
    )
    val borderColor by animateColorAsState(
        targetValue = if (busy) colors.accent.copy(alpha = 0.5f) else colors.input,
        animationSpec = if (animatorsEnabled) tween(180) else snap(),
        label = "syncButtonBorder",
    )

    Box(
        modifier = modifier
            .size(MsritianButtonDefaults.MinTouchHeight)
            .clip(CircleShape)
            .background(containerColor)
            .border(BorderStroke(1.dp, borderColor), CircleShape)
            .clickable(
                enabled = !busy,
                role = Role.Button,
                onClick = {
                    activateWithHaptic(
                        enabled = !currentBusy,
                        hapticEnabled = true,
                        kind = ActionHapticKind.SECONDARY_CTA,
                        actionHaptics = actionHaptics,
                        onClick = currentOnClick,
                    )
                },
            )
            .semantics {
                contentDescription = label
                if (busy) {
                    stateDescription = "Syncing"
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        RefreshGlyph(
            tint = contentColor,
            spinning = busy,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun RefreshGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
    spinning: Boolean = false,
) {
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val rotation = if (spinning && animatorsEnabled) {
        val transition = rememberInfiniteTransition(label = "refreshGlyphSpin")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 900, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "refreshGlyphRotation",
        )
        angle
    } else {
        0f
    }

    Canvas(
        modifier.graphicsLayer {
            if (rotation != 0f) rotationZ = rotation
        },
    ) {
        val stroke = 1.75.dp.toPx()
        val inset = maxOf(stroke * 1.5f, size.minDimension * 0.14f)
        val radius = ((size.minDimension / 2f) - inset).coerceAtLeast(1f)
        val centerX = size.width / 2f
        val centerY = size.height / 2f
        val arcSize = Size(radius * 2f, radius * 2f)
        val arcTopLeft = Offset(centerX - radius, centerY - radius)

        drawArc(
            color = tint,
            startAngle = 25f,
            sweepAngle = 290f,
            useCenter = false,
            topLeft = arcTopLeft,
            size = arcSize,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )

        val tipAngleRad = Math.toRadians(-45.0)
        val tipX = centerX + radius * cos(tipAngleRad).toFloat()
        val tipY = centerY + radius * sin(tipAngleRad).toFloat()
        val arm = radius * 0.45f
        val arrow = Path().apply {
            moveTo(tipX - arm, tipY + arm * 0.08f)
            lineTo(tipX, tipY)
            lineTo(tipX - arm * 0.08f, tipY - arm)
        }
        drawPath(
            path = arrow,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun ExpandChevronGlyph(expanded: Boolean, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier) {
        val stroke = 1.75.dp.toPx()
        val path = Path().apply {
            if (expanded) {
                moveTo(size.width * 0.20f, size.height * 0.65f)
                lineTo(size.width * 0.50f, size.height * 0.35f)
                lineTo(size.width * 0.80f, size.height * 0.65f)
            } else {
                moveTo(size.width * 0.20f, size.height * 0.35f)
                lineTo(size.width * 0.50f, size.height * 0.65f)
                lineTo(size.width * 0.80f, size.height * 0.35f)
            }
        }
        drawPath(
            path = path,
            color = tint,
            style = Stroke(width = stroke, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}
