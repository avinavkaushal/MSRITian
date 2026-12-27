package dev.msritian.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import kotlinx.coroutines.delay

@Composable
internal fun InfoLabel(title: String, explanation: String, modifier: Modifier = Modifier) {
    val colors = MsritianTheme.colors
    var open by remember { mutableStateOf(false) }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f, fill = false), style = MsritianTheme.typography.headline, color = colors.text)
        Box {
            IconButton(onClick = { open = !open }, modifier = Modifier.semantics {
                contentDescription = "About $title"
            }) {
                Surface(shape = CircleShape, color = colors.accentContainer) {
                    Box(Modifier.size(19.dp), contentAlignment = Alignment.Center) {
                        Text("i", style = MsritianTheme.typography.captionMedium, color = colors.onAccentContainer)
                    }
                }
            }
            if (open) {
                LaunchedEffect(Unit) { delay(5_000); open = false }
                Popup(alignment = Alignment.BottomCenter, onDismissRequest = { open = false },
                    properties = PopupProperties(focusable = true)) {
                    Surface(Modifier.padding(16.dp).widthIn(max = 300.dp),
                        shape = MsritianTheme.shapes.small, shadowElevation = 8.dp,
                        color = colors.surfaceElevated, contentColor = colors.text) {
                        Text(explanation, Modifier.padding(14.dp).semantics { liveRegion = LiveRegionMode.Polite },
                            style = MsritianTheme.typography.bodySecondary)
                    }
                }
            }
        }
    }
}
