package dev.msritian.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import dev.msritian.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val dashboardPickerLocale = Locale.UK
internal val pickerAccent: Color
    @Composable get() = MsritianTheme.colors.accentText

private val dateHeadline = DateTimeFormatter.ofPattern("dd/MM/uuuu", dashboardPickerLocale)

internal fun Long.utcDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()
internal fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

@OptIn(ExperimentalMaterial3Api::class)
private val pickerSaver = listSaver<DatePickerState, Long>(
    save = { listOf(it.selectedDateMillis ?: Long.MIN_VALUE, it.displayedMonthMillis) },
    restore = {
        DatePickerState(
            locale = dashboardPickerLocale,
            initialSelectedDateMillis = it[0].takeUnless { value -> value == Long.MIN_VALUE },
            initialDisplayedMonthMillis = it[1],
        )
    },
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardDateDialog(
    initial: LocalDate,
    dismiss: () -> Unit,
    secure: Boolean = false,
    onSelect: (LocalDate) -> Unit,
) {
    val picker = rememberSaveable(initial, saver = pickerSaver) {
        DatePickerState(
            locale = dashboardPickerLocale,
            initialSelectedDateMillis = initial.utcMillis(),
        )
    }
    DashboardPickerDialog(picker, dismiss, secure, onSelect = onSelect)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardPickerDialog(
    state: DatePickerState,
    dismiss: () -> Unit,
    secure: Boolean,
    title: String = "Select date",
    confirm: String = "Set date",
    cancel: String = "Cancel",
    onSelect: (LocalDate) -> Unit,
) {
    val colors = MsritianTheme.colors
    // Keep secure drafts (including dates of birth) out of saved instance state.
    var draft by if (secure) remember { mutableStateOf<String?>(null) }
        else rememberSaveable { mutableStateOf<String?>(null) }
    val editing = draft != null
    val input = draft.orEmpty()
    val selected = state.selectedDateMillis?.utcDate()
    val candidate = if (editing) parsePickerText(input, state.yearRange) else selected
    val valid = candidate?.takeIf {
        state.selectableDates.isSelectableYear(it.year) && state.selectableDates.isSelectableDate(it.utcMillis())
    }
    val toggle = {
        if (editing) {
            // Never fall back to the previous selection after an invalid edit.
            state.selectedDateMillis = valid?.utcMillis()
            if (valid != null) state.displayedMonthMillis = valid.utcMillis()
            draft = null
        } else {
            draft = selected?.format(dateHeadline).orEmpty()
        }
    }
    Dialog(
        onDismissRequest = dismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit,
        ),
    ) {
        Box(Modifier.fillMaxSize()) {
            // Cover the margins too. The card above this sibling handles its own taps.
            Spacer(Modifier.matchParentSize().pointerInput(dismiss) { detectTapGestures { dismiss() } })
            BoxWithConstraints(
                Modifier.fillMaxSize()
                    .systemBarsPadding().displayCutoutPadding().imePadding()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                val short = maxHeight < 300.dp
                // A keyboard banner can leave less room than the field and buttons combined.
                val scrollAll = editing && maxHeight < 150.dp
                Surface(
                    modifier = Modifier.widthIn(max = 360.dp).fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp),
                    color = colors.surfaceElevated,
                ) {
                    val scroll = rememberScrollState()
                    Column(if (scrollAll) Modifier.verticalScroll(scroll) else Modifier) {
                        if (editing) {
                            val error = when {
                                input.isEmpty() || valid != null -> null
                                input.length < 10 -> "Use DD/MM/YYYY"
                                candidate == null -> "Enter a valid date"
                                else -> "Date unavailable"
                            }
                            val editor = if (scrollAll) Modifier else Modifier.weight(1f, fill = false).verticalScroll(scroll)
                            Column(editor) {
                                PickerHeader("Enter date", null, true, toggle)
                                PickerInput(input, error, short) { draft = it }
                            }
                        } else {
                            PickerHeader(title, valid, false, toggle)
                            PickerCalendar(state, Modifier.weight(1f, fill = false))
                        }
                        HorizontalDivider(color = colors.border)
                        FlowRow(
                            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = if (short) 0.dp else 6.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                        ) {
                            TertiaryButton(onClick = dismiss) { Text(cancel, color = colors.muted) }
                            TertiaryButton(hapticEnabled = true, enabled = valid != null, onClick = { valid?.let(onSelect) }) {
                                Text(confirm, color = if (valid == null) colors.muted else pickerAccent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerHeader(title: String, date: LocalDate?, editing: Boolean, toggle: () -> Unit) {
    val colors = MsritianTheme.colors
    val type = MsritianTheme.typography
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp)
            .padding(vertical = if (editing) 2.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = if (editing) type.headline else type.bodySecondary, color = colors.muted)
            if (!editing) Text(date?.format(dateHeadline) ?: "DD/MM/YYYY", style = type.title2, color = colors.text)
        }
        IconButton(
            onClick = tactileClick(toggle),
            modifier = Modifier.semantics {
                contentDescription = if (editing) "Switch to calendar" else "Switch to text input mode"
            },
            colors = IconButtonDefaults.iconButtonColors(
                containerColor = colors.accentContainer,
                contentColor = colors.onAccentContainer,
            ),
        ) {
            if (editing) CalendarPickerIcon(colors.onAccentContainer)
            else Icon(painterResource(R.drawable.ic_date_edit), null, Modifier.size(20.dp))
        }
    }
    HorizontalDivider(color = colors.border)
}

@Composable
private fun PickerInput(input: String, error: String?, short: Boolean, update: (String) -> Unit) {
    val colors = MsritianTheme.colors
    val errorColor = if (colors.isDark) Color(0xFFFF9996) else Color(0xFFAE2424)
    val focus = remember { FocusRequester() }
    val manager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var field by remember { mutableStateOf(TextFieldValue(input, TextRange(0, input.length))) }
    OutlinedTextField(
        value = field,
        onValueChange = { raw ->
            val edit = editPickerDate(field.text, raw.text, raw.selection.end)
            if (edit != null) {
                field = if (edit.text == raw.text) raw else TextFieldValue(edit.text, TextRange(edit.cursor))
                update(edit.text)
            }
        },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (short) 4.dp else 16.dp)
            .focusRequester(focus),
        textStyle = MsritianTheme.typography.body,
        label = { Text("Date") },
        supportingText = { Text(error ?: "DD/MM/YYYY") },
        isError = error != null,
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = {
            keyboard?.hide()
            manager.clearFocus()
        }),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = colors.text, unfocusedTextColor = colors.text, errorTextColor = colors.text,
            focusedBorderColor = pickerAccent, unfocusedBorderColor = colors.border,
            focusedLabelColor = pickerAccent, unfocusedLabelColor = colors.muted,
            focusedSupportingTextColor = colors.muted, unfocusedSupportingTextColor = colors.muted,
            errorBorderColor = errorColor, errorSupportingTextColor = errorColor,
            errorLabelColor = errorColor, cursorColor = pickerAccent,
        ),
    )
    LaunchedEffect(focus) { focus.requestFocus() }
}
