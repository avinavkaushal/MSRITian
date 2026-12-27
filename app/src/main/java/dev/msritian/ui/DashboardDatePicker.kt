package dev.msritian.ui

import androidx.compose.foundation.layout.height
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerColors
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FixedDatePicker(
    state: DatePickerState,
    colors: DatePickerColors,
    title: @Composable (() -> Unit)? = null,
) {
    if (title == null) {
        DatePicker(state, Modifier.height(440.dp), showModeToggle = false, colors = colors)
    } else {
        DatePicker(state, Modifier.height(440.dp), title = title, showModeToggle = false, colors = colors)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun DashboardDateDialog(
    initial: LocalDate,
    dismiss: () -> Unit,
    secure: Boolean = false,
    onSelect: (LocalDate) -> Unit,
) {
    val picker = rememberDatePickerState(initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
    val colors = dashboardDatePickerColors()
    DatePickerDialog(onDismissRequest = dismiss, colors = colors,
        properties = DialogProperties(securePolicy = if (secure) SecureFlagPolicy.SecureOn else SecureFlagPolicy.Inherit),
        confirmButton = {
            TertiaryButton(enabled = picker.selectedDateMillis != null, onClick = {
                val millis = picker.selectedDateMillis ?: return@TertiaryButton
                onSelect(Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate())
            }) { Text("Set date") }
        },
        dismissButton = { TertiaryButton(onClick = dismiss) { Text("Cancel") } },
    ) { FixedDatePicker(picker, colors) }
}
