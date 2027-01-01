package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.*
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

internal enum class PlannerView(val label: String) {
    AGENDA("To-do"), WEEK("Week"), ARCHIVE("Archive")
}

internal fun planDestination(item: PlanItem): PlannerView = when {
    item.source == EntrySource.PORTAL -> PlannerView.WEEK
    item.completed -> PlannerView.ARCHIVE
    else -> PlannerView.AGENDA
}

internal class ArchiveTransitionTracker {
    private var openIds: Set<String> = emptySet()

    fun update(loaded: Boolean, plans: List<PlanItem>): Boolean {
        if (!loaded) {
            openIds = emptySet()
            return false
        }
        val completed = plans.any { planDestination(it) == PlannerView.ARCHIVE && it.id in openIds }
        openIds = plans.asSequence()
            .filter { planDestination(it) == PlannerView.AGENDA }
            .mapTo(mutableSetOf()) { it.id }
        return completed
    }
}

internal fun collegeEventsOn(items: List<PlanItem>, date: LocalDate): List<PlanItem> {
    val day = date.toString()
    return items.filter { it.source == EntrySource.PORTAL && it.date == day }
}

internal fun planDate(date: LocalDate, today: LocalDate): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when (days) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        else -> date.format(DateTimeFormatter.ofPattern(if (today.year == date.year) "EEE, d MMM" else "d MMM yyyy"))
    }
}

internal fun formatNextReminderLabel(
    triggerAtMillis: Long,
    today: LocalDate,
    zoneId: ZoneId = PortalSyncEnvironment.clock().zone,
): String {
    val zoned = Instant.ofEpochMilli(triggerAtMillis).atZone(zoneId)
    val minute = zoned.hour * 60 + zoned.minute
    return "${planDate(zoned.toLocalDate(), today)} ${formatTimeMinute(minute)}"
}

@Composable
internal fun CollegeEvents(events: List<PlanItem>, today: LocalDate) {
    val colors = MsritianTheme.colors
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    events.forEach { event ->
        Row(
            Modifier.fillMaxWidth().clickable(role = Role.Button) { selectedId = event.id }
                .heightIn(min = 44.dp).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(Modifier.size(8.dp).background(when (event.kind) {
                PlanKind.HOLIDAY -> colors.warning
                PlanKind.EXAM -> colors.success
                else -> colors.accent
            }, CircleShape))
            Text(event.title, style = MsritianTheme.typography.subheadline, color = colors.text)
        }
    }
    events.find { it.id == selectedId }?.let { item ->
        PortalPlanDetailSheet(item, today) { selectedId = null }
    }
}

@Composable
private fun PlanSummary(
    item: PlanItem,
    today: LocalDate,
    course: String?,
    modifier: Modifier = Modifier,
    strike: () -> Float = { 0f },
) {
    var layout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val colors = MsritianTheme.colors
    val date = runCatching { LocalDate.parse(item.date) }.getOrElse { today }
    val days = ChronoUnit.DAYS.between(today, date)
    val timeLabel = item.minute?.let { start ->
        item.endMinute?.let { end -> "${plannerClock(start)} – ${plannerClock(end)}" }
            ?: plannerClock(start)
    }
    val details = listOfNotNull(
        item.kind.label,
        if (item.source == EntrySource.PORTAL) stringResource(R.string.portal_entry_badge) else null,
        course,
        planDate(date, today),
        timeLabel,
        item.location?.takeIf { it.isNotBlank() },
        when {
            item.completed -> null
            item.kind == PlanKind.EXAM && days > 1 -> "In $days days"
            days < 0 && (item.kind == PlanKind.DEADLINE || item.kind == PlanKind.STUDY) -> "Overdue"
            else -> null
        },
    ).joinToString(" · ")
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(3.dp)) {
        androidx.compose.foundation.text.BasicText(
            text = item.title,
            style = MsritianTheme.typography.headline,
            color = { lerp(colors.text, colors.muted, strike()) },
            modifier = Modifier.planStrike(strike, colors.muted) { layout },
            onTextLayout = { layout = it },
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        androidx.compose.foundation.text.BasicText(
            text = details,
            style = MsritianTheme.typography.captionMedium,
            color = { lerp(when {
                item.completed -> colors.muted
                days < 0 && item.kind in setOf(PlanKind.DEADLINE, PlanKind.STUDY) -> colors.error
                days in 0L..1L -> colors.accentText
                else -> colors.muted
            }, colors.muted, strike()) },
        )
    }
}

