package dev.msritian.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.data.Course
import dev.msritian.data.EntrySource
import dev.msritian.data.MAX_TIMETABLE_ROOM_LENGTH
import dev.msritian.data.TimetableEntry
import dev.msritian.data.dayOfWeekFullName
import dev.msritian.data.dayOfWeekShortName
import dev.msritian.data.findTimetableOverlap
import dev.msritian.data.formatTimeMinute
import dev.msritian.data.normalizeTimetableRoom
import dev.msritian.data.parseTimeInput
import dev.msritian.data.validateTimetableFields
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.UUID

internal sealed interface TimetableEditorRequest {
    data class Add(val initialDayOfWeek: Int) : TimetableEditorRequest
    data class Edit(val entry: TimetableEntry) : TimetableEditorRequest
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TimetableEditorSheet(
    request: TimetableEditorRequest,
    profileId: String,
    courses: List<Course>,
    existingEntries: List<TimetableEntry>,
    busy: Boolean,
    storeError: String?,
    onClearError: () -> Unit,
    onDismiss: () -> Unit,
    onSave: (TimetableEntry) -> Unit,
    onDelete: (entryId: String) -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val editingEntry = (request as? TimetableEditorRequest.Edit)?.entry
    val isEditing = editingEntry != null
    val requestKey = remember(request) {
        when (request) {
            is TimetableEditorRequest.Add -> "add:${request.initialDayOfWeek}"
            is TimetableEditorRequest.Edit -> "edit:${request.entry.id}:${request.entry.savedAt}"
        }
    }

    val sortedCourses = remember(courses) { courses.sortedBy { it.code } }
    var selectedCourseId by rememberSaveable(requestKey) {
        mutableStateOf(editingEntry?.courseId ?: sortedCourses.firstOrNull()?.id.orEmpty())
    }
    var coursePickerExpanded by rememberSaveable(requestKey) {
        mutableStateOf(sortedCourses.size <= 6 || editingEntry == null)
    }
    var selectedDay by rememberSaveable(requestKey) {
        mutableIntStateOf(
            editingEntry?.dayOfWeek ?: (request as? TimetableEditorRequest.Add)?.initialDayOfWeek ?: 1,
        )
    }
    var startInput by rememberSaveable(requestKey) {
        mutableStateOf(formatTimeMinute(editingEntry?.startMinute ?: 540))
    }
    var endInput by rememberSaveable(requestKey) {
        mutableStateOf(formatTimeMinute(editingEntry?.endMinute ?: 595))
    }
    var roomInput by rememberSaveable(requestKey) {
        mutableStateOf(editingEntry?.room.orEmpty())
    }
    var attemptedSubmit by rememberSaveable(requestKey) { mutableStateOf(false) }
    var activeTimePickerTarget by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    val selectedCourse = sortedCourses.firstOrNull { it.id == selectedCourseId }
    val parsedStart = parseTimeInput(startInput, allow2400 = false)
    val parsedEnd = parseTimeInput(endInput, allow2400 = true)
    val normalizedRoom = normalizeTimetableRoom(roomInput)

    val validationError = remember(
        selectedCourse,
        selectedDay,
        parsedStart,
        parsedEnd,
        normalizedRoom,
        existingEntries,
        editingEntry,
        profileId,
        courses,
    ) {
        computeTimetableValidationError(
            profileId = profileId,
            selectedCourse = selectedCourse,
            dayOfWeek = selectedDay,
            startMinute = parsedStart,
            endMinute = parsedEnd,
            normalizedRoom = normalizedRoom,
            entryId = editingEntry?.id,
            existingEntries = existingEntries,
            coursesById = courses.associateBy { it.id },
        )
    }

    if (confirmDelete && editingEntry != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) confirmDelete = false },
            containerColor = colors.surface,
            titleContentColor = colors.text,
            textContentColor = colors.muted,
            title = { Text(stringResource(R.string.timetable_delete_dialog_title)) },
            text = { Text(stringResource(R.string.timetable_delete_dialog_body)) },
            confirmButton = {
                TertiaryButton(
                    enabled = !busy,
                    modifier = Modifier.testTag("timetable_confirm_delete_button"),
                    onClick = {
                        confirmDelete = false
                        onDelete(editingEntry.id)
                    },
                ) {
                    Text(stringResource(R.string.timetable_delete_confirm), color = colors.error)
                }
            },
            dismissButton = {
                TertiaryButton(enabled = !busy, onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.onboarding_cancel))
                }
            },
        )
    }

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
                        if (isStart) {
                            startInput = formatTimeMinute(minutes)
                        } else {
                            endInput = formatTimeMinute(minutes)
                        }
                        onClearError()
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
        onDismissRequest = { if (!busy) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = colors.background,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .navigationBarsPadding()
                .imePadding()
                .padding(bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Title(
                if (isEditing) stringResource(R.string.timetable_edit_title)
                else stringResource(R.string.timetable_add_title),
            )

            // 1. Course selector (only already synced courses)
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
                            enabled = !busy,
                        ) {
                            Text(if (coursePickerExpanded) "Done" else "Change")
                        }
                    }
                }

                if (sortedCourses.isEmpty()) {
                    NoticeBanner(tone = NoticeTone.WARNING) {
                        Text("Sync a semester before adding classes.")
                    }
                } else if (!coursePickerExpanded && selectedCourse != null) {
                    GroupedCard(
                        onClick = { if (!busy) coursePickerExpanded = true },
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
                                    .clickable(enabled = !busy, role = Role.RadioButton) {
                                        selectedCourseId = course.id
                                        if (sortedCourses.size > 6) coursePickerExpanded = false
                                        onClearError()
                                    }
                                    .testTag("timetable_course_option_${course.code}")
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = "${course.code} · ${course.name}",
                                        style = MsritianTheme.typography.headline,
                                        color = if (chosen) colors.accent else colors.text,
                                    )
                                }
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

            // 2. Weekday selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.timetable_weekday_label),
                    style = MsritianTheme.typography.captionMedium,
                    color = colors.muted,
                )
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    (1..7).forEach { day ->
                        val isSelected = selectedDay == day
                        val fullName = dayOfWeekFullName(day, locale)
                        FilterChip(
                            selected = isSelected,
                            enabled = !busy,
                            onClick = {
                                selectedDay = day
                                onClearError()
                            },
                            modifier = Modifier
                                .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                .testTag("timetable_day_$day")
                                .semantics { contentDescription = fullName },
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
                            label = {
                                Text(
                                    text = dayOfWeekShortName(day, locale),
                                    style = MsritianTheme.typography.captionMedium,
                                )
                            },
                        )
                    }
                }
            }

            // 3. Start & End Times + quick MSRIT slot durations
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.Top,
            ) {
                AppTextField(
                    value = startInput,
                    onValueChange = {
                        startInput = it
                        onClearError()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("timetable_start_field"),
                    enabled = !busy,
                    label = { Text(stringResource(R.string.timetable_start_label)) },
                    placeholder = { Text("09:00") },
                    isError = parsedStart == null && (attemptedSubmit || startInput.isNotBlank()),
                    trailingIcon = {
                        IconButton(
                            onClick = { activeTimePickerTarget = "start" },
                            enabled = !busy,
                            modifier = Modifier
                                .testTag("timetable_start_picker_button")
                                .semantics { contentDescription = "Pick start time" },
                        ) {
                            ClockGlyph(tint = colors.accent)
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
                        onClearError()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .testTag("timetable_end_field"),
                    enabled = !busy,
                    label = { Text(stringResource(R.string.timetable_end_label)) },
                    placeholder = { Text("09:55") },
                    isError = (parsedEnd == null || (parsedStart != null && parsedEnd <= parsedStart)) &&
                        (attemptedSubmit || endInput.isNotBlank()),
                    trailingIcon = {
                        IconButton(
                            onClick = { activeTimePickerTarget = "end" },
                            enabled = !busy,
                            modifier = Modifier
                                .testTag("timetable_end_picker_button")
                                .semantics { contentDescription = "Pick end time" },
                        ) {
                            ClockGlyph(tint = colors.accent)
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
                            enabled = !busy && parsedStart < 1440,
                            onClick = {
                                endInput = formatTimeMinute(targetEnd)
                                onClearError()
                            },
                            modifier = Modifier
                                .heightIn(min = MsritianButtonDefaults.MinTouchHeight)
                                .testTag("timetable_duration_$duration"),
                            shape = MsritianTheme.shapes.small,
                            colors = FilterChipDefaults.filterChipColors(
                                containerColor = colors.controls,
                                labelColor = colors.text,
                                selectedContainerColor = colors.accentContainer,
                                selectedLabelColor = colors.onAccentContainer,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = !busy,
                                selected = activePreset,
                                borderColor = colors.border,
                                selectedBorderColor = colors.accent,
                            ),
                            label = {
                                Text(label, style = MsritianTheme.typography.captionMedium)
                            },
                        )
                    }
                }
            }

            // 4. Optional room
            AppTextField(
                value = roomInput,
                onValueChange = {
                    roomInput = it
                    onClearError()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("timetable_room_field"),
                enabled = !busy,
                label = { Text(stringResource(R.string.timetable_room_label)) },
                placeholder = { Text(stringResource(R.string.timetable_room_placeholder)) },
                isError = (normalizedRoom?.length ?: 0) > MAX_TIMETABLE_ROOM_LENGTH,
                supportingText = {
                    Text("Optional · up to $MAX_TIMETABLE_ROOM_LENGTH characters")
                },
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Characters,
                    keyboardType = KeyboardType.Text,
                    imeAction = ImeAction.Done,
                ),
            )

            // 5. Validation / overlap / store error notice
            val displayError = when {
                !storeError.isNullOrBlank() -> storeError
                validationError != null && (attemptedSubmit || parsedStart != null || parsedEnd != null) -> validationError
                else -> null
            }
            if (!displayError.isNullOrBlank()) {
                NoticeBanner(
                    tone = NoticeTone.ERROR,
                    modifier = Modifier.testTag("timetable_error_banner"),
                ) {
                    Text(displayError)
                }
            }

            // 6. Save, Delete, Cancel
            PrimaryButton(
                onClick = {
                    attemptedSubmit = true
                    if (validationError == null && selectedCourse != null && parsedStart != null && parsedEnd != null) {
                        onSave(
                            TimetableEntry(
                                id = editingEntry?.id ?: UUID.randomUUID().toString(),
                                profileId = profileId,
                                courseId = selectedCourse.id,
                                dayOfWeek = selectedDay,
                                startMinute = parsedStart,
                                endMinute = parsedEnd,
                                room = normalizedRoom,
                            ),
                        )
                    }
                },
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("timetable_save_button"),
            ) {
                Text(stringResource(R.string.timetable_save_action))
            }

            if (isEditing) {
                SecondaryButton(
                    hapticEnabled = false,
                    onClick = { confirmDelete = true },
                    enabled = !busy,
                    colors = MsritianButtonDefaults.secondaryDestructiveColors(),
                    border = MsritianButtonDefaults.destructiveBorder(!busy),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("timetable_delete_button"),
                ) {
                    Text(stringResource(R.string.timetable_delete_action))
                }
            }

            TertiaryButton(
                onClick = onDismiss,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("timetable_cancel_button"),
            ) {
                Text(stringResource(R.string.onboarding_cancel))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PortalTimetableDetailSheet(
    entry: TimetableEntry,
    course: Course?,
    onDismiss: () -> Unit,
) {
    val colors = MsritianTheme.colors
    val locale = LocalLocale.current.platformLocale
    val dateLabel = remember(entry.date, entry.dayOfWeek, locale) {
        val parsed = entry.date?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
        if (parsed != null) {
            DateTimeFormatter.ofPattern("EEE, d MMM yyyy", locale).format(parsed)
        } else {
            dayOfWeekFullName(entry.dayOfWeek, locale)
        }
    }
    val timeRange = remember(entry.startMinute, entry.endMinute) {
        "${formatTimeMinute(entry.startMinute)} – ${formatTimeMinute(entry.endMinute)}"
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
                text = course?.let { "${it.code} · ${it.name}" } ?: entry.courseId,
                style = MsritianTheme.typography.title2,
                color = colors.text,
                modifier = Modifier.testTag("portal_timetable_detail_title"),
            )
            TagBadge(stringResource(R.string.portal_entry_badge))
            GroupedCard(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(dateLabel, style = MsritianTheme.typography.headline, color = colors.text)
                Text(timeRange, style = MsritianTheme.typography.bodySecondary.tabularFigures(), color = colors.muted)
                entry.batch?.takeIf { it.isNotBlank() }?.let { batch ->
                    Text(batch, style = MsritianTheme.typography.captionMedium, color = colors.text)
                }
                entry.room?.takeIf { it.isNotBlank() }?.let { room ->
                    Text(room, style = MsritianTheme.typography.caption, color = colors.muted)
                }
            }
            Text(
                text = stringResource(R.string.portal_entry_readonly_timetable),
                style = MsritianTheme.typography.caption,
                color = colors.muted,
                modifier = Modifier.testTag("portal_timetable_readonly_note"),
            )
            SecondaryButton(
                onClick = onDismiss,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("portal_timetable_detail_close"),
            ) {
                Text(stringResource(R.string.portal_entry_close))
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}

private fun computeTimetableValidationError(
    profileId: String,
    selectedCourse: Course?,
    dayOfWeek: Int,
    startMinute: Int?,
    endMinute: Int?,
    normalizedRoom: String?,
    entryId: String?,
    existingEntries: List<TimetableEntry>,
    coursesById: Map<String, Course>,
): String? {
    if (selectedCourse == null || selectedCourse.profileId != profileId) {
        return "Select a synced course from this semester."
    }
    if (startMinute == null) {
        return "Enter a valid start time (HH:MM, 24-hour)."
    }
    if (endMinute == null) {
        return "Enter a valid end time (HH:MM, 24-hour)."
    }
    val fieldCheck = runCatching {
        validateTimetableFields(dayOfWeek, startMinute, endMinute, normalizedRoom)
    }.exceptionOrNull()
    if (fieldCheck != null) {
        return fieldCheck.message ?: "Check the class time and room."
    }
    val candidate = TimetableEntry(
        id = entryId ?: "",
        profileId = profileId,
        courseId = selectedCourse.id,
        dayOfWeek = dayOfWeek,
        startMinute = startMinute,
        endMinute = endMinute,
        room = normalizedRoom,
    )
    val conflict = findTimetableOverlap(candidate, existingEntries)
    if (conflict != null) {
        val code = coursesById[conflict.courseId]?.code ?: "another class"
        return "Overlaps with $code (${formatTimeMinute(conflict.startMinute)}–${formatTimeMinute(conflict.endMinute)}) on ${dayOfWeekShortName(conflict.dayOfWeek)}."
    }
    return null
}

@Composable
private fun ClockGlyph(tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size(20.dp)) {
        val stroke = 1.75.dp.toPx()
        val radius = size.minDimension * 0.40f
        val center = Offset(size.width / 2f, size.height / 2f)
        drawCircle(
            color = tint,
            radius = radius,
            center = center,
            style = Stroke(width = stroke),
        )
        drawLine(
            color = tint,
            start = center,
            end = Offset(center.x, center.y - radius * 0.55f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
        drawLine(
            color = tint,
            start = center,
            end = Offset(center.x + radius * 0.45f, center.y + radius * 0.15f),
            strokeWidth = stroke,
            cap = StrokeCap.Round,
        )
    }
}
