package dev.msritian.ui

import android.animation.ValueAnimator
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.*
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.UUID

private enum class PlannerView(val label: String) {
    AGENDA("Agenda"), WEEK("Week"), DONE("Done")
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

internal fun comingUpItems(items: List<PlanItem>, today: LocalDate): List<PlanItem> {
    val day = today.toString()
    val end = today.plusDays(7).toString()
    val overdue = items.lastOrNull {
        !it.completed && it.date < day && (it.kind == PlanKind.DEADLINE || it.kind == PlanKind.STUDY)
    }
    return listOfNotNull(overdue) + items.filter { !it.completed && it.date > day && it.date <= end }.take(3)
}

@Composable
internal fun HomePlans(items: List<PlanItem>, today: LocalDate, openPlanner: () -> Unit) {
    val visible = remember(items, today) { comingUpItems(items, today) }
    if (visible.isEmpty()) return
    GroupedCard(onClick = openPlanner) {
        Text("Coming up", style = MsritianTheme.typography.headline, color = MsritianTheme.colors.accent)
        visible.forEach { item ->
            HairlineDivider()
            PlanSummary(item, today, null)
        }
    }
}

@Composable
private fun PlanSummary(
    item: PlanItem,
    today: LocalDate,
    course: String?,
    modifier: Modifier = Modifier,
) {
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
        Text(
            text = item.title,
            style = MsritianTheme.typography.headline,
            color = colors.text,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = details,
            style = MsritianTheme.typography.captionMedium,
            color = when {
                item.completed -> colors.muted
                days < 0 && item.kind in setOf(PlanKind.DEADLINE, PlanKind.STUDY) -> colors.error
                days in 0L..1L -> colors.accent
                else -> colors.muted
            },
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
        animationSpec = if (animatorsEnabled) tween(220) else snap(),
        label = "reminderBellGlyph",
    )
    val containerColor by animateColorAsState(
        targetValue = when {
            recovery != ReminderRecovery.NONE -> colors.warningContainer
            glyph == ReminderBellGlyph.ON -> colors.accentContainer
            else -> colors.surface
        },
        animationSpec = if (animatorsEnabled) tween(180) else snap(),
        label = "reminderBellContainer",
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            recovery != ReminderRecovery.NONE -> colors.onWarningContainer
            glyph == ReminderBellGlyph.ON -> colors.onAccentContainer
            else -> colors.muted
        },
        animationSpec = if (animatorsEnabled) tween(180) else snap(),
        label = "reminderBellContent",
    )
    val borderColor by animateColorAsState(
        targetValue = when {
            recovery != ReminderRecovery.NONE -> colors.warning.copy(alpha = 0.45f)
            glyph == ReminderBellGlyph.ON -> colors.accent.copy(alpha = 0.5f)
            else -> colors.input
        },
        animationSpec = if (animatorsEnabled) tween(180) else snap(),
        label = "reminderBellBorder",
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
        modifier = Modifier
            .size(MsritianButtonDefaults.MinTouchHeight)
            .clip(CircleShape)
            .background(containerColor)
            .border(BorderStroke(1.dp, borderColor), CircleShape)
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

    GroupedCard(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                .clip(MsritianTheme.shapes.small)
                .toggleable(
                    value = reminders.optedIn,
                    enabled = !busy,
                    role = Role.Switch,
                    onValueChange = onToggle,
                )
                .testTag("profile_reminders_switch")
                .padding(vertical = 2.dp),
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
                colors = SwitchDefaults.colors(
                    checkedThumbColor = colors.onAccent,
                    checkedTrackColor = colors.accent,
                    uncheckedThumbColor = colors.muted,
                    uncheckedTrackColor = colors.controls,
                    uncheckedBorderColor = colors.input,
                ),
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

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlannerScreen(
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
) {
    val profile = state.profile
    val colors = MsritianTheme.colors
    val animatorsEnabled = ValueAnimator.areAnimatorsEnabled()
    var view by rememberSaveable { mutableStateOf(PlannerView.AGENDA) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var inspectingPortalPlanId by rememberSaveable { mutableStateOf<String?>(null) }
    var highlightedPlanId by remember { mutableStateOf<String?>(null) }
    val courses = remember(state.courses) { state.courses.associate { it.course.id to it.course } }

    LaunchedEffect(focusedPlanId, state.plans, state.loaded) {
        val targetId = focusedPlanId ?: return@LaunchedEffect
        val matched = state.plans.find { it.id == targetId }
        if (matched != null) {
            view = if (matched.completed) PlannerView.DONE else PlannerView.AGENDA
            highlightedPlanId = matched.id
            onClearFocusedPlan()
        } else if (state.loaded) {
            view = PlannerView.AGENDA
            onClearFocusedPlan()
        }
    }
    LaunchedEffect(highlightedPlanId) {
        if (highlightedPlanId != null) {
            delay(2_500L)
            highlightedPlanId = null
        }
    }

    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        Title(stringResource(R.string.planner_title))
        if (profile != null) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (view != PlannerView.WEEK) {
                    ReminderBellToggle(
                        reminders = state.plannerReminders,
                        today = today,
                        busy = busy,
                        onToggle = onToggleReminders,
                    )
                }
                if (view == PlannerView.WEEK) {
                    PrimaryButton(onClick = { editClass(TimetableEditorRequest.Add(today.dayOfWeek.value)) }) {
                        Text("Add class")
                    }
                } else {
                    PrimaryButton(onClick = { clearError(); editing = "" }, enabled = !busy) {
                        Text("Add item")
                    }
                }
            }
        }
    }
    if (profile == null) {
        Text("Sync a semester to start planning.", color = colors.muted)
        return
    }
    SegmentedControl(PlannerView.entries, view, { view = it }, { it.label })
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
        )
        return
    }
    val done = view == PlannerView.DONE
    val items = state.plans.filter { it.completed == done }.let { if (done) it.reversed() else it }
    if (items.isEmpty()) {
        GroupedCard {
            Text(if (done) "Nothing completed yet" else "Your agenda is clear", style = MsritianTheme.typography.headline)
            if (!done) Text("Add a deadline, exam or reminder.", style = MsritianTheme.typography.bodySecondary, color = colors.muted)
        }
    }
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
                animationSpec = if (animatorsEnabled) tween(220) else snap(),
                label = "planHighlightBorder",
            )
            GroupedCard(
                onClick = {
                    clearError()
                    if (item.source == EntrySource.PORTAL) {
                        inspectingPortalPlanId = item.id
                    } else {
                        editing = item.id
                    }
                },
                enabled = !busy,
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
                    Checkbox(
                        checked = item.completed,
                        enabled = !busy,
                        modifier = Modifier.semantics {
                            contentDescription = if (done) "Reopen ${item.title}" else "Complete ${item.title}"
                        },
                        onCheckedChange = {
                            onToggleCompleted(item)
                        },
                    )
                    PlanSummary(
                        item = item,
                        today = today,
                        course = courses[item.courseId]?.code,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
    inspectingPortalPlanId?.let { portalPlanId ->
        val item = state.plans.find { it.id == portalPlanId }
        if (item != null) {
            PortalPlanDetailSheet(
                item = item,
                today = today,
                busy = busy,
                onToggleCompleted = {
                    onToggleCompleted(item)
                },
                onDismiss = { inspectingPortalPlanId = null },
            )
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
                busy = busy,
                error = error,
                dismiss = { clearError(); editing = null },
                submit = { item, delete ->
                    onChange(item, delete) {
                        editing = null
                        if (!delete && existing == null) view = PlannerView.AGENDA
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
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d -> date = LocalDate.of(y, m + 1, d).toString() },
                            day.year,
                            day.monthValue - 1,
                            day.dayOfMonth,
                        ).show()
                    },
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
    editClass: (TimetableEditorRequest) -> Unit,
) {
    val colors = MsritianTheme.colors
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
    val hasClassesThisWeek = remember(state.timetable, todayWeek) {
        weekDates(todayWeek).any { d -> state.timetable.any { it.appliesToDate(d) } }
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
    val headerMeta = remember(profile.branch, profile.section) {
        listOfNotNull(
            profile.branch?.takeIf { it.isNotBlank() },
            profile.section?.takeIf { it.isNotBlank() }?.let { "Sec $it" },
        ).joinToString(" · ")
    }
    val syncStatus = state.portalSyncStatus
    val statusNote = remember(syncStatus) {
        when (syncStatus?.timetableStatus) {
            PortalSectionStatus.AVAILABLE -> {
                val start = syncStatus.timetableScopeStart
                val end = syncStatus.timetableScopeEnd
                if (start != null && end != null) "Portal timetable: $start to $end" else null
            }
            PortalSectionStatus.PARTIAL -> "Partial portal timetable synced; cached weeks preserved."
            PortalSectionStatus.UNAVAILABLE -> {
                if (syncStatus.timetableSyncedAt != null) {
                    "Portal timetable unavailable on last sync; showing previously saved classes."
                } else {
                    null
                }
            }
            null -> null
        }
    }

    if (headerMeta.isNotEmpty() || statusNote != null) {
        GroupedCard(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (headerMeta.isNotEmpty()) {
                Text(headerMeta, style = MsritianTheme.typography.headline, color = colors.text)
            }
            if (statusNote != null) {
                Text(statusNote, style = MsritianTheme.typography.caption, color = colors.muted)
            }
        }
    }

    if (state.timetable.isEmpty()) {
        Text("No weekly classes yet.", color = colors.muted)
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
        val entries = state.timetable
            .filter { it.appliesToDate(date) }
            .sortedWith(
                compareBy<TimetableEntry> { it.startMinute }
                    .thenBy { it.endMinute }
                    .thenBy { courses[it.courseId]?.code.orEmpty() }
                    .thenBy { it.batch.orEmpty() }
                    .thenBy { it.id },
            )
        if (entries.isEmpty()) continue
        renderedAny = true
        Text(
            text = if (entries.any { it.source == EntrySource.PORTAL }) {
                "${dayOfWeekFullName(day)} · ${date.format(DateTimeFormatter.ofPattern("d MMM"))}"
            } else {
                dayOfWeekFullName(day)
            },
            style = MsritianTheme.typography.headline,
            color = if (date == today) colors.accent else colors.text,
            modifier = Modifier.semantics { heading() },
        )
        entries.forEach { entry ->
            GroupedCard(
                onClick = { editClass(TimetableEditorRequest.Edit(entry)) },
                modifier = Modifier.testTag("planner_week_entry_${entry.id}"),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = courses[entry.courseId]?.name.orEmpty(),
                        style = MsritianTheme.typography.headline,
                        modifier = Modifier.weight(1f),
                    )
                    if (entry.source == EntrySource.PORTAL) {
                        TagBadge(stringResource(R.string.portal_entry_badge))
                    }
                }
                Text(
                    listOfNotNull(
                        "${formatTimeMinute(entry.startMinute)} – ${formatTimeMinute(entry.endMinute)}",
                        entry.batch,
                        entry.room,
                    ).joinToString(" · "),
                    color = colors.muted,
                    style = MsritianTheme.typography.captionMedium,
                )
            }
        }
    }
    if (!renderedAny) {
        Text("No classes scheduled for this week.", color = colors.muted)
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PortalPlanDetailSheet(
    item: PlanItem,
    today: LocalDate,
    busy: Boolean,
    onToggleCompleted: () -> Unit,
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
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                TagBadge(stringResource(R.string.portal_entry_badge))
                TagBadge(item.kind.label)
            }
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
            PrimaryButton(
                onClick = onToggleCompleted,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(if (item.completed) "Reopen" else "Mark done")
            }
            SecondaryButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(stringResource(R.string.portal_entry_close))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
