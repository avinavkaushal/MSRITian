package dev.msritian.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import dev.msritian.sessioncheck.openPortal

@Composable
internal fun PortalSyncFallback(model: DashboardModel, busy: Boolean) {
    val context = LocalContext.current
    var failed by remember { mutableStateOf(false) }
    TertiaryButton(onClick = { failed = !context.openPortal() }, enabled = !busy) {
        Text("Open portal in browser")
    }
    if (failed) {
        Text(
            text = "Choose a default browser to open the portal.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
}
