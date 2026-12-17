package dev.msritian.ui

import android.app.DatePickerDialog
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.Course
import dev.msritian.data.EntrySource
import dev.msritian.data.MAX_TIMETABLE_ROOM_LENGTH
import dev.msritian.data.PlanItem
import dev.msritian.data.SmartCountdownState
import dev.msritian.data.SmartDaySchedule
import dev.msritian.data.SmartOverrideKind
import dev.msritian.data.SmartScheduleOrigin
import dev.msritian.data.SmartScheduledClass
import dev.msritian.data.SmartTimetableIndex
import dev.msritian.data.SmartTimetableOverride
import dev.msritian.data.SmartTimetableStore
import dev.msritian.data.TimetableEntry
import dev.msritian.data.TimelineStatus
import dev.msritian.data.UpcomingClassSlot
import dev.msritian.data.entryOverrideId
import dev.msritian.data.formatCountdownDuration
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.normalizeTimetableRoom
import dev.msritian.data.parseSlotDateOrNull
import dev.msritian.data.parseTimeInput
import dev.msritian.data.validateAndBuildSmartOverride
import dev.msritian.portal.PortalSyncEnvironment
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.UUID

internal sealed interface SmartOverrideSheetRequest {
    data class AdjustClass(
        val scheduled: SmartScheduledClass,
        val isPausedForHoliday: Boolean = false,
    ) : SmartOverrideSheetRequest

    data class AddExtra(val date: LocalDate) : SmartOverrideSheetRequest
}

@Composable
private fun smartActionTextColor(): Color {
    val colors = MsritianTheme.colors
    return if (colors.surface.luminance() < 0.5f) colors.onAccentContainer else colors.accent
}

private fun formatSmartDateLabel(date: LocalDate, today: LocalDate, locale: Locale): String {
    val days = ChronoUnit.DAYS.between(today, date)
    return when (days) {
        0L -> "Today"
        1L -> "Tomorrow"
        -1L -> "Yesterday"
        else -> {
            val pattern = if (date.year == today.year) "EEE d MMM" else "EEE d MMM yyyy"
            DateTimeFormatter.ofPattern(pattern, locale).format(date)
        }
    }
}

