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
internal fun DownloadedPdfsRow(enabled: Boolean) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var confirming by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    // Recount when Settings opens or the files are cleared.
    val downloads by produceState(Downloads(0, 0), revision) {
        value = withContext(Dispatchers.IO) {
            val files = downloadedPdfs(context.filesDir)
            Downloads(files.size, files.sumOf { it.length() })
        }
    }
    val preview = LocalTour.current?.step == QuickTourStep.CACHE
    if (downloads.count == 0 && !preview) return
    val size = Formatter.formatShortFileSize(context, downloads.bytes)
    HairlineDivider(startIndent = 16.dp)
    GroupedRow("Downloaded PDF cache", Modifier.tourAnchor(QuickTourStep.CACHE),
        subtitle = "${downloads.count} ${if (downloads.count == 1) "file" else "files"} · $size",
        enabled = enabled && !preview, onClick = { confirming = true },
        trailing = {
            Text("Clear", style = MsritianTheme.typography.bodySecondary,
                color = if (enabled) MsritianTheme.colors.accentText else MsritianTheme.colors.muted)
        })
    if (confirming) AppAlertDialog(
        onDismissRequest = { confirming = false },
        title = { Text("Clear downloaded PDF cache?") },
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
        dismissButton = { TextButton(colors = dev.msritian.ui.accentButtonColors(), onClick = { confirming = false }) { Text("Cancel") } },
    )
}
