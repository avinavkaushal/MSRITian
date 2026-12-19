package dev.msritian.ui

import android.animation.ValueAnimator
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.keyframes
import android.app.TimePickerDialog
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
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.*
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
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

internal fun collegeEventsOn(items: List<PlanItem>, date: LocalDate): List<PlanItem> {
    val day = date.toString()
    return items.filter { it.source == EntrySource.PORTAL && it.date == day }
}

private fun planDate(date: LocalDate, today: LocalDate): String {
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
        item.endMinute?.let { end -> "${formatTimeMinute(start)} – ${formatTimeMinute(end)}" }
            ?: formatTimeMinute(start)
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
                days in 0L..1L -> colors.accent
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
    val stateText = when {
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

    Box(
        modifier = Modifier.tourAnchor(QuickTourStep.BELL)
            .size(MsritianButtonDefaults.MinTouchHeight)
            .glassActionShape()
            .toggleable(
                value = reminders.optedIn,
                enabled = !busy,
                role = Role.Switch,
                onValueChange = onToggle,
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlannerReminderCard(
    reminders: PlannerReminderUiState,
    busy: Boolean,
    onToggle: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
    onDismissHint: () -> Unit = {},
) {
    val colors = MsritianTheme.colors

    GroupedCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 5.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                .clip(MsritianTheme.shapes.small)
                .toggleable(
                    value = reminders.optedIn,
                    interactionSource = null,
                    indication = null,
                    enabled = !busy,
                    role = Role.Switch,
                    onValueChange = onToggle,
                )
                .testTag("profile_reminders_switch"),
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
    onClick: () -> Unit,
) {
    val week = view == PlannerView.WEEK
    val colors = MsritianTheme.colors
    Surface(
        onClick = onClick,
        modifier = Modifier.tourAnchor(QuickTourStep.ADD).testTag(if (week) "planner_add_class" else "planner_add_item")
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

    val archived = state.plans.filter { planDestination(it) == PlannerView.ARCHIVE }
    val pulse = remember(profile?.id, view) { Animatable(0f) }
    var previous by remember(profile?.id, view) { mutableStateOf<Int?>(null) }
    var announced by remember(profile?.id, view) { mutableStateOf(false) }
    LaunchedEffect(archived.size, state.loaded, view, profile?.id) {
        val before = previous
        previous = if (state.loaded) archived.size else null
        announced = false
        pulse.snapTo(0f)
        if (view == PlannerView.AGENDA && state.loaded && before != null && archived.size > before) {
            announced = true
            if (animatorsEnabled) pulse.animateTo(0f, keyframes {
                durationMillis = 420
                1f at 170
            })
            delay(1200)
            announced = false
        }
    }
    if (view == PlannerView.ARCHIVE) {
        val selecting = selection.ids.isNotEmpty()
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            if (selecting) Text("${selection.ids.size} selected", style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.weight(1f).semantics { heading(); liveRegion = LiveRegionMode.Polite })
            else Title("Archive")
            TertiaryButton(onClick = onArchiveBack, enabled = !selection.deleting) {
                Text(if (selecting) "Cancel" else "Back")
            }
        }
        if (error != null) NoticeBanner(tone = NoticeTone.ERROR) { Text(error) }
        if (archived.isEmpty()) PlannerEmptyState(view)
        Column {
            archived.asReversed().forEach { item ->
                key(item.id) {
                    ArchiveRow(item, selection, busy || planSaving, { onToggleCompleted(item) }) {
                        PlanSummary(item, today, courses[item.courseId]?.code, Modifier.weight(1f))
                    }
                }
            }
        }
        return
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Title(stringResource(R.string.planner_title))
        val actionSize = MsritianButtonDefaults.MinTouchHeight
        val actionGap = 8.dp
        if (profile != null && view == PlannerView.WEEK) {
            // Match Agenda's two controls even when the title wraps at large font sizes.
            Spacer(Modifier.size(actionSize * 2 + actionGap, actionSize))
        } else if (profile != null) {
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
    if (view == PlannerView.WEEK) {
        PlannerWeekScheduleSection(
            state = state,
            profile = profile,
            today = today,
            courses = courses,
            editClass = editClass,
            busy = busy,
        )
        return
    }
    val items = state.plans.filter { planDestination(it) == PlannerView.AGENDA }
    if (items.isEmpty() && LocalTour.current?.step != QuickTourStep.SWIPE) {
        PlannerEmptyState(view)
    }
    Column {
        items.forEach { item ->
            key(item.id) {
                val isHighlighted = item.id == highlightedPlanId
                val bringIntoViewRequester = remember { BringIntoViewRequester() }
                LaunchedEffect(isHighlighted, view) {
                    if (isHighlighted) {
                        runCatching { bringIntoViewRequester.bringIntoView() }
                    }
                }
                val borderColor by animateColorAsState(
                    targetValue = if (isHighlighted) colors.accent else colors.border,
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
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Box(
                                Modifier.size(48.dp).clip(CircleShape)
                                    .semantics { contentDescription = "Complete ${item.title}" }
                                    .toggleable(false, enabled = transition.enabled, role = Role.Checkbox) {
                                        transition.complete()
                                    },
                                contentAlignment = Alignment.Center,
                            ) {
                                PlanRing(transition)
                            }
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
    val context = LocalContext.current
    val colors = MsritianTheme.colors
    val id = rememberSaveable { existing?.id ?: UUID.randomUUID().toString() }
    var title by rememberSaveable { mutableStateOf(existing?.title.orEmpty()) }
    var kind by rememberSaveable { mutableStateOf(existing?.kind ?: PlanKind.DEADLINE) }
    var date by rememberSaveable { mutableStateOf(existing?.date ?: today.toString()) }
    var minute by rememberSaveable { mutableStateOf(existing?.minute) }
    var courseId by rememberSaveable { mutableStateOf(existing?.courseId) }
    var menu by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    val day = remember(date, today) { runCatching { LocalDate.parse(date) }.getOrElse { today } }
    var pickingDate by rememberSaveable { mutableStateOf(false) }
    if (pickingDate) {
        val picker = rememberDatePickerState(
            initialSelectedDateMillis = day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        )
        val palette = dashboardDatePickerColors()
        DatePickerDialog(
            onDismissRequest = { pickingDate = false },
            colors = palette,
            properties = androidx.compose.ui.window.DialogProperties(
                securePolicy = androidx.compose.ui.window.SecureFlagPolicy.SecureOn,
            ),
            confirmButton = {
                TertiaryButton(enabled = picker.selectedDateMillis != null, onClick = {
                    picker.selectedDateMillis?.let {
                        date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate().toString()
                    }
                    pickingDate = false
                }) { Text("Set date") }
            },
            dismissButton = {
                TertiaryButton(onClick = { pickingDate = false }) { Text("Cancel") }
            },
        ) { DatePicker(state = picker, colors = palette) }
    }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .navigationBarsPadding()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = if (existing == null) "New item" else "Edit item",
                style = MsritianTheme.typography.title2,
                color = colors.text,
                modifier = Modifier.semantics { heading() },
            )
            AppTextField(
                value = title,
                onValueChange = { title = it.filterNot(Char::isISOControl).take(100) },
                label = { Text("Title") },
                modifier = Modifier.fillMaxWidth(),
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PlanKind.entries.forEach { option ->
                    val isSelected = kind == option
                    FilterChip(
                        selected = isSelected,
                        enabled = !busy,
                        onClick = { kind = option },
                        modifier = Modifier.heightIn(min = MsritianButtonDefaults.MinTouchHeight),
                        shape = MsritianTheme.shapes.small,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = colors.surface,
                            labelColor = colors.text,
                            selectedContainerColor = colors.accentContainer,
                            selectedLabelColor = colors.onAccentContainer,
                        ),
                        border = FilterChipDefaults.filterChipBorder(
                            enabled = !busy,
                            selected = isSelected,
                            borderColor = colors.input,
                            selectedBorderColor = colors.accent,
                        ),
                        label = { Text(option.label) },
                    )
                }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                SecondaryButton(
                    onClick = { pickingDate = true },
                    enabled = !busy,
                ) { Text(planDate(day, today)) }
                SecondaryButton(
                    onClick = {
                        val start = minute ?: 540
                        TimePickerDialog(context, { _, h, m -> minute = 60 * h + m }, start / 60, start % 60, true).show()
                    },
                    enabled = !busy,
                ) { Text(minute?.let(::formatTimeMinute) ?: "Add time") }
                if (minute != null) {
                    TertiaryButton(onClick = { minute = null }, enabled = !busy) { Text("All day") }
                }
            }
            val selectedMinute = minute
            Text(
                text = when {
                    selectedMinute == null -> stringResource(R.string.planner_editor_untimed_note)
                    reminders.isActive -> stringResource(R.string.planner_editor_timed_on_note, formatTimeMinute(selectedMinute))
                    reminders.needsSystemSettings -> stringResource(R.string.planner_editor_timed_paused_note)
                    else -> stringResource(R.string.planner_editor_timed_off_note)
                },
                style = MsritianTheme.typography.caption,
                color = colors.muted,
            )
            Box {
                SecondaryButton(onClick = { menu = true }, enabled = !busy) {
                    Text(courses.find { it.id == courseId }?.let { "${it.code} · ${it.name}" } ?: "Choose course (optional)")
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("No course") }, onClick = { courseId = null; menu = false })
                    courses.forEach { course ->
                        DropdownMenuItem(
                            text = { Text("${course.code} · ${course.name}") },
                            onClick = { courseId = course.id; menu = false },
                        )
                    }
                }
            }
            if (error != null) {
                NoticeBanner(tone = NoticeTone.ERROR) { Text(error) }
            }
            PrimaryButton(
                onClick = {
                    submit(PlanItem(profileId, id, kind, title.trim(), date, minute, courseId, existing?.completed ?: false), false)
                },
                enabled = !busy && title.isNotBlank(),
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save item") }
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                TertiaryButton(onClick = dismiss, enabled = !busy) { Text("Cancel") }
                if (existing != null) {
                    TertiaryButton(onClick = { deleting = true }, enabled = !busy) {
                        Text("Delete item", color = colors.error)
                    }
                }
            }
        }
        if (deleting && existing != null) {
            AlertDialog(
                onDismissRequest = { deleting = false },
                containerColor = colors.surface,
                titleContentColor = colors.text,
                textContentColor = colors.muted,
                title = { Text("Delete this item?") },
                text = { Text(existing.title) },
                confirmButton = {
                    TertiaryButton(onClick = { submit(existing, true) }, enabled = !busy, hapticEnabled = true) {
                        Text("Delete", color = colors.error)
                    }
                },
                dismissButton = {
                    TertiaryButton(onClick = { deleting = false }, enabled = !busy) { Text("Cancel") }
                },
            )
        }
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
        PlannerEmptyState(PlannerView.WEEK)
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
        TertiaryButton(
            onClick = { selectedWeekIso = selectedWeek.minusWeeks(1).toString() },
            modifier = Modifier.testTag("planner_week_prev"),
        ) {
            Text("<")
        }
        Text(
            text = weekRangeLabel,
            style = MsritianTheme.typography.headline,
            color = colors.text,
            modifier = Modifier.testTag("planner_week_range_label"),
        )
        TertiaryButton(
            onClick = { selectedWeekIso = selectedWeek.plusWeeks(1).toString() },
            modifier = Modifier.testTag("planner_week_next"),
        ) {
            Text(">")
        }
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
            color = if (date == today) colors.accent else colors.text,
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
        PlannerEmptyState(PlannerView.WEEK, selectedWeekEmpty = true)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PortalPlanDetailSheet(
    item: PlanItem,
    today: LocalDate,
    onDismiss: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val parsedDate = remember(item.date) { runCatching { LocalDate.parse(item.date) }.getOrNull() }
    val dateText = remember(parsedDate, today) {
        parsedDate?.let { planDate(it, today) } ?: item.date
    }
    val timeText = remember(item.minute, item.endMinute) {
        item.minute?.let { start ->
            item.endMinute?.let { end -> "${formatTimeMinute(start)} – ${formatTimeMinute(end)}" }
                ?: formatTimeMinute(start)
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = item.title,
                style = MsritianTheme.typography.title2,
                color = colors.text,
                modifier = Modifier.testTag("portal_plan_detail_title"),
            )
            if (item.kind != PlanKind.REMINDER) TagBadge(item.kind.label)
            GroupedCard(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(dateText, style = MsritianTheme.typography.headline, color = colors.text)
                if (timeText != null) {
                    Text(timeText, style = MsritianTheme.typography.bodySecondary.tabularFigures(), color = colors.muted)
                }
                item.location?.takeIf { it.isNotBlank() }?.let { loc ->
                    Text(loc, style = MsritianTheme.typography.caption, color = colors.muted)
                }
            }
            Text(
                text = stringResource(R.string.portal_entry_readonly_event),
                style = MsritianTheme.typography.caption,
                color = colors.muted,
                modifier = Modifier.testTag("portal_plan_readonly_note"),
            )
            SecondaryButton(
                onClick = onDismiss,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.portal_entry_close))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