internal enum class ReminderBellGlyph { ON, OFF }

internal enum class ReminderRecovery { NONE, SETTINGS, DENIED }

internal fun reminderBellGlyph(optedIn: Boolean): ReminderBellGlyph =
    if (optedIn) ReminderBellGlyph.ON else ReminderBellGlyph.OFF

internal fun reminderRecovery(reminders: PlannerReminderUiState): ReminderRecovery = when {
    reminders.needsSystemSettings -> ReminderRecovery.SETTINGS
    reminders.deniedHint -> ReminderRecovery.DENIED
    else -> ReminderRecovery.NONE
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReminderRecoveryActions(
    reminders: PlannerReminderUiState,
    busy: Boolean,
    inProfile: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissHint: () -> Unit,
) {
    val recovery = reminderRecovery(reminders)
    if (recovery == ReminderRecovery.NONE) return
    val settingsTag = if (inProfile) "profile_open_notification_settings" else "planner_open_notification_settings"

    NoticeBanner(tone = NoticeTone.WARNING, announcePolitely = true) {
        Text(
            text = stringResource(
                if (recovery == ReminderRecovery.SETTINGS) {
                    R.string.planner_reminders_settings_guidance
                } else {
                    R.string.planner_reminders_denied_guidance
                },
            ),
        )
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SecondaryButton(
            onClick = onOpenSettings,
            enabled = !busy,
            modifier = Modifier.testTag(settingsTag),
        ) {
            Text(stringResource(R.string.planner_reminders_open_settings))
        }
        if (reminders.optedIn) {
            TertiaryButton(
                onClick = { onToggle(false) },
                enabled = !busy,
            ) {
                Text(stringResource(R.string.planner_reminders_turn_off))
            }
        } else {
            TertiaryButton(
                onClick = onDismissHint,
                enabled = !busy,
            ) {
                Text(stringResource(R.string.planner_reminders_dismiss))
            }
        }
    }
}

@Composable
internal fun reminderStateText(reminders: PlannerReminderUiState, today: LocalDate): String {
    val recovery = reminderRecovery(reminders)
    val glyph = reminderBellGlyph(reminders.optedIn)
    return when {
        recovery == ReminderRecovery.SETTINGS -> stringResource(R.string.planner_reminders_state_paused)
        recovery == ReminderRecovery.DENIED -> stringResource(R.string.planner_reminders_state_denied)
        glyph == ReminderBellGlyph.OFF -> stringResource(R.string.planner_reminders_state_off)
        else -> {
            val next = reminders.nextTriggerAtMillis
            if (reminders.scheduledCount > 0 && next != null) {
                stringResource(
                    R.string.planner_reminders_state_on_next,
                    formatNextReminderLabel(next, today),
                )
            } else {
                stringResource(R.string.planner_reminders_state_on)
            }
        }
    }
}

@Composable
private fun ReminderBellToggle(
    reminders: PlannerReminderUiState,
    today: LocalDate,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
) {
    val colors = MsritianTheme.colors
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    val recovery = reminderRecovery(reminders)
    val glyph = reminderBellGlyph(reminders.optedIn)
    val progress by animateFloatAsState(
        targetValue = if (glyph == ReminderBellGlyph.ON) 1f else 0f,
        animationSpec = if (animatorsEnabled) tween(220, easing = androidx.compose.animation.core.CubicBezierEasing(.32f, .72f, 0f, 1f)) else snap(),
        label = "reminderBellGlyph",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            recovery != ReminderRecovery.NONE -> colors.onWarningContainer
            glyph == ReminderBellGlyph.ON -> colors.onAccentContainer
            else -> colors.muted
        },
        animationSpec = if (animatorsEnabled) tween(180, easing = androidx.compose.animation.core.CubicBezierEasing(.32f, .72f, 0f, 1f)) else snap(),
        label = "reminderBellContent",
    )
    val title = stringResource(R.string.planner_reminders_title)
    val stateText = reminderStateText(reminders, today)

    Box(
        modifier = Modifier.tourAnchor(QuickTourStep.BELL)
            .size(MsritianButtonDefaults.MinTouchHeight)
            .glassActionShape()
            .toggleable(
                value = reminders.optedIn,
                enabled = !busy,
                role = Role.Switch,
                onValueChange = tactileToggle(onToggle),
            )
            .semantics {
                contentDescription = title
                stateDescription = stateText
            }
            .testTag("planner_reminders_switch"),
        contentAlignment = Alignment.Center,
    ) {
        GlassActionFill(tint = if (recovery != ReminderRecovery.NONE) colors.warningContainer else colors.accentContainer)
        Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
            Icon(
                painter = painterResource(R.drawable.ic_reminder_bell_on),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        alpha = progress
                        scaleX = 0.82f + 0.18f * progress
                        scaleY = 0.82f + 0.18f * progress
                    },
            )
            Icon(
                painter = painterResource(R.drawable.ic_reminder_bell_off),
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier
                    .size(24.dp)
                    .graphicsLayer {
                        alpha = 1f - progress
                        scaleX = 0.82f + 0.18f * (1f - progress)
                        scaleY = 0.82f + 0.18f * (1f - progress)
                    },
            )
        }
    }
}

