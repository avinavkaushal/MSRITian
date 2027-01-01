package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import dev.msritian.data.homeBatchEntries
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.msritian.R
import dev.msritian.data.PlanKind
import androidx.compose.runtime.key
import dev.msritian.data.Course
import dev.msritian.data.EntrySource
import dev.msritian.data.OverallAttendanceSummary
import dev.msritian.data.PlanItem
import dev.msritian.data.SmartDaySchedule
import dev.msritian.data.SmartTimetableIndex
import dev.msritian.data.SmartTimetableStore
import dev.msritian.data.TimetableEntry
import dev.msritian.data.buildSmartTimetableIndex
import dev.msritian.data.computeOverallAttendanceSummary
import dev.msritian.data.dayOfWeekShortName
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.monthGridWeeks
import dev.msritian.data.partitionAttendance
import dev.msritian.data.rememberSmartTimetableOverrides
import dev.msritian.data.resolveSmartDaySchedule
import dev.msritian.data.weekDates
import dev.msritian.data.weekStartFor
import dev.msritian.portal.PortalSyncEnvironment
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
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
}

private const val WEEK_PAGE_COUNT = 201
private const val INITIAL_WEEK_PAGE = 100
private const val MONTH_PAGE_COUNT = 49
private const val INITIAL_MONTH_PAGE = 24

