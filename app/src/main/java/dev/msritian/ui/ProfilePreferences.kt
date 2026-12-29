package dev.msritian.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.msritian.data.MarksScenario
import dev.msritian.data.marksMethodChoices
import dev.msritian.data.EntrySource
import dev.msritian.data.labBatchId

@Composable
internal fun ProfilePreferences(
    state: DashboardState,
    target: Int,
    batch: String?,
    onTarget: (Int) -> Unit,
    onBatch: (String?) -> Unit,
    marksMethod: MarksScenario?,
    onMarksMethod: (MarksScenario?) -> Unit,
) {
    var editMarks by rememberSaveable { mutableStateOf(false) }
    var editTarget by rememberSaveable { mutableStateOf(false) }
    var editBatch by rememberSaveable(state.profile?.id) { mutableStateOf(false) }
    val groups = remember(state.timetable, batch) {
        labBatchOptions(state.timetable.filter { it.source == EntrySource.PORTAL }.map { it.batch }, batch)
    }
    SettingsSectionLabel("Preferences")
    GroupedListCard {
        PreferenceRow("Attendance target", "$target%", "profile_target") { editTarget = true }
        HairlineDivider(startIndent = 16.dp)
        PreferenceRow("Marks calculator", marksMethod?.label ?: "Automatic", "profile_marks_method") {
            editMarks = true
        }
        if (state.profile != null) {
            HairlineDivider(startIndent = 16.dp)
            PreferenceRow("Lab batch", batch?.let { "Batch $it" } ?: "All", "profile_lab_batch") { editBatch = true }
        }
    }
    if (editMarks) GroupedSheet("Marks target calculator", dismiss = { editMarks = false }, trailingDismiss = true) {
        SheetGroup(footer = "Automatic considers published T3 scores, maxima and class averages. A zero alone keeps Avg 2 tests.") {
            (listOf(null) + marksMethodChoices).forEachIndexed { index, method ->
                if (index > 0) SheetDivider()
                SheetChoiceRow(method?.label ?: "Automatic", checked = marksMethod == method) {
                    onMarksMethod(method)
                    editMarks = false
                }
            }
        }
    }
    if (editTarget) AttendanceTargetDialog(target, { onTarget(it); editTarget = false }, { editTarget = false })
    if (editBatch) GroupedSheet("Lab batch", dismiss = { editBatch = false }, trailingDismiss = true) {
        SheetGroup(footer = "Home and your widget show your batch. Planner Week shows all batches.") {
            (listOf<String?>(null) + groups).forEachIndexed { index, group ->
                if (index > 0) SheetDivider()
                SheetChoiceRow(group?.let { "Batch $it" } ?: "All batches", checked = batch == group) {
                    onBatch(group)
                    editBatch = false
                }
            }
        }
    }
}

@Composable
private fun PreferenceRow(title: String, value: String, tag: String, onClick: () -> Unit) {
    GroupedRow(
        title = title,
        modifier = Modifier.testTag(tag),
        role = Role.Button,
        onClick = onClick,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(value, style = MsritianTheme.typography.bodySecondary)
                BackChevronGlyph(MsritianTheme.colors.muted, Modifier.size(14.dp).rotate(180f))
            }
        },
    )
}

internal fun labBatchOptions(labels: List<String?>, saved: String?): List<String> {
    val discovered = labels.mapNotNull(::labBatchId).ifEmpty { listOf("1", "2", "3") }
    return (discovered + listOfNotNull(saved)).distinct().sortedWith(compareBy<String> { it.length }.thenBy { it })
}