@Composable
internal fun PlannerReminderSettings(
    reminders: PlannerReminderUiState,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissHint: () -> Unit = {},
) {
    val colors = MsritianTheme.colors

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = SettingsNotificationRowHeight)
            .toggleable(
                value = reminders.optedIn,
                interactionSource = null,
                indication = null,
                enabled = !busy,
                role = Role.Switch,
                onValueChange = tactileToggle(onToggle),
            )
            .testTag("profile_reminders_switch")
            .padding(horizontal = 16.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.planner_reminders_title),
            style = MsritianTheme.typography.headline,
            color = colors.text,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = reminders.optedIn,
            onCheckedChange = null,
            enabled = !busy,
            colors = settingsSwitchColors(),
        )
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
        ReminderRecoveryActions(
            reminders = reminders,
            busy = busy,
            inProfile = true,
            onToggle = onToggle,
            onOpenSettings = onOpenSettings,
            onDismissHint = onDismissHint,
        )
    }
}

// Keep the lens in Scaffold's floating layer, outside the page it samples.
@Composable
internal fun PlannerGlassAddButton(
    backdrop: GraphicsLayer,
    view: PlannerView,
    showEmptyHint: Boolean = false,
    onClick: () -> Unit,
) {
    val week = view == PlannerView.WEEK
    val colors = MsritianTheme.colors
    val button: @Composable (Modifier) -> Unit = { modifier ->
    Surface(
        onClick = onClick,
        modifier = modifier.tourAnchor(QuickTourStep.ADD).testTag(if (week) "planner_add_class" else "planner_add_item")
            .semantics { role = Role.Button },
        shape = CircleShape,
        color = Color.Transparent,
        contentColor = colors.onAccentContainer,
        shadowElevation = 5.dp,
        border = glassActionBorder(),
    ) {
        Box(contentAlignment = Alignment.Center) {
            GlassActionFill(backdrop)
            Row(
                modifier = Modifier.heightIn(min = 56.dp)
                    .padding(start = 15.dp, end = 20.dp, top = 10.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    painterResource(R.drawable.ic_plan_add),
                    contentDescription = null,
                    modifier = Modifier.size(22.dp),
                )
                Text(if (week) "Add class" else "Add To-do", style = MsritianTheme.typography.action)
            }
        }
    }
    }
    if (showEmptyHint) PlannerAddWithHint(button) else button(Modifier)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlannerScreen(
    view: PlannerView,
    onViewChange: (PlannerView) -> Unit,
    onArchiveBack: () -> Unit,
    addingPlan: Boolean,
    onAddHandled: () -> Unit,
    selection: ArchiveSelection,
    planSaving: Boolean,
    state: DashboardState,
    today: LocalDate,
    busy: Boolean,
    error: String?,
    onChange: (PlanItem, Boolean, () -> Unit) -> Unit,
    onToggleCompleted: (PlanItem) -> Unit = { item -> onChange(item.copy(completed = !item.completed), false) {} },
    clearError: () -> Unit,
    editClass: (TimetableEditorRequest) -> Unit,
    focusedPlanId: String? = null,
    onClearFocusedPlan: () -> Unit = {},
    onToggleReminders: (Boolean) -> Unit = {},
    onOpenNotificationSettings: () -> Unit = {},
    onDismissReminderHint: () -> Unit = {},
    viewAnchor: Modifier = Modifier,
    emptyBottomClearance: Dp = 0.dp,
    emptyMotion: PlannerEmptyMotion = remember { PlannerEmptyMotion() },
) {
    val profile = state.profile
    val colors = MsritianTheme.colors
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var highlightedPlanId by remember { mutableStateOf<String?>(null) }
    val courses = remember(state.courses) { state.courses.associate { it.course.id to it.course } }

    LaunchedEffect(addingPlan) {
        if (addingPlan) {
            editing = ""
            onAddHandled()
        }
    }
    LaunchedEffect(focusedPlanId, state.plans, state.loaded) {
        val targetId = focusedPlanId ?: return@LaunchedEffect
        val matched = state.plans.find { it.id == targetId }
        if (matched != null) {
            onViewChange(planDestination(matched))
            highlightedPlanId = matched.id
            onClearFocusedPlan()
        } else if (state.loaded) {
            onViewChange(PlannerView.AGENDA)
            onClearFocusedPlan()
        }
    }
    LaunchedEffect(highlightedPlanId) {
        if (highlightedPlanId != null) {
            delay(2_500L)
            highlightedPlanId = null
        }
    }

    val archived = remember(state.plans) { state.plans.filter { planDestination(it) == PlannerView.ARCHIVE } }
    val agendaItems = remember(state.plans) { state.plans.filter { planDestination(it) == PlannerView.AGENDA } }
    val archiveTracker = remember(profile?.id, view) { ArchiveTransitionTracker() }
    val pulse = remember(profile?.id, view) { Animatable(0f) }
    var pulseEvent by remember(profile?.id, view) { mutableIntStateOf(0) }
    var announced by remember(profile?.id, view) { mutableStateOf(false) }
    LaunchedEffect(state.plans, state.loaded, view, profile?.id) {
        if (archiveTracker.update(state.loaded, state.plans) && view == PlannerView.AGENDA) {
            pulseEvent++
        }
    }
    LaunchedEffect(pulseEvent, view, profile?.id) {
        if (pulseEvent == 0 || view != PlannerView.AGENDA) {
            announced = false
            pulse.snapTo(0f)
            return@LaunchedEffect
        }
        announced = true
        pulse.snapTo(0f)
        if (ValueAnimator.areAnimatorsEnabled()) pulse.animateTo(0f, keyframes {
            durationMillis = 420
            1f at 170
        })
        delay(1200)
        announced = false
    }
    val header = LocalPageControls.current
    if (header != null && view == PlannerView.AGENDA) {
        DisposableEffect(header, pulse) {
            header.archivePulse = { pulse.value }
            onDispose { header.archivePulse = null }
        }
        DisposableEffect(header, announced) {
            header.archivedAnnouncement = announced
            onDispose { header.archivedAnnouncement = false }
        }
    }
    if (view == PlannerView.ARCHIVE) {
        val selecting = selection.ids.isNotEmpty()
        if (LocalPageControls.current == null) DetailPageHeader("Planner", if (selecting) "${selection.ids.size} selected" else "Archive",
            if (selecting) "Cancel" else "Back to Planner", onArchiveBack, enabled = !selection.deleting,
            titleModifier = if (selecting) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier,
        ) {
            if (selecting) {
                TertiaryButton(
                    onClick = { selection.update(archived.asReversed().map { it.id }) },
                    enabled = !busy && !planSaving && !selection.deleting && selection.ids.size < archived.size,
                    modifier = Modifier.testTag("planner_archive_select_all"),
                ) {
                    Text("Select all")
                }
            }
        }
        if (error != null) NoticeBanner(tone = NoticeTone.ERROR) { Text(error) }
        Crossfade(
            archived.isEmpty(),
            animationSpec = if (animatorsEnabled) tween(180, easing = androidx.compose.animation.core.CubicBezierEasing(.32f, .72f, 0f, 1f)) else snap(),
            label = "Archive empty",
        ) { empty ->
            if (empty) {
                PlannerEmptyState(view, emptyBottomClearance, emptyMotion)
            } else {
                PageRows(archived.asReversed(), { it.id }, focusedId = highlightedPlanId) { item ->
                    ArchiveRow(item, selection, busy || planSaving, { onToggleCompleted(item) }) {
                        PlanSummary(item, today, courses[item.courseId]?.code, Modifier.weight(1f))
                    }
                }
            }
        }
        return
    }

    if (LocalPageControls.current == null) FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.largeHeaderTitle()) { Title(stringResource(R.string.planner_title)) }
        val actionSize = MsritianButtonDefaults.MinTouchHeight
        val actionGap = 8.dp
        if (profile != null && view == PlannerView.WEEK) {
            // Match Agenda's two controls even when the title wraps at large font sizes.
            Spacer(Modifier.size(actionSize * 2 + actionGap, actionSize))
        } else if (profile != null) {
            HeaderActions(actionSize * 2 + actionGap) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(actionGap),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(
                        onClick = { onViewChange(PlannerView.ARCHIVE) },
                        modifier = Modifier.tourAnchor(QuickTourStep.ARCHIVE).size(MsritianButtonDefaults.MinTouchHeight)
                            .graphicsLayer { scaleX = 1f + .18f * pulse.value; scaleY = scaleX }
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .glassActionShape(),
                    ) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            GlassActionFill()
                            Box(Modifier.matchParentSize().padding(3.dp).graphicsLayer { alpha = .56f * pulse.value }
                                .background(colors.accent, CircleShape))
                            Icon(painterResource(R.drawable.ic_plan_archive), if (announced) "Archive, item archived" else "Archive", tint = colors.onAccentContainer)
                        }
                    }
                    ReminderBellToggle(
                        reminders = state.plannerReminders,
                        today = today,
                        busy = busy,
                        onToggle = onToggleReminders,
                    )
                }
            }
        }
    }
    if (profile == null) {
        Text("Sync a semester to start planning.", color = colors.muted)
        return
    }
    SegmentedControl(
        PlannerView.entries.filterNot { it == PlannerView.ARCHIVE },
        view,
        onViewChange,
        { it.label },
        modifier = viewAnchor,
    )
    if (LocalTour.current?.step == QuickTourStep.SWIPE) {
        Box(Modifier.tourAnchor(QuickTourStep.SWIPE)) {
            SwipeablePlan(false, {}, {}, preview = LocalTour.current) {
                GroupedCard { Text("Example · Review lecture notes", Modifier.fillMaxWidth().padding(12.dp)) }
            }
        }
    }
    if (error != null && editing == null) {
        NoticeBanner(tone = NoticeTone.ERROR) { Text(error) }
    }
    ReminderRecoveryActions(
        reminders = state.plannerReminders,
        busy = busy,
        inProfile = false,
        onToggle = onToggleReminders,
        onOpenSettings = onOpenNotificationSettings,
        onDismissHint = onDismissReminderHint,
    )
    SlidingSections(view, "Planner section") { page ->
        if (page == PlannerView.WEEK) {
            PlannerWeekScheduleSection(
                state = state,
                profile = profile,
                today = today,
                courses = courses,
                editClass = editClass,
                busy = busy,
                emptyBottomClearance = emptyBottomClearance,
                emptyMotion = emptyMotion,
            )
        } else {
            val items = agendaItems
            val guide = items.isEmpty() && LocalTour.current?.step != QuickTourStep.SWIPE
            Crossfade(
                guide,
                animationSpec = if (animatorsEnabled) tween(180, easing = androidx.compose.animation.core.CubicBezierEasing(.32f, .72f, 0f, 1f)) else snap(),
                label = "Agenda example",
            ) { showGuide ->
                if (showGuide) {
                    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        PlannerExampleCard()
                        PlannerEmptyState(page, emptyBottomClearance, emptyMotion)
                    }
                } else {
                    PageRows(items, { it.id }, focusedId = highlightedPlanId) { item ->
                        val isHighlighted = item.id == highlightedPlanId
                        val bringIntoViewRequester = remember { BringIntoViewRequester() }
                        LaunchedEffect(isHighlighted, page) {
                            if (isHighlighted) {
                                runCatching { bringIntoViewRequester.bringIntoView() }
                            }
                        }
                        val borderColor by animateColorAsState(
                            targetValue = if (isHighlighted) colors.accent else colors.cardBorder,
                            animationSpec = if (animatorsEnabled) tween(220, easing = androidx.compose.animation.core.CubicBezierEasing(.32f, .72f, 0f, 1f)) else snap(),
                            label = "planHighlightBorder",
                        )
                        val openItem: () -> Unit = {
                            clearError()
                            editing = item.id
                        }
                        SwipeablePlan(
                            enabled = !busy,
                            onToggle = { onToggleCompleted(item) },
                            onOpen = openItem,
                        ) { transition ->
                            GroupedCard(
                                onClick = openItem,
                                enabled = transition.enabled,
                                border = BorderStroke(if (isHighlighted) 2.dp else 1.dp, borderColor),
                                modifier = Modifier
                                    .bringIntoViewRequester(bringIntoViewRequester)
                                    .testTag("planner_item_${item.id}"),
                            ) {
                                AgendaCardRow(checkbox = {
                                    Box(
                                        Modifier.fillMaxSize().clip(CircleShape)
                                            .semantics { contentDescription = "Complete ${item.title}" }
                                            .toggleable(transition.checked, enabled = transition.enabled, role = Role.Checkbox) {
                                                transition.complete()
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        PlanRing(transition)
                                    }
                                }) {
                                    PlanSummary(
                                        item = item,
                                        strike = { transition.strike },
                                        today = today,
                                        course = courses[item.courseId]?.code,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    if (view == PlannerView.WEEK) return
    editing?.let { id ->
        val existing = state.plans.find { it.id == id }
        if (id.isEmpty() || existing != null) {
            PlanEditor(
                profileId = profile.id,
                today = today,
                existing = existing,
                courses = courses.values.toList(),
                reminders = state.plannerReminders,
                busy = planSaving,
                error = error,
                dismiss = { clearError(); editing = null },
                submit = { item, delete ->
                    onChange(item, delete) {
                        editing = null
                        if (!delete && existing == null) onViewChange(PlannerView.AGENDA)
                    }
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlanEditor(
    profileId: String,
    today: LocalDate,
    existing: PlanItem?,
    courses: List<Course>,
    reminders: PlannerReminderUiState,
    busy: Boolean,
    error: String?,
    dismiss: () -> Unit,
    submit: (PlanItem, Boolean) -> Unit,
) {
    val colors = MsritianTheme.colors
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: PlanKind.DEADLINE) }
    var date by rememberSaveable { mutableStateOf(existing?.date ?: today.toString()) }
    var minute by rememberSaveable { mutableStateOf(existing?.minute) }
    var courseId by rememberSaveable { mutableStateOf(existing?.courseId) }
    var pickingCourse by rememberSaveable { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val day = remember(date, today) { runCatching { LocalDate.parse(date) }.getOrElse { today } }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    var pickingTime by rememberSaveable { mutableStateOf(false) }
    if (pickingDate) DashboardDateDialog(day, { pickingDate = false }, secure = true) {
        date = it.toString()
        pickingDate = false
    }
    GroupedSheet(
        title = if (existing == null) "New item" else "Edit item",
        dismiss = dismiss,
        closeLabel = "Cancel",
        closeEnabled = !busy,
        action = "Save",
        actionEnabled = !busy && title.isNotBlank(),
        page = if (pickingCourse) SheetPage("Course", { pickingCourse = false }) {
            CourseSheetOptions(courses, courseId, allowNone = true) {
                courseId = it?.id
                pickingCourse = false
            }
        } else null,
        onAction = {
            submit(PlanItem(profileId, id, kind, title.trim(), date, minute, courseId, existing?.completed ?: false), false)
        },
    ) {
        SheetGroup {
            SheetField(title, { title = it.filterNot(Char::isISOControl).take(100) }, "Title")
        }
        val selectedMinute = minute
        val note = when {
            selectedMinute == null -> stringResource(R.string.planner_editor_untimed_note)
            reminders.isActive -> stringResource(R.string.planner_editor_timed_on_note, plannerClock(selectedMinute))
            reminders.needsSystemSettings -> stringResource(R.string.planner_editor_timed_paused_note)
            else -> stringResource(R.string.planner_editor_timed_off_note)
        }
        SheetGroup(footer = note) {
            SheetMenu("Type", kind.label, !busy, PlanKind.entries.map { it.label }, kind.ordinal, keepIme = true) {
                kind = PlanKind.entries[it]
            }
            SheetDivider()
            SheetRow("Date", value = planDate(day, today), enabled = !busy, onClick = { pickingDate = true })
            SheetDivider()
            SheetRow(stringResource(R.string.picker_time_title), value = selectedMinute?.let { plannerClock(it) } ?: "All day",
                enabled = !busy, onClick = { pickingTime = true }, trailing = if (selectedMinute == null) null else ({
                    TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = { minute = null }, enabled = !busy) { Text("All day") }
                }),
            )
            SheetDivider()
            SheetRow("Course", value = courses.firstOrNull { it.id == courseId }?.name ?: "None",
                enabled = !busy, maxLines = 2, onClick = { pickingCourse = true })
        }
        if (error != null) NoticeBanner(tone = NoticeTone.ERROR) { Text(error) }
        if (existing != null) {
            SheetGroup {
                SheetRow("Delete item", enabled = !busy, destructive = true, onClick = { deleting = true })
            }
        }
        if (deleting && existing != null) {
            AppAlertDialog(
                onDismissRequest = { deleting = false },
                title = { Text("Delete to-do?") },
                text = { Text(existing.title) },
                confirmButton = {
                    DialogAction(destructive = true, onClick = { submit(existing, true) }, enabled = !busy, hapticEnabled = true) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    DialogAction(onClick = { deleting = false }, enabled = !busy) { Text("Cancel") }
                },
            )
        }
    }
    if (pickingTime) DashboardTimeSheet(minute ?: DefaultPlannerTime, stringResource(R.string.picker_time_title), dismiss = { pickingTime = false }) {
        minute = it
        pickingTime = false
    }

}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PlannerWeekScheduleSection(
    state: DashboardState,
    profile: Profile,
    today: LocalDate,
    courses: Map<String, Course>,
    busy: Boolean,
    editClass: (TimetableEditorRequest) -> Unit,
    emptyBottomClearance: Dp,
    emptyMotion: PlannerEmptyMotion,
) {
    val colors = MsritianTheme.colors
    val overrides = rememberSmartTimetableOverrides(profile.id)
    val index = remember(profile.id, state.timetable, courses, state.plans, overrides) {
        buildSmartTimetableIndex(state.timetable, courses, state.plans, overrides, profile.id)
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var request by remember(profile.id) { mutableStateOf<SmartOverrideSheetRequest?>(null) }
    request?.let { current ->
        SmartTimetableOverrideSheet(
            request = current, profileId = profile.id, courses = courses.values.toList(),
            smartIndex = index, today = today, busy = busy, onDismiss = { request = null },
            onOpenOriginalEntry = { editClass(TimetableEditorRequest.Edit(it)) },
        )
    }
    val todayWeek = remember(today) { weekStartFor(today) }
    val portalWeekStarts = remember(state.timetable) {
        state.timetable
            .asSequence()
            .filter { it.source == EntrySource.PORTAL }
            .mapNotNull { it.date?.let { d -> runCatching { LocalDate.parse(d) }.getOrNull() } }
            .map(::weekStartFor)
            .distinct()
            .sorted()
            .toList()
    }
    val hasClassesThisWeek = remember(index, todayWeek, state.plans) {
        weekDates(todayWeek).any { collegeEventsOn(state.plans, it).isNotEmpty() || index.hasActiveClasses(it) || it in index.overridesBySourceDate || it in index.portalByDate }
    }
    val defaultWeekStart = remember(todayWeek, portalWeekStarts, hasClassesThisWeek) {
        if (hasClassesThisWeek || portalWeekStarts.isEmpty()) {
            todayWeek
        } else {
            portalWeekStarts.firstOrNull { !it.isBefore(todayWeek) } ?: portalWeekStarts.first()
        }
    }
    var selectedWeekIso by rememberSaveable(profile.id, portalWeekStarts.size) {
        mutableStateOf(defaultWeekStart.toString())
    }
    val selectedWeek = remember(selectedWeekIso, defaultWeekStart) {
        runCatching { LocalDate.parse(selectedWeekIso) }.getOrElse { defaultWeekStart }
    }
    val weekDays = remember(selectedWeek) { weekDates(selectedWeek) }
    if (!index.hasAnyEntries && !index.hasAnyOverrides && index.holidaysByDate.isEmpty() &&
        state.plans.none { it.source == EntrySource.PORTAL }) {
        PlannerEmptyState(PlannerView.WEEK, emptyBottomClearance, emptyMotion)
        return
    }

    val weekEnd = selectedWeek.plusDays(6)
    val weekRangeLabel = remember(selectedWeek, weekEnd) {
        val fmt = DateTimeFormatter.ofPattern("d MMM", java.util.Locale.getDefault())
        val endFmt = DateTimeFormatter.ofPattern("d MMM yyyy", java.util.Locale.getDefault())
        "${fmt.format(selectedWeek)} – ${endFmt.format(weekEnd)}"
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DayStepButton(
            forward = false,
            label = "Previous week",
            onClick = { selectedWeekIso = selectedWeek.minusWeeks(1).toString() },
            modifier = Modifier.testTag("planner_week_prev"),
        )
        Text(
            text = weekRangeLabel,
            style = MsritianTheme.typography.headline,
            color = colors.text,
            modifier = Modifier.testTag("planner_week_range_label"),
        )
        DayStepButton(
            forward = true,
            label = "Next week",
            onClick = { selectedWeekIso = selectedWeek.plusWeeks(1).toString() },
            modifier = Modifier.testTag("planner_week_next"),
        )
    }

    var renderedAny = false
    for (date in weekDays) {
        val day = date.dayOfWeek.value
        val schedule = remember(index, date, today) {
            resolveSmartDaySchedule(date, today.atStartOfDay(), index)
        }
        val events = collegeEventsOn(state.plans, date)
        if (events.isEmpty() && schedule.activeClasses.isEmpty() && !schedule.hasChanges && !schedule.isHoliday) continue
        renderedAny = true
        Text(
            text = "${dayOfWeekFullName(day)} · ${date.format(DateTimeFormatter.ofPattern("d MMM"))}",
            style = MsritianTheme.typography.headline,
            color = if (date == today) colors.accentText else colors.text,
            modifier = Modifier.semantics { heading() },
        )
        CollegeEvents(events, today)
        schedule.holidays.filter { it.source != EntrySource.PORTAL }.forEach {
            Text(it.title, color = colors.muted)
        }
        schedule.activeClasses.forEach { item ->
            PlannerSmartWeekClassCard(
                item = item,
                today = today,
                onAdjustDate = { request = SmartOverrideSheetRequest.AdjustClass(item) },
            )
        }
        SmartDayOverridesSection(
            daySchedule = schedule,
            today = today,
            onRestoreOverride = { override ->
                scope.launch { SmartTimetableStore.removeOverride(context, profile.id, override.id) }
            },
            onAdjustPausedClass = { request = SmartOverrideSheetRequest.AdjustClass(it, isPausedForHoliday = true) },
        )
    }
    if (!renderedAny) {
        PlannerEmptyState(PlannerView.WEEK, emptyBottomClearance, emptyMotion)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun PortalPlanDetailSheet(
    item: PlanItem,
    today: LocalDate,
    onDismiss: () -> Unit,
) {
    val parsedDate = remember(item.date) { runCatching { LocalDate.parse(item.date) }.getOrNull() }
    val dateText = remember(parsedDate, today) {
        parsedDate?.let { planDate(it, today) } ?: item.date
    }
    val timeText = run {
        item.minute?.let { start ->
            item.endMinute?.let { end -> "${plannerClock(start)} – ${plannerClock(end)}" }
                ?: plannerClock(start)
        }
    }

    GroupedSheet(item.title, dismiss = onDismiss, titleTag = "portal_plan_detail_title",
        closeLabel = stringResource(R.string.portal_entry_close)) {
        SheetGroup {
            SheetRow(dateText, subtitle = timeText)
            item.location?.takeIf(String::isNotBlank)?.let {
                SheetDivider()
                SheetRow(it)
            }
        }
        if (item.source == EntrySource.PORTAL) Text(stringResource(R.string.portal_entry_readonly_event), Modifier.testTag("portal_plan_readonly_note"),
            style = MsritianTheme.typography.caption, color = MsritianTheme.colors.textSecondary)
    }
}