internal fun canReuseHome(todaySelected: Boolean, expanded: Boolean, editing: Boolean, requested: Boolean) =
    todaySelected && !expanded && !editing && !requested

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun HomeScreen(
    state: DashboardState,
    busy: Boolean,
    error: String?,
    today: LocalDate = PortalSyncEnvironment.currentDate(),
    localTime: LocalDateTime = LocalDateTime.now(PortalSyncEnvironment.clock()),
    requestedDate: Pair<Long, LocalDate>? = null,
    onConsumeRequestedDate: () -> Unit = {},
    onSyncClick: () -> Unit,
    onEditClass: (TimetableEntry) -> Unit,
    attendanceTarget: Int,
    labBatch: String?,
    onOpenBelowTargetCourses: () -> Unit,
    calendarAnchor: Modifier = Modifier,
    greetingModifier: Modifier? = null,
    onReuseChanged: (Boolean) -> Unit = {},
    onOpenPlanner: () -> Unit = {},
) {
    val colors = MsritianTheme.colors
    val active = state.profile
    val firstName = homeGreetingTitle(active, state.account?.id, state.profiles)
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()

    val now = today.atTime(localTime.toLocalTime())
    var lastDefaultTodayIso by rememberSaveable(active?.id) { mutableStateOf(today.toString()) }
    val calendarFeedback = rememberActionHaptics()
    var selectedDateIso by rememberSaveable(active?.id) { mutableStateOf(today.toString()) }
    LaunchedEffect(requestedDate) {
        val req = requestedDate ?: return@LaunchedEffect
        selectedDateIso = req.second.toString()
        onConsumeRequestedDate()
    }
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
    var monthExpanded by rememberSaveable(active?.id) { mutableStateOf(false) }

    HomeHeader(
        greetingModifier = greetingModifier,
        firstName = firstName,
        greetingHour = localTime.hour,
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
    val courses = remember(partitions) { partitions.map { it.throughTodayCourse } }
    val coursesById = remember(courses) { courses.associateBy { it.id } }
    val summary = remember(state.courses, today) {
        computeOverallAttendanceSummary(state.courses, today)
    }
    val plans = remember(active.id, state.plans) { state.plans.filter { it.profileId == active.id } }
    val smartIndex = remember(active.id, labBatch, state.timetable, coursesById, plans, overrides) {
        buildSmartTimetableIndex(
            entries = homeBatchEntries(state.timetable, labBatch),
            coursesById = coursesById,
            plans = plans.filter { it.source == EntrySource.PORTAL || it.kind == PlanKind.HOLIDAY || it.kind == PlanKind.EXAM },
            overrides = overrides,
            profileId = active.id,
        )
    }
    // The resolver changes status only at a start/end boundary. Keep the same
    // row instances across intervening clock updates and recompute on resume.
    val boundaries = remember(today, smartIndex) {
        resolveSmartDaySchedule(today, today.atStartOfDay(), smartIndex).activeClasses
            .flatMap { listOf(it.entry.startMinute, it.entry.endMinute) }.distinct().sorted()
    }
    val interval = boundaries.count { it <= now.hour * 60 + now.minute }
    val todaySmartDay = remember(today, interval, smartIndex) {
        resolveSmartDaySchedule(today, now, smartIndex)
    }
    val selectedSmartDay = if (selectedDate == today) todaySmartDay else remember(selectedDate, today, smartIndex) {
        resolveSmartDaySchedule(selectedDate, now, smartIndex)
    }
    var smartOverrideRequest by remember(active.id) { mutableStateOf<SmartOverrideSheetRequest?>(null) }

    val reusable = canReuseHome(selectedDate == today, monthExpanded, smartOverrideRequest != null, requestedDate != null)
    var defaultTimeline by remember(active.id, selectedDate) { mutableStateOf(true) }
    androidx.compose.runtime.SideEffect { onReuseChanged(reusable && defaultTimeline) }

    val deadlines = remember(plans, today) { homeDeadlines(plans, today) }
    val events = remember(plans, selectedDate, deadlines) {
        homeEvents(plans, selectedDate, deadlines)
    }
    CalendarScheduleCard(
        today = today,
        selectedDate = selectedDate,
        monthExpanded = monthExpanded,
        smartIndex = smartIndex,
        animatorsEnabled = animatorsEnabled,
        onSelectDate = { date ->
            if (date != selectedDate) calendarFeedback.trigger(ActionHapticKind.SELECTION)
            selectedDateIso = date.toString()
        },
        onToggleMonth = { monthExpanded = !monthExpanded },
        calendarAnchor = calendarAnchor,
    ) {
        key(active.id, selectedDate) {
            HomeEvents(events, today)
            HomeTimeline(selectedSmartDay, today, homeWindowStart(selectedSmartDay, now), courses.isNotEmpty(),
                onDefaultChanged = { defaultTimeline = it },
                onAdjust = { smartOverrideRequest = it },
                onRestore = { override ->
                    homeScope.launch { SmartTimetableStore.removeOverride(context, active.id, override.id) }
                })
        }
    }
    if (deadlines.isNotEmpty()) DueSoon(deadlines, today, onOpenPlanner)
    OverallAttendanceCard(courses, attendanceTarget, summary, todaySmartDay, onOpenBelowTargetCourses)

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

@androidx.annotation.StringRes
internal fun homeGreetingResource(hour: Int): Int = when (hour) {
    in 5..11 -> R.string.home_good_morning
    in 12..16 -> R.string.home_good_afternoon
    in 17..20 -> R.string.home_good_evening
    else -> R.string.home_empty_title
}

private fun formatGreetingFirstName(firstName: String?, locale: Locale): String? {
    val trimmed = firstName?.trim()?.takeIf { it.isNotEmpty() } ?: return null
    return trimmed
        .lowercase(locale)
        .replaceFirstChar { ch ->
            if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
        }
}

@Composable
private fun HomeHeader(
    greetingModifier: Modifier?,
    firstName: String?,
    greetingHour: Int,
    busy: Boolean,
    onSyncClick: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val greeting = stringResource(homeGreetingResource(greetingHour))
    val displayFirstName = remember(firstName, locale) {
        formatGreetingFirstName(firstName, locale)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            modifier = Modifier.weight(1f).then(greetingModifier ?: Modifier.largeHeaderTitle()),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
        ) {
            Text(
                text = greeting,
                style = MsritianTheme.typography.bodySecondary,
                color = colors.muted,
            )
            Text(
                text = displayFirstName ?: "Hi!",
                style = MaterialTheme.typography.headlineLarge.copy(fontSize = 38.sp, lineHeight = 44.sp),
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .testTag(if (displayFirstName != null) "home_greeting_name" else "home_greeting_title")
                    .semantics { heading() },
            )
        }
        if (greetingModifier == null) HeaderActions {
            SyncSemesterButton(
                busy = busy,
                onClick = onSyncClick,
                modifier = Modifier.testTag("home_sync_semester_button"),
            )
        }
    }
}

@Composable
private fun AgendaHeading(title: String, modifier: Modifier = Modifier) {
    Text(title, modifier.semantics { heading() }, style = MsritianTheme.typography.headline,
        color = MsritianTheme.colors.text)
}

@Composable
private fun DueSoon(items: List<PlanItem>, today: LocalDate, open: () -> Unit) {
    val colors = MsritianTheme.colors
    Column(Modifier.testTag("homeAgenda"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            AgendaHeading(stringResource(R.string.agenda_due), Modifier.weight(1f))
            TertiaryButton(onClick = open) { Text(stringResource(R.string.agenda_all)) }
        }
        GroupedListCard {
            items.forEachIndexed { index, item ->
                if (index > 0) HairlineDivider(Modifier.padding(horizontal = 16.dp))
                val due = listOfNotNull(planDate(LocalDate.parse(item.date), today),
                    item.minute?.let(::formatTimeMinute)).joinToString(" · ")
                Column(Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = open).padding(16.dp)) {
                    Text(item.title, style = MsritianTheme.typography.subheadline, color = colors.text)
                    Text(due, style = MsritianTheme.typography.captionMedium, color = colors.muted)
                }
            }
        }
    }
}

