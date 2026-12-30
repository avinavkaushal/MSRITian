package dev.msritian.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import dev.msritian.diagnostics.AppEvent
import dev.msritian.diagnostics.AppLogs
import dev.msritian.diagnostics.DiagnosticsApplication

@Composable
internal fun DiagnosticsSettings() {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(AppLogs.enabled(context)) }
    var preview by remember { mutableStateOf<String?>(null) }
    var clear by remember { mutableStateOf(false) }
    fun notice(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()

    GroupedListCard {
        SettingsToggle("Record diagnostics",
            "Keep sync timings, cache decisions, errors and stalls on this device for up to 7 days. No academic records or login details.",
            "diagnostics_toggle", enabled, true) {
            AppLogs.enable(context, it)
            enabled = it
            (context.applicationContext as? DiagnosticsApplication)?.updateMonitor()
        }
        if (enabled) {
            HairlineDivider(startIndent = 16.dp)
            GroupedRow("Mark a glitch", Modifier.testTag("mark_glitch"),
                subtitle = "Record this moment without taking a screenshot.",
                onClick = {
                    AppLogs.event(context, AppEvent.GLITCH_MARKED)
                    notice("Glitch marked")
                })
        }
        HairlineDivider(startIndent = 16.dp)
        GroupedRow("View and share logs", Modifier.testTag("view_logs"),
            subtitle = "Review, copy or share the full retained report.",
            onClick = { preview = AppLogs.report(context) })
    }
    preview?.let { report ->
        val entries = remember(report) { report.split("\n\n") }
        AlertDialog(onDismissRequest = { preview = null }, title = { Text("Diagnostic logs") },
            text = {
                LazyColumn(Modifier.heightIn(max = 380.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (report.isEmpty()) item {
                        Text(if (enabled) "No events recorded yet." else "Enable recording to capture future events.")
                    } else items(entries) { entry ->
                        Text(entry, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
                    }
                }
            },
            confirmButton = {
                Column {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        TextButton(onClick = { clear = true }, enabled = report.isNotEmpty()) { Text("Clear logs") }
                        TextButton(onClick = { preview = null }) { Text("Done") }
                    }
                    if (report.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            TextButton(onClick = {
                                runCatching {
                                    context.getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText("MSRITian diagnostics", report))
                                }.onSuccess { notice("Logs copied") }.onFailure { notice("Couldn’t copy logs") }
                            }) { Text("Copy logs") }
                            TextButton(onClick = {
                                val send = Intent(Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(Intent.EXTRA_SUBJECT, "MSRITian diagnostics")
                                    .putExtra(Intent.EXTRA_TEXT, report)
                                runCatching { context.startActivity(Intent.createChooser(send, "Share logs")) }
                                    .onFailure { notice("Couldn’t open sharing") }
                            }) { Text("Share logs") }
                        }
                    }
                }
            })
    }
    if (clear) AlertDialog(onDismissRequest = { clear = false },
        title = { Text("Clear all diagnostic logs?") },
        text = { Text("This only deletes the report on this device.") },
        confirmButton = {
            TextButton(onClick = { AppLogs.clear(context); preview = null; clear = false }) { Text("Clear") }
        },
        dismissButton = { TextButton(onClick = { clear = false }) { Text("Cancel") } })
}
