package dev.msritian.ui

import android.text.format.Formatter
import android.widget.Toast
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import dev.msritian.R
import dev.msritian.resources.clearDownloadedPdfs
import dev.msritian.resources.downloadedPdfs
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private data class Downloads(val count: Int, val bytes: Long)

/** Storage used by re-downloadable PDFs, hidden when there are none. */
@Composable
internal fun DownloadedPdfsCard(visible: Boolean, busyKey: String?) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    // Recounts when the page reappears, a download finishes or the files are cleared.
    val downloads by produceState(Downloads(0, 0), visible, busyKey, revision) {
        value = withContext(Dispatchers.IO) {
            val files = downloadedPdfs(context.filesDir)
            Downloads(files.size, files.sumOf { it.length() })
        }
    }
    if (downloads.count == 0) return
    val size = Formatter.formatShortFileSize(context, downloads.bytes)
    val colors = MsritianTheme.colors
    Column {
        ResourceSectionLabel("Storage", Modifier.padding(start = 12.dp))
        ResourceCard {
            ResourceRow(
                "Downloaded PDFs",
                "${downloads.count} ${if (downloads.count == 1) "file" else "files"} · $size",
                leading = {
                    Icon(painterResource(R.drawable.ic_pdf_download), null, Modifier.size(19.dp), tint = colors.textSecondary)
                },
                accessory = {
                    TextButton(onClick = { confirming = true }, modifier = Modifier.padding(end = 8.dp)) {
                        Text("Clear", color = colors.accentText)
                    }
                },
                onClick = { confirming = true },
            )
        }
    }
    if (confirming) AppAlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Clear downloaded PDFs?") },
        text = {
            Text("This frees $size. Imported PDFs, favourites and bookmarks are kept. " +
                "You’ll need a connection to download files again.")
        },
        confirmButton = {
            TextButton(onClick = {
                confirming = false
                scope.launch {
                    try {
                        clearDownloadedPdfs(context.filesDir)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        Toast.makeText(context, "Couldn’t clear all downloads", Toast.LENGTH_SHORT).show()
                    }
                    revision++
                }
            }) { Text("Clear", color = MsritianTheme.colors.error) }
        },
        dismissButton = { TextButton(onClick = { confirming = false }) { Text("Cancel") } },
    )
}