@Composable
private fun OverallAttendanceCard(
    courses: List<Course>,
    target: Int,
    summary: OverallAttendanceSummary,
    todaySchedule: SmartDaySchedule,
    onOpenBelowTargetCourses: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val warnings = remember(courses, target, todaySchedule) { homeWarnings(courses, target, todaySchedule) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        AgendaHeading(stringResource(R.string.agenda_attendance))
        GroupedListCard(Modifier.testTag("home_overall_attendance_card")) {
            Row(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.agenda_overall), Modifier.weight(1f), style = MsritianTheme.typography.subheadline)
                Text(summary.overallPercent?.takeIf { it.isFinite() }?.let { "${number(it)}%" }
                    ?: stringResource(R.string.agenda_unavailable), Modifier.testTag("home_overall_attendance_value"),
                    style = MsritianTheme.typography.numericBody)
            }
            val preview = warnings.take(3)
            preview.forEach { warning ->
                HairlineDivider()
                val below = stringResource(R.string.agenda_below, target)
                val subtitle = warning.minute?.let {
                    stringResource(R.string.agenda_class_time, below, formatTimeMinute(it))
                } ?: below
                val percent = warningPercent(requireNotNull(warning.course.shownPercent), target)
                Column(Modifier.fillMaxWidth()
                    .semantics { contentDescription = "${warning.course.name}, $percent, $subtitle" }
                    .testTag("home_below_target_action").clickable(role = Role.Button, onClick = onOpenBelowTargetCourses)
                    .padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(warning.course.name, Modifier.weight(1f), style = MsritianTheme.typography.headline,
                            color = colors.text)
                        Text(percent,
                            style = MsritianTheme.typography.numericBody, color = colors.readableInk(colors.warning, colors.surface))
                    }
                    Text(subtitle, style = MsritianTheme.typography.captionMedium, color = colors.muted)
                }
            }
            if (warnings.size > preview.size) TertiaryButton(onClick = onOpenBelowTargetCourses) {
                Text(stringResource(R.string.agenda_warnings, warnings.size - preview.size))
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AttendanceTargetDialog(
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
        parseCustomAttendanceTarget(customInput)?.let(onSelectTarget)
    }

    GroupedSheet(
        stringResource(R.string.home_choose_attendance_target), dismiss = onDismiss,
        closeLabel = stringResource(R.string.onboarding_cancel),
        action = stringResource(R.string.home_overall_target_apply), onAction = ::submitCustom,
        actionTag = "home_target_apply_button",
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.ItemGap),
        ) {
            for (option in listOf(75, 85)) {
                val isSelected = currentTarget == option && customInput.isBlank()
                AppFilterChip(
                    selected = isSelected,
                    onClick = { onSelectTarget(option) },
                    modifier = Modifier
                        .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                        .testTag("home_target_preset_$option"),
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
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CalendarScheduleCard(
    today: LocalDate,
    selectedDate: LocalDate,
    monthExpanded: Boolean,
    smartIndex: SmartTimetableIndex,
    animatorsEnabled: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onToggleMonth: () -> Unit,
    calendarAnchor: Modifier,
    agenda: @Composable () -> Unit,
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
                if (animatorsEnabled && !monthExpanded) weekPagerState.animateScrollToPage(targetWeek)
                else weekPagerState.scrollToPage(targetWeek)
            } finally {
                programmaticWeekScroll = false
            }
        }
        val targetMonth = (INITIAL_MONTH_PAGE + ChronoUnit.MONTHS.between(baseMonth, YearMonth.from(selectedDate)).toInt())
            .coerceIn(0, MONTH_PAGE_COUNT - 1)
        if (monthPagerState.currentPage != targetMonth && !monthPagerState.isScrollInProgress) {
            monthPagerState.requestScrollToPage(targetMonth)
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
    val todayEnabled = selectedDate != today || displayedMonth != baseMonth
    val monthTitle = remember(displayedMonth, locale) {
        DateTimeFormatter.ofPattern("MMMM yyyy", locale).format(displayedMonth.atDay(1))
    }
    GroupedCard(
        modifier = Modifier.testTag("home_calendar_schedule_card"),
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.Top,
    ) {
        Column(
            modifier = calendarAnchor
                .fillMaxWidth()
                .padding(start = HomeSpacing.CardInset, end = HomeSpacing.CardInset, top = HomeSpacing.CardInset, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(HomeSpacing.SectionGap),
        ) {
            CalendarHeader(
                title = monthTitle,
                tagPrefix = "home_calendar",
                expanded = monthExpanded,
                onToggle = onToggleMonth,
                shortcut = stringResource(R.string.home_calendar_today),
                shortcutTag = "home_calendar_today_button",
                shortcutEnabled = todayEnabled,
                onShortcut = {
                    // Only the guarded selected-date effect moves the week. An immediate
                    // jump can reselect the old weekday before recomposition.
                    onSelectDate(today)
                    if (monthExpanded) scope.launch {
                        if (animatorsEnabled) monthPagerState.animateScrollToPage(INITIAL_MONTH_PAGE)
                        else monthPagerState.scrollToPage(INITIAL_MONTH_PAGE)
                    }
                },
            ) { forward ->
                if (monthExpanded) {
                    val target = monthPagerState.currentPage + if (forward) 1 else -1
                    DayStepButton(
                        forward = forward,
                        label = if (forward) "Next month" else "Previous month",
                        enabled = target in 0 until MONTH_PAGE_COUNT,
                        modifier = Modifier.testTag(if (forward) "home_month_next_button" else "home_month_prev_button"),
                        onClick = {
                            scope.launch {
                                if (animatorsEnabled) monthPagerState.animateScrollToPage(target)
                                else monthPagerState.scrollToPage(target)
                            }
                        },
                    )
                }
            }

            val gridMonth = baseMonth.plusMonths((monthPagerState.currentPage - INITIAL_MONTH_PAGE).toLong())
            val gridWeeks = remember(gridMonth) { monthGridWeeks(gridMonth) }
            val selectedWeek = gridWeeks.indexOfFirst { selectedDate in it }.coerceAtLeast(0)
            CalendarGridTransition(
                monthExpanded, gridWeeks.size, selectedWeek,
                monthModifier = Modifier.fillMaxWidth().testTag("home_month_grid_container"),
                weekContent = {
                    HorizontalPager(
                        state = weekPagerState,
                        userScrollEnabled = !monthExpanded,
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
                },
                monthContent = {
                    HorizontalPager(
                        state = monthPagerState,
                        userScrollEnabled = monthExpanded,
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
                                                    .height(MsritianButtonDefaults.MinTouchHeight),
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
                },
            )
        }

        agenda()
    }
}

@Composable
internal fun CalendarHeader(
    title: String,
    tagPrefix: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    shortcut: String,
    shortcutTag: String,
    shortcutEnabled: Boolean,
    onShortcut: () -> Unit,
    arrow: @Composable (forward: Boolean) -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = if (expanded) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            arrow(false)
            Text(
                text = title,
                textAlign = TextAlign.Center,
                style = MsritianTheme.typography.headline,
                color = colors.text,
                modifier = Modifier.weight(1f, fill = false)
                    .testTag("${tagPrefix}_month_label").semantics { heading() },
            )
            arrow(true)
        }
        FlowRow(
            modifier = if (expanded) Modifier.fillMaxWidth() else Modifier,
            horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap, Alignment.End),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            TertiaryButton(
                onClick = onShortcut,
                contentPadding = PaddingValues(8.dp),
                modifier = Modifier.testTag(shortcutTag),
                enabled = shortcutEnabled,
            ) {
                Text(shortcut, style = MsritianTheme.typography.action,
                    color = if (shortcutEnabled) colors.accentText else colors.muted)
            }
            CalendarModeToggle(expanded, "${tagPrefix}_expand_button", onToggle)
        }
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val type = MsritianTheme.typography.captionMedium
        val labels = remember(locale) { (1..7).map { dayOfWeekShortName(it, locale) } }
        val measurer = androidx.compose.ui.text.rememberTextMeasurer()
        val cellWidth = (constraints.maxWidth - 6 * with(LocalDensity.current) { HomeSpacing.LabelGap.roundToPx() }) / 7
        val narrow = labels.any { measurer.measure(it, type, maxLines = 1).size.width > cellWidth }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(HomeSpacing.LabelGap)) {
            labels.forEachIndexed { index, label ->
                Text(
                    text = if (narrow) java.time.DayOfWeek.of(index + 1)
                        .getDisplayName(java.time.format.TextStyle.NARROW, locale) else label,
                    style = type,
                    color = colors.muted,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(8.sp, type.fontSize),
                    modifier = Modifier.weight(1f).semantics { hideFromAccessibility() },
                )
            }
        }
    }
}

@Composable
private fun CalendarModeToggle(monthExpanded: Boolean, tag: String, onToggleMonth: () -> Unit) {
    val colors = MsritianTheme.colors
    TertiaryButton(
        onClick = onToggleMonth,
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp),
        modifier = Modifier.testTag(tag).semantics {
            stateDescription = if (monthExpanded) "Month view" else "Week view"
        },
    ) {
        Text(
            text = if (monthExpanded) {
                stringResource(R.string.home_calendar_week_toggle)
            } else {
                stringResource(R.string.home_calendar_month_toggle)
            },
            style = MsritianTheme.typography.action,
            color = colors.accentText,
            maxLines = 1,
        )
        Spacer(Modifier.width(4.dp))
        ExpandChevronGlyph(
            expanded = monthExpanded,
            tint = colors.accentText,
            modifier = Modifier.size(16.dp),
        )
    }
}

