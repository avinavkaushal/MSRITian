package dev.msritian.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import dev.msritian.portal.PillStage

@Preview(name = "Light")
@Composable
private fun LightSyncPills() = Stages(false)

@Preview(name = "Dark")
@Composable
private fun DarkSyncPills() = Stages(true)

@Composable
private fun Stages(dark: Boolean) = DashboardTheme(dark) {
    Column(Modifier.background(MaterialTheme.colorScheme.background).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PillStage.entries.forEach { PillSurface(it, null, motion = false) {} }
    }
}