@Composable
private fun SmartOriginBadges(item: SmartScheduledClass) {
    when (item.origin) {
        SmartScheduleOrigin.RESCHEDULED -> TagBadge(stringResource(R.string.smart_rescheduled_badge))
        SmartScheduleOrigin.EXTRA -> TagBadge(stringResource(R.string.smart_extra_badge))
        SmartScheduleOrigin.KEPT_ON_HOLIDAY -> TagBadge(stringResource(R.string.smart_kept_holiday_badge))
        SmartScheduleOrigin.WEEKLY_MANUAL, SmartScheduleOrigin.DATED_PORTAL -> Unit
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartTimelineEntryRow(
    item: SmartScheduledClass,
    today: LocalDate,
    onEditOriginalOrExtra: () -> Unit,
    onAdjustDate: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val entry = item.entry
    val course = item.course
    val isPast = item.status == TimelineStatus.PAST
    val timeRange = remember(entry.startMinute, entry.endMinute) {
        "${formatTimeMinute(entry.startMinute)} – ${formatTimeMinute(entry.endMinute)}"
    }
    val room = entry.room?.takeIf { it.isNotBlank() }
    val batch = entry.batch?.takeIf { it.isNotBlank() }
    val metaLine = remember(batch, room) { listOfNotNull(batch, room).joinToString(" · ") }
    val originNote = remember(item.origin, item.sourceDate, item.targetDate, item.originalEntry, today, locale) {
        val orig = item.originalEntry
        if (item.origin == SmartScheduleOrigin.RESCHEDULED && orig != null) {
            val fromDay = formatSmartDateLabel(item.sourceDate, today, locale)
            "Moved from $fromDay (${formatTimeMinute(orig.startMinute)}–${formatTimeMinute(orig.endMinute)})"
        } else {
            null
        }
    }
    val stackAdjust = LocalDensity.current.fontScale >= 1.3f

    @Composable
    fun DetailsBlock(modifier: Modifier = Modifier) {
        Column(
            modifier = modifier
                .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                .clickable(role = Role.Button, onClick = onEditOriginalOrExtra)
                .testTag("timeline_item_${course.code}_${entry.startMinute}")
                .padding(start = 16.dp, end = if (stackAdjust) 16.dp else 8.dp, top = 12.dp, bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                Text(timeRange, style = MsritianTheme.typography.captionMedium.tabularFigures(), color = colors.muted)
                if (item.status == TimelineStatus.IN_PROGRESS) {
                    Text("In progress", style = MsritianTheme.typography.captionMedium, color = colors.accent)
                }
            }
            Text(
                text = course.name,
                style = MsritianTheme.typography.headline,
                color = if (isPast) colors.muted else colors.text,
            )
            if (metaLine.isNotEmpty()) {
                Text(
                    text = metaLine,
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
            }
            if (originNote != null) {
                Text(
                    text = originNote,
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
            }
        }
    }

    @Composable
    fun AdjustButton(modifier: Modifier = Modifier) {
        val label = stringResource(R.string.smart_adjust_action)
        val desc = "Adjust ${course.code} at ${formatTimeMinute(entry.startMinute)}"
        TertiaryButton(
            onClick = onAdjustDate,
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = modifier
                .testTag("smart_adjust_${course.code}_${entry.startMinute}")
                .semantics { contentDescription = desc },
        ) {
            Text(
                text = label,
                style = MsritianTheme.typography.action,
                color = smartActionTextColor(),
                maxLines = 1,
            )
        }
    }

    if (stackAdjust) {
        Column(modifier = Modifier.fillMaxWidth()) {
            DetailsBlock(Modifier.fillMaxWidth())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 6.dp)
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                AdjustButton()
            }
        }
    } else {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DetailsBlock(Modifier.weight(1f))
            AdjustButton(Modifier.padding(end = 6.dp))
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SmartDayOverridesSection(
    daySchedule: SmartDaySchedule,
    today: LocalDate,
    onRestoreOverride: (SmartTimetableOverride) -> Unit,
    onAdjustPausedClass: (SmartScheduledClass) -> Unit,
) {
    val cancelled = daySchedule.cancelledClasses
    val movedOut = daySchedule.movedOutClasses
    val paused = daySchedule.pausedForHoliday
    if (cancelled.isEmpty() && movedOut.isEmpty() && paused.isEmpty()) return

    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 6.dp),
    ) {
        HairlineDivider(Modifier.padding(horizontal = 16.dp))
        Text(
            text = stringResource(R.string.smart_changes_section_title),
            style = MsritianTheme.typography.captionMedium,
            color = colors.muted,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )

        val rows = buildList {
            cancelled.forEach { add(Triple(it, stringResource(R.string.smart_cancelled_badge), true)) }
            movedOut.forEach { add(Triple(it, stringResource(R.string.smart_moved_badge), true)) }
            paused.forEach { add(Triple(it, stringResource(R.string.smart_paused_holiday_badge), false)) }
        }

        rows.forEachIndexed { index, (item, badge, canRestore) ->
            if (index > 0) HairlineDivider(Modifier.padding(horizontal = 16.dp))
            val entry = item.entry
            val timeRange = "${formatTimeMinute(entry.startMinute)} – ${formatTimeMinute(entry.endMinute)}"
            val movedDetail = if (item.override?.kind == SmartOverrideKind.RESCHEDULED) {
                val targetDay = formatSmartDateLabel(item.targetDate, today, locale)
                val targetTime = "${formatTimeMinute(item.override.startMinute ?: entry.startMinute)}–${formatTimeMinute(item.override.endMinute ?: entry.endMinute)}"
                val room = item.override.room?.takeIf { it.isNotBlank() }
                listOfNotNull("Moved to $targetDay · $targetTime", room).joinToString(" · ")
            } else {
                listOfNotNull(entry.batch?.takeIf { it.isNotBlank() }, entry.room?.takeIf { it.isNotBlank() })
                    .joinToString(" · ")
                    .takeIf { it.isNotEmpty() }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                    .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp),
                ) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = timeRange,
                            style = MsritianTheme.typography.captionMedium.tabularFigures(),
                            color = colors.muted,
                        )
                        TagBadge(badge)
                    }
                    Text(
                        text = item.course.name,
                        style = MsritianTheme.typography.subheadline,
                        color = colors.muted,
                    )
                    if (movedDetail != null) {
                        Text(
                            text = movedDetail,
                            style = MsritianTheme.typography.caption.tabularFigures(),
                            color = colors.muted,
                        )
                    }
                }
                if (canRestore && item.override != null) {
                    val desc = "Restore ${item.course.code} at ${formatTimeMinute(entry.startMinute)}"
                    TertiaryButton(
                        onClick = { onRestoreOverride(item.override) },
                        hapticEnabled = true,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .testTag("smart_restore_${item.course.code}_${entry.startMinute}")
                            .semantics { contentDescription = desc },
                    ) {
                        Text(
                            text = stringResource(R.string.smart_restore_action),
                            style = MsritianTheme.typography.action,
                            color = smartActionTextColor(),
                            maxLines = 1,
                        )
                    }
                } else {
                    val desc = "Adjust ${item.course.code} at ${formatTimeMinute(entry.startMinute)}"
                    TertiaryButton(
                        onClick = { onAdjustPausedClass(item) },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .testTag("smart_adjust_paused_${item.course.code}_${entry.startMinute}")
                            .semantics { contentDescription = desc },
                    ) {
                        Text(
                            text = stringResource(R.string.smart_adjust_action),
                            style = MsritianTheme.typography.action,
                            color = smartActionTextColor(),
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PlannerSmartWeekClassCard(
    item: SmartScheduledClass,
    today: LocalDate,
    onEditOriginalOrExtra: () -> Unit,
    onAdjustDate: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val entry = item.entry
    val timeRange = "${formatTimeMinute(entry.startMinute)} – ${formatTimeMinute(entry.endMinute)}"
    val subLine = listOfNotNull(
        timeRange,
        entry.batch?.takeIf { it.isNotBlank() },
        entry.room?.takeIf { it.isNotBlank() },
    ).joinToString(" · ")
    val originNote = if (item.origin == SmartScheduleOrigin.RESCHEDULED && item.originalEntry != null) {
        val fromDay = formatSmartDateLabel(item.sourceDate, today, locale)
        "Moved from $fromDay (${formatTimeMinute(item.originalEntry.startMinute)}–${formatTimeMinute(item.originalEntry.endMinute)})"
    } else {
        null
    }
    val stackAdjust = LocalDensity.current.fontScale >= 1.3f

    GroupedCard(
        contentPadding = PaddingValues(0.dp),
        verticalArrangement = Arrangement.Top,
        modifier = Modifier.testTag("planner_week_entry_${entry.id}"),
    ) {
        @Composable
        fun CardContent(modifier: Modifier = Modifier) {
            Column(
                modifier = modifier
                    .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                    .clickable(role = Role.Button, onClick = onEditOriginalOrExtra)
                    .padding(start = 16.dp, end = if (stackAdjust) 16.dp else 8.dp, top = 12.dp, bottom = 12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                    itemVerticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = item.course.name,
                        style = MsritianTheme.typography.headline,
                        color = colors.text,
                    )
                    SmartOriginBadges(item)
                }
                Text(
                    text = subLine,
                    color = colors.muted,
                    style = MsritianTheme.typography.captionMedium.tabularFigures(),
                )
                if (originNote != null) {
                    Text(
                        text = originNote,
                        color = colors.muted,
                        style = MsritianTheme.typography.caption,
                    )
                }
            }
        }

        @Composable
        fun AdjustAction(modifier: Modifier = Modifier) {
            val desc = "Adjust ${item.course.code} at ${formatTimeMinute(entry.startMinute)}"
            TertiaryButton(
                onClick = onAdjustDate,
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                modifier = modifier
                    .testTag("planner_smart_adjust_${item.course.code}_${entry.startMinute}")
                    .semantics { contentDescription = desc },
            ) {
                Text(
                    text = stringResource(R.string.smart_adjust_action),
                    style = MsritianTheme.typography.action,
                    color = smartActionTextColor(),
                    maxLines = 1,
                )
            }
        }

        if (stackAdjust) {
            CardContent(Modifier.fillMaxWidth())
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp)
                    .padding(bottom = 6.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                AdjustAction()
            }
        } else {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CardContent(Modifier.weight(1f))
                AdjustAction(Modifier.padding(end = 6.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun SmartTimetableOverrideSheet(
    request: SmartOverrideSheetRequest,
    profileId: String,
    courses: List<Course>,
    smartIndex: SmartTimetableIndex,
    today: LocalDate,
    busy: Boolean,
    onDismiss: () -> Unit,
    onOpenOriginalEntry: (TimetableEntry) -> Unit,
) {
    val context = LocalContext.current
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val scope = rememberCoroutineScope()

    val adjustRequest = request as? SmartOverrideSheetRequest.AdjustClass
    val scheduled = adjustRequest?.scheduled
    val isAddingExtra = request is SmartOverrideSheetRequest.AddExtra
    val isEditingExtra = scheduled?.origin == SmartScheduleOrigin.EXTRA
    val existingOverride = scheduled?.override
    val originalEntry = scheduled?.originalEntry
    val sortedCourses = remember(courses) { courses.sortedBy { it.code } }

    val requestKey = remember(request) {
        when (request) {
            is SmartOverrideSheetRequest.AddExtra -> "extra:${request.date}"
            is SmartOverrideSheetRequest.AdjustClass ->
                "adj:${request.scheduled.entry.id}:${request.scheduled.sourceDate}:${request.scheduled.targetDate}:${request.scheduled.override?.id ?: "none"}:${request.isPausedForHoliday}"
        }
    }

    var selectedCourseId by rememberSaveable(requestKey) {
        mutableStateOf(
            scheduled?.course?.id ?: sortedCourses.firstOrNull()?.id.orEmpty(),
        )
    }
    var coursePickerExpanded by rememberSaveable(requestKey) {
        mutableStateOf(isAddingExtra && sortedCourses.size <= 6)
    }
    var targetDateIso by rememberSaveable(requestKey) {
        mutableStateOf(
            when (request) {
                is SmartOverrideSheetRequest.AddExtra -> request.date.toString()
                is SmartOverrideSheetRequest.AdjustClass -> request.scheduled.targetDate.toString()
            },
        )
    }
    var startInput by rememberSaveable(requestKey) {
        mutableStateOf(formatTimeMinute(scheduled?.entry?.startMinute ?: 540))
    }
    var endInput by rememberSaveable(requestKey) {
        mutableStateOf(formatTimeMinute(scheduled?.entry?.endMinute ?: 595))
    }
    var roomInput by rememberSaveable(requestKey) {
        mutableStateOf(scheduled?.entry?.room.orEmpty())
    }
    var savingLocal by remember { mutableStateOf(false) }
    var formError by rememberSaveable(requestKey) { mutableStateOf<String?>(null) }
    var activeTimePickerTarget by remember { mutableStateOf<String?>(null) }

    val selectedCourse = sortedCourses.firstOrNull { it.id == selectedCourseId } ?: scheduled?.course
    val targetDate = remember(targetDateIso, today) { parseSlotDateOrNull(targetDateIso) ?: today }
    val sourceDate = scheduled?.sourceDate ?: targetDate
    val parsedStart = parseTimeInput(startInput, allow2400 = false)
    val parsedEnd = parseTimeInput(endInput, allow2400 = true)
    val holidaysOnTarget = remember(targetDate, smartIndex) { smartIndex.holidaysByDate[targetDate].orEmpty() }
    val disabled = busy || savingLocal

    activeTimePickerTarget?.let { target ->
        val isStart = target == "start"
        val initialMinutes = if (isStart) {
            parsedStart ?: 540
        } else {
            (parsedEnd?.takeIf { it < 1440 } ?: ((parsedStart ?: 540) + 55).coerceAtMost(1435))
        }
        val pickerState = rememberTimePickerState(
            initialHour = (initialMinutes / 60).coerceIn(0, 23),
            initialMinute = (initialMinutes % 60).coerceIn(0, 59),
            is24Hour = true,
        )
        AlertDialog(
            onDismissRequest = { activeTimePickerTarget = null },
            containerColor = colors.surface,
            titleContentColor = colors.text,
            title = {
                Text(
                    if (isStart) stringResource(R.string.timetable_start_label)
                    else stringResource(R.string.timetable_end_label),
                )
            },
            text = {
                TimePicker(
                    state = pickerState,
                    colors = TimePickerDefaults.colors(
                        clockDialColor = colors.highlight,
                        clockDialSelectedContentColor = colors.onAccent,
                        clockDialUnselectedContentColor = colors.text,
                        selectorColor = colors.accent,
                        containerColor = colors.surface,
                        timeSelectorSelectedContainerColor = colors.accentContainer,
                        timeSelectorUnselectedContainerColor = colors.controls,
                        timeSelectorSelectedContentColor = colors.onAccentContainer,
                        timeSelectorUnselectedContentColor = colors.text,
                    ),
                )
            },
            confirmButton = {
                TertiaryButton(
                    onClick = {
                        val minutes = pickerState.hour * 60 + pickerState.minute
                        if (isStart) startInput = formatTimeMinute(minutes)
                        else endInput = formatTimeMinute(minutes)
                        formError = null
                        activeTimePickerTarget = null
                    },
                ) {
                    Text(stringResource(R.string.onboarding_dob_picker_confirm), color = colors.accent)
                }
            },
            dismissButton = {
                TertiaryButton(onClick = { activeTimePickerTarget = null }) {
                    Text(stringResource(R.string.onboarding_cancel), color = colors.muted)
                }
            },
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!disabled) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .imePadding()
                .padding(bottom = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Title(
                if (isAddingExtra) stringResource(R.string.smart_override_extra_sheet_title)
                else stringResource(R.string.smart_override_sheet_title),
            )

            if (scheduled != null) {
                GroupedCard(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = "${scheduled.course.code} · ${scheduled.course.name}",
                        style = MsritianTheme.typography.headline,
                        color = colors.text,
                    )
                    val orig = originalEntry ?: scheduled.entry
                    val origDay = formatSmartDateLabel(sourceDate, today, locale)
                    Text(
                        text = "$origDay · ${formatTimeMinute(orig.startMinute)} – ${formatTimeMinute(orig.endMinute)}",
                        style = MsritianTheme.typography.captionMedium.tabularFigures(),
                        color = colors.muted,
                    )
                    Text(
                        text = stringResource(R.string.smart_override_scope_note),
                        style = MsritianTheme.typography.caption,
                        color = colors.muted,
                    )
                }
            } else {
                Text(
                    text = stringResource(R.string.smart_override_scope_note),
                    style = MsritianTheme.typography.caption,
                    color = colors.muted,
                )
            }

            if (adjustRequest != null && originalEntry != null) {
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (adjustRequest.isPausedForHoliday) {
                        SecondaryButton(
                            onClick = {
                                val ovrId = entryOverrideId(profileId, originalEntry.id, sourceDate.toString())
                                val built = validateAndBuildSmartOverride(
                                    profileId = profileId,
                                    kind = SmartOverrideKind.INCLUDE_ON_HOLIDAY,
                                    overrideId = ovrId,
                                    sourceEntry = originalEntry,
                                    course = scheduled.course,
                                    sourceDate = sourceDate,
                                    targetDate = sourceDate,
                                    startMinute = null,
                                    endMinute = null,
                                    rawRoom = originalEntry.room,
                                    index = smartIndex,
                                    nowMillis = PortalSyncEnvironment.clock().millis(),
                                    locale = locale,
                                )
                                built.onSuccess { override ->
                                    savingLocal = true
                                    scope.launch {
                                        SmartTimetableStore.saveOverride(context, override)
                                        savingLocal = false
                                        onDismiss()
                                    }
                                }.onFailure { err ->
                                    formError = err.message ?: "Could not save holiday override."
                                }
                            },
                            enabled = !disabled,
                            modifier = Modifier.testTag("smart_override_keep_holiday"),
                        ) {
                            Text(stringResource(R.string.smart_override_keep_holiday))
                        }
                    } else {
                        SecondaryButton(
                            onClick = {
                                val ovrId = entryOverrideId(profileId, originalEntry.id, sourceDate.toString())
                                val built = validateAndBuildSmartOverride(
                                    profileId = profileId,
                                    kind = SmartOverrideKind.CANCELLED,
                                    overrideId = ovrId,
                                    sourceEntry = originalEntry,
                                    course = scheduled.course,
                                    sourceDate = sourceDate,
                                    targetDate = sourceDate,
                                    startMinute = null,
                                    endMinute = null,
                                    rawRoom = originalEntry.room,
                                    index = smartIndex,
                                    nowMillis = PortalSyncEnvironment.clock().millis(),
                                    locale = locale,
                                )
                                built.onSuccess { override ->
                                    savingLocal = true
                                    scope.launch {
                                        SmartTimetableStore.saveOverride(context, override)
                                        savingLocal = false
                                        onDismiss()
                                    }
                                }.onFailure { err ->
                                    formError = err.message ?: "Could not cancel class for this date."
                                }
                            },
                            enabled = !disabled,
                            colors = MsritianButtonDefaults.secondaryDestructiveColors(),
                            border = MsritianButtonDefaults.destructiveBorder(!disabled),
                            modifier = Modifier.testTag("smart_override_cancel_class"),
                        ) {
                            Text(stringResource(R.string.smart_override_cancel_class))
                        }
                    }

                    if (existingOverride != null) {
                        SecondaryButton(
                            onClick = {
                                savingLocal = true
                                scope.launch {
                                    SmartTimetableStore.removeOverride(context, profileId, existingOverride.id)
                                    savingLocal = false
                                    onDismiss()
                                }
                            },
                            enabled = !disabled,
                            modifier = Modifier.testTag("smart_override_restore"),
                        ) {
                            Text(stringResource(R.string.smart_override_restore_original))
                        }
                    }
                }
            } else if (isEditingExtra && existingOverride != null) {
                SecondaryButton(
                    onClick = {
                        savingLocal = true
                        scope.launch {
                            SmartTimetableStore.removeOverride(context, profileId, existingOverride.id)
                            savingLocal = false
                            onDismiss()
                        }
                    },
                    enabled = !disabled,
                    colors = MsritianButtonDefaults.secondaryDestructiveColors(),
                    border = MsritianButtonDefaults.destructiveBorder(!disabled),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_override_restore"),
                ) {
                    Text(stringResource(R.string.smart_override_remove_extra))
                }
            }

            if (isAddingExtra || isEditingExtra) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = stringResource(R.string.timetable_course_label),
                            style = MsritianTheme.typography.captionMedium,
                            color = colors.muted,
                        )
                        if (sortedCourses.size > 6) {
                            TertiaryButton(
                                onClick = { coursePickerExpanded = !coursePickerExpanded },
                                enabled = !disabled,
                            ) {
                                Text(if (coursePickerExpanded) "Done" else "Change")
                            }
                        }
                    }
                    if (!coursePickerExpanded && selectedCourse != null) {
                        GroupedCard(
                            onClick = { if (!disabled) coursePickerExpanded = true },
                            border = BorderStroke(1.dp, colors.accent),
                        ) {
                            Text(
                                text = "${selectedCourse.code} · ${selectedCourse.name}",
                                style = MsritianTheme.typography.headline,
                                color = colors.text,
                            )
                        }
                    } else {
                        GroupedListCard {
                            sortedCourses.forEachIndexed { index, course ->
                                if (index > 0) HairlineDivider(startIndent = 16.dp)
                                val chosen = course.id == selectedCourseId
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = MsritianButtonDefaults.MinTouchHeight)
                                        .clickable(enabled = !disabled, role = Role.RadioButton) {
                                            selectedCourseId = course.id
                                            if (sortedCourses.size > 6) coursePickerExpanded = false
                                            formError = null
                                        }
                                        .testTag("smart_extra_course_${course.code}")
                                        .padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "${course.code} · ${course.name}",
                                        style = MsritianTheme.typography.headline,
                                        color = if (chosen) colors.accent else colors.text,
                                        modifier = Modifier.weight(1f),
                                    )
                                    if (chosen) {
                                        Text(
                                            text = "Selected",
                                            style = MsritianTheme.typography.captionMedium,
                                            color = colors.accent,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.smart_override_date_label),
                    style = MsritianTheme.typography.captionMedium,
                    color = colors.muted,
                )
                SecondaryButton(
                    onClick = {
                        DatePickerDialog(
                            context,
                            { _, y, m, d ->
                                targetDateIso = LocalDate.of(y, m + 1, d).toString()
                                formError = null
                            },
                            targetDate.year,
                            targetDate.monthValue - 1,
                            targetDate.dayOfMonth,
                        ).show()
                    },
                    enabled = !disabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_override_date_button"),
                ) {
                    val dateText = DateTimeFormatter.ofPattern("EEE, d MMM yyyy", locale).format(targetDate)
                    Text(dateText)
                }
            }

            if (holidaysOnTarget.isNotEmpty()) {
                NoticeBanner(tone = NoticeTone.WARNING) {
                    Text(
                        stringResource(
                            R.string.smart_override_holiday_warning,
                            holidaysOnTarget.joinToString(", ") { it.title },
                        ),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AppTextField(
                    value = startInput,
                    onValueChange = {
                        startInput = it
                        formError = null
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("smart_override_start_field"),
                    enabled = !disabled,
                    label = { Text(stringResource(R.string.timetable_start_label)) },
                    placeholder = { Text("09:00") },
                    trailingIcon = {
                        IconButton(
                            onClick = { activeTimePickerTarget = "start" },
                            enabled = !disabled,
                            modifier = Modifier.semantics { contentDescription = "Pick start time" },
                        ) {
                            SmartClockGlyph(tint = colors.accent)
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                )

                AppTextField(
                    value = endInput,
                    onValueChange = {
                        endInput = it
                        formError = null
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("smart_override_end_field"),
                    enabled = !disabled,
                    label = { Text(stringResource(R.string.timetable_end_label)) },
                    placeholder = { Text("09:55") },
                    trailingIcon = {
                        IconButton(
                            onClick = { activeTimePickerTarget = "end" },
                            enabled = !disabled,
                            modifier = Modifier.semantics { contentDescription = "Pick end time" },
                        ) {
                            SmartClockGlyph(tint = colors.accent)
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Ascii,
                        imeAction = ImeAction.Next,
                    ),
                )
            }

            if (parsedStart != null) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    listOf(55 to "+55 min", 110 to "+1h 50m").forEach { (duration, label) ->
                        val targetEnd = (parsedStart + duration).coerceAtMost(1440)
                        val activePreset = parsedEnd == targetEnd && targetEnd > parsedStart
                        FilterChip(
                            selected = activePreset,
                            enabled = !disabled && parsedStart < 1440,
                            onClick = {
                                endInput = formatTimeMinute(targetEnd)
                                formError = null
                            },
                            modifier = Modifier.heightIn(min = MsritianButtonDefaults.MinTouchHeight),
                            shape = MsritianTheme.shapes.small,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.controls,
                                labelColor = colors.text,
                                selectedContainerColor = colors.accentContainer,
                                selectedLabelColor = colors.onAccentContainer,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = !disabled,
                                selected = activePreset,
                                borderColor = colors.border,
                                selectedBorderColor = colors.accent,
                            ),
                            label = { Text(label, style = MsritianTheme.typography.captionMedium) },
                        )
                    }
                }
            }

            AppTextField(
                value = roomInput,
                onValueChange = {
                    roomInput = it
                    formError = null
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("smart_override_room_field"),
                enabled = !disabled,
                label = { Text(stringResource(R.string.timetable_room_label)) },
                placeholder = { Text(stringResource(R.string.timetable_room_placeholder)) },
                supportingText = {
                    Text("Optional · up to $MAX_TIMETABLE_ROOM_LENGTH characters")
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
            )

            if (!formError.isNullOrBlank()) {
                NoticeBanner(
                    tone = NoticeTone.ERROR,
                    modifier = Modifier.testTag("smart_override_error_banner"),
                ) {
                    Text(formError.orEmpty())
                }
            }

            if (originalEntry != null && originalEntry.source != EntrySource.PORTAL) {
                TertiaryButton(
                    onClick = {
                        onDismiss()
                        onOpenOriginalEntry(originalEntry)
                    },
                    enabled = !disabled,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_override_open_original"),
                ) {
                    Text(stringResource(R.string.smart_override_edit_weekly))
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                PrimaryButton(
                    onClick = {
                        val kind = if (isAddingExtra || isEditingExtra) {
                            SmartOverrideKind.EXTRA
                        } else {
                            SmartOverrideKind.RESCHEDULED
                        }
                        val ovrId = when {
                            isEditingExtra && existingOverride != null -> existingOverride.id
                            isAddingExtra -> "extra-${UUID.randomUUID()}"
                            else -> entryOverrideId(profileId, requireNotNull(originalEntry).id, sourceDate.toString())
                        }
                        val built = validateAndBuildSmartOverride(
                            profileId = profileId,
                            kind = kind,
                            overrideId = ovrId,
                            sourceEntry = if (kind == SmartOverrideKind.EXTRA) null else originalEntry,
                            course = selectedCourse,
                            sourceDate = sourceDate,
                            targetDate = targetDate,
                            startMinute = parsedStart,
                            endMinute = parsedEnd,
                            rawRoom = roomInput,
                            index = smartIndex,
                            nowMillis = PortalSyncEnvironment.clock().millis(),
                            locale = locale,
                        )
                        built.onSuccess { override ->
                            savingLocal = true
                            scope.launch {
                                SmartTimetableStore.saveOverride(context, override)
                                savingLocal = false
                                onDismiss()
                            }
                        }.onFailure { err ->
                            formError = err.message ?: "Check the class details and try again."
                        }
                    },
                    enabled = !disabled && selectedCourse != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("smart_override_save_button"),
                ) {
                    Text(stringResource(R.string.smart_override_save_reschedule))
                }

                TertiaryButton(
                    onClick = onDismiss,
                    enabled = !disabled,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            }
        }
    }
}

@Composable
private fun SmartClockGlyph(tint: Color, modifier: Modifier = Modifier) {
    androidx.compose.foundation.Canvas(modifier.size(20.dp)) {
        val stroke = 1.75.dp.toPx()
        val radius = size.minDimension * 0.40f
        val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = tint,
            radius = radius,
            center = center,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = stroke),
        )
        drawLine(
            color = tint,
            start = center,
            end = androidx.compose.ui.geometry.Offset(center.x, center.y - radius * 0.55f),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = center,
            end = androidx.compose.ui.geometry.Offset(center.x + radius * 0.45f, center.y + radius * 0.15f),
            strokeWidth = stroke,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
        )
    }
}