// Keep both grids during the height transition, then drop the hidden month on the week path.
@Composable
internal fun CalendarGridTransition(
    monthExpanded: Boolean,
    rowCount: Int,
    selectedWeek: Int,
    modifier: Modifier = Modifier,
    monthModifier: Modifier = Modifier,
    weekContent: @Composable () -> Unit,
    monthContent: @Composable () -> Unit,
) {
    val expandedFraction by animateFloatAsState(
        if (monthExpanded) 1f else 0f,
        animationSpec = if (ValueAnimator.areAnimatorsEnabled()) tween(300) else snap(),
        label = "Calendar height",
    )
    val monthVisible by remember { derivedStateOf { expandedFraction > 0f } }
    Layout(
        modifier = modifier.fillMaxWidth().clipToBounds(),
        content = {
            Box(Modifier.then(if (monthExpanded) Modifier.clearAndSetSemantics {} else Modifier)) {
                weekContent()
            }
            Box(monthModifier.then(if (monthExpanded) Modifier else Modifier.clearAndSetSemantics {})) {
                if (monthExpanded || monthVisible) monthContent()
            }
        },
    ) { children, constraints ->
        val measure = constraints.copy(minHeight = 0)
        val week = children[0].measure(measure)
        val month = children[1].measure(measure)
        val rowGap = HomeSpacing.LabelGap.roundToPx()
        val rowStep = (month.height + rowGap).toFloat() / rowCount
        val frame = calendarCollapseFrame(
            week.height, month.height, rowStep * selectedWeek, expandedFraction,
        )
        layout(constraints.maxWidth, constraints.constrainHeight(frame.height)) {
            if (expandedFraction > 0f) {
                month.placeRelativeWithLayer(0, frame.monthTop) { alpha = expandedFraction }
            }
            if (expandedFraction < 1f) {
                week.placeRelativeWithLayer(0, 0) { alpha = 1f - expandedFraction }
            }
        }
    }
}

