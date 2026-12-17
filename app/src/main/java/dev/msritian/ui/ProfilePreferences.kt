package dev.msritian.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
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
import dev.msritian.data.EntrySource
import dev.msritian.data.labBatchId

@Composable
internal fun ProfilePreferences(state: DashboardState, target: Int, batch: String?, onTarget: (Int) -> Unit, onBatch: (String?) -> Unit) {
    var editTarget by rememberSaveable { mutableStateOf(false) }
    var editBatch by rememberSaveable(state.profile?.id) { mutableStateOf(false) }
    val groups = remember(state.timetable, batch) {
        (state.timetable.filter { it.source == EntrySource.PORTAL }.mapNotNull { labBatchId(it.batch) } +
            listOfNotNull(batch)).distinct().sortedWith(compareBy<String> { it.length }.thenBy { it })
    }
    SectionHeader("Preferences")
    GroupedListCard {
        PreferenceRow("Attendance target", "$target%", "profile_target") { editTarget = true }
        if (state.profile != null) {
            HairlineDivider(startIndent = 16.dp)
            PreferenceRow("Lab batch", batch?.let { "Batch $it" } ?: "All", "profile_lab_batch") { editBatch = true }
        }
    }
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
