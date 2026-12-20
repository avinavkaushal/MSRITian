package dev.msritian.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
        (state.timetable.filter { it.source == EntrySource.PORTAL }.mapNotNull { labBatchId(it.batch) } +
            listOfNotNull(batch)).distinct().sortedWith(compareBy<String> { it.length }.thenBy { it })
    }
    SectionHeader("Preferences")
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
    if (editMarks) AlertDialog(
        onDismissRequest = { editMarks = false },
        title = { Text("Marks target calculator") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Automatic uses Avg 2 tests unless T3 has a positive score, a maximum or a class average. A zero alone keeps Avg 2 tests.")
                Column(Modifier.selectableGroup()) {
                    (listOf(null) + marksMethodChoices).forEach { method ->
                        Row(
                            Modifier.fillMaxWidth().selectable(
                                selected = marksMethod == method,
                                role = Role.RadioButton,
                                onClick = {
                                    onMarksMethod(method)
                                    editMarks = false
                                },
                            ).heightIn(min = 50.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = marksMethod == method, onClick = null)
                            Spacer(Modifier.width(12.dp))
                            Text(method?.label ?: "Automatic")
                        }
                    }
                }
                Text("Applies where the course supports the method. Lab calculations stay unchanged.",
                    style = MsritianTheme.typography.bodySecondary)
            }
        },
        confirmButton = { TextButton(onClick = { editMarks = false }) { Text("Cancel") } },
    )
    if (editTarget) AttendanceTargetDialog(target, { onTarget(it); editTarget = false }, { editTarget = false })
    if (editBatch) AlertDialog(
        onDismissRequest = { editBatch = false },
        title = { Text("Lab batch") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Home and your widget show your batch. Planner Week keeps all batches.")
                (listOf<String?>(null) + groups.ifEmpty { listOf("1", "2", "3") }).forEach { group ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.RadioButton) {
                        onBatch(group)
                        editBatch = false
                    }.heightIn(min = 50.dp), verticalAlignment = Alignment.CenterVertically) {
                        RadioButton(selected = batch == group, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(group?.let { "Batch $it" } ?: "All batches")
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { editBatch = false }) { Text("Cancel") } },
    )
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