internal data class CalendarCollapseFrame(val height: Int, val monthTop: Int)

internal fun calendarCollapseFrame(
    weekHeight: Int,
    monthHeight: Int,
    selectionTop: Float,
    expandedFraction: Float,
): CalendarCollapseFrame = CalendarCollapseFrame(
    (weekHeight + (monthHeight - weekHeight) * expandedFraction).roundToInt(),
    (-selectionTop * (1f - expandedFraction)).roundToInt(),
)

@Composable
internal fun CalendarDayCell(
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
    val description = buildString {
        append(DateTimeFormatter.ofPattern("EEEE d MMMM", locale).format(date))
        if (isToday) append(", today")
        if (isHoliday) append(", holiday")
        if (hasClasses) append(", has classes")
        if (hasPlans) append(", has events")
    }

    CalendarDateButton(
        day = date.dayOfMonth,
        isSelected = isSelected,
        isToday = isToday,
        description = description,
        modifier = modifier.testTag("${tagPrefix}_$date"),
        onClick = onClick,
    ) {
        val dotColor = when {
            isSelected -> colors.onAccent
            isHoliday -> colors.warning
            else -> colors.accent
        }
        if (hasPlans || isHoliday) {
            Box(Modifier.size(4.dp).background(dotColor, CircleShape))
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
    val actionHaptics = rememberActionHaptics()
    val currentBusy by rememberUpdatedState(busy)
    val currentOnClick by rememberUpdatedState(onClick)
    val label = stringResource(R.string.portal_sync_action)

    Box(
        modifier = modifier
            .size(MsritianButtonDefaults.MinTouchHeight)
            .glassActionShape()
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
        GlassActionFill()
        SyncGlyph(
            tint = colors.onAccentContainer,
            spinning = busy,
            modifier = Modifier.size(24.dp),
        )
    }
}

@Composable
internal fun SyncGlyph(tint: Color, modifier: Modifier, spinning: Boolean = false) {
    Icon(painterResource(R.drawable.ic_sync), contentDescription = null,
        modifier = modifier.spinWhenBusy(spinning), tint = tint)
}

@Composable
private fun Modifier.spinWhenBusy(spinning: Boolean): Modifier {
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

    return graphicsLayer { rotationZ = rotation }
}

@Composable
internal fun RefreshGlyph(
    tint: Color,
    modifier: Modifier = Modifier,
    spinning: Boolean = false,
) {
    Canvas(modifier.spinWhenBusy(spinning)) {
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

internal val attendanceTargetRange = 50..100

internal fun parseCustomAttendanceTarget(raw: String): Int? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || !trimmed.all { it.isDigit() }) return null
    val value = trimmed.toIntOrNull() ?: return null
    return value.takeIf { it in attendanceTargetRange }
}
